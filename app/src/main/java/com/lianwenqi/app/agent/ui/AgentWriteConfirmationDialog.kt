package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.agent.data.entity.AgentWriteOperation
import com.lianwenqi.app.agent.data.entity.AgentWriteOperationStatus
import com.lianwenqi.app.agent.data.entity.AgentWriteOperationType
import com.lianwenqi.app.agent.data.entity.AgentWritePermissionPolicy
import com.lianwenqi.app.agent.data.entity.AgentWriteRiskLevel
import com.lianwenqi.app.agent.data.entity.AgentWriteTargetType

/** 待确认写入沿用 Agent 现有弹窗容器；权限和执行判断仍由原回调负责。 */
@Composable
internal fun AgentWriteConfirmationDialog(
    operations: List<AgentWriteOperation>,
    notice: String?,
    policy: String,
    onApprove: (Long) -> Unit,
    onReject: (Long) -> Unit,
    onApproveAllNormal: () -> Unit,
    onOpen: (AgentWriteOperation) -> Unit,
    onOpenPolicy: () -> Unit,
    onDismissNotice: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = agentHistoryPalette()
    val pending = operations.filter { it.executionStatus in AgentWriteOperationStatus.unresolved }
    val riskyCount = pending.count { it.requiresRiskConfirmation() }
    val normalCount = pending.count { !it.requiresRiskConfirmation() && it.isAwaitingDecision() }
    AgentHistoryDialog(onDismiss = onDismiss) {
        AgentWriteDialogHeading(
            title = if (riskyCount > 0) "高风险操作确认" else "待确认写入",
            subtitle = if (riskyCount > 0) "共 ${pending.size} 项操作 · $riskyCount 项需单独确认"
            else "核对写入目标与内容后再执行",
            warning = riskyCount > 0,
            onDismiss = onDismiss
        )
        HorizontalDivider(color = colors.line)
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(16.dp)
                .testTag("agent-write-confirmation-content"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (riskyCount > 0) {
                AgentWriteWarning("覆盖正文、高风险与破坏性操作需要逐项确认。请先查看预览，核对目标和变更内容。")
            }
            if (!notice.isNullOrBlank()) {
                Surface(color = colors.soft, shape = RoundedCornerShape(12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(notice, color = colors.ink, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
                        IconButton(onClick = onDismissNotice) {
                            Icon(Icons.Filled.Close, "关闭提示", Modifier.size(17.dp), tint = colors.muted)
                        }
                    }
                }
            }
            pending.forEach { operation ->
                key(operation.id) {
                    AgentWriteSection(Modifier.testTag("agent-write-confirmation-${operation.id}")) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AgentWriteRiskLabel(operation)
                            Text(AgentWriteOperationStatus.label(operation.executionStatus), color = colors.muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        }
                        Text(AgentWriteOperationType.label(operation.operationType), color = colors.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        AgentWriteTarget(operation, compact = true)
                        if (operation.operationSummary.isNotBlank()) {
                            Text(operation.operationSummary, color = colors.muted, fontSize = 12.sp, lineHeight = 19.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(onClick = { onOpen(operation) }, modifier = Modifier.align(Alignment.End)) {
                            Text("查看预览", color = colors.accent, fontSize = 12.sp)
                        }
                        if (operation.isAwaitingDecision()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AgentHistoryAction("拒绝", { onReject(operation.id) }, Modifier.weight(0.7f))
                                if (operation.requiresRiskConfirmation()) {
                                    AgentHistoryAction(
                                        "前往预览确认", { onOpen(operation) }, Modifier.weight(1.6f),
                                        primary = true, destructive = true
                                    )
                                } else {
                                    AgentHistoryAction(
                                        confirmLabel(operation.operationType), { onApprove(operation.id) },
                                        Modifier.weight(1.6f), primary = true
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (policy == AgentWritePermissionPolicy.BATCH_CONFIRM && normalCount >= 2) {
                AgentHistoryAction("批量确认一般写入（$normalCount）", onApproveAllNormal, Modifier.fillMaxWidth())
                Text("仅包含一般写入，高风险操作仍需逐项确认。", color = colors.muted, fontSize = 11.sp, lineHeight = 17.sp)
            }
            TextButton(onClick = onOpenPolicy, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("写入权限：${AgentWritePermissionPolicy.label(policy)}", color = colors.accent, fontSize = 12.sp)
            }
        }
        HorizontalDivider(color = colors.line)
        AgentHistoryAction("稍后处理", onDismiss, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp))
    }
}

/** 高风险详情的变更区域可滚动，确认按钮始终留在底部。 */
@Composable
internal fun AgentRiskWritePreviewDialog(
    operation: AgentWriteOperation,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onRollback: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = agentHistoryPalette()
    val pending = operation.isAwaitingDecision()
    val canRollback = operation.executionStatus == AgentWriteOperationStatus.SUCCEEDED && operation.reversible
    AgentHistoryDialog(onDismiss = onDismiss) {
        AgentWriteDialogHeading(
            title = if (pending) "确认高风险操作" else "写入操作详情",
            subtitle = AgentWriteOperationType.label(operation.operationType),
            warning = true,
            onDismiss = onDismiss
        )
        HorizontalDivider(color = colors.line)
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(16.dp)
                .testTag("agent-risk-write-preview-content"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AgentWriteWarning(
                buildString {
                    if (pending) {
                        append(if (operation.operationType == AgentWriteOperationType.UPDATE_CHAPTER_CONTENT) "此操作会覆盖原章节正文。" else "请核对目标与变更内容，确认后将执行此操作。")
                    }
                    append(if (operation.reversible) "操作成功后支持撤销。" else "此操作不支持撤销，请谨慎确认。")
                }
            )
            AgentWriteSection {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AgentWriteRiskLabel(operation)
                    Text(AgentWriteOperationStatus.label(operation.executionStatus), color = colors.muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                }
                AgentWriteTarget(operation)
                if (operation.operationSummary.isNotBlank()) {
                    Text(operation.operationSummary, color = colors.ink, fontSize = 13.sp, lineHeight = 20.sp)
                }
                HorizontalDivider(color = colors.line)
                Text("Agent 任务 #${operation.taskId} · ${operation.toolName}", color = colors.muted, fontSize = 11.sp, lineHeight = 17.sp)
                operation.confirmedAt?.let { Text("确认时间：${agentWriteFormatTime(it)}", color = colors.muted, fontSize = 11.sp) }
                operation.executedAt?.let { Text("执行时间：${agentWriteFormatTime(it)}", color = colors.muted, fontSize = 11.sp) }
                operation.rolledBackAt?.let { Text("撤销时间：${agentWriteFormatTime(it)}", color = colors.muted, fontSize = 11.sp) }
                if (operation.errorMessage.isNotBlank()) {
                    Text(operation.errorMessage, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, lineHeight = 18.sp)
                }
                if (operation.rollbackMessage.isNotBlank()) {
                    Text(operation.rollbackMessage, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, lineHeight = 18.sp)
                }
            }
            AgentWriteSection {
                when (operation.operationType) {
                    AgentWriteOperationType.DELETE_PREFERENCE_RULE,
                    AgentWriteOperationType.SET_PREFERENCE_RULE_ENABLED -> {
                        AgentWriteSectionTitle("规则变更")
                        Text(operation.proposedContent, color = colors.ink, fontSize = 13.sp, lineHeight = 20.sp)
                    }
                    AgentWriteOperationType.CREATE_OUTLINE_NODE -> {
                        AgentWriteSectionTitle("新建内容")
                        OutlineFieldsPreview(operation.proposedContent)
                    }
                    AgentWriteOperationType.UPDATE_OUTLINE_NODE -> {
                        AgentWriteSectionTitle("修改后内容")
                        OutlineFieldsPreview(operation.proposedContent)
                    }
                    AgentWriteOperationType.DELETE_OUTLINE_NODE -> {
                        AgentWriteSectionTitle("将删除的内容")
                        OutlineFieldsPreview(beforeContent(operation))
                    }
                    AgentWriteOperationType.CREATE_OUTLINE_CATEGORY -> {
                        AgentWriteSectionTitle("新分类")
                        Text(operation.proposedContent, color = colors.ink, fontSize = 13.sp)
                    }
                    AgentWriteOperationType.DELETE_OUTLINE_CATEGORY -> {
                        AgentWriteSectionTitle("将删除的内容")
                        Text("将删除该分类及其下全部大纲条目，且不可恢复", color = MaterialTheme.colorScheme.error, fontSize = 13.sp, lineHeight = 20.sp)
                    }
                    AgentWriteOperationType.MOVE_OUTLINE_NODE -> {
                        AgentWriteSectionTitle("移动后内容")
                        OutlineFieldsPreview(operation.proposedContent)
                    }
                    else -> {
                        AgentWriteSectionTitle("修改前后差异")
                        Text("− 删除的内容    + 新增的内容", color = colors.muted, fontSize = 11.sp, lineHeight = 17.sp)
                        AgentWriteDiffView(beforeContent(operation), operation.proposedContent, scrollable = false)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Icon(Icons.Outlined.Info, null, Modifier.padding(top = 1.dp).size(16.dp), tint = colors.muted)
                Text("确认只对当前展示的目标和内容有效；目标或内容变化后需要重新确认。", color = colors.muted, fontSize = 11.sp, lineHeight = 17.sp)
            }
        }
        HorizontalDivider(color = colors.line)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            when {
                pending -> {
                    AgentHistoryAction("拒绝", onReject, Modifier.weight(0.7f))
                    AgentHistoryAction(confirmLabel(operation.operationType), onApprove, Modifier.weight(1.6f), primary = true, destructive = true)
                }
                canRollback -> {
                    AgentHistoryAction("关闭", onDismiss, Modifier.weight(1f))
                    AgentHistoryAction("撤销此操作", onRollback, Modifier.weight(1f), primary = true)
                }
                else -> AgentHistoryAction("关闭", onDismiss, Modifier.fillMaxWidth(), primary = true)
            }
        }
    }
}

@Composable
private fun AgentWriteDialogHeading(title: String, subtitle: String, warning: Boolean, onDismiss: () -> Unit) {
    val colors = agentHistoryPalette()
    val tint = if (warning) MaterialTheme.colorScheme.error else colors.accent
    Row(
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(46.dp).background(if (warning) tint.copy(alpha = 0.1f) else colors.soft, RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
            Icon(if (warning) Icons.Outlined.WarningAmber else Icons.Outlined.TaskAlt, null, Modifier.size(25.dp), tint = tint)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = colors.ink, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = colors.muted, fontSize = 12.sp, lineHeight = 18.sp)
        }
        IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "关闭", Modifier.size(20.dp), tint = colors.muted) }
    }
}

@Composable
private fun AgentWriteSection(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = agentHistoryPalette()
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = colors.surface, border = uiBorderStroke(1.dp, colors.line)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun AgentWriteSectionTitle(title: String) {
    Text(title, color = agentHistoryPalette().ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun AgentWriteTarget(operation: AgentWriteOperation, compact: Boolean = false) {
    val colors = agentHistoryPalette()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            if (operation.targetType == AgentWriteTargetType.PREFERENCE_RULE) "作用范围 · 全局规则偏好"
            else "目标书籍 · ${operation.bookTitleSnapshot}",
            color = colors.muted, fontSize = 11.sp, lineHeight = 17.sp,
            maxLines = if (compact) 2 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis
        )
        Text(operation.targetTitleSnapshot, color = colors.ink, fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, maxLines = if (compact) 2 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AgentWriteRiskLabel(operation: AgentWriteOperation) {
    val risky = operation.requiresRiskConfirmation()
    val colors = agentHistoryPalette()
    val tint = if (risky) MaterialTheme.colorScheme.error else colors.accent
    val label = when (operation.riskLevel) {
        AgentWriteRiskLevel.DESTRUCTIVE -> "破坏性操作"
        AgentWriteRiskLevel.HIGH_RISK_WRITE -> "高风险"
        AgentWriteRiskLevel.LOW_RISK_WRITE -> "低风险"
        else -> "一般写入"
    }
    Text(label, Modifier.background(tint.copy(alpha = 0.1f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp), color = tint, fontSize = 11.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun AgentWriteWarning(message: String) {
    val warning = MaterialTheme.colorScheme.error
    Surface(color = warning.copy(alpha = 0.07f), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, warning.copy(alpha = 0.16f))) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.WarningAmber, null, Modifier.padding(top = 1.dp).size(18.dp), tint = warning)
            Text(message, color = warning, fontSize = 12.sp, lineHeight = 19.sp)
        }
    }
}

private fun AgentWriteOperation.requiresRiskConfirmation(): Boolean =
    AgentWriteRiskLevel.requiresExplicitConfirmation(riskLevel)

private fun AgentWriteOperation.isAwaitingDecision(): Boolean =
    executionStatus == AgentWriteOperationStatus.WAITING_CONFIRMATION || executionStatus == AgentWriteOperationStatus.PROPOSED
