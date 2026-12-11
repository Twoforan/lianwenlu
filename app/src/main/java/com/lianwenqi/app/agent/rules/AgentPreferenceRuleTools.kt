package com.lianwenqi.app.agent.rules

import com.lianwenqi.app.agent.data.AgentWriteDraft
import com.lianwenqi.app.agent.data.agentJson
import com.lianwenqi.app.agent.data.entity.AgentWriteOperationStatus
import com.lianwenqi.app.agent.data.entity.AgentWriteOperationType
import com.lianwenqi.app.agent.data.entity.AgentWriteTargetType
import com.lianwenqi.app.agent.data.jsonPayload
import com.lianwenqi.app.agent.tool.AgentExecutionContext
import com.lianwenqi.app.agent.tool.AgentTool
import com.lianwenqi.app.agent.tool.AgentToolParam
import com.lianwenqi.app.agent.tool.AgentToolParamType
import com.lianwenqi.app.agent.tool.AgentToolPermission
import com.lianwenqi.app.agent.tool.AgentToolResult
import com.lianwenqi.app.agent.write.AgentWriteProposalResult
import com.lianwenqi.app.ai.PromptDiagnostics
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** 与界面共用规则仓库；所有变更经过现有可审计的写入服务。 */
class AgentPreferenceRuleTools(
    private val rulesOf: suspend () -> List<AgentPreferenceRule>,
    private val ruleOf: suspend (Long) -> AgentPreferenceRule?,
    private val propose: suspend (AgentWriteDraft) -> AgentWriteProposalResult
) {
    fun create(): List<AgentTool> = listOf(listRules(), createRule(), updateRule(), deleteRule(), setEnabled())

    private fun listRules() = AgentTool(
        toolKey = "list_preference_rules",
        name = "list_preference_rules",
        description = "分页读取全局偏好规则，包括规则ID、名称、内容和启用状态；修改、删除或启停前先读取目标。",
        capabilityKey = "READ_PREFERENCE_RULES",
        parameters = listOf(
            AgentToolParam("offset", AgentToolParamType.INT, "跳过的规则数量，默认0", minValue = 0),
            AgentToolParam("limit", AgentToolParamType.INT, "每页数量，默认5，最多5条", minValue = 1, maxValue = 5)
        )
    ) { args, _ ->
        val all = rulesOf()
        val offset = args.int("offset")
        val page = all.drop(offset).take(args.int("limit", 5))
        AgentToolResult.ok(buildJsonObject {
            put("total", all.size)
            put("offset", offset)
            put("hasMore", offset + page.size < all.size)
            putJsonArray("rules") {
                page.forEach { rule ->
                    add(buildJsonObject {
                        put("id", rule.id)
                        put("name", rule.displayName)
                        put("content", rule.content)
                        put("enabled", rule.enabled)
                        put("updatedAt", rule.updatedAt)
                    })
                }
            }
        }.toString(), "已读取 ${page.size} 条偏好规则（共 ${all.size} 条）")
    }

    private fun createRule() = AgentTool(
        toolKey = "create_preference_rule",
        name = "create_preference_rule",
        description = "新增一条全局偏好规则（低风险，可直接保存）。新规则始终关闭；启用必须另行提议并经用户确认。",
        capabilityKey = "CREATE_PREFERENCE_RULE",
        permissionLevel = AgentToolPermission.CREATE,
        parameters = listOf(contentParam())
    ) { args, context ->
        proposeRule(context, "create_preference_rule", AgentWriteOperationType.CREATE_PREFERENCE_RULE,
            content = args.string("content").trim())
    }

    private fun updateRule() = AgentTool(
        toolKey = "update_preference_rule",
        name = "update_preference_rule",
        description = "提议编辑一条全局偏好规则；高风险，用户逐项确认后执行，保留原启用状态。",
        capabilityKey = "UPDATE_PREFERENCE_RULE",
        permissionLevel = AgentToolPermission.UPDATE,
        parameters = listOf(idParam(), contentParam())
    ) { args, context ->
        val rule = ruleOf(args.long("ruleId")) ?: return@AgentTool AgentToolResult.fail("规则不存在")
        val content = args.string("content").trim()
        if (rule.content == content) return@AgentTool AgentToolResult.fail("规则内容没有变化")
        proposeRule(context, "update_preference_rule", AgentWriteOperationType.UPDATE_PREFERENCE_RULE,
            rule, content)
    }

    private fun deleteRule() = AgentTool(
        toolKey = "delete_preference_rule",
        name = "delete_preference_rule",
        description = "提议删除一条全局偏好规则；高风险，用户逐项确认后执行。",
        capabilityKey = "DELETE_PREFERENCE_RULE",
        // 删除仍通过受控写入，而非开放注册表原本拒绝的直接 DELETE 权限。
        permissionLevel = AgentToolPermission.UPDATE,
        parameters = listOf(idParam())
    ) { args, context ->
        val rule = ruleOf(args.long("ruleId")) ?: return@AgentTool AgentToolResult.fail("规则不存在")
        proposeRule(context, "delete_preference_rule", AgentWriteOperationType.DELETE_PREFERENCE_RULE, rule)
    }

    private fun setEnabled() = AgentTool(
        toolKey = "set_preference_rule_enabled",
        name = "set_preference_rule_enabled",
        description = "提议启用或关闭一条全局偏好规则；两种操作均为高风险，必须由用户逐项确认。",
        capabilityKey = "SET_PREFERENCE_RULE_ENABLED",
        permissionLevel = AgentToolPermission.UPDATE,
        parameters = listOf(idParam(), AgentToolParam(
            "enabled", AgentToolParamType.BOOLEAN, "true启用，false关闭", required = true
        ))
    ) { args, context ->
        val rule = ruleOf(args.long("ruleId")) ?: return@AgentTool AgentToolResult.fail("规则不存在")
        val enabled = args.boolean("enabled")
        if (rule.enabled == enabled) return@AgentTool AgentToolResult.fail("规则已处于请求的状态")
        proposeRule(context, "set_preference_rule_enabled", AgentWriteOperationType.SET_PREFERENCE_RULE_ENABLED,
            rule, enabled = enabled)
    }

    private suspend fun proposeRule(
        context: AgentExecutionContext,
        toolName: String,
        operationType: String,
        rule: AgentPreferenceRule? = null,
        content: String = "",
        enabled: Boolean? = null
    ): AgentToolResult {
        if (operationType == AgentWriteOperationType.CREATE_PREFERENCE_RULE ||
            operationType == AgentWriteOperationType.UPDATE_PREFERENCE_RULE) {
            if (content.isBlank()) return AgentToolResult.fail("规则内容不能为空")
            if (content.length > AgentPreferenceRuleLimits.MAX_CONTENT_CHARS) {
                return AgentToolResult.fail("规则不能超过 ${AgentPreferenceRuleLimits.MAX_CONTENT_CHARS} 字")
            }
        }
        val action = when (operationType) {
            AgentWriteOperationType.CREATE_PREFERENCE_RULE -> "新增偏好规则（默认关闭）"
            AgentWriteOperationType.UPDATE_PREFERENCE_RULE -> "编辑偏好规则 #${rule?.id}"
            AgentWriteOperationType.DELETE_PREFERENCE_RULE -> "删除偏好规则 #${rule?.id}"
            else -> "${if (enabled == true) "启用" else "关闭"}偏好规则 #${rule?.id}"
        }
        val before = rule?.let { agentJson.encodeToString(AgentPreferenceRule.serializer(), it) } ?: "{}"
        val arguments = jsonPayload { enabled?.let { put("enabled", it) } }
        val preview = when (operationType) {
            AgentWriteOperationType.DELETE_PREFERENCE_RULE -> "将删除规则 #${rule?.id}：\n${rule?.content}"
            AgentWriteOperationType.SET_PREFERENCE_RULE_ENABLED ->
                "状态：${if (enabled == true) "启用" else "关闭"}\n${rule?.content}"
            else -> content
        }
        val key = "preference-rule:${context.taskId}:${context.nodeId ?: 0}:$toolName:" +
            PromptDiagnostics.hash("${rule?.id ?: 0}:$before:$content:$arguments")
        val result = propose(AgentWriteDraft(
            taskId = context.taskId,
            sessionId = context.sessionId,
            nodeId = context.nodeId,
            toolName = toolName,
            operationType = operationType,
            targetType = AgentWriteTargetType.PREFERENCE_RULE,
            targetId = rule?.id ?: 0L,
            bookId = 0L,
            targetTitleSnapshot = rule?.displayName ?: "新偏好规则",
            bookTitleSnapshot = "全局规则偏好",
            riskLevel = AgentPreferenceRuleWritePolicy.riskFor(operationType),
            argumentsJson = arguments,
            beforeSnapshot = before,
            proposedContent = preview,
            operationSummary = action,
            reversible = false,
            idempotencyKey = key
        ))
        val operation = result.operation
        val waiting = result.requiresConfirmation
        val succeeded = operation.executionStatus == AgentWriteOperationStatus.SUCCEEDED
        if (!waiting && !succeeded) {
            return AgentToolResult.fail(result.errorMessage.ifBlank { operation.errorMessage.ifBlank { "规则操作未完成" } },
                writeOperationId = operation.id)
        }
        return AgentToolResult.ok(jsonPayload {
            put("writeOperationId", operation.id)
            put("status", operation.executionStatus)
            put("requiresConfirmation", waiting)
            put("summary", action)
            if (operationType == AgentWriteOperationType.CREATE_PREFERENCE_RULE) put("enabled", false)
            operation.createdTargetId?.let { put("ruleId", it) }
            rule?.let { put("ruleId", it.id) }
        }, if (waiting) "$action，等待用户确认" else "$action，已完成",
            writeOperationId = operation.id, writeRequiresConfirmation = waiting)
    }

    private fun idParam() = AgentToolParam(
        "ruleId", AgentToolParamType.LONG, "list_preference_rules 返回的规则ID", required = true, minValue = 1
    )

    private fun contentParam() = AgentToolParam(
        "content", AgentToolParamType.STRING, "一条完整的偏好规则", required = true,
        minLength = 1, maxLength = AgentPreferenceRuleLimits.MAX_CONTENT_CHARS
    )
}
