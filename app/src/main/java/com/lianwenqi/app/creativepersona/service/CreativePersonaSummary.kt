package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.creativepersona.prompt.CreativePersonaWorkPrompt
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/** Bounded hierarchical prose compaction; every completed request has its own input identity. */
internal class CreativePersonaSummary(
    private val store: CreativePersonaProcessingStore,
    private val model: CreativePersonaModelService
) {
    suspend fun summarize(id: Long, generation: Long, modelId: Long, key: String, inputs: List<String>): String {
        val budget = model.contextBudget(modelId)
        val system = CreativePersonaWorkPrompt.DIGEST
        var items = inputs.map(PersonaAnalysisInputs::safeNotes).filter(String::isNotBlank)
        require(items.isNotEmpty()) { "没有可整理的作品素材" }
        repeat(4) { round ->
            val expanded = items.flatMap { budget.split(it, system, PREFIX) }
            val groups = mutableListOf<List<String>>()
            var group = mutableListOf<String>()
            for (item in expanded) {
                val combined = group + item
                if (group.isNotEmpty() && (!budget.fits(system, content(combined)) || budget.shouldCompress(system, content(combined)))) {
                    groups += group.toList(); group = mutableListOf()
                }
                group += item
            }
            if (group.isNotEmpty()) groups += group.toList()
            val results = groups.mapIndexed { index, parts ->
                request(id, generation, modelId, "$key:round:$round:group:$index", parts)
            }
            if (results.size == 1) return results.single()
            if (budget.fits(system, content(results))) return request(id, generation, modelId, "$key:round:$round:merge", results)
            items = results
        }
        throw PersonaContextRejected(0)
    }

    private suspend fun request(id: Long, generation: Long, modelId: Long, key: String, parts: List<String>, depth: Int = 0): String {
        store.assertCurrent(id, generation)
        val requestContent = content(parts)
        val fingerprint = model.checkpointFingerprint(modelId, CreativePersonaWorkPrompt.DIGEST, key, listOf(requestContent))
        return try {
            personaTextCheckpoint(store, id, generation, key, fingerprint,
                refusalIdentity = PersonaDocuments.hash(requestContent)) { model.summarize(modelId, requestContent) }
        } catch (failure: PersonaContextRejected) {
            // Only explicit length failures permit a smaller batch; refusal never enters this path.
            if (depth >= 2 || parts.sumOf { it.length } < 256) throw failure
            val smaller = if (parts.size > 1) listOf(parts.take(parts.size / 2), parts.drop(parts.size / 2)) else {
                val text = parts.single()
                val cut = personaSafeMiddle(text)
                listOf(listOf(text.substring(0, cut)), listOf(text.substring(cut)))
            }
            val notes = smaller.mapIndexed { index, batch -> request(id, generation, modelId, "$key:smaller:$index", batch, depth + 1) }
            val budget = model.contextBudget(modelId)
            if (!budget.fits(CreativePersonaWorkPrompt.DIGEST, content(notes))) throw failure
            val merged = content(notes)
            val mergeKey = "$key:smaller:merge"
            val mergeFingerprint = model.checkpointFingerprint(modelId, CreativePersonaWorkPrompt.DIGEST, mergeKey, listOf(merged))
            personaTextCheckpoint(store, id, generation, mergeKey, mergeFingerprint,
                refusalIdentity = PersonaDocuments.hash(merged)) { model.summarize(modelId, merged) }
        }
    }

    companion object {
        private const val PREFIX = "以下素材按作品顺序排列，请整合创作偏向及条件：\n\n"
        private fun content(items: List<String>) = PREFIX + items.joinToString("\n\n---\n\n")
    }
}

private val personaCheckpointJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

internal fun personaCheckpointOutcomeStatus(raw: String?): String? = raw?.let {
    runCatching { personaCheckpointJson.decodeFromString<PersonaNoteOutcome>(it).status }.getOrNull()
}

/** Refused input is remembered across generations; only an actual input change unlocks a new call. */
internal suspend fun personaNoteCheckpoint(
    store: CreativePersonaProcessingStore, id: Long, generation: Long, key: String, fingerprint: String,
    refusalIdentity: String = fingerprint, request: suspend () -> String
): PersonaNoteOutcome {
    store.assertCurrent(id, generation)
    val cached = store.checkpoint(id, "$key:outcome")?.let {
        runCatching { personaCheckpointJson.decodeFromString<PersonaNoteOutcome>(it) }.getOrNull()
    }
    if (cached?.fingerprint == fingerprint && (cached.status == "COMPLETED" || !cached.retryable)) return cached
    if (store.checkpoint(id, "$key:refused-input:$refusalIdentity") != null) return PersonaNoteOutcome(
        fingerprint, status = "RESTRICTED", errorKind = PersonaModelErrorKind.RESTRICTED.name)
    val outcome = try {
        PersonaNoteOutcome(fingerprint, request(), "COMPLETED")
    } catch (failure: PersonaModelFailure) {
        PersonaNoteOutcome(fingerprint, failure.partialText,
            if (failure.partialText.isNotBlank()) "PARTIAL" else if (failure.kind in setOf(PersonaModelErrorKind.RESTRICTED,
                    PersonaModelErrorKind.UNSAFE_OUTPUT)) "RESTRICTED" else "FAILED",
            failure.kind.name, failure.retryable, failure.attempts)
    }
    store.assertCurrent(id, generation)
    if (outcome.errorKind in setOf(PersonaModelErrorKind.RESTRICTED.name, PersonaModelErrorKind.UNSAFE_OUTPUT.name))
        store.saveCheckpoint(id, generation, "$key:refused-input:$refusalIdentity", refusalIdentity)
    store.saveCheckpoint(id, generation, "$key:outcome", personaCheckpointJson.encodeToString(outcome))
    return outcome
}

/** Plain successful prose stays compatible with the compiler; safe drafts never masquerade as complete. */
internal suspend fun personaTextCheckpoint(
    store: CreativePersonaProcessingStore, id: Long, generation: Long, key: String, fingerprint: String,
    refusalIdentity: String = fingerprint, request: suspend () -> String
): String {
    store.assertCurrent(id, generation)
    val settings = PersonaAnalysisInputs.decode(store.checkpoint(id, PersonaAnalysisInputs.KEY))
    val scopedFingerprint = PersonaDocuments.hash("$fingerprint\u0000${settings.mode.name}")
    val marker = "$scopedFingerprint\n"
    store.checkpoint(id, key)?.takeIf { it.startsWith(marker) }?.removePrefix(marker)
        ?.takeIf(String::isNotBlank)?.let { return it }
    val scopedRefusalIdentity = PersonaDocuments.hash("${settings.mode.name}\u0000$refusalIdentity")
    val result = personaNoteCheckpoint(store, id, generation, key, scopedFingerprint,
        refusalIdentity = scopedRefusalIdentity, request = request)
    if (result.status != "COMPLETED") {
        val kind = runCatching { PersonaModelErrorKind.valueOf(result.errorKind) }.getOrDefault(PersonaModelErrorKind.UNKNOWN)
        if (kind == PersonaModelErrorKind.CONTEXT) throw PersonaContextRejected(result.attempts)
        throw PersonaModelFailure(kind, result.attempts, partialText = result.text)
    }
    store.assertCurrent(id, generation)
    store.saveCheckpoint(id, generation, key, marker + result.text)
    return result.text
}

internal fun personaSafeMiddle(text: String): Int {
    val middle = text.length / 2
    // Prefer a nearby natural boundary, retaining all characters and surrogate pairs.
    val newline = text.lastIndexOf('\n', middle).takeIf { it >= middle / 2 && it > 0 }
    val candidate = newline?.plus(1) ?: middle
    return if (candidate > 0 && candidate < text.length && text[candidate - 1].isHighSurrogate() && text[candidate].isLowSurrogate())
        candidate - 1 else candidate
}
