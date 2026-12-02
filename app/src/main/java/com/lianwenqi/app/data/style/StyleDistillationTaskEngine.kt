package com.lianwenqi.app.data.style

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The Worker owns execution. Every successful step is committed before the next request starts. */
class StyleDistillationTaskEngine(
    private val repository: StyleDistillationTaskRepository,
    private val distill: suspend (Long, StyleDistillationBatch, Int, StyleAnalysis?) -> StyleDistillationOutcome,
    private val finalize: suspend (Long, StyleAnalysis, Int) -> StyleDistillationOutcome
) {
    private val execution = Mutex()
    private val running = mutableSetOf<Pair<String, Long>>()

    suspend fun run(taskId: String, generation: Long) {
        val key = taskId to generation
        if (!execution.withLock { running.add(key) }) return
        try {
            execute(taskId, generation)
        } finally {
            withContext(NonCancellable) { execution.withLock { running.remove(key) } }
        }
    }

    private suspend fun execute(taskId: String, generation: Long) {
        val initial = current(taskId, generation) ?: return
        try {
            val samples = repository.state.value.samples
            val plan = StyleDistillationPlanner.plan(samples, initial.batchChars)
            require(plan.totalBatches == initial.totalBatches && plan.totalChars == initial.totalChars) {
                "蒸馏样本与检查点不一致，请放弃该任务后重新导入"
            }
            require(initial.completedBatches in 0..plan.totalBatches) { "蒸馏检查点批次无效" }
            require(initial.completedChars == plan.batches.take(initial.completedBatches).sumOf { it.charCount }) {
                "蒸馏检查点字符数无效"
            }
            if (initial.completedBatches > 0) {
                require(initial.accumulated != null && initial.accumulated.schemaVersion == STYLE_ANALYSIS_SCHEMA_VERSION &&
                    StyleAnalysisCodec.validate(initial.accumulated) == null) { "累计蒸馏结果已损坏，请重新蒸馏" }
            }
            repository.change(taskId, generation) { it.copy(status = StyleDistillationTaskStatus.RUNNING) }
            while (true) {
                currentCoroutineContext().ensureActive()
                val task = current(taskId, generation) ?: return
                if (task.completedBatches < plan.totalBatches) {
                    val batch = plan.batches[task.completedBatches]
                    repository.change(taskId, generation) {
                        it.copy(stage = StyleDistillationTaskStage.BATCH, currentBatchChars = batch.charCount)
                    }
                    if (current(taskId, generation) == null) return
                    currentCoroutineContext().ensureActive()
                    val outcome = distill(task.modelId, batch, plan.totalBatches, task.accumulated)
                    currentCoroutineContext().ensureActive()
                    if (current(taskId, generation) == null) return
                    when (outcome) {
                        is StyleDistillationOutcome.Success -> {
                            val invalid = validate(outcome.analysis)
                            if (invalid != null) {
                                fail(taskId, generation, invalid, invalid = true)
                                return
                            }
                            repository.change(taskId, generation) {
                                it.copy(completedBatches = batch.index, completedChars = task.completedChars + batch.charCount,
                                    accumulated = outcome.analysis, currentBatchChars = 0, error = null, invalidFormat = false)
                            }
                        }
                        is StyleDistillationOutcome.Failed -> {
                            fail(taskId, generation, outcome.message)
                            return
                        }
                        is StyleDistillationOutcome.InvalidResult -> {
                            fail(taskId, generation, outcome.message, invalid = true)
                            return
                        }
                    }
                } else {
                    repository.change(taskId, generation) {
                        it.copy(stage = StyleDistillationTaskStage.FINALIZING, currentBatchChars = 0)
                    }
                    if (current(taskId, generation) == null) return
                    val result = finalize(task.modelId, requireNotNull(task.accumulated), plan.totalBatches)
                    currentCoroutineContext().ensureActive()
                    if (current(taskId, generation) == null) return
                    when (result) {
                        is StyleDistillationOutcome.Success -> {
                            val invalid = validate(result.analysis)
                            if (invalid != null) {
                                fail(taskId, generation, invalid, invalid = true)
                                return
                            }
                            repository.change(taskId, generation) {
                                it.copy(status = StyleDistillationTaskStatus.READY_TO_SAVE, finalAnalysis = result.analysis,
                                    error = null, invalidFormat = false, currentBatchChars = 0)
                            }
                        }
                        is StyleDistillationOutcome.Failed -> fail(taskId, generation, result.message)
                        is StyleDistillationOutcome.InvalidResult -> fail(taskId, generation, result.message, invalid = true)
                    }
                    return
                }
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                interrupted(taskId, generation, "后台执行被系统中断，已保留成功批次，可继续蒸馏。")
            }
            throw cancelled
        } catch (error: Exception) {
            try {
                fail(taskId, generation, error.message ?: "后台蒸馏失败，请重试")
            } catch (_: Exception) {
                repository.pause(taskId, generation, "后台任务无法保存进度，已停止请求；请检查存储空间后继续。")
            }
        }
    }

    suspend fun interrupted(taskId: String, generation: Long, message: String) {
        repository.pause(taskId, generation, message)
    }

    private fun current(id: String, generation: Long): StyleDistillationTask? =
        repository.state.value.task?.takeIf { it.id == id && it.generation == generation && it.isActive }

    private fun validate(analysis: StyleAnalysis): String? =
        if (analysis.schemaVersion != STYLE_ANALYSIS_SCHEMA_VERSION) "蒸馏结果必须使用文风分析格式 v$STYLE_ANALYSIS_SCHEMA_VERSION"
        else StyleAnalysisCodec.validate(analysis)

    private suspend fun fail(id: String, generation: Long, message: String, invalid: Boolean = false) {
        repository.change(id, generation) {
            if (it.isActive) it.copy(status = StyleDistillationTaskStatus.FAILED, error = message,
                invalidFormat = invalid, currentBatchChars = 0) else it
        }
    }
}
