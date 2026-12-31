package com.lianwenqi.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.ReaderBookmark
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.sync.newId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LanMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val name = "lan-migration-${newId()}.db"

    @After
    fun cleanUp() {
        context.deleteDatabase(name)
    }

    @Test
    fun upgradeFrom45PreservesBookAndReopeningPreservesIdentityAndBaseline() = runBlocking {
        val book = Book(id = 11, title = "旧书", intro = "🌙", coverPath = "local", styleId = 4, aiModelId = 5)
        val volume = Volume(id = 12, bookId = book.id, title = "旧卷")
        val chapter = Chapter(id = 13, bookId = book.id, volumeId = volume.id, title = "旧章", summary = "旧梗概", content = "旧稿", lastCursor = 1)
        val outline = OutlineItem(id = 14, bookId = book.id, category = "典故", title = "神话", pinned = true)
        val bookmark = ReaderBookmark(id = 15, bookId = book.id, chapterId = chapter.id, characterOffset = 1, fraction = .5f, note = "备注", content = "摘录", createdAt = 12)
        withDb { db ->
            db.bookDao().insert(book)
            db.volumeDao().insert(volume)
            db.chapterDao().insert(chapter)
            db.outlineDao().insert(outline)
            db.readerBookmarkDao().insert(bookmark)
        }
        // 去掉 v46 的同步表和 v47 的笔记表，按 v45 文件交给 Room 完整验证升级后的 schema。
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { legacy ->
            legacy.execSQL("DROP TABLE lan_baseline")
            legacy.execSQL("DROP TABLE lan_identity")
            legacy.execSQL("DROP TABLE IF EXISTS reader_note")
            legacy.version = 45
        }
        val desktopId = newId()
        val before = withDb { db ->
            assertEquals(49, db.openHelper.writableDatabase.version)
            assertEquals(book, db.bookDao().getById(book.id))
            assertEquals(volume, db.volumeDao().getById(volume.id))
            assertEquals(chapter, db.chapterDao().getById(chapter.id))
            assertEquals(outline, db.outlineDao().getById(outline.id))
            assertEquals(bookmark, db.readerBookmarkDao().getById(bookmark.id))
            assertTrue(db.lanSyncDao().identities(book.id).isEmpty())
            val store = LanBookStore(db)
            val snapshot = store.snapshot(book.id, desktopId)
            val draft = requireNotNull(snapshot.draft)
            assertTrue(snapshot.baseline.isEmpty())
            store.apply(snapshot, desktopId, draft)
            assertEquals(book, db.bookDao().getById(book.id))
            draft
        }
        withDb { db ->
            val reopened = LanBookStore(db).snapshot(book.id, desktopId)
            assertEquals(before, reopened.draft)
            assertEquals(before.fingerprints(), reopened.baseline)
            assertEquals(4, db.lanSyncDao().identities(book.id).size)
            assertEquals(4, db.lanSyncDao().baseline(book.id, desktopId).size)
            db.bookDao().deleteById(book.id)
            assertTrue(db.lanSyncDao().identities(book.id).isEmpty())
            assertTrue(db.lanSyncDao().baseline(book.id, desktopId).isEmpty())
            assertTrue(db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { !it.moveToFirst() })
        }
    }

    private suspend fun <T> withDb(block: suspend (AppDatabase) -> T): T {
        val db = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_45_46, AppDatabase.MIGRATION_46_47, AppDatabase.MIGRATION_47_48, AppDatabase.MIGRATION_48_49).build()
        return try { block(db) } finally { db.close() }
    }
}
