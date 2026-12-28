package com.lianwenqi.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.VolumeSummarySourceType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 内存库中的书、版本、卷章和生效梗概均为测试数据。 */
@RunWith(AndroidJUnit4::class)
class OutlineVersionCopyTest {
    private lateinit var db: AppDatabase
    private lateinit var books: BookRepository
    private lateinit var versions: OutlineVersionRepository
    private var source = 0L
    private var first = 0L
    private var firstChapter = 0L
    private var originalId = 0L
    private lateinit var original: OutlineSnapshot

    @Before fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        books = BookRepository(db)
        versions = OutlineVersionRepository(db, null)
        source = books.createBook("故乡", "", null, 0, "第%n卷", "第%n章")
        first = books.getVolumes(source).single().id
        val chapter = books.getChapters(source).single()
        firstChapter = chapter.id
        db.chapterDao().update(chapter.copy(summary = "启程", content = "原书正文"))
        val row = OutlineItem(bookId = source, category = "人物", title = "小林", content = "现任城主", pinned = true)
        val id = db.outlineDao().insert(row)
        original = OutlineSnapshot(
            items = listOf(row.copy(id = id, content = "村民")), categories = listOf("人物"),
            pinned = setOf("人物"), fields = mapOf("人物" to listOf("身份"))
        )
        originalId = versions.saveOriginal(source, original)
    }

    @After fun tearDown() = db.close()

    private suspend fun addHistory(volumeIds: List<Long>, chapterIds: List<Long>): Long {
        val info = OutlineVersionInfo(
            bookId = source, isOriginal = false, volumeId = volumeIds.last(), name = "初遇",
            createdAt = 10000L, itemCount = 1
        )
        return versions.restore(info, original.copy(
            items = listOf(original.items.single().copy(content = "游侠")),
            volumeIds = volumeIds, chapterIds = chapterIds
        ))
    }

    private suspend fun activate(volumeId: Long, text: String) {
        val summaries = VolumeSummaryRepository(db)
        val candidate = requireNotNull(summaries.createCandidate(source, volumeId, VolumeSummarySourceType.SYNOPSIS, text))
        assertTrue(summaries.confirmCandidate(candidate))
    }

    @Test fun selectedOutlineBecomesIndependentOriginalWithNewIdsAndNoInheritedHistory() = runBlocking {
        val history = addHistory(listOf(first), listOf(firstChapter))
        for ((version, text) in listOf(null to "现任城主", originalId to "村民", history to "游侠")) {
            val book = books.copyBook(source, true, false, false, version)
            val copied = db.outlineDao().getByBook(book).single()
            assertEquals(text, copied.content)
            assertNotEquals(original.items.single().id, copied.id)
            assertEquals(book, copied.bookId)
            val info = db.outlineVersionDao().list(book).single()
            assertTrue(info.isOriginal)
            val snapshot = versions.load(book, info.id)
            assertEquals(copied, snapshot.items.single())
            if (version != null) {
                assertEquals(original.fields, snapshot.fields)
                assertEquals(original.pinned, snapshot.pinned)
            }
            assertTrue(books.getChapters(book).single().let { it.content.isEmpty() && it.summary.isEmpty() })
        }
        assertEquals("原书正文", books.getChapters(source).single().content)
        assertEquals("现任城主", db.outlineDao().getByBook(source).single().content)
        assertEquals(2, db.outlineVersionDao().list(source).size)
    }

    @Test fun branchIncludesOnlyRecordedChaptersAndSafeActiveSummariesWithRemappedIds() = runBlocking {
        val second = books.createVolume(source)
        val middle = books.createChapterWithSummary(source, second, "故人", "相逢")
        val moved = books.createChapterWithSummary(source, second, "移出", "已迁走")
        val third = books.createVolume(source)
        books.createChapterWithSummary(source, third, "后续", "结局")
        val history = addHistory(listOf(first, second), listOf(firstChapter, middle, moved))
        db.chapterDao().updateContent(firstChapter, "后来改过的正文", 20000)
        db.chapterDao().moveToVolume(moved, third, 8)
        books.createChapterWithSummary(source, second, "回填", "后来写入旧卷的内容")
        activate(first, "启程卷梗概")
        activate(second, "含有后来回填的内容")
        activate(third, "后续卷梗概")
        val book = books.copyBook(source, true, true, true, history)
        val chapters = books.getChapters(book)
        assertEquals(2, books.getVolumes(book).size)
        assertEquals(listOf("启程", "相逢"), chapters.map { it.summary })
        assertEquals("后来改过的正文", chapters.first().content)
        val summary = db.volumeSummaryDao().activeListByBook(book).single()
        assertEquals("启程卷梗概", summary.effectiveContent)
        assertEquals(listOf(chapters.first().id), summary.sourceChapterIdList())
        assertEquals(chapters.first().volumeId, summary.volumeId)
        assertNotEquals(firstChapter, chapters.first().id)
        assertEquals(5, books.getChapters(source).size)
        assertEquals(3, db.volumeSummaryDao().activeListByBook(source).size)
    }

    @Test fun deletedForeignAndUnusableVersionsNeverFallBackToAnEntireBook() = runBlocking {
        val history = addHistory(listOf(first), emptyList())
        val lostVolume = addHistory(listOf(first, -1L), listOf(firstChapter))
        val deleted = books.createVolume(source)
        val deletedVolume = addHistory(listOf(first, deleted), listOf(firstChapter))
        books.deleteVolume(deleted)
        val other = books.copyBook(source, false, true, false)
        assertTrue(db.outlineVersionDao().list(other).isEmpty())
        assertTrue(runCatching { books.copyBook(source, true, true, true, lostVolume) }.isFailure)
        assertTrue(runCatching { books.copyBook(source, true, true, true, deletedVolume) }.isFailure)
        assertTrue(runCatching { books.copyBook(other, true, true, true, history) }.isFailure)
        assertTrue(runCatching { books.copyBook(source, true, true, true, history) }.isFailure)
        assertEquals(1, db.outlineVersionDao().delete(source, history, false))
        assertTrue(runCatching { books.copyBook(source, true, false, false, history) }.isFailure)
        assertEquals(2, books.allBooks().size)
    }

    @Test fun manualVersionSupportsExplicitSelectionOfExistingSummariesWithoutText() = runBlocking {
        val manual = versions.saveManual(source, "草稿")
        val item = db.outlineDao().getByBook(source).single()
        db.outlineDao().update(item.copy(content = "后来写的身份"))
        val copy = books.copyBook(source, true, true, false, manual)
        assertEquals("现任城主", db.outlineDao().getByBook(copy).single().content)
        assertEquals("启程", books.getChapters(copy).single().summary)
        assertEquals("", books.getChapters(copy).single().content)
    }
}
