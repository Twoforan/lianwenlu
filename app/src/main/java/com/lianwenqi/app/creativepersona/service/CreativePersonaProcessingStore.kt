package com.lianwenqi.app.creativepersona.service

import androidx.room.withTransaction
import com.lianwenqi.app.creativepersona.data.*
import com.lianwenqi.app.data.AppDatabase
import kotlinx.coroutines.CancellationException

val PERSONA_RUNNING_STATES = setOf("ANALYZING_SCENES", "ANALYZING_WORK", "COMPOSING_PERSONA", "EXTRACTING_RULES", "VERIFYING")
const val PERSONA_WRITING_TASK_KEY = "writing-task:v1"
class PersonaRunSuperseded : CancellationException("创作人格任务已暂停、取消或被新任务取代")

/** Persistence boundaries protect user data; they impose no literary schema on model prose. */
interface CreativePersonaProcessingStore {
    suspend fun snapshot(id: Long): CreativePersonaDetails?
    suspend fun source(id: Long): String
    suspend fun assertCurrent(id: Long, generation: Long)
    suspend fun stage(id: Long, generation: Long, status: String, stage: String, progress: Int, error: String = "")
    suspend fun saveScene(id: Long, generation: Long, scene: CreativePersonaScene)
    suspend fun saveChapter(id: Long, generation: Long, chapter: CreativePersonaChapter)
    suspend fun checkpoint(id: Long, key: String): String?
    suspend fun saveCheckpoint(id: Long, generation: Long, key: String, text: String)
    suspend fun publish(id: Long, generation: Long, value: PersonaWritingPersona, modelName: String, expectedRawResult: String?)
}

class RoomCreativePersonaProcessingStore(
    private val db: AppDatabase,
    private val repository: CreativePersonaRepository
) : CreativePersonaProcessingStore {
    private val dao get() = db.creativePersonaDao()
    override suspend fun snapshot(id: Long) = dao.getDetails(id)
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
            dao.updateProfile(profile.copy(status = status, analysisStage = stage, progress = progress,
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
        if (dao.getProfile(id)?.promptVersion != PERSONA_PROMPT_VERSION) null
        else dao.getCheckpoint(id, checkpointKey(key))?.contentJson
    }
    override suspend fun saveCheckpoint(id: Long, generation: Long, key: String, text: String) {
        db.withTransaction {
            current(id, generation)
            dao.upsertCheckpoint(CreativePersonaCheckpoint(id, checkpointKey(key), text))
        }
    }
    override suspend fun publish(id: Long, generation: Long, value: PersonaWritingPersona, modelName: String, expectedRawResult: String?) {
        require(value.text.isNotBlank() && value.editedText?.isBlank() != true) { "人格正文不能为空" }
        db.withTransaction {
            val profile = current(id, generation)
            require(dao.getAnalysis(id)?.rawResultJson == expectedRawResult) { "报告已更新，请重试；当前正文已保留" }
            repository.archiveCurrent(id)
            // Legacy rows are archived before replacement, never silently converted to new claims.
            dao.deleteEvidence(id)
            dao.deleteTraits(id)
            dao.deleteRules(id)
            dao.deleteCharacters(id)
            dao.deleteAnalysis(id)
            dao.insertAnalysis(CreativePersonaAnalysis(
                profileId = id, profileSummary = CreativePersonaWritingPersona.text(value), dimensionsJson = "{}",
                motifsJson = "[]", contradictionsJson = "[]", emotionalTone = "",
                rawResultJson = CreativePersonaWritingPersona.put("{}", value), modelName = modelName,
                resultVersion = PERSONA_PROMPT_VERSION
            ))
            dao.updateProfile(profile.copy(status = "COMPLETED", analysisStage = "创作人格已完成", progress = 100,
                errorMessage = "", updatedAt = System.currentTimeMillis()))
            dao.deleteCheckpoint(id, PERSONA_WRITING_TASK_KEY)
        }
    }
    private fun checkpointKey(key: String) = if (key == PERSONA_WRITING_TASK_KEY) key else "v$PERSONA_PROMPT_VERSION:$key"
}
