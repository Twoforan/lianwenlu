package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.style.StyleAnalysis
import com.lianwenqi.app.data.style.StyleAnalysisCodec
import com.lianwenqi.app.data.style.StyleAnalysisDraft
import com.lianwenqi.app.data.style.StyleAnalysisFixtures
import com.lianwenqi.app.data.style.StyleAnalysisParseResult
import com.lianwenqi.app.data.style.StyleDistillationBatch
import com.lianwenqi.app.data.style.StyleDistillationOutcome
import com.lianwenqi.app.data.style.StyleDistillationPlanner
import com.lianwenqi.app.data.style.StyleSampleFormat
import com.lianwenqi.app.data.style.StyleSampleInput
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StyleDistillationRunnerTest {
    private val analysis = (StyleAnalysisCodec.parse(StyleAnalysisFixtures.validV2Json()) as StyleAnalysisParseResult.Success).analysis
    private val samples = listOf(sample("甲".repeat(250)))
    private val model = AiModel(id = 7, providerId = 1, name = "fixture", alias = "测试蒸馏模型")

    @Test
    fun `all batches update preview before final synthesis and draft`() = runTest {
        val fixture = Fixture(this)
        fixture.runner.start(7, samples)
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 3), fixture.calls.map { it.first })
        assertNull(fixture.calls.first().second)
        assertEquals(listOf(analysis, analysis), fixture.calls.drop(1).map { it.second })
        assertEquals(listOf(analysis), fixture.finalInputs)
        assertEquals(StyleAnalysisPhase.ReadyToSave, fixture.phase)
        assertEquals(250, fixture.progress.completedChars)
        assertEquals(3, fixture.progress.completedBatches)
        assertEquals(listOf(analysis, analysis, analysis, analysis), fixture.previews.filterNotNull())
        assertEquals(250, fixture.drafts.single().sampling.includedChars)
        assertFalse(fixture.runner.isRunning)
    }

    @Test
    fun `invalid second batch keeps first checkpoint and retry starts second`() = runTest {
        val fixture = Fixture(this)
        var reject = true
        fixture.distill = { _, batch, _, _ ->
            if (batch.index == 2 && reject) StyleDistillationOutcome.InvalidResult("缺少字段")
            else StyleDistillationOutcome.Success(analysis)
        }
        fixture.runner.start(7, samples)
        advanceUntilIdle()
        assertTrue(fixture.phase is StyleAnalysisPhase.DistillationInvalidFormat)
        assertEquals(1, fixture.progress.completedBatches)
        assertEquals(100, fixture.progress.completedChars)
        assertEquals(analysis, fixture.previews.last())
        assertTrue(fixture.drafts.isEmpty())
        reject = false
        fixture.runner.start(7, samples)
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 2, 3), fixture.calls.map { it.first })
        assertEquals(StyleAnalysisPhase.ReadyToSave, fixture.phase)
        assertEquals(1, fixture.finalInputs.size)
    }

    @Test
    fun `final failure retries synthesis only without reprocessing samples`() = runTest {
        val fixture = Fixture(this)
        var reject = true
        fixture.finalize = { _, _, _ ->
            if (reject) StyleDistillationOutcome.Failed("离线") else StyleDistillationOutcome.Success(analysis)
        }
        fixture.runner.start(7, samples)
        advanceUntilIdle()
        assertEquals(StyleAnalysisPhase.DistillationFinalizeFailed("离线"), fixture.phase)
        assertEquals(3, fixture.progress.completedBatches)
        assertTrue(fixture.drafts.isEmpty())
        reject = false
        fixture.runner.start(7, samples)
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 3), fixture.calls.map { it.first })
        assertEquals(listOf(analysis, analysis), fixture.finalInputs)
        assertEquals(StyleAnalysisPhase.ReadyToSave, fixture.phase)
    }

    @Test
    fun `invalid final result has independent retry phase`() = runTest {
        val fixture = Fixture(this)
        fixture.finalize = { _, _, _ -> StyleDistillationOutcome.InvalidResult("无效 JSON") }
        fixture.runner.start(7, samples)
        advanceUntilIdle()
        assertEquals(StyleAnalysisPhase.DistillationFinalizeInvalidFormat("无效 JSON"), fixture.phase)
        assertTrue(fixture.drafts.isEmpty())
        assertEquals(250, fixture.progress.completedChars)
    }

    @Test
    fun `pause retains successful batches and cancels in flight response`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val fixture = Fixture(this)
        fixture.distill = { _, batch, _, _ ->
            if (batch.index == 2) withContext(NonCancellable) { gate.await() }
            StyleDistillationOutcome.Success(analysis)
        }
        fixture.runner.start(7, samples)
        fixture.runner.start(7, samples)
        runCurrent()
        assertEquals(listOf(1, 2), fixture.calls.map { it.first })
        fixture.runner.pause()
        assertEquals(StyleAnalysisPhase.DistillationPaused(1, 3), fixture.phase)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(StyleAnalysisPhase.DistillationPaused(1, 3), fixture.phase)
        assertEquals(100, fixture.progress.completedChars)
        fixture.runner.start(7, samples)
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 2, 3), fixture.calls.map { it.first })
        assertEquals(StyleAnalysisPhase.ReadyToSave, fixture.phase)
    }

    @Test
    fun `old final response after reset cannot overwrite new run`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val fixture = Fixture(this)
        fixture.finalize = { _, _, _ ->
            withContext(NonCancellable) { gate.await() }
            StyleDistillationOutcome.Failed("旧请求失败")
        }
        fixture.runner.start(7, samples)
        runCurrent()
        assertEquals(StyleAnalysisPhase.FinalizingDistillation, fixture.phase)
        fixture.runner.pause()
        assertEquals(StyleAnalysisPhase.DistillationPaused(3, 3), fixture.phase)
        fixture.runner.reset()
        assertNull(fixture.previews.last())
        fixture.finalize = { _, _, _ -> StyleDistillationOutcome.Success(analysis) }
        fixture.runner.start(7, listOf(sample("乙".repeat(120))))
        runCurrent()
        assertEquals(StyleAnalysisPhase.ReadyToSave, fixture.phase)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(StyleAnalysisPhase.ReadyToSave, fixture.phase)
        assertEquals(120, fixture.progress.completedChars)
        assertEquals(1, fixture.drafts.size)
    }

    @Test
    fun `pause during finalization continues synthesis only`() = runTest {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<Unit>()
        fixture.finalize = { _, _, _ -> gate.await(); StyleDistillationOutcome.Success(analysis) }
        fixture.runner.start(7, samples)
        runCurrent()
        fixture.runner.pause()
        assertEquals(StyleAnalysisPhase.DistillationPaused(3, 3), fixture.phase)
        fixture.finalize = { _, _, _ -> StyleDistillationOutcome.Success(analysis) }
        fixture.runner.start(7, samples)
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 3), fixture.calls.map { it.first })
        assertEquals(2, fixture.finalInputs.size)
        assertEquals(1, fixture.drafts.size)
    }

    @Test
    fun `changing model or samples resets checkpoint`() = runTest {
        val fixture = Fixture(this)
        fixture.distill = { _, batch, _, _ ->
            if (batch.index == 2) StyleDistillationOutcome.Failed("失败") else StyleDistillationOutcome.Success(analysis)
        }
        fixture.runner.start(7, samples)
        advanceUntilIdle()
        fixture.runner.start(8, samples)
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 1, 2), fixture.calls.map { it.first })
        fixture.runner.start(8, listOf(sample("丙".repeat(50))))
        advanceUntilIdle()
        assertEquals(50, fixture.progress.completedChars)
        assertEquals(1, fixture.drafts.single().batchCount)
        assertEquals("fixture-8", fixture.drafts.single().modelIdentifier)
    }

    private inner class Fixture(scope: TestScope) {
        var phase: StyleAnalysisPhase = StyleAnalysisPhase.Idle
        var progress = StyleDistillationProgress()
        val previews = mutableListOf<StyleAnalysis?>()
        val drafts = mutableListOf<StyleAnalysisDraft>()
        val calls = mutableListOf<Pair<Int, StyleAnalysis?>>()
        val finalInputs = mutableListOf<StyleAnalysis>()
        var distill: suspend (Long, StyleDistillationBatch, Int, StyleAnalysis?) -> StyleDistillationOutcome =
            { _, _, _, _ -> StyleDistillationOutcome.Success(analysis) }
        var finalize: suspend (Long, StyleAnalysis, Int) -> StyleDistillationOutcome =
            { _, _, _ -> StyleDistillationOutcome.Success(analysis) }
        val runner = StyleDistillationRunner(
            scope = scope,
            loadModel = { id -> model.copy(id = id, name = "fixture-$id") },
            distill = { id, batch, count, previous -> calls += batch.index to previous; distill(id, batch, count, previous) },
            finalize = { id, previous, count -> finalInputs += previous; finalize(id, previous, count) },
            onPhase = { phase = it }, onProgress = { progress = it },
            onPreview = { previews += it }, onDraft = { drafts += it },
            plan = { StyleDistillationPlanner.plan(it, batchChars = 100) }
        )
    }

    private fun sample(text: String) = StyleSampleInput("样本.txt", StyleSampleFormat.TXT, 1, text.length, text)
}
