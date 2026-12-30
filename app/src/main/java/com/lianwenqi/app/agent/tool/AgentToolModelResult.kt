package com.lianwenqi.app.agent.tool

import com.lianwenqi.app.agent.data.agentJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal data class AgentToolModelResult(val json: String, val truncated: Boolean)

/** 模型上下文与执行详情分开：不回喂生文提示，限长时仍保留正文保存和预览状态。 */
internal fun agentToolResultForModel(json: String, maxChars: Int): AgentToolModelResult {
    val parsed = runCatching { agentJson.parseToJsonElement(json) as? JsonObject }.getOrNull()
    val result = parsed?.let { JsonObject(it.filterKeys { key -> key != "generationRequest" }) }
    val normalized = result?.toString() ?: json
    if (result != null && normalized.length <= maxChars) return AgentToolModelResult(normalized, false)

    val generationText = if (result?.containsKey("generationType") == true) result["text"] as? JsonPrimitive else null
    val content = generationText?.content ?: normalized
    val contentKey = if (generationText == null) "preview" else "text"
    val metadataKeys = setOf("generationType", "chapterId", "chapterTitle", "wordCount",
        "wordRangeExceeded", "wordRangeUnder", "written", "previewSaved", "previewMessageId", "conflict")
    val metadata = result?.filter { (key, value) -> key in metadataKeys && value is JsonPrimitive }.orEmpty()
    var keepChars = (maxChars - 1_024).coerceAtLeast(0).coerceAtMost(content.length)
    while (true) {
        // 不在 UTF-16 代理对中间截开，避免模型上下文产生无效字符。
        if (keepChars > 0 && keepChars < content.length &&
            Character.isHighSurrogate(content[keepChars - 1]) && Character.isLowSurrogate(content[keepChars])) keepChars--
        val encoded = buildJsonObject {
            metadata.forEach { (key, value) ->
                put(key, if (value is JsonPrimitive && value.isString) JsonPrimitive(value.content.take(200)) else value)
            }
            put("truncated", true)
            put("note", "仅模型上下文已限长，完整工具参数和结果可在运行过程展开查看")
            put(contentKey, content.take(keepChars))
        }.toString()
        if (encoded.length <= maxChars || keepChars == 0) return AgentToolModelResult(encoded, true)
        keepChars = (keepChars - (encoded.length - maxChars)).coerceAtLeast(0)
    }
}
