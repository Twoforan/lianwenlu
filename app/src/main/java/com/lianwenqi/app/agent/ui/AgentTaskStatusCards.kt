package com.lianwenqi.app.agent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.agent.data.entity.AgentClarification
import com.lianwenqi.app.agent.data.entity.AgentExecutionNode
import com.lianwenqi.app.agent.data.entity.AgentTask
import com.lianwenqi.app.agent.data.entity.AgentTaskStatus
import com.lianwenqi.app.agent.data.entity.AgentToolExecution

@Composable
internal fun AutoThinkingHeader(
    status: String?,
    nodes: List<AgentExecutionNode>,
    tools: List<AgentToolExecution>,
    clarifications: List<AgentClarification> = emptyList(),
    expanded: Boolean = false,
    onToggleExpanded: () -> Unit = {},
    activity: AgentActivityPresentation? = null,
    onAnswerQuestion: (() -> Unit)? = null,
    onReviewWrites: (() -> Unit)? = null
) {
    AgentActivityTimeline(
        activity = activity ?: buildAgentActivityPresentation(
            nodes = nodes,
            tools = tools,
            clarifications = clarifications,
            fallbackStatus = status
        ),
        expanded = expanded,
        onToggleExpanded = onToggleExpanded,
        onAnswerQuestion = onAnswerQuestion,
        onReviewWrites = onReviewWrites
    )
}

@Composable
internal fun AutoLiveAssistantCard(
    status: String?,
    nodes: List<AgentExecutionNode>,
    tools: List<AgentToolExecution>,
    clarifications: List<AgentClarification> = emptyList(),
    thinkingExpanded: Boolean = false,
    onToggleThinkingExpanded: () -> Unit = {},
    liveResponse: String = "",
    error: String = "",
    canRecover: Boolean = false,
    endedByUser: Boolean = false,
    onRetry: () -> Unit = {},
    onEnd: () -> Unit = {},
    activity: AgentActivityPresentation? = null,
    onAnswerQuestion: (() -> Unit)? = null,
    onReviewWrites: (() -> Unit)? = null
) {
    AgentMessageCard(ai = true) {
        AutoThinkingHeader(
            status = if (endedByUser) "任务完成" else status,
            nodes = nodes,
            tools = tools,
            clarifications = clarifications,
            expanded = thinkingExpanded,
            onToggleExpanded = onToggleThinkingExpanded,
            activity = activity,
            onAnswerQuestion = onAnswerQuestion,
            onReviewWrites = onReviewWrites
        )
        Spacer(Modifier.height(8.dp))
        if (liveResponse.isNotBlank()) {
            Text(
                liveResponse,
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(6.dp))
        }
        if (endedByUser) {
            // 用户主动结束：按任务完成展示，不再提示失败
            Text(
                AgentTask.USER_ENDED_REASON,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else if (error.isNotBlank()) {
            Text(
                error,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
            if (canRecover) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onRetry) { Text("重试") }
                    TextButton(onClick = onEnd) { Text("结束") }
                }
            }
        } else if (liveResponse.isBlank() && activity == null) {
            Text(
                "正在为你处理…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun AgentPlanningCard(refining: Boolean = false, onStop: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        tonalElevation = 2.dp
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    if (refining) "正在根据补充信息调整计划…" else "正在生成执行计划…",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                if (refining) {
                    "Agent 会保留已有计划与思考，只调整受影响的部分。"
                } else {
                    "Agent 正在调用模型分析任务，本阶段不会执行任何工具。"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onStop) { Text("停止规划") }
        }
    }
}

@Composable
internal fun AgentTaskStateCard(
    task: AgentTask,
    onRetry: () -> Unit,
    onDelete: () -> Unit
) {
    val message = when (task.status) {
        AgentTaskStatus.FAILED -> task.errorMessage.ifBlank { "规划失败，可重试。" }
        AgentTaskStatus.CANCELLED ->
            if (task.errorMessage == AgentTask.USER_ENDED_REASON) {
                "任务完成，${AgentTask.USER_ENDED_REASON}"
            } else {
                "任务已取消。"
            }
        AgentTaskStatus.PLANNING -> "规划可能已中断（页面关闭或进程被回收），可手动重试。"
        else -> "暂无计划。"
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        tonalElevation = 1.dp
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(message, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (task.status == AgentTaskStatus.FAILED ||
                    task.status == AgentTaskStatus.PLANNING
                ) {
                    TextButton(onClick = onRetry) { Text("重试规划") }
                }
                TextButton(onClick = onDelete) { Text("删除任务") }
            }
        }
    }
}

@Composable
internal fun AgentErrorCard(
    message: String,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        color = MaterialTheme.colorScheme.errorContainer
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(message, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (canRetry) {
                    TextButton(onClick = onRetry) { Text("重试") }
                }
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        }
    }
}
