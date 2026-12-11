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
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.util.FormatSettings
import com.lianwenqi.app.util.ReaderPageStyle
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.StyleSettings
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** 实际阅读排版中的书签锚点，覆盖全部五种翻页模式，不触碰用户书籍与偏好。 */
@RunWith(Parameterized::class)
class ReaderBookmarkNavigationUiTest(private val pageStyle: String) {
    @get:Rule val compose = createComposeRule()

    @Test
    fun bookmarkSelectionTracksTheVisiblePageAndCharacterSeekSurvivesReflow() {
        val state = State()
        compose.setContent {
            MaterialTheme {
                val chapter = state.chapters[state.index]
                val style = StyleSettings(fontSizeSp = state.fontSize, fontFamily = FontFamily.Monospace)
                val format = FormatSettings(indent = 0, lineSpacing = 1.2f, blankLines = state.blankLines)
                val report: (ReaderVisiblePage) -> Unit = { state.page = it }
                val applied: (ReaderSeekRequest) -> Unit = { if (state.seek === it) state.seek = null }
                Box(Modifier.size(320.dp, 480.dp)) {
                    if (pageStyle == ReaderPageStyle.SCROLL) {
                        ScrollReader(
                            chapters = state.chapters, initialIndex = 0,
                            jumpIndex = state.index, jumpTick = state.jumpTick,
                            navTick = state.navTick, navDir = 1,
                            seekRequest = state.seek, onSeekApplied = applied,
                            style = style, format = format, onToggleMenu = {},
                            onCurrentIndex = { index ->
                                if (state.seek == null || state.seek?.chapterId == state.chapters[index].id) state.index = index
                            },
                            onProgress = { fraction, _ -> state.fraction = fraction }, onVisiblePage = report
                        )
                    } else {
                        PagedReader(
                            chapter = chapter, style = style, format = format,
                            reader = ReaderSettings(pageStyle = pageStyle), pageStyle = pageStyle,
                            navTick = state.navTick, navDir = 1,
                            seekRequest = state.seek, onSeekApplied = applied,
                            previousChapterData = state.chapters.getOrNull(state.index - 1),
                            nextChapterData = state.chapters.getOrNull(state.index + 1),
                            onToggleMenu = {}, onPrevChapter = { state.index-- }, onNextChapter = { state.index++ },
                            onProgress = { fraction, _ -> state.fraction = fraction }, onVisiblePage = report
                        )
                    }
                    ReaderTopBar(
                        bookTitle = "书签测试", chapterTitle = chapter.title, onBack = {}, onCatalog = {},
                        bookmarked = state.anchor?.let { anchor ->
                            state.page?.let { it.chapterId == state.anchorChapter && it.contains(anchor) }
                        } == true,
                        onBookmark = {
                            state.anchor = state.page?.startOffset
                            state.anchorChapter = state.page?.chapterId
                        }
                    )
                }
            }
        }
        compose.waitUntil(10_000) { state.page != null }
        advance(state)
        advance(state)
        compose.onNodeWithTag("reader-bookmark-button").assertIsNotSelected().performClick().assertIsSelected()
        val anchor = state.anchor
        assertNotNull(anchor)
        assertTrue(requireNotNull(anchor) > 0)
        advance(state)
        compose.onNodeWithTag("reader-bookmark-button").assertIsNotSelected()

        // 换章后按字符跳回；同时改变字号和段距，旧页码和比例都不能代表原来的正文位置。
        compose.runOnIdle {
            state.index = 1
            state.jumpTick++
        }
        compose.waitUntil(10_000) { state.page?.chapterId == 2L }
        compose.runOnIdle {
            state.fontSize = 24f
            state.blankLines = 2
            state.index = 0
            state.jumpTick++
            state.seek = ReaderSeekRequest(1L, 0f, anchor)
        }
        compose.waitUntil(10_000) {
            state.seek == null && state.page?.let { it.chapterId == 1L && it.contains(requireNotNull(anchor)) } == true
        }
        compose.onNodeWithTag("reader-bookmark-button").assertIsSelected()
    }

    private fun advance(state: State) {
        val before = state.page
        compose.runOnIdle { state.navTick++ }
        compose.waitUntil(10_000) { state.page != before }
        compose.waitForIdle()
    }

    private class State {
        val chapters = (1L..2L).map { id ->
            Chapter(
                id = id, bookId = 1L, title = "Chapter $id",
                content = (0..160).joinToString("\n") { "Line $it reading text for chapter $id." }, sortOrder = id.toInt()
            )
        }
        var index by mutableIntStateOf(0)
        var navTick by mutableIntStateOf(0)
        var jumpTick by mutableIntStateOf(0)
        var fontSize by mutableFloatStateOf(16f)
        var blankLines by mutableIntStateOf(0)
        var fraction by mutableFloatStateOf(0f)
        var page by mutableStateOf<ReaderVisiblePage?>(null)
        var seek by mutableStateOf<ReaderSeekRequest?>(null)
        var anchor by mutableStateOf<Int?>(null)
        var anchorChapter by mutableStateOf<Long?>(null)
    }

    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}")
        fun modes() = listOf(
            ReaderPageStyle.NONE, ReaderPageStyle.SLIDE, ReaderPageStyle.SIMULATION,
            ReaderPageStyle.COVER, ReaderPageStyle.SCROLL
        ).map { arrayOf(it) }
    }
}
