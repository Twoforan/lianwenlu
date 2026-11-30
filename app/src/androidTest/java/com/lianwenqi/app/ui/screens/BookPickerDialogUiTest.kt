package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import com.lianwenqi.app.ui.components.BookFormResult
import com.lianwenqi.app.ui.theme.AppTypography
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 使用内存书籍直接渲染选书弹窗，不读写用户书库。 */
@RunWith(AndroidJUnit4::class)
class BookPickerDialogUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val books = listOf(
        Book(id = 1, title = "山海远行", intro = "远行冒险", groupId = 10),
        Book(id = 2, title = "城市来信", intro = "都市日常", groupId = 20),
        Book(id = 3, title = "未归档故事", intro = "远行札记")
    )
    private val groups = listOf(BookGroup(id = 10, name = "奇幻分组"), BookGroup(id = 20, name = "都市分组"))
    private var selected: Long? = null
    private var dismissed = false
    private var created: BookFormResult? = null

    private fun showPicker(bookGroups: List<BookGroup> = groups) {
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                BookPickerDialog(
                    books = books,
                    groups = bookGroups,
                    selectedId = null,
                    onSelect = { selected = it },
                    onCreateBook = { created = it; 99L },
                    onPickCover = { _, _ -> },
                    onCreateGroup = { 0L },
                    onDismiss = { dismissed = true }
                )
            }
        }
    }

    private fun search(): SemanticsNodeInteraction =
        compose.onAllNodes(hasSetTextAction(), useUnmergedTree = true)[0]

    @Test
    fun groupsAndSearchFilterTogetherAndSelectingReturnsTheBook() {
        showPicker()
        compose.onAllNodesWithText("奇幻分组")[0].performClick()
        compose.onAllNodesWithText("山海远行")[0].assertIsDisplayed()
        compose.onAllNodesWithText("城市来信").assertCountEquals(0)
        compose.onAllNodesWithText("未归档故事").assertCountEquals(0)
        search().performTextReplacement("都市")
        compose.onNodeWithText("没有找到匹配的书籍").assertIsDisplayed()
        compose.onNodeWithText("全部书籍").performClick()
        compose.onAllNodesWithText("城市来信")[0].assertIsDisplayed()
        compose.onNodeWithContentDescription("清空搜索").performClick()
        compose.onNodeWithText("未分组").performClick()
        search().performTextReplacement("远行")
        compose.onAllNodesWithText("未归档故事")[0].assertIsDisplayed()
        saveDialogImage("book-picker-filter")
        compose.onAllNodesWithText("未归档故事")[0].performClick()
        compose.runOnIdle {
            assertEquals(3L, selected)
            assertTrue(dismissed)
        }
    }

    @Test
    fun noCustomGroupsStillShowsFilterTags() {
        showPicker(bookGroups = emptyList())
        compose.onNodeWithText("全部书籍").assertIsDisplayed()
        compose.onNodeWithText("未分组").performClick()
        compose.onAllNodesWithText("未归档故事")[0].assertIsDisplayed()
        compose.onAllNodesWithText("山海远行").assertCountEquals(0)
    }

    @Test
    fun createFormStaysInDialogAndCancelPreservesPickerState() {
        showPicker()
        search().performTextReplacement("山海")
        compose.onNodeWithText("新建书籍").performClick()
        // 覆盖表单必须属于选书窗口，不能落到 Activity 窗口而被选书窗口盖住。
        compose.onNode(hasText("书籍封面") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        saveDialogImage("book-picker-create")
        compose.onAllNodesWithText("取消")[1].performClick()
        search().assertTextContains("山海")
        compose.onAllNodesWithText("山海远行")[0].assertIsDisplayed()
        compose.onNodeWithText("新建书籍").performClick()
        compose.onAllNodes(hasSetTextAction(), useUnmergedTree = true)[1]
            .performTextReplacement("内存新书")
        compose.onNodeWithText("添加书籍").performClick()
        compose.runOnIdle {
            assertEquals("内存新书", created?.title)
            assertEquals(99L, selected)
            assertTrue(dismissed)
        }
    }

    @Test
    fun searchPlaceholderTextAndCaretShareAlignment() {
        showPicker()
        val hint = compose.onNodeWithText("搜索书名或简介", useUnmergedTree = true)
        val hintLayout = layout(hint)
        val field = search()
        val emptyLayout = layout(field)
        // 空行与中文字体回退在像素取整时允许 1px 差异。
        assertEquals(hintLayout.size.height.toFloat(), emptyLayout.size.height.toFloat(), 1.5f)
        assertEquals(hint.fetchSemanticsNode().boundsInRoot.center.y, field.fetchSemanticsNode().boundsInRoot.center.y, 1.5f)
        assertCaretCentered(emptyLayout, 0)
        field.performClick()
        field.performTextReplacement("搜索书名或简介")
        val filledLayout = layout(field)
        assertEquals(hintLayout.firstBaseline, filledLayout.firstBaseline, 1.5f)
        val longText = "长书名Mixed123".repeat(20)
        field.performTextReplacement(longText)
        val longLayout = layout(field)
        assertEquals(1, longLayout.lineCount)
        assertEquals(filledLayout.firstBaseline, longLayout.firstBaseline, 1.5f)
        assertCaretCentered(longLayout, longText.length)
        saveDialogImage("book-picker-search-caret")
        compose.onNodeWithContentDescription("清空搜索").performClick()
        assertEquals(emptyLayout.size.height, layout(field).size.height)
    }

    private fun layout(node: SemanticsNodeInteraction): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    private fun assertCaretCentered(layout: TextLayoutResult, offset: Int) {
        val line = layout.getLineForOffset(offset)
        val center = (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f
        assertEquals(center, layout.getCursorRect(offset).center.y, 1.5f)
    }

    private fun saveDialogImage(name: String) {
        val directory = InstrumentationRegistry.getInstrumentation().targetContext
            .getExternalFilesDir("ui-test-screenshots")!!
        directory.mkdirs()
        val bitmap = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
