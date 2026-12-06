package com.lianwenqi.app.agent.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.agent.preview.AgentContentPreview
import com.lianwenqi.app.agent.preview.AgentContentPreviewType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AgentChapterContentPreviewUiTest {
    @get:Rule val compose = createComposeRule()

    private val preview = AgentContentPreview(
        type = AgentContentPreviewType.CONTENT,
        title = "第一章",
        text = "这次生成的正文草稿仍可继续预览和写入。",
        chapterId = 42L
    )

    @Test
    fun deleteRequiresConfirmationAndClearsOnlyOnceWhileKeepingEditedDraft() {
        val editedText = "确认清空章节后仍要保留的未写入编辑。"
        var current by mutableStateOf(preview)
        val deleted = mutableListOf<AgentContentPreview>()
        var opened = 0
        var written = 0
        var saved = 0
        compose.setContent {
            MaterialTheme {
                AgentContentPreviewDialog(
                    preview = current, saving = false, error = null,
                    subtitle = "《书名》·第一卷·第一章",
                    onSave = { saved++ }, onWriteChapter = { written++ },
                    onPreviewChapter = { opened++ },
                    onDeleteChapterContent = {
                        deleted += it
                        current = current.copy(sourceContentHash =
                            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855")
                    },
                    onDismiss = {}
                )
            }
        }
        compose.onNodeWithText("正文预览").assertIsDisplayed()
        compose.onNodeWithText("写入正文").assertIsDisplayed()
        compose.onNodeWithTag("agent_preview_content_subtitle")
            .assertTextContains("《书名》·第一卷·第一章")
        compose.onNodeWithTag("agent_preview_content_count").assertTextContains("字数：${preview.text.length}")
        val reader = compose.onNodeWithTag("agent_preview_open_reader").fetchSemanticsNode().boundsInRoot
        val clear = compose.onNodeWithTag("agent_preview_delete_content").fetchSemanticsNode().boundsInRoot
        assertEquals(reader.top, clear.top, 1f)
        compose.onNodeWithTag("agent_preview_content_text").performTextReplacement(editedText)
        compose.onNodeWithTag("agent_preview_delete_content").performClick()
        compose.onNodeWithText("删除章节正文").assertIsDisplayed()
        compose.onNodeWithText("确认后将清空本章已保存正文，保留本次草稿。取消或关闭预览无法撤销此次清空。")
            .assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(0, deleted.size)
            assertEquals(0, opened)
            assertEquals(0, written)
            assertEquals(0, saved)
        }
        // 同一帧内重复确认也只能消费一次，不能依赖父页面稍后更新 saving。
        compose.onNodeWithText("清空正文").performSemanticsAction(SemanticsActions.OnClick) { confirm ->
            confirm()
            confirm()
        }
        compose.runOnIdle {
            assertEquals(listOf(preview.copy(text = editedText)), deleted)
            assertEquals(0, opened)
            assertEquals(0, written)
            assertEquals(0, saved)
        }
        compose.onNodeWithText("删除章节正文").assertDoesNotExist()
        compose.onNodeWithTag("agent_preview_content_text").assertTextContains(editedText)
    }

    @Test
    fun cancelAndBackDismissalDoNotClearOrDiscardEditedDraft() {
        val editedText = "取消确认和返回关闭后仍保留的编辑。"
        var deleted = 0
        compose.setContent {
            MaterialTheme {
                var opened by remember { mutableStateOf(true) }
                if (opened) AgentContentPreviewDialog(
                    preview = preview, saving = false, error = null,
                    onSave = {}, onWriteChapter = {}, onPreviewChapter = {},
                    onDeleteChapterContent = { deleted++ }, onDismiss = { opened = false }
                )
            }
        }
        compose.onNodeWithTag("agent_preview_content_text").performTextReplacement(editedText)
        compose.onNodeWithTag("agent_preview_delete_content").performClick()
        compose.onNodeWithText("删除章节正文").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, deleted) }
        compose.onNode(hasText("取消") and !hasTestTag("agent_preview_cancel")).performClick()
        compose.onNodeWithText("删除章节正文").assertDoesNotExist()
        compose.onNodeWithTag("agent_preview_content_text").assertTextContains(editedText)
        compose.runOnIdle { assertEquals(0, deleted) }

        compose.onNodeWithTag("agent_preview_delete_content").performClick()
        compose.onNodeWithText("删除章节正文").assertIsDisplayed()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("删除章节正文").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("agent_preview_content_text").assertTextContains(editedText)
        compose.onNodeWithTag("agent_preview_content_close").performClick()
        compose.onNodeWithTag("agent_preview_content_dialog").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, deleted) }
    }

    @Test
    fun pendingConfirmationCannotClearWhileSaving() {
        var busy by mutableStateOf(false)
        var deleted = 0
        compose.setContent {
            MaterialTheme {
                AgentContentPreviewDialog(
                    preview = preview, saving = busy, error = null,
                    onSave = {}, onWriteChapter = {}, onPreviewChapter = {},
                    onDeleteChapterContent = { deleted++ }, onDismiss = {}
                )
            }
        }
        compose.onNodeWithTag("agent_preview_delete_content").performClick()
        compose.onNodeWithText("删除章节正文").assertIsDisplayed()
        compose.runOnIdle { busy = true }
        compose.onNodeWithText("清空正文").assertIsNotEnabled().performClick()
        compose.runOnIdle { assertEquals(0, deleted) }
        compose.onNode(hasText("取消") and !hasTestTag("agent_preview_cancel")).performClick()
        compose.onNodeWithText("删除章节正文").assertDoesNotExist()
        compose.onNodeWithTag("agent_preview_content_text").assertTextContains(preview.text)
    }

    @Test
    fun legacyChapterAndBusyStateDisableMutatingAndReaderActions() {
        var current by mutableStateOf(preview.copy(chapterId = null))
        var busy by mutableStateOf(false)
        var deleted = 0
        compose.setContent {
            MaterialTheme {
                AgentContentPreviewDialog(
                    preview = current, saving = busy, error = null,
                    onSave = {}, onWriteChapter = {}, onPreviewChapter = {},
                    onDeleteChapterContent = { deleted++ }, onDismiss = {}
                )
            }
        }
        listOf("agent_preview_delete_content", "agent_preview_write_chapter", "agent_preview_open_reader")
            .forEach { compose.onNodeWithTag(it).assertIsNotEnabled() }
        compose.runOnIdle { current = preview; busy = true }
        listOf("agent_preview_delete_content", "agent_preview_write_chapter", "agent_preview_open_reader",
            "agent_preview_cancel", "agent_preview_content_close")
            .forEach { compose.onNodeWithTag(it).assertIsNotEnabled() }
        compose.onNodeWithTag("agent_preview_delete_content").performClick()
        compose.runOnIdle { assertEquals(0, deleted) }
    }
}
