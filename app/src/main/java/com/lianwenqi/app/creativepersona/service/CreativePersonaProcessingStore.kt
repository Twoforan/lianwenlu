package com.lianwenqi.app.creativepersona.service

import androidx.room.withTransaction
import com.lianwenqi.app.creativepersona.data.*
import com.lianwenqi.app.data.AppDatabase
import kotlinx.coroutines.CancellationException

val PERSONA_RUNNING_STATES = setOf("ANALYZING_SCENES", "ANALYZING_WORK", "COMPOSING_PERSONA", "EXTRACTING_RULES", "VERIFYING")
const val PERSONA_WRITING_TASK_KEY = "writing-task:v1"
const val PERSONA_REBUILD_TASK_KEY = "analysis-rebuild:v1"
class PersonaRunSuperseded : CancellationException("创作人格任务已暂停、取消或被新任务取代")

/** Each write checks generation and a running state inside the same transaction as its mutation. */
interface CreativePersonaProcessingStore {
    suspend fun snapshot(id: Long): CreativePersonaDetails?
    suspend fun source(id: Long): String
    suspend fun assertCurrent(id: Long, generation: Long)
    suspend fun stage(id: Long, generation: Long, status: String, stage: String, progress: Int, error: String = "")
    suspend fun saveScene(id: Long, generation: Long, scene: CreativePersonaScene)
    suspend fun saveChapter(id: Long, generation: Long, chapter: CreativePersonaChapter)
    suspend fun checkpoint(id: Long, key: String): String?
    suspend fun saveCheckpoint(id: Long, generation: Long, key: String, text: String)
    suspend fun saveReport(
        id: Long, generation: Long, document: PersonaAnalysisDocument, expectedRawResult: String?,
        reportStamp: String? = null
    ): String
    suspend fun recordRoleFailure(id: Long, generation: Long, expectedRawResult: String, error: String, candidate: String? = null)
    suspend fun publish(
        id: Long, generation: Long, value: PersonaWritingPersona, modelName: String,
        expectedRawResult: String?, finalStatus: String = "COMPLETED", completionNote: String = ""
    )
}

class RoomCreativePersonaProcessingStore(
    private val db: AppDatabase,
    private val repository: CreativePersonaRepository
) : CreativePersonaProcessingStore {
    private val dao get() = db.creativePersonaDao()
    override suspend fun snapshot(id: Long) = repository.snapshot(id)
    override suspend fun source(id: Long) = repository.readSource(id)

    private suspend fun current(id: Long, generation: Long): CreativePersonaProfile {
        val profile = dao.getProfile(id)
        if (profile == null || profile.generation != generation || profile.status !in PERSONA_RUNNING_STATES ||
            profile.promptVersion != PERSONA_PROMPT_VERSION) throw PersonaRunSuperseded()
        return profile
    }
    override suspend fun assertCurrent(id: Long, generation: Long) { current(id, generation) }
    override suspend fun stage(id: Long, generation: Long, status: String, stage: String, progress: Int, error: String) {
        db.withTransaction {
            val profile = current(id, generation)
            dao.updateProfile(profile.copy(status = status, analysisStage = stage, progress = progress.coerceIn(0, 100),
                errorMessage = error, updatedAt = System.currentTimeMillis()))
        }
    }
    override suspend fun saveScene(id: Long, generation: Long, scene: CreativePersonaScene) {
        db.withTransaction {
            current(id, generation)
            val stored = requireNotNull(dao.getScene(scene.id))
            require(scene.profileId == id && stored.profileId == id && scene.chapterId == stored.chapterId &&
                scene.startOffset == stored.startOffset && scene.endOffset == stored.endOffset)
            dao.updateScene(scene)
        }
    }
    override suspend fun saveChapter(id: Long, generation: Long, chapter: CreativePersonaChapter) {
        db.withTransaction {
            current(id, generation)
            val stored = requireNotNull(dao.getChapter(chapter.id))
            require(chapter.profileId == id && stored.profileId == id && chapter.startOffset == stored.startOffset && chapter.endOffset == stored.endOffset)
            dao.updateChapter(chapter)
        }
    }
    override suspend fun checkpoint(id: Long, key: String): String? = db.withTransaction {
        if (key == PersonaAnalysisInputs.KEY) repository.readCheckpoint(id, key)
        else if (dao.getProfile(id)?.promptVersion != PERSONA_PROMPT_VERSION) null
        else repository.readCheckpoint(id, checkpointKey(key))
    }
    override suspend fun saveCheckpoint(id: Long, generation: Long, key: String, text: String) {
        db.withTransaction {
            current(id, generation)
            dao.upsertCheckpoint(CreativePersonaCheckpoint(id, checkpointKey(key), text))
        }
    }

    override suspend fun saveReport(
        id: Long, generation: Long, document: PersonaAnalysisDocument, expectedRawResult: String?, reportStamp: String?
    ): String = db.withTransaction {
        require(document.originalReport.isNotBlank()) { "没有可保存的分析报告" }
        val profile = current(id, generation)
        val previous = repository.readAnalysis(id)
        require(previous?.rawResultJson == expectedRawResult) { "报告已更新，请重新打开；当前报告与正文均已保留" }
        val oldDocument = PersonaDocuments.read(previous?.rawResultJson.orEmpty())
        require(document.revision > (oldDocument?.revision ?: 0)) { "报告版本已更新，请重试" }
        repository.archiveCurrent(id)
        val preserveActiveRole = document.coverage.usable * 2 < document.coverage.total &&
            CreativePersonaWritingPersona.currentText(previous?.rawResultJson.orEmpty()) != null
        val saved = document.copy(roleInvalidated = !preserveActiveRole, roleSourceRevision = oldDocument?.roleSourceRevision ?: 0,
            roleCandidate = null, roleCandidateIsDraft = false, roleError = if (preserveActiveRole) "新画像覆盖范围有限，继续使用旧正文；复核后可重新提炼" else "")
        val raw = PersonaDocuments.put(previous?.rawResultJson ?: "{}", saved)
        val analysis = previous?.copy(profileSummary = saved.report, rawResultJson = raw, resultVersion = PERSONA_PROMPT_VERSION)
            ?: CreativePersonaAnalysis(profileId = id, profileSummary = saved.report, dimensionsJson = "{}", motifsJson = "[]",
                contradictionsJson = "[]", emotionalTone = "", rawResultJson = raw, resultVersion = PERSONA_PROMPT_VERSION)
        if (previous == null) dao.insertAnalysis(analysis) else dao.updateAnalysis(analysis)
        if (reportStamp != null) dao.upsertCheckpoint(CreativePersonaCheckpoint(id, checkpointKey(PersonaAnalysisInputs.REPORT_STAMP_KEY), reportStamp))
        if (!preserveActiveRole) dao.upsertCheckpoint(CreativePersonaCheckpoint(id, PERSONA_WRITING_TASK_KEY, "compose-report"))
        else dao.deleteCheckpoint(id, PERSONA_WRITING_TASK_KEY)
        dao.deleteCheckpoint(id, PERSONA_REBUILD_TASK_KEY)
        dao.updateProfile(profile.copy(
            status = if (preserveActiveRole) "COMPLETED" else profile.status,
            analysisStage = if (preserveActiveRole) "局部画像已保存，继续使用旧正文；可复核后重新提炼" else "探索报告已保存，等待提炼最终创作人格",
            progress = if (preserveActiveRole) 100 else 96,
            updatedAt = System.currentTimeMillis()))
        raw
    }

    override suspend fun recordRoleFailure(id: Long, generation: Long, expectedRawResult: String, error: String, candidate: String?) {
        db.withTransaction {
            current(id, generation)
            val analysis = repository.readAnalysis(id) ?: return@withTransaction
            if (analysis.rawResultJson != expectedRawResult) return@withTransaction
            val document = PersonaDocuments.read(analysis.rawResultJson) ?: return@withTransaction
            val safeCandidate = candidate?.let(PersonaAnalysisInputs::safeNotes)?.takeIf(String::isNotBlank)
            val saved = document.copy(roleInvalidated = true, roleError = error,
                roleCandidate = safeCandidate, roleCandidateIsDraft = safeCandidate != null)
            dao.updateAnalysis(analysis.copy(rawResultJson = PersonaDocuments.put(analysis.rawResultJson, saved)))
        }
    }

    override suspend fun publish(
        id: Long, generation: Long, value: PersonaWritingPersona, modelName: String, expectedRawResult: String?,
        finalStatus: String, completionNote: String
    ) {
        require(value.text.isNotBlank() && value.editedText?.isBlank() != true && !value.draft) { "人格正文不能为空或为未完成草稿" }
        require(finalStatus == "COMPLETED") { "只有完整正文可以发布" }
        db.withTransaction {
            val profile = current(id, generation)
            val previous = repository.readAnalysis(id)
            if (previous?.rawResultJson != expectedRawResult) {
                val latest = previous?.let { PersonaDocuments.read(it.rawResultJson) }
                require(previous != null && latest != null) { "报告已更新，请重试；当前正文已保留" }
                val candidate = PersonaAnalysisInputs.safeNotes(value.text)
                require(candidate.isNotBlank()) { "新正文没有可用安全内容" }
                dao.updateAnalysis(previous.copy(rawResultJson = PersonaDocuments.put(previous.rawResultJson,
                    latest.copy(roleCandidate = candidate, roleCandidateIsDraft = false, roleError = "生成期间观点或人工稿已变化，新结果仅保留为候选，请比较后采用"))))
                dao.updateProfile(profile.copy(status = "COMPLETED", progress = 100,
                    analysisStage = "新正文已保存为候选，当前人工修订保持生效", errorMessage = "请比较候选与当前稿后决定是否采用",
                    updatedAt = System.currentTimeMillis()))
                dao.deleteCheckpoint(id, PERSONA_WRITING_TASK_KEY)
                return@withTransaction
            }
            val document = PersonaDocuments.read(previous?.rawResultJson.orEmpty())
            if (document != null) {
                require(document.compilationMaterial().isNotBlank()) { "当前没有已启用观点，无法发布最终创作人格" }
                require(value.sourceRevision == 0L || value.sourceRevision == document.revision) { "人格来源版本已更新" }
                require(value.enabledFingerprint.isBlank() || value.enabledFingerprint == document.enabledFingerprint()) { "已启用观点已更新" }
            }
            repository.archiveCurrent(id)
            val published = if (document == null) value else value.copy(sourceRevision = document.revision,
                enabledFingerprint = document.enabledFingerprint(), draft = false)
            var raw = CreativePersonaWritingPersona.put(previous?.rawResultJson ?: "{}", published)
            if (document != null) raw = PersonaDocuments.put(raw, document.copy(roleInvalidated = false,
                roleSourceRevision = document.revision, roleCandidate = null, roleCandidateIsDraft = false, roleError = ""))
            val analysis = previous?.copy(rawResultJson = raw, modelName = modelName, resultVersion = PERSONA_PROMPT_VERSION)
                ?: CreativePersonaAnalysis(profileId = id, profileSummary = CreativePersonaWritingPersona.text(published), dimensionsJson = "{}",
                    motifsJson = "[]", contradictionsJson = "[]", emotionalTone = "", rawResultJson = raw,
                    modelName = modelName, resultVersion = PERSONA_PROMPT_VERSION)
            if (previous == null) dao.insertAnalysis(analysis) else dao.updateAnalysis(analysis)
            // Publishing a role updates its pointer only. Analysis cards, legacy rows and the report survive.
            dao.updateProfile(profile.copy(status = finalStatus, analysisStage = completionNote.ifBlank { "创作人格已完成" }, progress = 100,
                errorMessage = "", updatedAt = System.currentTimeMillis()))
            dao.deleteCheckpoint(id, PERSONA_WRITING_TASK_KEY)
        }
    }
    private fun checkpointKey(key: String) = if (key == PERSONA_WRITING_TASK_KEY || key == PERSONA_REBUILD_TASK_KEY ||
        key == PersonaAnalysisInputs.KEY || key.contains(":refused-input")) key else "v$PERSONA_PROMPT_VERSION:$key"
}
