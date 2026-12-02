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

/** Small durable checkpoint. Source bodies are written once to a separate private file. */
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
    val savedProfileId: Long = 0
) {
    val isActive: Boolean get() = status == StyleDistillationTaskStatus.QUEUED || status == StyleDistillationTaskStatus.RUNNING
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
