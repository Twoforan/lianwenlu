package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.util.FormatSettings
import com.lianwenqi.app.util.PageTurnSpeed
import com.lianwenqi.app.util.ReaderPageStyle
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.StyleSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** 模拟外部页面或输入法使阅读视口暂时变矮，两个尺寸都保持到实际重新分页。 */
@RunWith(Parameterized::class)
class ReaderPageReflowUiTest(private val mode: String) {
    @get:Rule val compose = createComposeRule()

    private val chapter = Chapter(id = 1L, bookId = 1L, title = "", sortOrder = 0,
        content = (1..240).joinToString("\n") { "line " + it.toString().padStart(3, '0') })
    private var viewportHeight by mutableIntStateOf(480)
    private var pending by mutableStateOf<ReaderSeekRequest?>(null)
    @Volatile private var applied = 0
    @Volatile private var pageCount = 0
    @Volatile private var visible: ReaderVisiblePage? = null

    @Test
    fun viewportRoundTripsKeepThePageAndSubsequentTapsChangeTheAnchor() {
        showReader()
        val original = seek(ReaderSeekRequest(chapter.id, 2f / (pageCount - 1)))
        val compact = resize(420)
        assertTrue(compact.contains(original.startOffset))
        assertTrue("The temporary page must start earlier", compact.startOffset < original.startOffset)
        assertEquals(original, resize(480))

        val next = tap(next = true)
        assertEquals(original.endOffset, next.startOffset)
        assertTrue(resize(260).contains(next.startOffset))
        assertEquals(next, resize(480))
        assertEquals(original, tap(next = false))
        assertEquals(1, applied)

        if (mode == ReaderPageStyle.COVER) {
            // 覆盖动画还在运行时重排，旧动画完成后不应把旧页码写回新布局。
            compose.mainClock.autoAdvance = false
            try {
                compose.onNodeWithTag(HOST).performTouchInput { click(Offset(width * .9f, height * .5f)) }
                compose.mainClock.advanceTimeBy(48L)
                compose.runOnUiThread { viewportHeight = 260 }
                compose.mainClock.advanceTimeBy(900L)
            } finally {
                compose.mainClock.autoAdvance = true
            }
            compose.waitForIdle()
            assertTrue(requireNotNull(visible).contains(original.startOffset))
            assertEquals(original, resize(480))
        }
    }

    @Test
    fun samePageBookmarkSeekPreservesTheRequestedCharacterAcrossRepagination() {
        showReader()
        val middle = seek(ReaderSeekRequest(chapter.id, .5f))
        val offset = middle.endOffset - 2
        assertEquals(middle, seek(ReaderSeekRequest(chapter.id, 0f, characterOffset = offset)))
        assertTrue(resize(220).contains(offset))
        assertEquals(middle, resize(480))
        assertEquals(2, applied)
    }

    private fun showReader() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme {
                    Box(Modifier.requiredSize(320.dp, viewportHeight.dp)
                        .consumeWindowInsets(WindowInsets.systemBars).testTag(HOST)) {
                        PagedReader(
                            chapter = chapter, style = StyleSettings(fontSizeSp = 16f, fontFamily = FontFamily.Monospace),
                            format = FormatSettings(indent = 0, lineSpacing = 1.5f),
                            reader = ReaderSettings(pageStyle = mode, pageTurnSpeed = PageTurnSpeed.ELEGANT), pageStyle = mode,
                            navTick = 0, navDir = 1, seekRequest = pending,
                            onSeekApplied = { if (pending === it) { applied++; pending = null } },
                            previousChapterData = null, nextChapterData = null,
                            onToggleMenu = {}, onPrevChapter = {}, onNextChapter = {},
                            onProgress = { _, count -> pageCount = count }, onVisiblePage = { visible = it }
                        )
                    }
                }
            }
        }
        compose.waitUntil(10_000) { visible != null && pageCount > 5 }
    }

    private fun seek(request: ReaderSeekRequest): ReaderVisiblePage {
        compose.runOnIdle { pending = request }
        compose.waitUntil(10_000) { pending == null }
        return compose.runOnIdle { requireNotNull(visible) }
    }

    private fun resize(newHeight: Int): ReaderVisiblePage {
        val before = pageCount
        compose.runOnIdle { viewportHeight = newHeight }
        compose.mainClock.advanceTimeBy(240L)
        compose.waitUntil(10_000) { pageCount != before }
        return compose.runOnIdle { requireNotNull(visible) }
    }

    private fun tap(next: Boolean): ReaderVisiblePage {
        val before = visible
        compose.onNodeWithTag(HOST).performTouchInput {
            click(Offset(width * (if (next) .9f else .1f), height * .5f))
        }
        compose.waitUntil(10_000) { visible != before }
        return compose.runOnIdle { requireNotNull(visible) }
    }

    companion object {
        private const val HOST = "reader-reflow-host"

        @JvmStatic @Parameterized.Parameters(name = "{0}")
        fun modes() = ReaderPageStyle.options.filter { ReaderPageStyle.isPaged(it.first) }.map { arrayOf(it.first) }
    }
}
