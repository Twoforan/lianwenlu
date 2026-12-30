package com.lianwenqi.app.data.style

import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.StyleProfile
import com.lianwenqi.app.data.entity.StyleSourceType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StyleDistillationPartialMetadataTest {
    private val analysis = (StyleAnalysisCodec.parse(StyleAnalysisFixtures.validV2Json()) as StyleAnalysisParseResult.Success).analysis
    private val model = AiModel(id = 1L, providerId = 1L, name = "fixture")

    @Test fun `partial coverage contains only successful portions of unique source files`() {
        val input = listOf(
            StyleSampleInput("甲文件.txt", StyleSampleFormat.TXT, 1, 150, "甲".repeat(150)),
            StyleSampleInput("乙文件.txt", StyleSampleFormat.TXT, 2, 150, "乙".repeat(150)),
            StyleSampleInput("未处理文件.txt", StyleSampleFormat.TXT, 3, 100, "丙".repeat(100))
        )
        val draft = StyleDistillationDraftFactory.create(analysis, input, model,
            batchCount = 2, batchChars = 100, includedChars = 200, totalBatches = 4,
            skippedBatches = listOf(StyleDistillationSkippedBatch(2, 100, "跳过失败段")), finalized = false)
        val meta = Json.parseToJsonElement(draft.sourceMeta) as JsonObject
        assertEquals(JsonPrimitive("PARTIAL"), meta["coverage"])
        assertEquals(JsonPrimitive(400), meta["totalChars"])
        assertEquals(JsonPrimitive(200), meta["includedChars"])
        assertEquals(JsonPrimitive(3), meta["totalSamples"])
        assertEquals(JsonPrimitive(2), meta["analyzedSamples"])
        assertEquals(JsonPrimitive(3), meta["processedBatches"])
        assertEquals(JsonPrimitive(1), meta["remainingBatches"])
        assertEquals(JsonPrimitive(false), meta["finalized"])
        val sources = (meta["samples"] as JsonArray).map { it as JsonObject }
        assertEquals(listOf(JsonPrimitive("甲文件.txt"), JsonPrimitive("乙文件.txt")), sources.map { it["name"] })
        assertEquals(listOf(JsonPrimitive(100), JsonPrimitive(100)), sources.map { it["chars"] })
        assertEquals(listOf(JsonPrimitive(150), JsonPrimitive(150)), sources.map { it["totalChars"] })
        assertEquals(listOf(JsonPrimitive("1-100"), JsonPrimitive("51-150")), sources.map { it["ranges"] })
        assertTrue(sources.all { it["mode"] == JsonPrimitive("PARTIAL") })
        assertEquals(2, draft.sampling.analyzedSampleCount)
        assertEquals(200, draft.sampling.includedChars)
        assertEquals(listOf("甲".repeat(100), "乙".repeat(100)), draft.sampling.blocks.map { it.text })
        assertFalse(draft.sourceMeta.contains("甲".repeat(50)))
        assertFalse(draft.sourceMeta.contains("未处理文件"))
        val summary = StyleProfileSummaryReader.read(profile(draft))
        assertEquals(2, summary.analyzedSamples)
        assertEquals(200, summary.includedChars)
        assertEquals(listOf("甲文件.txt", "乙文件.txt"), summary.sampleNames)
        assertEquals("阶段蒸馏（成功2/总4，跳过1） · 未最终整理", summary.strategyLabel)
        assertEquals(false, summary.finalized)
    }

    @Test fun `all samples covered but unfinalized is still labeled as stage result`() {
        val samples = listOf(StyleSampleInput("样本.txt", StyleSampleFormat.TXT, 1, 200, "甲".repeat(200)))
        val draft = StyleDistillationDraftFactory.create(analysis, samples, model, batchCount = 2,
            batchChars = 100, includedChars = 200, totalBatches = 2, finalized = false)
        val summary = StyleProfileSummaryReader.read(profile(draft))
        assertEquals("阶段蒸馏（成功2/总2，跳过0） · 未最终整理", summary.strategyLabel)
        assertEquals(1, summary.analyzedSamples)
        assertEquals(false, summary.finalized)
    }

    @Test fun `finished skipped task is partial even after final result exists`() {
        val samples = listOf(StyleSampleInput("样本.txt", StyleSampleFormat.TXT, 1, 200, "甲".repeat(200)))
        val draft = StyleDistillationDraftFactory.create(analysis, samples, model, batchCount = 1,
            batchChars = 100, includedChars = 100, totalBatches = 2,
            skippedBatches = listOf(StyleDistillationSkippedBatch(1, 100, "本批失败")), finalized = true)
        val summary = StyleProfileSummaryReader.read(profile(draft))
        assertEquals("阶段蒸馏（成功1/总2，跳过1）", summary.strategyLabel)
        assertEquals(true, summary.finalized)
        assertEquals(1, summary.skippedBatches)
        assertEquals(1, summary.successfulBatches)
        assertEquals(2, summary.totalBatches)
    }

    @Test fun `legacy completed metadata and task checkpoint keep old compatibility defaults`() {
        val legacySource = """{"mode":"DISTILLATION","coverage":"FULL","includedChars":200,"totalChars":200,"batchCount":2,"totalSamples":1,"samples":[{"name":"旧样本.txt","mode":"FULL"}]}"""
        val summary = StyleProfileSummaryReader.read(StyleProfile(name = "旧档案", sourceType = "CHAPTERS",
            sourceMeta = legacySource, analysisJson = StyleAnalysisCodec.encode(analysis)))
        assertEquals("全量分批蒸馏（2批）", summary.strategyLabel)
        assertEquals(1, summary.analyzedSamples)
        val legacyTask = """{"id":"legacy-task","modelId":7,"modelName":"旧模型","modelIdentifier":"old","profileName":"旧任务","totalBatches":3,"totalChars":250,"status":"FAILED","error":"请求失败"}"""
        val task = Json.decodeFromString<StyleDistillationTask>(legacyTask)
        assertEquals(0, task.processedBatches)
        assertEquals(0, task.successfulBatches)
        assertTrue(task.canSkipBatch)
        assertFalse(task.canSaveCurrent)
        assertTrue(task.skippedBatches.isEmpty())
        assertEquals(0L, task.lastSavedProfileId)
    }

    private fun profile(draft: StyleAnalysisDraft) = StyleProfile(
        name = "阶段文风", sourceType = StyleSourceType.CHAPTERS.name, sourceMeta = draft.sourceMeta,
        analysisJson = draft.analysisJson, analysisVersion = draft.analysis.schemaVersion, modelName = draft.modelName
    )
}
