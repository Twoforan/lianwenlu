package com.lianwenqi.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.creativepersona.data.CreativePersonaAnalysis
import com.lianwenqi.app.creativepersona.data.CreativePersonaCheckpoint
import com.lianwenqi.app.creativepersona.data.CreativePersonaProfile
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.StyleProfile
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Uses actual Room upgrade/schema validation, never destructive migration or the app's real DB. */
@RunWith(AndroidJUnit4::class)
class ReaderBookmarkMigrationTest {
    private lateinit var context: Context
    private lateinit var databaseName: String

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        databaseName = "reader-bookmark-migration-${UUID.randomUUID()}.db"
    }

    @After
    fun tearDown() {
        context.deleteDatabase(databaseName)
    }

    @Test
    fun migration42To43PreservesBookChapterStyleAndCurrentCreativePersonaDataAndBookmarksReopen() = runBlocking {
        val book = Book(id = 11, title = "v42 书籍", intro = "保留原简介", aiModelId = 7)
        val chapter = Chapter(id = 21, bookId = book.id, title = "v42 章节", content = "原文🌙", lastCursor = 3)
        val style = StyleProfile(id = 31, name = "旧文风", analysisJson = "{\"diction\":[\"克制\"]}")
        val persona = CreativePersonaProfile(id = 41, name = "v42 档案", workTitle = "作品", generation = 5)
        val checkpoint = CreativePersonaCheckpoint(persona.id, "v2:work", "未完成汇总保持原样")
        val analysis = CreativePersonaAnalysis(
            id = 51, profileId = persona.id, profileSummary = "v42 当前报告",
            dimensionsJson = "[]", motifsJson = "[]", contradictionsJson = "[]", emotionalTone = "温和"
        )
        withDatabase { seed ->
            seed.bookDao().insert(book)
            seed.chapterDao().insert(chapter)
            seed.styleProfileDao().insert(style)
            seed.creativePersonaDao().insertProfile(persona)
            seed.creativePersonaDao().upsertCheckpoint(checkpoint)
            seed.creativePersonaDao().insertAnalysis(analysis)
            seed.openHelper.writableDatabase.execSQL(
                "INSERT INTO creative_persona_history (id, profileId, version, payloadJson, createdAt) VALUES (61, ?, 1, ?, 123)",
                arrayOf<Any>(persona.id, "旧协议归档保持原样")
            )
        }
        // Restore the v42 bookmark and model columns before validating the migration to v46.
        SQLiteDatabase.openDatabase(context.getDatabasePath(databaseName).path, null, SQLiteDatabase.OPEN_READWRITE).use { legacy ->
            legacy.execSQL("DROP TABLE reader_bookmark")
            AgentMigrationFixture.removePreferenceRuleNameColumn(legacy)
            AgentMigrationFixture.removeAiModelCreativePersonaColumn(legacy)
            legacy.execSQL("DROP TABLE IF EXISTS reader_note")
            legacy.version = 42
        }

        val bookmark = withDatabase { migrated ->
            assertEquals(49, migrated.openHelper.writableDatabase.version)
            assertEquals(book, migrated.bookDao().getById(book.id))
            assertEquals(chapter, migrated.chapterDao().getById(chapter.id))
            assertEquals(style, migrated.styleProfileDao().getById(style.id))
            assertEquals(persona, migrated.creativePersonaDao().getProfile(persona.id))
            assertEquals(checkpoint, migrated.creativePersonaDao().getCheckpoint(persona.id, checkpoint.key))
            assertEquals(analysis, migrated.creativePersonaDao().getAnalysis(persona.id))
            migrated.openHelper.readableDatabase.query("SELECT payloadJson FROM creative_persona_history WHERE id = 61").use {
                assertTrue(it.moveToFirst())
                assertEquals("旧协议归档保持原样", it.getString(0))
            }
            val repository = ReaderBookmarkRepository(migrated)
            assertTrue(repository.observeBookmarks(book.id).first().isEmpty())
            assertBookmarkSchema(migrated)
            repository.saveBookmark(book.id, chapter.id, 2, .5f, "迁移后备注", "可编辑摘录🌙")
        }
        withDatabase { reopened ->
            val dao = reopened.readerBookmarkDao()
            assertEquals(bookmark, dao.getById(bookmark.id))
            assertEquals(listOf(bookmark), ReaderBookmarkRepository(reopened).observeBookmarks(book.id).first())
            assertEquals(-1L, dao.insert(bookmark.copy(id = 0, note = "重复插入")))
            reopened.chapterDao().deleteById(chapter.id)
            assertNull(dao.getById(bookmark.id))
            val newChapter = reopened.chapterDao().insert(Chapter(bookId = book.id, title = "验证书籍级联"))
            val other = ReaderBookmarkRepository(reopened).saveBookmark(book.id, newChapter, 0, 0f, "", "")
            reopened.bookDao().deleteById(book.id)
            assertNull(dao.getById(other.id))
            assertEquals(persona, reopened.creativePersonaDao().getProfile(persona.id))
            assertTrue(reopened.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { !it.moveToFirst() })
        }
    }

    @Test
    fun legacy30DatabaseCanMigrateThroughCreativePersonaVersionsTo46AndStoreBookmarks() = runBlocking {
        AgentMigrationFixture.createV30Database(context, databaseName)
        val migrated = Room.databaseBuilder(context, AppDatabase::class.java, databaseName)
            .addMigrations(
                AppDatabase.MIGRATION_30_31,
                AppDatabase.MIGRATION_31_32,
                AppDatabase.MIGRATION_32_33,
                AppDatabase.MIGRATION_33_34,
                AppDatabase.MIGRATION_34_35,
                AppDatabase.MIGRATION_35_36,
                AppDatabase.MIGRATION_36_37,
                AppDatabase.MIGRATION_37_38,
                AppDatabase.MIGRATION_38_39,
                AppDatabase.MIGRATION_39_40,
                AppDatabase.MIGRATION_40_41,
                AppDatabase.MIGRATION_41_42,
                AppDatabase.MIGRATION_42_43,
                AppDatabase.MIGRATION_43_44,
                AppDatabase.MIGRATION_44_45,
                AppDatabase.MIGRATION_45_46,
                AppDatabase.MIGRATION_46_47,
                AppDatabase.MIGRATION_47_48, AppDatabase.MIGRATION_48_49
            ).allowMainThreadQueries().build()
        try {
            assertEquals(49, migrated.openHelper.writableDatabase.version)
            assertEquals("旧书", migrated.bookDao().getById(1)!!.title)
            assertEquals("旧正文", migrated.chapterDao().getById(1)!!.content)
            assertEquals("旧任务", migrated.agentTaskDao().getTask(1)!!.title)
            assertTrue(migrated.creativePersonaDao().getProfiles().isEmpty())
            val bookmark = ReaderBookmarkRepository(migrated).saveBookmark(1, 1, 0, 0f, "旧书也可标记", "旧正文")
            assertEquals(bookmark, migrated.readerBookmarkDao().getById(bookmark.id))
            assertBookmarkSchema(migrated)
        } finally {
            migrated.close()
        }
    }

    private fun assertBookmarkSchema(db: AppDatabase) {
        val sqlite = db.openHelper.readableDatabase
        val uniqueIndices = sqlite.query("PRAGMA index_list(reader_bookmark)").use { cursor ->
            buildSet {
                while (cursor.moveToNext()) {
                    if (cursor.getInt(cursor.getColumnIndexOrThrow("unique")) == 1) {
                        add(cursor.getString(cursor.getColumnIndexOrThrow("name")))
                    }
                }
            }
        }
        assertTrue("index_reader_bookmark_bookId_chapterId_characterOffset" in uniqueIndices)
        val parents = sqlite.query("PRAGMA foreign_key_list(reader_bookmark)").use { cursor ->
            buildMap {
                while (cursor.moveToNext()) {
                    put(cursor.getString(cursor.getColumnIndexOrThrow("table")), cursor.getString(cursor.getColumnIndexOrThrow("on_delete")))
                }
            }
        }
        assertEquals(mapOf("book" to "CASCADE", "chapter" to "CASCADE"), parents)
        assertTrue(sqlite.query("PRAGMA foreign_key_check").use { !it.moveToFirst() })
    }

    private suspend fun <T> withDatabase(block: suspend (AppDatabase) -> T): T {
        val db = Room.databaseBuilder(context, AppDatabase::class.java, databaseName)
            .addMigrations(AppDatabase.MIGRATION_42_43, AppDatabase.MIGRATION_43_44, AppDatabase.MIGRATION_44_45, AppDatabase.MIGRATION_45_46, AppDatabase.MIGRATION_46_47, AppDatabase.MIGRATION_47_48, AppDatabase.MIGRATION_48_49).allowMainThreadQueries().build()
        return try { block(db) } finally { db.close() }
    }
}
