package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.Volume
import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderFooterTest {
    @Test
    fun chapterTenOfTheLastVolumeUsesItsFullCatalogNumberAndCountsTheEmptyLastChapter() {
        val first = Volume(1L, 1L, "上卷", sortOrder = 0)
        val last = Volume(2L, 1L, "下卷", sortOrder = 1)
        val chapters = (1..98).map { number ->
            Chapter(
                id = 1000L + number, bookId = 1L, volumeId = if (number <= 87) first.id else last.id,
                title = "无题", sortOrder = number, content = if (number == 98) "" else "正文"
            )
        }
        val ordered = readerOrderedChapters(chapters.reversed(), listOf(last, first))
        val index = ordered.indexOfFirst { it.id == 1097L }
        assertEquals("第97/98章·书名", readerFooterText("书名", index, ordered.size))
    }

    @Test
    fun chapterNumbersContinueAcrossVolumesAndIncludeUnassignedChapters() {
        val volume = Volume(1L, 1L, "第一卷")
        val chapter = Chapter(id = 1L, bookId = 1L, volumeId = volume.id, title = "第一章")
        val preface = Chapter(id = 2L, bookId = 1L, title = "序")
        val ordered = readerOrderedChapters(listOf(chapter, preface), listOf(volume))
        assertEquals("第1/2章", readerFooterText("", ordered.indexOf(preface), ordered.size))
        assertEquals("第2/2章", readerFooterText("", ordered.indexOf(chapter), ordered.size))
    }

    @Test
    fun emptyCatalogOrMissingChapterDoesNotShowChapterZero() {
        assertEquals("书名", readerFooterText("书名", -1, 0))
        assertEquals("书名", readerFooterText("书名", -1, 98))
    }
}
