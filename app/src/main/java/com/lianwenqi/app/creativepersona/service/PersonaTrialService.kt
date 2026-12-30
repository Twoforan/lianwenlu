package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.ai.AiClient
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.ai.ModelEndpoint
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaModelPrompt
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaPromptProfile
import com.lianwenqi.app.data.ConfigRepository

/** Explicitly scoped, ephemeral trial; callers never persist these turns to normal chat or memory. */
class PersonaTrialService(
    private val load: suspend (Long) -> ModelEndpoint?,
    private val invoke: suspend (ModelEndpoint, List<ChatTurn>, ((String, String) -> Unit)?) -> AiResult
) {
    constructor(config: ConfigRepository, ai: AiClient = AiClient()) : this(
        load = { config.endpointFor(it) },
        invoke = { endpoint, turns, delta ->
            ai.chat(endpoint, turns, tools = emptyList(), onDelta = delta, webSearch = false,
                antiTruncationOverride = false, nonStreamingOverride = false)
        }
    )

    /** Freeze once and share this exact snapshot between comparison branches and their retries. */
    class Snapshot internal constructor(internal val endpoint: ModelEndpoint)

    suspend fun prepare(modelId: Long): Snapshot {
        val endpoint = requireNotNull(load(modelId)) { "模型已不存在，请重新选择" }
        require(endpoint.blockedReason == null) { endpoint.blockedReason.orEmpty() }
        return Snapshot(endpoint.copy(requestWebSearch = false))
    }

    suspend fun respond(
        modelId: Long, personaText: String?, turns: List<ChatTurn>,
        onDelta: ((String, String) -> Unit)? = null
    ): AiResult = respond(prepare(modelId), personaText, turns, onDelta)

    suspend fun respond(
        snapshot: Snapshot, personaText: String?, turns: List<ChatTurn>,
        onDelta: ((String, String) -> Unit)? = null
    ): AiResult {
        val base = snapshot.endpoint
        val prompt = if (personaText.isNullOrBlank()) base.systemPrompt else CreativePersonaModelPrompt.append(
            base.systemPrompt, CreativePersonaPromptProfile(-1, "本次临时人格", personaText))
        val budget = PersonaContextBudget(base.contextWindow)
        require(budget.requestTokens(prompt, turns) <= budget.inputLimit) {
            "本次试演超过模型可用上下文，请缩短人格或清空试演后重试"
        }
        return invoke(base.copy(systemPrompt = prompt, requestWebSearch = false), turns.toList(), onDelta)
    }
}
