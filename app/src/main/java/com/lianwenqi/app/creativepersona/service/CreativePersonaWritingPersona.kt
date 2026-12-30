package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.creativepersona.data.CreativePersonaDetails
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement

/** Local storage only. The model writes ordinary prose and never has to populate this object. */
@Serializable
data class PersonaWritingPersona(
    val text: String,
    val editedText: String? = null,
    val material: String = "",
    val sourceRevision: Long = 0,
    val enabledFingerprint: String = "",
    val draft: Boolean = false
)

object CreativePersonaWritingPersona {
    const val VERSION = 2
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun read(rawResultJson: String): PersonaWritingPersona? = runCatching {
        val root = json.parseToJsonElement(rawResultJson) as? JsonObject
        root?.get("writing_persona")?.let { json.decodeFromJsonElement<PersonaWritingPersona>(it) }
            ?.takeIf { it.text.isNotBlank() }
    }.getOrNull()

    fun put(rawResultJson: String, value: PersonaWritingPersona): String {
        require(value.text.isNotBlank() && value.editedText?.isBlank() != true) { "人格正文不能为空" }
        val root = runCatching { json.parseToJsonElement(rawResultJson) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap())
        val previous = root["writing_persona"] as? JsonObject
        val encoded = json.encodeToJsonElement(value) as JsonObject
        return JsonObject(root + ("writing_persona" to JsonObject(previous.orEmpty() + encoded))).toString()
    }

    fun text(value: PersonaWritingPersona): String = value.editedText ?: value.text

    /** A readable draft may coexist with a stale role; only an explicitly published role is sent. */
    fun currentText(rawResultJson: String): String? {
        val document = PersonaDocuments.read(rawResultJson)
        if (document?.roleInvalidated == true) return null
        val role = read(rawResultJson) ?: return null
        if (role.draft) return null
        return text(role).takeIf(String::isNotBlank)
    }

    /** Old reports can be rewritten without re-running their former schema or evidence checks. */
    fun material(details: CreativePersonaDetails): String {
        val report = requireNotNull(details.analysis) { "请先完成作品分析" }
        PersonaDocuments.read(report.rawResultJson)?.let { document ->
            return document.compilationMaterial().also {
                require(it.isNotBlank()) { "当前没有已启用的观点，请先在画像中采纳或补写观点" }
            }
        }
        read(report.rawResultJson)?.let { return it.material.ifBlank { it.text } }
        return buildList {
            add(report.profileSummary)
            if (report.emotionalTone.isNotBlank()) add("创作情感底色：${report.emotionalTone}")
            val dimensions = runCatching { json.parseToJsonElement(report.dimensionsJson) }.getOrNull()
            dimensions?.let { narrativeText(it).takeIf(String::isNotBlank)?.let(::add) }
            details.traits.filterNot { it.status == "REJECTED" }.forEach { add(listOf(it.name, it.hypothesis, it.applicability, it.limitations).filter(String::isNotBlank).joinToString("\n")) }
            details.rules.filterNot { it.status == "REJECTED" }.forEach { add(listOf(it.name, it.triggerCondition, it.decisionLogic, it.narrativeConsequence, it.applicability, it.limitations).filter(String::isNotBlank).joinToString("\n")) }
            details.chapters.sortedBy { it.chapterIndex }.mapNotNullTo(this) { it.summary?.takeIf(String::isNotBlank) }
        }.filter(String::isNotBlank).joinToString("\n\n").also {
            require(it.isNotBlank()) { "当前没有可提炼的内容，请重新分析作品" }
        }
    }

    private fun narrativeText(value: JsonElement): String = when (value) {
        is JsonPrimitive -> value.contentOrNull.orEmpty()
        is JsonArray -> value.joinToString("\n", transform = ::narrativeText)
        is JsonObject -> value.entries.filterNot { it.key in setOf(
            "supporting_evidence", "contradictory_evidence", "confidence", "dimension_id", "status", "scope"
        ) }.joinToString("\n") { narrativeText(it.value) }
    }
}
