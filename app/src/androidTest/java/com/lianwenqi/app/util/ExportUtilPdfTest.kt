package com.lianwenqi.app.util

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExportUtilPdfTest {

    @Test
    fun chapterToPdf_writesReadableMultiPageDocument() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val book = Book(title = "测试书名")
        val chapter = Chapter(
            bookId = book.id,
            title = "第一章 标题",
            summary = "这是章节梗概。",
            content = ("这是用于验证分页和中文排版的正文。 ".repeat(300))
        )
        val file = ExportUtil.chapterToPdf(context, book, chapter)
        try {
            assertTrue(file.exists())
            assertTrue(file.length() > 0)
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    assertTrue("long chapter should span multiple pages", renderer.pageCount > 1)
                    renderer.openPage(0).use { page ->
                        assertTrue(page.width > 0)
                        assertTrue(page.height > 0)
                    }
                }
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun chapterToPdf_allowsEmptyContent() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = ExportUtil.chapterToPdf(
            context,
            Book(title = "空内容书"),
            Chapter(bookId = 0, title = "空章节", summary = "")
        )
        try {
            assertTrue(file.exists())
            assertTrue(file.length() > 0)
        } finally {
            file.delete()
        }
    }
}
