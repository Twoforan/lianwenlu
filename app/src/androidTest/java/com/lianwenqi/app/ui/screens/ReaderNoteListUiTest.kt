package com.lianwenqi.app.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ReaderNote
import com.lianwenqi.app.data.entity.Volume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReaderNoteListUiTest {
    @get:Rule val compose = createComposeRule()

    private val first = ReaderNote(
        id = 11L, bookId = 1L, chapterId = 2L, characterOffset = 60,
        content = "雨打在窗上。", note = "伏笔", createdAt = 2000L
    )
    private val second = first.copy(
        id = 12L, chapterId = 1L, characterOffset = 0, content = "风停了。", note = "转折", createdAt = 1000L
    )
    private var selected: ReaderNote? = null
    private var edited: ReaderNote? = null
    private var deleted: ReaderNote? = null

    @Test fun notesFollowReadingOrderAndRouteEditJumpAndDeleteToTheRightNote() {
        showPanel(listOf(second, first))
        compose.onNodeWithText("笔记").performClick().assertIsSelected()
        compose.onNodeWithContentDescription("当前章节").assertIsDisplayed()
        fun top(note: ReaderNote) = compose.onNodeWithText(note.note).fetchSemanticsNode().boundsInRoot.top
        assertTrue(top(first) < top(second))
        compose.onNodeWithText(first.note).performClick()
        compose.runOnIdle {
            assertEquals(first, edited)
            assertNull(selected)
        }
        compose.onNodeWithText(first.note).performTouchInput { longClick() }
        compose.runOnIdle { assertEquals(first, selected) }
        compose.onNodeWithText("正序").performClick()
        assertTrue(top(second) < top(first))
        compose.onAllNodesWithContentDescription("笔记操作")[0].performClick()
        compose.onNodeWithText("跳转到原文").performClick()
        compose.runOnIdle { assertEquals(second, selected) }
        compose.onAllNodesWithContentDescription("笔记操作")[1].performClick()
        compose.onNodeWithText("删除笔记").performClick()
        compose.runOnIdle { assertEquals(first, deleted) }
        compose.onNodeWithText("书签").performClick().assertIsSelected()
        compose.onNodeWithText("暂无书签").assertIsDisplayed()
        compose.onNodeWithText(first.note).assertDoesNotExist()
    }

    @Test fun emptyNotesExplainHowToAddOne() {
        showPanel(emptyList())
        compose.onNodeWithText("笔记").performClick()
        compose.onNodeWithText("暂无笔记").assertIsDisplayed()
        compose.onNodeWithText("长按正文", substring = true).assertIsDisplayed()
    }

    @Test fun draftPreviewHidesBothBookmarksAndNotes() {
        showPanel(listOf(first), bookmarksEnabled = false)
        compose.onNodeWithText("章节目录").assertIsDisplayed()
        compose.onNodeWithText("书签").assertDoesNotExist()
        compose.onNodeWithText("笔记").assertDoesNotExist()
        compose.onNodeWithText(first.note).assertDoesNotExist()
    }

    private fun showPanel(notes: List<ReaderNote>, bookmarksEnabled: Boolean = true) {
        var descending by mutableStateOf(false)
        compose.setContent {
            MaterialTheme {
                ReaderCatalogPanel(
                    book = Book(id = 1L, title = "旧事"),
                    chapters = listOf(
                        Chapter(id = 1L, bookId = 1L, volumeId = 1L, title = "云开"),
                        Chapter(id = 2L, bookId = 1L, volumeId = 2L, title = "夜雨")
                    ),
                    volumes = listOf(Volume(1L, 1L, "下卷", 1), Volume(2L, 1L, "上卷", 0)),
                    currentId = 2L, wordCounts = emptyMap(), descending = descending,
                    onToggleOrder = { descending = !descending }, onSelect = {}, onDismiss = {},
                    bookmarksEnabled = bookmarksEnabled, notes = notes, onSelectNote = { selected = it },
                    onEditNote = { edited = it }, onDeleteNote = { deleted = it }
                )
            }
        }
    }
}
