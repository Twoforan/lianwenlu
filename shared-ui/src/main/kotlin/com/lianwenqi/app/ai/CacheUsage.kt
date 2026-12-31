package com.lianwenqi.app.ai

/**
 * 一次响应的缓存统计。
 *
 * 语义（三态，必须严格区分）：
 * - [cachedTokens] = null：服务端没有返回可识别的缓存字段，或完全没有返回 usage；
 * - [cachedTokens] = 0：服务端明确报告本次缓存命中为 0；
 * - [cachedTokens] > 0：服务端报告的实际缓存命中 token 数。
 *
 * [promptTokens] 是命中率的分母（本次请求的总输入 token），同样是三态：
 * - null：服务端没有提供可用的输入 token（不允许据此计算命中率）；
 * - 0：服务端明确报告输入为 0；
 * - > 0：服务端报告的真实输入 token。
 *
 * [cacheCreationTokens] 只表达「写入缓存」的量（Anthropic cache_creation_input_tokens），
 * 绝不并入 [cachedTokens]；[usageReported] 表示服务端是否返回了 usage 对象。
 * [cacheField] 记录实际解析成功的字段路径；[cacheConflicts] 记录同时出现且数值不一致的
 * 候选字段（只含字段名与数值，用于诊断，不改变既有优先级）。
 */
data class CacheUsage(
    val cachedTokens: Int? = null,
    val usageReported: Boolean = false,
    val cacheField: String? = null,
    val cacheCreationTokens: Int? = null,
    /** 命中率分母：服务端报告的总输入 token；null 表示未提供，禁止用 0 补 */
    val promptTokens: Int? = null,
    /** 服务端报告的输出 token；null 表示未提供（本地估算值不得填到这里） */
    val completionTokens: Int? = null,
    /** 多个缓存字段同时存在但数值不一致时的诊断信息（字段名=数值） */
    val cacheConflicts: List<String> = emptyList()
)

/** 命中率的展示状态；未知与「口径不完整」必须和「明确 0」区分开 */
enum class CacheRateState {
    /** 没有可统计的请求 */
    NO_REQUEST,

    /** 供应商没有提供缓存字段 */
    UNKNOWN,

    /** 供应商提供了缓存量，但输入分母未知（不允许计算百分比） */
    INCOMPLETE,

    /** 缓存量大于输入量，上游 usage 自相矛盾 */
    ANOMALY,

    /** 明确未命中 */
    ZERO,

    /** 正常命中 */
    HIT
}

data class CacheRate(val state: CacheRateState, val percent: Int? = null)

/**
 * 命中率计算：全应用唯一入口，避免各处自行除法导致口径分叉。
 *
 * 负数视为数据库哨兵（未知），与 null 等价；绝不把未知当 0。
 */
object CacheRateCalculator {

    fun of(promptTokens: Int?, cachedTokens: Int?): CacheRate {
        val prompt = promptTokens?.takeIf { it >= 0 }
        val cached = cachedTokens?.takeIf { it >= 0 }
        if (cached == null) return CacheRate(CacheRateState.UNKNOWN)
        if (prompt == null || prompt <= 0) return CacheRate(CacheRateState.INCOMPLETE)
        if (cached > prompt) return CacheRate(CacheRateState.ANOMALY)
        if (cached == 0) return CacheRate(CacheRateState.ZERO, 0)
        // 用 Long 计算，避免超大上下文下 cached * 100 溢出 Int
        return CacheRate(CacheRateState.HIT, (cached.toLong() * 100 / prompt).toInt())
    }

    /**
     * 聚合口径：只要存在「有 usage 但无缓存字段」的请求，就不给出百分比；
     * 存在「有 usage 但无输入 token」的请求时标记为口径不完整。
     */
    fun ofAggregate(
        promptTokens: Int,
        cachedTokens: Int,
        requestCount: Int,
        requestsWithUsage: Int,
        unknownCacheRequests: Int,
        unknownPromptRequests: Int
    ): CacheRate {
        if (requestCount <= 0) return CacheRate(CacheRateState.NO_REQUEST)
        if (requestsWithUsage <= 0) return CacheRate(CacheRateState.UNKNOWN)
        if (unknownCacheRequests > 0) return CacheRate(CacheRateState.UNKNOWN)
        if (unknownPromptRequests > 0) return CacheRate(CacheRateState.INCOMPLETE)
        // 旧版本记录可能只有 0/0（没有可用的分母与分子），按「暂无供应商数据」展示
        if (promptTokens <= 0 && cachedTokens <= 0) return CacheRate(CacheRateState.UNKNOWN)
        return of(promptTokens, cachedTokens)
    }
}

/**
 * 命中率说明文案：普通聊天与 Agent 共用，避免两处展示口径分叉。
 * 未知、口径不完整、上游数据异常都与「明确未命中」区分开。
 */
fun CacheRate.describe(promptTokens: Int, cachedTokens: Int): String = when (state) {
    CacheRateState.NO_REQUEST,
    CacheRateState.UNKNOWN -> "缓存读取 Token：未知 · 缓存命中率：暂无供应商数据"

    CacheRateState.INCOMPLETE ->
        "缓存读取 Token：$cachedTokens / 总输入 Token：未知 · 缓存命中率：统计口径不完整"

    CacheRateState.ANOMALY ->
        "缓存读取 Token：$cachedTokens / 总输入 Token：$promptTokens · 上游 usage 数据异常"

    else -> "缓存读取 Token：$cachedTokens / 总输入 Token：$promptTokens" +
        " / 缓存命中率：${percent}%"
}

/**
 * 各协议 usage → [CacheUsage] 的统一解析入口。
 *
 * 普通请求与流式请求共用这里的逻辑，避免两条链路对「字段缺失」的处理不一致。
 * 字段只按协议实际定义与已确认的供应商扩展解析，不做基于供应商名称的猜测。
 */
object CacheUsageParser {

    fun fromChatCompletion(usage: Usage?): CacheUsage = parse(usage, Protocol.CHAT)
    fun fromResponses(usage: Usage?): CacheUsage = parse(usage, Protocol.RESPONSES)
    fun fromAnthropic(usage: Usage?): CacheUsage = parse(usage, Protocol.ANTHROPIC)

    private enum class Protocol { CHAT, RESPONSES, ANTHROPIC }

    private fun parse(usage: Usage?, protocol: Protocol): CacheUsage {
        if (usage?.fields == null) return CacheUsage()
        val promptDetails = usage.promptTokensDetails?.cachedTokens to FIELD_CHAT_PROMPT_DETAILS
        val inputDetails = usage.inputTokensDetails?.cachedTokens to FIELD_RESPONSES_INPUT_DETAILS
        val hit = usage.promptCacheHitTokens to FIELD_CHAT_CACHE_HIT
        val cached = usage.cachedTokens to FIELD_CHAT_CACHED
        val read = usage.cacheReadInputTokens to FIELD_ANTHROPIC_CACHE_READ
        // 协议原有字段优先，包括明确的 0。反代透传的异构字段只用于补缺。
        val (tokens, field, conflicts) = when (protocol) {
            Protocol.CHAT -> firstReported(promptDetails, hit, inputDetails, cached, read)
            Protocol.RESPONSES -> firstReported(inputDetails, promptDetails, cached, hit, read)
            Protocol.ANTHROPIC -> firstReported(read, inputDetails, promptDetails, hit, cached)
        }
        return CacheUsage(
            cachedTokens = tokens,
            usageReported = true,
            cacheField = field,
            cacheCreationTokens = usage.cacheCreationInputTokens,
            promptTokens = totalInput(usage, protocol),
            completionTokens = if (protocol == Protocol.CHAT) usage.completionTokens ?: usage.outputTokens
                else usage.outputTokens ?: usage.completionTokens,
            cacheConflicts = conflicts
        )
    }

    private fun totalInput(usage: Usage, protocol: Protocol): Int? {
        // Chat 的 prompt_tokens 和 Responses 的 input_tokens 已是总量，不重复加读写。
        if (protocol == Protocol.RESPONSES) return usage.inputTokens ?: usage.promptTokens
        if (protocol == Protocol.CHAT) {
            usage.promptTokens?.let { return it }
            // 有的反代原样透传 Claude 的三段式用量，另一些则透传 Responses 的总输入。
            if (usage.inputTokensDetails != null || usage.totalTokens != null) return usage.inputTokens
        }
        // Claude 原生 input_tokens 只含未缓存部分，读和写都计入分母。缺输入时不能推算。
        val input = usage.inputTokens ?: return usage.promptTokens
        val total = input.toLong() + (usage.cacheReadInputTokens ?: 0) + (usage.cacheCreationInputTokens ?: 0)
        return total.takeIf { it <= Int.MAX_VALUE }?.toInt()
    }

    private fun firstReported(
        vararg candidates: Pair<Int?, String>
    ): Triple<Int?, String?, List<String>> {
        val present = candidates.mapNotNull { (value, field) ->
            value?.let { CacheFieldValue(field, it) }
        }
        val chosen = present.firstOrNull()
        // 保留既有优先级（第一个非空字段），只把冲突记录下来供诊断
        val conflicts = if (present.map { it.value }.distinct().size > 1) {
            listOf(present.joinToString(", ") { "${it.field}=${it.value}" })
        } else {
            emptyList()
        }
        return Triple(chosen?.value, chosen?.field, conflicts)
    }

    private data class CacheFieldValue(val field: String, val value: Int)

    const val FIELD_CHAT_PROMPT_DETAILS = "usage.prompt_tokens_details.cached_tokens"
    const val FIELD_CHAT_CACHE_HIT = "usage.prompt_cache_hit_tokens"
    const val FIELD_CHAT_INPUT_DETAILS = "usage.input_tokens_details.cached_tokens"
    const val FIELD_CHAT_CACHED = "usage.cached_tokens"
    const val FIELD_RESPONSES_INPUT_DETAILS = "usage.input_tokens_details.cached_tokens"
    const val FIELD_RESPONSES_PROMPT_DETAILS = "usage.prompt_tokens_details.cached_tokens"
    const val FIELD_RESPONSES_CACHED = "usage.cached_tokens"
    const val FIELD_ANTHROPIC_CACHE_READ = "usage.cache_read_input_tokens"
}
