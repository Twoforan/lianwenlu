package com.lianwenqi.app.creativepersona.background

import androidx.room.withTransaction
import com.lianwenqi.app.creativepersona.data.CreativePersonaCheckpoint
import com.lianwenqi.app.creativepersona.data.CreativePersonaRepository
import com.lianwenqi.app.creativepersona.service.*
import com.lianwenqi.app.data.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface CreativePersonaScheduler {
    suspend fun enqueue(profileId: Long, generation: Long)
    suspend fun cancel(profileId: Long, generation: Long)
}

/** Commands fence stale workers before changing persistent input, reports or task state. */
class CreativePersonaTaskController(
    private val db: AppDatabase,
    private val repository: CreativePersonaRepository,
    private val scheduler: CreativePersonaScheduler,
    private val model: CreativePersonaModelService
) {
    private val commands = Mutex()
    private val dao get() = db.creativePersonaDao()

    suspend fun inputSettings(profileId: Long): PersonaAnalysisInputSettings =
        PersonaAnalysisInputs.decode(repository.readCheckpoint(profileId, PersonaAnalysisInputs.KEY))

    suspend fun inputPreview(profileId: Long, settings: PersonaAnalysisInputSettings? = null): List<PersonaAnalysisInputPreview> = withContext(Dispatchers.IO) {
        requireNotNull(dao.getProfile(profileId)) { "档案已被删除" }
        val selected = settings ?: inputSettings(profileId)
        val source = if (selected.mode == PersonaAnalysisInputMode.CONFIRMED_SUMMARY) "" else repository.readSource(profileId)
        dao.getScenes(profileId).map { PersonaAnalysisInputs.preview(it, source, selected) }
    }

    suspend fun inputPreview(profileId: Long, sceneId: Long, settings: PersonaAnalysisInputSettings? = null): PersonaAnalysisInputPreview = withContext(Dispatchers.IO) {
        val scene = requireNotNull(dao.getScene(sceneId)) { "场景已不存在" }
        require(scene.profileId == profileId) { "场景不属于当前档案" }
        val selected = settings ?: inputSettings(profileId)
        val source = if (selected.mode == PersonaAnalysisInputMode.CONFIRMED_SUMMARY) "" else repository.readSource(profileId)
        PersonaAnalysisInputs.preview(scene, source, selected)
    }

    suspend fun configureInput(profileId: Long, settings: PersonaAnalysisInputSettings) = commands.withLock {
        withContext(NonCancellable + Dispatchers.IO) {
            db.withTransaction {
                val profile = requireNotNull(dao.getProfile(profileId)) { "档案已被删除" }
                require(profile.status !in PERSONA_RUNNING_STATES) { "请先暂停任务，再修改外发素材" }
                val previous = inputSettings(profileId)
                if (settings == previous) return@withTransaction
                val scenes = dao.getScenes(profileId)
                val known = scenes.map { it.id }.toSet()
                require(settings.confirmedSummaries.keys.all { it in known } && settings.supplements.keys.all { it in known }) { "概要包含不属于此档案的场景" }
                val affected = scenes.filter { scene -> previous.mode != settings.mode ||
                    previous.confirmedSummaries[scene.id] != settings.confirmedSummaries[scene.id] ||
                    previous.supplements[scene.id] != settings.supplements[scene.id] }
                repository.archiveCurrent(profileId)
                // Keep unrelated successes and all fingerprinted checkpoints; changed dependencies miss naturally.
                affected.forEach { dao.updateScene(it.copy(status = "PENDING", summary = "", analysisJson = "", errorMessage = "")) }
                val affectedChapters = affected.map { it.chapterId }.toSet()
                dao.getChapters(profileId).filter { it.id in affectedChapters }
                    .forEach { dao.updateChapter(it.copy(status = "PENDING", summary = null)) }
                dao.upsertCheckpoint(CreativePersonaCheckpoint(profileId, PersonaAnalysisInputs.KEY, PersonaAnalysisInputs.encode(settings)))
                dao.deleteCheckpoint(profileId, PERSONA_WRITING_TASK_KEY)
                dao.deleteCheckpoint(profileId, "v$PERSONA_PROMPT_VERSION:${PersonaAnalysisInputs.REPORT_STAMP_KEY}")
                repository.readAnalysis(profileId)?.let { analysis ->
                    PersonaDocuments.read(analysis.rawResultJson)?.let { document ->
                        dao.updateAnalysis(analysis.copy(rawResultJson = PersonaDocuments.put(analysis.rawResultJson,
                            document.copy(revision = document.revision + 1, roleInvalidated = true,
                                roleCandidate = null, roleCandidateIsDraft = false, roleError = "外发素材已更新，请补做受影响场景并重新编译"))))
                    }
                }
                dao.updateProfile(profile.copy(generation = profile.generation + 1,
                    status = if (profile.status == "CREATED") "CREATED" else "PAUSED",
                    analysisStage = "分析输入已保存，可预览后继续", progress = profile.progress.coerceAtMost(65),
                    errorMessage = "", updatedAt = System.currentTimeMillis()))
            }
        }
    }

    suspend fun start(profileId: Long, sceneModelId: Long, workModelId: Long, reanalyze: Boolean = false, useAutomaticInput: Boolean = false) {
        model.checkModel(sceneModelId); model.checkModel(workModelId)
        commands.withLock { withContext(NonCancellable) { startLocked(profileId, sceneModelId, workModelId, reanalyze, useAutomaticInput = useAutomaticInput) } }
    }

    suspend fun rebuildAnalysis(profileId: Long) {
        val profile = requireNotNull(dao.getProfile(profileId)) { "档案已被删除" }
        rebuildAnalysis(profileId, requireNotNull(profile.analysisModelId) { "未选择汇总模型" })
    }

    suspend fun rebuildAnalysis(profileId: Long, workModelId: Long) {
        model.checkModel(workModelId)
        commands.withLock { withContext(NonCancellable) {
            val generation = db.withTransaction {
                val profile = requireNotNull(dao.getProfile(profileId)) { "档案已被删除" }
                require(profile.status !in PERSONA_RUNNING_STATES) { "请先暂停当前任务" }
                require(dao.getScenes(profileId).any { it.summary.isNotBlank() }) { "当前没有可重建的场景笔记，请先补充概要并分析" }
                repository.archiveCurrent(profileId)
                dao.getCheckpointKeys(profileId).filter { it.startsWith("v$PERSONA_PROMPT_VERSION:exploration") && !it.endsWith(":refused-input") }
                    .forEach { dao.deleteCheckpoint(profileId, it) }
                dao.deleteCheckpoint(profileId, PERSONA_WRITING_TASK_KEY)
                dao.upsertCheckpoint(CreativePersonaCheckpoint(profileId, PERSONA_REBUILD_TASK_KEY, "rebuild-safe-notes"))
                val next = profile.generation + 1
                dao.updateProfile(profile.copy(generation = next, analysisModelId = workModelId, status = "ANALYZING_WORK",
                    analysisStage = "已排队，从已有安全笔记重新探索画像", errorMessage = "", promptVersion = PERSONA_PROMPT_VERSION,
                    updatedAt = System.currentTimeMillis()))
                next
            }
            enqueue(profileId, generation)
        } }
    }

    suspend fun retryMissing(profileId: Long) {
        commands.withLock { withContext(NonCancellable) {
            val profile = requireNotNull(dao.getProfile(profileId)) { "档案已被删除" }
            val sceneModel = requireNotNull(profile.sceneAnalysisModelId) { "未选择场景模型" }
            val workModel = requireNotNull(profile.analysisModelId) { "未选择汇总模型" }
            model.checkModel(sceneModel); model.checkModel(workModel)
            require(dao.getScenes(profileId).any { it.status != "COMPLETED" }) { "当前没有待补做场景" }
            startLocked(profileId, sceneModel, workModel, reanalyze = false, allowCompleted = true)
        } }
    }

    private suspend fun startLocked(profileId: Long, sceneModelId: Long, workModelId: Long, reanalyze: Boolean, allowCompleted: Boolean = false, useAutomaticInput: Boolean = false) {
        val generation = db.withTransaction {
            val profile = dao.getProfile(profileId) ?: error("档案已被删除")
            require(profile.status !in PERSONA_RUNNING_STATES) { "分析正在进行，请先暂停" }
            require(profile.status != "COMPLETED" || reanalyze || allowCompleted) { "档案已分析完成，请明确选择重新分析或仅补做遗漏" }
            require(dao.getScenes(profileId).isNotEmpty()) { "作品没有可分析场景" }
            // Only a newly confirmed analysis can retire an older summary-only restriction.
            // Resume and recovery must keep the original disclosure boundary.
            val legacy = if (useAutomaticInput) inputSettings(profileId).takeIf { it.mode == PersonaAnalysisInputMode.CONFIRMED_SUMMARY } else null
            val sceneModelChanged = profile.sceneAnalysisModelId != null && profile.sceneAnalysisModelId != sceneModelId
            val promptChanged = profile.promptVersion != PERSONA_PROMPT_VERSION
            if (profile.generation > 0 || reanalyze || sceneModelChanged || promptChanged || repository.readAnalysis(profileId) != null) repository.archiveCurrent(profileId)
            if (reanalyze || sceneModelChanged || promptChanged || legacy != null) {
                val input = legacy?.let { PersonaAnalysisInputs.encode(it.copy(mode = PersonaAnalysisInputMode.AUTO_ABSTRACT)) }
                    ?: repository.readCheckpoint(profileId, PersonaAnalysisInputs.KEY)
                // Safety exclusions are durable across explicit restarts and model configuration changes.
                val rejected = dao.getCheckpointKeys(profileId).filter { it.contains(":refused-input") }
                    .mapNotNull { key -> repository.readCheckpoint(profileId, key)?.let { CreativePersonaCheckpoint(profileId, key, it) } }
                dao.resetProcessing(profileId); dao.clearCheckpoints(profileId)
                input?.let { dao.upsertCheckpoint(CreativePersonaCheckpoint(profileId, PersonaAnalysisInputs.KEY, it)) }
                rejected.forEach { dao.upsertCheckpoint(it) }
            }
            dao.deleteCheckpoint(profileId, PERSONA_WRITING_TASK_KEY)
            dao.deleteCheckpoint(profileId, PERSONA_REBUILD_TASK_KEY)
            val next = profile.generation + 1
            dao.updateProfile(profile.copy(sceneAnalysisModelId = sceneModelId, analysisModelId = workModelId,
                generation = next, status = "ANALYZING_SCENES", analysisStage = "已排队，等待开始分析",
                progress = if (reanalyze || legacy != null) 0 else profile.progress.coerceAtMost(99), errorMessage = "",
                promptVersion = PERSONA_PROMPT_VERSION, updatedAt = System.currentTimeMillis()))
            next
        }
        enqueue(profileId, generation)
    }

    private suspend fun enqueue(profileId: Long, generation: Long) {
        try { scheduler.enqueue(profileId, generation) }
        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (error: Exception) {
            db.withTransaction {
                val current = dao.getProfile(profileId)
                if (current?.generation == generation && current.status in PERSONA_RUNNING_STATES)
                    dao.updateProfile(current.copy(status = "FAILED", errorMessage = "后台任务无法入队，请重试", updatedAt = System.currentTimeMillis()))
            }
            throw error
        }
    }

    suspend fun composePersona(profileId: Long, workModelId: Long, forceRetry: Boolean = true) {
        model.checkModel(workModelId)
        commands.withLock { withContext(NonCancellable) { composeLocked(profileId, workModelId, forceRetry) } }
    }

    private suspend fun composeLocked(profileId: Long, workModelId: Long, forceRetry: Boolean) {
        val generation = db.withTransaction {
            val profile = requireNotNull(dao.getProfile(profileId)) { "档案已被删除" }
            require(profile.status !in PERSONA_RUNNING_STATES) { "任务正在进行，请先暂停" }
            val continuing = dao.getCheckpoint(profileId, PERSONA_WRITING_TASK_KEY) != null
            val report = requireNotNull(repository.readAnalysis(profileId)) { "请先完成作品分析" }
            require(profile.status == "COMPLETED" || continuing || PersonaDocuments.read(report.rawResultJson) != null) {
                "请先继续或完成当前作品分析，再提炼人格"
            }
            repository.archiveCurrent(profileId)
            val writingKey = "v$PERSONA_PROMPT_VERSION:writing:v${CreativePersonaWritingPersona.VERSION}"
            val outcomeStatus = personaCheckpointOutcomeStatus(dao.getCheckpoint(profileId, "$writingKey:outcome")?.contentJson)
            val discardIncomplete = !continuing || (forceRetry && outcomeStatus != "COMPLETED")
            if (discardIncomplete) {
                dao.deleteCheckpoint(profileId, writingKey)
                dao.deleteCheckpoint(profileId, "$writingKey:outcome")
            }
            val next = profile.generation + 1
            dao.upsertCheckpoint(CreativePersonaCheckpoint(profileId, PERSONA_WRITING_TASK_KEY, "compose-existing"))
            dao.updateProfile(profile.copy(analysisModelId = workModelId, generation = next, status = "COMPOSING_PERSONA",
                analysisStage = "创作人格提炼：已排队", progress = 99, errorMessage = "", promptVersion = PERSONA_PROMPT_VERSION,
                updatedAt = System.currentTimeMillis()))
            next
        }
        enqueue(profileId, generation)
    }

    suspend fun resume(profileId: Long) {
        val profile = dao.getProfile(profileId) ?: error("档案已被删除")
        if (dao.getCheckpoint(profileId, PERSONA_WRITING_TASK_KEY) != null)
            composePersona(profileId, profile.analysisModelId ?: error("未选择人格提炼模型"), forceRetry = false)
        else if (dao.getCheckpoint(profileId, PERSONA_REBUILD_TASK_KEY) != null) {
            model.checkModel(profile.analysisModelId ?: error("未选择汇总模型"))
            commands.withLock { withContext(NonCancellable) {
                val generation = db.withTransaction {
                    val current = requireNotNull(dao.getProfile(profileId)) { "档案已被删除" }
                    require(current.status !in PERSONA_RUNNING_STATES) { "任务正在进行" }
                    val next = current.generation + 1
                    dao.updateProfile(current.copy(generation = next, status = "ANALYZING_WORK", errorMessage = "",
                        promptVersion = PERSONA_PROMPT_VERSION, analysisStage = "继续从已有安全笔记探索画像"))
                    next
                }
                enqueue(profileId, generation)
            } }
        } else start(profileId, profile.sceneAnalysisModelId ?: error("未选择场景模型"), profile.analysisModelId ?: error("未选择综合模型"))
    }

    suspend fun pause(profileId: Long) = commands.withLock { withContext(NonCancellable) { stopLocked(profileId, "PAUSED", "已暂停，可继续分析") } }
    suspend fun cancel(profileId: Long) = commands.withLock { withContext(NonCancellable) { stopLocked(profileId, "CANCELLED", "分析已取消，已保留成功结果") } }
    suspend fun delete(profileId: Long) = commands.withLock {
        withContext(NonCancellable) {
            val oldGeneration = fenceLocked(profileId, "CANCELLED", "正在删除档案")
            try { if (oldGeneration != null) scheduler.cancel(profileId, oldGeneration) }
            catch (_: Exception) { /* The persisted fence already blocks late results. */ }
            finally { repository.deleteProfile(profileId) }
        }
    }
    private suspend fun stopLocked(profileId: Long, status: String, stage: String) {
        val oldGeneration = fenceLocked(profileId, status, stage)
        if (oldGeneration != null) scheduler.cancel(profileId, oldGeneration)
    }
    private suspend fun fenceLocked(profileId: Long, status: String, stage: String): Long? = db.withTransaction {
        val profile = dao.getProfile(profileId) ?: return@withTransaction null
        if (profile.status == "COMPLETED" || profile.status == "CREATED") return@withTransaction null
        val writingOnly = dao.getCheckpoint(profileId, PERSONA_WRITING_TASK_KEY) != null
        dao.updateProfile(profile.copy(status = status, analysisStage = if (writingOnly) "创作人格提炼：$stage" else stage,
            generation = profile.generation + 1, updatedAt = System.currentTimeMillis()))
        profile.generation
    }

    /** KEEP prevents duplicate execution; paused configuration/rate/network tasks never auto-enqueue. */
    suspend fun recover() = commands.withLock {
        dao.getProfiles().filter { it.status in PERSONA_RUNNING_STATES }.forEach { profile ->
            try {
                if (profile.promptVersion != PERSONA_PROMPT_VERSION) {
                    db.withTransaction {
                        val current = dao.getProfile(profile.id)
                        if (current?.generation == profile.generation && current.status in PERSONA_RUNNING_STATES && current.promptVersion != PERSONA_PROMPT_VERSION) {
                            val writingOnly = dao.getCheckpoint(profile.id, PERSONA_WRITING_TASK_KEY) != null
                            dao.updateProfile(current.copy(status = "FAILED", analysisStage = if (writingOnly)
                                "创作人格提炼：处理方式已更新，请手动继续" else "处理方式已更新，请手动继续分析",
                                errorMessage = "处理方式已更新，请先确认安全输入；手动继续可能产生模型费用，旧报告仍保留",
                                updatedAt = System.currentTimeMillis()))
                        }
                    }
                    return@forEach
                }
                scheduler.enqueue(profile.id, profile.generation)
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) {
                db.withTransaction {
                    val current = dao.getProfile(profile.id)
                    if (current?.generation == profile.generation && current.status in PERSONA_RUNNING_STATES)
                        dao.updateProfile(current.copy(status = "FAILED", errorMessage = "后台任务恢复失败，请手动重试", updatedAt = System.currentTimeMillis()))
                }
            }
        }
    }
}
