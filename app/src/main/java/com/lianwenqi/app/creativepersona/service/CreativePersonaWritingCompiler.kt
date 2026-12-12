package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.creativepersona.prompt.CreativePersonaWritingPrompt

/** Final prose synthesis. There is no intervening value taxonomy or evidence approval gate. */
internal class CreativePersonaWritingCompiler(
    private val store: CreativePersonaProcessingStore,
    private val model: CreativePersonaModelService
) {
    suspend fun compile(
        id: Long, generation: Long, modelId: Long, inputs: List<String>, targetChars: Int? = 2250
    ): PersonaWritingPersona {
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
        require(targetChars == null || targetChars in 1..99_999) { "目标字数须为 1～99999，或选择不设目标" }
        val lengthNote = targetChars?.let {
            "\n\n正文建议约 $it 汉字；这是可调整目标，不为凑长度重复或补造观点。"
        }.orEmpty()
        val content = material + lengthNote
        val fingerprint = model.checkpointFingerprint(modelId, system, key, listOf(content))
        val text = personaTextCheckpoint(store, id, generation, key, fingerprint,
            refusalIdentity = PersonaDocuments.hash(content)) { model.composeWritingPersona(modelId, content) }
        return PersonaWritingPersona(text = text, material = originalMaterial)
    }
}
