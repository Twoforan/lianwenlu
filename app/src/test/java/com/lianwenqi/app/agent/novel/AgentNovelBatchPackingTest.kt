package com.lianwenqi.app.agent.novel

import org.junit.Assert.*
import org.junit.Test

class AgentNovelBatchPackingTest {
    private fun plan(text: String) = AgentNovelExtractionPlans.build(
        1, AgentNovelTarget.all, listOf(AgentNovelInput("source.txt", "小说.txt", text))
    )

    @Test fun exactlyFiftyThousandCharactersUsesOneRequest() {
        val text = "甲".repeat(50_000)
        val result = plan(text)
        assertEquals(50_000, AgentNovelExtractionPlans.BATCH_CHARS)
        assertEquals(1, result.steps.size)
        assertEquals(text, result.steps.single().novelBatch!!.let { text.substring(it.start, it.end) })
        assertTrue(AgentNovelExtractionPlans.validate(result).isEmpty())
    }

    @Test fun fiftyThousandAndOneCharactersUsesOneFullBatchAndOneRemainder() {
        val text = "甲".repeat(50_000) + "尾"
        val batches = plan(text).steps.map { it.novelBatch!! }
        assertEquals(listOf(50_000, 1), batches.map { it.end - it.start })
        assertEquals(text, batches.joinToString("") { text.substring(it.start, it.end) })
    }

    @Test fun shortChaptersShareRequestsWhileTheirOriginalTextAndTitlesArePreserved() {
        val chapterTexts = (1..10).map { "第${it}章 旅途\n" + "正文".repeat(3_000) + "\n" }
        val text = chapterTexts.joinToString("")
        val result = plan(text)
        val batches = result.steps.map { it.novelBatch!! }
        assertEquals(2, batches.size)
        assertTrue(batches.first().end - batches.first().start >= 40_000)
        assertTrue(batches.all { it.end - it.start <= 50_000 })
        val segments = batches.flatMap { it.contentSegments }
        assertEquals(chapterTexts, segments.map { text.substring(it.start, it.end) })
        assertEquals((1..10).map { "第${it}章 旅途" }, segments.map { it.title })
        assertEquals(text, batches.joinToString("") { text.substring(it.start, it.end) })
        assertTrue(AgentNovelExtractionPlans.validate(result).isEmpty())
    }

    @Test fun boundaryNeverSplitsAnEmojiSurrogatePair() {
        val text = "甲".repeat(49_999) + "😀" + "乙".repeat(1_234)
        val batches = plan(text).steps.map { it.novelBatch!! }
        assertEquals(text, batches.joinToString("") { text.substring(it.start, it.end) })
        batches.forEach { batch ->
            val part = text.substring(batch.start, batch.end)
            assertTrue(part.length <= 50_000)
            assertFalse(Character.isHighSurrogate(part.last()))
            assertFalse(Character.isLowSurrogate(part.first()))
        }
    }

    @Test fun oldTwelveThousandCharacterPlansWithoutContentSegmentsStillValidate() {
        val source = plan("甲".repeat(24_001))
        val template = source.steps.first()
        val ranges = listOf(0 to 12_000, 12_000 to 24_000, 24_000 to 24_001)
        val legacy = source.copy(steps = ranges.mapIndexed { index, (start, end) ->
            template.copy(
                stepId = "novel_${index + 1}",
                dependencies = if (index == 0) emptyList() else listOf("novel_$index"),
                novelBatch = AgentNovelBatch(0, start, end, "旧章节${index + 1}")
            )
        })
        assertTrue(AgentNovelExtractionPlans.validate(legacy).toString(), AgentNovelExtractionPlans.validate(legacy).isEmpty())
    }

    @Test fun gapsAndOverlapsInChapterSegmentsAreRejected() {
        val source = plan("第1章 旅途\n甲\n第2章 归来\n乙")
        val step = source.steps.single()
        val batch = step.novelBatch!!
        assertEquals(2, batch.contentSegments.size)
        val segment = batch.contentSegments.last()
        for (offset in listOf(-1, 1)) {
            val broken = batch.copy(contentSegments = batch.contentSegments.dropLast(1) + segment.copy(start = segment.start + offset))
            val invalid = source.copy(steps = listOf(step.copy(novelBatch = broken)))
            assertFalse(AgentNovelExtractionPlans.validate(invalid).isEmpty())
        }
    }
}
