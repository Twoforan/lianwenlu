package com.lianwenqi.app.ai

import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.Volume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterTailContextTest {
    private fun chapter(
        id: Long,
        content: String = "正文$id",
        order: Int = id.toInt(),
        volumeId: Long? = null,
        bookId: Long = 1L
    ) = Chapter(
        id = id,
        bookId = bookId,
        volumeId = volumeId,
        title = "章节$id",
        content = content,
        sortOrder = order
    )

    private fun volume(id: Long, order: Int, bookId: Long = 1L) =
        Volume(id = id, bookId = bookId, title = "卷$id", sortOrder = order)

    private val enabled = ChapterTailOptions(enabled = true)

    @Test
    fun defaultOffOmitsContextEvenWhenPreviousChapterHasContent() {
        val options = ChapterTailOptions()
        assertFalse(options.enabled)
        assertEquals(2, options.paragraphs)
        assertEquals("", buildChapterTailContext(2L, listOf(chapter(1), chapter(2)), emptyList(), options))
    }

    @Test
    fun defaultTwoParagraphsComeFromImmediatePreviousChapterInBookOrder() {
        val chapters = listOf(
            chapter(3, "后章内容", order = 30),
            chapter(2, "当前内容", order = 20),
            chapter(1, "开头不要带\n倒数第二段\n末段", order = 10)
        )
        val block = buildChapterTailContext(2L, chapters, emptyList(), enabled)
        assertTrue(block.startsWith(CHAPTER_TAIL_CONTEXT_HEADER))
        assertTrue(block.contains("来源章节：《章节1》"))
        assertTrue(block.endsWith("倒数第二段\n\n末段"))
        assertFalse(block.contains("开头不要带"))
        assertFalse(block.contains("当前内容"))
        assertFalse(block.contains("后章内容"))
    }

    @Test
    fun volumeOrderOverridesGlobalChapterOrderAndAllowsCrossVolumeTail() {
        val chapters = listOf(
            chapter(1, "上一卷末章", order = 100, volumeId = 10),
            chapter(2, "本卷首章", order = 0, volumeId = 20),
            chapter(3, "下一卷内容", order = 1, volumeId = 30)
        )
        val volumes = listOf(volume(30, 30), volume(20, 20), volume(10, 10))
        val block = buildChapterTailContext(2L, chapters, volumes, enabled)
        assertTrue(block.endsWith("上一卷末章"))
        assertFalse(block.contains("下一卷内容"))
    }

    @Test
    fun equalChapterOrderUsesIdInsteadOfInputOrCreationOrder() {
        val chapters = listOf(chapter(3, order = 1), chapter(2, order = 1), chapter(1, order = 1))
        assertTrue(buildChapterTailContext(3L, chapters, emptyList(), enabled).endsWith("正文2"))
    }

    @Test
    fun equalVolumeOrderUsesIdAndLooseChaptersComeBeforeFirstVolume() {
        val chapters = listOf(
            chapter(1, "未分卷末章", order = 200),
            chapter(2, "第一卷末章", order = 100, volumeId = 10),
            chapter(3, "第二卷首章", order = 0, volumeId = 20)
        )
        val volumes = listOf(volume(20, 0), volume(10, 0))
        assertTrue(buildChapterTailContext(2L, chapters, volumes, enabled).endsWith("未分卷末章"))
        assertTrue(buildChapterTailContext(3L, chapters, volumes, enabled).endsWith("第一卷末章"))
    }

    @Test
    fun emptyImmediatePreviousChapterDoesNotFallBackToEarlierNonEmptyChapter() {
        val chapters = listOf(chapter(1, "更早正文"), chapter(2, " \r\n\t\n　"), chapter(3))
        assertEquals("", buildChapterTailContext(3L, chapters, emptyList(), enabled))
    }

    @Test
    fun firstMissingOrInvalidCurrentChapterOmitsContext() {
        val chapters = listOf(chapter(1), chapter(2))
        assertEquals("", buildChapterTailContext(1L, chapters, emptyList(), enabled))
        assertEquals("", buildChapterTailContext(99L, chapters, emptyList(), enabled))
        assertEquals("", buildChapterTailContext(0L, chapters, emptyList(), enabled))
        assertEquals("", buildChapterTailContext(1L, emptyList(), emptyList(), enabled))
    }

    @Test
    fun otherBooksAndOrphanVolumesCannotSupplyTailContext() {
        val chapters = listOf(
            chapter(1, "同书有效上一章", order = 1),
            chapter(2, "孤儿章不能使用", order = 2, volumeId = 80),
            chapter(3, "别书正文不能使用", order = 3, bookId = 2),
            chapter(4, "当前章", order = 4),
            chapter(5, "分卷属于别书", order = 3, volumeId = 90)
        )
        val block = buildChapterTailContext(4L, chapters, listOf(volume(90, 0, bookId = 2)), enabled)
        assertTrue(block.endsWith("同书有效上一章"))
        assertFalse(block.contains("孤儿章不能使用"))
        assertFalse(block.contains("别书正文不能使用"))
        assertFalse(block.contains("分卷属于别书"))
    }

    @Test
    fun currentChapterInDeletedVolumeCannotReadAnUnrelatedTail() {
        val chapters = listOf(chapter(1), chapter(2, volumeId = 90))
        assertEquals("", buildChapterTailContext(2L, chapters, emptyList(), enabled))
    }

    @Test
    fun naturalParagraphsAcceptCrLfCrAndLfAndSkipWhitespaceLines() {
        val text = "首段\r\n\r\n　\t\r\n 第二段 \r末段\n \n"
        assertEquals(listOf("第二段", "末段"), trailingNaturalParagraphs(text, 2))
        assertTrue(trailingNaturalParagraphs("\r\n \t　\r", 2).isEmpty())
    }

    @Test
    fun fewerParagraphsAndLongSingleParagraphRemainComplete() {
        val longParagraph = "完整短章" + "字".repeat(8000) + "末尾不能丢"
        assertEquals(listOf(longParagraph), trailingNaturalParagraphs(longParagraph, 20))
        val block = buildChapterTailContext(2L, listOf(chapter(1, longParagraph), chapter(2)), emptyList(), enabled)
        assertTrue(block.endsWith(longParagraph))
        assertTrue(block.contains("末尾的 1 个自然段"))
    }

    @Test
    fun paragraphCountIsClampedWithoutTruncatingSelectedParagraphs() {
        val all = (1..30).map { "第${it}段" }
        assertEquals(listOf("第30段"), trailingNaturalParagraphs(all.joinToString("\n"), 0))
        assertEquals(all.takeLast(20), trailingNaturalParagraphs(all.joinToString("\n"), 100))
    }
}
