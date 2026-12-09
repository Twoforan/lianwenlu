package com.lianwenqi.app.data.style

import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.ai.ModelEndpoint
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.StyleProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StyleDistillationTest {
    private val model = AiModel(id = 7L, providerId = 1L, name = "fixture", alias = "蒸馏测试模型")
    private val endpoint = ModelEndpoint(
        provider = Provider(id = 1L, name = "fixture", baseUrl = "https://example.invalid", apiKey = "test"),
        modelName = "fixture"
    )

    @Test
    fun `planner covers all Unicode source characters in order without overlap`() {
        val first = "开头。" + "甲😀乙\n丙丁👨‍👩‍👧‍👦e\u0301🇨🇳\r\n癸".repeat(8)
        val second = "第二份样本，保持顺序。".repeat(9)
        val samples = listOf(input(2, second), input(1, first), input(3, " \n "))
        val plan = StyleDistillationPlanner.plan(samples, batchChars = 37)

        assertEquals(first.length + second.length + " \n ".length, plan.totalChars)
        assertTrue(plan.totalBatches > 1)
        assertTrue(plan.batches.all { it.charCount <= 50 })
        assertCoverage(samples, plan)
        assertFalse(plan.batches.flatMap { it.segments }.any { segment ->
            segment.text.firstOrNull()?.isLowSurrogate() == true ||
                segment.text.lastOrNull()?.isHighSurrogate() == true ||
                segment.text.firstOrNull() == '\u200D' ||
                segment.text.lastOrNull() == '\u200D' ||
                segment.text.firstOrNull() == '\n' ||
                segment.text.lastOrNull() == '\r'
        })
    }

    @Test
    fun `default planner emits approximately fifty thousand character batches in natural order`() {
        val text = "甲".repeat(49_999) + "。" + "乙".repeat(50_000) + "！" + "丙".repeat(200)
        val samples = listOf(input(1, text))
        val plan = StyleDistillationPlanner.plan(samples)

        assertEquals(text.length, plan.totalChars)
        assertEquals(3, plan.totalBatches)
        assertEquals(50_000, plan.batches.first().charCount)
        assertEquals('。', plan.batches.first().segments.last().text.last())
        assertCoverage(samples, plan)
    }

    @Test
    fun `natural sentence boundary ends batch instead of filling remaining budget`() {
        val text = "甲".repeat(39_999) + "。" + "乙".repeat(60_000)
        val samples = listOf(input(1, text))
        val plan = StyleDistillationPlanner.plan(samples)

        assertEquals(3, plan.totalBatches)
        assertEquals(40_000, plan.batches.first().charCount)
        assertEquals(1, plan.batches.first().segments.size)
        assertTrue(plan.batches.first().segments.single().text.endsWith("。"))
        assertTrue(plan.batches[1].segments.first().text.startsWith("乙"))
        assertCoverage(samples, plan)
    }

    @Test
    fun `planner never splits a surrogate pair when the budget is one UTF16 unit`() {
        val samples = listOf(input(1, "甲😀乙"))
        val plan = StyleDistillationPlanner.plan(samples, batchChars = 1)

        assertCoverage(samples, plan)
        assertEquals(3, plan.totalBatches)
        assertEquals(listOf(1, 2, 1), plan.batches.map { it.charCount })
        assertFalse(plan.batches.flatMap { it.segments }.any { segment ->
            segment.text.firstOrNull()?.isLowSurrogate() == true || segment.text.lastOrNull()?.isHighSurrogate() == true
        })
    }

    @Test
    fun `planner prefers a nearby sentence boundary and preserves CRLF`() {
        val natural = StyleDistillationPlanner.plan(
            listOf(input(1, "甲".repeat(70) + "。" + "乙".repeat(50))),
            batchChars = 100
        )
        assertEquals(71, natural.batches.first().charCount)
        assertEquals('。', natural.batches.first().segments.last().text.last())

        val crlfSamples = listOf(input(1, "甲".repeat(9) + "\r\n" + "乙".repeat(10)))
        val crlf = StyleDistillationPlanner.plan(crlfSamples, batchChars = 10)
        assertTrue(crlf.batches.first().segments.last().text.endsWith("\r\n"))
        assertCoverage(crlfSamples, crlf)
    }

    @Test
    fun `batch request includes previous v2 ledger and only current batch text`() = runBlocking {
        val valid = StyleAnalysisFixtures.validV2Json()
        val parsed = StyleAnalysisCodec.parse(valid) as StyleAnalysisParseResult.Success
        val captured = mutableListOf<Pair<ModelEndpoint, List<ChatTurn>>>()
        val service = StyleDistillationService(
            modelLoader = { if (it == 7L) model else null },
            endpointLoader = { if (it == 7L) endpoint else null },
            chat = { request, turns ->
                captured += request to turns
                AiResult.ok(valid)
            }
        )
        val batch = StyleDistillationPlanner.plan(listOf(input(1, "本批原文标记。")), 50).batches.single()
        val outcome = service.distillBatch(7L, batch, 2, parsed.analysis)

        assertTrue(outcome is StyleDistillationOutcome.Success)
        assertEquals(2, (outcome as StyleDistillationOutcome.Success).analysis.schemaVersion)
        val (request, turns) = captured.single()
        assertEquals(StyleDistillationPrompt.SYSTEM, request.systemPrompt)
        assertTrue(turns.single().content.contains("累计分析"))
        assertTrue(turns.single().content.contains("本批原文标记。"))
        assertTrue(turns.single().content.contains("第 1 / 2 批"))
    }

    @Test
    fun `batch and final service reject valid legacy v1 results`() = runBlocking {
        val validV2 = StyleAnalysisCodec.parse(StyleAnalysisFixtures.validV2Json()) as StyleAnalysisParseResult.Success
        val legacyV1 = StyleAnalysisFixtures.validJson()
        val service = service { _, _ -> AiResult.ok(legacyV1) }
        val batch = StyleDistillationPlanner.plan(listOf(input(1, "原文。")), 50).batches.single()

        val batchResult = service.distillBatch(7L, batch, 1, null)
        val finalResult = service.finalize(7L, validV2.analysis, batchCount = 1)
        assertTrue(batchResult is StyleDistillationOutcome.InvalidResult)
        assertTrue(finalResult is StyleDistillationOutcome.InvalidResult)
    }

    @Test
    fun `v1 accumulated ledger is not sent to either distillation step`() = runBlocking {
        val legacy = (StyleAnalysisCodec.parse(StyleAnalysisFixtures.validJson()) as StyleAnalysisParseResult.Success).analysis
        var calls = 0
        val service = service { _, _ -> calls++; AiResult.ok(StyleAnalysisFixtures.validV2Json()) }
        val batch = StyleDistillationPlanner.plan(listOf(input(1, "原文。")), 50).batches.single()

        assertTrue(service.distillBatch(7L, batch, 1, legacy) is StyleDistillationOutcome.InvalidResult)
        assertTrue(service.finalize(7L, legacy, batchCount = 1) is StyleDistillationOutcome.InvalidResult)
        assertEquals(0, calls)
    }

    @Test
    fun `finalization uses accumulated result only and validates returned v2 schema`() = runBlocking {
        val valid = StyleAnalysisFixtures.validV2Json()
        val analysis = (StyleAnalysisCodec.parse(valid) as StyleAnalysisParseResult.Success).analysis
        val captured = mutableListOf<Pair<ModelEndpoint, List<ChatTurn>>>()
        val service = StyleDistillationService(
            modelLoader = { model }, endpointLoader = { endpoint },
            chat = { request, turns -> captured += request to turns; AiResult.ok(valid) }
        )
        val result = service.finalize(7L, analysis, batchCount = 4)

        assertTrue(result is StyleDistillationOutcome.Success)
        assertEquals(2, (result as StyleDistillationOutcome.Success).analysis.schemaVersion)
        assertEquals(StyleDistillationPrompt.FINAL_SYSTEM, captured.single().first.systemPrompt)
        assertTrue(captured.single().second.single().content.contains("4 个成功蒸馏批次"))
        assertTrue(captured.single().second.single().content.contains("不包含其样本"))
        assertTrue(captured.single().second.single().content.contains(StyleAnalysisCodec.encode(analysis)))
    }

    @Test
    fun `distillation source metadata stays below byte cap and excludes sample body`() {
        val marker = "正文唯一标记不应写入来源元数据"
        val samples = (1..48).map { order ->
            input(order, "$marker-$order".repeat(30), fileName = "名".repeat(80))
        }
        val longNamedModel = model.copy(name = "标识".repeat(80), alias = "显示名".repeat(80))
        val analysis = (StyleAnalysisCodec.parse(StyleAnalysisFixtures.validV2Json()) as StyleAnalysisParseResult.Success).analysis

        val draft = StyleDistillationDraftFactory.create(analysis, samples, longNamedModel, batchCount = 5)
        val bytes = draft.sourceMeta.toByteArray(Charsets.UTF_8).size
        assertTrue("sourceMeta bytes=$bytes", bytes <= StyleProfile.MAX_SOURCE_META_BYTES)
        assertFalse(draft.sourceMeta.contains(marker))
        assertTrue(draft.sourceMeta.contains("\"totalChars\""))
        assertTrue(draft.sourceMeta.contains("\"samples\""))
    }

    @Test
    fun `cancellation propagates from model loading batch calls and finalization`() {
        val cancelled = CancellationException("cancelled by caller")
        val batch = StyleDistillationPlanner.plan(listOf(input(1, "原文。")), 50).batches.single()
        val batchCancellation = runCatching {
            runBlocking {
                StyleDistillationService(
                    modelLoader = { throw cancelled },
                    endpointLoader = { endpoint },
                    chat = { _, _ -> AiResult.ok(StyleAnalysisFixtures.validV2Json()) }
                ).distillBatch(7L, batch, 1, null)
            }
        }.exceptionOrNull()
        assertTrue(batchCancellation is CancellationException)

        val analysis = (StyleAnalysisCodec.parse(StyleAnalysisFixtures.validV2Json()) as StyleAnalysisParseResult.Success).analysis
        val cancelledChat = service { _, _ -> throw cancelled }
        val finalCancellation = runCatching {
            runBlocking { cancelledChat.finalize(7L, analysis, batchCount = 1) }
        }.exceptionOrNull()
        assertTrue(finalCancellation is CancellationException)
    }

    private fun assertCoverage(samples: List<StyleSampleInput>, plan: StyleDistillationPlan) {
        assertEquals(plan.batches.indices.map { it + 1 }, plan.batches.map { it.index })
        val segments = plan.batches.flatMap { it.segments }
        assertEquals(segments.sortedWith(compareBy<StyleDistillationSegment> { it.sampleOrder }.thenBy { it.startChar }), segments)
        samples.forEach { sample ->
            var nextStart = 0
            segments.filter { it.sampleOrder == sample.order }.forEach { segment ->
                assertEquals(nextStart, segment.startChar)
                assertTrue(segment.endChar > segment.startChar)
                nextStart = segment.endChar
            }
            assertEquals(sample.text.length, nextStart)
        }
        assertEquals(samples.sumOf { it.text.length }, plan.totalChars)
    }

    private fun service(
        chat: suspend (ModelEndpoint, List<ChatTurn>) -> AiResult
    ) = StyleDistillationService(
        modelLoader = { model }, endpointLoader = { endpoint }, chat = chat
    )

    private fun input(order: Int, text: String, fileName: String = "样本$order.txt") = StyleSampleInput(
        fileName = fileName, format = StyleSampleFormat.TXT, order = order,
        charCount = text.length, text = text
    )
}
