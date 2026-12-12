package com.lianwenqi.app.creativepersona.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Ignore
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import kotlinx.serialization.Serializable

/** Persisted keys remain strings so old reports survive future categories and stages. */
object CreativePersonaStatus {
    const val CREATED = "CREATED"
    const val IMPORTING = "IMPORTING"
    const val PARSING = "PARSING"
    const val ANALYZING_SCENES = "ANALYZING_SCENES"
    const val ANALYZING_WORK = "ANALYZING_WORK"
    const val EXTRACTING_RULES = "EXTRACTING_RULES"
    const val VERIFYING = "VERIFYING"
    const val COMPLETED = "COMPLETED"
    const val PAUSED = "PAUSED"
    const val FAILED = "FAILED"
    const val CANCELLED = "CANCELLED"
}

object CreativePersonaItemStatus {
    const val ACTIVE = "ACTIVE"
    const val UNCONFIRMED = "UNCONFIRMED"
    const val REJECTED = "REJECTED"
}

object CreativePersonaEvidenceType {
    const val SUPPORT = "SUPPORT"
    const val CONTRADICTION = "CONTRADICTION"
}

@Serializable
@Entity(tableName = "creative_persona_profile")
data class CreativePersonaProfile(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val workTitle: String,
    val workType: String = "NOVEL",
    val sourceFileName: String? = null,
    /** Relative immutable UTF-8 file name inside the repository's source directory. */
    val sourceContentRef: String? = null,
    val wordCount: Int = 0,
    val chapterCount: Int = 0,
    val status: String = CreativePersonaStatus.CREATED,
    val analysisStage: String = "",
    val progress: Int = 0,
    val analysisModelId: Long? = null,
    val sceneAnalysisModelId: Long? = null,
    /** Every new run increments this value; writers must also check the running status. */
    val generation: Long = 0,
    val errorMessage: String = "",
    val promptVersion: Int = 3,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "creative_persona_chapter",
    foreignKeys = [ForeignKey(
        entity = CreativePersonaProfile::class, parentColumns = ["id"],
        childColumns = ["profileId"], onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("profileId"), Index(value = ["profileId", "chapterIndex"])]
)
data class CreativePersonaChapter(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val chapterIndex: Int,
    val title: String,
    /** UTF-16, half-open offsets into the persisted normalized source. */
    val startOffset: Int,
    val endOffset: Int,
    val wordCount: Int,
    val summary: String? = null,
    val status: String = "PENDING"
)

@Serializable
@Entity(
    tableName = "creative_persona_scene",
    foreignKeys = [
        ForeignKey(entity = CreativePersonaProfile::class, parentColumns = ["id"],
            childColumns = ["profileId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = CreativePersonaChapter::class, parentColumns = ["id"],
            childColumns = ["chapterId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("profileId"), Index("chapterId"), Index(value = ["profileId", "sceneIndex"])]
)
data class CreativePersonaScene(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val chapterId: Long,
    val sceneIndex: Int,
    val startOffset: Int,
    val endOffset: Int,
    val wordCount: Int,
    val summary: String = "",
    val charactersJson: String = "[]",
    val eventsJson: String = "[]",
    val conflictsJson: String = "[]",
    val emotionsJson: String = "[]",
    val relationshipsJson: String = "[]",
    val isTurningPoint: Boolean = false,
    val status: String = "PENDING",
    val analysisJson: String = "",
    val errorMessage: String = ""
)

@Serializable
@Entity(
    tableName = "creative_persona_analysis",
    foreignKeys = [ForeignKey(
        entity = CreativePersonaProfile::class, parentColumns = ["id"],
        childColumns = ["profileId"], onDelete = ForeignKey.CASCADE
    )],
    indices = [Index(value = ["profileId"], unique = true)]
)
data class CreativePersonaAnalysis(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val profileSummary: String,
    val dimensionsJson: String,
    val motifsJson: String,
    val contradictionsJson: String,
    val emotionalTone: String,
    val limitationsJson: String = "[]",
    val uncertaintiesJson: String = "[]",
    val confidence: Float = 0f,
    val rawResultJson: String = "",
    val modelName: String = "",
    val resultVersion: Int = 2,
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "creative_persona_trait",
    foreignKeys = [ForeignKey(
        entity = CreativePersonaProfile::class, parentColumns = ["id"],
        childColumns = ["profileId"], onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("profileId"), Index(value = ["profileId", "dimensionId"])]
)
data class CreativePersonaTrait(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val dimensionId: String,
    val name: String,
    val hypothesis: String,
    val basisJson: String,
    val alternativeExplanationsJson: String,
    val testablePredictionsJson: String,
    val scope: String,
    val applicability: String = "",
    val limitations: String = "",
    val confidence: Float = 0f,
    val evidenceCount: Int = 0,
    val status: String = CreativePersonaItemStatus.ACTIVE,
    /** Immutable AI snapshot, created on the first manual edit (including status edits). */
    val originalJson: String = ""
)

@Serializable
@Entity(
    tableName = "creative_persona_rule",
    foreignKeys = [ForeignKey(
        entity = CreativePersonaProfile::class, parentColumns = ["id"],
        childColumns = ["profileId"], onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("profileId"), Index(value = ["profileId", "dimensionId"])]
)
data class CreativePersonaRule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val dimensionId: String,
    val name: String,
    val triggerCondition: String,
    val decisionLogic: String,
    val narrativeConsequence: String,
    val applicability: String,
    val limitations: String,
    val confidence: Float = 0f,
    val status: String = CreativePersonaItemStatus.ACTIVE,
    val originalJson: String = ""
)

@Serializable
@Entity(
    tableName = "creative_persona_evidence",
    foreignKeys = [
        ForeignKey(entity = CreativePersonaProfile::class, parentColumns = ["id"],
            childColumns = ["profileId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = CreativePersonaScene::class, parentColumns = ["id"],
            childColumns = ["sceneId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = CreativePersonaTrait::class, parentColumns = ["id"],
            childColumns = ["traitId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = CreativePersonaRule::class, parentColumns = ["id"],
            childColumns = ["ruleId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("profileId"), Index("traitId"), Index("ruleId"), Index("sceneId")]
)
data class CreativePersonaEvidence(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val sceneId: Long? = null,
    val traitId: Long? = null,
    val ruleId: Long? = null,
    val dimensionId: String? = null,
    val motifIndex: Int? = null,
    val evidenceType: String,
    val originalText: String,
    val explanation: String,
    val startOffset: Int,
    val endOffset: Int,
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "creative_persona_character",
    foreignKeys = [ForeignKey(
        entity = CreativePersonaProfile::class, parentColumns = ["id"],
        childColumns = ["profileId"], onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("profileId"), Index(value = ["profileId", "name"])]
)
data class CreativePersonaCharacter(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val name: String,
    val aliasesJson: String = "[]",
    val role: String = "",
    val goalsJson: String = "[]",
    val desiresJson: String = "[]",
    val fearsJson: String = "[]",
    val beliefsJson: String = "[]",
    val flawsJson: String = "[]",
    val motivationsJson: String = "[]",
    val characterArc: String = "",
    val finalFate: String = "",
    val confidence: Float = 0f
)

/** Hierarchical summaries are checkpoints, never the currently published report. */
@Entity(
    tableName = "creative_persona_checkpoint",
    primaryKeys = ["profileId", "key"],
    foreignKeys = [ForeignKey(
        entity = CreativePersonaProfile::class, parentColumns = ["id"],
        childColumns = ["profileId"], onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("profileId")]
)
data class CreativePersonaCheckpoint(
    val profileId: Long,
    val key: String,
    val contentJson: String
)

@Serializable
@Entity(
    tableName = "creative_persona_history",
    foreignKeys = [ForeignKey(
        entity = CreativePersonaProfile::class, parentColumns = ["id"],
        childColumns = ["profileId"], onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("profileId"), Index(value = ["profileId", "createdAt"])]
)
data class CreativePersonaHistory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    /** Protocol of the archived payload; old fields are never decoded as current entities. */
    val version: Int,
    val payloadJson: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class CreativePersonaDetails(
    @Embedded val profile: CreativePersonaProfile? = null,
    @Relation(parentColumn = "id", entityColumn = "profileId")
    val chapters: List<CreativePersonaChapter> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "profileId")
    val scenes: List<CreativePersonaScene> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "profileId")
    val analysis: CreativePersonaAnalysis? = null,
    @Relation(parentColumn = "id", entityColumn = "profileId")
    val traits: List<CreativePersonaTrait> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "profileId")
    val rules: List<CreativePersonaRule> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "profileId")
    val evidence: List<CreativePersonaEvidence> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "profileId")
    val characters: List<CreativePersonaCharacter> = emptyList()
) {
    /** Metadata only; the repository loads a selected payload in bounded SQL chunks. */
    @Ignore var history: List<CreativePersonaHistory> = emptyList()
}

/** Production detail loading defers large report fields to byte-chunk reads. */
data class CreativePersonaDetailsSnapshot(
    @Embedded val profile: CreativePersonaProfile? = null,
    @Relation(parentColumn = "id", entityColumn = "profileId")
    val chapters: List<CreativePersonaChapter> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "profileId")
    val scenes: List<CreativePersonaScene> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "profileId", entity = CreativePersonaAnalysis::class, projection = ["id"])
    val analysisIds: List<Long> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "profileId")
    val traits: List<CreativePersonaTrait> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "profileId")
    val rules: List<CreativePersonaRule> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "profileId")
    val evidence: List<CreativePersonaEvidence> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "profileId")
    val characters: List<CreativePersonaCharacter> = emptyList()
)

data class CreativePersonaEvidenceContext(
    val evidence: CreativePersonaEvidence,
    val profile: CreativePersonaProfile,
    val chapter: CreativePersonaChapter?,
    val scene: CreativePersonaScene?,
    val text: String,
    val startOffset: Int,
    val endOffset: Int
)
