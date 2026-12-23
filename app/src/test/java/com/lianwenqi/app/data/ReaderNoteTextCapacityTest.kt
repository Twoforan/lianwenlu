package com.lianwenqi.app.data

import com.lianwenqi.app.data.entity.ReaderNote
import org.junit.Assert.assertThrows
import org.junit.Test

class ReaderNoteTextCapacityTest {
    @Test
    fun utf8BudgetIncludesQuoteBothContextFieldsAndComment() {
        val atLimit = ReaderNote(
            bookId = 1, chapterId = 2, characterOffset = 1,
            content = "清风", contextBefore = "🌙", contextAfter = "山",
            note = "x".repeat(ReaderNoteTextCapacity.MAX_UTF8_BYTES - 6 - 4 - 3)
        )
        ReaderNoteTextCapacity.requireFits(atLimit)
        listOf(
            atLimit.copy(content = atLimit.content + " "),
            atLimit.copy(contextBefore = atLimit.contextBefore + " "),
            atLimit.copy(contextAfter = atLimit.contextAfter + " "),
            atLimit.copy(note = atLimit.note + " "),
            atLimit.copy(note = "a".repeat(ReaderNoteTextCapacity.MAX_UTF8_BYTES + 1))
        ).forEach { note ->
            assertThrows(IllegalArgumentException::class.java) { ReaderNoteTextCapacity.requireFits(note) }
        }
    }
}
