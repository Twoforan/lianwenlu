package com.lianwenqi.app.agent.novel

import com.lianwenqi.app.agent.model.AgentPlanParseResult
import com.lianwenqi.app.agent.planning.AgentPlanParser
import com.lianwenqi.app.agent.planning.AgentPlanValidator
import org.junit.Assert.*
import org.junit.Test

class AgentNovelExtractionPlansTest {
    private fun input(text: String, path: String = "source.txt") = AgentNovelInput(path, "小说.txt", text)

    @Test fun thresholdUsesActualTextAndRequiresMoreThan100k() {
        assertFalse(AgentNovelExtractionPlans.shouldOffer(100_000, "阅读附件", true))
        assertTrue(AgentNovelExtractionPlans.shouldOffer(100_001, "阅读附件", true))
        assertEquals(100_001, AgentNovelExtractionPlans.plainCharCount("文".repeat(100_000) + "\n \t\u3000😀").toInt())
        assertTrue(AgentNovelExtractionPlans.shouldOffer(10, "提取人设", true))
        assertFalse(AgentNovelExtractionPlans.shouldOffer(10, "拆书", false))
    }

    @Test fun allTextIncludingEndPast100kIsCoveredExactlyOnce() {
        val text = "前言\r\n" + (1..45).joinToString("") { "第${it}章 旅程\r\n" + "甲乙😀。\n".repeat(700) } + "末尾独有证据"
        val plan = AgentNovelExtractionPlans.build(1, AgentNovelTarget.all, listOf(input(text)))
        val batches = plan.steps.map { it.novelBatch!! }
        assertEquals("约五万字分批后应得到五个连续批次", 5, batches.size)
        assertTrue("除最后一批外应充分合并短章", batches.dropLast(1).all { it.end - it.start >= 40_000 })
        assertTrue(batches.all { it.end - it.start <= AgentNovelExtractionPlans.BATCH_CHARS })
        assertEquals(text, batches.joinToString("") { text.substring(it.start, it.end) })
        assertTrue(AgentPlanValidator().validate(plan).errors.toString(), AgentPlanValidator().validate(plan).isValid)
        val decoded = AgentPlanParser().parse(AgentPlanParser().encode(plan)) as AgentPlanParseResult.Success
        assertEquals(plan, decoded.plan)
        assertEquals(batches.size, decoded.plan.steps.size)
    }

    @Test fun unbrokenLongChapterSplitsWithoutBreakingSurrogates() {
        val text = "😀".repeat(70_001)
        val plan = AgentNovelExtractionPlans.build(1, setOf(AgentNovelTarget.CONTENT), listOf(input(text)))
        val chunks = plan.steps.map { val b = it.novelBatch!!; text.substring(b.start, b.end) }
        assertEquals(text, chunks.joinToString(""))
        assertTrue(chunks.all { !Character.isLowSurrogate(it.first()) && !Character.isHighSurrogate(it.last()) })
        assertTrue(chunks.all { it.length <= AgentNovelExtractionPlans.BATCH_CHARS })
    }

    @Test fun multipleUploadsRetainSourceOrderAndIndependentRanges() {
        val first = "甲".repeat(24_001)
        val second = "第1章 新篇\n" + "乙".repeat(19_000)
        val plan = AgentNovelExtractionPlans.build(2, setOf(AgentNovelTarget.CHARACTERS), listOf(input(first), input(second, "next.txt")))
        val spec = plan.novelExtraction!!
        assertEquals(listOf(AgentNovelTarget.CHARACTERS), spec.targets)
        assertEquals(2, spec.sources.size)
        listOf(first, second).forEachIndexed { source, text ->
            assertEquals(text, plan.steps.mapNotNull { it.novelBatch }.filter { it.sourceIndex == source }
                .joinToString("") { text.substring(it.start, it.end) })
        }
        assertTrue(AgentNovelExtractionPlans.validate(plan).isEmpty())
    }

    @Test fun incompleteOrOutOfOrderOrOversizedRangesAreRejected() {
        val plan = AgentNovelExtractionPlans.build(1, setOf(AgentNovelTarget.WORLD), listOf(input("甲".repeat(25_000))))
        val first = plan.steps.first()
        fun invalid(start: Int = 0, end: Int = first.novelBatch!!.end) = plan.copy(steps = listOf(
            first.copy(novelBatch = first.novelBatch!!.copy(start = start, end = end))
        ) + plan.steps.drop(1))
        assertFalse(AgentNovelExtractionPlans.validate(invalid(start = 1)).isEmpty())
        assertFalse(AgentNovelExtractionPlans.validate(invalid(end = 24_000)).isEmpty())
        assertFalse(AgentNovelExtractionPlans.validate(plan.copy(steps = plan.steps.dropLast(1))).isEmpty())
        assertFalse(AgentNovelExtractionPlans.validate(plan.copy(novelExtraction = null)).isEmpty())
        assertFalse(AgentNovelExtractionPlans.validate(plan.copy(novelExtraction = plan.novelExtraction!!.copy(targets = listOf("other")))).isEmpty())
    }

    @Test fun newPlansKeepEveryImportedFileAsSourceAndUseSettingsGlobalRules() {
        val inputs = listOf(input("第一章 原文\n人物来到古城。"), AgentNovelInput("rules-name.txt", "规则.txt", "第二章 原文\n故事中的法则。"))
        val plan = AgentNovelExtractionPlans.build(1, setOf(AgentNovelTarget.WORLD), inputs)
        val spec = plan.novelExtraction!!
        assertEquals(AgentNovelExtractionPlans.GLOBAL_RULES_VERSION, spec.rulesVersion)
        assertEquals(inputs.map { it.path }, spec.sources.map { it.path })
        assertTrue(spec.request.isEmpty())
        assertTrue(spec.ruleSources.isEmpty())
        assertTrue(AgentNovelExtractionPlans.validate(plan).isEmpty())
    }

    @Test fun legacyGlobalOnlyPlansRemainValidButObsoleteRuleSourcesCannotResume() {
        val plan = AgentNovelExtractionPlans.build(1, setOf(AgentNovelTarget.WORLD), listOf(input("完整原文")))
        val spec = plan.novelExtraction!!
        for (version in 0..1) {
            assertTrue(AgentNovelExtractionPlans.validate(plan.copy(novelExtraction = spec.copy(rulesVersion = version))).isEmpty())
        }
        val obsolete = listOf(
            spec.copy(rulesVersion = 1, request = "旧任务的要求"),
            spec.copy(rulesVersion = 1, ruleSources = listOf(spec.sources.single().copy(path = "old-rules.txt")))
        )
        obsolete.forEach { saved ->
            assertTrue(AgentNovelExtractionPlans.validate(plan.copy(novelExtraction = saved)).any { it.contains("旧版拆书") })
        }
    }

    @Test fun longChaptersPreferParagraphBoundariesAndRetainAllText() {
        val firstParagraph = "甲".repeat(30_000) + "\n\n"
        val text = firstParagraph + "乙".repeat(22_000) + "\n" + "丙".repeat(3_000)
        val plan = AgentNovelExtractionPlans.build(1, setOf(AgentNovelTarget.CONTENT), listOf(input(text)))
        val batches = plan.steps.map { it.novelBatch!! }
        assertEquals(firstParagraph.length, batches.first().end)
        assertEquals(text, batches.joinToString("") { text.substring(it.start, it.end) })
        assertTrue(AgentNovelExtractionPlans.validate(plan).isEmpty())
    }

    @Test fun sourceFingerprintDetectsSameLengthModification() {
        assertNotEquals(AgentNovelExtractionPlans.fingerprint("原始原文"), AgentNovelExtractionPlans.fingerprint("修改原文"))
        assertEquals(64, AgentNovelExtractionPlans.fingerprint("原文").length)
    }

    @Test fun emptySelectionAndBlankSourceFailBeforeTaskCreation() {
        assertThrows(IllegalArgumentException::class.java) { AgentNovelExtractionPlans.build(1, emptySet(), listOf(input("原文"))) }
        assertThrows(IllegalArgumentException::class.java) { AgentNovelExtractionPlans.build(1, setOf(AgentNovelTarget.CONTENT), listOf(input("  \n"))) }
        assertThrows(IllegalArgumentException::class.java) { AgentNovelExtractionPlans.build(0, setOf(AgentNovelTarget.CONTENT), listOf(input("原文"))) }
    }
}
