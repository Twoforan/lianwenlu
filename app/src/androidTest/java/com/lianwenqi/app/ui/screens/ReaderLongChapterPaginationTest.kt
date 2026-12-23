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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.util.FormatSettings
import com.lianwenqi.app.util.ReaderPageStyle
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.StyleSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReaderLongChapterPaginationTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun fullPageEndingWithNewlineDoesNotCreateAnExtraPage() {
        // 每段含换行占 20 个字符，旧逻辑会在第 401 段后提前翻页。
        assertContinuousPages(List(1_250) { it.toString().padStart(19, '0') }.joinToString("\n"))
    }

    @Test
    fun longChineseParagraphFillsPagesAcrossMeasurementBoundaries() {
        assertContinuousPages("山间的小路一直通往远处的村庄".repeat(2_000))
    }

    // 等宽正文的每个中间页都应和首页容量相同，章末才允许不足一页。
    private fun assertContinuousPages(content: String) {
        val chapter = Chapter(id = 1L, bookId = 1L, title = "", content = content, sortOrder = 0)
        var visible by mutableStateOf<ReaderVisiblePage?>(null)
        var seek by mutableStateOf<ReaderSeekRequest?>(null)
        var navTick by mutableIntStateOf(0)
        var pageCount = 0
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme {
                    Box(Modifier.requiredSize(320.dp, 250.dp).consumeWindowInsets(WindowInsets.systemBars)) {
                        PagedReader(
                            chapter = chapter, style = StyleSettings(fontSizeSp = 16f, fontFamily = FontFamily.Monospace),
                            format = FormatSettings(indent = 0, blankLines = 0, lineSpacing = 1.5f),
                            reader = ReaderSettings(pageStyle = ReaderPageStyle.NONE), pageStyle = ReaderPageStyle.NONE,
                            navTick = navTick, navDir = 1, seekRequest = seek, onSeekApplied = { seek = null },
                            previousChapterData = null, nextChapterData = null,
                            onToggleMenu = {}, onPrevChapter = {}, onNextChapter = {},
                            onProgress = { _, count -> pageCount = count }, onVisiblePage = { visible = it }
                        )
                    }
                }
            }
        }
        val capacity = compose.runOnIdle { requireNotNull(visible).endOffset }
        assertTrue(capacity in 1..1_000)

        fun assertPage(start: Int) = compose.runOnIdle {
            val page = requireNotNull(visible)
            val end = minOf(start + capacity, content.length)
            assertEquals(start, page.startOffset)
            assertEquals(if (end == content.length) end + 1 else end, page.endOffset)
            assertEquals(content.substring(start, end).trim(), page.content)
        }
        fun seekTo(offset: Int) {
            compose.runOnIdle { seek = ReaderSeekRequest(chapter.id, 0f, characterOffset = offset) }
            compose.waitUntil(10_000) { seek == null && visible?.contains(offset) == true }
            assertPage(offset / capacity * capacity)
        }
        for (boundary in listOf(8_000, 16_000, 24_000)) {
            seekTo(boundary - 1)
            compose.runOnIdle { navTick++ }
            compose.waitUntil(10_000) { visible?.contains(boundary - 1) == false }
            assertPage(((boundary - 1) / capacity + 1) * capacity)
        }
        seekTo(content.lastIndex)
        assertEquals((content.length + capacity - 1) / capacity, pageCount)
    }
}
