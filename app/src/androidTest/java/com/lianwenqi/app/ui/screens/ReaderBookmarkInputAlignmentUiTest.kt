package com.lianwenqi.app.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.entity.ReaderBookmark
import com.lianwenqi.app.ui.theme.AppTypography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Measures the production dialog only; no books, preferences, files or device settings are written. */
@RunWith(AndroidJUnit4::class)
class ReaderBookmarkInputAlignmentUiTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var focusManager: FocusManager

    @Test
    fun addingDialogAlignsChineseHintsAndCaretsInBothFields() {
        showDialog(bookmark = null)
        checkFields()
    }

    @Test
    fun editingDialogAlignsChineseHintsAndCaretsAfterClearingExistingValues() {
        showDialog(
            bookmark = ReaderBookmark(
                id = 1L, bookId = 1L, chapterId = 1L, characterOffset = 4,
                fraction = .5f, note = "原有备注", content = "原有摘录\n原有第二行内容", createdAt = 1L
            )
        )
        checkFields()
    }

    private fun showDialog(bookmark: ReaderBookmark?) {
        compose.setContent {
            // Use the app typography so the hint cannot silently inherit unrelated text metrics.
            MaterialTheme(typography = AppTypography) {
                focusManager = LocalFocusManager.current
                ReaderBookmarkDialog(
                    bookmark = bookmark,
                    initialContent = "当前页预填内容",
                    saving = false,
                    error = null,
                    onSave = { _, _ -> },
                    onDismiss = {}
                )
            }
        }
    }

    private fun checkFields() {
        checkField(label = "书签备注，可留空", hintText = "例如：转折点", singleLine = true)
        checkField(label = "书签内容", hintText = "回显当前页内容也可以自己编辑", singleLine = false)
    }

    private fun checkField(label: String, hintText: String, singleLine: Boolean) {
        val input = compose.onNodeWithContentDescription(label, useUnmergedTree = true)
        input.performScrollTo().performTextReplacement("")
        compose.runOnIdle { focusManager.clearFocus(force = true) }
        input.performScrollTo()

        val hint = compose.onNodeWithTag("reader-bookmark-hint-$label", useUnmergedTree = true)
            .assertIsDisplayed()
        val textBox = compose.onNodeWithTag("reader-bookmark-input-text-$label", useUnmergedTree = true)
        val hintLayout = textLayout(hint)
        val emptyLayout = textLayout(input)
        val hintBounds = hint.fetchSemanticsNode().boundsInRoot
        val textBounds = textBox.fetchSemanticsNode().boundsInRoot

        assertEquals("$label: expected Chinese placeholder", hintText, hintLayout.layoutInput.text.text)
        assertEquals("$label: input was cleared", "", emptyLayout.layoutInput.text.text)
        assertEquals(
            "$label: placeholder and editable text share the first baseline",
            textBounds.top + emptyLayout.firstBaseline,
            hintBounds.top + hintLayout.firstBaseline,
            PIXEL_TOLERANCE
        )
        assertEquals(
            "$label: placeholder and editable text share the horizontal origin",
            textBounds.left + emptyLayout.getLineLeft(0),
            hintBounds.left + hintLayout.getLineLeft(0),
            PIXEL_TOLERANCE
        )
        assertEquals("$label: shared font size", hintLayout.layoutInput.style.fontSize, emptyLayout.layoutInput.style.fontSize)
        assertEquals("$label: shared line height", hintLayout.layoutInput.style.lineHeight, emptyLayout.layoutInput.style.lineHeight)
        checkCarets(emptyLayout, label)

        input.performClick().performTextReplacement(hintText)
        val filledLayout = textLayout(input)
        assertEquals("$label: entered text is rendered", hintText, filledLayout.layoutInput.text.text)
        checkCarets(filledLayout, label)

        val longText = if (singleLine) {
            "中文备注与 English 文字 ".repeat(40)
        } else {
            (1..6).joinToString("\n") { "第${it}行中文摘录与 English 正文，保留正常换行。" }
        }
        input.performTextReplacement(longText)
        val longLayout = textLayout(input)
        assertEquals("$label: full long text is rendered", longText, longLayout.layoutInput.text.text)
        if (singleLine) {
            assertEquals("$label: long note remains a single line", 1, longLayout.lineCount)
        } else {
            assertTrue("$label: excerpt keeps multiple text lines", longLayout.lineCount >= 6)
        }
        checkCarets(longLayout, label)
        compose.runOnIdle { focusManager.clearFocus(force = true) }
    }

    private fun textLayout(node: SemanticsNodeInteraction): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    private fun checkCarets(layout: TextLayoutResult, label: String) {
        // Test every visible text line and the final insertion position in text-local coordinates.
        // The outer editable semantics include the outline/padding and are not the text origin.
        val offsets = (0 until layout.lineCount).map { layout.getLineStart(it) } + layout.layoutInput.text.length
        offsets.distinct().forEach { offset ->
            val line = layout.getLineForOffset(offset)
            val lineCenter = (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f
            assertEquals(
                "$label: caret at $offset is centered in text line $line",
                lineCenter, layout.getCursorRect(offset).center.y, PIXEL_TOLERANCE
            )
        }
    }

    private companion object {
        const val PIXEL_TOLERANCE = 1.5f
    }
}
