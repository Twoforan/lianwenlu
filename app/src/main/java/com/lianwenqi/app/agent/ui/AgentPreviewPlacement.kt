package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.agent.data.entity.AgentMessage
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentTask
import com.lianwenqi.app.agent.data.entity.AgentTaskStatus
import com.lianwenqi.app.agent.preview.AgentContentPreview
import com.lianwenqi.app.agent.preview.AgentContentPreviewCodec
import com.lianwenqi.app.agent.preview.AgentContentPreviewType

internal data class AgentPreviewEntry(val messageId: Long, val preview: AgentContentPreview)

private val previewMessageOrder = compareBy<AgentMessage> { it.sequence }.thenBy { it.id }

/** 工具先于最终回复执行；预览入口始终挂在所属任务的最后一条回复之后。 */
internal fun agentPreviewsByReply(
    branchMessages: List<AgentMessage>,
    conversationMessages: List<AgentMessage>,
    tasks: List<AgentTask> = emptyList()
): Map<Long, List<AgentPreviewEntry>> {
    val replyByTask = conversationMessages
        .filter { it.kind == AgentMessageKind.FINAL_ANSWER && it.taskId != null }
        .sortedWith(previewMessageOrder)
        .associateBy { it.taskId }
    val result = linkedMapOf<Long, MutableList<AgentPreviewEntry>>()
    visibleAgentPreviews(branchMessages, conversationMessages, tasks).forEach { (message, preview) ->
        val reply = replyByTask[message.taskId] ?: return@forEach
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
    val result = linkedMapOf<Long, MutableList<AgentPreviewEntry>>()
    visibleAgentPreviews(branchMessages, conversationMessages, tasks).forEach { (message, preview) ->
        val taskId = message.taskId ?: return@forEach
        if (taskId in answered) return@forEach
        result.getOrPut(taskId) { mutableListOf() }.add(AgentPreviewEntry(message.id, preview))
    }
    return result
}

/**
 * 只在本分支已可展示的产出中选最新正文，避免执行中或隐藏分支的新草稿吞掉现有入口。
 * 已知章节按会话 + chapterId 跨任务去重；无章节 ID 的旧草稿只按任务 + 标题去重，
 * 不能仅按“正文”类型或相同标题合并不同章节。梗概和大纲仍保留各自产出。
 */
private fun visibleAgentPreviews(
    branchMessages: List<AgentMessage>,
    conversationMessages: List<AgentMessage>,
    tasks: List<AgentTask>
): List<Pair<AgentMessage, AgentContentPreview>> {
    val answered = conversationMessages.filter { it.kind == AgentMessageKind.FINAL_ANSWER }
        .mapNotNull { it.taskId }.toSet()
    val availableTaskIds = answered + tasks.filter {
        it.status in AgentTaskStatus.terminal || it.status == AgentTaskStatus.PAUSED ||
            it.status == AgentTaskStatus.WAITING_CONFIRMATION
    }.map { it.id }
    val candidates = branchMessages.asSequence()
        .filter { it.kind == AgentMessageKind.CONTENT_PREVIEW && it.taskId in availableTaskIds }
        .mapNotNull { message -> AgentContentPreviewCodec.decode(message.content)?.let { message to it } }
        .sortedWith(compareBy<Pair<AgentMessage, AgentContentPreview>> { it.first.sequence }.thenBy { it.first.id })
        .toList()
    val latestContentIds = candidates.asSequence()
        .filter { it.second.type == AgentContentPreviewType.CONTENT }
        .associate { (message, preview) ->
            val identity = preview.chapterId?.let { ChapterPreviewIdentity(message.sessionId, it) }
                ?: TaskPreviewIdentity(message.sessionId, message.taskId, preview.title.trim())
            identity to message.id
        }.values.toSet()
    return candidates.filter { (message, preview) ->
        preview.type != AgentContentPreviewType.CONTENT || message.id in latestContentIds
    }
}

private data class ChapterPreviewIdentity(val sessionId: Long, val chapterId: Long)
private data class TaskPreviewIdentity(val sessionId: Long, val taskId: Long?, val title: String)
