package com.lianwenqi.app.data

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.VolumeOutlineSuggestion
import com.lianwenqi.app.data.entity.VolumeOutlineUpdate
import com.lianwenqi.app.data.volume.OutlineDiffService
import com.lianwenqi.app.data.volume.OutlineSuggestionStatus
import com.lianwenqi.app.data.volume.SynopsisChapterSourceAdapter
import com.lianwenqi.app.data.volume.VolumeCompressionCoordinator
import com.lianwenqi.app.data.volume.VolumeCompressionService
import com.lianwenqi.app.data.volume.VolumeOutlineUpdateCoordinator
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OutlineOriginalCaptureTest {
    private lateinit var db: AppDatabase
    private lateinit var books: BookRepository
    private lateinit var versions: OutlineVersionRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).build()
        books = BookRepository(db)
        versions = OutlineVersionRepository(db)
    }

    @After
    fun tearDown() = db.close()

    private suspend fun newBook() = books.createBook("渡口", "", null, 0, "第%n卷", "第%n章")

    private suspend fun addItem(bookId: Long, content: String): OutlineItem {
        val item = OutlineItem(bookId = bookId, title = "江云", content = content, pinned = true)
        return item.copy(id = db.outlineDao().insert(item))
    }

    @Test
    fun onlyTheFirstNonBlankBodyCapturesTheOutlineAcrossChapters() = runBlocking {
        val bookId = newBook()
        val first = books.getChapters(bookId).single()
        val item = addItem(bookId, "等船")
        books.saveChapterContent(first.id, "起航", "已写梗概", " \n", 0)
        books.updateChapterSynopsis(first.id, "梗概改写")
        assertTrue(versions.list(bookId).isEmpty())

        val second = books.createChapter(bookId)
        val atStart = item.copy(content = "订船票")
        db.outlineDao().update(atStart)
        books.saveChapterContent(second, "出发", "", "江水上涨。", 1)
        val original = versions.list(bookId).single()
        assertTrue(original.isOriginal)
        assertNull(db.outlineVersionDao().startingBook(first.id))

        db.outlineDao().update(item.copy(content = "已登船"))
        books.updateChapterContent(second, "")
        books.saveChapter(first.copy(content = "第一章正文"))
        assertEquals(listOf(original), versions.list(bookId))
        val saved = versions.load(bookId, original.id)
        assertEquals(listOf(atStart), saved.items)
        assertEquals(listOf(first.id, second), saved.chapterIds)
    }

    @Test
    fun firstBodyWithNoOutlineConsumesTheChanceEvenIfBodyIsErased() = runBlocking {
        val bookId = newBook()
        val chapter = books.getChapters(bookId).single()
        books.saveChapter(chapter.copy(content = "起笔"))
        assertNull(db.outlineVersionDao().startingBook(chapter.id))
        books.updateChapterContent(chapter.id, "")
        addItem(bookId, "后补设定")
        books.updateChapterContent(chapter.id, "重写")
        assertTrue(versions.list(bookId).isEmpty())
        val manual = versions.saveOriginal(bookId, versions.snapshot(bookId))
        assertEquals(manual, versions.list(bookId).single().id)
    }

    @Test
    fun unregisteredBooksAndManualOriginalsAreNeverRecaptured() = runBlocking {
        val oldBook = db.bookDao().insert(Book(title = "旧书"))
        val oldChapter = books.createChapter(oldBook)
        addItem(oldBook, "旧设定")
        books.updateChapterContent(oldChapter, "续写")
        assertTrue(versions.list(oldBook).isEmpty())

        val newBook = newBook()
        val item = addItem(newBook, "提前存下的设定")
        val manual = versions.saveOriginal(newBook, versions.snapshot(newBook))
        db.outlineDao().update(item.copy(content = "后来改写"))
        books.updateChapterContent(books.getChapters(newBook).single().id, "起笔")
        assertEquals(manual, versions.list(newBook).single().id)
        assertEquals(listOf(item), versions.load(newBook, manual).items)
    }

    @Test
    fun failingBodyTransactionRollsBackOriginalAndAllowsRetry() = runBlocking {
        val bookId = newBook()
        val chapter = books.getChapters(bookId).single()
        addItem(bookId, "过江")
        val failure = runCatching {
            db.withTransaction {
                books.updateChapterContent(chapter.id, "失败的写入")
                assertTrue(versions.list(bookId).single().isOriginal)
                error("模拟回滚")
            }
        }.exceptionOrNull()
        assertEquals("模拟回滚", failure?.message)
        assertEquals("", books.getChapter(chapter.id)?.content)
        assertTrue(versions.list(bookId).isEmpty())
        assertEquals(bookId, db.outlineVersionDao().startingBook(chapter.id))
        books.updateChapterContent(chapter.id, "成功写入")
        assertTrue(versions.list(bookId).single().isOriginal)
    }

    @Test
    fun concurrentConfirmationSavesOnePostUpdateSnapshotAndDismissalSavesNone() = runBlocking {
        val book = newBook()
        val volume = db.volumeDao().getByBook(book).single().id
        val prefs = Prefs(ApplicationProvider.getApplicationContext())
        val summaries = VolumeSummaryRepository(db)
        val service = VolumeCompressionService(SynopsisChapterSourceAdapter.from(db), { null },
            { _, _ -> error("不应请求模型") }, { null })
        val coordinator = VolumeOutlineUpdateCoordinator(db, prefs, OutlineRepository(db), summaries,
            OutlineDiffService({ null }) { _, _ -> error("不应请求模型") },
            VolumeCompressionCoordinator(db, summaries, service, service, this), this)
        val dao = db.volumeOutlineDao()
        val session = 42L
        val update = dao.insertUpdate(VolumeOutlineUpdate(sessionId = session, bookId = book,
            volumeId = volume, mode = "ASK", status = "READY"))
        dao.insertSuggestions(listOf("码头", "渡船", "江岸").mapIndexed { i, title ->
            VolumeOutlineSuggestion(updateId = update, sessionId = session, suggestionIndex = i,
                operation = "ADD", category = "地点", title = title, newContent = "设定：$title",
                status = OutlineSuggestionStatus.PENDING)
        })
        val ids = dao.suggestions(update).map { it.id }
        val results = List(2) { async { coordinator.applySelected(session, ids.take(2)) } }.awaitAll()
        assertEquals(listOf(0, 2), results.map { it.applied }.sorted())
        val info = versions.list(book).single()
        assertEquals(volume, info.volumeId)
        assertEquals(listOf("码头", "渡船"), versions.load(book, info.id).items.map { it.title })
        coordinator.dismiss(session)
        assertEquals(0, coordinator.applySelected(session, ids).applied)
        assertEquals(listOf(info), versions.list(book))
        assertEquals(2, db.outlineDao().getByBook(book).size)
    }
}
