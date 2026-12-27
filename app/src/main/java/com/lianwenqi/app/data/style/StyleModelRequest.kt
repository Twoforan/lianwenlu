package com.lianwenqi.app.data.style

import com.lianwenqi.app.ai.AiClient
import com.lianwenqi.app.ai.AiError
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.ai.ModelEndpoint
import kotlinx.coroutines.withTimeoutOrNull

/** 分析、逐批蒸馏和最终整理都只接收一份完整 JSON，不继承聊天的自动续写。 */
internal suspend fun AiClient.requestStyleJson(
    endpoint: ModelEndpoint,
    turns: List<ChatTurn>,
    timeoutMs: Long = 10 * 60_000L
): AiResult = withTimeoutOrNull(timeoutMs) {
    // 使用可取消的完整响应通道，由外层限制本次总耗时，不受普通对话的 180 秒读超时影响。
    chat(endpoint, turns, nonStreamingOverride = true, antiTruncationOverride = false)
} ?: AiResult.fail(AiError.Timeout("文风请求超时，请检查供应商或中转服务的处理记录后再重试"))

internal object StyleRequestBudget {
    const val SMALL_CHARS = 4_000
    private const val MIN_OUTPUT = 4_096
    private const val MAX_OUTPUT = 8_192
    private const val PROMPT_RESERVE = 4_096
    private const val LEDGER_RESERVE = 4_096

    private fun outputTokens(window: Int, configured: Int): Int {
        val limit = if (window > 0) (window / 4).coerceIn(MIN_OUTPUT, MAX_OUTPUT) else MAX_OUTPUT
        return if (configured <= 0) 0 else configured.coerceIn(MIN_OUTPUT, limit)
    }

    fun endpoint(base: ModelEndpoint, system: String, temperature: Float) = base.copy(
        systemPrompt = system, temperature = temperature,
        reasoningEnabled = false, forceEnglishThinking = false,
        maxTokens = outputTokens(base.contextWindow, base.maxTokens)
    )

    // 中文按约一字一 token 估算。上下文未知时不把整批 5 万字直接交给网关。
    fun sampleChars(window: Int, maxTokens: Int, distilling: Boolean): Int {
        if (window <= 0) return StyleSampleSampler.DEFAULT_BUDGET_CHARS
        val output = outputTokens(window, maxTokens.takeIf { it > 0 } ?: MAX_OUTPUT)
        val available = window - output - PROMPT_RESERVE - if (distilling) LEDGER_RESERVE else 0
        val ceiling = if (distilling) StyleDistillationPlanner.DEFAULT_BATCH_CHARS else StyleSampleSampler.DEFAULT_BUDGET_CHARS
        return available.coerceIn(1_000, ceiling)
    }
}

internal fun AiResult.styleFailure(): String? {
    if (success) return if (truncated) AiError.OutputLimit().userMessage else null
    return when (val cause = error) {
        is AiError.Unauthorized -> "鉴权失败（HTTP 401），请核对所选模型绑定的 API Key"
        is AiError.Server -> when (cause.code) {
            413 -> "请求过大（HTTP 413），请减少单次提交的字数或更换接口"
            408, 504, 524 -> "服务端请求超时（HTTP ${cause.code}），请检查供应商或中转服务的处理记录"
            else -> cause.userMessage
        }
        else -> cause?.userMessage ?: "模型调用失败"
    }
}
