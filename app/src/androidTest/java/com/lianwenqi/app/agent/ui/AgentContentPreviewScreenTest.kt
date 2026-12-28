package com.lianwenqi.app.agent.ui

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.room.withTransaction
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
import com.lianwenqi.app.agent.preview.AgentGenerationAction
import com.lianwenqi.app.agent.preview.AgentPreviewOutlineItem
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.agent.tool.AgentExecutionContext
import com.lianwenqi.app.agent.tool.AgentToolParseResult
import com.lianwenqi.app.agent.tool.AgentToolValidator
import com.lianwenqi.app.appContainer
import com.lianwenqi.app.data.GeneratedContentWriteMode
import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.decodeOutlineFields
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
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
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val container get() = InstrumentationRegistry.getInstrumentation().targetContext.appContainer
    private var originalLastSessionId: Long? = null
    private var testSessionId = 0L
    private var testTaskId = 0L
    private var testBookId = 0L
    private var testChapterId = 0L
    private var secondChapterId = 0L
    private var validPreviewId = 0L
    private val previewIds = mutableMapOf<String, Long>()
    private val showScreen = mutableStateOf(true)
    private var screenMounted = false
    private var rootRecomposer: Recomposer? = null
    private var rootCompositionScope: CoroutineScope? = null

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
            if (screenMounted) {
                compose.runOnIdle { showScreen.value = false }
                compose.waitForIdle()
                rootRecomposer?.let { recomposer ->
                    compose.waitUntil(10_000) { recomposer.currentState.value == Recomposer.State.Idle }
                }
            }
        } finally {
            compose.runOnUiThread {
                rootRecomposer?.cancel()
                rootCompositionScope?.cancel()
            }
            // 即使 UI 断言或组合本身失败，也仍清理自己的数据并恢复用户偏好。
            runBlocking {
                try {
                    if (testSessionId > 0L) container.agentSessionRepository.deleteSession(testSessionId)
                    if (testChapterId > 0L) container.database.chapterDao().deleteById(testChapterId)
                    if (secondChapterId > 0L) container.database.chapterDao().deleteById(secondChapterId)
                    if (testBookId > 0L) {
                        container.database.outlineDao().deleteByBook(testBookId)
                        container.database.bookDao().deleteById(testBookId)
                    }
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
        waitForTag("agent_preview_content")
        compose.onNodeWithTag("agent_preview_content_text").assertTextContains(CONTENT_TEXT)
        compose.onNodeWithTag("agent_preview_write_chapter").assertIsNotEnabled()
        compose.onNodeWithTag("agent_preview_open_reader").assertIsNotEnabled()
        screenshot("integration-legacy-content-preview")
        compose.onNodeWithTag("agent_preview_cancel").performClick()
        waitForTagGone("agent_preview_content")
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
        runBlocking { assertTrue(container.database.outlineDao().getByBook(testBookId).isEmpty()) }
        compose.onNodeWithText("确认写入").performClick()
        waitForTagGone("agent_preview_outline")
        val stored = readPreview(AgentContentPreviewType.OUTLINE)
        assertEquals(EDITED_IDENTITY, decodeOutlineFields(stored.outlineItems.first().content)[1].second)
        assertEquals(2, stored.outlineItems.size)
        val written = runBlocking { container.database.outlineDao().getByBook(testBookId) }
        assertEquals(stored.outlineItems, written.map {
            AgentPreviewOutlineItem(it.category, it.title, it.content, it.pinned, it.updatable)
        })
        openPreview(AgentContentPreviewType.OUTLINE)
        compose.onNodeWithTag("agent_preview_category_CHARACTER").performClick()
        compose.onNodeWithText(EDITED_IDENTITY).assertIsDisplayed()
        compose.onNodeWithText("确认写入").performClick()
        waitForTagGone("agent_preview_outline")
        assertEquals(written, runBlocking { container.database.outlineDao().getByBook(testBookId) })

        // 历史正文校验提示也可用系统返回关闭，仍停留在 AgentChatScreen。
        openPreview(AgentContentPreviewType.CONTENT)
        compose.onNodeWithTag("agent_preview_content").assertIsDisplayed()
        compose.waitForIdle()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        assertTrue(InstrumentationRegistry.getInstrumentation().uiAutomation
            .performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
        waitForTagGone("agent_preview_content")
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
    fun validChapterDraftPreviewUsesReaderTargetWithoutWritingUntilExplicitConfirmation() = runBlocking {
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
        val opened = mutableListOf<com.lianwenqi.app.agent.preview.AgentPreviewReaderTarget>()
        compose.setContent {
            LianWenQiTheme(darkTheme = false) {
                if (showScreen.value) {
                    AgentChatScreen(
                        onModeChange = {},
                        onPreviewDraft = { opened += it }
                    )
                }
            }
        }
        screenMounted = true
        val tag = "agent_preview_button_$validPreviewId"
        waitForTag(tag)
        compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithTag("agent_preview_content_text")
            .performTextReplacement(EDITED_CONTENT)
        screenshot("agent-content-draft-dialog.png")
        compose.onNodeWithTag("agent_preview_open_reader").performClick()
        compose.waitUntil(10_000) { opened.isNotEmpty() }

        val target = requireNotNull(opened.single())
        assertEquals(testBookId, target.bookId)
        assertEquals(testChapterId, target.chapterId)
        assertEquals(EDITED_CONTENT, target.preview.text)
        assertEquals("已保存的章节正文", container.database.chapterDao().getById(testChapterId)?.content)
        assertEquals(EDITED_CONTENT, readPreviewMessage(validPreviewId).text)

        // 返回 Agent 草稿后，只有明确点击「写入本章」才改变 Chapter.content。
        waitForTag(tag)
        compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithTag("agent_preview_write_chapter").performClick()
        waitForTagGone("agent_preview_content")
        assertEquals(EDITED_CONTENT, container.database.chapterDao().getById(testChapterId)?.content)
        assertTrue(opened.size == 1)
    }

    @Test
    fun confirmedDeleteClearsChapterAndRetainsDraftForReaderAndRewrite() = runBlocking {
        val draftText = "删除已保存正文后仍保留的本次生成草稿。"
        validPreviewId = container.agentPreviewRepository.create(
            AgentExecutionContext(testSessionId, testTaskId, 1L, bookId = testBookId),
            AgentContentPreview(AgentContentPreviewType.CONTENT, "第一章正文草稿", "最初生成的正文草稿", testChapterId)
        )
        val chapterBefore = container.database.chapterDao().getById(testChapterId)
        val previewBefore = readPreviewMessage(validPreviewId)
        val taskBefore = container.database.agentTaskDao().getTask(testTaskId)
        val opened = mutableListOf<com.lianwenqi.app.agent.preview.AgentPreviewReaderTarget>()
        compose.setContent {
            LianWenQiTheme(darkTheme = false) {
                if (showScreen.value) AgentChatScreen(onModeChange = {}, onPreviewDraft = { opened += it })
            }
        }
        screenMounted = true
        val tag = "agent_preview_button_$validPreviewId"
        waitForTag(tag)
        compose.onNodeWithTag(tag).performScrollTo().performClick()
        waitForTag("agent_preview_content")
        compose.onNodeWithText("正文预览").assertIsDisplayed()
        compose.onNodeWithTag("agent_preview_content_text").performTextReplacement(draftText)
        compose.onNodeWithTag("agent_preview_delete_content").performClick()
        compose.onNodeWithText("删除章节正文").assertIsDisplayed()
        assertEquals(chapterBefore, container.database.chapterDao().getById(testChapterId))
        assertEquals(previewBefore, readPreviewMessage(validPreviewId))
        compose.onNode(hasText("取消") and !hasTestTag("agent_preview_cancel")).performClick()
        compose.onNodeWithText("删除章节正文").assertDoesNotExist()
        assertEquals(chapterBefore, container.database.chapterDao().getById(testChapterId))
        assertEquals(previewBefore, readPreviewMessage(validPreviewId))
        compose.onNodeWithTag("agent_preview_content_text").assertTextContains(draftText)

        compose.onNodeWithTag("agent_preview_delete_content").performClick()
        compose.onNodeWithText("删除章节正文").assertIsDisplayed()
        compose.onNodeWithText("清空正文").performClick()
        compose.waitUntil(10_000) {
            runBlocking { container.database.chapterDao().getById(testChapterId)?.content == "" }
        }
        assertEquals("", container.database.chapterDao().getById(testChapterId)?.content)
        assertEquals("最初生成的正文草稿", readPreviewMessage(validPreviewId).text)
        assertEquals(taskBefore, container.database.agentTaskDao().getTask(testTaskId))
        assertTrue(opened.isEmpty())

        compose.onNodeWithTag("agent_preview_content_text").assertTextContains(draftText)
        screenshot("content-preview-after-chapter-clear")
        compose.onNodeWithTag("agent_preview_open_reader").performClick()
        compose.waitUntil(10_000) { opened.isNotEmpty() }
        assertEquals(draftText, opened.single().preview.text)
        assertEquals("", container.database.chapterDao().getById(testChapterId)?.content)

        compose.onNodeWithTag(tag).performScrollTo().performClick()
        waitForTag("agent_preview_content")
        compose.onNodeWithTag("agent_preview_write_chapter").performClick()
        waitForTagGone("agent_preview_content")
        assertEquals(draftText, container.database.chapterDao().getById(testChapterId)?.content)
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

    @Test
    fun newlyGeneratedContentOpensEditableDialogAutomaticallyAndCancelLeavesChapterUntouched() = runBlocking {
        compose.setContent {
            LianWenQiTheme(darkTheme = false) {
                if (showScreen.value) AgentChatScreen(onModeChange = {})
            }
        }
        screenMounted = true
        waitForTag("agent_preview_button_${previewIds.getValue(AgentContentPreviewType.CONTENT)}")
        compose.waitForIdle()
        validPreviewId = container.agentPreviewRepository.create(
            AgentExecutionContext(testSessionId, testTaskId, 1L, bookId = testBookId),
            AgentContentPreview(AgentContentPreviewType.CONTENT, "本次新生成", "新生成正文草稿", testChapterId)
        )
        waitForTag("agent_preview_content")
        compose.onNodeWithTag("agent_preview_content_text").assertTextContains("新生成正文草稿")
        compose.onNodeWithTag("agent_preview_content_text").performTextReplacement("尚未确认的编辑")
        compose.onNodeWithTag("agent_preview_cancel").performClick()
        waitForTagGone("agent_preview_content")
        assertEquals("已保存的章节正文", container.database.chapterDao().getById(testChapterId)?.content)
        assertEquals("新生成正文草稿", readPreviewMessage(validPreviewId).text)
    }

    @Test
    fun backgroundGenerationAsksInOrderAndDoesNotAskAgainAfterCancelOrConfirm() = runBlocking {
        val db = container.database
        val execution = AgentExecutionContext(testSessionId, testTaskId, 1L, bookId = testBookId)
        secondChapterId = db.chapterDao().insert(
            Chapter(bookId = testBookId, title = "第二章 · 待覆盖", content = "第二章原文")
        )
        // 模拟离开会话期间连续完成两次生成，进入界面时任务已完成，不触发后台恢复。
        val ids = db.withTransaction {
            val task = requireNotNull(db.agentTaskDao().getTask(testTaskId))
            db.agentTaskDao().updateTask(task.copy(status = AgentTaskStatus.RUNNING))
            val saved = listOf(testChapterId to "取消这一稿", secondChapterId to "确认写入下一稿").map { (id, text) ->
                val chapter = requireNotNull(db.chapterDao().getById(id))
                container.agentPreviewRepository.saveGeneratedContent(
                    execution, chapter, text, GeneratedContentWriteMode.ASK_IF_NOT_EMPTY
                ).messageId
            }
            db.agentTaskDao().updateTask(task)
            saved
        }
        compose.setContent {
            LianWenQiTheme(darkTheme = false) {
                if (showScreen.value) AgentChatScreen(onModeChange = {})
            }
        }
        screenMounted = true
        waitForTag("chapter-overwrite-dialog")
        compose.onNodeWithText("取消").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("第二章 · 待覆盖", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals("已保存的章节正文", db.chapterDao().getById(testChapterId)?.content)
        assertEquals(AgentGenerationAction.PREVIEW, readPreviewMessage(ids.first()).generationAction)
        compose.onNodeWithText("覆盖正文").performClick()
        waitForTagGone("chapter-overwrite-dialog")
        assertEquals("确认写入下一稿", db.chapterDao().getById(secondChapterId)?.content)
        assertEquals(AgentGenerationAction.WRITTEN, readPreviewMessage(ids.last()).generationAction)
        compose.runOnIdle { showScreen.value = false }
        compose.waitForIdle()
        compose.runOnIdle { showScreen.value = true }
        val firstTag = "agent_preview_button_${ids.first()}"
        waitForTag(firstTag)
        compose.onNodeWithTag("chapter-overwrite-dialog").assertDoesNotExist()
        compose.onNodeWithTag(firstTag).performScrollTo().performClick()
        waitForTag("agent_preview_content")
        compose.onNodeWithTag("agent_preview_content_text").assertTextContains("取消这一稿")
        compose.onNodeWithTag("chapter-overwrite-dialog").assertDoesNotExist()
        compose.onNodeWithTag("agent_preview_cancel").performClick()
        waitForTagGone("agent_preview_content")
        assertEquals("已保存的章节正文", db.chapterDao().getById(testChapterId)?.content)
        assertEquals("确认写入下一稿", db.chapterDao().getById(secondChapterId)?.content)
    }

    @Test
    fun rootNavigationDraftReaderReturnsToAgentWithToolbarWithoutChangingProgress() = runBlocking {
        exerciseRootNavigationDraftReader(systemBack = false)
    }

    @Test
    fun rootNavigationDraftReaderReturnsToAgentWithSystemBackWithoutChangingProgress() = runBlocking {
        exerciseRootNavigationDraftReader(systemBack = true)
    }

    private suspend fun exerciseRootNavigationDraftReader(systemBack: Boolean) {
        val originalMode = container.prefs.aiChatMode.first()
        val originalImmersive = container.prefs.readerImmersive.first()
        val previewTitle = "草稿阅读返回测试"
        val draftText = "仅草稿可见的正文：潮水退去，信笺最后一行终于显露。"
        validPreviewId = container.agentPreviewRepository.create(
            AgentExecutionContext(testSessionId, testTaskId, 1L, bookId = testBookId),
            AgentContentPreview(AgentContentPreviewType.CONTENT, previewTitle, draftText, testChapterId)
        )
        container.prefs.setAiChatMode(AgentChatMode.AGENT)
        container.prefs.setReaderImmersive(false)
        container.prefs.setReaderProgress(testBookId, testChapterId, 0.37f)
        val progressBefore = container.prefs.readerProgress(testBookId).first()
        try {
            mountRootNavigation()
            screenMounted = true
            compose.onNodeWithText("AI聊天").performClick()
            waitForAgentScreen()
            val tag = "agent_preview_button_$validPreviewId"
            waitForTag(tag)
            compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().performClick()
            compose.onNodeWithTag("agent_preview_open_reader").performClick()
            waitForTagGone("agent_preview_content")
            try {
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithText("仅草稿可见的正文", substring = true).fetchSemanticsNodes().isNotEmpty()
                }
            } finally {
                screenshot("root-navigation-reader-state")
                File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
                    "agent-flow-screenshots/root-navigation-reader-state.txt")
                    .writeText(compose.onRoot(useUnmergedTree = true).printToString())
            }
            compose.waitUntil(10_000) {
                compose.onAllNodesWithContentDescription("返回").fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitForIdle()
            compose.onNodeWithText("仅草稿可见的正文", substring = true).assertIsDisplayed()
            compose.onNodeWithContentDescription("返回").assertIsDisplayed()
            assertEquals("已保存的章节正文", container.database.chapterDao().getById(testChapterId)?.content)
            assertEquals(progressBefore, container.prefs.readerProgress(testBookId).first())
            if (systemBack) {
                assertTrue(InstrumentationRegistry.getInstrumentation().uiAutomation
                    .performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
            } else compose.onNodeWithContentDescription("返回").performClick()
            waitForAgentScreen()
            compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(FINAL_ANSWER).assertIsDisplayed()
            assertEquals(progressBefore, container.prefs.readerProgress(testBookId).first())
            assertEquals(draftText, readPreviewMessage(validPreviewId).text)
        } finally {
            container.prefs.setAiChatMode(originalMode)
            container.prefs.setReaderImmersive(originalImmersive)
        }
    }

    private fun mountRootNavigation() {
        compose.runOnUiThread {
            // 测试时钟的 ApplyingContinuationInterceptor 会干扰 Room 事务的线程恢复。
            // 根导航使用 Android 的真实 dispatcher/frame clock；本用例关闭动画，转场防护另有专用测试。
            val context = AndroidUiDispatcher.Main + object : MotionDurationScale {
                override val scaleFactor = 0f
            }
            val recomposer = Recomposer(context)
            rootRecomposer = recomposer
            rootCompositionScope = CoroutineScope(context + Job()).also { scope ->
                scope.launch { recomposer.runRecomposeAndApplyChanges() }
            }
            compose.activity.setContent(parent = recomposer) {
                LianWenQiTheme(darkTheme = false) {
                    if (showScreen.value) com.lianwenqi.app.ui.navigation.RootNavHost()
                }
            }
        }
    }

    private fun waitForAgentScreen() {
        compose.waitUntil(10_000) {
            val answerVisible = runCatching { compose.onNodeWithText(FINAL_ANSWER).assertIsDisplayed() }.isSuccess
            answerVisible && compose.onAllNodesWithContentDescription("返回").fetchSemanticsNodes().isEmpty()
        }
        compose.waitForIdle()
    }

    private fun readPreviewMessage(messageId: Long): AgentContentPreview = runBlocking {
        val message = requireNotNull(container.database.agentDao().getMessage(messageId))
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
        val directory = File(instrumentation.targetContext.filesDir, "agent-flow-screenshots")
        check(directory.isDirectory || directory.mkdirs())
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        val fileName = if (name.endsWith(".png")) name else "$name.png"
        File(directory, fileName).outputStream().use {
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
        private const val EDITED_CONTENT = "编辑后的正文草稿：潮声退去后，沈知微终于读懂旧信的最后一行。"
        private const val EDITED_IDENTITY = "守护渡口旧信的药师"
    }
}
