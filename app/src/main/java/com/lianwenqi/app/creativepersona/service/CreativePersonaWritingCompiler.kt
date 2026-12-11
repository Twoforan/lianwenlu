package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.creativepersona.prompt.CreativePersonaWritingPrompt

/** Final prose synthesis. There is no intervening value taxonomy or evidence approval gate. */
internal class CreativePersonaWritingCompiler(
    private val store: CreativePersonaProcessingStore,
    private val model: CreativePersonaModelService
) {
    suspend fun compile(id: Long, generation: Long, modelId: Long, inputs: List<String>): PersonaWritingPersona {
        store.assertCurrent(id, generation)
        val originalMaterial = inputs.filter(String::isNotBlank).joinToString("\n\n---\n\n")
        require(originalMaterial.isNotBlank()) { "没有可提炼的作品素材" }
        val summary = CreativePersonaSummary(store, model)
        val budget = model.contextBudget(modelId)
        val system = CreativePersonaWritingPrompt.SYSTEM
        var material = originalMaterial
        if (budget.shouldCompress(system, material)) material = summary.summarize(id, generation, modelId, "persona-material", inputs)
        repeat(2) { attempt ->
            if (!budget.fits(system, material)) {
                material = summary.summarize(id, generation, modelId, "persona-material:compact:$attempt", listOf(material))
            }
        }
        val standalone = store.checkpoint(id, PERSONA_WRITING_TASK_KEY) != null
        store.stage(id, generation, "COMPOSING_PERSONA", if (standalone) "创作人格提炼：生成正文" else "生成创作人格正文", 99)
        val key = "writing:v${CreativePersonaWritingPersona.VERSION}"
        val fingerprint = model.checkpointFingerprint(modelId, system, key, listOf(material))
        val text = personaTextCheckpoint(store, id, generation, key, fingerprint) { model.composeWritingPersona(modelId, material) }
        return PersonaWritingPersona(text = text, material = material)
    }
}
