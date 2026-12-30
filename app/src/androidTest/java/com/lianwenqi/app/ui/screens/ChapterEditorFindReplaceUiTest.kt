package com.lianwenqi.app.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.LianWenQiApplication
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.max

/** Real editor coverage using a book owned by this test; no existing books or preferences change. */
@RunWith(AndroidJUnit4::class)
class ChapterEditorFindReplaceUiTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var container: AppContainer
    private var bookId: Long? = null
    private var chapterId = 0L
    private var showEditor by mutableStateOf(true)
    private var contentStarted = false

    @Before
    fun setUp() = runBlocking {
        container = ApplicationProvider.getApplicationContext<LianWenQiApplication>().container
        val id = container.bookRepository.createBook(
            title = "Find replace regression book",
            intro = "",
            coverPath = null,
            coverColor = 0,
            volumePrefix = "Find volume %n",
            chapterPrefix = "Find chapter %n"
        )
        bookId = id
        chapterId = container.bookRepository.getChapters(id).single().id
        container.bookRepository.saveChapterContent(
            id = chapterId,
            title = "Find chapter 1",
            summary = "",
            content = SOURCE,
            cursor = 0
        )
    }

    @After
    fun tearDown() {
        // Dispose the editor before deleting its data so onDispose saves target only its owned book.
        if (contentStarted) {
            compose.runOnIdle { showEditor = false }
            compose.waitForIdle()
        }
        runBlocking { bookId?.let { container.bookRepository.deleteBook(it) } }
    }

    @Test
    fun querySelectsFirstAndNavigationWrapsWhileFindFieldKeepsFocusAndMatchIsCentered() {
        openFindReplace()
        findField().performClick().performTextReplacement(NEEDLE)

        assertSelectedAndCentered(0)
        compose.onNodeWithContentDescription("上一条").performClick()
        assertSelectedAndCentered(2)
        compose.onNodeWithContentDescription("下一条").performClick()
        assertSelectedAndCentered(0)
        compose.onNodeWithContentDescription("下一条").performClick()
        assertSelectedAndCentered(1)
    }

    @Test
    fun emptyAndUnmatchedQueriesDisableNavigationAndReplacement() {
        openFindReplace()
        assertFindActionsDisabled()

        findField().performClick().performTextReplacement("不存在的查找短语")
        assertFindActionsDisabled()
        findField().assertIsFocused()
        assertEquals(SOURCE, bodyText())
    }

    @Test
    fun replacesCurrentThenAllRemainingMatchesWithoutChangingOtherContent() {
        openFindReplace()
        findField().performClick().performTextReplacement(NEEDLE)
        compose.onNodeWithText("第 1 / 3 处").assertIsDisplayed()
        compose.onNodeWithTag(REPLACE_FIELD).performTextReplacement(REPLACEMENT)

        compose.onNodeWithText("替换当前").performClick()
        val firstReplaced = SOURCE.replaceFirst(NEEDLE, REPLACEMENT)
        compose.waitUntil(10_000) { bodyText() == firstReplaced }
        assertEquals(firstReplaced, bodyText())

        compose.onNodeWithText("全部替换").performClick()
        val allReplaced = SOURCE.replace(NEEDLE, REPLACEMENT)
        compose.waitUntil(10_000) { bodyText() == allReplaced }
        assertEquals(allReplaced, bodyText())
        assertFindActionsDisabled()
    }

    private fun openFindReplace() {
        val id = requireNotNull(bookId)
        compose.setContent {
            if (showEditor) {
                MaterialTheme {
                    ChapterEditorScreen(
                        bookId = id,
                        chapterId = chapterId,
                        onBack = {},
                        onPreview = { _, _ -> },
                        onOpenBookSearch = {}
                    )
                }
            }
        }
        contentStarted = true
        compose.waitUntil(10_000) { bodyText() == SOURCE }
        compose.onNode(hasText("查看") or hasContentDescription("查看")).performClick()
        compose.onNodeWithText("全书查找").assertIsDisplayed()
        compose.onNodeWithText("查找替换").performClick()
        compose.onNodeWithText("全书查找").assertDoesNotExist()
        compose.onNodeWithText("查找替换").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭查找替换").assertIsDisplayed()
        findField().assertIsDisplayed().assertIsFocused()
    }

    private fun assertFindActionsDisabled() {
        compose.onNodeWithContentDescription("上一条").assertIsNotEnabled()
        compose.onNodeWithContentDescription("下一条").assertIsNotEnabled()
        compose.onNodeWithText("替换当前").assertIsNotEnabled()
        compose.onNodeWithText("全部替换").assertIsNotEnabled()
    }

    private fun assertSelectedAndCentered(matchIndex: Int) {
        val start = MATCH_STARTS[matchIndex]
        val expectedSelection = TextRange(start, start + NEEDLE.length)
        compose.onNodeWithText("第 ${matchIndex + 1} / 3 处").assertIsDisplayed()
        compose.waitUntil(10_000) {
            body().fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange] == expectedSelection &&
                selectedLineCenterDistanceDp() <= centerToleranceDp()
        }
        assertEquals(expectedSelection, body().fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
        findField().assertIsFocused()
        assertTrue(
            "Selected match should remain near the viewport center while the find field owns focus",
            selectedLineCenterDistanceDp() <= centerToleranceDp()
        )
    }

    private fun selectedLineCenterDistanceDp(): Float {
        val layout = bodyLayout()
        val selection = body().fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        val line = layout.getLineForOffset(selection.start)
        val lineCenterPx = (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f
        val bodyBounds = body().getUnclippedBoundsInRoot()
        val viewport = compose.onNodeWithTag(VIEWPORT).getUnclippedBoundsInRoot()
        val selectedCenterDp = bodyBounds.top.value + lineCenterPx / compose.density.density
        return abs(selectedCenterDp - (viewport.top.value + viewport.bottom.value) / 2f)
    }

    private fun centerToleranceDp(): Float {
        val viewport = compose.onNodeWithTag(VIEWPORT).getUnclippedBoundsInRoot()
        // Leave room for line-height rounding and insets animation; matches are far from both ends.
        return max(24f, (viewport.bottom.value - viewport.top.value) * 0.12f)
    }

    private fun bodyLayout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        body().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    private fun bodyText(): String = compose.onAllNodesWithTag(BODY).fetchSemanticsNodes()
        .singleOrNull()?.config?.get(SemanticsProperties.EditableText)?.text.orEmpty()

    private fun body() = compose.onNodeWithTag(BODY)

    private fun findField() = compose.onNodeWithTag(FIND_FIELD)

    private companion object {
        const val FIND_FIELD = "chapter-editor-find-field"
        const val REPLACE_FIELD = "chapter-editor-replace-field"
        const val BODY = "chapter-editor-body"
        const val VIEWPORT = "chapter-editor-viewport"
        const val NEEDLE = "落点标记"
        const val REPLACEMENT = "新的回归词"
        val SOURCE = (1..150).joinToString("\n") { line ->
            if (line in listOf(30, 75, 120)) "第${line}行，$NEEDLE。" else "第${line}行，回归填充正文。"
        }
        val MATCH_STARTS = Regex(Regex.escape(NEEDLE)).findAll(SOURCE).map { it.range.first }.toList()
    }
}
