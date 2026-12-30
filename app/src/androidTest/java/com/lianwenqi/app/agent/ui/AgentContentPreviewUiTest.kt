package com.lianwenqi.app.agent.ui

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.agent.data.entity.AgentMessage
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentMessageRole
import com.lianwenqi.app.agent.preview.AgentContentPreview
import com.lianwenqi.app.agent.preview.AgentContentPreviewType
import com.lianwenqi.app.agent.preview.AgentPreviewOutlineItem
import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.decodeOutlineFields
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.ui.theme.AppTypography
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 真实预览组件的交互回归；截图写入 app externalFilesDir/agent-preview-review。 */
@RunWith(AndroidJUnit4::class)
class AgentContentPreviewUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun threePreviewButtonsStayBelowAssistantCardAsIndependentControls() {
        val previews = listOf(synopsis(), content(), outline())
        val entries = previews.mapIndexed { index, preview -> AgentPreviewEntry(index.toLong() + 1L, preview) }
        val clicked = mutableListOf<Long>()
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                Column(Modifier.fillMaxWidth()) {
                    Box(Modifier.testTag("assistant_card")) {
                        AssistantReply()
                    }
                    AgentContentPreviewButtons(entries) { clicked += it }
                }
            }
        }
        val reply = compose.onNodeWithTag("assistant_card").fetchSemanticsNode().boundsInRoot
        val buttons = entries.map {
            compose.onNodeWithTag("agent_preview_button_${it.messageId}").assertIsDisplayed()
        }
        val bounds = buttons.map { it.fetchSemanticsNode().boundsInRoot }
        bounds.forEach { button ->
            assertTrue(button.top >= reply.bottom)
            assertEquals(bounds.first().top, button.top, 1f)
            assertEquals(bounds.first().bottom, button.bottom, 1f)
        }
        bounds.zipWithNext { previous, next -> assertTrue(previous.right < next.left) }
        buttons.forEach { it.performClick() }
        compose.runOnIdle { assertEquals(entries.map { it.messageId }, clicked) }
        screenshot("three-independent-buttons")
    }

    @Test
    fun unavailableChapterExplainsLegacyDraftAndBothBackPathsKeepInputAndScroll() {
        var retainedScroll: ScrollState? = null
        var mounts = 0
        var disposals = 0
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                var opened by remember { mutableStateOf(false) }
                var input by remember { mutableStateOf("返回后保留这段未发送输入") }
                val scroll = rememberScrollState()
                retainedScroll = scroll
                DisposableEffect(Unit) { mounts++; onDispose { disposals++ } }
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).verticalScroll(scroll).testTag("retained_chat")) {
                        repeat(30) { Text("已存在的对话消息 $it", Modifier.padding(16.dp)) }
                        Text("聊天底部锚点", Modifier.testTag("chat_anchor"))
                    }
                    AgentContentPreviewButton(1L, content()) { opened = true }
                    OutlinedTextField(input, { input = it },
                        modifier = Modifier.fillMaxWidth().testTag("retained_input"))
                }
                if (opened) AgentChapterPreviewStatus(
                    title = content().title,
                    loading = false,
                    error = "这份历史草稿未关联章节，请先将正文保存到书籍后再预览。",
                    onDismiss = { opened = false }
                )
            }
        }
        compose.onNodeWithTag("chat_anchor").performScrollTo()
        var scrollBefore = 0
        compose.runOnIdle { scrollBefore = requireNotNull(retainedScroll).value }
        compose.onNodeWithTag("agent_preview_button_1").performClick()
        compose.onNodeWithTag("agent_chapter_preview_status").assertIsDisplayed()
        compose.onNodeWithTag("agent_chapter_preview_status_text").assertTextContains("历史草稿未关联章节", substring = true)
        compose.onNodeWithText("这是仅在预览中的草稿首段", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("agent_chapter_preview").assertDoesNotExist()
        screenshot("chapter-unavailable-status")
        compose.onNodeWithTag("agent_chapter_preview_close").performClick()
        compose.onNodeWithTag("agent_chapter_preview_status").assertDoesNotExist()
        compose.onNodeWithTag("retained_input").assertTextContains("返回后保留这段未发送输入")
        compose.runOnIdle {
            assertEquals(scrollBefore, requireNotNull(retainedScroll).value)
            assertEquals(1, mounts)
            assertEquals(0, disposals)
        }
        compose.onNodeWithTag("agent_preview_button_1").performClick()
        compose.onNodeWithTag("agent_chapter_preview_status").assertIsDisplayed()
        assertTrue(InstrumentationRegistry.getInstrumentation().uiAutomation
            .performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("agent_chapter_preview_status").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("retained_input").assertTextContains("返回后保留这段未发送输入")
        compose.runOnIdle {
            assertEquals(scrollBefore, requireNotNull(retainedScroll).value)
            assertEquals(0, disposals)
        }
    }

    @Test
    fun chapterOpeningStatusOnlyShowsPersistenceCheckWithoutASecondReader() {
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                AgentChapterPreviewStatus(content().title, loading = true, error = null, onDismiss = {})
            }
        }
        compose.onNodeWithText("正在打开本章").assertIsDisplayed()
        compose.onNodeWithTag("agent_chapter_preview_status_text").assertTextEquals("正在核对已保存的正文…")
        compose.onNodeWithTag("agent_chapter_preview").assertDoesNotExist()
    }

    @Test
    fun contentDraftDialogIsEditableAndSeparatesReaderPreviewFromExplicitWrite() {
        val opened = mutableListOf<AgentContentPreview>()
        val written = mutableListOf<AgentContentPreview>()
        val initial = content().copy(chapterId = 42L, text = "原始正文草稿")
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                AgentContentPreviewDialog(
                    preview = initial,
                    saving = false,
                    error = null,
                    onSave = {},
                    onWriteChapter = { written += it },
                    onPreviewChapter = { opened += it },
                    onDismiss = {}
                )
            }
        }
        compose.onNodeWithText("正文预览").assertIsDisplayed()
        compose.onNodeWithTag("agent_preview_content_text")
            .performTextReplacement("编辑后的正文草稿，预览不会直接写入本章。")
        compose.onNodeWithTag("agent_preview_content_text")
            .assertTextContains("编辑后的正文草稿", substring = true)
        compose.runOnIdle {
            assertTrue(opened.isEmpty())
            assertTrue(written.isEmpty())
        }
        screenshot("agent-content-draft-dialog.png")

        compose.onNodeWithTag("agent_preview_open_reader").performClick()
        compose.runOnIdle {
            assertEquals(1, opened.size)
            assertEquals("编辑后的正文草稿，预览不会直接写入本章。", opened.single().text)
            assertTrue(written.isEmpty())
        }
        compose.onNodeWithTag("agent_preview_write_chapter").performClick()
        compose.runOnIdle {
            assertEquals(1, written.size)
            assertEquals(opened.single().text, written.single().text)
            assertEquals(42L, written.single().chapterId)
        }
    }

    @Test
    fun outlineCategoriesAndStructuredFieldsEditLocallyUntilOuterSave() {
        var saved: AgentContentPreview? = null
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                AgentContentPreviewDialog(outline(), false, null, onSave = { saved = it }, onDismiss = {})
            }
        }
        compose.onNodeWithTag("agent_preview_category_CHARACTER").performClick()
        compose.onNodeWithTag("agent_preview_outline_item_0").assertIsDisplayed()
        compose.onNodeWithTag("agent_preview_outline_item_1").assertDoesNotExist()
        compose.onNodeWithContentDescription("移动到其他分类").assertIsDisplayed()
        compose.onNodeWithContentDescription("删除大纲条目").assertIsDisplayed()
        compose.onNodeWithText("常驻化").assertIsDisplayed()
        compose.onNodeWithText("可更新").assertIsDisplayed()
        compose.onNodeWithContentDescription("编辑大纲条目").performClick()
        compose.onNodeWithTag("agent_preview_outline_field_1").performTextReplacement("新的药师身份")
        screenshot("outline-edit-structured-field")
        compose.onNodeWithTag("agent_preview_outline_edit_apply").performClick()
        compose.onNodeWithText("新的药师身份").assertIsDisplayed()
        compose.runOnIdle { assertNull(saved) }
        compose.onNodeWithTag("agent_preview_category_WORLD").performClick()
        compose.onNodeWithTag("agent_preview_outline_item_1").assertIsDisplayed()
        compose.onNodeWithTag("agent_preview_category_all").performClick()
        screenshot("outline-categories-and-cards")
        compose.onNodeWithTag("agent_preview_save").performClick()
        compose.runOnIdle {
            val result = requireNotNull(saved)
            assertEquals("沈知微", result.outlineItems[0].title)
            assertEquals("新的药师身份", decodeOutlineFields(result.outlineItems[0].content)[1].second)
            assertEquals("旧城建立在潮水退去后露出的石阶上。", result.outlineItems[1].content)
        }
    }

    @Test
    fun legacyOutlineTextCanBeEditedAndNodeCancelKeepsPreviousText() {
        var saved: AgentContentPreview? = null
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                AgentContentPreviewDialog(outline(), false, null, onSave = { saved = it }, onDismiss = {})
            }
        }
        compose.onNodeWithTag("agent_preview_category_WORLD").performClick()
        compose.onNodeWithContentDescription("编辑大纲条目").performClick()
        compose.onNodeWithTag("agent_preview_outline_field_1").performTextReplacement("临时取消的内容")
        compose.onNodeWithTag("agent_preview_outline_edit_cancel").performClick()
        compose.onNodeWithContentDescription("编辑大纲条目").performClick()
        compose.onNodeWithTag("agent_preview_outline_field_1")
            .assertTextContains("旧城建立在潮水退去后露出的石阶上。")
            .performTextReplacement("旧城的石阶会随潮汐移动。")
        compose.onNodeWithTag("agent_preview_outline_edit_apply").performClick()
        compose.onNodeWithTag("agent_preview_save").performClick()
        compose.runOnIdle { assertEquals("旧城的石阶会随潮汐移动。", saved?.outlineItems?.get(1)?.content) }
    }

    @Test
    fun synopsisCancelDiscardsDraftAndSaveReturnsEditedPreview() {
        var saved: AgentContentPreview? = null
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                var opened by remember { mutableStateOf(true) }
                AgentContentPreviewButton(2L, synopsis()) { opened = true }
                if (opened) AgentContentPreviewDialog(synopsis(), false, null,
                    onSave = { saved = it; opened = false }, onDismiss = { opened = false })
            }
        }
        compose.onNodeWithTag("agent_preview_synopsis_text").performTextReplacement("这段修改将被取消")
        compose.onNodeWithTag("agent_preview_cancel").performClick()
        compose.runOnIdle { assertNull(saved) }
        compose.onNodeWithTag("agent_preview_button_2").performClick()
        compose.onNodeWithTag("agent_preview_synopsis_text").assertTextContains("原始章节梗概")
            .performTextReplacement("主角循着旧信来到渡口，在潮汐退去前找到失踪的同伴。")
        screenshot("synopsis-editable")
        compose.onNodeWithTag("agent_preview_save").performClick()
        compose.runOnIdle {
            assertEquals("主角循着旧信来到渡口，在潮汐退去前找到失踪的同伴。", saved?.text)
        }
    }

    @Test
    fun boundSynopsisPreviewWritesOrConfirmsBeforeClearingItsChapter() {
        val initial = synopsis().copy(chapterId = 42L)
        var deleted: AgentContentPreview? = null
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                var opened by remember { mutableStateOf(true) }
                if (opened) AgentContentPreviewDialog(
                    preview = initial,
                    saving = false,
                    error = null,
                    onSave = {},
                    onDismiss = { opened = false },
                    subtitle = "《书名》·第一卷·第一章",
                    onDeleteSynopsis = { deleted = it; opened = false },
                    onWriteSynopsis = {}
                )
            }
        }
        compose.onNodeWithText("梗概预览").assertIsDisplayed()
        compose.onNodeWithText("《书名》·第一卷·第一章").assertIsDisplayed()
        compose.onNodeWithTag("agent_preview_synopsis_count").assertTextContains("字数：", substring = true)
        compose.onNodeWithTag("agent_preview_write_synopsis").assertIsDisplayed()
        compose.onNodeWithTag("agent_preview_delete_synopsis").performClick()
        compose.onNodeWithText("删除章节梗概").assertIsDisplayed()
        compose.runOnIdle { assertNull(deleted) }
        compose.onNodeWithText("删除").performClick()
        compose.runOnIdle {
            assertEquals(42L, deleted?.chapterId)
            assertEquals(initial.text, deleted?.text)
        }
        compose.onNodeWithText("梗概预览").assertDoesNotExist()
    }

    @Test
    fun boundSynopsisPreviewWritesEditedTextToItsChapter() {
        val initial = synopsis().copy(chapterId = 42L)
        var written: AgentContentPreview? = null
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                AgentContentPreviewDialog(
                    preview = initial,
                    saving = false,
                    error = null,
                    onSave = {},
                    onDismiss = {},
                    subtitle = "《书名》·第一卷·第一章",
                    onDeleteSynopsis = {},
                    onWriteSynopsis = { written = it }
                )
            }
        }
        compose.onNodeWithTag("agent_preview_synopsis_text")
            .performTextReplacement("编辑后直接写入本章的梗概")
        compose.onNodeWithTag("agent_preview_synopsis_count").assertTextContains("字数：", substring = true)
        compose.onNodeWithTag("agent_preview_write_synopsis").performClick()
        compose.runOnIdle {
            assertEquals("编辑后直接写入本章的梗概", written?.text)
            assertEquals(42L, written?.chapterId)
        }
    }

    @Test
    fun saveFailureKeepsEditedDraftForRetry() {
        val attempts = mutableListOf<AgentContentPreview>()
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                var error by remember { mutableStateOf<String?>(null) }
                AgentContentPreviewDialog(synopsis(), false, error,
                    onSave = { attempts += it; error = "保存失败，请重试" }, onDismiss = {})
            }
        }
        compose.onNodeWithTag("agent_preview_synopsis_text").performTextReplacement("失败后也要保留的梗概草稿")
        compose.onNodeWithTag("agent_preview_save").performClick()
        compose.onNodeWithTag("agent_preview_error").assertTextEquals("保存失败，请重试")
        compose.onNodeWithTag("agent_preview_synopsis_text").assertTextContains("失败后也要保留的梗概草稿")
        screenshot("synopsis-save-error-keeps-draft")
        compose.onNodeWithTag("agent_preview_save").performClick()
        compose.runOnIdle {
            assertEquals(2, attempts.size)
            assertTrue(attempts.all { it.text == "失败后也要保留的梗概草稿" })
        }
    }

    @androidx.compose.runtime.Composable
    private fun AssistantReply() {
        AgentMessageRow(
            message = AgentMessage(id = 10, sessionId = 1, role = AgentMessageRole.ASSISTANT,
                kind = AgentMessageKind.FINAL_ANSWER, content = "已生成三份草稿，请从下方按钮分别打开。", sequence = 0),
            editable = false, editing = false, draft = "", onDraftChange = {}, onCopy = {},
            onStartEdit = {}, onCancelEdit = {}, onRegenerate = {}, onSubmitEdit = {}, chatStyle = true
        )
    }

    private fun content() = AgentContentPreview(
        type = AgentContentPreviewType.CONTENT, title = "第一章 · 潮汐旧信",
        text = "这是仅在预览中的草稿首段。\n" +
            (1..80).joinToString("\n") { "第${it}段：潮声从石阶尽头传来，沈知微握紧旧信，朝着渡口的灯火走去。" } +
            "\n草稿末段标记。"
    )

    private fun synopsis() = AgentContentPreview(
        type = AgentContentPreviewType.SYNOPSIS, title = "第一章梗概", text = "原始章节梗概"
    )

    private fun outline() = AgentContentPreview(
        type = AgentContentPreviewType.OUTLINE, title = "潮汐旧信 · 大纲",
        outlineItems = listOf(
            AgentPreviewOutlineItem("CHARACTER", "沈知微", encodeOutlineFields(listOf(
                OUTLINE_HEAD_LABEL to "沈知微", "身份" to "旧城药师", "经历" to "循着旧信寻找失踪同伴。"
            ))),
            AgentPreviewOutlineItem("WORLD", "潮汐旧城", "旧城建立在潮水退去后露出的石阶上。")
        )
    )

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.filesDir, "agent-flow-screenshots")
        check(directory.isDirectory || directory.mkdirs())
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(directory, "$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        bitmap.recycle()
    }
}
