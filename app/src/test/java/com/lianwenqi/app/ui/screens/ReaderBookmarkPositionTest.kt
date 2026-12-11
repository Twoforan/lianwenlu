package com.lianwenqi.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderBookmarkPositionTest {
    @Test
    fun renderedTextMatchesReaderParagraphSpacingAndKeepsSourceCoordinates() {
        val source = "\r\n  第一段\r\n\r\n第二段\n \n末段"
        val map = ReaderBookmarkTextMap("章节名", source, 1)
        assertEquals("章节名\n\n  第一段\n\n第二段\n\n末段", map.text)
        val second = source.indexOf("第二段")
        assertEquals(map.text.indexOf("第二段"), map.renderedOffset(second))
        assertEquals(second, map.sourceOffset(map.text.indexOf("第二段")))
    }

    @Test
    fun anchorSurvivesDifferentTitlesAndParagraphSpacing() {
        val source = "第一段内容\n\n第二段内容\n第三段内容"
        val original = ReaderBookmarkTextMap("短标题", source, 0)
        val restyled = ReaderBookmarkTextMap("更长的新章节标题", source, 3)
        val sourceOffset = source.indexOf("第二段") + 3
        val stored = original.sourceOffset(original.renderedOffset(sourceOffset))
        assertEquals(sourceOffset, stored)
        val newRendered = restyled.renderedOffset(stored)
        assertEquals("内", restyled.text.substring(newRendered, newRendered + 1))
        assertEquals(stored, restyled.sourceOffset(newRendered))
    }

    @Test
    fun visiblePageUsesHalfOpenRangesSoTheNextPageDoesNotTurnThePreviousPageRed() {
        val source = "第一段内容\n第二段内容\n第三段内容"
        val map = ReaderBookmarkTextMap("标题", source, 2)
        val boundary = map.text.indexOf("第二段")
        val first = map.visiblePage(1L, 0, boundary)
        val second = map.visiblePage(1L, boundary, map.text.length)
        val anchor = source.indexOf("第二段")
        assertFalse(first.contains(anchor))
        assertTrue(second.contains(anchor))
        assertEquals("第二段内容\n\n\n第三段内容", second.content)
    }

    @Test
    fun titleAndEmptyChapterStillHaveAStableFirstPageAnchor() {
        val map = ReaderBookmarkTextMap("空章", "", 1)
        assertEquals("空章\n\n（本章暂无正文）", map.text)
        val page = map.visiblePage(4L, 0, map.text.length)
        assertEquals(0, page.startOffset)
        assertTrue(page.contains(0))
        assertEquals(0, map.renderedOffset(0))
    }

    @Test
    fun removedOrShortenedTextClampsOldBookmarksToTheChapterTail() {
        val map = ReaderBookmarkTextMap("标题", "短正文", 0)
        assertEquals(map.text.length, map.renderedOffset(500))
        assertEquals(0, map.renderedOffset(-1))
        assertEquals(3, map.sourceOffset(500))
        val tail = map.visiblePage(1L, 0, map.text.length)
        assertTrue(tail.contains(3))
        assertTrue(tail.contains(500))
        val beforeTail = map.visiblePage(1L, 0, map.text.indexOf("正"))
        assertFalse(beforeTail.contains(500))
        val removed = ReaderBookmarkTextMap("标题", "", 0)
        assertTrue(removed.visiblePage(1L, 0, removed.text.length).contains(500))
    }

    @Test
    fun aStandaloneTrailingCarriageReturnKeepsTheSameTextAndCoordinatesAsTheReader() {
        val map = ReaderBookmarkTextMap("标题", "原文\r", 0)
        assertEquals("标题\n\n原文\r", map.text)
        assertEquals(map.text.lastIndex, map.renderedOffset(2))
        assertEquals(2, map.sourceOffset(map.text.lastIndex))
    }

    @Test
    fun everyBodyCharacterRoundTripsIncludingSurrogatePairsAndIndentation() {
        val source = "  开头😀文字\r\n\r\n下一段🌙结尾"
        val map = ReaderBookmarkTextMap("正文🌟", source, 2)
        source.indices.filter { source[it] != '\r' && source[it] != '\n' }.forEach { offset ->
            assertEquals("source offset $offset", offset, map.sourceOffset(map.renderedOffset(offset)))
        }
    }
}
