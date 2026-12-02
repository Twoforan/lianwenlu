package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.agent.data.entity.AgentMessage
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentTask
import com.lianwenqi.app.agent.data.entity.AgentTaskStatus
import com.lianwenqi.app.agent.preview.AgentContentPreview
import com.lianwenqi.app.agent.preview.AgentContentPreviewCodec

internal data class AgentPreviewEntry(val messageId: Long, val preview: AgentContentPreview)

/** 工具先于最终回复执行；预览入口始终挂在所属任务的最后一条回复之后。 */
internal fun agentPreviewsByReply(
    branchMessages: List<AgentMessage>,
    conversationMessages: List<AgentMessage>
): Map<Long, List<AgentPreviewEntry>> {
    val replyByTask = conversationMessages
        .filter { it.kind == AgentMessageKind.FINAL_ANSWER && it.taskId != null }
        .associateBy { it.taskId }
    val result = linkedMapOf<Long, MutableList<AgentPreviewEntry>>()
    branchMessages.filter { it.kind == AgentMessageKind.CONTENT_PREVIEW }.forEach { message ->
        val reply = replyByTask[message.taskId] ?: return@forEach
        val preview = AgentContentPreviewCodec.decode(message.content) ?: return@forEach
        result.getOrPut(reply.id) { mutableListOf() }.add(AgentPreviewEntry(message.id, preview))
    }
    return result
}

/** 工具保存后任务中断时仍保留入口；执行中的草稿等本轮回复完成后再展示。 */
internal fun agentUnansweredPreviewsByTask(
    branchMessages: List<AgentMessage>,
    conversationMessages: List<AgentMessage>,
    tasks: List<AgentTask>
): Map<Long, List<AgentPreviewEntry>> {
    val answered = conversationMessages.filter { it.kind == AgentMessageKind.FINAL_ANSWER }
        .mapNotNull { it.taskId }.toSet()
    val availableTasks = tasks.filter {
        it.status in AgentTaskStatus.terminal || it.status == AgentTaskStatus.PAUSED ||
            it.status == AgentTaskStatus.WAITING_CONFIRMATION
    }.map { it.id }.toSet()
    val result = linkedMapOf<Long, MutableList<AgentPreviewEntry>>()
    branchMessages.filter { it.kind == AgentMessageKind.CONTENT_PREVIEW }.forEach { message ->
        val taskId = message.taskId ?: return@forEach
        if (taskId in answered || taskId !in availableTasks) return@forEach
        val preview = AgentContentPreviewCodec.decode(message.content) ?: return@forEach
        result.getOrPut(taskId) { mutableListOf() }.add(AgentPreviewEntry(message.id, preview))
    }
    return result
}
