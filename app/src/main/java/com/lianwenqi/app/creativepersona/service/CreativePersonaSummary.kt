package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.creativepersona.prompt.CreativePersonaWorkPrompt

/** Plain prose checkpoints. Only actual context capacity determines when notes are grouped. */
internal class CreativePersonaSummary(
    private val store: CreativePersonaProcessingStore,
    private val model: CreativePersonaModelService
) {
    suspend fun summarize(id: Long, generation: Long, modelId: Long, key: String, inputs: List<String>): String {
        val budget = model.contextBudget(modelId)
        val system = CreativePersonaWorkPrompt.DIGEST
        var items = inputs.filter(String::isNotBlank)
        require(items.isNotEmpty()) { "没有可整理的作品素材" }
        repeat(4) { round ->
            val expanded = items.flatMap { budget.split(it, system, PREFIX) }
            val groups = mutableListOf<List<String>>()
            var group = mutableListOf<String>()
            for (item in expanded) {
                val combined = group + item
                if (group.isNotEmpty() && (!budget.fits(system, content(combined)) ||
                        budget.shouldCompress(system, content(combined)))) {
                    groups += group.toList()
                    group = mutableListOf()
                }
                group += item
            }
            if (group.isNotEmpty()) groups += group.toList()
            val results = groups.mapIndexed { index, parts ->
                request(id, generation, modelId, "$key:round:$round:group:$index", content(parts))
            }
            if (results.size == 1) return results.single()
            // A half-window triggers the first grouping, not rejection of a complete merge.
            if (budget.fits(system, content(results))) {
                return request(id, generation, modelId, "$key:round:$round:merge", content(results))
            }
            items = results
        }
        error("已保存本轮分段素材，但完整结果仍超出模型上下文；请更换更大上下文模型继续")
    }

    private suspend fun request(id: Long, generation: Long, modelId: Long, key: String, content: String): String {
        store.assertCurrent(id, generation)
        val fingerprint = model.checkpointFingerprint(modelId, CreativePersonaWorkPrompt.DIGEST, key, listOf(content))
        return personaTextCheckpoint(store, id, generation, key, fingerprint) { model.summarize(modelId, content) }
    }

    companion object {
        private const val PREFIX = "以下素材按作品顺序排列，请整合创作偏向及条件：\n\n"
        private fun content(items: List<String>) = PREFIX + items.joinToString("\n\n---\n\n")
    }
}

/** Both input/model identity and generation are checked; no response fields are inspected. */
internal suspend fun personaTextCheckpoint(
    store: CreativePersonaProcessingStore, id: Long, generation: Long, key: String, fingerprint: String,
    request: suspend () -> String
): String {
    store.assertCurrent(id, generation)
    val marker = "$fingerprint\n"
    store.checkpoint(id, key)?.takeIf { it.startsWith(marker) }?.removePrefix(marker)
        ?.takeIf(String::isNotBlank)?.let { return it }
    val result = request()
    store.assertCurrent(id, generation)
    store.saveCheckpoint(id, generation, key, marker + result)
    return result
}
