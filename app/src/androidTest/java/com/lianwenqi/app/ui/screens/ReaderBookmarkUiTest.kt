package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ReaderBookmark
import com.lianwenqi.app.data.entity.Volume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class ReaderBookmarkUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun addingPrefillsTheVisibleTextAndAllowsAnOptionalNoteAndEditedExcerpt() {
        var saved: Pair<String, String>? = null
        compose.setContent {
            MaterialTheme {
                ReaderBookmarkDialog(
                    initialContent = "当前页的正文", saving = false, error = null,
                    onSave = { note, content -> saved = note to content }, onDismiss = {}
                )
            }
        }
        compose.onNodeWithContentDescription("书签内容").assertIsDisplayed().performTextReplacement("自己编辑的摘录")
        compose.onNode(hasText("添加书签") and hasClickAction()).performScrollTo().performClick()
        compose.runOnIdle { assertEquals("" to "自己编辑的摘录", saved) }
        compose.onNodeWithContentDescription("书签备注，可留空").performScrollTo().performTextReplacement("转折点")
        compose.onNode(hasText("添加书签") and hasClickAction()).performScrollTo().performClick()
        compose.runOnIdle { assertEquals("转折点" to "自己编辑的摘录", saved) }
    }

    @Test
    fun editKeepsTheExistingValuesAndRejectsAnEmptyExcerpt() {
        var saved: Pair<String, String>? = null
        compose.setContent {
            MaterialTheme {
                ReaderBookmarkDialog(
                    bookmark = bookmark(1L, "原备注", "原内容"), initialContent = "当前页面已不同",
                    saving = false, error = "保存失败，请重试",
                    onSave = { note, content -> saved = note to content }, onDismiss = {}
                )
            }
        }
        compose.onNodeWithText("编辑书签").assertIsDisplayed()
        compose.onNodeWithText("原内容").assertIsDisplayed()
        compose.onNodeWithText("保存失败，请重试").assertIsDisplayed()
        compose.onNodeWithContentDescription("书签内容").performTextReplacement("  ")
        compose.onNodeWithText("保存修改").assertIsNotEnabled()
        compose.runOnIdle { assertNull(saved) }
    }

    @Test
    fun catalogSwitchesToBookmarksAndSortingAndMenusPreserveBookmarkIdentity() {
        var selected: Long? = null
        var edited: Long? = null
        var deleted: Long? = null
        var descending by mutableStateOf(false)
        val bookmarks = listOf(bookmark(2L, "后备注", "后摘录", 40), bookmark(1L, "前备注", "前摘录", 0))
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(440.dp, 800.dp)) {
                    ReaderCatalogPanel(
                        book = Book(id = 1L, title = "书本名"), chapters = chapters,
                        volumes = listOf(Volume(1L, 1L, "第一卷")), currentId = 1L,
                        wordCounts = mapOf(1L to 100), descending = descending,
                        onToggleOrder = { descending = !descending }, onSelect = {}, onDismiss = {},
                        bookmarks = bookmarks, onSelectBookmark = { selected = it.id },
                        onEditBookmark = { edited = it.id }, onDeleteBookmark = { deleted = it.id }
                    )
                }
            }
        }
        compose.onNodeWithText("目录").assertIsSelected()
        compose.onNodeWithText("书签").performClick().assertIsSelected()
        compose.onNodeWithText("书籍详情").assertIsDisplayed()
        val firstTop = compose.onNodeWithText("前摘录").fetchSemanticsNode().boundsInRoot.top
        val laterTop = compose.onNodeWithText("后摘录").fetchSemanticsNode().boundsInRoot.top
        org.junit.Assert.assertTrue(firstTop < laterTop)
        compose.onNodeWithText("前摘录").performClick()
        compose.runOnIdle { assertEquals(1L, selected) }
        compose.onNodeWithText("正序").performClick()
        val firstReversed = compose.onNodeWithText("前摘录").fetchSemanticsNode().boundsInRoot.top
        val laterReversed = compose.onNodeWithText("后摘录").fetchSemanticsNode().boundsInRoot.top
        org.junit.Assert.assertTrue(laterReversed < firstReversed)
        compose.onAllNodesWithContentDescription("书签操作")[0].performClick()
        compose.onNodeWithText("编辑书签").performClick()
        compose.runOnIdle { assertEquals(2L, edited) }
        compose.onAllNodesWithContentDescription("书签操作")[1].performClick()
        compose.onNodeWithText("删除书签").performClick()
        compose.runOnIdle { assertEquals(1L, deleted) }
    }

    private val chapters = listOf(Chapter(id = 1L, bookId = 1L, volumeId = 1L, title = "第一章"))

    private fun bookmark(id: Long, note: String, content: String, offset: Int = 0) = ReaderBookmark(
        id = id, bookId = 1L, chapterId = 1L, characterOffset = offset,
        fraction = 0f, note = note, content = content, createdAt = id
    )
}
