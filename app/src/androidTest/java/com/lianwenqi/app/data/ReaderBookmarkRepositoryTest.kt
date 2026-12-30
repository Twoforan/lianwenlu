package com.lianwenqi.app.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ReaderBookmark
import com.lianwenqi.app.data.entity.Volume
import java.util.UUID
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderBookmarkRepositoryTest {
    private lateinit var context: Context
    private lateinit var databaseName: String
    private lateinit var db: AppDatabase
    private lateinit var repository: ReaderBookmarkRepository
    private var bookId = 0L
    private var chapterId = 0L

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        databaseName = "reader-bookmarks-${UUID.randomUUID()}.db"
        openDatabase()
        bookId = db.bookDao().insert(Book(title = "书签测试"))
        chapterId = db.chapterDao().insert(Chapter(bookId = bookId, title = "第一章", content = "原始章节正文🌙"))
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun editableNoteAndExcerptAndCharacterPositionSurviveReopenWithoutChangingChapter() = runBlocking {
        val originalBook = db.bookDao().getById(bookId)
        val originalChapter = db.chapterDao().getById(chapterId)
        val saved = repository.saveBookmark(bookId, chapterId, 7, .4f, "  备注\n🌙  ", "用户编辑的摘录\n与正文不同")
        assertTrue(saved.id > 0)
        assertTrue(saved.createdAt > 0)
        assertEquals(saved, Json.decodeFromString<ReaderBookmark>(Json.encodeToString(saved)))
        db.close()
        openDatabase()

        assertEquals(saved, repository.observeBookmarks(bookId).first().single())
        assertEquals(saved, db.readerBookmarkDao().getById(saved.id))
        assertEquals(originalBook, db.bookDao().getById(bookId))
        assertEquals(originalChapter, db.chapterDao().getById(chapterId))
    }

    @Test
    fun samePositionUpdatesEditableFieldsAndPreservesIdentityAndCreationTime() = runBlocking {
        val original = ReaderBookmark(
            bookId = bookId, chapterId = chapterId, characterOffset = 4,
            fraction = .1f, note = "原备注", content = "原摘录", createdAt = 123L
        )
        val id = db.readerBookmarkDao().insert(original)
        val updated = repository.saveBookmark(bookId, chapterId, 4, .8f, "新备注", "新摘录")
        assertEquals(original.copy(id = id, fraction = .8f, note = "新备注", content = "新摘录"), updated)
        assertEquals(listOf(updated), repository.observeBookmarks(bookId).first())
        val cleared = repository.saveBookmark(bookId, chapterId, 4, 2f, "", "")
        assertEquals(updated.copy(fraction = 1f, note = "", content = ""), cleared)
        assertEquals(1, repository.observeBookmarks(bookId).first().size)
        assertEquals(0f, repository.saveBookmark(bookId, chapterId, 4, -1f, "", "").fraction, 0f)
    }

    @Test
    fun exactCombinedUtf8CapacityCanBeSavedUpdatedAndReopenedWithoutClipping() = runBlocking {
        val limit = 256 * 1024
        val note = "中"
        val content = "😀".repeat((limit - 3) / 4) + "a"
        assertEquals(limit, note.toByteArray(Charsets.UTF_8).size + content.toByteArray(Charsets.UTF_8).size)
        val saved = repository.saveBookmark(bookId, chapterId, 2, .3f, note, content)
        val updated = repository.saveBookmark(bookId, chapterId, 2, .7f, content, note)
        assertEquals(saved.copy(fraction = .7f, note = content, content = note), updated)
        db.close()
        openDatabase()
        assertEquals(listOf(updated), repository.observeBookmarks(bookId).first())
        assertEquals(updated, db.readerBookmarkDao().getById(saved.id))
    }

    @Test
    fun oversizedBookmarkFieldsAreRejectedWithoutInsertingAnyRow() = runBlocking {
        val limit = 256 * 1024
        val chinese = "中".repeat(limit / 3 + 1)
        val hugePaste = "中".repeat(1_200_000)
        val pairs = listOf(
            "" to chinese, chinese to "",
            "a".repeat(limit / 2) to "b".repeat(limit / 2 + 1),
            "" to hugePaste, hugePaste to ""
        )
        for ((note, content) in pairs) {
            val error = runCatching { repository.saveBookmark(bookId, chapterId, 0, 0f, note, content) }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException)
            assertTrue(error?.message.orEmpty().contains("缩短"))
            assertTrue(repository.observeBookmarks(bookId).first().isEmpty())
            assertEquals(0L, db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM reader_bookmark").use {
                check(it.moveToFirst()); it.getLong(0)
            })
        }
    }

    @Test
    fun oversizedSamePositionUpdatesPreserveTheExistingBookmarkAndItsIdentity() = runBlocking {
        val dao = db.readerBookmarkDao()
        val original = ReaderBookmark(
            bookId = bookId, chapterId = chapterId, characterOffset = 4,
            fraction = .2f, note = "原备注", content = "保留原摘录", createdAt = 123L
        )
        val saved = original.copy(id = dao.insert(original))
        val limit = 256 * 1024
        val emoji = "😀".repeat(limit / 4)
        val pairs = listOf("a" to emoji, emoji to "a", "新备注" to "中".repeat(1_200_000))
        for ((note, content) in pairs) {
            val error = runCatching { repository.saveBookmark(bookId, chapterId, 4, .9f, note, content) }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException)
            assertTrue(error?.message.orEmpty().contains("过长"))
            assertEquals(saved, dao.getById(saved.id))
            assertEquals(listOf(saved), repository.observeBookmarks(bookId).first())
        }
        db.close()
        openDatabase()
        assertEquals(listOf(saved), repository.observeBookmarks(bookId).first())
    }

    @Test
    fun concurrentSavesFromDifferentRepositoriesCannotDuplicateTheSamePosition() = runBlocking {
        val saved = coroutineScope {
            (0 until 8).map { index ->
                async(Dispatchers.Default) {
                    ReaderBookmarkRepository(db).saveBookmark(bookId, chapterId, 3, .5f, "备注$index", "摘录$index")
                }
            }.awaitAll()
        }
        assertEquals(1, saved.map { it.id }.distinct().size)
        assertEquals(1, saved.map { it.createdAt }.distinct().size)
        assertEquals(1, repository.observeBookmarks(bookId).first().size)
        val otherPosition = repository.saveBookmark(bookId, chapterId, 5, .5f, "另一个位置", "")
        assertTrue(otherPosition.id != saved.first().id)
        assertEquals(2, repository.observeBookmarks(bookId).first().size)
    }

    @Test
    fun observationsEmitInStableNewestFirstOrderAndDeletingCannotCrossBooks() = runBlocking {
        val otherBook = db.bookDao().insert(Book(title = "另一书籍"))
        val otherChapter = db.chapterDao().insert(Chapter(bookId = otherBook, title = "另一章节"))
        val foreign = repository.saveBookmark(otherBook, otherChapter, 0, 0f, "其它书签", "")
        val first = db.readerBookmarkDao().insert(ReaderBookmark(
            bookId = bookId, chapterId = chapterId, characterOffset = 0,
            fraction = 0f, note = "第一条", content = "", createdAt = 1L
        ))
        val second = db.readerBookmarkDao().insert(ReaderBookmark(
            bookId = bookId, chapterId = chapterId, characterOffset = 1,
            fraction = .1f, note = "第二条", content = "", createdAt = 1L
        ))
        assertEquals(listOf(second, first), repository.observeBookmarks(bookId).first().map { it.id })
        repository.deleteBookmark(bookId, foreign.id)
        repository.deleteBookmark(bookId, Long.MAX_VALUE)
        assertEquals(foreign, db.readerBookmarkDao().getById(foreign.id))

        val changed = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(5_000) { repository.observeBookmarks(bookId).first { rows -> rows.none { it.id == second } } }
        }
        repository.deleteBookmark(bookId, second)
        assertEquals(listOf(first), changed.await().map { it.id })
        assertEquals(listOf(foreign), repository.observeBookmarks(otherBook).first())
    }

    @Test
    fun missingDeletedOrForeignChaptersAndInvalidPositionsAreRejectedWithoutWrites() = runBlocking {
        val otherBook = db.bookDao().insert(Book(title = "其它书"))
        val otherVolume = db.volumeDao().insert(Volume(bookId = otherBook, title = "其它书分卷"))
        val foreignChapter = db.chapterDao().insert(Chapter(bookId = otherBook, title = "其它书章节"))
        val orphan = db.chapterDao().insert(Chapter(bookId = bookId, volumeId = Long.MAX_VALUE, title = "已删分卷"))
        val mismatched = db.chapterDao().insert(Chapter(bookId = bookId, volumeId = otherVolume, title = "跨书分卷"))
        val deleted = db.chapterDao().insert(Chapter(bookId = bookId, title = "已删章节"))
        db.chapterDao().deleteById(deleted)
        listOf(foreignChapter, orphan, mismatched, deleted, Long.MAX_VALUE).forEach { invalidChapter ->
            expectInvalid { repository.saveBookmark(bookId, invalidChapter, 0, 0f, "", "") }
        }
        expectInvalid { repository.saveBookmark(Long.MAX_VALUE, chapterId, 0, 0f, "", "") }
        expectInvalid { repository.saveBookmark(bookId, chapterId, -1, 0f, "", "") }
        listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY).forEach { invalidFraction ->
            expectInvalid { repository.saveBookmark(bookId, chapterId, 0, invalidFraction, "", "") }
        }
        assertTrue(repository.observeBookmarks(bookId).first().isEmpty())
        assertEquals(0L, db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM reader_bookmark").use {
            check(it.moveToFirst()); it.getLong(0)
        })
    }

    @Test
    fun deletedVolumesHideBookmarksAndPreventEditsUntilTheChapterIsValidAgain() = runBlocking {
        val volumeId = db.volumeDao().insert(Volume(bookId = bookId, title = "将删除的分卷"))
        db.chapterDao().moveToVolume(chapterId, volumeId, 0)
        val saved = repository.saveBookmark(bookId, chapterId, 0, 0f, "保存的备注", "保存的摘录")
        db.volumeDao().deleteById(volumeId)
        assertTrue(repository.observeBookmarks(bookId).first().isEmpty())
        expectInvalid { repository.saveBookmark(bookId, chapterId, 0, 0f, "不能覆盖", "") }
        assertEquals(saved, db.readerBookmarkDao().getById(saved.id))
        db.chapterDao().moveToVolume(chapterId, null, 0)
        assertEquals(listOf(saved), repository.observeBookmarks(bookId).first())
    }

    @Test
    fun daoIgnoresDuplicateLocationsAndForeignKeysCascadeForBookAndChapterDeletes() = runBlocking {
        val dao = db.readerBookmarkDao()
        val saved = repository.saveBookmark(bookId, chapterId, 0, 0f, "备注", "摘录")
        assertEquals(-1L, dao.insert(saved.copy(id = 0, note = "重复不能覆盖")))
        assertEquals(saved, dao.getById(saved.id))
        dao.update(saved.copy(note = "DAO 编辑"))
        assertEquals("DAO 编辑", dao.getById(saved.id)!!.note)
        dao.delete(saved)
        assertNull(dao.getById(saved.id))
        expectConstraint { dao.insert(saved.copy(id = 0, bookId = Long.MAX_VALUE)) }
        expectConstraint { dao.insert(saved.copy(id = 0, chapterId = Long.MAX_VALUE)) }

        val chapterBookmark = repository.saveBookmark(bookId, chapterId, 1, .1f, "章节级联", "")
        db.chapterDao().deleteById(chapterId)
        assertNull(dao.getById(chapterBookmark.id))
        val survivingChapter = db.chapterDao().insert(Chapter(bookId = bookId, title = "书籍级联"))
        val bookBookmark = repository.saveBookmark(bookId, survivingChapter, 0, 0f, "书籍级联", "")
        db.bookDao().deleteById(bookId)
        assertNull(dao.getById(bookBookmark.id))
        assertTrue(db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { !it.moveToFirst() })
    }

    @Test
    fun savingOnlyChecksChapterMetadataAndDoesNotLoadOversizedChapterText() = runBlocking {
        db.chapterDao().updateContent(chapterId, "正文".repeat(600_000), 2L)
        val saved = repository.saveBookmark(bookId, chapterId, 500_000, .5f, "长章节", "短摘录")
        assertEquals(500_000, repository.observeBookmarks(bookId).first().single().characterOffset)
        assertEquals(saved, db.readerBookmarkDao().getById(saved.id))
    }

    private fun openDatabase() {
        db = Room.databaseBuilder(context, AppDatabase::class.java, databaseName).build()
        repository = ReaderBookmarkRepository(db)
    }

    private suspend fun expectInvalid(action: suspend () -> Unit) {
        try {
            action()
            throw AssertionError("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // Validation must leave all persisted rows unchanged.
        }
    }

    private suspend fun expectConstraint(action: suspend () -> Unit) {
        try {
            action()
            throw AssertionError("Expected a foreign-key constraint failure")
        } catch (_: SQLiteConstraintException) {
            // IGNORE only suppresses uniqueness conflicts, not missing parents.
        }
    }
}
