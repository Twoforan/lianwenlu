package com.lianwenqi.app.data.style

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class StyleDistillationTaskStatus { QUEUED, RUNNING, PAUSED, FAILED, READY_TO_SAVE, SAVING, SAVED }

@Serializable
enum class StyleDistillationTaskStage { BATCH, FINALIZING }

/** Profile fields captured after our own save, so later user edits cannot be overwritten. */
@Serializable
data class StyleDistillationProfileRevision(
    val id: Long,
    val name: String,
    val sourceType: String,
    val sourceMeta: String,
    val analysisJson: String,
    val analysisVersion: Int,
    val modelName: String,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun matches(profile: com.lianwenqi.app.data.entity.StyleProfile): Boolean = this == from(profile)

    companion object {
        fun from(profile: com.lianwenqi.app.data.entity.StyleProfile) = StyleDistillationProfileRevision(
            profile.id, profile.name, profile.sourceType, profile.sourceMeta, profile.analysisJson,
            profile.analysisVersion, profile.modelName, profile.createdAt, profile.updatedAt
        )
    }
}

@Serializable
data class StyleDistillationSkippedBatch(
    val index: Int,
    val charCount: Int,
    val reason: String
)

@Serializable
data class StyleDistillationSaveSnapshot(
    val analysis: StyleAnalysis,
    val completedBatches: Int,
    val completedChars: Int,
    val skippedBatches: List<StyleDistillationSkippedBatch> = emptyList(),
    val finalAnalysis: Boolean = false
)

@Serializable
data class StyleDistillationPendingSave(
    val name: String,
    val updateExisting: Boolean = false,
    val profileId: Long = 0,
    val snapshot: StyleDistillationSaveSnapshot,
    val operationId: String = "",
    val expectedProfile: StyleDistillationProfileRevision? = null
)

/** Durable receipt for the latest staged save; does not alter worker execution state. */
@Serializable
data class StyleDistillationSaveReceipt(
    val profileId: Long,
    val name: String,
    val completedBatches: Int,
    val completedChars: Int,
    val skippedBatches: List<StyleDistillationSkippedBatch> = emptyList(),
    val finalAnalysis: Boolean = false,
    val operationId: String = "",
    val profileRevision: StyleDistillationProfileRevision? = null,
    val snapshotKey: String = ""
)


@Serializable
data class StyleDistillationTask(
    val id: String,
    val generation: Long = 1,
    val status: StyleDistillationTaskStatus = StyleDistillationTaskStatus.QUEUED,
    val stage: StyleDistillationTaskStage = StyleDistillationTaskStage.BATCH,
    val modelId: Long,
    val modelName: String,
    val modelIdentifier: String,
    val profileName: String,
    val batchChars: Int = StyleDistillationPlanner.DEFAULT_BATCH_CHARS,
    val completedBatches: Int = 0,
    val totalBatches: Int,
    val completedChars: Int = 0,
    val totalChars: Int,
    val currentBatchChars: Int = 0,
    val accumulated: StyleAnalysis? = null,
    val finalAnalysis: StyleAnalysis? = null,
    val error: String? = null,
    val invalidFormat: Boolean = false,
    val savedProfileId: Long = 0,
    val lastSavedProfileId: Long = 0,
    val lastSavedProfileName: String = "",
    val lastSavedAnalysisJson: String = "",
    val lastSavedSourceMeta: String = "",
    val skippedBatches: List<StyleDistillationSkippedBatch> = emptyList(),
    val pendingSave: StyleDistillationPendingSave? = null,
    val saveReceipt: StyleDistillationSaveReceipt? = null,
    val saveError: String? = null,
    /** True only when this checkpoint's last model request failed (not a storage/scheduler failure). */
    val batchRequestFailed: Boolean? = null,
    val originalBatches: StyleDistillationBatchPrefix? = null
) {
    /** Existing completedBatches is the durable processing cursor; skipped batches also advance it. */
    val processedBatches: Int get() = completedBatches
    val successfulBatches: Int get() = (completedBatches - skippedBatches.size).coerceAtLeast(0)
    val processedChars: Int get() = completedChars + skippedBatches.sumOf { it.charCount }
    val canSaveCurrent: Boolean get() {
        val result = finalAnalysis ?: accumulated ?: return false
        return status !in setOf(StyleDistillationTaskStatus.SAVED, StyleDistillationTaskStatus.SAVING) &&
            successfulBatches > 0 && result.schemaVersion == STYLE_ANALYSIS_SCHEMA_VERSION &&
            StyleAnalysisCodec.validate(result) == null
    }
    val canSkipBatch: Boolean get() = status == StyleDistillationTaskStatus.FAILED &&
        stage == StyleDistillationTaskStage.BATCH && completedBatches < totalBatches &&
        batchRequestFailed != false
    val canRetrySmaller: Boolean get() = canSkipBatch && pendingSave == null && originalBatches == null &&
        minOf(batchChars, totalChars - processedChars) > StyleDistillationPlanner.RETRY_BATCH_CHARS
    val isActive: Boolean get() = status == StyleDistillationTaskStatus.QUEUED || status == StyleDistillationTaskStatus.RUNNING

    internal fun plan(samples: List<StyleSampleInput>) = StyleDistillationPlanner.plan(samples, batchChars, originalBatches)

    internal fun checkedPlan(samples: List<StyleSampleInput>): StyleDistillationPlan {
        val plan = plan(samples)
        require(plan.totalBatches == totalBatches && plan.totalChars == totalChars) {
            "蒸馏样本与检查点不一致，请放弃该任务后重新导入"
        }
        require(processedBatches in 0..totalBatches && (originalBatches == null ||
            originalBatches.count in 1..processedBatches)) { "蒸馏检查点批次无效" }
        val skipped = skippedBatches.mapTo(mutableSetOf()) { it.index }
        require(skipped.size == skippedBatches.size && skippedBatches.all {
            it.index in 1..processedBatches && plan.batches[it.index - 1].charCount == it.charCount
        }) { "蒸馏跳过批次无效" }
        require(completedChars == plan.batches.take(processedBatches).filterNot { it.index in skipped }
            .sumOf { it.charCount }) { "蒸馏检查点字符数无效" }
        val validResult = if (successfulBatches > 0) {
            accumulated != null && accumulated.schemaVersion == STYLE_ANALYSIS_SCHEMA_VERSION &&
                StyleAnalysisCodec.validate(accumulated) == null
        } else accumulated == null
        require(validResult) { "累计蒸馏结果已损坏，请重新蒸馏" }
        return plan
    }
}

data class StyleDistillationTaskState(
    val loading: Boolean = true,
    val task: StyleDistillationTask? = null,
    val samples: List<StyleSampleInput> = emptyList(),
    val error: String? = null,
    val recoveryFailed: Boolean = false
)

/** Storage is synchronous; the repository always calls it off the main thread. No API keys are stored. */
interface StyleDistillationTaskStore {
    fun read(): Pair<StyleDistillationTask, List<StyleSampleInput>>?
    fun create(task: StyleDistillationTask, samples: List<StyleSampleInput>)
    fun writeTask(task: StyleDistillationTask)
    fun removeSources(taskId: String)
    /** Remove the checkpoint only; source cleanup must not undo a successful discard. */
    fun clear(taskId: String)
    fun pruneSources(retainedTaskId: String?) {}
}

/** Kept under Context.noBackupFilesDir: temporary source text is excluded from system/app backups. */
class FileStyleDistillationTaskStore(private val directory: File) : StyleDistillationTaskStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val taskFile get() = File(directory, "task.json")

    override fun read(): Pair<StyleDistillationTask, List<StyleSampleInput>>? {
        if (!taskFile.exists()) return null
        val task = json.decodeFromString<StyleDistillationTask>(taskFile.readText(Charsets.UTF_8))
        val samples = if (task.status == StyleDistillationTaskStatus.SAVED) emptyList() else {
            json.decodeFromString<List<StyleSampleInput>>(sourceFile(task.id).readText(Charsets.UTF_8))
        }
        return task to samples
    }

    override fun create(task: StyleDistillationTask, samples: List<StyleSampleInput>) {
        val previous = if (taskFile.exists()) read()?.first?.id else null
        // Cleanup can fail, but must do so before committing the replacement checkpoint.
        if (previous != null && previous != task.id) removeSources(previous)
        atomicWrite(sourceFile(task.id), json.encodeToString(samples))
        try {
            writeTask(task)
        } catch (error: Exception) {
            runCatching { removeSources(task.id) }
            throw error
        }
    }

    override fun writeTask(task: StyleDistillationTask) = atomicWrite(taskFile, json.encodeToString(task))

    override fun removeSources(taskId: String) {
        val file = sourceFile(taskId)
        check(!file.exists() || file.delete()) { "无法清理后台蒸馏临时样本" }
    }

    override fun clear(taskId: String) {
        check(!taskFile.exists() || taskFile.delete()) { "无法清理后台蒸馏任务" }
    }

    override fun pruneSources(retainedTaskId: String?) {
        val retained = retainedTaskId?.let(::sourceFile)
        val sources = directory.listFiles().orEmpty().filter {
            it.name.matches(Regex("sources-[a-zA-Z0-9-]{1,80}[.]json([.]tmp)?")) && it != retained
        }
        sources.forEach { check(it.delete()) { "无法清理后台蒸馏遗留样本" } }
    }

    private fun sourceFile(id: String): File {
        require(id.matches(Regex("[a-zA-Z0-9-]{1,80}"))) { "后台蒸馏任务标识无效" }
        return File(directory, "sources-$id.json")
    }

    private fun atomicWrite(target: File, content: String) {
        check(directory.isDirectory || directory.mkdirs()) { "无法创建后台蒸馏任务目录" }
        val temporary = File(directory, target.name + ".tmp")
        try {
            FileOutputStream(temporary).use { output ->
                output.write(content.toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            try {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            temporary.delete()
        }
    }
}

/** One application-scoped repository serializes UI and Worker mutations; generation fences late responses. */
class StyleDistillationTaskRepository(
    private val store: StyleDistillationTaskStore,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(StyleDistillationTaskState())
    val state: StateFlow<StyleDistillationTaskState> = mutableState.asStateFlow()

    suspend fun initialize(retry: Boolean = false) = withContext(dispatcher) {
        mutex.withLock {
            if (!mutableState.value.loading && !(retry && mutableState.value.recoveryFailed)) return@withLock
            try {
                val saved = store.read()
                var task = saved?.first
                var warning: String? = null
                if (task?.isActive == true) {
                    // A new process cannot know whether an interrupted paid request reached the provider.
                    // Keep the committed checkpoint and require explicit continue before repeating that step.
                    val paused = task.copy(
                        generation = task.generation + 1, status = StyleDistillationTaskStatus.PAUSED,
                        currentBatchChars = 0,
                        error = "上次蒸馏被系统中断，成功批次已保留；继续时会重试未完成的步骤。"
                    )
                    if (runCatching { store.writeTask(paused) }.isFailure) {
                        warning = "后台蒸馏已停止，但暂停状态未能保存；请检查存储空间后继续。"
                    }
                    task = paused
                }
                val recovered = task
                if (recovered?.status == StyleDistillationTaskStatus.SAVED &&
                    runCatching { store.removeSources(recovered.id) }.isFailure) {
                    warning = "档案已保存，但临时样本尚未清理；下次启动会重试。"
                }
                if (runCatching { store.pruneSources(task?.id) }.isFailure) {
                    warning = "后台蒸馏遗留样本尚未清理；下次启动会重试。"
                }
                mutableState.value = StyleDistillationTaskState(loading = false, task = task,
                    samples = saved?.second.orEmpty(), error = warning)
            } catch (error: Exception) {
                mutableState.value = StyleDistillationTaskState(loading = false, recoveryFailed = true,
                    error = "读取后台蒸馏任务失败：${error.message ?: "未知错误"}")
            }
        }
    }

    suspend fun create(task: StyleDistillationTask, samples: List<StyleSampleInput>) = withContext(dispatcher) {
        mutex.withLock {
            check(!mutableState.value.loading) { "后台蒸馏任务正在读取，请稍候" }
            check(!mutableState.value.recoveryFailed) { "后台蒸馏任务读取失败，请重试读取或明确放弃后再创建" }
            check(mutableState.value.task == null || mutableState.value.task?.status == StyleDistillationTaskStatus.SAVED) {
                "已有蒸馏任务，请先查看、保存或放弃当前任务"
            }
            store.create(task, samples)
            mutableState.value = StyleDistillationTaskState(loading = false, task = task, samples = samples.toList())
        }
    }

    suspend fun change(
        id: String,
        generation: Long? = null,
        transform: (StyleDistillationTask) -> StyleDistillationTask
    ): StyleDistillationTask? = withContext(dispatcher) {
        mutex.withLock {
            val current = mutableState.value.task ?: return@withLock null
            if (current.id != id || generation != null && current.generation != generation) return@withLock null
            val changed = transform(current)
            require(changed.id == current.id) { "不能替换任务标识" }
            if (changed != current) store.writeTask(changed)
            mutableState.value = mutableState.value.copy(task = changed, error = null)
            changed
        }
    }

    /** Stop network work even if storage is full; the previous durable checkpoint remains recoverable. */
    suspend fun pause(id: String, generation: Long, message: String?): StyleDistillationTask? = withContext(dispatcher) {
        mutex.withLock {
            val current = mutableState.value.task ?: return@withLock null
            if (current.id != id || current.generation != generation || !current.isActive) return@withLock null
            val paused = current.copy(status = StyleDistillationTaskStatus.PAUSED, generation = current.generation + 1,
                currentBatchChars = 0, error = message)
            val storageError = runCatching { store.writeTask(paused) }.exceptionOrNull()
            mutableState.value = mutableState.value.copy(task = paused, error = storageError?.let {
                "后台蒸馏已停止，但暂停状态未能保存；磁盘恢复后可继续，成功批次仍以此前检查点为准。"
            })
            paused
        }
    }

    /** Commit a staged-save receipt while preserving any progress the Worker made during Room I/O. */
    suspend fun snapshotSaved(
        id: String,
        pending: StyleDistillationPendingSave,
        profile: com.lianwenqi.app.data.entity.StyleProfile,
        snapshotKey: String
    ): Boolean = withContext(dispatcher) {
        mutex.withLock {
            val current = mutableState.value.task ?: return@withLock false
            if (current.id != id || current.pendingSave?.operationId != pending.operationId) return@withLock false
            val snapshot = pending.snapshot
            val finish = snapshot.finalAnalysis && current.finalAnalysis == snapshot.analysis &&
                current.completedBatches == snapshot.completedBatches &&
                current.status in setOf(StyleDistillationTaskStatus.READY_TO_SAVE, StyleDistillationTaskStatus.SAVED)
            val receipt = StyleDistillationSaveReceipt(
                profileId = profile.id, name = profile.name,
                completedBatches = snapshot.completedBatches, completedChars = snapshot.completedChars,
                skippedBatches = snapshot.skippedBatches, finalAnalysis = snapshot.finalAnalysis,
                operationId = pending.operationId, profileRevision = StyleDistillationProfileRevision.from(profile),
                snapshotKey = snapshotKey
            )
            val changed = current.copy(
                status = if (finish) StyleDistillationTaskStatus.SAVED else current.status,
                savedProfileId = if (finish) profile.id else current.savedProfileId,
                profileName = profile.name,
                lastSavedProfileId = profile.id, lastSavedProfileName = profile.name,
                lastSavedAnalysisJson = profile.analysisJson, lastSavedSourceMeta = profile.sourceMeta,
                saveReceipt = receipt, pendingSave = null, saveError = null
            )
            try {
                store.writeTask(changed)
            } catch (_: Exception) {
                // The durable pending operation remains. Keep its receipt in memory for a storage-only retry.
                mutableState.value = mutableState.value.copy(task = changed.copy(
                    status = current.status, pendingSave = pending,
                    saveError = "档案已保存，但任务保存记录未能写入；请重试保存，无需再次蒸馏。"
                ))
                return@withLock false
            }
            mutableState.value = mutableState.value.copy(
                task = changed, samples = if (finish) emptyList() else mutableState.value.samples, error = null
            )
            if (finish && runCatching { store.removeSources(id) }.isFailure) {
                mutableState.value = mutableState.value.copy(error = "档案已保存，但临时样本尚未清理；下次启动会重试。")
            }
            true
        }
    }

    suspend fun saved(id: String, profileId: Long, name: String) = withContext(dispatcher) {
        mutex.withLock {
            val current = mutableState.value.task ?: return@withLock
            if (current.id != id) return@withLock
            val task = current.copy(status = StyleDistillationTaskStatus.SAVED, savedProfileId = profileId, profileName = name, error = null)
            try {
                store.writeTask(task)
            } catch (_: Exception) {
                // Room has already committed. Keep an in-memory receipt so retrying only writes
                // the checkpoint; the durable SAVING record is reconciled after a process restart.
                mutableState.value = mutableState.value.copy(
                    task = task.copy(status = StyleDistillationTaskStatus.READY_TO_SAVE,
                        error = "档案已保存，但后台任务状态未能写入；请重试确认保存，无需再次蒸馏。"),
                    error = null
                )
                return@withLock
            }
            mutableState.value = mutableState.value.copy(task = task, samples = emptyList(), error = null)
            val cleanupError = runCatching { store.removeSources(id) }.exceptionOrNull()
            if (cleanupError != null) {
                mutableState.value = mutableState.value.copy(error = "档案已保存，但临时样本尚未清理；下次启动会重试。")
            }
        }
    }

    suspend fun clear(id: String): Boolean = withContext(dispatcher) {
        mutex.withLock {
            if (mutableState.value.task?.id != id) return@withLock false
            store.clear(id)
            mutableState.value = StyleDistillationTaskState(loading = false)
            if (runCatching { store.removeSources(id) }.isFailure) {
                mutableState.value = mutableState.value.copy(error = "任务已放弃，但临时样本尚未清理；下次启动会重试。")
            }
            true
        }
    }

    suspend fun discardUnreadable() = withContext(dispatcher) {
        mutex.withLock {
            if (!mutableState.value.recoveryFailed) return@withLock
            store.clear("unreadable")
            mutableState.value = StyleDistillationTaskState(loading = false)
            if (runCatching { store.pruneSources(null) }.isFailure) {
                mutableState.value = mutableState.value.copy(error = "任务已放弃，但遗留样本尚未清理；下次启动会重试。")
            }
        }
    }

    fun reportError(message: String) {
        mutableState.update { it.copy(error = message) }
    }
}
