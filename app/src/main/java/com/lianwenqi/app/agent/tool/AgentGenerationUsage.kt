package com.lianwenqi.app.agent.tool

import com.lianwenqi.app.agent.data.agentJson
import com.lianwenqi.app.agent.data.entity.AgentToolExecution
import com.lianwenqi.app.agent.data.entity.AgentToolStatus
import com.lianwenqi.app.agent.planning.AgentModelUsage
import com.lianwenqi.app.ai.ChapterGenerationResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/** 生文子请求的真实用量随完整工具结果保存，不依赖可能被截断的模型上下文。 */
internal object AgentGenerationUsage {
    private const val KEY = "generationUsage"
    private val toolNames = setOf("generate_chapter_content", "generate_chapter_synopsis")

    fun toJson(result: ChapterGenerationResult): JsonObject = buildJsonObject {
        put("promptTokens", result.promptTokens)
        put("completionTokens", result.completionTokens)
        put("cachedTokens", result.cachedTokens ?: -1)
    }

    /** 对象存在但字段缺失时保留未知，不能把未报告的缓存量当成 0。 */
    fun fromJson(result: JsonObject): AgentModelUsage? {
        if (!result.containsKey(KEY)) return null
        val usage = result[KEY] as? JsonObject
        fun counter(name: String): Int? = (usage?.get(name) as? JsonPrimitive)
            ?.intOrNull?.takeIf { it >= 0 }
        return AgentModelUsage(
            promptTokens = counter("promptTokens") ?: -1,
            completionTokens = counter("completionTokens") ?: 0,
            cachedTokens = counter("cachedTokens") ?: -1
        )
    }

    /** 未发送请求的校验失败不计入；旧生成记录缺少统计时按未知处理。 */
    private fun of(execution: AgentToolExecution): AgentModelUsage? {
        if (execution.toolName !in toolNames) return null
        val result = runCatching { agentJson.parseToJsonElement(execution.resultJson) as? JsonObject }
            .getOrNull()
        result?.let { fromJson(it) }?.let { return it }
        val request = result?.get("generationRequest") as? JsonObject
        return if (execution.status == AgentToolStatus.SUCCEEDED ||
            result?.containsKey("generationType") == true || !request.isNullOrEmpty()
        ) AgentModelUsage() else null
    }

    /** 每个持久化执行只计一次，包括已收到用量后保存失败或被取消的生成。 */
    fun aggregate(
        executions: List<AgentToolExecution>,
        taskId: Long,
        nodeIds: Set<Long>
    ): AgentModelUsage? = executions.asSequence()
        .filter { it.taskId == taskId && it.nodeId in nodeIds }
        .distinctBy { it.id }
        .mapNotNull(::of)
        .fold(null as AgentModelUsage?) { total, usage ->
            if (total == null) usage else add(total, usage)
        }

    fun add(base: AgentModelUsage, additional: AgentModelUsage?): AgentModelUsage {
        if (additional == null) return base
        fun sum(left: Int, right: Int): Int =
            if (left < 0 || right < 0) -1 else
                (left.toLong() + right).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return AgentModelUsage(
            promptTokens = sum(base.promptTokens, additional.promptTokens),
            completionTokens = sum(base.completionTokens, additional.completionTokens),
            cachedTokens = sum(base.cachedTokens, additional.cachedTokens)
        )
    }
}
