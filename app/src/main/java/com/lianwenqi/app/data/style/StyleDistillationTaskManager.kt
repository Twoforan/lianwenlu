package com.lianwenqi.app.data.style

import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.StyleProfile
import java.security.MessageDigest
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Work input contains only these two identifiers, never sample bodies or provider secrets. */
interface StyleDistillationScheduler {
    suspend fun enqueue(taskId: String, generation: Long)
    suspend fun cancel(taskId: String, generation: Long)
}

/** User commands serialize with each other; immutable save snapshots do not stop the Worker. */
class StyleDistillationTaskManager(
    private val repository: StyleDistillationTaskRepository,
    private val scheduler: StyleDistillationScheduler,
    private val scope: CoroutineScope,
    private val loadModel: suspend (Long) -> AiModel?,
    distill: suspend (Long, StyleDistillationBatch, Int, StyleAnalysis?) -> StyleDistillationOutcome,
    finalize: suspend (Long, StyleAnalysis, Int) -> StyleDistillationOutcome,
    private val saveProfile: suspend (String, StyleAnalysisDraft) -> StyleSaveResult,
    private val findProfile: suspend (String) -> StyleProfile?,
    private val batchChars: Int = StyleDistillationPlanner.DEFAULT_BATCH_CHARS,
    private val getProfileById: suspend (Long) -> StyleProfile? = { null },
    private val updateProfile: suspend (StyleProfile, String, StyleAnalysisDraft) -> StyleSaveResult = { _, _, _ ->
        StyleSaveResult.Failure("当前环境不支持更新阶段文风档案")
    },
    private val findSavedOperation: suspend (String) -> StyleProfile? = { null }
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
                recoverSnapshot()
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
        recoverSnapshot()
    }

    fun discardUnreadable(): Job = command { repository.discardUnreadable() }

    fun start(modelId: Long, samples: List<StyleSampleInput>): Job = command {
        check(!state.value.recoveryFailed) { "后台蒸馏任务读取失败，请重试读取或明确放弃后再创建" }
        check(state.value.task == null || state.value.task?.status == StyleDistillationTaskStatus.SAVED) {
            "已有蒸馏任务，请先查看、保存或放弃当前任务"
        }
        val input = samples.filter { it.text.isNotEmpty() }.sortedBy { it.order }.toList()
        check(input.isNotEmpty()) { "没有可用于蒸馏的样本" }
        val model = loadModel(modelId) ?: error("未找到所选模型，请检查模型配置")
        val limit = StyleRequestBudget.sampleChars(model.contextWindow, model.maxTokens, distilling = true)
        val plan = StyleDistillationPlanner.plan(input, minOf(batchChars, limit))
        check(plan.totalBatches > 0) { "没有可用于蒸馏的文本" }
        val base = input.first().fileName.substringBeforeLast('.').trim()
        val name = if (base.isBlank()) "文风档案" else "${base.take(StyleProfile.MAX_NAME_LENGTH - 3)}·文风"
        val task = StyleDistillationTask(
            id = UUID.randomUUID().toString(), modelId = modelId,
            modelName = model.displayName, modelIdentifier = model.name, profileName = name,
            totalBatches = plan.totalBatches, totalChars = plan.totalChars, batchChars = plan.batchChars,
            batchRequestFailed = false
        )
        repository.create(task, input)
        schedule(task)
    }

    fun pause(taskId: String, expectedGeneration: Long? = null): Job = command {
        val current = state.value.task?.takeIf {
            it.id == taskId && it.isActive && (expectedGeneration == null || it.generation == expectedGeneration)
        } ?: return@command
        repository.pause(taskId, current.generation, null)
        scheduler.cancel(taskId, current.generation)
    }

    fun resume(taskId: String, expectedGeneration: Long? = null, smallBatches: Boolean = false): Job = command {
        val current = state.value.task?.takeIf {
            it.id == taskId && (expectedGeneration == null || it.generation == expectedGeneration) &&
                it.status in setOf(StyleDistillationTaskStatus.PAUSED, StyleDistillationTaskStatus.FAILED)
        } ?: return@command
        if (current.processedBatches >= current.totalBatches && current.successfulBatches == 0) {
            repository.change(taskId) { it.copy(error = ALL_SKIPPED) }
            return@command
        }
        // 仅在用户明确选择且尚无已处理批次时重排。普通重试始终沿用原检查点边界。
        val newPlan = if (smallBatches) {
            if (expectedGeneration == null || !current.canRetrySmaller) return@command
            StyleDistillationPlanner.plan(state.value.samples, StyleRequestBudget.SMALL_CHARS).also {
                check(it.totalChars == current.totalChars) { "蒸馏样本与检查点不一致，未更改批次" }
            }
        } else null
        val task = repository.change(taskId, current.generation) {
            it.copy(generation = it.generation + 1, status = StyleDistillationTaskStatus.QUEUED,
                batchChars = newPlan?.batchChars ?: it.batchChars, totalBatches = newPlan?.totalBatches ?: it.totalBatches,
                error = null, invalidFormat = false, currentBatchChars = 0, batchRequestFailed = false)
        } ?: return@command
        schedule(task)
    }

    fun skip(taskId: String, expectedGeneration: Long): Job = command {
        val current = state.value.task?.takeIf {
            it.id == taskId && it.generation == expectedGeneration && it.canSkipBatch
        } ?: return@command
        val plan = StyleDistillationPlanner.plan(state.value.samples, current.batchChars)
        check(plan.totalBatches == current.totalBatches && plan.totalChars == current.totalChars) {
            "蒸馏样本与检查点不一致，未跳过批次"
        }
        val batch = plan.batches[current.processedBatches]
        val skippedIndexes = current.skippedBatches.mapTo(mutableSetOf()) { it.index }
        check(skippedIndexes.size == current.skippedBatches.size && current.skippedBatches.all {
            it.index in 1..current.processedBatches && plan.batches[it.index - 1].charCount == it.charCount
        } && current.completedChars == plan.batches.take(current.processedBatches)
            .filterNot { it.index in skippedIndexes }.sumOf { it.charCount }) {
            "蒸馏检查点无效，未跳过批次"
        }
        check(if (current.successfulBatches > 0) current.accumulated?.let {
            it.schemaVersion == STYLE_ANALYSIS_SCHEMA_VERSION && StyleAnalysisCodec.validate(it) == null
        } == true else current.accumulated == null) { "累计蒸馏结果无效，未跳过批次" }
        val skip = StyleDistillationSkippedBatch(batch.index, batch.charCount,
            (current.error ?: "用户跳过失败批次").take(1000))
        val noResult = batch.index == current.totalBatches && current.successfulBatches == 0
        val changed = repository.change(taskId, expectedGeneration) {
            if (!it.canSkipBatch || it.processedBatches != current.processedBatches) it else it.copy(
                generation = it.generation + 1,
                completedBatches = batch.index,
                skippedBatches = it.skippedBatches + skip,
                currentBatchChars = 0, error = if (noResult) ALL_SKIPPED else null,
                invalidFormat = false, batchRequestFailed = false,
                stage = if (batch.index == it.totalBatches) StyleDistillationTaskStage.FINALIZING else StyleDistillationTaskStage.BATCH,
                status = if (noResult) StyleDistillationTaskStatus.FAILED else StyleDistillationTaskStatus.QUEUED
            )
        } ?: return@command
        if (changed.generation == expectedGeneration) return@command
        // Old callbacks and double taps carry the previous generation and can no longer advance this cursor.
        try {
            scheduler.cancel(taskId, expectedGeneration)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A new generation still has its own WorkManager name and can be scheduled safely.
        }
        if (changed.isActive) schedule(changed)
    }

    /** The caller may pass the task shown when its save dialog opened, fixing that preview's content. */
    fun saveSnapshot(
        taskId: String,
        name: String,
        updateExisting: Boolean = false,
        snapshot: StyleDistillationTask? = null
    ): Job {
        val requestedSnapshot = snapshot ?: state.value.task?.takeIf { it.id == taskId }
        return command {
        val pendingBefore = state.value.task?.takeIf { it.id == taskId }?.pendingSave
        if (pendingBefore != null) {
            // A previous Room commit may have succeeded even though its receipt could not be persisted.
            recoverSnapshot(clearUncommitted = true)
            if (state.value.task?.pendingSave != null) return@command
            if (state.value.task?.saveReceipt?.operationId == pendingBefore.operationId) return@command
        }
        val current = state.value.task?.takeIf { it.id == taskId } ?: return@command
        if (current.status in setOf(StyleDistillationTaskStatus.SAVED, StyleDistillationTaskStatus.SAVING)) return@command
        val frozen = requestedSnapshot ?: current
        if (!validateSnapshot(current, frozen)) {
            saveError(taskId, "阶段保存内容已过期或暂无成功批次，请重新打开保存窗口")
            return@command
        }
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > StyleProfile.MAX_NAME_LENGTH) {
            saveError(taskId, "请填写不超过 ${StyleProfile.MAX_NAME_LENGTH} 字的档案名称")
            return@command
        }
        val frozenSave = StyleDistillationSaveSnapshot(
            analysis = requireNotNull(frozen.finalAnalysis ?: frozen.accumulated),
            completedBatches = frozen.completedBatches, completedChars = frozen.completedChars,
            skippedBatches = frozen.skippedBatches.toList(), finalAnalysis = frozen.finalAnalysis != null
        )
        val canonical = snapshotDraft(current, frozenSave) ?: return@command
        val key = snapshotKey(canonical)
        val receipt = current.saveReceipt
        if (receipt != null && receipt.name == trimmed && receipt.snapshotKey == key) {
            val saved = profileForReceipt(receipt)
            if (saved != null && receipt.profileRevision?.matches(saved) == true) {
                repository.change(taskId) { it.copy(saveError = null) }
                return@command
            }
        }
        val expected = if (updateExisting) {
            val revision = receipt?.profileRevision
            val profile = receipt?.let { profileForReceipt(it) }
            if (profile == null || revision == null || current.lastSavedProfileId != frozen.lastSavedProfileId ||
                !revision.matches(profile)) {
                saveError(taskId, "原阶段文风已被修改或删除，请另存为新文风")
                return@command
            }
            revision
        } else null
        val duplicate = findProfile(trimmed)
        if (duplicate != null && duplicate.id != expected?.id) {
            saveError(taskId, "已存在同名文风档案，请修改名称后重试")
            return@command
        }
        val pending = StyleDistillationPendingSave(
            name = trimmed, updateExisting = updateExisting, profileId = expected?.id ?: 0,
            snapshot = frozenSave, operationId = UUID.randomUUID().toString(), expectedProfile = expected
        )
        // Commit the intent before touching Room. The snapshot is independent from mutable Worker progress.
        repository.change(taskId) { it.copy(pendingSave = pending, saveError = null) } ?: return@command
        val draft = snapshotDraft(current, frozenSave, pending.operationId) ?: return@command
        try {
            val result = if (expected != null) {
                val profile = getProfileById(expected.id) ?: findProfile(expected.name)?.takeIf { it.id == expected.id }
                if (profile == null || !expected.matches(profile)) {
                    StyleSaveResult.Failure("原阶段文风已被修改或删除，请另存为新文风")
                } else updateProfile(profile, trimmed, draft)
            } else saveProfile(trimmed, draft)
            when (result) {
                is StyleSaveResult.Success -> recordSnapshot(taskId, pending, result.profile, key)
                is StyleSaveResult.DuplicateName -> recoverSnapshot("已存在同名文风档案，请修改名称后重试")
                is StyleSaveResult.Failure -> recoverSnapshot(result.message)
            }
        } catch (cancelled: CancellationException) {
            // Leave the durable intent for restart reconciliation; never repeat a model request here.
            throw cancelled
        } catch (error: Exception) {
            recoverSnapshot("保存失败：${error.message ?: "未知错误"}")
        }
        }
    }

    fun discard(taskId: String): Job = command {
        val current = state.value.task?.takeIf { it.id == taskId } ?: return@command
        if (current.status == StyleDistillationTaskStatus.SAVING) return@command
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

    /** Existing final-save entry point remains compatible with old durable SAVING checkpoints. */
    fun save(taskId: String, name: String): Job = command {
        val current = state.value.task?.takeIf {
            it.id == taskId && it.status == StyleDistillationTaskStatus.READY_TO_SAVE
        } ?: return@command
        if (current.pendingSave != null) {
            recoverSnapshot()
            return@command
        }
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
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (state.value.task?.status == StyleDistillationTaskStatus.SAVING) recoverSaving("保存失败：${error.message ?: "未知错误"}")
            else throw error
        }
    }

    fun draft(snapshot: StyleDistillationTaskState): StyleAnalysisDraft? {
        val task = snapshot.task ?: return null
        val analysis = task.finalAnalysis ?: return null
        return snapshotDraft(task, StyleDistillationSaveSnapshot(
            analysis, task.completedBatches, task.completedChars, task.skippedBatches, finalAnalysis = true
        ), samples = snapshot.samples)
    }

    private fun snapshotDraft(
        task: StyleDistillationTask,
        snapshot: StyleDistillationSaveSnapshot,
        operationId: String? = null,
        samples: List<StyleSampleInput> = state.value.samples
    ): StyleAnalysisDraft? {
        if (samples.isEmpty() || snapshot.completedBatches - snapshot.skippedBatches.size <= 0) return null
        val draft = StyleDistillationDraftFactory.create(
            analysis = snapshot.analysis, samples = samples,
            model = AiModel(id = task.modelId, providerId = 0L, name = task.modelIdentifier, alias = task.modelName),
            batchCount = snapshot.completedBatches - snapshot.skippedBatches.size,
            batchChars = task.batchChars, includedChars = snapshot.completedChars,
            totalBatches = task.totalBatches, skippedBatches = snapshot.skippedBatches,
            finalized = snapshot.finalAnalysis
        )
        if (operationId == null) return draft
        val source = Json.parseToJsonElement(draft.sourceMeta) as JsonObject
        return draft.copy(sourceMeta = JsonObject(source + mapOf(
            "distillationTaskId" to JsonPrimitive(task.id),
            "distillationSaveId" to JsonPrimitive(operationId)
        )).toString())
    }

    private fun validateSnapshot(current: StyleDistillationTask, frozen: StyleDistillationTask): Boolean {
        if (!frozen.canSaveCurrent || current.id != frozen.id || current.modelId != frozen.modelId ||
            current.totalBatches != frozen.totalBatches || current.totalChars != frozen.totalChars ||
            current.batchChars != frozen.batchChars || frozen.generation > current.generation ||
            frozen.completedBatches !in 0..current.completedBatches) return false
        if (frozen.skippedBatches != current.skippedBatches.filter { it.index <= frozen.completedBatches }) return false
        val plan = StyleDistillationPlanner.plan(state.value.samples, frozen.batchChars)
        if (plan.totalBatches != frozen.totalBatches || plan.totalChars != frozen.totalChars) return false
        val skipped = frozen.skippedBatches.mapTo(mutableSetOf()) { it.index }
        if (skipped.size != frozen.skippedBatches.size || frozen.skippedBatches.any {
                it.index !in 1..frozen.completedBatches || plan.batches[it.index - 1].charCount != it.charCount
            }) return false
        return frozen.completedChars == plan.batches.take(frozen.completedBatches)
            .filterNot { it.index in skipped }.sumOf { it.charCount }
    }

    private fun snapshotKey(draft: StyleAnalysisDraft): String = MessageDigest.getInstance("SHA-256")
        .digest((draft.analysisJson + "\n" + draft.sourceMeta).toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 255) }

    private suspend fun profileForReceipt(receipt: StyleDistillationSaveReceipt): StyleProfile? =
        getProfileById(receipt.profileId) ?: findProfile(receipt.name)?.takeIf { it.id == receipt.profileId }

    private suspend fun recordSnapshot(
        taskId: String,
        pending: StyleDistillationPendingSave,
        profile: StyleProfile,
        key: String
    ) {
        repository.snapshotSaved(taskId, pending, profile, key)
        val task = state.value.task
        if (task?.id == taskId && task.status == StyleDistillationTaskStatus.SAVED) {
            scheduler.cancel(taskId, task.generation)
        }
    }

    /** Reconcile an intent using profile identity + exact draft content; never run the model or replay a write. */
    private suspend fun recoverSnapshot(
        message: String = "上次阶段保存被中断，累计结果已保留，请重试保存。",
        clearUncommitted: Boolean = true
    ) {
        val task = state.value.task ?: return
        val pending = task.pendingSave ?: return
        val canonical = snapshotDraft(task, pending.snapshot) ?: return
        val expected = snapshotDraft(task, pending.snapshot, pending.operationId) ?: return
        val byOperation = findSavedOperation(pending.operationId)
        val profile = byOperation ?: if (pending.profileId > 0) getProfileById(pending.profileId)
            else findProfile(pending.name)
        val ownsProfile = profile != null && (byOperation != null ||
            (Json.parseToJsonElement(profile.sourceMeta) as? JsonObject)?.get("distillationSaveId") == JsonPrimitive(pending.operationId))
        if (profile != null && ownsProfile && profile.name == pending.name &&
            profile.analysisJson == expected.analysisJson &&
            profile.sourceMeta == expected.sourceMeta && profile.modelName == expected.modelName &&
            profile.analysisVersion == expected.analysis.schemaVersion && profile.sourceType == expected.sourceType.name
        ) {
            recordSnapshot(task.id, pending, profile, snapshotKey(canonical))
        } else if (clearUncommitted) {
            saveError(task.id, if (ownsProfile) "已保存的阶段文风在保存中断后被修改，请另存为新文风" else message,
                clearPending = true)
        }
    }

    private suspend fun saveError(id: String, message: String, clearPending: Boolean = false) {
        repository.change(id) { it.copy(saveError = message, pendingSave = if (clearPending) null else it.pendingSave) }
        repository.reportError(message)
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
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            repository.change(task.id, task.generation) {
                if (it.isActive) it.copy(status = StyleDistillationTaskStatus.FAILED,
                    batchRequestFailed = false, error = "无法安排后台蒸馏：${error.message ?: "请重试"}") else it
            }
        }
    }

    private suspend fun recoverSaving(message: String = "上次保存被中断，蒸馏结果已保留，请重试保存。") {
        val snapshot = state.value
        val task = snapshot.task ?: return
        if (task.status == StyleDistillationTaskStatus.SAVED) {
            scheduler.cancel(task.id, task.generation)
            return
        }
        if (task.status != StyleDistillationTaskStatus.SAVING) return
        val draft = draft(snapshot)
        val saved = findProfile(task.profileName)
        val matchesSource = draft != null && saved != null && (saved.sourceMeta == draft.sourceMeta ||
            (task.skippedBatches.isEmpty() && task.completedBatches == task.totalBatches &&
                saved.sourceMeta == StyleDistillationDraftFactory.legacyFullSourceMeta(snapshot.samples,
                    AiModel(id = task.modelId, providerId = 0L, name = task.modelIdentifier, alias = task.modelName),
                    task.totalBatches, task.batchChars)))
        if (draft != null && saved != null && saved.analysisJson == draft.analysisJson && matchesSource &&
            saved.modelName == draft.modelName && saved.analysisVersion == draft.analysis.schemaVersion
        ) {
            repository.saved(task.id, saved.id, saved.name)
            if (state.value.task?.status == StyleDistillationTaskStatus.SAVED) scheduler.cancel(task.id, task.generation)
        } else saveFailed(task.id, message)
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
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                repository.reportError(error.message ?: "后台蒸馏操作失败，请重试")
            } finally {
                mutableBusy.value = false
            }
        }
    }

    private companion object {
        const val ALL_SKIPPED = "所有批次均已跳过，没有成功文风可用于整理或保存；请放弃任务后重新开始。"
    }
}
