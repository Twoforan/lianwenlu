package com.lianwenqi.app.agent.planning

import com.lianwenqi.app.agent.context.AgentContextCompressor
import com.lianwenqi.app.agent.rules.AgentPreferenceRule
import com.lianwenqi.app.ai.AiError
import com.lianwenqi.app.data.entity.ChatRole
import kotlinx.coroutines.CancellationException
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ModelEndpoint
import com.lianwenqi.app.data.entity.ApiType
import com.lianwenqi.app.data.entity.Provider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentPlannerTest {

    private val endpoint = ModelEndpoint(
        provider = Provider(
            id = 1,
            name = "测试供应商",
            baseUrl = "https://example.com",
            apiType = ApiType.CHAT_COMPLETIONS,
            apiKey = "sk-test"
        ),
        modelName = "planner-model",
        temperature = 0.8f,
        maxTokens = 4096,
        systemPrompt = "普通聊天系统提示"
    )

    private val validPlan = """
        {
          "schemaVersion": 1,
          "taskTitle": "检查第三卷人物关系连续性",
          "goalSummary": "检查人物关系是否与前文设定冲突",
          "thinkingSummary": "先确认资料来源，再核对事件变化。",
          "needsClarification": false,
          "clarificationQuestions": [],
          "steps": [
            {
              "stepId": "step_001",
              "title": "确定核查范围",
              "description": "明确第三卷涉及的人物及关系",
              "capabilityKey": "READ_STORY_CONTEXT",
              "expectedOutput": "人物与关系清单",
              "dependencies": [],
              "riskLevel": "LOW"
            }
          ]
        }
    """.trimIndent()

    @Test
    fun 修复请求和继续规划均重新读取启停规则() = runBlocking {
        var loads = 0
        var calls = 0
        val client = AgentModelClient(
            endpointFor = { endpoint },
            invoke = { _, turns ->
                calls++
                val system = turns.first { it.role == ChatRole.SYSTEM }.content
                assertTrue(system.contains("本轮用户的明确指令"))
                if (calls == 1) {
                    assertTrue(system.contains("规则第一版"))
                    AiResult.ok("需要修复的非JSON")
                } else {
                    assertFalse(system.contains("规则第一版"))
                    assertFalse(system.contains("已禁用规则"))
                    if (calls == 2) assertTrue(system.contains("规则第二版"))
                    else assertFalse(system.contains("规则第二版"))
                    AiResult.ok(validPlan)
                }
            }
        )
        val planner = AgentPlanner(client, preferenceRulesProvider = {
            loads++
            when (loads) {
                1 -> listOf(preferenceRule("规则第一版"))
                2 -> listOf(preferenceRule("规则第二版"), preferenceRule("已禁用规则", false))
                else -> emptyList()
            }
        })
        val first = planner.plan(1L, "明确本轮要求", "", null, attachmentText = "附件资料")
        assertTrue(first is AgentPlanningResult.Success)
        assertTrue(first.trace.systemPrompt.contains("规则第二版"))
        assertTrue(planner.plan(1L, "继续任务", "", null) is AgentPlanningResult.Success)
        assertEquals(3, loads)
        assertEquals(3, calls)
    }

    @Test
    fun 压缩后规划系统规则仍完整保留() = runBlocking {
        val compressorClient = AgentModelClient(
            endpointFor = { endpoint },
            invoke = { _, _ -> AiResult.ok("压缩后普通资料") }
        )
        val client = AgentModelClient(
            endpointFor = { endpoint.copy(contextWindow = 4096) },
            invoke = { _, turns ->
                assertTrue(turns.first().content.contains("保留偏好原文"))
                assertTrue(turns.any { it.content.contains("压缩后普通资料") })
                AiResult.ok(validPlan)
            }
        )
        val result = AgentPlanner(
            client,
            contextCompressor = AgentContextCompressor(compressorClient, triggerRatio = 0.01f),
            preferenceRulesProvider = { listOf(preferenceRule("保留偏好原文")) }
        ).plan(1L, "资料很多".repeat(100), "", null)
        assertTrue(result is AgentPlanningResult.Success)
        assertTrue(result.trace.systemPrompt.contains("保留偏好原文"))
    }

    @Test
    fun 首次或修复前规则读取失败均不再请求模型() = runBlocking {
        for (failAt in 1..2) {
            var loads = 0
            var calls = 0
            val client = AgentModelClient(
                endpointFor = { endpoint },
                invoke = { _, _ -> calls++; AiResult.ok("需要修复") }
            )
            val planner = AgentPlanner(client, preferenceRulesProvider = {
                loads++
                if (loads == failAt) error("数据库不可读")
                emptyList()
            })
            val result = planner.plan(1L, "目标", "", null)
            assertTrue(result is AgentPlanningResult.Failure)
            assertTrue((result as AgentPlanningResult.Failure).message.contains("偏好规则加载失败"))
            assertEquals(failAt - 1, calls)
        }
    }

    @Test
    fun 拆分修复前规则读取失败不能回退为旧计划成功() = runBlocking {
        var loads = 0
        var calls = 0
        val oversized = validPlan.replace("确定核查范围", "读取12个节点")
        val client = AgentModelClient(
            endpointFor = { endpoint },
            invoke = { _, _ -> calls++; AiResult.ok(oversized) }
        )
        val result = AgentPlanner(client, preferenceRulesProvider = {
            loads++
            if (loads == 2) error("规则读取失败")
            listOf(preferenceRule("旧轮偏好"))
        }).plan(1L, "目标", "", null)
        assertTrue(result is AgentPlanningResult.Failure)
        assertTrue((result as AgentPlanningResult.Failure).message.contains("偏好规则加载失败"))
        assertEquals(2, loads)
        assertEquals(1, calls)
    }

    @Test
    fun 规则读取取消不会转成规划失败() = runBlocking {
        val cancellation = CancellationException("停止规划")
        var called = false
        val client = AgentModelClient(
            endpointFor = { endpoint },
            invoke = { _, _ -> called = true; AiResult.ok(validPlan) }
        )
        try {
            AgentPlanner(client, preferenceRulesProvider = { throw cancellation })
                .plan(1L, "目标", "", null)
            org.junit.Assert.fail("取消必须传播")
        } catch (e: CancellationException) {
            org.junit.Assert.assertSame(cancellation, e)
        }
        assertFalse(called)
    }

    private fun preferenceRule(content: String, enabled: Boolean = true) =
        AgentPreferenceRule(1L, content, enabled, 1L, 1L)

    private fun plannerReturning(content: String): AgentPlanner {
        val client = AgentModelClient(
            endpointFor = { endpoint },
            invoke = { _, _ -> AiResult.ok(content) }
        )
        return AgentPlanner(client)
    }

    @Test
    fun 正常生成计划并返回可审计信息() = runBlocking {
        val result = plannerReturning(validPlan).plan(
            modelId = 1L,
            goal = "帮我检查第三卷人物关系",
            sessionTitle = "第三卷检查",
            book = null
        )
        assertTrue(result is AgentPlanningResult.Success)
        val success = result as AgentPlanningResult.Success
        assertEquals("检查第三卷人物关系连续性", success.plan.taskTitle)
        assertEquals(1, success.plan.steps.size)
        assertTrue(success.validation.isValid)
        assertTrue(success.trace.systemPrompt.contains("任务规划 Agent"))
        assertTrue(success.trace.systemPrompt.contains("READ_OUTLINE"))
        assertTrue(success.trace.systemPrompt.contains("每步最多处理 5 个对象"))
        assertTrue(success.trace.userPrompt.contains("帮我检查第三卷人物关系"))
        assertFalse(success.trace.systemPrompt.contains("普通聊天系统提示"))
        assertEquals("planner-model", success.trace.modelName)
    }

    @Test
    fun 补充指导时把已有计划作为调整基础() = runBlocking {
        val previous = """{"schemaVersion":1,"taskTitle":"旧计划","goalSummary":"旧目标"}"""
        val result = plannerReturning(validPlan).plan(
            modelId = 1L,
            goal = "帮我检查第三卷人物关系",
            sessionTitle = "第三卷检查",
            book = null,
            clarificationAnswers = listOf("只看第二卷"),
            previousPlanJson = previous
        )
        assertTrue(result is AgentPlanningResult.Success)
        val prompt = (result as AgentPlanningResult.Success).trace.userPrompt
        assertTrue(prompt.contains("当前已有计划"))
        assertTrue(prompt.contains("旧计划"))
        assertTrue(prompt.contains("不要从头重新分析"))
        assertTrue(prompt.contains("只看第二卷"))
    }

    @Test
    fun 非法JSON返回失败而不是把原文当计划() = runBlocking {
        val result = plannerReturning("这不是 JSON").plan(1L, "目标", "", null)
        assertTrue(result is AgentPlanningResult.Failure)
        assertTrue((result as AgentPlanningResult.Failure).message.contains("计划解析失败"))
    }

    @Test
    fun 结构校验失败返回失败() = runBlocking {
        // 依赖不存在的步骤：归一化不会修复依赖关系，校验应仍然失败
        val brokenDependency = validPlan.replaceFirst(
            "\"dependencies\": []",
            "\"dependencies\": [\"ghost_step\"]"
        )
        val result = plannerReturning(brokenDependency).plan(1L, "目标", "", null)
        assertTrue(result is AgentPlanningResult.Failure)
        assertTrue((result as AgentPlanningResult.Failure).message.contains("校验未通过"))
    }

    @Test
    fun 模型失败时返回失败并保留错误() = runBlocking {
        val client = AgentModelClient(
            endpointFor = { endpoint },
            invoke = { _, _ -> AiResult.fail(AiError.Timeout()) }
        )
        val result = AgentPlanner(client).plan(1L, "目标", "", null)
        assertTrue(result is AgentPlanningResult.Failure)
        assertEquals("请求超时", (result as AgentPlanningResult.Failure).message)
    }

    @Test
    fun 单步批量过大时要求模型拆分后重新返回计划() = runBlocking {
        val bigBatchPlan = """
            {
              "schemaVersion": 1,
              "taskTitle": "建立大纲",
              "goalSummary": "按世界建立大纲节点",
              "thinkingSummary": "先读取再创建。",
              "needsClarification": false,
              "clarificationQuestions": [],
              "steps": [
                {
                  "stepId": "step_001",
                  "title": "按十世界建立大纲节点",
                  "description": "共 12 个节点，含人设与世界观",
                  "capabilityKey": "CREATE_OUTLINE_NODE",
                  "expectedOutput": "12 个大纲节点",
                  "dependencies": [],
                  "riskLevel": "LOW"
                }
              ]
            }
        """.trimIndent()
        val splitPlan = """
            {
              "schemaVersion": 1,
              "taskTitle": "建立大纲",
              "goalSummary": "按世界建立大纲节点",
              "thinkingSummary": "拆分后分批创建。",
              "needsClarification": false,
              "clarificationQuestions": [],
              "steps": [
                {
                  "stepId": "step_001",
                  "title": "创建第1-5个大纲节点",
                  "description": "创建前 5 个世界的大纲节点",
                  "capabilityKey": "CREATE_OUTLINE_NODE",
                  "expectedOutput": "5 个大纲节点",
                  "dependencies": [],
                  "riskLevel": "LOW"
                },
                {
                  "stepId": "step_002",
                  "title": "创建第6-10个大纲节点",
                  "description": "创建剩余世界的大纲节点",
                  "capabilityKey": "CREATE_OUTLINE_NODE",
                  "expectedOutput": "5 个大纲节点",
                  "dependencies": ["step_001"],
                  "riskLevel": "LOW"
                }
              ]
            }
        """.trimIndent()

        var calls = 0
        val client = AgentModelClient(
            endpointFor = { endpoint },
            invoke = { _, turns ->
                calls++
                if (calls == 1) {
                    AiResult.ok(bigBatchPlan)
                } else {
                    assertTrue(turns.last().content.contains("每步最多处理 5 个"))
                    AiResult.ok(splitPlan)
                }
            }
        )
        val result = AgentPlanner(client).plan(1L, "按世界建立大纲", "", null)
        assertTrue(result is AgentPlanningResult.Success)
        assertEquals(2, (result as AgentPlanningResult.Success).plan.steps.size)
        assertEquals(2, calls)
    }
}
