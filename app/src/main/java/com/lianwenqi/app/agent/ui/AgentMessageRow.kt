package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.ui.components.revealOnIme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.agent.data.entity.AgentExecutionNode
import com.lianwenqi.app.agent.data.entity.AgentMessage
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentMessageRole
import com.lianwenqi.app.agent.data.entity.AgentToolExecution
import com.lianwenqi.app.ai.CacheRateCalculator
import com.lianwenqi.app.ai.describe
import com.lianwenqi.app.ui.components.CollapsedUsageLine
import com.lianwenqi.app.ui.components.formatCollapsedUsage

/** 全部收起是默认覆盖；单条展开集合可在此状态下为指定消息取消覆盖。 */
internal fun agentMessageIsCollapsed(
    messageId: Long,
    allMessagesCollapsed: Boolean,
    expandedDuringAllCollapseMessageIds: Set<Long>,
    collapsedMessageIds: Set<Long>
): Boolean = if (allMessagesCollapsed) {
    messageId !in expandedDuringAllCollapseMessageIds
} else {
    messageId in collapsedMessageIds
}

@Composable
internal fun AgentMessageRow(
    message: AgentMessage,
    editable: Boolean,
    editing: Boolean,
    draft: String,
    onDraftChange: (String) -> Unit,
    onCopy: () -> Unit,
    onStartEdit: () -> Unit,
    onCancelEdit: () -> Unit,
    onRegenerate: () -> Unit,
    onSubmitEdit: () -> Unit,
    showAssistantActions: Boolean = false,
    canRegenerateAssistant: Boolean = true,
    canEditPlan: Boolean = false,
    onRegenerateAssistant: () -> Unit = {},
    onEditPlan: () -> Unit = {},
    chatStyle: Boolean = false,
    showThinkingHeader: Boolean = false,
    thinkingStatus: String? = null,
    thinkingNodes: List<AgentExecutionNode> = emptyList(),
    thinkingTools: List<AgentToolExecution> = emptyList(),
    thinkingExpanded: Boolean = false,
    onToggleThinkingExpanded: () -> Unit = {},
    collapsed: Boolean = false,
    onToggleCollapsed: () -> Unit = {},
    deletePending: Boolean = false,
    showVersionSwitcher: Boolean = false,
    versionIndex: Int = 0,
    versionCount: Int = 0,
    onPrevVersion: () -> Unit = {},
    onNextVersion: () -> Unit = {},
    onDeleteMessage: () -> Unit = {},
    onViewLog: () -> Unit = {},
    modelName: String = "",
    activity: AgentActivityPresentation? = null,
    onAnswerQuestion: (() -> Unit)? = null,
    onReviewWrites: (() -> Unit)? = null
) {
    val isUser = message.role == AgentMessageRole.USER
    val label = when {
        message.kind == AgentMessageKind.NOTICE -> "系统"
        message.kind == AgentMessageKind.PLAN -> "Agent 计划"
        isUser -> "你"
        else -> "Agent"
    }
    // 用户提问与 Agent 回复使用参考稿的整宽卡片，原有操作回调保持不变。
    if (chatStyle) {
        AgentMessageCard(
            ai = !isUser,
            tools = {
                if (!isUser && editing) {
                    TextButton(
                        onClick = onSubmitEdit,
                        enabled = draft.isNotBlank()
                    ) { Text("保存") }
                    TextButton(onClick = onCancelEdit) { Text("取消") }
                } else {
                    if (isUser) {
                        MessageIcon(
                            icon = Icons.Filled.Refresh,
                            description = "重新生成",
                            enabled = editable,
                            onClick = onRegenerate
                        )
                        MessageIcon(
                            icon = Icons.Filled.Edit,
                            description = "编辑",
                            enabled = editable,
                            onClick = onStartEdit
                        )
                    } else if (showAssistantActions) {
                        MessageIcon(
                            icon = Icons.Filled.Refresh,
                            description = "重新生成",
                            enabled = canRegenerateAssistant,
                            onClick = onRegenerateAssistant
                        )
                        MessageIcon(
                            icon = Icons.Filled.Edit,
                            description = "编辑回复",
                            enabled = canRegenerateAssistant,
                            onClick = onStartEdit
                        )
                    }
                    MessageIcon(
                        icon = Icons.Filled.ContentCopy,
                        description = "复制",
                        onClick = onCopy
                    )
                    if (!isUser && message.promptLog.isNotBlank()) {
                        MessageIcon(
                            icon = Icons.AutoMirrored.Filled.ReceiptLong,
                            description = "查看提交日志",
                            onClick = onViewLog
                        )
                    }
                    MessageIcon(
                        icon = if (deletePending) Icons.Filled.Check else Icons.Filled.Delete,
                        description = if (deletePending) "确认删除" else "删除",
                        tint = if (deletePending) MaterialTheme.colorScheme.error else null,
                        onClick = onDeleteMessage
                    )
                }
            },
            trailingTools = {
                if (isUser || !editing) {
                    if (showVersionSwitcher) {
                        IconButton(
                            onClick = onPrevVersion,
                            enabled = versionIndex > 1,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = "上一版本",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            "$versionIndex/$versionCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(
                            onClick = onNextVersion,
                            enabled = versionIndex < versionCount,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "下一版本",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    MessageIcon(
                        icon = if (collapsed) {
                            Icons.Filled.KeyboardArrowDown
                        } else {
                            Icons.Filled.KeyboardArrowUp
                        },
                        description = if (collapsed) "展开" else "收起",
                        onClick = onToggleCollapsed,
                        testTag = "agent-message-collapse-${message.id}"
                    )
                }
            }
        ) {
            if (!isUser && showThinkingHeader && !collapsed) {
                AutoThinkingHeader(
                    status = thinkingStatus,
                    nodes = thinkingNodes,
                    tools = thinkingTools,
                    expanded = thinkingExpanded,
                    onToggleExpanded = onToggleThinkingExpanded,
                    activity = activity,
                    onAnswerQuestion = onAnswerQuestion,
                    onReviewWrites = onReviewWrites
                )
                Spacer(Modifier.height(8.dp))
            }
            if (!isUser && editing) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    modifier = Modifier.revealOnIme().fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    minLines = 3,
                    maxLines = 12,
                    textStyle = MaterialTheme.typography.bodyMedium
                )
            } else {
                Text(
                    if (collapsed) message.content.replace('\n', ' ').trim() else message.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (collapsed) 1 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis
                )
                // 收起正文时保留当前回复的用量，隐藏模型名和思考过程。
                if (!isUser && collapsed) {
                    CollapsedUsageLine(message.collapsedUsageLabels())
                } else if (!isUser) {
                    if (modelName.isNotBlank()) {
                        Text(
                            "model: $modelName",
                            modifier = Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    AgentUsageLine(
                        message = message,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
        return
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(4.dp))
        if (editing) {
            OutlinedTextField(
                value = draft,
                onValueChange = onDraftChange,
                modifier = Modifier.revealOnIme().fillMaxWidth(),
                minLines = 2,
                maxLines = 8,
                textStyle = MaterialTheme.typography.bodyMedium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onSubmitEdit,
                    enabled = draft.isNotBlank()
                ) { Text(if (isUser) "重新生成" else "保存") }
                TextButton(onClick = onCancelEdit) { Text("取消") }
            }
            Text(
                if (isUser) {
                    "提交后会创建新分支，原提问与计划保持不变。"
                } else {
                    "保存后直接更新这条回复的内容。"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text(
                message.content,
                style = MaterialTheme.typography.bodyMedium,
                color = if (message.kind == AgentMessageKind.NOTICE) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
            if (message.kind == AgentMessageKind.USER_INPUT) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onCopy) { Text("复制") }
                    if (editable) {
                        TextButton(onClick = onStartEdit) { Text("编辑") }
                        TextButton(onClick = onRegenerate) { Text("重新生成") }
                    }
                }
            } else if (showAssistantActions) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MessageIcon(
                        icon = Icons.Filled.Refresh,
                        description = "重新生成",
                        enabled = canRegenerateAssistant,
                        onClick = onRegenerateAssistant
                    )
                    MessageIcon(
                        icon = Icons.Filled.Edit,
                        description = "编辑回复",
                        enabled = canRegenerateAssistant,
                        onClick = onStartEdit
                    )
                    TextButton(onClick = onCopy) { Text("复制") }
                }
            }
        }
    }
}

@Composable
private fun MessageIcon(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    tint: Color? = null,
    testTag: String? = null,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(34.dp).then(testTag?.let { Modifier.testTag(it) } ?: Modifier)
    ) {
        Icon(
            icon,
            contentDescription = description,
            modifier = Modifier.size(18.dp),
            tint = tint ?: if (enabled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
            }
        )
    }
}

// Agent 旧消息和本地提示的输入、缓存默认为 -1，不能单凭非零判断有统计。
private val AgentMessage.hasUsageStats: Boolean
    get() = promptTokens > 0 || completionTokens > 0 || cachedTokens > 0

internal fun AgentMessage.collapsedUsageLabels(): List<String> =
    if (hasUsageStats) formatCollapsedUsage(promptTokens, completionTokens, cachedTokens) else emptyList()

/**
 * 助手回复的 token 消耗与缓存命中率。
 *
 * 与普通聊天使用同一套 [CacheRateCalculator] 口径；没有可用统计时不占位。
 */
@Composable
internal fun AgentUsageLine(
    message: AgentMessage,
    modifier: Modifier = Modifier
) {
    if (!message.hasUsageStats) return
    val promptKnown = message.promptTokens >= 0
    val tokens = (if (promptKnown) message.promptTokens else 0) + message.completionTokens
    Text(
        buildString {
            append(
                "消耗 $tokens tokens（输入 ${
                    if (promptKnown) message.promptTokens else "未知"
                } / 输出 ${message.completionTokens}）"
            )
            val rate = CacheRateCalculator.of(message.promptTokens, message.cachedTokens)
            append(" · ").append(
                rate.describe(message.promptTokens, message.cachedTokens)
            )
        },
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth()
    )
}
