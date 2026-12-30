package com.lianwenqi.app.creativepersona.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Low-level methods intentionally compose inside AppDatabase.withTransaction. Publishing a report
 * must check profile.generation AND running status in that same transaction before replacing rows.
 * Inserts abort on conflicts; replacing a profile/chapter would otherwise cascade-delete evidence.
 */
@Dao
interface CreativePersonaDao {
    @Query("SELECT * FROM creative_persona_profile ORDER BY updatedAt DESC, id DESC")
    fun observeProfiles(): Flow<List<CreativePersonaProfile>>

    /** Only profile identity and published persona prose are needed by model settings. */
    @Query("""SELECT p.id, p.name, a.id AS analysisId, CASE WHEN a.id IS NOT NULL AND instr(a.rawResultJson, '"writing_persona"') > 0 AND replace(replace(a.rawResultJson, ' ', ''), char(10), '') NOT LIKE '%"roleInvalidated":true%' AND replace(replace(a.rawResultJson, ' ', ''), char(10), '') NOT LIKE '%"draft":true%' THEN 1 ELSE 0 END AS hasCurrentPersona FROM creative_persona_profile p LEFT JOIN creative_persona_analysis a ON a.profileId = p.id ORDER BY p.updatedAt DESC, p.id DESC""")
    fun observePromptProfiles(): Flow<List<CreativePersonaPromptSource>>

    @Query("""SELECT p.id, p.name, a.id AS analysisId, CASE WHEN a.id IS NOT NULL AND instr(a.rawResultJson, '"writing_persona"') > 0 AND replace(replace(a.rawResultJson, ' ', ''), char(10), '') NOT LIKE '%"roleInvalidated":true%' AND replace(replace(a.rawResultJson, ' ', ''), char(10), '') NOT LIKE '%"draft":true%' THEN 1 ELSE 0 END AS hasCurrentPersona FROM creative_persona_profile p LEFT JOIN creative_persona_analysis a ON a.profileId = p.id WHERE p.id = :id""")
    suspend fun getPromptProfile(id: Long): CreativePersonaPromptSource?

    @Query("SELECT * FROM creative_persona_profile WHERE id = :id")
    fun observeProfile(id: Long): Flow<CreativePersonaProfile?>

    @Transaction
    @Query("SELECT * FROM creative_persona_profile WHERE id = :id")
    fun observeDetails(id: Long): Flow<CreativePersonaDetails?>

    @Transaction
    @Query("SELECT * FROM creative_persona_profile WHERE id = :id")
    suspend fun getDetails(id: Long): CreativePersonaDetails?

    @Transaction
    @Query("SELECT * FROM creative_persona_profile WHERE id = :id")
    fun observeDetailsSnapshot(id: Long): Flow<CreativePersonaDetailsSnapshot?>

    @Transaction
    @Query("SELECT * FROM creative_persona_profile WHERE id = :id")
    suspend fun getDetailsSnapshot(id: Long): CreativePersonaDetailsSnapshot?

    @Query("SELECT id, profileId, '' AS profileSummary, '' AS dimensionsJson, '' AS motifsJson, '' AS contradictionsJson, '' AS emotionalTone, '' AS limitationsJson, '' AS uncertaintiesJson, confidence, '' AS rawResultJson, modelName, resultVersion, createdAt FROM creative_persona_analysis WHERE profileId = :profileId LIMIT 1")
    suspend fun getAnalysisMetadata(profileId: Long): CreativePersonaAnalysis?

    @Query("SELECT * FROM creative_persona_profile ORDER BY updatedAt DESC, id DESC")
    suspend fun getProfiles(): List<CreativePersonaProfile>

    @Query("SELECT * FROM creative_persona_profile WHERE id = :id")
    suspend fun getProfile(id: Long): CreativePersonaProfile?

    @Insert suspend fun insertProfile(profile: CreativePersonaProfile): Long
    @Update suspend fun updateProfile(profile: CreativePersonaProfile)
    @Query("DELETE FROM creative_persona_profile WHERE id = :id")
    suspend fun deleteProfile(id: Long)

    @Query("UPDATE creative_persona_profile SET name = :name, updatedAt = :updatedAt WHERE id = :id")
    suspend fun renameProfile(id: Long, name: String, updatedAt: Long)

    @Query("SELECT * FROM creative_persona_chapter WHERE profileId = :profileId ORDER BY chapterIndex, id")
    suspend fun getChapters(profileId: Long): List<CreativePersonaChapter>
    @Query("SELECT * FROM creative_persona_chapter WHERE id = :id")
    suspend fun getChapter(id: Long): CreativePersonaChapter?
    @Insert suspend fun insertChapter(chapter: CreativePersonaChapter): Long
    @Insert suspend fun insertChapters(chapters: List<CreativePersonaChapter>): List<Long>
    @Update suspend fun updateChapter(chapter: CreativePersonaChapter)
    @Query("DELETE FROM creative_persona_chapter WHERE id = :id")
    suspend fun deleteChapter(id: Long)
    @Query("DELETE FROM creative_persona_chapter WHERE profileId = :profileId")
    suspend fun deleteChapters(profileId: Long)

    @Query("SELECT * FROM creative_persona_scene WHERE profileId = :profileId ORDER BY sceneIndex, id")
    suspend fun getScenes(profileId: Long): List<CreativePersonaScene>
    @Query("SELECT * FROM creative_persona_scene WHERE id = :id")
    suspend fun getScene(id: Long): CreativePersonaScene?
    @Insert suspend fun insertScene(scene: CreativePersonaScene): Long
    @Insert suspend fun insertScenes(scenes: List<CreativePersonaScene>): List<Long>
    @Update suspend fun updateScene(scene: CreativePersonaScene)
    @Query("DELETE FROM creative_persona_scene WHERE id = :id")
    suspend fun deleteScene(id: Long)
    @Query("DELETE FROM creative_persona_scene WHERE profileId = :profileId")
    suspend fun deleteScenes(profileId: Long)

    @Query("SELECT * FROM creative_persona_analysis WHERE profileId = :profileId LIMIT 1")
    suspend fun getAnalysis(profileId: Long): CreativePersonaAnalysis?
    @Query("SELECT resultVersion FROM creative_persona_analysis WHERE profileId = :profileId LIMIT 1")
    suspend fun getAnalysisResultVersion(profileId: Long): Int?
    @Insert suspend fun insertAnalysis(analysis: CreativePersonaAnalysis): Long
    @Update suspend fun updateAnalysis(analysis: CreativePersonaAnalysis)
    @Query("DELETE FROM creative_persona_analysis WHERE profileId = :profileId")
    suspend fun deleteAnalysis(profileId: Long)

    @Query("SELECT * FROM creative_persona_trait WHERE profileId = :profileId ORDER BY id")
    suspend fun getTraits(profileId: Long): List<CreativePersonaTrait>
    @Query("SELECT * FROM creative_persona_trait WHERE id = :id")
    suspend fun getTrait(id: Long): CreativePersonaTrait?
    @Insert suspend fun insertTrait(trait: CreativePersonaTrait): Long
    @Insert suspend fun insertTraits(traits: List<CreativePersonaTrait>): List<Long>
    @Update suspend fun updateTrait(trait: CreativePersonaTrait)
    @Query("DELETE FROM creative_persona_trait WHERE id = :id")
    suspend fun deleteTrait(id: Long)
    @Query("DELETE FROM creative_persona_trait WHERE profileId = :profileId")
    suspend fun deleteTraits(profileId: Long)

    @Query("SELECT * FROM creative_persona_rule WHERE profileId = :profileId ORDER BY id")
    suspend fun getRules(profileId: Long): List<CreativePersonaRule>
    @Query("SELECT * FROM creative_persona_rule WHERE id = :id")
    suspend fun getRule(id: Long): CreativePersonaRule?
    @Insert suspend fun insertRule(rule: CreativePersonaRule): Long
    @Insert suspend fun insertRules(rules: List<CreativePersonaRule>): List<Long>
    @Update suspend fun updateRule(rule: CreativePersonaRule)
    @Query("DELETE FROM creative_persona_rule WHERE id = :id")
    suspend fun deleteRule(id: Long)
    @Query("DELETE FROM creative_persona_rule WHERE profileId = :profileId")
    suspend fun deleteRules(profileId: Long)

    @Query("SELECT * FROM creative_persona_evidence WHERE profileId = :profileId ORDER BY startOffset, id")
    suspend fun getEvidence(profileId: Long): List<CreativePersonaEvidence>
    @Query("SELECT * FROM creative_persona_evidence WHERE id = :id")
    suspend fun getEvidenceById(id: Long): CreativePersonaEvidence?
    @Insert suspend fun insertEvidence(evidence: CreativePersonaEvidence): Long
    @Insert suspend fun insertEvidence(evidence: List<CreativePersonaEvidence>): List<Long>
    @Update suspend fun updateEvidence(evidence: CreativePersonaEvidence)
    @Query("DELETE FROM creative_persona_evidence WHERE id = :id")
    suspend fun deleteEvidenceById(id: Long)
    @Query("DELETE FROM creative_persona_evidence WHERE profileId = :profileId")
    suspend fun deleteEvidence(profileId: Long)

    @Query("SELECT * FROM creative_persona_character WHERE profileId = :profileId ORDER BY id")
    suspend fun getCharacters(profileId: Long): List<CreativePersonaCharacter>
    @Query("SELECT * FROM creative_persona_character WHERE id = :id")
    suspend fun getCharacter(id: Long): CreativePersonaCharacter?
    @Insert suspend fun insertCharacter(character: CreativePersonaCharacter): Long
    @Insert suspend fun insertCharacters(characters: List<CreativePersonaCharacter>): List<Long>
    @Update suspend fun updateCharacter(character: CreativePersonaCharacter)
    @Query("DELETE FROM creative_persona_character WHERE id = :id")
    suspend fun deleteCharacter(id: Long)
    @Query("DELETE FROM creative_persona_character WHERE profileId = :profileId")
    suspend fun deleteCharacters(profileId: Long)

    /** Payloads can be very large; lists and relations must only read metadata. */
    @Query("SELECT id, profileId, version, '' AS payloadJson, createdAt FROM creative_persona_history WHERE profileId = :profileId ORDER BY createdAt DESC, id DESC")
    fun observeHistory(profileId: Long): Flow<List<CreativePersonaHistory>>
    @Query("SELECT id, profileId, version, '' AS payloadJson, createdAt FROM creative_persona_history WHERE profileId = :profileId ORDER BY createdAt DESC, id DESC")
    suspend fun getHistoryForProfile(profileId: Long): List<CreativePersonaHistory>
    @Query("SELECT id, profileId, version, '' AS payloadJson, createdAt FROM creative_persona_history WHERE id = :id")
    suspend fun getHistoryMetadata(id: Long): CreativePersonaHistory?

    @Query("SELECT * FROM creative_persona_checkpoint WHERE profileId = :profileId AND `key` = :key")
    suspend fun getCheckpoint(profileId: Long, key: String): CreativePersonaCheckpoint?
    @Query("SELECT `key` FROM creative_persona_checkpoint WHERE profileId = :profileId ORDER BY `key`")
    suspend fun getCheckpointKeys(profileId: Long): List<String>

    @Query("SELECT * FROM creative_persona_checkpoint WHERE profileId = :profileId ORDER BY `key`")
    suspend fun getCheckpoints(profileId: Long): List<CreativePersonaCheckpoint>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCheckpoint(checkpoint: CreativePersonaCheckpoint)
    @Query("DELETE FROM creative_persona_checkpoint WHERE profileId = :profileId")
    suspend fun clearCheckpoints(profileId: Long)
    @Query("DELETE FROM creative_persona_checkpoint WHERE profileId = :profileId AND `key` = :key")
    suspend fun deleteCheckpoint(profileId: Long, key: String)

    @Query("UPDATE creative_persona_chapter SET summary = NULL, status = 'PENDING' WHERE profileId = :profileId")
    suspend fun resetChapterProcessing(profileId: Long)

    @Query("""
        UPDATE creative_persona_scene SET summary = '', charactersJson = '[]', eventsJson = '[]',
            conflictsJson = '[]', emotionsJson = '[]', relationshipsJson = '[]',
            isTurningPoint = 0, status = 'PENDING', analysisJson = '', errorMessage = ''
        WHERE profileId = :profileId
    """)
    suspend fun resetSceneProcessing(profileId: Long)

    /** Stable source structure and published report/evidence are deliberately retained. */
    @Transaction
    suspend fun resetProcessing(profileId: Long) {
        resetChapterProcessing(profileId)
        resetSceneProcessing(profileId)
    }
}
