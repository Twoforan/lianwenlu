package com.lianwenqi.app.agent.rules

import com.lianwenqi.app.agent.data.AgentWriteDraft
import com.lianwenqi.app.agent.data.entity.AgentWriteOperation
import com.lianwenqi.app.agent.data.entity.AgentWriteOperationStatus
import com.lianwenqi.app.agent.data.entity.AgentWriteOperationType
import com.lianwenqi.app.agent.data.entity.AgentWritePermissionPolicy
import com.lianwenqi.app.agent.data.entity.AgentWriteRiskLevel
import com.lianwenqi.app.agent.data.entity.AgentWriteTargetType
import com.lianwenqi.app.agent.execution.AgentExecutionPolicy
import com.lianwenqi.app.agent.tool.AgentExecutionContext
import com.lianwenqi.app.agent.tool.AgentToolArgs
import com.lianwenqi.app.agent.tool.AgentToolParseResult
import com.lianwenqi.app.agent.tool.AgentToolRegistry
import com.lianwenqi.app.agent.tool.AgentToolValidator
import com.lianwenqi.app.agent.write.AgentWriteProposalResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

class AgentPreferenceRuleToolsTest {
    private val context = AgentExecutionContext(2, 3, 4, bookId = null, nodeId = 5)
    private var rule = AgentPreferenceRule(id = 7, content = "不要更改人物名字", enabled = true, createdAt = 1, updatedAt = 2)
    private val drafts = mutableListOf<AgentWriteDraft>()

    private fun tools() = AgentPreferenceRuleTools(
        rulesOf = { listOf(rule) }, ruleOf = { if (it == rule.id) rule else null },
        propose = { draft ->
            drafts += draft
            val low = draft.riskLevel == AgentWriteRiskLevel.LOW_RISK_WRITE
            AgentWriteProposalResult(AgentWriteOperation(
                id = 11, taskId = draft.taskId, sessionId = draft.sessionId, toolName = draft.toolName,
                operationType = draft.operationType, targetType = draft.targetType, targetId = draft.targetId,
                bookId = draft.bookId, riskLevel = draft.riskLevel, idempotencyKey = draft.idempotencyKey,
                executionStatus = if (low) AgentWriteOperationStatus.SUCCEEDED else AgentWriteOperationStatus.WAITING_CONFIRMATION,
                createdTargetId = if (low) 12 else null
            ), requiresConfirmation = !low, autoExecuted = low)
        }
    ).create().associateBy { it.name }

    private fun args(block: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) =
        AgentToolArgs(buildJsonObject(block))

    @Test fun 新增规则无书籍也可用且无法夹带启用状态() = runTest {
        val tool = tools().getValue("create_preference_rule")
        val result = tool.execute(args { put("content", "  使用简体中文  ") }, context)
        assertTrue(result.success)
        assertFalse(result.writeRequiresConfirmation)
        val draft = drafts.single()
        assertEquals(AgentWriteRiskLevel.LOW_RISK_WRITE, draft.riskLevel)
        assertEquals("使用简体中文", draft.proposedContent)
        assertEquals(0L, draft.bookId)
        assertFalse(draft.reversible)
        assertFalse(Json.parseToJsonElement(result.contentJson).jsonObject.getValue("enabled").jsonPrimitive.content.toBoolean())
        assertTrue(AgentToolValidator().parse(tool, "{\"content\":\"规则\",\"enabled\":true}") is AgentToolParseResult.Failure)
    }

    @Test fun 绑定书籍不改变全局规则列表或写入目标() = runTest {
        val tools = tools()
        val contexts = listOf(context, context.copy(bookId = 101L, bookTitle = "第一本书"),
            context.copy(bookId = 202L, bookTitle = "第二本书"))
        val lists = contexts.map { tools.getValue("list_preference_rules").execute(args {}, it).contentJson }
        assertEquals(1, lists.distinct().size)
        contexts.forEach { current ->
            val calls = listOf(
                "create_preference_rule" to args { put("content", "全局规则") },
                "update_preference_rule" to args { put("ruleId", 7); put("content", "更新全局规则") },
                "delete_preference_rule" to args { put("ruleId", 7) },
                "set_preference_rule_enabled" to args { put("ruleId", 7); put("enabled", false) }
            )
            calls.forEach { (name, arguments) ->
                assertTrue(tools.getValue(name).execute(arguments, current).success)
                assertEquals(0L, drafts.last().bookId)
                assertEquals("全局规则偏好", drafts.last().bookTitleSnapshot)
            }
        }
        // 相同任务中的同一提议在换书后仍是同一个全局操作。
        assertEquals(4, drafts.map { it.idempotencyKey }.distinct().size)
    }

    @Test fun 编辑删除启用关闭始终生成高风险待确认操作() = runTest {
        val tools = tools()
        val calls = listOf(
            "update_preference_rule" to args { put("ruleId", 7); put("content", "保留所有人名") },
            "delete_preference_rule" to args { put("ruleId", 7) },
            "set_preference_rule_enabled" to args { put("ruleId", 7); put("enabled", false) }
        )
        calls.forEach { (name, args) ->
            val result = tools.getValue(name).execute(args, context)
            assertTrue(result.success)
            assertTrue(result.writeRequiresConfirmation)
            assertEquals(AgentWriteRiskLevel.HIGH_RISK_WRITE, drafts.last().riskLevel)
            assertFalse(drafts.last().reversible)
            assertTrue(drafts.last().beforeSnapshot.contains("不要更改人物名字"))
        }
        rule = rule.copy(enabled = false, updatedAt = 3)
        val result = tools.getValue("set_preference_rule_enabled").execute(args { put("ruleId", 7); put("enabled", true) }, context)
        assertTrue(result.writeRequiresConfirmation)
        assertEquals(AgentWriteRiskLevel.HIGH_RISK_WRITE, drafts.last().riskLevel)
    }

    @Test fun 空白无变化或缺失目标不产生写入提议() = runTest {
        val tools = tools()
        assertFalse(tools.getValue("create_preference_rule").execute(args { put("content", " \n ") }, context).success)
        assertFalse(tools.getValue("update_preference_rule").execute(args { put("ruleId", 7); put("content", rule.content) }, context).success)
        assertFalse(tools.getValue("set_preference_rule_enabled").execute(args { put("ruleId", 7); put("enabled", true) }, context).success)
        assertFalse(tools.getValue("delete_preference_rule").execute(args { put("ruleId", 99) }, context).success)
        assertTrue(drafts.isEmpty())
    }

    @Test fun 读取包括关闭规则且有分页信息() = runTest {
        rule = rule.copy(enabled = false)
        val data = tools().getValue("list_preference_rules").execute(args {}, context).contentJson
        val obj = Json.parseToJsonElement(data).jsonObject
        assertEquals("1", obj.getValue("total").jsonPrimitive.content)
        assertEquals("false", obj.getValue("rules").jsonArray.single().jsonObject.getValue("enabled").jsonPrimitive.content)
        val empty = tools().getValue("list_preference_rules").execute(args { put("offset", 1) }, context)
        assertTrue(Json.parseToJsonElement(empty.contentJson).jsonObject.getValue("rules").jsonArray.isEmpty())
    }

    @Test fun 自定义名称会出现在列表与待确认操作且旧正文更新不要求名称参数() = runTest {
        rule = rule.copy(name = "人设规则")
        val tools = tools()
        val payload = tools.getValue("list_preference_rules").execute(args {}, context).contentJson
        val listed = Json.parseToJsonElement(payload).jsonObject.getValue("rules").jsonArray.single().jsonObject
        assertEquals("人设规则", listed.getValue("name").jsonPrimitive.content)
        assertEquals("7", listed.getValue("id").jsonPrimitive.content)
        val result = tools.getValue("update_preference_rule").execute(args {
            put("ruleId", 7); put("content", "保留所有人名和称谓")
        }, context)
        assertTrue(result.success)
        assertTrue(result.writeRequiresConfirmation)
        assertEquals("人设规则", drafts.single().targetTitleSnapshot)
        assertTrue(drafts.single().beforeSnapshot.contains("人设规则"))
    }

    @Test fun 写入幂等键包含规则版本可识别预览后的修改() = runTest {
        val tool = tools().getValue("update_preference_rule")
        val args = args { put("ruleId", 7); put("content", "更新规则") }
        tool.execute(args, context)
        tool.execute(args, context)
        assertEquals(drafts[0].idempotencyKey, drafts[1].idempotencyKey)
        rule = rule.copy(updatedAt = 3)
        tool.execute(args, context)
        assertNotEquals(drafts[0].idempotencyKey, drafts[2].idempotencyKey)
    }

    @Test fun 所有规则工具可被注册规划和执行() {
        val registry = AgentToolRegistry()
        registry.registerAll(tools().values.toList())
        assertEquals(5, registry.all().size)
        registry.all().forEach { assertTrue(AgentExecutionPolicy.isCapabilityExecutable(it.capabilityKey)) }
    }

    @Test fun 低风险仅允许默认关闭新增其他规则操作不可降级() {
        AgentWritePermissionPolicy.all.forEach { policy ->
            assertTrue(AgentWritePermissionPolicy.canAutoExecute(AgentWriteRiskLevel.LOW_RISK_WRITE, policy))
            assertFalse(AgentWritePermissionPolicy.canAutoExecute(AgentWriteRiskLevel.HIGH_RISK_WRITE, policy))
        }
        assertFalse(AgentWriteRiskLevel.requiresExplicitConfirmation(AgentWriteRiskLevel.LOW_RISK_WRITE))
        assertThrows(IllegalArgumentException::class.java) {
            AgentPreferenceRuleWritePolicy.validate(AgentWriteOperationType.SET_PREFERENCE_RULE_ENABLED,
                AgentWriteTargetType.PREFERENCE_RULE, AgentWriteRiskLevel.LOW_RISK_WRITE, false)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AgentPreferenceRuleWritePolicy.validate(AgentWriteOperationType.UPDATE_CHAPTER_CONTENT,
                AgentWriteTargetType.CHAPTER, AgentWriteRiskLevel.LOW_RISK_WRITE, false)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AgentPreferenceRuleWritePolicy.validate(AgentWriteOperationType.CREATE_PREFERENCE_RULE,
                AgentWriteTargetType.PREFERENCE_RULE, AgentWriteRiskLevel.LOW_RISK_WRITE, true)
        }
    }
}
