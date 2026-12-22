package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.ui.theme.appPalette
import com.lianwenqi.app.agent.data.entity.AgentWriteOperation
import com.lianwenqi.app.agent.data.entity.AgentWriteOperationStatus
import com.lianwenqi.app.agent.data.entity.AgentWriteOperationType
import com.lianwenqi.app.agent.data.entity.AgentWritePermissionPolicy
import com.lianwenqi.app.agent.data.entity.AgentWriteRiskLevel
import com.lianwenqi.app.data.decodeOutlineFields
import com.lianwenqi.app.data.isStructuredOutlineContent
import com.lianwenqi.app.data.outlineFieldsForDisplay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * F6 写入操作卡片。
 *
 * 待确认操作与历史操作全部来自 Room；确认 / 拒绝 / 撤销按钮只负责发出本地操作，
 * 权限与执行状态由 AgentWriteExecutionService 决定。
 */
@Composable
fun AgentWriteOperationsCard(
    operations: List<AgentWriteOperation>,
    notice: String?,
    policy: String,
    onApprove: (Long) -> Unit,
    onReject: (Long) -> Unit,
    onApproveAllNormal: () -> Unit,
    onRollback: (Long) -> Unit,
    onOpen: (AgentWriteOperation) -> Unit,
    onOpenPolicy: () -> Unit,
    onDismissNotice: () -> Unit
) {
    if (operations.isEmpty() && notice == null) return
    val pending = operations.filter {
        it.executionStatus in AgentWriteOperationStatus.unresolved
    }
    val normalPending = pending.filter {
        it.riskLevel == AgentWriteRiskLevel.NORMAL_WRITE &&
            (it.executionStatus == AgentWriteOperationStatus.WAITING_CONFIRMATION ||
                it.executionStatus == AgentWriteOperationStatus.PROPOSED)
    }
    val history = operations.filter {
        it.executionStatus !in AgentWriteOperationStatus.unresolved
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        tonalElevation = 1.dp
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "写入操作",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onOpenPolicy) {
                    Text("权限：" + AgentWritePermissionPolicy.label(policy))
                }
            }
            if (notice != null) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                    Row(
                        Modifier.fillMaxWidth().padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            notice,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onDismissNotice) { Text("关闭") }
                    }
                }
            }

            if (pending.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "等待确认（${pending.size}）",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                pending.forEach { operation ->
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    WriteOperationRow(
                        operation = operation,
                        onOpen = { onOpen(operation) },
                        onApprove = { onApprove(operation.id) },
                        onReject = { onReject(operation.id) }
                    )
                }
                if (policy == AgentWritePermissionPolicy.BATCH_CONFIRM &&
                    normalPending.size >= 2
                ) {
                    TextButton(onClick = onApproveAllNormal) {
                        Text("批量确认一般写入（${normalPending.size}）")
                    }
                }
            }

            if (history.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "操作记录",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                history.takeLast(20).forEach { operation ->
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    WriteOperationLogRow(
                        operation = operation,
                        onOpen = { onOpen(operation) },
                        onRollback = { onRollback(operation.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WriteOperationRow(
    operation: AgentWriteOperation,
    onOpen: () -> Unit,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    val waiting = operation.executionStatus == AgentWriteOperationStatus.WAITING_CONFIRMATION ||
        operation.executionStatus == AgentWriteOperationStatus.PROPOSED
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RiskBadge(operation.riskLevel)
            Spacer(Modifier.height(2.dp))
            Text(
                AgentWriteOperationType.label(operation.operationType),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Text(
                AgentWriteOperationStatus.label(operation.executionStatus),
                style = MaterialTheme.typography.labelSmall,
                color = statusColor(operation.executionStatus)
            )
        }
        Text(
            "${operation.bookTitleSnapshot} / ${operation.targetTitleSnapshot}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            operation.operationSummary,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        if (operation.executionStatus == AgentWriteOperationStatus.EXECUTING) {
            Text("正在写入…", style = MaterialTheme.typography.labelSmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onOpen) { Text("查看预览") }
            if (waiting) {
                TextButton(onClick = onReject) { Text("拒绝") }
                if (operation.riskLevel == AgentWriteRiskLevel.HIGH_RISK_WRITE) {
                    Button(
                        onClick = onApprove,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        )
                    ) { Text(confirmLabel(operation.operationType)) }
                } else {
                    TextButton(onClick = onApprove) { Text(confirmLabel(operation.operationType)) }
                }
            }
        }
    }
}

@Composable
private fun WriteOperationLogRow(
    operation: AgentWriteOperation,
    onOpen: () -> Unit,
    onRollback: () -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                AgentWriteOperationType.label(operation.operationType),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            Text(
                AgentWriteOperationStatus.label(operation.executionStatus),
                style = MaterialTheme.typography.labelSmall,
                color = statusColor(operation.executionStatus)
            )
        }
        Text(
            "${operation.bookTitleSnapshot} / ${operation.targetTitleSnapshot} · " +
                agentWriteFormatTime(operation.updatedAt),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (operation.errorMessage.isNotBlank()) {
            Text(
                operation.errorMessage,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        if (operation.rollbackMessage.isNotBlank()) {
            Text(
                operation.rollbackMessage,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onOpen) { Text("详情") }
            if (operation.executionStatus == AgentWriteOperationStatus.SUCCEEDED &&
                operation.reversible
            ) {
                TextButton(onClick = onRollback) { Text("撤销") }
            }
        }
    }
}

/** 单条写入操作的完整预览 / 日志详情 */
@Composable
fun AgentWritePreviewDialog(
    operation: AgentWriteOperation,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onRollback: () -> Unit,
    onDismiss: () -> Unit
) {
    if (AgentWriteRiskLevel.requiresExplicitConfirmation(operation.riskLevel)) {
        AgentRiskWritePreviewDialog(operation, onApprove, onReject, onRollback, onDismiss)
        return
    }

    val colors = agentHistoryPalette()
    val pending = operation.executionStatus == AgentWriteOperationStatus.WAITING_CONFIRMATION ||
        operation.executionStatus == AgentWriteOperationStatus.PROPOSED
    val canRollback = operation.executionStatus == AgentWriteOperationStatus.SUCCEEDED && operation.reversible
    AgentHistoryDialog(onDismiss = onDismiss) {
        AgentHistoryHeading(
            title = if (pending) "确认一般写入" else "写入操作详情",
            subtitle = AgentWriteOperationType.label(operation.operationType),
            onDismiss = onDismiss
        )
        HorizontalDivider(color = colors.line)
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(16.dp)
                .testTag("agent-write-preview-content"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AgentWritePreviewSection {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RiskBadge(operation.riskLevel)
                    Text(
                        AgentWriteOperationStatus.label(operation.executionStatus),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor(operation.executionStatus)
                    )
                }
                Text(
                    "目标：${operation.bookTitleSnapshot} / ${operation.targetTitleSnapshot}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink
                )
                if (operation.operationSummary.isNotBlank()) {
                    Text(operation.operationSummary, style = MaterialTheme.typography.bodySmall, color = colors.ink)
                }
                Text(
                    "发起：Agent 任务 #${operation.taskId} · 工具：${operation.toolName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted
                )
                operation.confirmedAt?.let {
                    Text("确认时间：${agentWriteFormatTime(it)}", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                }
                operation.executedAt?.let {
                    Text("执行时间：${agentWriteFormatTime(it)}", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                }
                operation.rolledBackAt?.let {
                    Text("撤销时间：${agentWriteFormatTime(it)}", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                }
                Text(
                    buildString {
                        append(if (operation.reversible) "支持撤销" else "不支持撤销")
                        if (operation.operationType == AgentWriteOperationType.UPDATE_CHAPTER_CONTENT) {
                            append(" · 会覆盖原正文")
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted
                )
                if (operation.errorMessage.isNotBlank()) {
                    Text(operation.errorMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (operation.rollbackMessage.isNotBlank()) {
                    Text(operation.rollbackMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
            AgentWritePreviewSection {
                when (operation.operationType) {
                    AgentWriteOperationType.CREATE_OUTLINE_NODE -> {
                        AgentWritePreviewSectionTitle("新建内容")
                        OutlineFieldsPreview(operation.proposedContent)
                    }
                    AgentWriteOperationType.UPDATE_OUTLINE_NODE -> {
                        AgentWritePreviewSectionTitle("修改后内容")
                        OutlineFieldsPreview(operation.proposedContent)
                    }
                    AgentWriteOperationType.DELETE_OUTLINE_NODE -> {
                        AgentWritePreviewSectionTitle("将删除的内容")
                        OutlineFieldsPreview(beforeContent(operation))
                    }
                    AgentWriteOperationType.CREATE_OUTLINE_CATEGORY -> {
                        AgentWritePreviewSectionTitle("新分类")
                        Text(operation.proposedContent, style = MaterialTheme.typography.bodySmall, color = colors.ink)
                    }
                    AgentWriteOperationType.DELETE_OUTLINE_CATEGORY -> {
                        Text(
                            "将删除该分类及其下全部大纲条目，且不可恢复",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    AgentWriteOperationType.MOVE_OUTLINE_NODE -> {
                        AgentWritePreviewSectionTitle("移动后内容")
                        OutlineFieldsPreview(operation.proposedContent)
                    }
                    else -> {
                        AgentWritePreviewSectionTitle("修改前后差异")
                        AgentWriteDiffView(before = beforeContent(operation), after = operation.proposedContent, scrollable = false)
                    }
                }
            }
            Text(
                "确认只对当前展示的目标和内容有效；目标或内容变化后需要重新确认。",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted
            )
        }
        HorizontalDivider(color = colors.line)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when {
                pending -> {
                    AgentHistoryAction("拒绝", onReject, Modifier.weight(0.8f))
                    AgentHistoryAction(confirmLabel(operation.operationType), onApprove, Modifier.weight(1.6f), primary = true)
                    AgentHistoryAction("关闭", onDismiss, Modifier.weight(0.8f))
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
private fun AgentWritePreviewSection(content: @Composable ColumnScope.() -> Unit) {
    val colors = agentHistoryPalette()
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = uiBorderStroke(1.dp, colors.line)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun AgentWritePreviewSectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = agentHistoryPalette().ink)
}

/** 大纲字段预览：显示标签与其它字段分行展示，与普通聊天写入大纲的字段列表一致 */
@Composable
internal fun OutlineFieldsPreview(content: String) {
    val fields = if (isStructuredOutlineContent(content)) {
        decodeOutlineFields(content)
    } else {
        outlineFieldsForDisplay("", content)
    }
    if (fields.isEmpty()) {
        Text(
            content,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace
        )
        return
    }
    fields.forEach { (name, value) ->
        Column(Modifier.padding(vertical = 2.dp)) {
            Text(
                name.ifBlank { "内容" },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                value.ifBlank { "（空）" },
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

/** 批量确认一般写入：只合并 NORMAL_WRITE，高风险必须逐项确认 */
@Composable
fun AgentWriteBatchConfirmDialog(
    operations: List<AgentWriteOperation>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val normal = operations.filter {
        it.riskLevel == AgentWriteRiskLevel.NORMAL_WRITE &&
            (it.executionStatus == AgentWriteOperationStatus.WAITING_CONFIRMATION ||
                it.executionStatus == AgentWriteOperationStatus.PROPOSED)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("批量确认一般写入") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "以下 ${normal.size} 项一般写入将一次确认；" +
                        "高风险写入不会包含在批量确认中。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                normal.forEach { operation ->
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    Text(
                        AgentWriteOperationType.label(operation.operationType),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "${operation.bookTitleSnapshot} / ${operation.targetTitleSnapshot}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        operation.operationSummary,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("确认 ${normal.size} 项一般写入")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}


// ---------------- 差异展示 ----------------

internal enum class DiffKind { SAME, ADDED, REMOVED }

internal data class DiffLine(val kind: DiffKind, val text: String)

@Composable
internal fun AgentWriteDiffView(before: String, after: String, scrollable: Boolean = true) {
    val lines = buildAgentWriteDiff(before, after)
    val scrollState = rememberScrollState()
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    Column(
        Modifier.fillMaxWidth().then(
            if (scrollable) Modifier.heightIn(max = 320.dp).verticalScroll(scrollState)
            else Modifier
        )
    ) {
        lines.forEach { line ->
            val color = when (line.kind) {
                DiffKind.ADDED -> appPalette(dark).success
                DiffKind.REMOVED -> appPalette(dark).danger
                DiffKind.SAME -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val prefix = when (line.kind) {
                DiffKind.ADDED -> "+ "
                DiffKind.REMOVED -> "- "
                DiffKind.SAME -> "  "
            }
            Text(
                prefix + line.text,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = color
            )
        }
        if (before.isBlank()) {
            Text(
                "（原内容为空）",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * 行级差异：先去掉公共前后缀，再对变化窗口做 LCS，避免大正文全量比较。
 * 最多展示 200 行变化窗口，超出部分明确截断。
 */
internal fun buildAgentWriteDiff(
    before: String,
    after: String,
    maxWindowLines: Int = 200
): List<DiffLine> {
    if (before == after) return listOf(DiffLine(DiffKind.SAME, before))
    if (before.isBlank()) return after.lines().map { DiffLine(DiffKind.ADDED, it) }
    if (after.isBlank()) return before.lines().map { DiffLine(DiffKind.REMOVED, it) }
    val beforeLines = before.lines()
    val afterLines = after.lines()
    var prefix = 0
    while (prefix < beforeLines.size && prefix < afterLines.size &&
        beforeLines[prefix] == afterLines[prefix]
    ) {
        prefix++
    }
    var suffix = 0
    while (suffix < beforeLines.size - prefix && suffix < afterLines.size - prefix &&
        beforeLines[beforeLines.size - 1 - suffix] == afterLines[afterLines.size - 1 - suffix]
    ) {
        suffix++
    }
    val beforeWindow = beforeLines.subList(prefix, beforeLines.size - suffix)
        .take(maxWindowLines)
    val afterWindow = afterLines.subList(prefix, afterLines.size - suffix)
        .take(maxWindowLines)
    val result = mutableListOf<DiffLine>()
    beforeLines.take(prefix).takeLast(3).forEach { result += DiffLine(DiffKind.SAME, it) }
    result += lcsDiff(beforeWindow, afterWindow)
    afterLines.takeLast(suffix).take(3).forEach { result += DiffLine(DiffKind.SAME, it) }
    if (beforeLines.size - suffix - prefix > maxWindowLines ||
        afterLines.size - suffix - prefix > maxWindowLines
    ) {
        result += DiffLine(DiffKind.SAME, "（差异预览已截断，仅展示前 $maxWindowLines 行变化）")
    }
    return result
}

private fun lcsDiff(before: List<String>, after: List<String>): List<DiffLine> {
    if (before.isEmpty()) return after.map { DiffLine(DiffKind.ADDED, it) }
    if (after.isEmpty()) return before.map { DiffLine(DiffKind.REMOVED, it) }
    val dp = Array(before.size + 1) { IntArray(after.size + 1) }
    for (i in before.indices.reversed()) {
        for (j in after.indices.reversed()) {
            dp[i][j] = if (before[i] == after[j]) {
                dp[i + 1][j + 1] + 1
            } else {
                maxOf(dp[i + 1][j], dp[i][j + 1])
            }
        }
    }
    val result = mutableListOf<DiffLine>()
    var i = 0
    var j = 0
    while (i < before.size && j < after.size) {
        when {
            before[i] == after[j] -> {
                result += DiffLine(DiffKind.SAME, before[i])
                i++
                j++
            }

            dp[i + 1][j] >= dp[i][j + 1] -> {
                result += DiffLine(DiffKind.REMOVED, before[i])
                i++
            }

            else -> {
                result += DiffLine(DiffKind.ADDED, after[j])
                j++
            }
        }
    }
    while (i < before.size) result += DiffLine(DiffKind.REMOVED, before[i++])
    while (j < after.size) result += DiffLine(DiffKind.ADDED, after[j++])
    return result
}

// ---------------- 公共展示 ----------------

@Composable
private fun RiskBadge(risk: String) {
    val (label, color) = when (risk) {
        AgentWriteRiskLevel.HIGH_RISK_WRITE -> "高风险" to appColors.danger
        AgentWriteRiskLevel.DESTRUCTIVE -> "破坏性" to appColors.danger
        AgentWriteRiskLevel.LOW_RISK_WRITE -> "低风险" to appColors.success
        else -> "一般写入" to appColors.success
    }
    Surface(color = color.copy(alpha = 0.12f)) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

internal fun confirmLabel(operationType: String): String = when (operationType) {
    AgentWriteOperationType.UPDATE_CHAPTER_SYNOPSIS -> "确认修改梗概"
    AgentWriteOperationType.UPDATE_CHAPTER_CONTENT -> "确认覆盖正文"
    AgentWriteOperationType.CREATE_OUTLINE_NODE -> "确认创建大纲节点"
    AgentWriteOperationType.UPDATE_OUTLINE_NODE -> "确认修改大纲节点"
    AgentWriteOperationType.DELETE_OUTLINE_NODE -> "确认删除大纲节点"
    AgentWriteOperationType.CREATE_OUTLINE_CATEGORY -> "确认新增大纲分类"
    AgentWriteOperationType.DELETE_OUTLINE_CATEGORY -> "确认删除大纲分类"
    AgentWriteOperationType.MOVE_OUTLINE_NODE -> "确认移动大纲节点"
    AgentWriteOperationType.CREATE_CHAPTER -> "确认新建章节"
    AgentWriteOperationType.DELETE_CHAPTER -> "确认删除章节"
    AgentWriteOperationType.CREATE_VOLUME -> "确认新建分卷"
    AgentWriteOperationType.DELETE_VOLUME -> "确认删除分卷"
    AgentWriteOperationType.CREATE_PREFERENCE_RULE -> "确认新增规则"
    AgentWriteOperationType.UPDATE_PREFERENCE_RULE -> "确认编辑规则"
    AgentWriteOperationType.DELETE_PREFERENCE_RULE -> "确认删除规则"
    AgentWriteOperationType.SET_PREFERENCE_RULE_ENABLED -> "确认切换规则状态"
    else -> "确认写入"
}

@Composable
private fun statusColor(status: String): Color = when (status) {
    AgentWriteOperationStatus.SUCCEEDED -> appColors.success
    AgentWriteOperationStatus.FAILED,
    AgentWriteOperationStatus.CONFLICT,
    AgentWriteOperationStatus.REJECTED -> appColors.danger

    AgentWriteOperationStatus.EXECUTING -> appColors.info
    AgentWriteOperationStatus.ROLLED_BACK,
    AgentWriteOperationStatus.CANCELLED -> appColors.muted

    else -> appColors.warning
}

internal fun agentWriteFormatTime(time: Long): String = runCatching {
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(time))
}.getOrDefault("")

/** 从 beforeSnapshot 中提取用于展示的原文；失败时返回空串 */
internal fun beforeContent(operation: AgentWriteOperation): String {
    val raw = operation.beforeSnapshot
    return runCatching {
        val obj = kotlinx.serialization.json.Json.parseToJsonElement(raw)
            .let { it as? kotlinx.serialization.json.JsonObject }
            ?: return ""
        when (operation.operationType) {
            AgentWriteOperationType.UPDATE_CHAPTER_SYNOPSIS ->
                obj["summary"]?.let { it as? kotlinx.serialization.json.JsonPrimitive }
                    ?.content ?: ""

            AgentWriteOperationType.UPDATE_CHAPTER_CONTENT ->
                obj["content"]?.let { it as? kotlinx.serialization.json.JsonPrimitive }
                    ?.content ?: ""

            else -> {
                obj["content"]?.let { it as? kotlinx.serialization.json.JsonPrimitive }
                    ?.content ?: ""
            }
        }
    }.getOrDefault("")
}
