package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.util.FormatSettings
import com.lianwenqi.app.util.StyleSettings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** 实际滚动布局中的短章与同帧重排回归，不读取或修改用户书籍和偏好。 */
class ReaderBookmarkScrollBoundaryUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun initialSavedSeekReportsOnlyTheRestoredPosition() {
        val state = State(listOf(chapter(1, longText), chapter(2, longText)), initialIndex = 1)
        state.seek = ReaderSeekRequest(2L, .7f)
        show(state)
        compose.waitUntil(10_000) { state.seek == null && state.firstProgress != null && state.page?.chapterId == 2L }
        compose.runOnIdle {
            assertEquals(.7f, requireNotNull(state.firstProgress), .03f)
            assertEquals(1, state.index)
        }
    }

    @Test
    fun initialZeroSeekKeepsTheRequestedChapterAtTheTop() {
        val state = State(listOf(chapter(1, longText), chapter(2, longText)), initialIndex = 1)
        state.seek = ReaderSeekRequest(2L, 0f)
        show(state)
        compose.waitUntil(10_000) { state.seek == null && state.page?.chapterId == 2L }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(1, state.index)
            assertEquals(0, requireNotNull(state.page).startOffset)
        }
        // 顶栏也显示章名，用正文首行区分阅读内容与顶栏。
        val target = compose.onAllNodesWithText("Chapter 2\n\nLine 0", substring = true, useUnmergedTree = true)
            .fetchSemanticsNodes().single()
        // 以滚动视口为基准，排除不同设备的状态栏高度。
        val viewportTop = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex))
            .fetchSemanticsNode().boundsInRoot.top
        val expectedTop = viewportTop + with(compose.density) { 40.dp.toPx() } // 12dp 上边距 + 28dp 章间距
        assertEquals(expectedTop, target.boundsInRoot.top, 1f)
        val contentTop = viewportTop + with(compose.density) { 12.dp.toPx() }
        compose.onAllNodesWithText("Chapter 1\n\nLine 0", substring = true, useUnmergedTree = true)
            .fetchSemanticsNodes().forEach { previous ->
                org.junit.Assert.assertTrue(previous.boundsInRoot.bottom <= contentTop + 1f)
            }
    }

    @Test
    fun shortBookmarkedChapterRemainsCurrentAndSelectedAfterSeekingFromFollowingChapter() {
        val state = State(listOf(chapter(1, "Short chapter."), chapter(2, longText)), initialIndex = 1)
        show(state)
        compose.waitUntil(10_000) { state.page?.chapterId == 2L }
        compose.runOnIdle {
            state.anchor = 0
            state.anchorChapter = 1L
            state.index = 0
            state.jumpTick++
            state.seek = ReaderSeekRequest(1L, 0f, 0)
        }
        compose.waitUntil(10_000) { state.seek == null && state.page?.chapterId == 1L && state.index == 0 }
        compose.waitForIdle()
        compose.onNodeWithTag("reader-bookmark-button").assertIsEnabled().assertIsSelected()
        compose.runOnIdle { assertEquals(0, state.index) }
    }

    @Test
    fun sameVisibleChapterReflowAndSeekWaitsForMatchingTextStyleParagraphsAndWidth() {
        val state = State(listOf(chapter(1, longText), chapter(2, longText)))
        show(state)
        compose.waitUntil(10_000) { state.page?.chapterId == 1L }
        val anchor = longText.indexOf("Line 40") + 5
        compose.runOnIdle {
            state.anchor = anchor
            state.anchorChapter = 1L
            state.fontSize = 27f
            state.blankLines = 3
            state.width = 240
            state.seek = ReaderSeekRequest(1L, 0f, anchor)
        }
        waitForAnchor(state, anchor)
        compose.onNodeWithTag("reader-bookmark-button").assertIsEnabled().assertIsSelected()
    }

    @Test
    fun shortenedChapterKeepsTheOriginalStoredAnchorSelectedAtTheNewTail() {
        val state = State(listOf(chapter(1, longText), chapter(2, longText)))
        show(state)
        compose.waitUntil(10_000) { state.page?.chapterId == 1L }
        val storedOffset = longText.indexOf("Line 60")
        compose.runOnIdle {
            state.anchor = storedOffset
            state.anchorChapter = 1L
            state.chapters = listOf(chapter(1, "Shortened body."), chapter(2, longText))
            state.seek = ReaderSeekRequest(1L, .7f, storedOffset)
        }
        compose.waitUntil(10_000) {
            state.seek == null && state.page?.let { it.chapterId == 1L && it.contains(storedOffset) } == true
        }
        compose.onNodeWithTag("reader-bookmark-button").assertIsEnabled().assertIsSelected()
        compose.runOnIdle { assertEquals(storedOffset, state.anchor) }
    }

    @Test
    fun widthOnlyChangeAndSeekInTheSameFrameUsesTheNewWrapping() {
        val state = State(listOf(chapter(1, longText), chapter(2, longText)))
        show(state)
        compose.waitUntil(10_000) { state.page?.chapterId == 1L }
        val anchor = longText.indexOf("Line 40") + 12
        compose.runOnIdle {
            state.anchor = anchor
            state.anchorChapter = 1L
            state.width = 200
            state.seek = ReaderSeekRequest(1L, 0f, anchor)
        }
        waitForAnchor(state, anchor)
        compose.onNodeWithTag("reader-bookmark-button").assertIsEnabled().assertIsSelected()
    }

    @Test
    fun restoredScrollRetainsVisiblePixelsAndRecoversTheTextAfterWidthChange() {
        val state = State(listOf(chapter(1, longText)))
        state.seek = ReaderSeekRequest(1L, .55f)
        show(state)
        compose.waitUntil(10_000) { state.seek == null && state.page != null }
        val original = compose.runOnIdle { requireNotNull(state.page) }
        val anchor = original.startOffset + 24
        val restore = { ReaderSeekRequest(1L, 0f, characterOffset = anchor, keepIfVisible = true) }
        compose.runOnIdle { state.seek = restore() }
        waitForAnchor(state, anchor)
        compose.runOnIdle { assertEquals(original, state.page) }
        compose.runOnIdle {
            state.width = 190
            state.seek = restore()
        }
        waitForAnchor(state, anchor)
        compose.runOnIdle { assertEquals(true, state.page!!.contains(anchor)) }
    }

    private fun waitForAnchor(state: State, anchor: Int) {
        try {
            compose.waitUntil(10_000) {
                state.seek == null && state.page?.let { it.chapterId == 1L && it.contains(anchor) } == true
            }
        } catch (error: Throwable) {
            val nodes = compose.onAllNodesWithText("Chapter 1", substring = true, useUnmergedTree = true).fetchSemanticsNodes()
            val layouts = mutableListOf<TextLayoutResult>()
            compose.runOnIdle {
                nodes.forEach { it.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts) }
            }
            val details = layouts.map { "font=${it.layoutInput.style.fontSize} width=${it.layoutInput.constraints.maxWidth} size=${it.size} lines=${it.lineCount}" }
            throw AssertionError("anchor=$anchor pending=${state.seek != null} index=${state.index} page=${state.page} layouts=$details", error)
        }
    }

    private fun show(state: State) {
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(state.width.dp, 480.dp)) {
                    ScrollReader(
                        chapters = state.chapters, initialIndex = state.initialIndex,
                        jumpIndex = state.index, jumpTick = state.jumpTick, navTick = 0, navDir = 1,
                        seekRequest = state.seek,
                        onSeekApplied = { if (state.seek === it) state.seek = null },
                        style = StyleSettings(fontSizeSp = state.fontSize, fontFamily = FontFamily.Monospace),
                        format = FormatSettings(indent = 0, lineSpacing = 1.2f, blankLines = state.blankLines),
                        onToggleMenu = {},
                        onCurrentIndex = { index ->
                            if (state.seek == null || state.seek?.chapterId == state.chapters[index].id) state.index = index
                        },
                        onProgress = { fraction, _ ->
                            if (state.firstProgress == null) state.firstProgress = fraction
                        }, onVisiblePage = { state.page = it }
                    )
                    ReaderTopBar(
                        bookTitle = "Boundary tests", chapterTitle = state.chapters[state.index].title,
                        onBack = {}, onCatalog = {},
                        bookmarkEnabled = state.page?.chapterId == state.chapters[state.index].id,
                        bookmarked = state.page?.let { page ->
                            page.chapterId == state.anchorChapter && state.anchor?.let { page.contains(it) } == true
                        } == true
                    )
                }
            }
        }
    }

    private class State(chapters: List<Chapter>, val initialIndex: Int = 0) {
        var chapters by mutableStateOf(chapters)
        var index by mutableIntStateOf(initialIndex)
        var jumpTick by mutableIntStateOf(0)
        var width by mutableIntStateOf(320)
        var fontSize by mutableFloatStateOf(16f)
        var blankLines by mutableIntStateOf(0)
        var page by mutableStateOf<ReaderVisiblePage?>(null)
        @Volatile var firstProgress: Float? = null
        var seek by mutableStateOf<ReaderSeekRequest?>(null)
        var anchor by mutableStateOf<Int?>(null)
        var anchorChapter by mutableStateOf<Long?>(null)
    }

    private fun chapter(id: Long, content: String) = Chapter(id = id, bookId = 1L, title = "Chapter $id", content = content)
    private val longText = (0..160).joinToString("\n") { "Line $it reading text for a chapter." }
}
