package com.lianwenqi.app.creativepersona.background

import androidx.room.withTransaction
import com.lianwenqi.app.creativepersona.data.CreativePersonaRepository
import com.lianwenqi.app.creativepersona.service.CreativePersonaModelService
import com.lianwenqi.app.creativepersona.service.PERSONA_PROMPT_VERSION
import com.lianwenqi.app.creativepersona.service.PERSONA_RUNNING_STATES
import com.lianwenqi.app.data.AppDatabase
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface CreativePersonaScheduler {
    suspend fun enqueue(profileId: Long, generation: Long)
    suspend fun cancel(profileId: Long, generation: Long)
}

/** All user commands fence stale workers before changing/deleting any persistent data. */
class CreativePersonaTaskController(
    private val db: AppDatabase,
    private val repository: CreativePersonaRepository,
    private val scheduler: CreativePersonaScheduler,
    private val model: CreativePersonaModelService
) {
    private val commands = Mutex()
    private val dao get() = db.creativePersonaDao()

    suspend fun start(profileId: Long, sceneModelId: Long, workModelId: Long, reanalyze: Boolean = false) {
        model.checkModel(sceneModelId)
        model.checkModel(workModelId)
        commands.withLock { withContext(NonCancellable) { startLocked(profileId, sceneModelId, workModelId, reanalyze) } }
    }

    private suspend fun startLocked(profileId: Long, sceneModelId: Long, workModelId: Long, reanalyze: Boolean) {
        val generation = db.withTransaction {
            val profile = dao.getProfile(profileId) ?: error("档案已被删除")
            require(profile.status !in PERSONA_RUNNING_STATES) { "分析正在进行，请先暂停" }
            require(profile.status != "COMPLETED" || reanalyze) { "档案已分析完成，重新分析需明确选择" }
            require(dao.getScenes(profileId).isNotEmpty()) { "作品没有可分析场景" }
            val sceneModelChanged = profile.sceneAnalysisModelId != null && profile.sceneAnalysisModelId != sceneModelId
            val promptChanged = profile.promptVersion != PERSONA_PROMPT_VERSION
            if (profile.generation > 0 || reanalyze || sceneModelChanged || promptChanged || dao.getAnalysis(profileId) != null) {
                repository.archiveCurrent(profileId)
            }
            if (reanalyze || sceneModelChanged || promptChanged) {
                dao.resetProcessing(profileId)
                dao.clearCheckpoints(profileId)
            }
            // Derived notes carry model fingerprints, so changing only the work model does not
            // discard successful source fragments from an unfinished scene.
            dao.deleteCheckpoint(profileId, com.lianwenqi.app.creativepersona.service.PERSONA_WRITING_TASK_KEY)
            val next = profile.generation + 1
            dao.updateProfile(profile.copy(sceneAnalysisModelId = sceneModelId, analysisModelId = workModelId,
                generation = next, status = "ANALYZING_SCENES", analysisStage = "已排队，等待开始分析",
                progress = if (reanalyze) 0 else profile.progress.coerceAtMost(99), errorMessage = "",
                promptVersion = PERSONA_PROMPT_VERSION, updatedAt = System.currentTimeMillis()))
            next
        }
        enqueue(profileId, generation)
    }

    private suspend fun enqueue(profileId: Long, generation: Long) {
        try {
            scheduler.enqueue(profileId, generation)
        } catch (error: Exception) {
            db.withTransaction {
                val current = dao.getProfile(profileId)
                if (current?.generation == generation && current.status in PERSONA_RUNNING_STATES) {
                    dao.updateProfile(current.copy(status = "FAILED", errorMessage = "后台任务无法入队，请重试",
                        updatedAt = System.currentTimeMillis()))
                }
            }
            throw error
        }
    }

    suspend fun composePersona(profileId: Long, workModelId: Long) {
        model.checkModel(workModelId)
        commands.withLock { withContext(NonCancellable) { composeLocked(profileId, workModelId) } }
    }

    private suspend fun composeLocked(profileId: Long, workModelId: Long) {
        val generation = db.withTransaction {
            val profile = requireNotNull(dao.getProfile(profileId)) { "档案已被删除" }
            require(profile.status !in PERSONA_RUNNING_STATES) { "任务正在进行，请先暂停" }
            val continuing = dao.getCheckpoint(profileId, com.lianwenqi.app.creativepersona.service.PERSONA_WRITING_TASK_KEY) != null
            require(profile.status == "COMPLETED" || continuing) { "请先继续或完成当前作品分析，再提炼人格" }
            requireNotNull(dao.getAnalysis(profileId)) { "请先完成作品分析" }
            repository.archiveCurrent(profileId)
            if (!continuing) {
                dao.deleteCheckpoint(profileId, "v$PERSONA_PROMPT_VERSION:writing:v${com.lianwenqi.app.creativepersona.service.CreativePersonaWritingPersona.VERSION}")
            }
            val next = profile.generation + 1
            dao.upsertCheckpoint(com.lianwenqi.app.creativepersona.data.CreativePersonaCheckpoint(
                profileId, com.lianwenqi.app.creativepersona.service.PERSONA_WRITING_TASK_KEY, "compose-existing"))
            dao.updateProfile(profile.copy(analysisModelId = workModelId, generation = next, status = "COMPOSING_PERSONA",
                analysisStage = "创作人格提炼：已排队", progress = 99, errorMessage = "", promptVersion = PERSONA_PROMPT_VERSION,
                updatedAt = System.currentTimeMillis()))
            next
        }
        enqueue(profileId, generation)
    }

    suspend fun resume(profileId: Long) {
        val profile = dao.getProfile(profileId) ?: error("档案已被删除")
        if (dao.getCheckpoint(profileId, com.lianwenqi.app.creativepersona.service.PERSONA_WRITING_TASK_KEY) != null) {
            composePersona(profileId, profile.analysisModelId ?: error("未选择人格提炼模型"))
        } else start(profileId, profile.sceneAnalysisModelId ?: error("未选择场景模型"),
            profile.analysisModelId ?: error("未选择综合模型"))
    }

    suspend fun pause(profileId: Long) = commands.withLock {
        withContext(NonCancellable) { stopLocked(profileId, "PAUSED", "已暂停，可继续分析") }
    }
    suspend fun cancel(profileId: Long) = commands.withLock {
        withContext(NonCancellable) { stopLocked(profileId, "CANCELLED", "分析已取消，已保留成功结果") }
    }
    suspend fun delete(profileId: Long) = commands.withLock {
        withContext(NonCancellable) {
            val oldGeneration = fenceLocked(profileId, "CANCELLED", "正在删除档案")
            try {
                if (oldGeneration != null) scheduler.cancel(profileId, oldGeneration)
            } catch (_: Exception) {
                // The persisted fence already prevents late workers from writing.
            } finally {
                repository.deleteProfile(profileId)
            }
        }
    }

    private suspend fun stopLocked(profileId: Long, status: String, stage: String) {
        val oldGeneration = fenceLocked(profileId, status, stage)
        if (oldGeneration != null) scheduler.cancel(profileId, oldGeneration)
    }

    private suspend fun fenceLocked(profileId: Long, status: String, stage: String): Long? = db.withTransaction {
        val profile = dao.getProfile(profileId) ?: return@withTransaction null
        if (profile.status == "COMPLETED" || profile.status == "CREATED") return@withTransaction null
        val writingOnly = dao.getCheckpoint(profileId, com.lianwenqi.app.creativepersona.service.PERSONA_WRITING_TASK_KEY) != null
        dao.updateProfile(profile.copy(status = status, analysisStage = if (writingOnly) "创作人格提炼：$stage" else stage,
            generation = profile.generation + 1, updatedAt = System.currentTimeMillis()))
        profile.generation
    }

    /** WorkManager KEEP prevents duplicate execution; one bad enqueue must not abort startup recovery. */
    suspend fun recover() = commands.withLock {
        dao.getProfiles().filter { it.status in PERSONA_RUNNING_STATES }.forEach { profile ->
            try {
                if (profile.promptVersion != PERSONA_PROMPT_VERSION) {
                    db.withTransaction {
                        val current = dao.getProfile(profile.id)
                        if (current?.generation == profile.generation && current.status in PERSONA_RUNNING_STATES &&
                            current.promptVersion != PERSONA_PROMPT_VERSION) {
                            val writingOnly = dao.getCheckpoint(profile.id, com.lianwenqi.app.creativepersona.service.PERSONA_WRITING_TASK_KEY) != null
                            dao.updateProfile(current.copy(status = "FAILED",
                                analysisStage = if (writingOnly) "创作人格提炼：处理方式已更新，请手动继续" else "处理方式已更新，请手动继续分析",
                                errorMessage = if (writingOnly) "继续时将按新方式重新提炼人格，可能产生模型调用费用；旧报告仍保留"
                                    else "处理方式已更新；手动继续会重新整理作品素材，可能产生模型调用费用，旧报告仍保留",
                                updatedAt = System.currentTimeMillis()))
                        }
                    }
                    return@forEach
                }
                scheduler.enqueue(profile.id, profile.generation)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                db.withTransaction {
                    val current = dao.getProfile(profile.id)
                    if (current?.generation == profile.generation && current.status in PERSONA_RUNNING_STATES) {
                        dao.updateProfile(current.copy(status = "FAILED",
                            errorMessage = "后台任务恢复失败，请重试（${error.message?.take(120).orEmpty()}）",
                            updatedAt = System.currentTimeMillis()))
                    }
                }
            }
        }
    }
}
