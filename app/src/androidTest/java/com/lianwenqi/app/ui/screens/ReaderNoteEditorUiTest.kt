package com.lianwenqi.app.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.entity.ReaderNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderNoteEditorUiTest {
    @get:Rule val compose = createComposeRule()
    private val note = ReaderNote(id = 1L, bookId = 2L, chapterId = 3L, characterOffset = 7,
        content = "小舟靠岸", note = "前一条想法")
    private val recent = note.copy(id = 2L, color = 0xFF3B82F6.toInt(), style = "dashed", note = "别处的想法")
    private val saved = mutableListOf<ReaderNote>()
    private val removed = mutableListOf<ReaderNote>()

    @Test fun paletteCanBeRefinedAndRecentStyleNeverCopiesAnotherExcerptOrRemark() {
        show(quick = false)
        compose.onNodeWithText(note.content).assertIsDisplayed()
        val red = compose.onNodeWithContentDescription("笔记颜色 #F44848")
        red.performTouchInput { longClick() }
        compose.onNodeWithTag("reader-color-picker-dialog").assertIsDisplayed()
        compose.onNodeWithText("确定").performClick()
        red.assertIsSelected()
        compose.onNodeWithText("最近").performClick()
        compose.onNodeWithTag("reader-note-recent-dashed-" + recent.color).performClick().assertIsSelected()
        compose.runOnIdle { assertTrue(saved.isEmpty()) }
        compose.onNodeWithText("保存").performClick()
        compose.onNodeWithTag("reader-note-editor").assertDoesNotExist()
        assertEquals(listOf(note.copy(color = recent.color, style = recent.style)), saved)
    }

    @Test fun quickDeleteCanBeCancelledAndThenConfirmed() {
        show(quick = true)
        compose.onNodeWithContentDescription("删除笔记").performClick()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithTag("reader-note-editor").assertIsDisplayed()
        assertTrue(removed.isEmpty())
        compose.onNodeWithContentDescription("删除笔记").performClick()
        compose.onNodeWithText("删除").performClick()
        compose.onNodeWithTag("reader-note-editor").assertDoesNotExist()
        assertEquals(listOf(note), removed)
        assertTrue(saved.isEmpty())
    }

    @Test fun cancelCatalogEditLeavesOriginalIntact() {
        show(quick = false)
        compose.onNodeWithTag("reader-note-style-foreground").performScrollTo().performClick()
        compose.onNodeWithTag("reader-note-input").performTextReplacement("未保存的修改")
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithTag("reader-note-editor").assertDoesNotExist()
        assertTrue(saved.isEmpty() && removed.isEmpty())
    }

    private fun show(quick: Boolean) {
        compose.setContent {
            val scope = rememberCoroutineScope()
            var open by remember { mutableStateOf(true) }
            val editor = remember {
                ReaderNoteEditor(note, if (quick) Rect.Zero else null, scope,
                    save = { saved += it; it }, delete = { removed += it }, close = { open = false })
            }
            if (open) MaterialTheme { ReaderNoteEditorDialog(editor, listOf(recent, note)) }
        }
    }
}
