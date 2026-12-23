package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ReaderNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderNotePositionTest {
    private val chapter = Chapter(id = 7L, bookId = 2L, title = "清风", content = "清风过山")
    private val note = ReaderNote(id = 3L, bookId = 2L, chapterId = 7L, characterOffset = 0, content = "清风")

    @Test
    fun draftKeepsOriginalUtf16OffsetsAndTrimsContextWithoutSplittingEmoji() {
        val before = "前".repeat(47)
        val after = "后".repeat(47)
        val content = "清风🌙\r\n过山"
        val source = "😀" + before + content + after + "🌟"
        val excerpt = ReaderExcerpt(7L, 49, content, source.length)
        val color = 0xFF123456.toInt()
        val draft = excerpt.noteDraft(chapter.copy(content = source), "wavy", color)
        assertEquals(
            ReaderNote(bookId = 2L, chapterId = 7L, characterOffset = 49, content = content,
                contextBefore = before, contextAfter = after, style = "wavy", color = color),
            draft
        )
    }

    @Test
    fun draftLimitsEachSideTo48CodeUnitsAndAcceptsWholeChapter() {
        val source = "甲".repeat(51) + "清风" + "乙".repeat(52)
        val draft = ReaderExcerpt(7L, 51, "清风", source.length)
            .noteDraft(chapter.copy(content = source), note.style, note.color)
        assertEquals("甲".repeat(48), draft.contextBefore)
        assertEquals("乙".repeat(48), draft.contextAfter)
        val whole = ReaderExcerpt(7L, 0, chapter.content, chapter.content.length)
            .noteDraft(chapter, note.style, note.color)
        assertEquals("", whole.contextBefore)
        assertEquals("", whole.contextAfter)
    }

    @Test
    fun draftRejectsWrongChapterOrChangedSelection() {
        val excerpt = ReaderExcerpt(7L, 0, "清风", 4)
        assertThrows(IllegalArgumentException::class.java) {
            excerpt.noteDraft(chapter.copy(id = 8L), note.style, note.color)
        }
        assertThrows(IllegalArgumentException::class.java) {
            excerpt.noteDraft(chapter.copy(content = "忽有清风过山"), note.style, note.color)
        }
    }

    @Test
    fun originalLocationWinsEvenIfAnotherOccurrenceMatchesMoreContext() {
        val saved = note.copy(contextBefore = "有", contextAfter = "过山")
        assertEquals(0, saved.locateIn("清风入梦，又有清风过山"))
    }

    @Test
    fun relocationRequiresOneBestMatchAndConsidersBothSides() {
        val saved = note.copy(contextBefore = "有", contextAfter = "过山")
        val tie = "有清风入梦，听清风过山"
        assertNull(saved.locateIn(tie))
        val best = tie + "，又有清风过山，听清风过山"
        assertEquals(best.indexOf("有清风过山") + 1, saved.locateIn(best))
        assertEquals(1, saved.locateIn("听清风入梦"))
        assertNull(saved.locateIn("听清风，盼清风"))
        assertNull(saved.locateIn("原文已删除"))
        assertNull(saved.copy(content = " ").locateIn(" "))
        assertNull(saved.copy(content = "").locateIn(""))
    }

    @Test
    fun findUsesChapterRelocatedOffsetAndFullSelectionForOverlappingNotes() {
        val longer = note.copy(id = 4L, content = "清风过山")
        val moved = chapter.copy(content = "忽有清风过山")
        val notes = ReaderNotes(listOf(note, longer), listOf(moved))
        val excerpt = ReaderExcerpt(7L, 2, "清风", moved.content.length)
        assertEquals(2, notes.location(note))
        assertEquals(note, notes.find(excerpt))
        assertEquals(longer, notes.find(excerpt.copy(content = longer.content)))
        assertNull(notes.find(excerpt.copy(content = "清风过")))
        assertNull(notes.find(excerpt.copy(startOffset = 0)))
        assertNull(notes.find(excerpt.copy(chapterId = 8L)))
    }

    @Test
    fun rangesClipToEachPageAfterReflowAndExcludeTitleAndTouchingEdges() {
        val source = "清风\r\n\r\n过山入梦"
        val saved = note.copy(content = "清风\r\n\r\n过山")
        val notes = ReaderNotes(listOf(saved), listOf(chapter.copy(content = source)))
        for (gap in listOf(0, 3)) {
            val map = ReaderBookmarkTextMap(chapter.title, source, gap)
            val split = map.text.indexOf('过')
            val end = map.text.indexOf('入')
            assertTrue(notes.ranges(7L, map, 0, map.bodyStart).isEmpty())
            assertEquals(listOf(ReaderNoteRange(saved, map.bodyStart, split)), notes.ranges(7L, map, 0, split))
            assertEquals(listOf(ReaderNoteRange(saved, 0, 2)), notes.ranges(7L, map, split, map.text.length - split))
            assertTrue(notes.ranges(7L, map, end, map.text.length - end).isEmpty())
        }
    }

    @Test
    fun overlappingMarksPutTheMostRecentlyEditedNoteOnTop() {
        val source = chapter.copy(content = "清风过山")
        val map = ReaderBookmarkTextMap("", source.content, 0)
        val old = note.copy(id = 1L, characterOffset = 0, content = source.content, updatedAt = 1L)
        val recent = note.copy(id = 2L, characterOffset = 1, content = "风", updatedAt = 2L)
        val notes = ReaderNotes(listOf(recent, old), listOf(source))
        val ranges = notes.ranges(source.id, map, 0, map.text.length)
        assertEquals(listOf(old, recent), ranges.map { it.note })
    }

    @Test
    fun rangesDrawOnlyEnabledResolvedNotesFromTheRequestedChapter() {
        val moved = chapter.copy(content = "忽有清风过山")
        val map = ReaderBookmarkTextMap("", moved.content, 0)
        val disabled = note.copy(id = 4L, content = "过山", enabled = false)
        val lost = note.copy(id = 5L, content = "失效")
        val other = note.copy(id = 6L, chapterId = 8L)
        val notes = ReaderNotes(listOf(disabled, lost, other, note), listOf(moved, moved.copy(id = 8L)))
        assertEquals(4, notes.location(disabled))
        assertNull(notes.location(lost))
        assertEquals(listOf(ReaderNoteRange(note, 2, 4)), notes.ranges(7L, map, 0, map.text.length))
    }
}
