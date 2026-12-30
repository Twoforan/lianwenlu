package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.ai.AiClient
import com.lianwenqi.app.ai.AiError
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.ai.ModelEndpoint
import com.lianwenqi.app.ai.ResponseStopKind
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaExplorationPrompt
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaScenePrompt
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaWorkPrompt
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaWritingPrompt
import com.lianwenqi.app.data.ConfigRepository
import com.lianwenqi.app.data.entity.ChatRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

internal const val PERSONA_CONTEXT_POLICY = "safe-exploration-context-v4"

/** All calls are internal prose tasks; the supplier's preset/bound role is never inherited. */
class CreativePersonaModelService(
    private val endpointFor: suspend (Long) -> ModelEndpoint?,
    private val invoke: suspend (ModelEndpoint, List<ChatTurn>) -> AiResult,
    private val requestTimeoutMillis: Long = 180_000,
    private val retryDelayMillis: Long = 1_500
) {
    constructor(config: ConfigRepository, ai: AiClient) : this(
        endpointFor = config::endpointFor,
        invoke = { endpoint, turns ->
            // Non-streaming, no tools and no automatic continuation: exactly one lower-level call.
            ai.chat(endpoint, turns, onDelta = { _, _ -> }, antiTruncationOverride = false, nonStreamingOverride = true)
        }
    )

    suspend fun contextBudget(modelId: Long): PersonaContextBudget = PersonaContextBudget(endpoint(modelId).contextWindow)

    suspend fun checkpointFingerprint(
        modelId: Long, system: String, key: String, items: List<String>,
        mode: String = PersonaAnalysisInputMode.AUTO_ABSTRACT.name, inputHash: String = ""
    ): String {
        val configured = endpoint(modelId)
        val material = listOf(PERSONA_PROMPT_VERSION.toString(), PERSONA_CONTEXT_POLICY, PersonaAnalysisInputs.POLICY,
            mode, inputHash, modelId.toString(), key, configured.provider.id.toString(), configured.provider.baseUrl,
            configured.apiType.name, configured.modelName, configured.contextWindow.toString(),
            configured.maxTokens.coerceAtLeast(0).toString(), system) + items
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        for (item in material) {
            val bytes = item.toByteArray(Charsets.UTF_8)
            digest.update("${bytes.size}:".toByteArray(Charsets.UTF_8)); digest.update(bytes)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun analyzeScene(modelId: Long, content: String): String = request(modelId, CreativePersonaScenePrompt.SYSTEM, content)
    suspend fun summarize(modelId: Long, content: String): String = request(modelId, CreativePersonaWorkPrompt.DIGEST, content)
    suspend fun explore(modelId: Long, content: String): String = request(modelId, CreativePersonaExplorationPrompt.SYSTEM, content)
    suspend fun composeWritingPersona(modelId: Long, content: String): String = request(modelId, CreativePersonaWritingPrompt.SYSTEM, content)
    suspend fun checkModel(modelId: Long) { endpoint(modelId) }

    private suspend fun endpoint(modelId: Long): ModelEndpoint {
        val configured = endpointFor(modelId) ?: throw PersonaModelFailure(PersonaModelErrorKind.CONFIGURATION, 0)
        if (configured.blockedReason != null) throw PersonaModelFailure(PersonaModelErrorKind.CONFIGURATION, 0)
        return configured
    }

    private suspend fun request(modelId: Long, system: String, content: String): String {
        currentCoroutineContext().ensureActive()
        val configured = endpoint(modelId)
        val budget = PersonaContextBudget(configured.contextWindow)
        if (!budget.fits(system, content)) throw PersonaContextRejected(0)
        val request = configured.copy(systemPrompt = system, temperature = .3f,
            maxTokens = configured.maxTokens.coerceAtLeast(0), reasoningEnabled = false,
            forceEnglishThinking = false, requestWebSearch = false)
        var correction = ""
        var partial = ""
        for (attempt in 1..2) {
            currentCoroutineContext().ensureActive()
            val turns = listOf(ChatTurn(ChatRole.USER, content + correction))
            if (budget.requestTokens(system, turns) > budget.inputLimit) {
                if (partial.isNotBlank()) throw PersonaModelFailure(PersonaModelErrorKind.OUTPUT_LIMIT, attempt - 1, partialText = partial)
                throw PersonaContextRejected(attempt - 1)
            }
            val result = try {
                // Acquire the lock before starting the request timeout: a queue wait is not a paid attempt.
                networkMutex.withLock { withTimeout(requestTimeoutMillis) { invoke(request, turns) } }
            } catch (error: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                if (attempt == 2) throw PersonaModelFailure(PersonaModelErrorKind.NETWORK, attempt, AiError.Timeout(), partialText = partial)
                delay(retryDelayMillis * attempt); continue
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: java.io.IOException) {
                currentCoroutineContext().ensureActive()
                if (attempt == 2) throw PersonaModelFailure(PersonaModelErrorKind.NETWORK, attempt, AiError.Network(error), partialText = partial)
                delay(retryDelayMillis * attempt); continue
            }
            currentCoroutineContext().ensureActive()
            val problem = result.error
            val kind = classify(result)
            if (kind != null) {
                if (kind == PersonaModelErrorKind.CONTEXT) throw PersonaContextRejected(attempt, problem)
                if (kind == PersonaModelErrorKind.OUTPUT_LIMIT) {
                    val safe = completeParagraphs(result.content.ifBlank { result.partialContent })
                    if (safe.isNotBlank()) partial = safe
                    if (attempt == 1 && budget.fits(system, content + TRUNCATION_RETRY)) {
                        correction = TRUNCATION_RETRY
                        delay(retryDelayMillis); continue
                    }
                } else if (kind in setOf(PersonaModelErrorKind.NETWORK, PersonaModelErrorKind.EMPTY) && attempt == 1) {
                    delay(retryDelayMillis * attempt); continue
                }
                val retained = partial.takeIf { it.isNotBlank() && kind !in setOf(PersonaModelErrorKind.RESTRICTED, PersonaModelErrorKind.UNSAFE_OUTPUT) }.orEmpty()
                throw PersonaModelFailure(kind, attempt, problem, retained)
            }
            // Invalid details cannot enter checkpoints or the next stage. Safe paragraphs may survive.
            val safe = PersonaAnalysisInputs.safeNotes(result.content)
            if (safe.isBlank()) throw PersonaModelFailure(PersonaModelErrorKind.UNSAFE_OUTPUT, attempt, problem)
            if (safe != result.content) throw PersonaModelFailure(PersonaModelErrorKind.UNSAFE_OUTPUT, attempt, problem, safe)
            return result.content
        }
        throw PersonaModelFailure(PersonaModelErrorKind.UNKNOWN, 2)
    }

    private fun classify(result: AiResult): PersonaModelErrorKind? {
        val problem = result.error
        if (problem is AiError.ResponseStopped) return if (problem.kind == ResponseStopKind.INCOMPLETE)
            PersonaModelErrorKind.INCOMPLETE else PersonaModelErrorKind.RESTRICTED
        val server = problem as? AiError.Server
        val body = server?.body.orEmpty()
        if (server?.code == 429) return PersonaModelErrorKind.RATE_LIMIT
        if (problem is AiError.Unauthorized || problem is AiError.InvalidConfig ||
            server?.code in setOf(401, 402, 403, 404) || CONFIG_PROBLEMS.any { body.contains(it, true) })
            return PersonaModelErrorKind.CONFIGURATION
        if (server?.code in setOf(400, 413, 422) && CONTEXT_PROBLEMS.any { body.contains(it, true) })
            return PersonaModelErrorKind.CONTEXT
        if (server != null && FILTER_PROBLEMS.any { body.contains(it, true) }) return PersonaModelErrorKind.RESTRICTED
        if (problem is AiError.Network || problem is AiError.Timeout || (server != null && server.code in 500..599))
            return PersonaModelErrorKind.NETWORK
        if (result.success && result.content.isNotBlank() && isWholeRefusal(result.content)) return PersonaModelErrorKind.RESTRICTED
        if (problem is AiError.OutputLimit || (result.success && result.truncated)) return PersonaModelErrorKind.OUTPUT_LIMIT
        if (!result.success) {
            // AiClient's preflight currently wraps its own fixed missing-key message in Unknown.
            if (problem is AiError.Unknown && CONFIG_PROBLEMS.any { problem.cause.message.orEmpty().contains(it, true) })
                return PersonaModelErrorKind.CONFIGURATION
            return if (result.truncated) PersonaModelErrorKind.INCOMPLETE else PersonaModelErrorKind.UNKNOWN
        }
        if (result.content.isBlank()) return PersonaModelErrorKind.EMPTY
        if (isWholeRefusal(result.content)) return PersonaModelErrorKind.RESTRICTED
        return null
    }

    companion object {
        private val networkMutex = Mutex()
        private const val TRUNCATION_RETRY = "\n\n上次回复被供应商明确标记为输出长度截断。请基于以上安全材料重新输出更精炼的完整中文文本，合并重复背景与重复表述，保留关键选择、因果和适用条件；不要接着残稿续写，不要加入说明或分析过程。"
        private val CONTEXT_PROBLEMS = listOf("context_length_exceeded", "maximum context length", "context window",
            "prompt is too long", "input is too long", "input token count exceeds")
        private val FILTER_PROBLEMS = listOf("content_filter", "content_policy_violation", "safety_filter", "moderation_blocked")
        private val CONFIG_PROBLEMS = listOf("insufficient_quota", "insufficient balance", "invalid_api_key", "model_not_found",
            "permission_denied", "未配置 baseUrl", "API Key", "余额不足", "密钥未填写")
        private val refusal = Regex("^(?:(?:很?抱歉|对不起)[，,。!！：:\\s]*)?(?:我(?:不能|无法|不可以)(?:帮助|协助|提供|处理|完成|生成|分析|满足|继续)|无法(?:协助|处理|完成)(?:该|此|这个|这类|您的|你的)?(?:请求|任务|内容))|^(?:I(?:'m| am) sorry[,.!\\s]*)?I (?:cannot|can't|am unable to) (?:help|assist|provide|process|comply)", RegexOption.IGNORE_CASE)
        internal fun isWholeRefusal(text: String): Boolean = text.trim().length <= 1200 && refusal.containsMatchIn(text.trim())
        private fun completeParagraphs(text: String): String {
            if (isWholeRefusal(text)) return ""
            val safe = PersonaAnalysisInputs.safeNotes(text)
            val boundary = Regex("[。！？.!?](?:[”’\\\"])?(?=\\s|$)").findAll(safe).lastOrNull()?.range?.last ?: return ""
            return safe.substring(0, boundary + 1).trim()
        }
    }
}
