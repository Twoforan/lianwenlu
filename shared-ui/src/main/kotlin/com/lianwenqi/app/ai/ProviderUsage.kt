package com.lianwenqi.app.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** 反代可能在同一份 usage 中混用协议字段。先保留原始快照，合并后再按接口选择计数。 */
@Serializable
@JvmInline
value class Usage(private val raw: JsonElement) {
    // 反代有时用 [] 或空字符串占位，不能因此丢弃正文、工具调用或结束事件。
    internal val fields get() = raw as? JsonObject
    val promptTokens get() = fields.counter("prompt_tokens")
    val completionTokens get() = fields.counter("completion_tokens")
    val inputTokens get() = fields.counter("input_tokens")
    val outputTokens get() = fields.counter("output_tokens")
    val totalTokens get() = fields.counter("total_tokens")
    val promptTokensDetails get() = details("prompt_tokens_details")
    val inputTokensDetails get() = details("input_tokens_details")
    val promptCacheHitTokens get() = fields.counter("prompt_cache_hit_tokens")
    val cachedTokens get() = fields.counter("cached_tokens")
    val cacheReadInputTokens get() = fields.counter("cache_read_input_tokens")
    val cacheCreationInputTokens get() = fields.counter("cache_creation_input_tokens")

    private fun details(key: String) = (fields?.get(key) as? JsonObject)?.let {
        PromptTokensDetails(it.counter("cached_tokens"))
    }
}

data class PromptTokensDetails(val cachedTokens: Int?)

private fun JsonObject?.counter(key: String): Int? =
    (this?.get(key) as? JsonPrimitive)?.intOrNull?.takeIf { it >= 0 }

/** 同一次响应的 usage 为累计快照。保留早先的明细和扩展字段，避免末帧的空值或占位 0 抹掉已报告的数量。 */
internal fun mergeUsage(previous: JsonObject, update: JsonObject): JsonObject {
    if (update.isEmpty()) return previous
    val result = previous.toMutableMap()
    for ((key, value) in update) {
        val old = previous[key]
        result[key] = when {
            old == null -> value
            value is JsonNull -> old
            old is JsonObject && value is JsonObject -> mergeUsage(old, value)
            old is JsonObject && key.endsWith("_tokens_details") -> old
            key.endsWith("_tokens") && (previous.counter(key) ?: -1) > (update.counter(key) ?: -1) -> old
            else -> value
        }
    }
    return JsonObject(result)
}
