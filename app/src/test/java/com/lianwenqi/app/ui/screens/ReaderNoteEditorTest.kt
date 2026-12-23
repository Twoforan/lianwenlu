package com.lianwenqi.app.ui.screens

import androidx.compose.ui.geometry.Rect
import com.lianwenqi.app.data.ReaderNoteTextCapacity
import com.lianwenqi.app.data.entity.ReaderNote
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderNoteEditorTest {
    private val fresh = ReaderNote(bookId = 2L, chapterId = 7L, characterOffset = 1, content = "清风")
    private val saved = fresh.copy(id = 42L, createdAt = 123L)
    private val writes = mutableListOf<ReaderNote>()
    private val deletions = mutableListOf<ReaderNote>()
    private var closes = 0

    private fun TestScope.editor(
        initial: ReaderNote = saved,
        anchor: Rect? = Rect.Zero,
        persist: suspend (ReaderNote) -> ReaderNote = { it }
    ) = ReaderNoteEditor(
        initial = initial, anchor = anchor, scope = this,
        save = {
            writes.add(it)
            persist(it)
        },
        delete = { deletions.add(it) },
        close = { closes++ }
    )

    @Test
    fun quickStartOnlyCreatesNewNotesAndClosingUnchangedDoesNotWriteAgain() = runTest {
        val existing = editor()
        existing.start()
        runCurrent()
        assertTrue(writes.isEmpty())
        val creating = editor(fresh) { saved }
        creating.start()
        runCurrent()
        assertEquals(listOf(fresh), writes)
        assertEquals(0, closes)
        creating.dismiss()
        runCurrent()
        assertEquals(listOf(fresh), writes)
        assertEquals(1, closes)
    }

    @Test
    fun typingRestarts450msDebounceAndStyleChangesFlushImmediately() = runTest {
        val editor = editor()
        editor.change(saved.copy(note = "第"))
        advanceTimeBy(300)
        val typed = saved.copy(note = "第一笔")
        editor.change(typed)
        advanceTimeBy(449)
        runCurrent()
        assertTrue(writes.isEmpty())
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf(typed), writes)

        editor.change(typed.copy(note = "第二笔"))
        runCurrent()
        val styled = editor.draft.copy(style = "solid", color = 0xFF234567.toInt())
        editor.change(styled)
        runCurrent()
        assertEquals(listOf(typed, styled), writes)
        advanceUntilIdle()
        assertEquals(listOf(typed, styled), writes)
        assertEquals(0, closes)
    }

    @Test
    fun closeDuringInsertUsesReturnedIdAndOnlyWritesTheLatestEdit() = runTest {
        val inserted = CompletableDeferred<ReaderNote>()
        val editor = editor(fresh) { if (it.id == 0L) inserted.await() else it }
        editor.start()
        runCurrent()
        assertEquals(listOf(fresh), writes)
        editor.change(fresh.copy(style = "wavy"))
        runCurrent()
        editor.change(editor.draft.copy(note = "最终输入"))
        editor.dismiss()
        runCurrent()
        assertTrue(editor.finishing)
        assertEquals(0, closes)
        assertEquals(listOf(fresh), writes)

        inserted.complete(saved)
        advanceUntilIdle()
        assertEquals(listOf(fresh, saved.copy(style = "wavy", note = "最终输入")), writes)
        assertEquals(1, closes)
    }

    @Test
    fun removeWaitsForInsertAndCancelsDelayedWrites() = runTest {
        val inserted = CompletableDeferred<ReaderNote>()
        val editor = editor(fresh) { inserted.await() }
        editor.start()
        runCurrent()
        assertEquals(listOf(fresh), writes)
        editor.change(fresh.copy(note = "待保存"))
        runCurrent()
        editor.remove()
        editor.dismiss()
        advanceTimeBy(1000)
        assertTrue(deletions.isEmpty())
        assertEquals(0, closes)
        inserted.complete(saved)
        advanceUntilIdle()
        assertEquals(listOf(saved), deletions)
        assertEquals(listOf(fresh), writes)
        assertEquals(1, closes)
    }

    @Test
    fun quickDismissFlushesLatestTextOnceAndIgnoresFurtherActions() = runTest {
        val editor = editor()
        val latest = saved.copy(note = "尚未到自动保存时间")
        editor.change(latest)
        runCurrent()
        editor.dismiss()
        editor.finish()
        editor.remove()
        editor.change(saved)
        runCurrent()
        assertEquals(listOf(latest), writes)
        assertEquals(1, closes)
        advanceUntilIdle()
        assertEquals(listOf(latest), writes)
        assertTrue(deletions.isEmpty())
        assertEquals(1, closes)
    }

    @Test
    fun catalogDismissDiscardsEditsAndConfirmationAppliesThem() = runTest {
        val changed = saved.copy(style = "dashed", note = "目录备注", enabled = false)
        val cancelled = editor(anchor = null)
        cancelled.start()
        cancelled.change(changed)
        cancelled.dismiss()
        cancelled.dismiss()
        cancelled.finish()
        advanceUntilIdle()
        assertTrue(writes.isEmpty())
        assertEquals(1, closes)

        val confirmed = editor(anchor = null)
        confirmed.change(changed)
        advanceUntilIdle()
        assertTrue(writes.isEmpty())
        confirmed.finish()
        runCurrent()
        assertEquals(listOf(changed), writes)
        assertEquals(2, closes)
    }

    @Test
    fun failedSavePreservesDraftAndCanBeRetried() = runTest {
        val editor = editor { if (writes.size == 1) error("写入失败") else it }
        val latest = saved.copy(note = "保留此内容")
        editor.change(latest)
        editor.finish()
        runCurrent()
        assertEquals("写入失败", editor.error)
        assertFalse(editor.finishing)
        assertEquals(latest, editor.draft)
        assertEquals(0, closes)
        editor.finish()
        advanceUntilIdle()
        assertNull(editor.error)
        assertEquals(listOf(latest, latest), writes)
        assertEquals(1, closes)
    }

    @Test
    fun oversizedInputCanBeDiscardedAfterSaveErrorWithoutChangingStoredNote() = runTest {
        val editor = editor()
        editor.discardUnsaved()
        assertEquals(0, closes)
        editor.change(saved.copy(note = "x".repeat(ReaderNoteTextCapacity.MAX_UTF8_BYTES)))
        editor.dismiss()
        runCurrent()
        assertTrue(!editor.error.isNullOrBlank())
        assertFalse(editor.finishing)
        assertEquals(0, closes)
        editor.discardUnsaved()
        editor.discardUnsaved()
        editor.finish()
        advanceUntilIdle()
        assertTrue(writes.isEmpty())
        assertTrue(deletions.isEmpty())
        assertEquals(1, closes)
    }
}
