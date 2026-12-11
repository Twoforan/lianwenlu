package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.ai.AiClient
import com.lianwenqi.app.ai.AiError
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.ai.ModelEndpoint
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

internal class PersonaContextRejected : IllegalStateException("供应商拒绝了本次上下文长度，请检查模型真实Token窗口；原材料与成功检查点已保留")
internal const val PERSONA_CONTEXT_POLICY = "writing-notes-context-v3"

/** Plain-text notes and persona synthesis, using the user's configured model and output allowance. */
class CreativePersonaModelService(
    private val endpointFor: suspend (Long) -> ModelEndpoint?,
    private val invoke: suspend (ModelEndpoint, List<ChatTurn>) -> AiResult,
    private val requestTimeoutMillis: Long = 180_000,
    private val retryDelayMillis: Long = 1_500
) {
    constructor(config: ConfigRepository, ai: AiClient) : this(
        endpointFor = config::endpointFor,
        invoke = { endpoint, turns ->
            ai.chat(endpoint, turns, onDelta = { _, _ -> }, antiTruncationOverride = false, nonStreamingOverride = true)
        }
    )

    suspend fun contextBudget(modelId: Long): PersonaContextBudget = PersonaContextBudget(endpoint(modelId).contextWindow)

    suspend fun checkpointFingerprint(modelId: Long, system: String, key: String, items: List<String>): String {
        val configured = endpoint(modelId)
        val material = listOf(PERSONA_PROMPT_VERSION.toString(), PERSONA_CONTEXT_POLICY,
            modelId.toString(), key, configured.provider.id.toString(), configured.provider.baseUrl,
            configured.apiType.name, configured.modelName, configured.contextWindow.toString(),
            configured.maxTokens.coerceAtLeast(0).toString(), system) + items
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        for (item in material) {
            val bytes = item.toByteArray(Charsets.UTF_8)
            digest.update("${bytes.size}:".toByteArray(Charsets.UTF_8))
            digest.update(bytes)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun analyzeScene(modelId: Long, content: String): String =
        request(modelId, CreativePersonaScenePrompt.SYSTEM, content, "创作素材整理")

    suspend fun summarize(modelId: Long, content: String): String =
        request(modelId, CreativePersonaWorkPrompt.DIGEST, content, "创作素材汇总")

    suspend fun composeWritingPersona(modelId: Long, content: String): String =
        request(modelId, CreativePersonaWritingPrompt.SYSTEM, content, "创作人格提炼")

    suspend fun checkModel(modelId: Long) { endpoint(modelId) }

    private suspend fun endpoint(modelId: Long): ModelEndpoint {
        val endpoint = endpointFor(modelId) ?: error("未找到分析模型，请先检查模型配置")
        require(endpoint.blockedReason == null) { endpoint.blockedReason.orEmpty() }
        return endpoint
    }

    private suspend fun request(modelId: Long, system: String, content: String, stage: String): String {
        currentCoroutineContext().ensureActive()
        val configured = endpoint(modelId)
        val budget = PersonaContextBudget(configured.contextWindow)
        require(budget.fits(system, content)) {
            "本阶段请求估算${budget.requestTokens(system, content)} Token，超过模型${budget.window} Token可用上下文；请分批整理或选择更大上下文模型，完整材料与检查点已保留"
        }
        val request = configured.copy(systemPrompt = system, temperature = .3f,
            maxTokens = configured.maxTokens.coerceAtLeast(0), reasoningEnabled = false,
            forceEnglishThinking = false, requestWebSearch = false)
        var repairAfterTruncation = false
        for (attempt in 1..3) {
            currentCoroutineContext().ensureActive()
            val correction = if (repairAfterTruncation) TRUNCATION_RETRY else ""
            val turns = listOf(ChatTurn(ChatRole.USER, content + correction))
            require(budget.requestTokens(system, turns) <= budget.inputLimit) {
                "完整材料与重试提示无法同时放入模型上下文；请选择更大上下文模型，未截断输入，成功检查点已保留"
            }
            val result = try {
                networkMutex.withLock { withTimeout(requestTimeoutMillis) { invoke(request, turns) } }
            } catch (error: TimeoutCancellationException) {
                // A parent's cancellation must never turn into a new paid request.
                currentCoroutineContext().ensureActive()
                if (attempt >= 2) throw IllegalStateException("$stage：请求超时，成功检查点已保留", error)
                delay(retryDelayMillis)
                continue
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: java.io.IOException) {
                currentCoroutineContext().ensureActive()
                if (attempt >= 2) throw IllegalStateException("$stage：网络连接中断，成功检查点已保留", error)
                delay(retryDelayMillis)
                continue
            }
            currentCoroutineContext().ensureActive()
            val problem = result.error
            if (problem is AiError.ResponseStopped) {
                error("$stage：${problem.userMessage}；成功检查点已保留，本次结束原因不自动重试")
            }
            // AiClient marks a successful nonempty length/max_tokens response as truncated.
            // Failed partial responses need the explicit OutputLimit type; a broken stream is not length.
            if (problem is AiError.OutputLimit || (result.success && result.truncated)) {
                if (attempt >= 3) error("$stage：供应商输出仍被截断，未采用不完整正文，成功检查点已保留")
                repairAfterTruncation = true
                delay(retryDelayMillis)
                continue
            }
            if (!result.success || result.truncated) {
                val server = problem as? AiError.Server
                if (server != null && server.code in setOf(400, 413, 422) && CONTEXT_PROBLEMS.any {
                        server.body.orEmpty().contains(it, ignoreCase = true)
                    }) throw PersonaContextRejected()
                if ((problem is AiError.Network || problem is AiError.Timeout) && attempt < 2) {
                    delay(retryDelayMillis)
                    continue
                }
                error("$stage：${problem?.userMessage ?: "供应商未返回完整响应"}；成功检查点已保留")
            }
            require(result.content.isNotBlank()) { "$stage：模型返回为空，成功检查点已保留" }
            return result.content
        }
        error("$stage：未取得完整正文，成功检查点已保留")
    }

    companion object {
        private val networkMutex = Mutex()
        private const val TRUNCATION_RETRY = "\n\n上次回复被供应商明确标记为输出长度截断。请基于以上完整材料重新输出更精炼的完整中文文本，合并重复背景与重复表述，保留关键选择、因果和适用条件；不要接着残稿续写，不要加入说明或分析过程。"
        private val CONTEXT_PROBLEMS = listOf("context_length_exceeded", "maximum context length", "context window",
            "prompt is too long", "input is too long", "input token count exceeds")
    }
}
