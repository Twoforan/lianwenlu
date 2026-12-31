package com.lianwenqi.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ReaderBookmark
import com.lianwenqi.app.data.entity.ReaderNote
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderNoteMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val name = "reader-note-migration-${UUID.randomUUID()}.db"

    @After
    fun tearDown() {
        context.deleteDatabase(name)
    }

    @Test
    fun upgradeFrom46KeepsBookmarkTextAndCreatesAnEmptyIndependentNoteTable() = runBlocking {
        val book = Book(id = 11, title = "旧书")
        val chapter = Chapter(id = 12, bookId = book.id, title = "旧章", content = "原文🌙", lastCursor = 2)
        val bookmarks = listOf(
            ReaderBookmark(13, book.id, chapter.id, 0, 0f, " 旧备注\n ", "手动改过的摘录", 99),
            ReaderBookmark(14, book.id, chapter.id, 2, .5f, "🌙", "🌙", 100)
        )
        withDb { db ->
            db.bookDao().insert(book)
            db.chapterDao().insert(chapter)
            bookmarks.forEach { db.readerBookmarkDao().insert(it) }
        }
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("DROP TABLE reader_note")
            it.version = 46
        }
        val saved = withDb { db ->
            val repository = ReaderNoteRepository(db)
            assertEquals(49, db.openHelper.writableDatabase.version)
            assertTrue(repository.observeNotes(book.id).first().isEmpty())
            assertEquals(book, db.bookDao().getById(book.id))
            assertEquals(chapter, db.chapterDao().getById(chapter.id))
            bookmarks.forEach { assertEquals(it, db.readerBookmarkDao().getById(it.id)) }
            repository.saveNote(ReaderNote(
                bookId = book.id, chapterId = chapter.id, characterOffset = 2, content = "🌙",
                contextBefore = "原文", style = "strike", color = 0xFF42AB98.toInt(), note = "  新笔记\n", enabled = false
            ))
        }
        withDb { db ->
            val repository = ReaderNoteRepository(db)
            assertEquals(listOf(saved), repository.observeNotes(book.id).first())
            repository.deleteNote(book.id, saved.id)
            assertTrue(repository.observeNotes(book.id).first().isEmpty())
            bookmarks.forEach { assertEquals(it, db.readerBookmarkDao().getById(it.id)) }
            assertTrue(db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { !it.moveToFirst() })
        }
    }

    private suspend fun <T> withDb(block: suspend (AppDatabase) -> T): T {
        val db = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_46_47, AppDatabase.MIGRATION_47_48, AppDatabase.MIGRATION_48_49).build()
        return try { block(db) } finally { db.close() }
    }
}
