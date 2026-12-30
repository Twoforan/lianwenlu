package com.lianwenqi.app.creativepersona.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CreativePersonaTextParserTest {
    @Test
    fun importNormalizationUnifiesCrLfOnceAndPreservesChineseIndentationAndEmoji() {
        val raw = "\uFEFF第一章 初见\r\n　　她说：你好👩‍🚀。\r\n\r\n第二章 归来\r结尾\u0000\t"
        val source = CreativePersonaTextParser.normalize(raw)
        assertEquals("第一章 初见\n　　她说：你好👩‍🚀。\n\n第二章 归来\n结尾\t", source)
        assertEquals(source, CreativePersonaTextParser.normalize(source))
        assertExactCoverage(source, CreativePersonaTextParser().parse(source))
    }

    @Test
    fun chineseAndEnglishChaptersUseExactUtf16OffsetsWithPreface() {
        val source = "书前的一段话🌙。\n第一章 初见\n她望向远方。\n第十二回 重逢\n他回来了。\nChapter 3 Home\nFin."
        val chapters = CreativePersonaTextParser().parse(source)
        assertEquals(listOf("序章", "第一章 初见", "第十二回 重逢", "Chapter 3 Home"), chapters.map { it.title })
        assertEquals(listOf(0, source.indexOf("第一章"), source.indexOf("第十二回"), source.indexOf("Chapter 3")), chapters.map { it.startOffset })
        assertEquals(source.indexOf("第一章"), chapters[0].endOffset)
        assertExactCoverage(source, chapters)
        // The supplementary emoji consumes two UTF-16 units but counts as one content code point.
        assertEquals(3, CreativePersonaTextParser.countContent("中🌙文"))
    }

    @Test
    fun sceneSeparatorAndTimeLocationTransitionsBecomeSemanticBoundaries() {
        val source = "第一章 初见\n她终于说了实话。\n***\n次日，雨停了。\n另一边，他仍在等待。"
        val chapter = CreativePersonaTextParser().parse(source).single()
        assertEquals(3, chapter.scenes.size)
        assertEquals(source.indexOf("次日"), chapter.scenes[1].startOffset)
        assertEquals(source.indexOf("另一边"), chapter.scenes[2].startOffset)
        assertExactCoverage(source, listOf(chapter))
    }

    @Test
    fun paragraphBudgetChoosesParagraphEndsInsteadOfFixedCharacterOffsets() {
        val paragraph = "一".repeat(30) + "。\n"
        val source = paragraph.repeat(12)
        val chapters = CreativePersonaTextParser(targetSceneChars = 80, maxSceneChars = 150).parse(source)
        val scenes = chapters.single().scenes
        assertTrue(scenes.size > 2)
        assertEquals(64, scenes.first().endOffset)
        assertTrue(scenes.dropLast(1).all { source[it.endOffset - 1] == '\n' })
        assertTrue(scenes.all { it.endOffset - it.startOffset <= 150 })
        assertExactCoverage(source, chapters)
    }

    @Test
    fun longChineseParagraphSplitsAtSentenceAndClosingQuoteBoundaries() {
        val sentence = "她说：“这次不会再错过🌙。”"
        val source = sentence.repeat(30)
        val chapters = CreativePersonaTextParser(targetSceneChars = 40, maxSceneChars = 75).parse(source)
        val scenes = chapters.single().scenes
        assertTrue(scenes.size > 2)
        assertTrue(scenes.dropLast(1).all { source[it.endOffset - 1] == '”' })
        assertTrue(scenes.all { it.endOffset - it.startOffset <= 75 })
        assertExactCoverage(source, chapters)
    }

    @Test
    fun sentenceMayExceedTargetWithinHardBudget() {
        val firstSentence = "一".repeat(55) + "。"
        val source = firstSentence + "二".repeat(50) + "。"
        val scenes = CreativePersonaTextParser(targetSceneChars = 30, maxSceneChars = 80).parse(source).single().scenes
        assertEquals(firstSentence.length, scenes.first().endOffset)
        assertTrue(scenes.first().endOffset > 30)
        assertTrue(scenes.all { it.endOffset - it.startOffset <= 80 })
    }

    @Test
    fun extremelyLongUnpunctuatedEmojiParagraphNeverCutsSurrogatePair() {
        val source = "😀".repeat(1_000)
        val chapters = CreativePersonaTextParser(targetSceneChars = 11, maxSceneChars = 17).parse(source)
        val scenes = chapters.single().scenes
        assertTrue(scenes.size > 100)
        assertTrue(scenes.all { it.endOffset - it.startOffset <= 17 })
        assertExactCoverage(source, chapters)
        for (scene in scenes) {
            val text = source.substring(scene.startOffset, scene.endOffset)
            assertFalse(text.first().isLowSurrogate())
            assertFalse(text.last().isHighSurrogate())
        }
    }

    @Test
    fun parseNeverRenormalizesAlreadyStoredSource() {
        val source = "第一章 起点\r\n  有意保留的缩进。\r\n结尾  "
        val chapters = CreativePersonaTextParser().parse(source)
        assertEquals(source.length, chapters.last().endOffset)
        assertExactCoverage(source, chapters)
        assertTrue(source.substring(chapters[0].scenes[0].startOffset).contains("\r\n  "))
    }

    @Test
    fun malformedSurrogatesAreReplacedOnlyDuringImportForUtf8RoundTrip() {
        val source = CreativePersonaTextParser.normalize("甲\uD83D乙\uDE00丙😀")
        assertEquals("甲�乙�丙😀", source)
        assertEquals(source, String(source.toByteArray(Charsets.UTF_8), Charsets.UTF_8))
    }

    @Test
    fun boundaryHelpersExpandContextWithoutLosingEmoji() {
        val source = "甲😀乙"
        assertEquals(1, CreativePersonaTextParser.safeBoundaryBefore(source, 2))
        assertEquals(3, CreativePersonaTextParser.safeBoundaryAfter(source, 2))
        assertEquals(0, CreativePersonaTextParser.safeBoundaryBefore(source, -1))
        assertEquals(source.length, CreativePersonaTextParser.safeBoundaryAfter(source, 100))
    }

    @Test
    fun blankInputHasNoInventedStructureAndPlainEssayUsesSingleChapter() {
        assertTrue(CreativePersonaTextParser().parse("\n\t ").isEmpty())
        val source = "山川并未回答。\n风从田野吹过。"
        val chapters = CreativePersonaTextParser().parse(source)
        assertEquals("正文", chapters.single().title)
        assertExactCoverage(source, chapters)
    }

    @Test
    fun defaultBatchKeepsFiftyThousandCharactersAndPreservesSupplementaryBoundary() {
        val source = "甲".repeat(49_999) + "😀" + "乙".repeat(50_001)
        val chapters = CreativePersonaTextParser().parse(source)
        val scenes = chapters.single().scenes
        assertEquals(listOf(49_999, 50_000, 3), scenes.map { it.endOffset - it.startOffset })
        assertExactCoverage(source, chapters)
    }

    @Test
    fun defaultBatchStillHonorsChapterAndSemanticBoundaries() {
        val source = "第一章 初见\n" + "甲".repeat(8_000) + "\n***\n" + "乙".repeat(8_000) +
            "\n第二章 归来\n" + "丙".repeat(8_000)
        val chapters = CreativePersonaTextParser().parse(source)
        assertEquals(2, chapters.size)
        assertEquals(listOf(2, 1), chapters.map { it.scenes.size })
        assertExactCoverage(source, chapters)
    }

    private fun assertExactCoverage(source: String, chapters: List<CreativePersonaParsedChapter>) {
        assertEquals(0, chapters.first().startOffset)
        assertEquals(source.length, chapters.last().endOffset)
        val scenes = chapters.flatMap { it.scenes }
        assertEquals(source, scenes.joinToString("") { source.substring(it.startOffset, it.endOffset) })
        var cursor = 0
        for (chapter in chapters) {
            assertEquals(cursor, chapter.startOffset)
            assertEquals(chapter.startOffset, chapter.scenes.first().startOffset)
            assertEquals(chapter.endOffset, chapter.scenes.last().endOffset)
            for (scene in chapter.scenes) {
                assertEquals(cursor, scene.startOffset)
                assertTrue(scene.endOffset > scene.startOffset)
                assertEquals(scene.startOffset, CreativePersonaTextParser.safeBoundaryBefore(source, scene.startOffset))
                assertEquals(scene.endOffset, CreativePersonaTextParser.safeBoundaryBefore(source, scene.endOffset))
                cursor = scene.endOffset
            }
        }
        assertEquals(source.length, cursor)
    }
}
