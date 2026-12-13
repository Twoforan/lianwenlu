package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.data.ReaderProgress
import com.lianwenqi.app.data.entity.Chapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderEntryPositionTest {
    private val chapters = (1L..3L).map { Chapter(id = it, bookId = 1L, title = "Chapter $it", content = "Text") }

    @Test
    fun savedChapterAndItsExactFractionTakePriorityOverTheRouteChapter() {
        val saved = ReaderProgress(3L, 0.625f)
        assertEquals(saved, resolveReaderEntryProgress(chapters, 1L, saved))
    }

    @Test
    fun smallSavedFractionIsNotDiscarded() {
        val saved = ReaderProgress(3L, 0.005f)
        assertEquals(saved, resolveReaderEntryProgress(chapters, 1L, saved))
    }

    @Test
    fun missingSavedPositionOpensTheRequestedChapterAtItsStart() {
        assertEquals(ReaderProgress(2L, 0f), resolveReaderEntryProgress(chapters, 2L, null))
    }

    @Test
    fun deletedSavedChapterFallsBackToTheRequestedChapter() {
        assertEquals(ReaderProgress(2L, 0f), resolveReaderEntryProgress(chapters, 2L, ReaderProgress(9L, .8f)))
    }

    @Test
    fun deletedRouteAndSavedChaptersFallBackToTheFirstAvailableChapter() {
        assertEquals(ReaderProgress(1L, 0f), resolveReaderEntryProgress(chapters, 8L, ReaderProgress(9L, .8f)))
    }

    @Test
    fun anEmptyBookHasNoPositionToSeekOrSave() {
        assertNull(resolveReaderEntryProgress(emptyList(), 8L, ReaderProgress(9L, .8f)))
    }
}
