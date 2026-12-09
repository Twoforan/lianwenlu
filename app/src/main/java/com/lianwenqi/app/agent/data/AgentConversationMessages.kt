package com.lianwenqi.app.agent.data

import com.lianwenqi.app.agent.data.entity.AgentMessage
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentTask

/** 同一 root 下是同次提问的不同版本；每轮只选择当前版本或最新版本。 */
internal fun selectAgentConversationTaskIds(tasks: List<AgentTask>, selectedTask: AgentTask?): Set<Long> {
    val selectedId = selectedTask?.id
    // Room 的任务列表和当前任务分别发射；用当前对象覆盖同 ID 的旧快照。
    val versions = (tasks.filterNot { it.id == selectedId } + listOfNotNull(selectedTask))
        .groupBy { it.rootTaskId ?: it.id }
    return versions.values.mapNotNull { rootVersions ->
        rootVersions.firstOrNull { it.id == selectedId }
            ?: rootVersions.maxWithOrNull(compareBy<AgentTask> { it.createdAt }.thenBy { it.id })
    }.mapTo(mutableSetOf()) { it.id }
}

/** 消息、草稿和历史卡片共用版本选择；保留原消息顺序与会话级消息。 */
internal fun selectAgentConversationMessages(
    messages: List<AgentMessage>,
    tasks: List<AgentTask>,
    selectedTask: AgentTask?
): List<AgentMessage> {
    val visible = selectAgentConversationTaskIds(tasks, selectedTask)
    return messages.filter { it.taskId == null || it.taskId in visible }
}

/** 执行时只注入其他轮次的问答；当前轮的父版本、兄弟版本和新版本都不算历史。 */
internal fun selectAgentHistoryMessages(
    messages: List<AgentMessage>,
    tasks: List<AgentTask>,
    currentTask: AgentTask
): List<AgentMessage> = selectAgentConversationMessages(messages, tasks, currentTask).filter {
    it.taskId != currentTask.id &&
        (it.kind == AgentMessageKind.USER_INPUT || it.kind == AgentMessageKind.FINAL_ANSWER)
}
