package com.lianwenqi.app.agent.rules

import com.lianwenqi.app.agent.data.agentJson
import com.lianwenqi.app.agent.data.entity.AgentWriteOperation
import com.lianwenqi.app.agent.data.entity.AgentWriteOperationType
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive

internal data class AgentPreferenceRuleWriteResult(
    val afterSnapshot: String,
    val createdTargetId: Long? = null
)

/** 在现有 Room 写入事务中执行，规则数据和操作成功状态一起提交。 */
internal class AgentPreferenceRuleWriter(private val rules: AgentPreferenceRuleRepository) {
    suspend fun detectConflict(operation: AgentWriteOperation): String? {
        AgentPreferenceRuleWritePolicy.validate(
            operation.operationType, operation.targetType, operation.riskLevel, operation.reversible
        )
        require(operation.bookId == 0L) { "偏好规则是全局设置，不能绑定书籍" }
        if (operation.operationType == AgentWriteOperationType.CREATE_PREFERENCE_RULE) {
            require(operation.targetId == 0L) { "新增规则目标不正确" }
            checkContent(operation.proposedContent)
            val existing = rules.all()
            return when {
                existing.size >= AgentPreferenceRuleLimits.MAX_RULES -> "规则数量已达上限，请先整理规则"
                existing.any { it.content == operation.proposedContent.trim() } -> "相同规则已存在，未重复新增"
                else -> null
            }
        }
        val before = agentJson.decodeFromString(AgentPreferenceRule.serializer(), operation.beforeSnapshot)
        require(before.id == operation.targetId) { "规则快照目标不正确" }
        val current = rules.get(operation.targetId) ?: return "规则已被删除，请重新读取"
        if (current != before) return "规则已在预览后发生变化，请重新读取并确认"
        return when (operation.operationType) {
            AgentWriteOperationType.UPDATE_PREFERENCE_RULE -> {
                checkContent(operation.proposedContent)
                when {
                    current.content == operation.proposedContent.trim() -> "规则内容没有变化"
                    rules.all().any { it.id != current.id && it.content == operation.proposedContent.trim() } ->
                        "相同规则已存在"
                    else -> null
                }
            }
            AgentWriteOperationType.SET_PREFERENCE_RULE_ENABLED -> {
                if (current.enabled == enabledArgument(operation)) "规则已处于请求的状态" else null
            }
            AgentWriteOperationType.DELETE_PREFERENCE_RULE -> null
            else -> error("不支持的规则操作")
        }
    }

    suspend fun apply(operation: AgentWriteOperation): AgentPreferenceRuleWriteResult {
        return when (operation.operationType) {
            AgentWriteOperationType.CREATE_PREFERENCE_RULE -> {
                // 不读取模型传来的 enabled；低风险新增永远不激活规则。
                val id = rules.create(operation.proposedContent, enabled = false)
                val saved = rules.get(id) ?: error("新增后无法读取规则")
                AgentPreferenceRuleWriteResult(encode(saved), id)
            }
            AgentWriteOperationType.UPDATE_PREFERENCE_RULE -> {
                rules.update(operation.targetId, operation.proposedContent)
                AgentPreferenceRuleWriteResult(encode(rules.get(operation.targetId) ?: error("规则不存在")))
            }
            AgentWriteOperationType.DELETE_PREFERENCE_RULE -> {
                rules.delete(listOf(operation.targetId))
                AgentPreferenceRuleWriteResult("{}")
            }
            AgentWriteOperationType.SET_PREFERENCE_RULE_ENABLED -> {
                rules.setEnabled(listOf(operation.targetId), enabledArgument(operation))
                AgentPreferenceRuleWriteResult(encode(rules.get(operation.targetId) ?: error("规则不存在")))
            }
            else -> error("不支持的规则操作")
        }
    }

    private fun enabledArgument(operation: AgentWriteOperation): Boolean {
        val args = agentJson.parseToJsonElement(operation.argumentsJson) as? JsonObject
            ?: error("规则状态参数无法解析")
        return args["enabled"]?.jsonPrimitive?.booleanOrNull ?: error("缺少规则启用状态")
    }

    private fun checkContent(content: String) {
        require(content.isNotBlank()) { "规则内容不能为空" }
        require(content.length <= AgentPreferenceRuleLimits.MAX_CONTENT_CHARS) { "规则内容超出长度上限" }
    }

    private fun encode(rule: AgentPreferenceRule): String =
        agentJson.encodeToString(AgentPreferenceRule.serializer(), rule)
}
