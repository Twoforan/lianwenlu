package com.lianwenqi.app.agent.ui

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.agent.data.entity.AgentMessage
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentMessageRole
import com.lianwenqi.app.agent.data.entity.AgentTask
import com.lianwenqi.app.agent.data.entity.AgentTaskStatus
import com.lianwenqi.app.agent.data.entity.AgentWorkMode
import com.lianwenqi.app.agent.preview.AgentContentPreview
import com.lianwenqi.app.agent.preview.AgentContentPreviewCodec
import com.lianwenqi.app.agent.preview.AgentContentPreviewType
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.agent.tool.AgentExecutionContext
import com.lianwenqi.app.agent.tool.AgentToolParseResult
import com.lianwenqi.app.agent.tool.AgentToolValidator
import com.lianwenqi.app.appContainer
import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.decodeOutlineFields
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * registry -> 真正 Room 预览消息 -> AgentChatScreen -> 保存 -> Room 的串行集成流程。
 * 仅创建并清理本测试自己的书籍 / 章节，不发送聊天请求；完成态任务不会触发执行恢复。
 */
@RunWith(AndroidJUnit4::class)
class AgentContentPreviewScreenTest {
    @get:Rule val compose = createComposeRule()

    private val container get() = InstrumentationRegistry.getInstrumentation().targetContext.appContainer
    private var originalLastSessionId: Long? = null
    private var testSessionId = 0L
    private var testTaskId = 0L
    private var testBookId = 0L
    private var testChapterId = 0L
    private var validPreviewId = 0L
    private val previewIds = mutableMapOf<String, Long>()
    private val showScreen = mutableStateOf(true)
    private var screenMounted = false

    @Before
    fun createCompletedTaskAndCallRegisteredPreviewTools() = runBlocking {
        originalLastSessionId = container.prefs.agentLastSessionId.first()
        val marker = UUID.randomUUID().toString().take(8)
        testBookId = container.database.bookDao().insert(Book(title = "预览回归测试书-$marker"))
        testChapterId = container.database.chapterDao().insert(
            Chapter(bookId = testBookId, title = "第一章 · 已保存正文", content = "已保存的章节正文")
        )
        testSessionId = container.agentSessionRepository.createSession(
            bookId = testBookId,
            title = "预览集成测试-$marker"
        )
        val dao = container.database.agentDao()
        val now = System.currentTimeMillis()
        testTaskId = container.database.agentTaskDao().insertTask(
            AgentTask(
                sessionId = testSessionId,
                title = "独立三类预览集成检查",
                userGoal = USER_GOAL,
                status = AgentTaskStatus.COMPLETED,
                workMode = AgentWorkMode.AUTO,
                completedAt = now,
                startedAt = now,
                updatedAt = now
            )
        )
        dao.setLastTaskId(testSessionId, testTaskId, now)
        dao.insertMessage(AgentMessage(
            sessionId = testSessionId, taskId = testTaskId,
            role = AgentMessageRole.USER, kind = AgentMessageKind.USER_INPUT,
            content = USER_GOAL, sequence = 0
        ))
        previewIds[AgentContentPreviewType.CONTENT] = callTool("preview_chapter_content", buildJsonObject {
            put("title", CONTENT_TITLE)
            put("text", CONTENT_TEXT)
        })
        val items = buildJsonArray {
            add(buildJsonObject {
                put("category", "CHARACTER")
                put("title", "沈知微")
                put("content", encodeOutlineFields(listOf(
                    OUTLINE_HEAD_LABEL to "沈知微", "身份" to "旧城药师", "经历" to "循旧信寻找同伴。"
                )))
            })
            add(buildJsonObject {
                put("category", "WORLD")
                put("title", "潮汐旧城")
                put("content", "地貌：潮水退去后显露石阶。")
            })
        }
        previewIds[AgentContentPreviewType.OUTLINE] = callTool("preview_outline", buildJsonObject {
            put("title", "潮汐旧信 · 集成大纲")
            put("itemsJson", items.toString())
        })
        previewIds[AgentContentPreviewType.SYNOPSIS] = callTool("preview_synopsis", buildJsonObject {
            put("title", "第一章 · 集成梗概")
            put("text", "沈知微携旧信来到渡口，开始寻找失踪的同伴。")
        })
        dao.insertMessage(AgentMessage(
            sessionId = testSessionId, taskId = testTaskId,
            role = AgentMessageRole.ASSISTANT, kind = AgentMessageKind.FINAL_ANSWER,
            content = FINAL_ANSWER, sequence = dao.maxSequence(testSessionId) + 1
        ))
        container.prefs.setAgentLastSessionId(testSessionId)
    }

    @After
    fun removeOnlyOwnedSessionAndRestoreLastSessionPreference() {
        try {
            if (screenMounted) compose.runOnIdle { showScreen.value = false }
        } finally {
            // 即使 UI 断言或组合本身失败，也仍清理自己的数据并恢复用户偏好。
            runBlocking {
                try {
                    if (testSessionId > 0L) container.agentSessionRepository.deleteSession(testSessionId)
                    if (testChapterId > 0L) container.database.chapterDao().deleteById(testChapterId)
                    if (testBookId > 0L) container.database.bookDao().deleteById(testBookId)
                } finally {
                    originalLastSessionId?.let { container.prefs.setAgentLastSessionId(it) }
                }
            }
        }
    }

    @Test
    fun realChatScreenOpensAllPreviewsAndPersistsEditedDrafts() {
        compose.setContent {
            LianWenQiTheme(darkTheme = false) {
                if (showScreen.value) AgentChatScreen(onModeChange = {})
            }
        }
        screenMounted = true
        previewIds.values.forEach { waitForTag("agent_preview_button_$it") }
        compose.onNodeWithText(FINAL_ANSWER).assertExists()
        previewIds.values.forEach {
            compose.onNodeWithTag("agent_preview_button_$it").performScrollTo().assertIsDisplayed()
        }
        screenshot("integration-real-chat-three-buttons")

        openPreview(AgentContentPreviewType.CONTENT)
        waitForTag("agent_chapter_preview_status")
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("这份历史草稿未关联章节", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("agent_chapter_preview").assertDoesNotExist()
        compose.onNodeWithText("这份历史草稿未关联章节", substring = true).assertIsDisplayed()
        screenshot("integration-legacy-content-preview-status")
        compose.onNodeWithTag("agent_chapter_preview_close").performClick()
        waitForTagGone("agent_chapter_preview_status")
        compose.onNodeWithText(FINAL_ANSWER).assertExists()
        assertEquals(CONTENT_TEXT, readPreview(AgentContentPreviewType.CONTENT).text)

        openPreview(AgentContentPreviewType.SYNOPSIS)
        compose.onNodeWithTag("agent_preview_synopsis_text").performTextReplacement(EDITED_SYNOPSIS)
        screenshot("integration-real-synopsis-preview")
        compose.onNodeWithTag("agent_preview_save").performClick()
        waitForTagGone("agent_preview_synopsis")
        assertEquals(EDITED_SYNOPSIS, readPreview(AgentContentPreviewType.SYNOPSIS).text)
        openPreview(AgentContentPreviewType.SYNOPSIS)
        compose.onNodeWithTag("agent_preview_synopsis_text").assertTextContains(EDITED_SYNOPSIS)
        compose.onNodeWithTag("agent_preview_cancel").performClick()
        waitForTagGone("agent_preview_synopsis")

        openPreview(AgentContentPreviewType.OUTLINE)
        compose.onNodeWithTag("agent_preview_category_CHARACTER").performClick()
        compose.onNodeWithContentDescription("编辑大纲条目").performClick()
        compose.onNodeWithTag("agent_preview_outline_field_1").performTextReplacement(EDITED_IDENTITY)
        compose.onNodeWithTag("agent_preview_outline_edit_apply").performClick()
        compose.onNodeWithText(EDITED_IDENTITY).assertIsDisplayed()
        screenshot("integration-real-outline-preview")
        compose.onNodeWithTag("agent_preview_save").performClick()
        waitForTagGone("agent_preview_outline")
        val stored = readPreview(AgentContentPreviewType.OUTLINE)
        assertEquals(EDITED_IDENTITY, decodeOutlineFields(stored.outlineItems.first().content)[1].second)
        assertEquals(2, stored.outlineItems.size)
        openPreview(AgentContentPreviewType.OUTLINE)
        compose.onNodeWithTag("agent_preview_category_CHARACTER").performClick()
        compose.onNodeWithText(EDITED_IDENTITY).assertIsDisplayed()
        compose.onNodeWithTag("agent_preview_cancel").performClick()
        waitForTagGone("agent_preview_outline")

        // 历史正文校验提示也可用系统返回关闭，仍停留在 AgentChatScreen。
        openPreview(AgentContentPreviewType.CONTENT)
        compose.onNodeWithTag("agent_chapter_preview_status").assertIsDisplayed()
        compose.waitForIdle()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        assertTrue(InstrumentationRegistry.getInstrumentation().uiAutomation
            .performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
        waitForTagGone("agent_chapter_preview_status")
        compose.onNodeWithText(FINAL_ANSWER).assertExists()
        runBlocking {
            val task = requireNotNull(container.database.agentTaskDao().getTask(testTaskId))
            assertEquals(AgentTaskStatus.COMPLETED, task.status)
            assertEquals(AgentWorkMode.AUTO, task.workMode)
            val messages = container.database.agentDao().getMessages(testSessionId)
            assertEquals("仅原提问、三个工具预览和最终回复", 5, messages.size)
            assertEquals(3, messages.count { it.kind == AgentMessageKind.CONTENT_PREVIEW })
        }
    }

    @Test
    fun 有效章节正文预览点击调用onPreviewBook且不创建独立Reader() = runBlocking {
        val execution = AgentExecutionContext(
            sessionId = testSessionId,
            taskId = testTaskId,
            runId = 1L,
            bookId = testBookId
        )
        validPreviewId = container.agentPreviewRepository.create(
            execution,
            AgentContentPreview(
                type = AgentContentPreviewType.CONTENT,
                title = "第一章 · 已保存正文",
                text = "已保存的章节正文",
                chapterId = testChapterId
            )
        )
        val opened = mutableListOf<Pair<Long, Long>>()
        compose.setContent {
            LianWenQiTheme(darkTheme = false) {
                if (showScreen.value) {
                    AgentChatScreen(
                        onModeChange = {},
                        onPreviewBook = { bookId, chapterId -> opened += bookId to chapterId }
                    )
                }
            }
        }
        screenMounted = true
        val tag = "agent_preview_button_$validPreviewId"
        waitForTag(tag)
        compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().performClick()
        compose.waitUntil(10_000) { opened.isNotEmpty() }

        assertEquals(listOf(testBookId to testChapterId), opened)
        compose.onNodeWithTag("agent_chapter_preview").assertDoesNotExist()
        compose.onNodeWithText("已保存的章节正文", substring = true).assertDoesNotExist()
    }

    @Test
    fun interruptedTaskStillExposesItsSavedDraftWithoutAFinalAnswer() {
        runBlocking {
            val dao = container.database.agentDao()
            dao.getMessages(testSessionId).filter { it.kind == AgentMessageKind.FINAL_ANSWER }
                .forEach { dao.deleteMessage(it.id) }
            val tasks = container.database.agentTaskDao()
            tasks.updateTask(requireNotNull(tasks.getTask(testTaskId)).copy(status = AgentTaskStatus.PAUSED))
        }
        compose.setContent {
            LianWenQiTheme(darkTheme = false) {
                if (showScreen.value) AgentChatScreen(onModeChange = {})
            }
        }
        screenMounted = true
        previewIds.values.forEach { waitForTag("agent_preview_button_$it") }
        openPreview(AgentContentPreviewType.SYNOPSIS)
        compose.onNodeWithTag("agent_preview_synopsis_text").assertTextContains("沈知微携旧信", substring = true)
        compose.onNodeWithTag("agent_preview_cancel").performClick()
        waitForTagGone("agent_preview_synopsis")
        screenshot("integration-interrupted-task-saved-drafts")
    }

    private suspend fun callTool(name: String, raw: JsonObject): Long {
        val tool = requireNotNull(container.agentToolRegistry.findByName(name)) { "未注册：$name" }
        val parsed = AgentToolValidator().parse(tool, raw.toString())
        check(parsed is AgentToolParseResult.Success) { parsed.toString() }
        val result = tool.execute(parsed.args, AgentExecutionContext(
            sessionId = testSessionId, taskId = testTaskId, runId = 1L, bookId = null
        ))
        check(result.success) { result.errorMessage }
        return Json.parseToJsonElement(result.contentJson).jsonObject.getValue("messageId").jsonPrimitive.long
    }

    private fun readPreview(type: String): AgentContentPreview = runBlocking {
        val message = requireNotNull(container.database.agentDao().getMessage(previewIds.getValue(type)))
        assertEquals(testSessionId, message.sessionId)
        requireNotNull(AgentContentPreviewCodec.decode(message.content))
    }

    private fun openPreview(type: String) {
        val tag = "agent_preview_button_${previewIds.getValue(type)}"
        waitForTag(tag)
        compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().performClick()
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForTagGone(tag: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty()
        }
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = requireNotNull(instrumentation.targetContext.getExternalFilesDir("agent-preview-review"))
        check(directory.isDirectory || directory.mkdirs())
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(directory, "$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        bitmap.recycle()
    }

    companion object {
        private const val USER_GOAL = "请为潮汐旧信生成本章、大纲和梗概，并分别提供预览。"
        private const val FINAL_ANSWER = "三份独立草稿已准备好，请点击下方按钮预览和修改。"
        private const val CONTENT_TITLE = "第一章 · 潮汐旧信 · 集成草稿"
        private val CONTENT_TEXT = "集成草稿首段：潮声从石阶尽头传来。\n" +
            (1..25).joinToString("\n") { "第${it}段：沈知微握紧旧信，循着渡口的灯火寻找失踪的同伴。" }
        private const val EDITED_SYNOPSIS = "沈知微在退潮前进入旧城，凭旧信找回同伴，并发现渡口隐藏的秘密。"
        private const val EDITED_IDENTITY = "守护渡口旧信的药师"
    }
}
