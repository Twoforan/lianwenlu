package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.agent.data.agentJson
import com.lianwenqi.app.agent.tool.AgentGenerationUsage
import com.lianwenqi.app.ai.CacheRateCalculator
import com.lianwenqi.app.ai.describe
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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

internal enum class AgentActivityKind {
    THINKING,
    GENERATION,
    TOOL,
    QUESTION,
    STEP,
    CONFIRMATION,
    RECOVERY
}

internal enum class AgentActivityState {
    RUNNING,
    WAITING,
    SUCCEEDED,
    FAILED,
    STOPPED,
    PENDING
}

internal data class AgentActivityItem(
    val id: String,
    val kind: AgentActivityKind,
    val title: String,
    val subtitle: String = "",
    val state: AgentActivityState,
    val timestamp: Long,
    val durationMs: Long? = null,
    val details: List<Pair<String, String>> = emptyList()
)

internal data class AgentActivityPresentation(
    val title: String,
    val subtitle: String,
    val state: AgentActivityState,
    val kind: AgentActivityKind,
    val items: List<AgentActivityItem>
)

private const val MAX_TITLE_CHARS = 180
private const val MAX_SUBTITLE_CHARS = 320
private const val MAX_QUESTION_CHARS = 1_000
private const val MAX_ANSWER_CHARS = 2_000

/**
 * 公开执行证据到聊天时间线的纯 Kotlin 映射。
 *
 * 读取公开执行状态和真实工具请求 / 结果，不推测模型隐藏推理。每个来源先转换成节点，再按事件时间升序排列；相同时间保留来源列表中的顺序，
 * 同时用来源类型保证节点 → 模型请求 → 工具 → 用户交互的稳定顺序。
 */
internal fun buildAgentActivityPresentation(
    task: AgentTask? = null,
    nodes: List<AgentExecutionNode> = emptyList(),
    tools: List<AgentToolExecution> = emptyList(),
    modelRequests: List<AgentModelRequest> = emptyList(),
    clarifications: List<AgentClarification> = emptyList(),
    pendingQuestion: String? = null,
    planning: Boolean = false,
    recovering: Boolean = false,
    pendingWriteCount: Int = 0,
    fallbackStatus: String? = null
): AgentActivityPresentation {
    val visibleTaskId = task?.id
    val visibleNodes = nodes.filter { visibleTaskId == null || it.taskId == visibleTaskId }
    val visibleTools = tools.filter { visibleTaskId == null || it.taskId == visibleTaskId }
    val visibleRequests = modelRequests.filter { visibleTaskId == null || it.taskId == visibleTaskId }
    val visibleClarifications = clarifications.filter {
        visibleTaskId == null || it.taskId == visibleTaskId
    }

    val modelNodeIds = visibleRequests.mapNotNull { it.nodeId }.toSet()
    val toolNodeIds = visibleTools.mapNotNull { it.nodeId }.toSet()
    val sourceItems = mutableListOf<SourceActivity>()

    visibleNodes.forEachIndexed { index, node ->
        if (node.status == AgentNodeStatus.PENDING) return@forEachIndexed
        // THINKING / PLANNING / TOOL_CALL / TASK_COMPLETE are persistence containers in older
        // runs. If their real request or tool is present, the child evidence is enough; retain
        // normal plan steps so the user can see the actual work that was performed.
        val isContainer = node.nodeType in CONTAINER_NODE_TYPES
        val hasChildEvidence = node.id in modelNodeIds || node.id in toolNodeIds
        if (node.nodeType == AgentNodeType.TASK_COMPLETE || (isContainer && hasChildEvidence)) {
            return@forEachIndexed
        }
        sourceItems += SourceActivity(
            item = nodeItem(node, task, recovering),
            sourceRank = SOURCE_NODE,
            sourceIndex = index
        )
    }

    visibleRequests.forEachIndexed { index, request ->
        sourceItems += SourceActivity(
            item = modelRequestItem(request, task, recovering),
            sourceRank = SOURCE_MODEL,
            sourceIndex = index
        )
    }

    visibleTools.forEachIndexed { index, tool ->
        sourceItems += SourceActivity(
            item = toolItem(tool, task, recovering),
            sourceRank = SOURCE_TOOL,
            sourceIndex = index
        )
    }

    val requestedQuestion = pendingQuestion?.trim()?.takeIf { it.isNotEmpty() }
    val recordPendingQuestions = visibleClarifications
        .filter { it.status == AgentClarificationStatus.PENDING && it.question.isNotBlank() }
        .sortedWith(compareBy<AgentClarification> { it.createdAt }.thenBy { it.id })
    val pendingQuestionText = requestedQuestion ?: recordPendingQuestions.lastOrNull()?.question?.trim()

    visibleClarifications.forEachIndexed { index, clarification ->
        // The active question is represented by one synthetic item below. This prevents a
        // Room refresh from showing the same question twice while retaining all answered history.
        if (clarification.status == AgentClarificationStatus.PENDING) return@forEachIndexed
        sourceItems += SourceActivity(
            item = clarificationItem(clarification, index, task),
            sourceRank = SOURCE_QUESTION,
            sourceIndex = index
        )
    }

    val taskTerminal = task?.status?.let { it in AgentTaskStatus.terminal } == true
    val taskPaused = task?.status == AgentTaskStatus.PAUSED
    val taskWaiting = task?.status == AgentTaskStatus.WAITING_CONFIRMATION
    val effectiveWriteCount = pendingWriteCount.coerceAtLeast(0)
    val baseTimestamp = maxTimestamp(sourceItems.map { it.item.timestamp }, task?.updatedAt ?: 0L)

    pendingQuestionText?.let { question ->
        sourceItems += SourceActivity(
            item = AgentActivityItem(
                id = "pending-question",
                kind = AgentActivityKind.QUESTION,
                title = "等待你的回答",
                subtitle = limit(question, MAX_QUESTION_CHARS),
                state = if (taskTerminal) AgentActivityState.STOPPED else AgentActivityState.WAITING,
                timestamp = baseTimestamp,
                details = listOf("问题" to limit(question, MAX_QUESTION_CHARS))
            ),
            sourceRank = SOURCE_SYNTHETIC_QUESTION,
            sourceIndex = 0
        )
    }

    if (effectiveWriteCount > 0 || (taskWaiting && pendingQuestionText.isNullOrBlank())) {
        sourceItems += SourceActivity(
            item = AgentActivityItem(
                id = "pending-confirmation",
                kind = AgentActivityKind.CONFIRMATION,
                title = "等待确认",
                subtitle = "$effectiveWriteCount 项写入等待确认",
                state = if (taskTerminal) AgentActivityState.STOPPED else AgentActivityState.WAITING,
                timestamp = baseTimestamp,
                details = listOf("待确认" to "$effectiveWriteCount 项写入操作")
            ),
            sourceRank = SOURCE_SYNTHETIC_CONFIRMATION,
            sourceIndex = 0
        )
    }

    val hasRunningEvidence = sourceItems.any { it.item.state == AgentActivityState.RUNNING }
    if (recovering) {
        sourceItems += SourceActivity(
            item = AgentActivityItem(
                id = "recovery",
                kind = AgentActivityKind.RECOVERY,
                title = "正在恢复执行",
                subtitle = "正在核对中断的步骤和工具状态",
                state = if (taskTerminal || taskPaused || taskWaiting) {
                    AgentActivityState.WAITING
                } else {
                    AgentActivityState.RUNNING
                },
                timestamp = baseTimestamp,
            ),
            sourceRank = SOURCE_SYNTHETIC_RECOVERY,
            sourceIndex = 0
        )
    }

    if ((planning || task?.status == AgentTaskStatus.PLANNING) &&
        !visibleRequests.any { it.status == AgentModelRequestStatus.STARTED }
    ) {
        sourceItems += SourceActivity(
            item = AgentActivityItem(
                id = "planning",
                kind = AgentActivityKind.THINKING,
                title = "正在规划",
                subtitle = "正在整理执行步骤",
                state = if (taskTerminal || taskPaused || taskWaiting) {
                    AgentActivityState.WAITING
                } else {
                    AgentActivityState.RUNNING
                },
                timestamp = baseTimestamp,
            ),
            sourceRank = SOURCE_SYNTHETIC_PLANNING,
            sourceIndex = 0
        )
    }

    val hasCurrentStage = sourceItems.any {
        it.item.state == AgentActivityState.RUNNING || it.item.state == AgentActivityState.WAITING
    }
    val trimmedFallback = fallbackStatus?.trim()?.takeIf { it.isNotEmpty() }
    if (trimmedFallback != null && !hasCurrentStage && !taskTerminal && !taskPaused && !taskWaiting) {
        val fallback = fallbackActivity(trimmedFallback, baseTimestamp)
        sourceItems += SourceActivity(
            item = fallback,
            sourceRank = SOURCE_SYNTHETIC_FALLBACK,
            sourceIndex = 0
        )
    }

    // A RUNNING task with no persisted record is a legitimate short window between writes. Show
    // its current stage, but never turn an empty task into a fake successful completion.
    if (sourceItems.isEmpty() && task != null) {
        val emptyStage = when (task.status) {
            AgentTaskStatus.RUNNING -> AgentActivityItem(
                id = "current-stage",
                kind = AgentActivityKind.STEP,
                title = "正在处理",
                subtitle = taskContext(task),
                state = AgentActivityState.RUNNING,
                timestamp = task.updatedAt
            )
            AgentTaskStatus.PLANNING -> AgentActivityItem(
                id = "current-stage",
                kind = AgentActivityKind.THINKING,
                title = "正在规划",
                subtitle = "正在整理执行步骤",
                state = AgentActivityState.RUNNING,
                timestamp = task.updatedAt
            )
            AgentTaskStatus.PAUSED -> AgentActivityItem(
                id = "current-stage",
                kind = AgentActivityKind.STEP,
                title = "任务已暂停",
                subtitle = task.errorMessage.takeIf { it.isNotBlank() } ?: taskContext(task),
                state = AgentActivityState.WAITING,
                timestamp = task.updatedAt
            )
            AgentTaskStatus.WAITING_CONFIRMATION -> AgentActivityItem(
                id = "current-stage",
                kind = AgentActivityKind.CONFIRMATION,
                title = "等待确认",
                subtitle = "计划或写入操作等待你的确认",
                state = AgentActivityState.WAITING,
                timestamp = task.updatedAt
            )
            AgentTaskStatus.CREATED -> AgentActivityItem(
                id = "current-stage",
                kind = AgentActivityKind.STEP,
                title = "等待开始",
                subtitle = taskContext(task),
                state = AgentActivityState.PENDING,
                timestamp = task.updatedAt
            )
            else -> null
        }
        emptyStage?.let {
            sourceItems += SourceActivity(it, SOURCE_SYNTHETIC_FALLBACK, 0)
        }
    }

    val items = sourceItems
        .sortedWith(
            compareBy<SourceActivity> { it.item.timestamp }
                .thenBy { it.sourceRank }
                .thenBy { it.sourceIndex }
        )
        .map { it.item }

    return presentationSummary(
        task = task,
        items = items,
        pendingQuestion = pendingQuestionText,
        pendingWriteCount = effectiveWriteCount,
        planning = planning || task?.status == AgentTaskStatus.PLANNING,
        recovering = recovering,
        fallbackStatus = trimmedFallback
    )
}

private data class SourceActivity(
    val item: AgentActivityItem,
    val sourceRank: Int,
    val sourceIndex: Int
)

private const val SOURCE_NODE = 0
private const val SOURCE_MODEL = 1
private const val SOURCE_TOOL = 2
private const val SOURCE_QUESTION = 3
private const val SOURCE_SYNTHETIC_QUESTION = 4
private const val SOURCE_SYNTHETIC_CONFIRMATION = 5
private const val SOURCE_SYNTHETIC_RECOVERY = 6
private const val SOURCE_SYNTHETIC_PLANNING = 7
private const val SOURCE_SYNTHETIC_FALLBACK = 8

private val CONTAINER_NODE_TYPES = setOf(
    AgentNodeType.THINKING,
    AgentNodeType.PLANNING,
    AgentNodeType.TOOL_CALL,
    AgentNodeType.TASK_COMPLETE
)

private fun nodeItem(node: AgentExecutionNode, task: AgentTask?, recovering: Boolean): AgentActivityItem {
    val current = isCurrentNode(task, node)
    val rawState = nodeState(node.status)
    val state = adjustActiveState(rawState, current, task, recovering)
    val title = node.title.trim().takeIf { it.isNotEmpty() }
        ?: node.description.trim().takeIf { it.isNotEmpty() }
        ?: nodeTypeTitle(node.nodeType)
    val reason = node.errorMessage.trim()
    val subtitle = when {
        reason.isNotEmpty() && node.status == AgentNodeStatus.FAILED ->
            "失败：${limit(reason, MAX_SUBTITLE_CHARS)}"
        reason.isNotEmpty() && node.status == AgentNodeStatus.SKIPPED ->
            "已跳过：${limit(reason, MAX_SUBTITLE_CHARS)}"
        reason.isNotEmpty() && node.status == AgentNodeStatus.CANCELLED ->
            "已取消：${limit(reason, MAX_SUBTITLE_CHARS)}"
        state == AgentActivityState.STOPPED && rawState == AgentActivityState.RUNNING ->
            "已停止（旧执行记录）"
        state == AgentActivityState.WAITING && rawState == AgentActivityState.RUNNING ->
            "等待任务继续"
        node.description.isNotBlank() -> limit(node.description.trim(), MAX_SUBTITLE_CHARS)
        else -> nodeStateText(node.status)
    }
    return AgentActivityItem(
        id = "node:${nodeToken(node)}",
        kind = if (node.nodeType == AgentNodeType.WAIT_CONFIRM) {
            AgentActivityKind.CONFIRMATION
        } else {
            AgentActivityKind.STEP
        },
        title = limit(title, MAX_TITLE_CHARS),
        subtitle = subtitle,
        state = state,
        timestamp = node.startedAt ?: node.createdAt,
        durationMs = duration(node.startedAt, node.completedAt),
    )
}

private fun modelRequestItem(
    request: AgentModelRequest,
    task: AgentTask?,
    recovering: Boolean
): AgentActivityItem {
    val current = isCurrentModelRequest(task, request)
    val rawState = modelState(request.status)
    val state = adjustActiveState(rawState, current, task, recovering)
    val title = when {
        request.status == AgentModelRequestStatus.STARTED && state == AgentActivityState.RUNNING -> "思考 / 分析中"
        request.status == AgentModelRequestStatus.STARTED && state == AgentActivityState.WAITING -> "分析等待继续"
        request.status == AgentModelRequestStatus.STARTED -> "分析已停止"
        request.status == AgentModelRequestStatus.SUCCEEDED -> "分析完成"
        request.status == AgentModelRequestStatus.FAILED -> "分析失败"
        request.status == AgentModelRequestStatus.UNKNOWN -> "分析状态未知"
        request.status == AgentModelRequestStatus.CANCELLED -> "分析已取消"
        else -> "模型请求：${request.status}"
    }
    val timing = duration(request.startedAt, request.completedAt, request.latencyMs)
    val extras = buildList {
        if (request.toolCallCount > 0) add("工具调用 ${request.toolCallCount} 次")
        request.failureKind.takeIf { it.isNotBlank() }?.let { add("原因：${limit(it, 120)}") }
        request.errorMessage.takeIf { it.isNotBlank() }?.let { add(limit(it, MAX_SUBTITLE_CHARS)) }
        if (request.status == AgentModelRequestStatus.UNKNOWN) {
            add("状态未知（UNKNOWN），待核实")
        }
    }
    return AgentActivityItem(
        id = "model:${modelRequestToken(request)}",
        kind = AgentActivityKind.THINKING,
        title = title,
        subtitle = extras.joinToString(" · "),
        state = state,
        timestamp = request.startedAt,
        durationMs = timing,
        details = agentModelRequestResponseDetails(request)
    )
}

internal fun agentModelRequestResponseDetails(request: AgentModelRequest): List<Pair<String, String>> = buildList {
    if (request.partialContent.isNotEmpty() || request.reasoning.isNotEmpty()) {
        add("响应状态" to "请求未完成；以下为已接收片段，未作为成功结果或工具调用执行")
    }
    if (request.partialContent.isNotEmpty()) add("已接收正文" to request.partialContent)
    if (request.reasoning.isNotEmpty()) add("已接收思考" to request.reasoning)
}

private fun toolItem(tool: AgentToolExecution, task: AgentTask?, recovering: Boolean): AgentActivityItem {
    val current = isCurrentTool(task, tool)
    val rawState = toolState(tool.status)
    val state = adjustActiveState(rawState, current, task, recovering)
    val displayName = tool.toolDisplayName.trim().takeIf { it.isNotEmpty() } ?: tool.toolName
    val duration = duration(tool.startedAt, tool.completedAt, tool.durationMs)
    val generation = tool.toolName in setOf("generate_chapter_content", "generate_chapter_synopsis")
    val resultObject = if (generation) runCatching {
        agentJson.parseToJsonElement(tool.resultJson) as? JsonObject
    }.getOrNull() else null
    val request = resultObject?.get("generationRequest") as? JsonObject
    val resultText = if (request != null) {
        JsonObject(resultObject.filterKeys { it != "generationRequest" }).toString()
    } else tool.resultJson
    val details = buildList {
        add("工具" to tool.toolName)
        add("参数" to tool.argumentsJson.ifBlank { "{}" })
        resultObject?.let(AgentGenerationUsage::fromJson)?.let { usage ->
            add("生文模型用量" to buildString {
                append("输入 ${if (usage.promptTokens >= 0) usage.promptTokens else "未知"} / 输出 ${usage.completionTokens} tokens · ")
                append(CacheRateCalculator.of(usage.promptTokens, usage.cachedTokens)
                    .describe(usage.promptTokens, usage.cachedTokens))
            })
        }
        if (request != null) {
            add("生文模型配置" to JsonObject(request.filterKeys { it != "turns" && it != "systemPrompt" }).toString())
            (request["systemPrompt"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }?.let {
                add("发送给生文模型的系统指令" to it)
            }
            (request["turns"] as? JsonArray)?.forEachIndexed { index, element ->
                val turn = element as? JsonObject
                val role = (turn?.get("role") as? JsonPrimitive)?.content.orEmpty()
                val content = (turn?.get("content") as? JsonPrimitive)?.content
                add("发送给生文模型的消息 ${index + 1} · $role" to (content ?: element.toString()))
            }
        } else if (generation) {
            add("生文请求" to if (state == AgentActivityState.RUNNING) "正在组装生文请求" else "此记录未保存生文请求详情")
        }
        if (resultText.isNotBlank() && resultText != "{}") add("结果" to resultText)
        else if (state == AgentActivityState.RUNNING || state == AgentActivityState.PENDING) add("结果" to "等待工具返回")
        else if (tool.status == AgentToolStatus.SUCCEEDED) add("结果" to "{}")
        tool.errorMessage.takeIf { it.isNotBlank() }?.let { add("错误" to it) }
        if (tool.status == AgentToolStatus.UNCERTAIN) add("状态" to "UNCERTAIN：无法确认工具是否已完成，请核对实际数据")
    }
    val attempt = if (tool.attempt > 1) "第 ${tool.attempt} 次调用" else "调用"
    val subtitle = when {
        tool.status == AgentToolStatus.UNCERTAIN && state != AgentActivityState.RUNNING -> "$attempt · 状态待核实"
        generation -> (if (tool.toolName == "generate_chapter_content") "生成章节正文" else "生成章节梗概") + " · $attempt"
        else -> attempt
    }
    val title = if (generation) when (state) {
        AgentActivityState.RUNNING -> "Agent 正在调用生文模型"
        AgentActivityState.SUCCEEDED -> "生文模型调用完成"
        AgentActivityState.FAILED -> "生文模型调用失败"
        AgentActivityState.WAITING -> "生文模型调用等待继续"
        AgentActivityState.STOPPED -> "生文模型调用已停止"
        AgentActivityState.PENDING -> "等待调用生文模型"
    } else limit(displayName, MAX_TITLE_CHARS)
    return AgentActivityItem(
        id = "tool:${toolToken(tool)}",
        kind = if (generation) AgentActivityKind.GENERATION else AgentActivityKind.TOOL,
        title = title, subtitle = limit(subtitle, MAX_SUBTITLE_CHARS), state = state,
        timestamp = tool.startedAt ?: tool.createdAt, durationMs = duration, details = details
    )
}

private fun clarificationItem(
    clarification: AgentClarification,
    index: Int,
    task: AgentTask?
): AgentActivityItem {
    val status = clarification.status
    val answered = status == AgentClarificationStatus.ANSWERED || clarification.answer.isNotBlank()
    val rawState = when {
        answered -> AgentActivityState.SUCCEEDED
        status == AgentClarificationStatus.CANCELLED -> AgentActivityState.STOPPED
        status == AgentClarificationStatus.PENDING -> AgentActivityState.WAITING
        else -> AgentActivityState.FAILED
    }
    val state = if (task?.status?.let { it in AgentTaskStatus.terminal } == true && rawState == AgentActivityState.WAITING) {
        AgentActivityState.STOPPED
    } else {
        rawState
    }
    val question = limit(clarification.question.trim().ifEmpty { "用户补充信息" }, MAX_QUESTION_CHARS)
    val answer = limit(clarification.answer.trim(), MAX_ANSWER_CHARS)
    val subtitle = when {
        answered -> if (answer.isBlank()) "已回答" else "回答：$answer"
        status == AgentClarificationStatus.CANCELLED -> "问题已取消"
        status == AgentClarificationStatus.PENDING -> "等待回答"
        else -> "澄清状态未知：${limit(status, 100)}"
    }
    val details = buildList {
        add("问题" to question)
        if (answer.isNotBlank()) add("答案" to answer)
    }
    return AgentActivityItem(
        id = "question:${if (clarification.id > 0) clarification.id else "${clarification.createdAt}:$index"}",
        kind = AgentActivityKind.QUESTION,
        title = question,
        subtitle = subtitle,
        state = state,
        timestamp = clarification.answeredAt ?: clarification.createdAt,
        details = details
    )
}

private fun presentationSummary(
    task: AgentTask?,
    items: List<AgentActivityItem>,
    pendingQuestion: String?,
    pendingWriteCount: Int,
    planning: Boolean,
    recovering: Boolean,
    fallbackStatus: String?
): AgentActivityPresentation {
    val userEnded = task?.status == AgentTaskStatus.CANCELLED &&
        task.errorMessage == AgentTask.USER_ENDED_REASON
    val taskStatus = task?.status

    if (taskStatus == AgentTaskStatus.COMPLETED || userEnded) {
        return AgentActivityPresentation(
            title = "任务完成",
            subtitle = if (userEnded) AgentTask.USER_ENDED_REASON else taskContext(task),
            state = AgentActivityState.SUCCEEDED,
            kind = AgentActivityKind.STEP,
            items = items
        )
    }
    if (taskStatus == AgentTaskStatus.FAILED) {
        return AgentActivityPresentation(
            title = "执行失败",
            subtitle = task?.errorMessage?.takeIf { it.isNotBlank() } ?: "任务执行失败",
            state = AgentActivityState.FAILED,
            kind = AgentActivityKind.STEP,
            items = items
        )
    }
    if (taskStatus == AgentTaskStatus.CANCELLED) {
        return AgentActivityPresentation(
            title = "任务已取消",
            subtitle = task?.errorMessage?.takeIf { it.isNotBlank() } ?: "已停止执行",
            state = AgentActivityState.STOPPED,
            kind = AgentActivityKind.STEP,
            items = items
        )
    }
    if (taskStatus == AgentTaskStatus.PAUSED) {
        return AgentActivityPresentation(
            title = "任务已暂停",
            subtitle = task?.errorMessage?.takeIf { it.isNotBlank() } ?: "可继续执行",
            state = AgentActivityState.WAITING,
            kind = AgentActivityKind.STEP,
            items = items
        )
    }

    // The active user interaction wins over recovery/model/tool evidence. WAITING_CONFIRMATION
    // is shared by plan approval, ask-user clarification, and controlled writes.
    if (!pendingQuestion.isNullOrBlank()) {
        return AgentActivityPresentation(
            title = "等待你的回答",
            subtitle = limit(pendingQuestion, MAX_QUESTION_CHARS),
            state = AgentActivityState.WAITING,
            kind = AgentActivityKind.QUESTION,
            items = items
        )
    }
    if (pendingWriteCount > 0 || taskStatus == AgentTaskStatus.WAITING_CONFIRMATION) {
        return AgentActivityPresentation(
            title = "等待确认",
            subtitle = if (pendingWriteCount > 0) {
                "$pendingWriteCount 项写入等待确认"
            } else {
                "计划或写入操作等待你的确认"
            },
            state = AgentActivityState.WAITING,
            kind = AgentActivityKind.CONFIRMATION,
            items = items
        )
    }
    if (recovering) {
        return AgentActivityPresentation(
            title = "正在恢复执行",
            subtitle = "正在核对中断的步骤和工具状态",
            state = AgentActivityState.RUNNING,
            kind = AgentActivityKind.RECOVERY,
            items = items
        )
    }
    if (planning) {
        return AgentActivityPresentation(
            title = "正在规划",
            subtitle = "正在整理执行步骤",
            state = AgentActivityState.RUNNING,
            kind = AgentActivityKind.THINKING,
            items = items
        )
    }

    val active = items.lastOrNull {
        it.state == AgentActivityState.RUNNING || it.state == AgentActivityState.WAITING
    }
    if (active != null) {
        val title = when {
            active.kind == AgentActivityKind.QUESTION -> "等待你的回答"
            active.kind == AgentActivityKind.CONFIRMATION -> "等待确认"
            active.kind == AgentActivityKind.RECOVERY -> "正在恢复执行"
            active.kind == AgentActivityKind.GENERATION -> active.title
            active.kind == AgentActivityKind.THINKING && active.state == AgentActivityState.RUNNING -> "正在思考"
            active.kind == AgentActivityKind.TOOL && active.state == AgentActivityState.RUNNING ->
                "正在使用 ${active.title}"
            active.state == AgentActivityState.WAITING -> "等待继续"
            else -> active.title
        }
        return AgentActivityPresentation(
            title = title,
            subtitle = active.subtitle,
            state = active.state,
            kind = active.kind,
            items = items
        )
    }

    if (taskStatus == AgentTaskStatus.RUNNING) {
        return AgentActivityPresentation(
            title = "正在处理",
            subtitle = taskContext(task),
            state = AgentActivityState.RUNNING,
            kind = AgentActivityKind.STEP,
            items = items
        )
    }

    fallbackStatus?.let { fallback ->
        val parsed = fallbackActivity(fallback, items.lastOrNull()?.timestamp ?: task?.updatedAt ?: 0L)
        return AgentActivityPresentation(
            title = parsed.title,
            subtitle = parsed.subtitle,
            state = parsed.state,
            kind = parsed.kind,
            items = items
        )
    }

    val latestFailure = items.lastOrNull { it.state == AgentActivityState.FAILED }
    if (latestFailure != null) {
        return AgentActivityPresentation(
            title = "执行失败",
            subtitle = latestFailure.subtitle,
            state = AgentActivityState.FAILED,
            kind = latestFailure.kind,
            items = items
        )
    }
    val latestStopped = items.lastOrNull { it.state == AgentActivityState.STOPPED }
    if (latestStopped != null && items.none { it.state == AgentActivityState.SUCCEEDED }) {
        return AgentActivityPresentation(
            title = "已停止",
            subtitle = latestStopped.subtitle,
            state = AgentActivityState.STOPPED,
            kind = latestStopped.kind,
            items = items
        )
    }
    val latestSuccess = items.lastOrNull { it.state == AgentActivityState.SUCCEEDED }
    if (latestSuccess != null) {
        return AgentActivityPresentation(
            title = latestSuccess.title,
            subtitle = latestSuccess.subtitle,
            state = AgentActivityState.SUCCEEDED,
            kind = latestSuccess.kind,
            items = items
        )
    }

    val emptyTitle = if (task == null) "暂无活动" else "等待开始"
    return AgentActivityPresentation(
        title = emptyTitle,
        subtitle = if (task == null) "" else taskContext(task),
        state = AgentActivityState.PENDING,
        kind = AgentActivityKind.STEP,
        items = items
    )
}

private fun fallbackActivity(status: String, timestamp: Long): AgentActivityItem {
    val normalized = status.lowercase()
    val (kind, state) = when {
        normalized.contains("恢复") || normalized.contains("recover") ->
            AgentActivityKind.RECOVERY to AgentActivityState.RUNNING
        normalized.contains("回答") || normalized.contains("问题") || normalized.contains("question") ->
            AgentActivityKind.QUESTION to AgentActivityState.WAITING
        normalized.contains("确认") || normalized.contains("confirm") ->
            AgentActivityKind.CONFIRMATION to AgentActivityState.WAITING
        normalized.contains("失败") || normalized.contains("错误") || normalized.contains("fail") ->
            AgentActivityKind.STEP to AgentActivityState.FAILED
        normalized.contains("取消") || normalized.contains("停止") || normalized.contains("cancel") ||
            normalized.contains("stop") -> AgentActivityKind.STEP to AgentActivityState.STOPPED
        normalized.contains("暂停") || normalized.contains("等待") || normalized.contains("wait") ->
            AgentActivityKind.STEP to AgentActivityState.WAITING
        normalized.contains("完成") || normalized.contains("成功") || normalized.contains("success") ->
            AgentActivityKind.STEP to AgentActivityState.SUCCEEDED
        normalized.contains("规划") || normalized.contains("思考") || normalized.contains("分析") ||
            normalized.contains("plan") || normalized.contains("think") || normalized.contains("analys") ->
            AgentActivityKind.THINKING to AgentActivityState.RUNNING
        else -> AgentActivityKind.STEP to AgentActivityState.RUNNING
    }
    return AgentActivityItem(
        id = "fallback",
        kind = kind,
        title = limit(status, MAX_TITLE_CHARS),
        state = state,
        timestamp = timestamp
    )
}

private fun nodeState(status: String): AgentActivityState = when (status) {
    AgentNodeStatus.RUNNING -> AgentActivityState.RUNNING
    AgentNodeStatus.WAITING -> AgentActivityState.WAITING
    AgentNodeStatus.COMPLETED -> AgentActivityState.SUCCEEDED
    AgentNodeStatus.FAILED -> AgentActivityState.FAILED
    AgentNodeStatus.SKIPPED, AgentNodeStatus.CANCELLED -> AgentActivityState.STOPPED
    AgentNodeStatus.PENDING -> AgentActivityState.PENDING
    else -> AgentActivityState.FAILED
}

private fun modelState(status: String): AgentActivityState = when (status) {
    AgentModelRequestStatus.STARTED -> AgentActivityState.RUNNING
    AgentModelRequestStatus.SUCCEEDED -> AgentActivityState.SUCCEEDED
    AgentModelRequestStatus.FAILED, AgentModelRequestStatus.UNKNOWN -> AgentActivityState.FAILED
    AgentModelRequestStatus.CANCELLED -> AgentActivityState.STOPPED
    else -> AgentActivityState.FAILED
}

private fun toolState(status: String): AgentActivityState = when (status) {
    AgentToolStatus.PENDING -> AgentActivityState.PENDING
    AgentToolStatus.RUNNING -> AgentActivityState.RUNNING
    AgentToolStatus.SUCCEEDED -> AgentActivityState.SUCCEEDED
    AgentToolStatus.FAILED, AgentToolStatus.UNCERTAIN -> AgentActivityState.FAILED
    AgentToolStatus.SKIPPED, AgentToolStatus.CANCELLED -> AgentActivityState.STOPPED
    else -> AgentActivityState.FAILED
}

private fun adjustActiveState(
    rawState: AgentActivityState,
    current: Boolean,
    task: AgentTask?,
    recovering: Boolean = false
): AgentActivityState {
    if (rawState != AgentActivityState.RUNNING && rawState != AgentActivityState.WAITING) {
        return rawState
    }
    val status = task?.status
    val terminal = status?.let { it in AgentTaskStatus.terminal } == true
    if (terminal) return AgentActivityState.STOPPED
    if (status == AgentTaskStatus.PAUSED || status == AgentTaskStatus.WAITING_CONFIRMATION) {
        return AgentActivityState.WAITING
    }
    // During recovery only the explicit recovery stage is active. Persisted RUNNING rows are
    // breadcrumbs until the resumed runner claims them again.
    if (recovering && task != null) {
        return if (current) AgentActivityState.WAITING else AgentActivityState.STOPPED
    }
    if (!current && task != null) return AgentActivityState.STOPPED
    return rawState
}

private fun isCurrentNode(task: AgentTask?, node: AgentExecutionNode): Boolean {
    if (task == null) return true
    val currentNodeId = task.currentNodeId ?: return false
    if (node.id != currentNodeId) return false
    return belongsToCurrentRun(task.executionRunId, node.nodeKey)
}

private fun isCurrentModelRequest(task: AgentTask?, request: AgentModelRequest): Boolean {
    if (task == null) return true
    val currentNodeId = task.currentNodeId ?: return false
    if (request.nodeId != currentNodeId) return false
    return task.executionRunId.isBlank() ||
        (request.runId.isNotBlank() && request.runId == task.executionRunId)
}

private fun isCurrentTool(task: AgentTask?, tool: AgentToolExecution): Boolean {
    if (task == null) return true
    val currentNodeId = task.currentNodeId ?: return false
    return tool.nodeId == currentNodeId
}

private fun belongsToCurrentRun(runId: String, nodeKey: String): Boolean {
    if (runId.isBlank() || nodeKey.isBlank()) return true
    return nodeKey == runId || nodeKey.startsWith("$runId:")
}

private fun nodeToken(node: AgentExecutionNode): String = when {
    node.id > 0 -> node.id.toString()
    node.nodeKey.isNotBlank() -> node.nodeKey
    else -> "sequence-${node.sequence}"
}

private fun modelRequestToken(request: AgentModelRequest): String = when {
    request.id > 0 -> request.id.toString()
    request.requestKey.isNotBlank() -> request.requestKey
    else -> "${request.nodeId ?: "task"}-${request.round}-${request.attempt}-${request.startedAt}"
}

private fun toolToken(tool: AgentToolExecution): String = when {
    tool.id > 0 -> tool.id.toString()
    tool.idempotencyKey?.isNotBlank() == true -> tool.idempotencyKey!!
    else -> "${tool.nodeId ?: "task"}-${tool.toolName}-${tool.attempt}-${tool.createdAt}"
}

private fun nodeTypeTitle(nodeType: String): String = when (nodeType) {
    AgentNodeType.THINKING, AgentNodeType.PLANNING -> "思考与规划"
    AgentNodeType.PLAN_STEP -> "执行步骤"
    AgentNodeType.SEARCH_CHAPTER -> "检索章节"
    AgentNodeType.SEARCH_OUTLINE -> "检索大纲"
    AgentNodeType.SEARCH_MEMORY -> "检索记忆"
    AgentNodeType.SEARCH_CHARACTER -> "检索角色"
    AgentNodeType.SEARCH_WORLD -> "检索世界观"
    AgentNodeType.TOOL_CALL -> "调用工具"
    AgentNodeType.ANALYZE_RESULT -> "分析结果"
    AgentNodeType.GENERATE_SYNOPSIS -> "生成梗概"
    AgentNodeType.GENERATE_CONTENT -> "生成内容"
    AgentNodeType.VALIDATE -> "校验内容"
    AgentNodeType.WRITE_DATA -> "写入数据"
    AgentNodeType.WAIT_CONFIRM -> "等待确认"
    AgentNodeType.TASK_COMPLETE -> "任务完成"
    else -> nodeType.ifBlank { "执行步骤" }
}

private fun nodeStateText(status: String): String = when (status) {
    AgentNodeStatus.RUNNING -> "进行中"
    AgentNodeStatus.WAITING -> "等待中"
    AgentNodeStatus.COMPLETED -> "已完成"
    AgentNodeStatus.FAILED -> "失败"
    AgentNodeStatus.SKIPPED -> "已跳过"
    AgentNodeStatus.CANCELLED -> "已取消"
    AgentNodeStatus.PENDING -> "待执行"
    else -> "状态未知（$status）"
}

private fun taskContext(task: AgentTask?): String {
    if (task == null) return ""
    task.title.trim().takeIf { it.isNotEmpty() && it != AgentTask.DEFAULT_TITLE }?.let {
        return limit(it, MAX_SUBTITLE_CHARS)
    }
    return limit(task.userGoal.trim(), MAX_SUBTITLE_CHARS)
}

private fun duration(start: Long?, end: Long?, explicit: Long? = null): Long? {
    explicit?.let { return it.coerceAtLeast(0L) }
    if (start == null || end == null) return null
    return (end - start).coerceAtLeast(0L)
}

private fun maxTimestamp(values: List<Long>, other: Long): Long =
    (values + other).maxOrNull() ?: other

private fun limit(value: String, maxChars: Int): String {
    val clean = value.trim()
    if (clean.length <= maxChars) return clean
    return clean.take(maxChars) + "…（已截断）"
}

/** 分段排版保留所有字符，并避免拆开 UTF-16 代理对。 */
internal fun agentActivityDetailChunks(value: String, maxChunkChars: Int = 8_000): List<String> {
    require(maxChunkChars >= 2)
    if (value.isEmpty()) return listOf("")
    return buildList {
        var start = 0
        while (start < value.length) {
            var end = (start + maxChunkChars).coerceAtMost(value.length)
            if (end < value.length) {
                val newline = value.lastIndexOf('\n', end - 1)
                if (newline >= start + maxChunkChars / 2) end = newline + 1
                if (Character.isHighSurrogate(value[end - 1]) && Character.isLowSurrogate(value[end])) end--
            }
            add(value.substring(start, end))
            start = end
        }
    }
}
