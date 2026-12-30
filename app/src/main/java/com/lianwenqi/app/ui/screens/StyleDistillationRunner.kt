package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.style.StyleAnalysis
import com.lianwenqi.app.data.style.StyleAnalysisDraft
import com.lianwenqi.app.data.style.StyleDistillationBatch
import com.lianwenqi.app.data.style.StyleDistillationDraftFactory
import com.lianwenqi.app.data.style.StyleDistillationOutcome
import com.lianwenqi.app.data.style.StyleDistillationPlan
import com.lianwenqi.app.data.style.StyleDistillationPlanner
import com.lianwenqi.app.data.style.StyleSampleInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** 页面会话内的串行蒸馏执行器。检查点只在内存中，校验成功后才推进批次。 */
internal class StyleDistillationRunner(
    private val scope: CoroutineScope,
    private val loadModel: suspend (Long) -> AiModel?,
    private val distill: suspend (Long, StyleDistillationBatch, Int, StyleAnalysis?) -> StyleDistillationOutcome,
    private val finalize: suspend (Long, StyleAnalysis, Int) -> StyleDistillationOutcome,
    private val onPhase: (StyleAnalysisPhase) -> Unit,
    private val onProgress: (StyleDistillationProgress) -> Unit,
    private val onPreview: (StyleAnalysis?) -> Unit,
    private val onDraft: (StyleAnalysisDraft) -> Unit,
    private val plan: (List<StyleSampleInput>) -> StyleDistillationPlan = { StyleDistillationPlanner.plan(it) }
) {
    private data class Checkpoint(
        val modelId: Long,
        val samples: List<StyleSampleInput>,
        val plan: StyleDistillationPlan,
        var model: AiModel? = null,
        var nextBatch: Int = 0,
        var completedChars: Int = 0,
        var accumulated: StyleAnalysis? = null,
        var finalAnalysis: StyleAnalysis? = null
    )

    private var checkpoint: Checkpoint? = null
    private var job: Job? = null
    private var generation = 0
    val isRunning: Boolean get() = job?.isActive == true

    fun start(modelId: Long, samples: List<StyleSampleInput>) {
        if (isRunning) return
        var current = checkpoint
        if (current == null || current.modelId != modelId || current.samples != samples) {
            reset()
            current = Checkpoint(modelId, samples.toList(), plan(samples))
            checkpoint = current
        }
        val state = current
        if (state.plan.totalBatches == 0) {
            onPhase(StyleAnalysisPhase.DistillationFailed(0, 0, "没有可用于蒸馏的文本"))
            return
        }
        val token = ++generation
        publishProgress(state)
        onPhase(if (state.nextBatch == state.plan.totalBatches) StyleAnalysisPhase.FinalizingDistillation
            else StyleAnalysisPhase.Distilling(state.nextBatch + 1, state.plan.totalBatches))
        job = scope.launch {
            try {
                // 在开始处理前保存模型展示快照；失败重试不会把历史结果标成另一个模型。
                if (state.model == null) {
                    val model = loadModel(state.modelId)
                    if (!isCurrent(token)) return@launch
                    if (model == null) {
                        fail(state, "未找到所选模型，请检查模型配置后重试")
                        return@launch
                    }
                    state.model = model
                }
                while (state.nextBatch < state.plan.totalBatches) {
                    if (!isCurrent(token)) return@launch
                    val batch = state.plan.batches[state.nextBatch]
                    onPhase(StyleAnalysisPhase.Distilling(batch.index, state.plan.totalBatches))
                    publishProgress(state, batch.charCount)
                    val outcome = distill(state.modelId, batch, state.plan.totalBatches, state.accumulated)
                    if (!isCurrent(token)) return@launch
                    when (outcome) {
                        is StyleDistillationOutcome.Success -> {
                            state.accumulated = outcome.analysis
                            state.nextBatch++
                            state.completedChars += batch.charCount
                            onPreview(outcome.analysis)
                            publishProgress(state)
                        }
                        is StyleDistillationOutcome.Failed -> {
                            fail(state, outcome.message)
                            return@launch
                        }
                        is StyleDistillationOutcome.InvalidResult -> {
                            fail(state, outcome.message, invalid = true)
                            return@launch
                        }
                    }
                }
                onPhase(StyleAnalysisPhase.FinalizingDistillation)
                if (state.finalAnalysis == null) {
                    val outcome = finalize(state.modelId, requireNotNull(state.accumulated), state.plan.totalBatches)
                    if (!isCurrent(token)) return@launch
                    when (outcome) {
                        is StyleDistillationOutcome.Success -> state.finalAnalysis = outcome.analysis
                        is StyleDistillationOutcome.Failed -> {
                            fail(state, outcome.message)
                            return@launch
                        }
                        is StyleDistillationOutcome.InvalidResult -> {
                            fail(state, outcome.message, invalid = true)
                            return@launch
                        }
                    }
                }
                if (!isCurrent(token)) return@launch
                val draft = StyleDistillationDraftFactory.create(
                    analysis = requireNotNull(state.finalAnalysis), samples = state.samples,
                    model = requireNotNull(state.model), batchCount = state.plan.totalBatches,
                    batchChars = state.plan.batchChars
                )
                onPreview(draft.analysis)
                onDraft(draft)
                onPhase(StyleAnalysisPhase.ReadyToSave)
            } catch (error: CancellationException) {
                if (token == generation) {
                    publishProgress(state)
                    onPhase(StyleAnalysisPhase.DistillationPaused(state.nextBatch, state.plan.totalBatches))
                }
                throw error
            } catch (error: Exception) {
                if (token == generation) fail(state, error.message ?: "蒸馏失败，请重试")
            } finally {
                if (token == generation) job = null
            }
        }
    }

    fun pause() {
        if (!isRunning) return
        generation++
        job?.cancel()
        job = null
        checkpoint?.let {
            publishProgress(it)
            onPhase(StyleAnalysisPhase.DistillationPaused(it.nextBatch, it.plan.totalBatches))
        }
    }

    fun reset() {
        generation++
        job?.cancel()
        job = null
        checkpoint = null
        onProgress(StyleDistillationProgress())
        onPreview(null)
    }

    private suspend fun isCurrent(token: Int): Boolean {
        currentCoroutineContext().ensureActive()
        return token == generation
    }

    private fun publishProgress(state: Checkpoint, batchChars: Int = 0) {
        onProgress(StyleDistillationProgress(
            completedChars = state.completedChars, totalChars = state.plan.totalChars,
            completedBatches = state.nextBatch, totalBatches = state.plan.totalBatches,
            currentBatchChars = batchChars
        ))
    }

    private fun fail(state: Checkpoint, message: String, invalid: Boolean = false) {
        publishProgress(state)
        onPhase(when {
            state.nextBatch == state.plan.totalBatches && invalid -> StyleAnalysisPhase.DistillationFinalizeInvalidFormat(message)
            state.nextBatch == state.plan.totalBatches -> StyleAnalysisPhase.DistillationFinalizeFailed(message)
            invalid -> StyleAnalysisPhase.DistillationInvalidFormat(state.nextBatch + 1, state.plan.totalBatches, message)
            else -> StyleAnalysisPhase.DistillationFailed(state.nextBatch + 1, state.plan.totalBatches, message)
        })
    }
}
