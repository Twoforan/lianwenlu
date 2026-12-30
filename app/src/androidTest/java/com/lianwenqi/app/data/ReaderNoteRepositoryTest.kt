package com.lianwenqi.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ReaderNote
import com.lianwenqi.app.data.entity.Volume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderNoteRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: ReaderNoteRepository
    private lateinit var draft: ReaderNote

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repository = ReaderNoteRepository(db)
        val bookId = db.bookDao().insert(Book(title = "笔记测试"))
        val chapterId = db.chapterDao().insert(Chapter(bookId = bookId, title = "第一章", content = "🌙清风\r\n清风过山"))
        draft = ReaderNote(
            bookId = bookId, chapterId = chapterId, characterOffset = 2,
            content = "清风", contextBefore = "🌙", contextAfter = "\r\n清风过山", note = " 原话\n "
        )
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun parallelSavesReuseExactSelectionsAndAllowLongerOrRepeatedQuotes() = runBlocking {
        val book = db.bookDao().getById(draft.bookId)
        val chapter = db.chapterDao().getById(draft.chapterId)
        val writes = List(6) { index ->
            async(Dispatchers.IO) { repository.saveNote(draft.copy(note = index.toString())) }
        }.awaitAll()
        val id = writes.map { it.id }.distinct().single()
        val createdAt = writes.map { it.createdAt }.distinct().single()
        assertTrue(id > 0 && createdAt > 0)
        val longer = repository.saveNote(draft.copy(content = "清风\r\n清风", contextAfter = "过山"))
        val repeated = repository.saveNote(draft.copy(characterOffset = 6, contextBefore = "🌙清风\r\n", contextAfter = "过山"))
        val edited = repository.saveNote(draft.copy(id = id, style = "wavy", enabled = false, createdAt = -1))
        assertEquals(createdAt, edited.createdAt)
        assertEquals(draft.note, edited.note)
        assertTrue(edited.updatedAt >= createdAt)
        assertEquals(setOf(edited, longer, repeated), repository.observeNotes(draft.bookId).first().toSet())
        assertEquals(book, db.bookDao().getById(draft.bookId))
        assertEquals(chapter, db.chapterDao().getById(draft.chapterId))
    }

    @Test
    fun invalidDraftsAndStaleEditsCannotOverwriteAnotherNoteOrResurrectOne() = runBlocking {
        val original = repository.saveNote(draft)
        val otherBook = db.bookDao().insert(Book(title = "另一本"))
        val otherChapter = db.chapterDao().insert(Chapter(bookId = otherBook, title = "另一章", content = "🌙清风"))
        val other = repository.saveNote(draft.copy(bookId = otherBook, chapterId = otherChapter))
        listOf(
            draft.copy(bookId = otherBook), draft.copy(chapterId = otherChapter),
            draft.copy(characterOffset = -1), draft.copy(characterOffset = Int.MAX_VALUE),
            draft.copy(style = "invalid"), draft.copy(content = " \r\n"),
            original.copy(characterOffset = 6), original.copy(content = "清"), other.copy(id = original.id),
            original.copy(note = "风".repeat(100_000))
        ).forEach { expectInvalid(it) }
        repository.deleteNote(otherBook, original.id)
        assertEquals(listOf(original), repository.observeNotes(draft.bookId).first())
        assertEquals(listOf(other), repository.observeNotes(otherBook).first())
        repository.deleteNote(draft.bookId, original.id)
        expectInvalid(original)
        assertTrue(repository.observeNotes(draft.bookId).first().isEmpty())
    }

    @Test
    fun orphanChaptersAreHiddenAndParentDeletesCascade() = runBlocking {
        val first = repository.saveNote(draft)
        val volumeId = db.volumeDao().insert(Volume(bookId = draft.bookId, title = "将删除的分卷"))
        db.chapterDao().moveToVolume(draft.chapterId, volumeId, 0)
        db.volumeDao().deleteById(volumeId)
        assertTrue(repository.observeNotes(draft.bookId).first().isEmpty())
        expectInvalid(first)
        db.chapterDao().moveToVolume(draft.chapterId, null, 0)
        assertEquals(listOf(first), repository.observeNotes(draft.bookId).first())
        db.chapterDao().deleteById(draft.chapterId)
        assertNull(db.readerNoteDao().getById(first.id))
        expectInvalid(draft)
        val replacement = db.chapterDao().insert(Chapter(bookId = draft.bookId, title = "第二章", content = "🌙清风"))
        val second = repository.saveNote(draft.copy(chapterId = replacement))
        db.bookDao().deleteById(draft.bookId)
        assertNull(db.readerNoteDao().getById(second.id))
    }

    @Test
    fun allStylesKeepTheOriginalQuoteAfterChapterEdits() = runBlocking {
        var saved = repository.saveNote(draft)
        db.chapterDao().updateContent(draft.chapterId, "新正文", 22L)
        listOf("solid", "wavy", "dashed", "strike", "marker", "background", "foreground").forEach { style ->
            saved = repository.saveNote(saved.copy(style = style, note = "新备注"))
            assertEquals(style, saved.style)
            assertEquals(draft.content, saved.content)
            assertEquals(saved, repository.observeNotes(draft.bookId).first().single())
        }
    }

    private suspend fun expectInvalid(note: ReaderNote) {
        try {
            repository.saveNote(note)
            throw AssertionError("应拒绝无效或失效的笔记")
        } catch (_: IllegalArgumentException) {
            // 验证在写入前失败。
        }
    }
}
