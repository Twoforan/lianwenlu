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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.util.FormatSettings
import com.lianwenqi.app.util.ReaderPageStyle
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.StyleSettings
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Real pagination and turn animations, with in-memory chapters and no user preferences or database. */
@RunWith(Parameterized::class)
class PagedReaderNavigationUiTest(private val pageStyle: String) {
    @get:Rule val compose = createComposeRule()

    @Test
    fun previousChapterOpensAtTheLastPageWithoutAnySeek() {
        val state = showReader()
        turn(state, -1)
        assertEquals(0, state.index)
        assertEquals(1f, state.fraction, 0.001f)
        turn(state, 1)
        assertEquals(1, state.index)
        assertEquals(0f, state.fraction, 0.001f)
    }

    @Test
    fun previousEntryDirectionDoesNotLeakIntoCatalogSelection() {
        val state = showReader()
        turn(state, -1)
        compose.runOnIdle { state.index = 2 }
        awaitPage(state, 2, 0)
    }

    @Test
    fun firstPageSeekCannotOverrideThePreviousChapterTail() {
        val state = showReader()
        seek(state, 0f)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag(READER).performTouchInput {
            click(Offset(width * 0.1f, height * 0.5f))
        }
        if (pageStyle == ReaderPageStyle.COVER) {
            compose.mainClock.advanceTimeBy(160)
            fun pageX(text: String) = compose.onNodeWithText(text, substring = true)
                .fetchSemanticsNode().positionInRoot.x
            val offset = pageX("A 047") - pageX("Chapter B")
            val width = compose.onNodeWithTag(READER).fetchSemanticsNode().size.width
            assertTrue("Previous chapter should enter from the left, offset=$offset", offset < 0f && offset > -width)
        }
        compose.mainClock.autoAdvance = true
        awaitPage(state, 0, -1)
        assertEquals(0, state.index)
        assertEquals(1f, state.fraction, 0.001f)
        assertEquals(1, state.appliedSeeks)
    }

    @Test
    fun middleSeekCannotOverrideEitherChapterBoundary() {
        val state = showReader()
        val originalPageCount = state.pageCount
        seek(state, 0.55f)
        while (state.page < state.pageCount - 1) turn(state, 1)
        turn(state, 1)
        assertEquals(2, state.index)
        assertEquals(0f, state.fraction, 0.001f)
        assertNotEquals(originalPageCount, state.pageCount)
        turn(state, -1)
        assertEquals(1, state.index)
        assertEquals(1f, state.fraction, 0.001f)
        assertEquals(1, state.appliedSeeks)
    }

    @Test
    fun equalPageCountChaptersKeepSwipesBoundToTheCurrentChapter() {
        val state = showReader(equalLengths = true)
        val originalPageCount = state.pageCount
        seek(state, 1f)
        turn(state, 1)
        assertEquals(originalPageCount, state.pageCount)
        repeat(2) { offset ->
            compose.onNodeWithTag(READER).performTouchInput {
                swipeLeft(startX = width * 0.85f, endX = width * 0.1f, durationMillis = 500)
            }
            awaitPage(state, 2, offset + 1)
        }
        assertEquals(2, state.index)
    }

    @Test
    fun consumedSeekCannotReplayAfterRepagination() {
        val state = showReader()
        seek(state, 0.25f)
        while (state.page < state.pageCount - 1) turn(state, 1)
        val originalPageCount = state.pageCount
        compose.runOnIdle { state.fontSize = 24f }
        compose.waitUntil(10_000) { state.pageCount != originalPageCount }
        compose.waitForIdle()
        assertTrue("Reflow must preserve the chapter tail rather than replay the old quarter seek", state.fraction > 0.6f)
        assertEquals(1, state.appliedSeeks)
        assertNull(state.seekRequest)
    }

    @Test
    fun repeatingTheSameSeekCreatesANewRequest() {
        val state = showReader()
        seek(state, 0.5f)
        val expectedPage = state.page
        turn(state, 1)
        seek(state, 0.5f)
        assertEquals(expectedPage, state.page)
        assertEquals(2, state.appliedSeeks)
    }

    @Test
    fun aRequestForAnotherChapterDoesNotMoveTheCurrentChapter() {
        val state = showReader()
        val wrongChapter = ReaderSeekRequest(state.chapters[0].id, 1f)
        compose.runOnIdle { state.seekRequest = wrongChapter }
        compose.waitForIdle()
        assertEquals(0f, state.fraction, 0.001f)
        assertEquals(0, state.appliedSeeks)
        assertSame(wrongChapter, state.seekRequest)
    }

    @Test
    fun consumedSeekDoesNotReplayWhenThePagedReaderIsRemounted() {
        val state = showReader()
        seek(state, 0.75f)
        compose.runOnIdle { state.mounted = false }
        compose.runOnIdle {
            state.reportedChapterId = -1L
            state.mounted = true
        }
        awaitPage(state, 1, 0)
        assertEquals(1, state.appliedSeeks)
        assertNull(state.seekRequest)
    }

    @Test
    fun savedPositionIsTheFirstReportedPage() {
        val state = showReader(initialFraction = 0.75f)
        val expectedPage = (0.75f * (state.firstPageCount - 1)).roundToInt()
        assertEquals(expectedPage, state.firstReportedPage)
        assertEquals(1, state.appliedSeeks)
        assertNull(state.seekRequest)
    }

    private fun showReader(equalLengths: Boolean = false, initialFraction: Float? = null): ReaderState {
        val lineCounts = if (equalLengths) listOf(72, 72, 72, 72) else listOf(48, 72, 108, 48)
        val chapters = lineCounts.mapIndexed { index, lines ->
            val label = ('A'.code + index).toChar()
            Chapter(
                id = index + 1L,
                bookId = 1L,
                title = "Chapter $label",
                content = (0 until lines).joinToString("\n") { "$label ${it.toString().padStart(3, '0')} reading text" },
                sortOrder = index
            )
        }
        val state = ReaderState(chapters).also { state ->
            state.seekRequest = initialFraction?.let { ReaderSeekRequest(chapters[1].id, it) }
        }
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(320.dp, 480.dp).testTag(READER)) {
                    if (state.mounted) {
                        val chapter = state.chapters[state.index]
                        PagedReader(
                            chapter = chapter,
                            style = StyleSettings(fontSizeSp = state.fontSize, fontFamily = FontFamily.Monospace),
                            format = FormatSettings(indent = 0, lineSpacing = 1.2f),
                            reader = ReaderSettings(pageStyle = pageStyle),
                            pageStyle = pageStyle,
                            navTick = state.navTick,
                            navDir = state.navDir,
                            seekRequest = state.seekRequest,
                            onSeekApplied = { applied ->
                                if (state.seekRequest === applied) {
                                    state.appliedSeeks++
                                    state.seekRequest = null
                                }
                            },
                            previousChapterData = state.chapters.getOrNull(state.index - 1),
                            nextChapterData = state.chapters.getOrNull(state.index + 1),
                            onToggleMenu = {},
                            onPrevChapter = { state.index-- },
                            onNextChapter = { state.index++ },
                            onProgress = { fraction, count ->
                                if (state.firstReportedPage < 0) {
                                    state.firstPageCount = count
                                    state.firstReportedPage = (fraction * (count - 1)).roundToInt()
                                }
                                state.fraction = fraction
                                if (state.pageCount != count) state.paginationChangedAt = System.nanoTime()
                                state.pageCount = count
                                state.reportedChapterId = chapter.id
                            }
                        )
                    }
                }
            }
        }
        // Insets settle after the first frame; PagedReader deliberately debounces resizing by 120 ms.
        compose.waitUntil(10_000) {
            state.reportedChapterId == chapters[1].id && state.pageCount >= 4 &&
                System.nanoTime() - state.paginationChangedAt >= 400_000_000L
        }
        compose.waitForIdle()
        return state
    }

    private fun seek(state: ReaderState, fraction: Float) {
        val expectedPage = (fraction * (state.pageCount - 1)).roundToInt()
        compose.runOnIdle {
            state.seekRequest = ReaderSeekRequest(state.chapters[state.index].id, fraction)
        }
        awaitPage(state, state.index, expectedPage)
        compose.runOnIdle { assertNull("A completed seek must be consumed", state.seekRequest) }
    }

    private fun turn(state: ReaderState, direction: Int) {
        compose.waitForIdle()
        val page = state.page
        val crossesChapter = if (direction > 0) page == state.pageCount - 1 else page == 0
        val expectedIndex = if (crossesChapter) state.index + direction else state.index
        val expectedPage = if (crossesChapter) {
            if (direction > 0) 0 else -1
        } else page + direction
        compose.runOnIdle {
            state.navDir = direction
            state.navTick++
        }
        awaitPage(state, expectedIndex, expectedPage)
    }

    private fun awaitPage(state: ReaderState, chapterIndex: Int, page: Int) {
        fun matches(): Boolean = state.index == chapterIndex &&
            state.reportedChapterId == state.chapters[chapterIndex].id &&
            state.page == (if (page < 0) state.pageCount - 1 else page)
        compose.waitUntil(10_000) { matches() }
        compose.waitForIdle()
        assertTrue("Expected chapter $chapterIndex page $page, got ${state.index}/${state.page}", matches())
    }

    private class ReaderState(val chapters: List<Chapter>) {
        var index by mutableIntStateOf(1)
        var navTick by mutableIntStateOf(0)
        var navDir by mutableIntStateOf(1)
        var seekRequest by mutableStateOf<ReaderSeekRequest?>(null)
        var fontSize by mutableFloatStateOf(18f)
        var mounted by mutableStateOf(true)
        @Volatile var fraction = 0f
        @Volatile var pageCount = 1
        @Volatile var paginationChangedAt = System.nanoTime()
        @Volatile var reportedChapterId = -1L
        @Volatile var appliedSeeks = 0
        @Volatile var firstReportedPage = -1
        @Volatile var firstPageCount = 1
        val page: Int get() = (fraction * (pageCount - 1)).roundToInt()
    }

    companion object {
        private const val READER = "paged-reader-navigation"

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun pageStyles(): List<Array<String>> = listOf(
            arrayOf(ReaderPageStyle.SIMULATION),
            arrayOf(ReaderPageStyle.COVER),
            arrayOf(ReaderPageStyle.NONE)
        )
    }
}
