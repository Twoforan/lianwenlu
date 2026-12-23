package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.data.entity.ReaderBookmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderBookmarkPositionTest {
    @Test
    fun bookmarkHighlightsOnlyTheExactExcerptAfterReflowAndExcludesTheTitle() {
        val map = ReaderBookmarkTextMap("标题", "清风\r\n\r\n清风过山", 2)
        assertEquals(map.bodyStart, map.renderedOffset(0, "清风"))
        assertEquals(0, map.renderedOffset(0, "标题"))
        assertEquals(map.bodyStart until map.text.indexOf("过"), map.excerptRange(0, "清风\r\n\r\n清风"))
        assertEquals(map.text.lastIndexOf("清风") until map.text.indexOf("过"), map.excerptRange(6, "清风"))
        assertNull(map.excerptRange(6, "修改后的书摘"))
        assertNull(map.excerptRange(500, "清风"))
    }

    @Test
    fun paragraphRangeContainsOnlyBodyTextAndKeepsIndentation() {
        val map = ReaderBookmarkTextMap("章名", "\r\n  甲乙\n丙丁", 3)
        val first = map.text.indexOf("  甲乙")
        val second = map.text.indexOf("丙")
        assertEquals(first, map.bodyStart)
        assertEquals(first until first + 4, map.paragraphAt(first + 3))
        assertEquals(second until map.text.length, map.paragraphAt(second))
        assertNull(map.paragraphAt(0))
        assertNull(map.paragraphAt(first + 4))
        assertNull(map.paragraphAt(second - 1))
        assertNull(map.paragraphAt(map.text.length))
    }

    @Test
    fun excerptUsesOriginalLineBreaksAndAbsoluteOffsetsAcrossParagraphs() {
        val source = "\r\n  第一段\r\n \n\r\n  第二段\n\n"
        val expected = ReaderExcerpt(7L, source.indexOf('一'), "一段\r\n \n\r\n  第二", source.length)
        for (gap in listOf(0, 3)) {
            val map = ReaderBookmarkTextMap("章名", source, gap)
            val start = map.text.indexOf('一')
            val end = map.text.lastIndexOf('段')
            assertEquals(expected, map.excerpt(7L, start, end))
            assertEquals(expected, map.excerpt(7L, end, start))
            assertEquals("  第一段", map.excerpt(7L, 0, map.text.indexOf("  第二"))?.content)
            assertEquals("  第二段", map.excerpt(7L, map.text.indexOf('段') + 1, map.text.length)?.content)
        }
    }

    @Test
    fun excerptRejectsTitlePlaceholderSpacingAndBlankSelections() {
        val empty = ReaderBookmarkTextMap("空章", " \n \r\n", 0)
        assertEquals(empty.text.length, empty.bodyStart)
        assertNull(empty.paragraphAt(empty.text.lastIndex))
        assertNull(empty.excerpt(3L, 0, empty.text.length))
        val map = ReaderBookmarkTextMap("章节", "甲\n  乙", 2)
        assertNull(map.excerpt(3L, 0, map.bodyStart))
        assertNull(map.excerpt(3L, map.bodyStart, map.bodyStart))
        assertNull(map.excerpt(3L, map.bodyStart + 1, map.text.indexOf('乙')))
        assertNull(map.excerpt(3L, map.text.lastIndex - 2, map.text.lastIndex))
    }

    @Test
    fun excerptNeverSplitsAnEmojiAndUsesTheSelectedOccurrence() {
        val source = "甲😀乙\n甲😀乙"
        val map = ReaderBookmarkTextMap("", source, 2)
        val second = map.text.lastIndexOf("😀")
        val expected = ReaderExcerpt(8L, source.lastIndexOf("😀"), "😀", source.length)
        assertEquals(expected, map.excerpt(8L, second, second + 1))
        assertEquals(expected, map.excerpt(8L, second + 1, second + 2))
    }

    @Test
    fun onlyTheSameBookChapterAndStartReuseAnExistingBookmark() {
        val excerpt = ReaderExcerpt(7L, 12, "新选段", 48)
        val saved = ReaderBookmark(
            id = 3L, bookId = 2L, chapterId = 7L, characterOffset = 12, fraction = .5f,
            note = "保留备注", content = "旧摘录", createdAt = 1234L
        )
        val others = listOf(
            saved.copy(id = 4L, bookId = 1L), saved.copy(id = 5L, chapterId = 6L),
            saved.copy(id = 6L, characterOffset = 11)
        )
        val fresh = excerpt.bookmarkDraft(2L, others)
        assertEquals(0L, fresh.id)
        assertEquals("", fresh.note)
        assertEquals(12, fresh.characterOffset)
        assertEquals("新选段", fresh.content)
        assertEquals(.25f, fresh.fraction, 0f)
        val editing = excerpt.bookmarkDraft(2L, others + saved)
        assertEquals(saved.copy(content = "新选段", fraction = .25f), editing)
        assertEquals("旧摘录", saved.content)
    }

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
