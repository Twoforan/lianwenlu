package com.lianwenqi.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.util.TxtImport
import com.lianwenqi.app.util.TxtParseMode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TxtBookImportTest {
    private val db = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(), AppDatabase::class.java
    ).build()
    private val books = BookRepository(db)

    @After
    fun close() = db.close()

    @Test
    fun importPreservesBookOrderAndRegistersOutline() = runBlocking {
        val text = "第一卷\n第一章\n甲\n第二章\n乙\n第二卷\n第九章\n丙"
        val parsed = TxtImport.parse(text, "小说.txt", TxtParseMode.AUTO)
        val id = books.importTxtBook(parsed, "简介", 0, null)
        val book = db.bookDao().getAll().single()
        val volumes = db.volumeDao().getByBook(id)
        val chapters = db.chapterDao().getByBook(id)
        assertEquals("小说", book.title)
        assertEquals(2, volumes.size)
        assertEquals(listOf("甲", "乙", "丙"), chapters.map { it.content })
        assertEquals(listOf(volumes[0].id, volumes[0].id, volumes[1].id), chapters.map { it.volumeId })
        assertEquals(chapters.first().id, book.lastChapterId)
        assertEquals(id, db.outlineVersionDao().startingBook(chapters.first().id))
        val next = books.createChapter(id)
        assertEquals("第10章", db.chapterDao().getById(next)?.title)
    }

    @Test
    fun oversizedSecondChapterRollsBackEntireBook() = runBlocking {
        val text = "第一章\n甲\n第二章\n" + "乙".repeat(MAX_CHAPTER_CONTENT_CHARS + 1)
        val parsed = TxtImport.parse(text, "长篇.txt", TxtParseMode.AUTO)
        try {
            books.importTxtBook(parsed, "", 0, null)
            fail("超长章节应拒绝导入")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("第2章"))
        }
        assertTrue(db.bookDao().getAll().isEmpty())
    }
}
