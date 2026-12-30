package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.util.FormatSettings
import com.lianwenqi.app.util.ReaderPageStyle
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.ReaderTapGrid
import com.lianwenqi.app.util.StyleSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** 用真实排版与手势验证五种阅读方式，不写入设备上的书籍、偏好或剪贴板。 */
@RunWith(Parameterized::class)
class ReaderTextSelectionUiTest(private val mode: String) {
    @get:Rule val compose = createComposeRule()

    private val chapter = Chapter(
        id = 23L, bookId = 1L, title = "行舟记",
        content = "窗前听山雨。\r\n\r\n$SECOND\r\n" + (1..80).joinToString("\n") { "小舟行至第${it}座桥。" }
    )
    private val saved = mutableListOf<ReaderExcerpt>()
    private var menuOpens = 0
    @Volatile private var visible: ReaderVisiblePage? = null

    @Test
    fun longPressAndParagraphActionBookmarkTheSecondOccurrenceAtItsSourceOffset() {
        val initial = showReader()
        selectFirstGlyph(SECOND)
        compose.onNodeWithText("复制").assertExists()
        compose.onNodeWithText("分享").assertExists()
        compose.onNodeWithText("书签").performClick()
        compose.onNodeWithTag(END).assertDoesNotExist()
        selectFirstGlyph(SECOND)
        compose.onNodeWithText("选段").performClick()
        compose.onNodeWithText("书签").performClick()
        compose.runOnIdle {
            assertEquals(listOf("山", SECOND), saved.map { it.content })
            saved.forEach { assertSecondParagraphAnchor(it) }
            assertEquals(initial, visible)
            assertEquals(0, menuOpens)
        }
    }

    @Test
    fun offlineDictionaryPreservesSelectionForBookmarkOnTheSamePage() {
        val initial = showReader()
        selectFirstGlyph(SECOND)
        compose.onNodeWithContentDescription("更多选文操作").performTouchInput { click() }
        compose.onNodeWithText("字典").assertIsDisplayed().performTouchInput { click() }
        compose.onNodeWithTag("reader-dictionary").assertIsDisplayed()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("reader-dictionary-result").fetchSemanticsNodes().isNotEmpty()
        }
        // 只检查结果区里确实出现了中文释义，不依赖词库的释义顺序或编号。
        val result = hasTestTag("reader-dictionary-result")
        val definition = SemanticsMatcher("有中文释义") { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { line ->
                line.text.count { it in '\u3400'..'\u9fff' } >= 4
            }
        }
        compose.onAllNodes((result or hasAnyAncestor(result)) and definition, useUnmergedTree = true)
            .onFirst().assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭字典").assertIsDisplayed().performTouchInput { click() }
        compose.onNodeWithTag("reader-dictionary").assertDoesNotExist()
        compose.onNodeWithTag(END).assertIsDisplayed()
        compose.onNodeWithText("书签").performTouchInput { click() }
        compose.runOnIdle {
            val excerpt = saved.single()
            assertEquals("山", excerpt.content)
            assertSecondParagraphAnchor(excerpt)
            assertEquals(initial, visible)
            assertEquals(0, menuOpens)
        }
    }

    @Test
    fun endHandleExtendsSelectionWithoutTurningAndOutsideTapDismissesOnlyOnce() {
        val initial = showReader()
        val drag = selectFirstGlyph(SECOND)
        compose.onNodeWithTag(END).performTouchInput { swipe(center, center + drag) }
        compose.onNodeWithText("书签").performClick()
        compose.runOnIdle {
            val excerpt = saved.single()
            assertSecondParagraphAnchor(excerpt)
            assertTrue(excerpt.content.length > 1 && SECOND.startsWith(excerpt.content))
        }
        selectFirstGlyph(SECOND)
        tapNextZone()
        compose.onNodeWithTag(END).assertDoesNotExist()
        compose.onNodeWithText("复制").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(initial, visible)
            assertEquals(0, menuOpens)
            assertEquals(1, saved.size)
        }
        tapNextZone()
        compose.waitUntil(10_000) { visible != initial }

        // 翻到后续页或滚过一屏，选取视口中间的完整段落，检查局部偏移能还原到章内位置。
        val current = compose.runOnIdle { requireNotNull(visible) }
        val lines = current.content.lines().filter { it.startsWith("小舟") && it.endsWith("座桥。") }
        val line = lines[lines.size / 2]
        selectFirstGlyph(line)
        compose.onNodeWithText("书签").performClick()
        compose.runOnIdle {
            assertEquals(2, saved.size)
            assertEquals("小", saved.last().content)
            assertEquals(chapter.content.indexOf(line), saved.last().startOffset)
        }
    }

    @Test
    fun longPressOnTitleDoesNotTurnAndEmojiIsSelectedAsOneGrapheme() {
        val emoji = "👩‍🚀"
        val initial = showReader(chapter.copy(content = "$SECOND\n$emoji 仰望星空。"))
        val body = compose.onNodeWithText(SECOND, substring = true, useUnmergedTree = true)
        val layouts = mutableListOf<TextLayoutResult>()
        body.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        body.performTouchInput { longClick(layout.getBoundingBox(0).center) }
        compose.onNodeWithTag(END).assertDoesNotExist()
        val first = layout.layoutInput.text.text.indexOf(emoji)
        val glyph = layout.getBoundingBox(first)
        body.performTouchInput { longClick(Offset(glyph.left + glyph.width * .8f, glyph.center.y)) }
        compose.onNodeWithText("书签").performClick()
        compose.runOnIdle {
            assertEquals(emoji, saved.single().content)
            assertEquals(SECOND.length + 1, saved.single().startOffset)
            assertEquals(0, menuOpens)
            assertEquals(initial, visible)
        }
    }

    @Test
    fun selectingALongParagraphKeepsHandlesVisibleAndSavesAllPages() {
        val paragraph = SECOND + "雨声渐渐远去，小舟也驶入了水巷。".repeat(100)
        showReader(chapter.copy(content = paragraph))
        selectFirstGlyph(SECOND)
        compose.onNodeWithText("选段").performClick()
        compose.onNodeWithText("选区包含屏幕外的原文").assertIsDisplayed()
        compose.onNodeWithTag("reader-selection-start").assertIsDisplayed()
        compose.onNodeWithTag(END).assertIsDisplayed()
        compose.onNodeWithText("书签").performClick()
        compose.runOnIdle {
            assertEquals(0, saved.single().startOffset)
            assertEquals(paragraph, saved.single().content)
        }
    }

    private fun assertSecondParagraphAnchor(excerpt: ReaderExcerpt) {
        assertEquals(chapter.id, excerpt.chapterId)
        assertEquals(chapter.content.indexOf(SECOND), excerpt.startOffset)
    }

    // 根据实际字形取触点与手柄位移，避免假定字体宽度、缩进、系统栏或段距。
    private fun selectFirstGlyph(paragraph: String): Offset {
        val text = compose.onNodeWithText(paragraph, substring = true, useUnmergedTree = true)
        val layouts = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val start = layout.layoutInput.text.text.indexOf(paragraph)
        val first = layout.getBoundingBox(start)
        val target = layout.getBoundingBox(start + 5)
        // 滚动后整章的 Text 原点可能位于视口上方，用未裁剪的原点换算为阅读容器坐标。
        val host = compose.onNodeWithTag(HOST)
        val origin = text.fetchSemanticsNode().positionInRoot - host.fetchSemanticsNode().positionInRoot
        host.performTouchInput { longClick(origin + Offset(first.left + first.width * .3f, first.center.y)) }
        compose.onNodeWithTag("reader-selection-start").assertIsDisplayed()
        compose.onNodeWithTag(END).assertIsDisplayed()
        return target.bottomRight - first.bottomRight
    }

    private fun tapNextZone() {
        compose.onNodeWithTag(HOST).performTouchInput { click(Offset(width * .88f, height * .8f)) }
    }

    private fun showReader(chapter: Chapter = this.chapter): ReaderVisiblePage {
        // 除右下角外均设为菜单，长按若泄漏为点击即使在首页也能检测到。
        val grid = ReaderTapGrid.restore("000000001")
        val style = StyleSettings(fontSizeSp = 16f)
        val format = FormatSettings(indent = 1, blankLines = 1, lineSpacing = 1.4f)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(320.dp, 480.dp).testTag(HOST)) {
                    if (mode == ReaderPageStyle.SCROLL) {
                        ScrollReader(
                            tapGrid = grid, chapters = listOf(chapter), initialIndex = 0,
                            jumpIndex = 0, jumpTick = 0, navTick = 0, navDir = 1,
                            seekRequest = null, onSeekApplied = {}, style = style, format = format,
                            onToggleMenu = { menuOpens++ }, onCurrentIndex = {}, onProgress = { _, _ -> },
                            onVisiblePage = { visible = it }, onBookmarkSelection = { saved.add(it) }
                        )
                    } else {
                        PagedReader(
                            chapter = chapter, style = style, format = format,
                            reader = ReaderSettings(pageStyle = mode, tapGrid = grid), pageStyle = mode,
                            navTick = 0, navDir = 1, seekRequest = null, onSeekApplied = {},
                            previousChapterData = null, nextChapterData = null,
                            onToggleMenu = { menuOpens++ }, onPrevChapter = {}, onNextChapter = {},
                            onProgress = { _, _ -> }, onVisiblePage = { visible = it },
                            onBookmarkSelection = { saved.add(it) }
                        )
                    }
                }
            }
        }
        compose.waitUntil(10_000) { visible?.content?.contains(SECOND) == true }
        compose.mainClock.advanceTimeBy(200L) // 等待分页视口的 120 ms 尺寸防抖。
        return compose.runOnIdle { requireNotNull(visible) }
    }

    companion object {
        private const val SECOND = "山雨落在青石上。"
        private const val HOST = "reader-selection-host"
        private const val END = "reader-selection-end"

        @JvmStatic @Parameterized.Parameters(name = "{0}")
        fun modes() = ReaderPageStyle.options.map { arrayOf(it.first) }
    }
}
