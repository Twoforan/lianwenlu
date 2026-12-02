package com.lianwenqi.app.data.style

import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.StyleProfile
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Work input contains only these two identifiers, never sample bodies or provider secrets. */
interface StyleDistillationScheduler {
    suspend fun enqueue(taskId: String, generation: Long)
    suspend fun cancel(taskId: String, generation: Long)
}

/** Application-scoped user commands survive navigation. Network execution belongs to a foreground Worker. */
class StyleDistillationTaskManager(
    private val repository: StyleDistillationTaskRepository,
    private val scheduler: StyleDistillationScheduler,
    private val scope: CoroutineScope,
    private val loadModel: suspend (Long) -> AiModel?,
    distill: suspend (Long, StyleDistillationBatch, Int, StyleAnalysis?) -> StyleDistillationOutcome,
    finalize: suspend (Long, StyleAnalysis, Int) -> StyleDistillationOutcome,
    private val saveProfile: suspend (String, StyleAnalysisDraft) -> StyleSaveResult,
    private val findProfile: suspend (String) -> StyleProfile?,
    private val batchChars: Int = StyleDistillationPlanner.DEFAULT_BATCH_CHARS
) {
    val state: StateFlow<StyleDistillationTaskState> = repository.state
    private val mutableBusy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = mutableBusy.asStateFlow()
    private val initialized = CompletableDeferred<Unit>()
    private val commands = Mutex()
    private val engine = StyleDistillationTaskEngine(repository, distill, finalize)

    init {
        scope.launch {
            try {
                repository.initialize()
                recoverSaving()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                repository.reportError("恢复蒸馏任务失败：${error.message ?: "未知错误"}")
            } finally {
                initialized.complete(Unit)
            }
        }
    }

    suspend fun awaitReady() = initialized.await()

    fun retryRecovery(): Job = command {
        repository.initialize(retry = true)
        recoverSaving()
    }

    fun discardUnreadable(): Job = command {
        repository.discardUnreadable()
    }

    fun start(modelId: Long, samples: List<StyleSampleInput>): Job = command {
        check(!state.value.recoveryFailed) { "后台蒸馏任务读取失败，请重试读取或明确放弃后再创建" }
        check(state.value.task == null || state.value.task?.status == StyleDistillationTaskStatus.SAVED) {
            "已有蒸馏任务，请先查看、保存或放弃当前任务"
        }
        val input = samples.filter { it.text.isNotEmpty() }.sortedBy { it.order }.toList()
        check(input.isNotEmpty()) { "没有可用于蒸馏的样本" }
        val model = loadModel(modelId) ?: error("未找到所选模型，请检查模型配置")
        val plan = StyleDistillationPlanner.plan(input, batchChars)
        check(plan.totalBatches > 0) { "没有可用于蒸馏的文本" }
        val base = input.first().fileName.substringBeforeLast('.').trim()
        val name = if (base.isBlank()) "文风档案" else "${base.take(StyleProfile.MAX_NAME_LENGTH - 3)}·文风"
        val task = StyleDistillationTask(
            id = UUID.randomUUID().toString(), modelId = modelId,
            modelName = model.displayName, modelIdentifier = model.name, profileName = name,
            totalBatches = plan.totalBatches, totalChars = plan.totalChars, batchChars = batchChars
        )
        repository.create(task, input)
        schedule(task)
    }

    fun pause(taskId: String, expectedGeneration: Long? = null): Job = command {
        val current = state.value.task?.takeIf {
            it.id == taskId && it.isActive && (expectedGeneration == null || it.generation == expectedGeneration)
        } ?: return@command
        repository.pause(taskId, current.generation, null)
        // Invalidate the generation before cancelling work; even a non-cooperative old response is rejected.
        scheduler.cancel(taskId, current.generation)
    }

    fun resume(taskId: String, expectedGeneration: Long? = null): Job = command {
        val current = state.value.task?.takeIf {
            it.id == taskId && (expectedGeneration == null || it.generation == expectedGeneration) &&
                it.status in setOf(StyleDistillationTaskStatus.PAUSED, StyleDistillationTaskStatus.FAILED)
        } ?: return@command
        val task = repository.change(taskId, current.generation) {
            it.copy(generation = it.generation + 1, status = StyleDistillationTaskStatus.QUEUED,
                error = null, invalidFormat = false, currentBatchChars = 0)
        } ?: return@command
        schedule(task)
    }

    fun discard(taskId: String): Job = command {
        val current = state.value.task?.takeIf { it.id == taskId } ?: return@command
        if (current.status == StyleDistillationTaskStatus.SAVING) return@command
        // Fence active responses before cancellation or cleanup, either of which may fail.
        val stopped = if (current.isActive) repository.pause(taskId, current.generation, null) else current
        scheduler.cancel(taskId, current.generation)
        repository.clear(taskId)
        if (stopped != null && stopped.generation != current.generation) scheduler.cancel(taskId, stopped.generation)
    }

    fun rename(taskId: String, name: String): Job = command {
        repository.change(taskId) {
            if (it.status == StyleDistillationTaskStatus.SAVING || it.status == StyleDistillationTaskStatus.SAVED ||
                it.savedProfileId > 0) it else it.copy(profileName = name)
        }
    }

    fun save(taskId: String, name: String): Job = command {
        val current = state.value.task?.takeIf {
            it.id == taskId && it.status == StyleDistillationTaskStatus.READY_TO_SAVE
        } ?: return@command
        if (current.savedProfileId > 0) {
            repository.saved(taskId, current.savedProfileId, current.profileName)
            if (state.value.task?.status == StyleDistillationTaskStatus.SAVED) scheduler.cancel(taskId, current.generation)
            return@command
        }
        val draft = draft(state.value) ?: error("蒸馏结果尚未完成，无法保存")
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > StyleProfile.MAX_NAME_LENGTH) {
            repository.change(taskId) { it.copy(error = "请填写不超过 ${StyleProfile.MAX_NAME_LENGTH} 字的档案名称") }
            return@command
        }
        // Reject pre-existing names before persisting SAVING, so restart reconciliation only considers this save.
        if (findProfile(trimmed) != null) {
            repository.change(taskId) { it.copy(error = "已存在同名文风档案，请修改名称后重试") }
            return@command
        }
        repository.change(taskId, current.generation) {
            it.copy(status = StyleDistillationTaskStatus.SAVING, profileName = trimmed, error = null)
        }
        try {
            when (val result = saveProfile(trimmed, draft)) {
                is StyleSaveResult.Success -> {
                    repository.saved(taskId, result.profile.id, result.profile.name)
                    if (state.value.task?.status == StyleDistillationTaskStatus.SAVED) scheduler.cancel(taskId, current.generation)
                }
                is StyleSaveResult.DuplicateName -> saveFailed(taskId, "已存在同名文风档案，请修改名称后重试")
                is StyleSaveResult.Failure -> recoverSaving(result.message)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // If Room committed and cleanup failed, retain SAVED instead of accidentally saving a duplicate.
            if (state.value.task?.status == StyleDistillationTaskStatus.SAVING) {
                recoverSaving("保存失败：${error.message ?: "未知错误"}")
            } else throw error
        }
    }

    fun draft(snapshot: StyleDistillationTaskState): StyleAnalysisDraft? {
        val task = snapshot.task ?: return null
        val result = task.finalAnalysis ?: return null
        if (snapshot.samples.isEmpty()) return null
        return StyleDistillationDraftFactory.create(
            analysis = result, samples = snapshot.samples,
            model = AiModel(id = task.modelId, providerId = 0L, name = task.modelIdentifier, alias = task.modelName),
            batchCount = task.totalBatches, batchChars = task.batchChars
        )
    }

    suspend fun run(taskId: String, generation: Long) {
        awaitReady()
        engine.run(taskId, generation)
    }

    suspend fun interrupted(taskId: String, generation: Long, message: String) {
        awaitReady()
        engine.interrupted(taskId, generation, message)
    }

    private suspend fun schedule(task: StyleDistillationTask) {
        try {
            scheduler.enqueue(task.id, task.generation)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            repository.change(task.id, task.generation) {
                if (it.isActive) it.copy(status = StyleDistillationTaskStatus.FAILED,
                    error = "无法安排后台蒸馏：${error.message ?: "请重试"}") else it
            }
        }
    }

    private suspend fun recoverSaving(failureMessage: String = "上次保存被中断，蒸馏结果已保留，请重试保存。") {
        val snapshot = state.value
        val task = snapshot.task ?: return
        if (task.status == StyleDistillationTaskStatus.SAVED) {
            scheduler.cancel(task.id, task.generation)
            return
        }
        if (task.status != StyleDistillationTaskStatus.SAVING) return
        val draft = draft(snapshot)
        val saved = findProfile(task.profileName)
        if (draft != null && saved != null && saved.analysisJson == draft.analysisJson && saved.sourceMeta == draft.sourceMeta &&
            saved.modelName == draft.modelName && saved.analysisVersion == draft.analysis.schemaVersion
        ) {
            repository.saved(task.id, saved.id, saved.name)
            if (state.value.task?.status == StyleDistillationTaskStatus.SAVED) scheduler.cancel(task.id, task.generation)
        } else saveFailed(task.id, failureMessage)
    }

    private suspend fun saveFailed(taskId: String, message: String) {
        repository.change(taskId) { it.copy(status = StyleDistillationTaskStatus.READY_TO_SAVE, error = message) }
    }

    private fun command(action: suspend () -> Unit): Job = scope.launch {
        awaitReady()
        commands.withLock {
            mutableBusy.value = true
            try {
                action()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                repository.reportError(error.message ?: "后台蒸馏操作失败，请重试")
            } finally {
                mutableBusy.value = false
            }
        }
    }
}
