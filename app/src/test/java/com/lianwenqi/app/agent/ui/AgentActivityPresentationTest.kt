package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.agent.data.entity.AgentClarification
import com.lianwenqi.app.agent.data.entity.AgentClarificationStatus
import com.lianwenqi.app.agent.data.entity.AgentExecutionNode
import com.lianwenqi.app.agent.data.entity.AgentModelRequest
import com.lianwenqi.app.agent.data.entity.AgentModelRequestStatus
import com.lianwenqi.app.agent.data.entity.AgentNodeStatus
import com.lianwenqi.app.agent.data.entity.AgentNodeType
import com.lianwenqi.app.agent.data.entity.AgentTask
import com.lianwenqi.app.agent.data.entity.AgentTaskStatus
import com.lianwenqi.app.agent.data.entity.AgentToolExecution
import com.lianwenqi.app.agent.data.entity.AgentToolStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentActivityPresentationTest {
    @Test
    fun generationDetailsShowOwnUsageWithoutDependingOnMainAgentStats() {
        for ((cached, expected) in listOf("800" to "80%", "0" to "0%", "null" to "暂无供应商数据")) {
            val generation = tool(id = 2, taskId = 1, nodeId = 10, status = AgentToolStatus.FAILED,
                result = """{"generationType":"CONTENT","text":"草稿","generationUsage":{"promptTokens":1000,"completionTokens":200,"cachedTokens":$cached}}""")
                .copy(toolName = "generate_chapter_content")
            val item = buildAgentActivityPresentation(task = task(status = AgentTaskStatus.FAILED),
                tools = listOf(generation)).items.single { it.id == "tool:2" }
            val usage = item.details.single { it.first == "生文模型用量" }.second
            assertTrue(usage.contains("输入 1000 / 输出 200"))
            assertTrue(usage.contains("缓存命中率：$expected"))
        }
    }

    @Test
    fun legacyGenerationDetailsDoNotInventUsage() {
        val generation = tool(id = 2, taskId = 1, nodeId = 10, status = AgentToolStatus.SUCCEEDED,
            result = """{"generationType":"CONTENT","text":"旧草稿"}""")
            .copy(toolName = "generate_chapter_content")
        val item = buildAgentActivityPresentation(task = task(status = AgentTaskStatus.COMPLETED),
            tools = listOf(generation)).items.single { it.id == "tool:2" }
        assertTrue(item.details.none { it.first == "生文模型用量" })
    }

    @Test
    fun failedModelRequestDetailsKeepAllReceivedTextAfterRetry() {
        val task = task(status = AgentTaskStatus.COMPLETED)
        val partial = "失败请求的正文".repeat(600)
        val reasoning = "失败请求的思考".repeat(600)
        val failed = request(
            id = 1, taskId = task.id, nodeId = 10, runId = "run-a",
            status = AgentModelRequestStatus.FAILED
        ).copy(partialContent = partial, reasoning = reasoning, toolCallCount = 0)
        val retry = request(
            id = 2, taskId = task.id, nodeId = 10, runId = "run-a",
            status = AgentModelRequestStatus.SUCCEEDED, startedAt = 200
        )

        val presentation = buildAgentActivityPresentation(task = task, modelRequests = listOf(failed, retry))
        val item = presentation.items.single { it.id == "model:1" }
        assertEquals(AgentActivityState.FAILED, item.state)
        assertEquals("分析失败", item.title)
        assertEquals(partial, item.details.single { it.first == "已接收正文" }.second)
        assertEquals(reasoning, item.details.single { it.first == "已接收思考" }.second)
        assertTrue(item.details.single { it.first == "响应状态" }.second.contains("请求未完成"))
        assertTrue(presentation.items.single { it.id == "model:2" }.details.isEmpty())
    }

    @Test
    fun reasoningOnlyFailureHasAccessibleRequestDetails() {
        val task = task(status = AgentTaskStatus.FAILED)
        val failed = request(
            id = 1, taskId = task.id, nodeId = 10, runId = "run-a",
            status = AgentModelRequestStatus.FAILED
        ).copy(reasoning = "还没有正文的思考", toolCallCount = 0)

        val item = buildAgentActivityPresentation(task = task, modelRequests = listOf(failed)).items.single()
        assertEquals(AgentActivityState.FAILED, item.state)
        assertTrue(item.details.none { it.first == "已接收正文" })
        assertEquals("还没有正文的思考", item.details.single { it.first == "已接收思考" }.second)
    }

    @Test
    fun newModelThinkingAppearsAfterSeveralToolsInTimestampOrder() {
        val task = task(status = AgentTaskStatus.RUNNING, currentNodeId = 10, runId = "run-a")
        val node = node(id = 10, taskId = task.id, nodeKey = "run-a:step", status = AgentNodeStatus.RUNNING, startedAt = 100)
        val requests = listOf(
            request(id = 1, taskId = task.id, nodeId = 10, runId = "run-a", status = AgentModelRequestStatus.SUCCEEDED, startedAt = 110, completedAt = 140),
            request(id = 2, taskId = task.id, nodeId = 10, runId = "run-a", status = AgentModelRequestStatus.STARTED, startedAt = 400)
        )
        val tools = listOf(
            tool(id = 3, taskId = task.id, nodeId = 10, status = AgentToolStatus.SUCCEEDED, startedAt = 200),
            tool(id = 4, taskId = task.id, nodeId = 10, status = AgentToolStatus.SUCCEEDED, startedAt = 300)
        )

        val presentation = buildAgentActivityPresentation(task, listOf(node), tools, requests)

        assertEquals(
            listOf("node:10", "model:1", "tool:3", "tool:4", "model:2"),
            presentation.items.map { it.id }
        )
        assertEquals(AgentActivityKind.THINKING, presentation.items.last().kind)
        assertEquals(AgentActivityState.RUNNING, presentation.items.last().state)
        assertEquals("正在思考", presentation.title)
        assertEquals(AgentActivityState.RUNNING, presentation.state)
    }

    @Test
    fun pendingQuestionAndWritesRemainSeparateWaitingItems() {
        val task = task(status = AgentTaskStatus.WAITING_CONFIRMATION)
        val presentation = buildAgentActivityPresentation(
            task = task,
            pendingQuestion = "要保留这个角色设定吗？",
            pendingWriteCount = 2
        )

        val question = presentation.items.single { it.kind == AgentActivityKind.QUESTION }
        val confirmation = presentation.items.single { it.kind == AgentActivityKind.CONFIRMATION }
        assertEquals(AgentActivityState.WAITING, question.state)
        assertEquals(AgentActivityState.WAITING, confirmation.state)
        assertEquals("要保留这个角色设定吗？", question.details.single().second)
        assertTrue(confirmation.subtitle.contains("2 项"))
        assertEquals(AgentActivityKind.QUESTION, presentation.kind)
        assertEquals(AgentActivityState.WAITING, presentation.state)
    }

    @Test
    fun answeredClarificationsStayVisibleAlongsideCurrentQuestion() {
        val task = task(status = AgentTaskStatus.RUNNING)
        val answered = AgentClarification(
            id = 7,
            sessionId = task.sessionId,
            taskId = task.id,
            question = "主角叫什么？",
            status = AgentClarificationStatus.ANSWERED,
            answer = "林青",
            createdAt = 100,
            answeredAt = 200
        )
        val pending = answered.copy(
            id = 8,
            question = "故事发生在哪座城？",
            status = AgentClarificationStatus.PENDING,
            answer = "",
            createdAt = 300,
            answeredAt = null
        )

        val presentation = buildAgentActivityPresentation(
            task = task,
            clarifications = listOf(answered, pending),
            pendingQuestion = pending.question
        )

        val history = presentation.items.single { it.id == "question:7" }
        assertEquals(AgentActivityState.SUCCEEDED, history.state)
        assertEquals("林青", history.details.single { it.first == "答案" }.second)
        assertEquals(1, presentation.items.count { it.kind == AgentActivityKind.QUESTION && it.id == "pending-question" })
        assertEquals(AgentActivityState.WAITING, presentation.state)
    }

    @Test
    fun cancelledTaskStopsStaleRunningRecordsAndUserEndRemainsCompleted() {
        val cancelled = task(
            status = AgentTaskStatus.CANCELLED,
            currentNodeId = 10,
            runId = "run-a",
            error = "用户取消任务"
        )
        val node = node(id = 10, taskId = cancelled.id, nodeKey = "run-a:step", status = AgentNodeStatus.RUNNING)
        val tool = tool(id = 11, taskId = cancelled.id, nodeId = 10, status = AgentToolStatus.RUNNING)
        val model = request(id = 12, taskId = cancelled.id, nodeId = 10, runId = "run-a", status = AgentModelRequestStatus.STARTED)

        val cancelledPresentation = buildAgentActivityPresentation(cancelled, listOf(node), listOf(tool), listOf(model))
        assertEquals(AgentActivityState.STOPPED, cancelledPresentation.state)
        assertTrue(cancelledPresentation.items.all { it.state == AgentActivityState.STOPPED })
        assertFalse(cancelledPresentation.items.any { it.title.contains("分析中") || it.subtitle.contains("进行中") })

        val userEnded = cancelled.copy(errorMessage = AgentTask.USER_ENDED_REASON)
        val endedPresentation = buildAgentActivityPresentation(userEnded, listOf(node), listOf(tool), listOf(model))
        assertEquals("任务完成", endedPresentation.title)
        assertEquals(AgentActivityState.SUCCEEDED, endedPresentation.state)
    }

    @Test
    fun taskAndRunFilteringSuppressesOldActivityDuringRecovery() {
        val task = task(status = AgentTaskStatus.RUNNING, currentNodeId = 22, runId = "run-new")
        val current = node(id = 22, taskId = task.id, nodeKey = "run-new:step", status = AgentNodeStatus.RUNNING)
        val previousRun = node(id = 21, taskId = task.id, nodeKey = "run-old:step", status = AgentNodeStatus.RUNNING)
        val otherTaskNode = node(id = 90, taskId = 90, nodeKey = "run-new:step", status = AgentNodeStatus.RUNNING)
        val oldTool = tool(id = 30, taskId = task.id, nodeId = 21, status = AgentToolStatus.RUNNING)
        val otherTaskTool = tool(id = 31, taskId = 90, nodeId = 22, status = AgentToolStatus.RUNNING)
        val oldRequest = request(id = 40, taskId = task.id, nodeId = 22, runId = "run-old", status = AgentModelRequestStatus.STARTED)
        val otherTaskRequest = request(id = 41, taskId = 90, nodeId = 22, runId = "run-new", status = AgentModelRequestStatus.STARTED)

        val presentation = buildAgentActivityPresentation(
            task = task,
            nodes = listOf(previousRun, current, otherTaskNode),
            tools = listOf(oldTool, otherTaskTool),
            modelRequests = listOf(oldRequest, otherTaskRequest),
            recovering = true
        )

        assertTrue(presentation.items.none { it.id.endsWith(":90") || it.id.endsWith(":31") || it.id.endsWith(":41") })
        assertEquals(AgentActivityState.STOPPED, presentation.items.single { it.id == "node:21" }.state)
        assertEquals(AgentActivityState.WAITING, presentation.items.single { it.id == "node:22" }.state)
        assertEquals(AgentActivityState.STOPPED, presentation.items.single { it.id == "tool:30" }.state)
        assertEquals(AgentActivityState.STOPPED, presentation.items.single { it.id == "model:40" }.state)
        assertEquals("正在恢复执行", presentation.title)
        assertEquals(AgentActivityState.RUNNING, presentation.state)
    }

    @Test
    fun toolDetailsRemainCompleteAndUnknownOutcomesAreExplicit() {
        val task = task(status = AgentTaskStatus.RUNNING, currentNodeId = 10, runId = "run-a")
        val huge = "x".repeat(5_000)
        val uncertain = tool(
            id = 2,
            taskId = task.id,
            nodeId = 10,
            displayName = "章节检索",
            status = AgentToolStatus.UNCERTAIN,
            arguments = """{"query":"$huge"}""",
            result = """{"count":"$huge"}""",
            error = "无法确认调用结果",
            attempt = 2,
            durationMs = 123
        )
        val unknownRequest = request(
            id = 3,
            taskId = task.id,
            nodeId = 10,
            runId = "run-a",
            status = AgentModelRequestStatus.UNKNOWN
        )

        val presentation = buildAgentActivityPresentation(task = task, tools = listOf(uncertain), modelRequests = listOf(unknownRequest))
        val toolItem = presentation.items.single { it.kind == AgentActivityKind.TOOL }
        val modelItem = presentation.items.single { it.kind == AgentActivityKind.THINKING }

        assertEquals("章节检索", toolItem.title)
        assertEquals("第 2 次调用 · 状态待核实", toolItem.subtitle)
        assertEquals(123L, toolItem.durationMs)
        assertEquals(uncertain.argumentsJson, toolItem.details.single { it.first == "参数" }.second)
        assertEquals(uncertain.resultJson, toolItem.details.single { it.first == "结果" }.second)
        assertEquals(uncertain.toolName, toolItem.details.single { it.first == "工具" }.second)
        assertTrue(toolItem.details.any { it.first == "错误" })
        assertEquals(AgentActivityState.FAILED, toolItem.state)
        assertTrue(toolItem.details.any { it.second.contains("UNCERTAIN") })
        assertTrue(modelItem.title.contains("未知"))
        assertTrue(modelItem.subtitle.contains("待核实"))
        assertEquals(AgentActivityState.FAILED, modelItem.state)
    }

    @Test
    fun pendingNodesAreFilteredAndTimelineIsStableAndUntruncated() {
        val task = task(status = AgentTaskStatus.RUNNING, currentNodeId = 8, runId = "run-a")
        val nodes = (1L..8L).map { sequence ->
            node(
                id = sequence,
                taskId = task.id,
                nodeKey = "run-a:step-$sequence",
                sequence = sequence,
                status = if (sequence == 8L) AgentNodeStatus.RUNNING else AgentNodeStatus.COMPLETED,
                startedAt = 100L + sequence
            )
        } + node(id = 99, taskId = task.id, nodeKey = "run-a:pending", sequence = 99, status = AgentNodeStatus.PENDING)

        val first = buildAgentActivityPresentation(task = task, nodes = nodes)
        val second = buildAgentActivityPresentation(task = task, nodes = nodes.reversed())

        assertEquals(8, first.items.size)
        assertEquals((1L..8L).map { "node:$it" }, first.items.map { it.id })
        assertEquals(first.items.map { it.id }, second.items.map { it.id })
        assertFalse(first.items.any { it.id == "node:99" })
    }

    @Test
    fun emptyPlanningShowsStageButEmptyRecordsNeverClaimSuccess() {
        val planningTask = task(status = AgentTaskStatus.PLANNING)
        val planning = buildAgentActivityPresentation(task = planningTask)
        assertEquals(AgentActivityState.RUNNING, planning.state)
        assertEquals("正在规划", planning.title)
        assertTrue(planning.items.none { it.state == AgentActivityState.SUCCEEDED })

        val emptyTask = task(status = AgentTaskStatus.CREATED)
        val empty = buildAgentActivityPresentation(task = emptyTask)
        assertEquals(AgentActivityState.PENDING, empty.state)
        assertFalse(empty.state == AgentActivityState.SUCCEEDED)
    }

    private fun task(
        id: Long = 1,
        status: String,
        currentNodeId: Long? = null,
        runId: String = "",
        error: String = ""
    ) = AgentTask(
        id = id,
        sessionId = 5,
        title = "测试任务",
        userGoal = "执行测试任务",
        status = status,
        currentNodeId = currentNodeId,
        executionRunId = runId,
        errorMessage = error,
        createdAt = 1,
        updatedAt = 1
    )

    private fun node(
        id: Long,
        taskId: Long,
        nodeKey: String,
        status: String,
        sequence: Long = id,
        startedAt: Long? = 100,
        completedAt: Long? = null,
        nodeType: String = AgentNodeType.PLAN_STEP
    ) = AgentExecutionNode(
        id = id,
        taskId = taskId,
        nodeKey = nodeKey,
        nodeType = nodeType,
        title = "步骤 $sequence",
        status = status,
        sequence = sequence,
        startedAt = startedAt,
        completedAt = completedAt,
        createdAt = startedAt ?: 1
    )

    private fun tool(
        id: Long,
        taskId: Long,
        nodeId: Long?,
        status: String,
        displayName: String = "",
        arguments: String = "{}",
        result: String = "{}",
        error: String = "",
        attempt: Int = 1,
        startedAt: Long? = 100,
        durationMs: Long? = null
    ) = AgentToolExecution(
        id = id,
        taskId = taskId,
        nodeId = nodeId,
        toolName = "search_chapter",
        toolDisplayName = displayName,
        status = status,
        argumentsJson = arguments,
        resultJson = result,
        errorMessage = error,
        attempt = attempt,
        startedAt = startedAt,
        durationMs = durationMs,
        createdAt = startedAt ?: 1
    )

    private fun request(
        id: Long,
        taskId: Long,
        nodeId: Long?,
        runId: String,
        status: String,
        startedAt: Long = 100,
        completedAt: Long? = if (status == AgentModelRequestStatus.STARTED) null else startedAt + 10
    ) = AgentModelRequest(
        id = id,
        taskId = taskId,
        nodeId = nodeId,
        runId = runId,
        requestKey = "request-$id",
        status = status,
        toolCallCount = 1,
        startedAt = startedAt,
        completedAt = completedAt,
        latencyMs = completedAt?.minus(startedAt)
    )
}
