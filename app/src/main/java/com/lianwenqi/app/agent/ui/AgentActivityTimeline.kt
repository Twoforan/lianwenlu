package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale

/** 展示执行记录与公开状态；不从模型回答中推测工具调用或生成思考文本。 */
@Composable
internal fun AgentActivityTimeline(
    activity: AgentActivityPresentation,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onAnswerQuestion: (() -> Unit)? = null,
    onReviewWrites: (() -> Unit)? = null
) {
    val accent = activity.state.activityColor()
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "activityChevron")
    val active = activity.state == AgentActivityState.RUNNING ||
        activity.state == AgentActivityState.WAITING
    // 折叠时也保留最近的真实节点回显；展开后不截掉较早的记录。
    val visibleItems = if (expanded) activity.items else if (active) activity.items.takeLast(3) else emptyList()
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("agent_activity_timeline"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        border = uiBorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.animateContentSize()) {
            Row(
                Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(role = Role.Button, onClickLabel = if (expanded) "收起运行过程" else "展开运行过程", onClick = onToggleExpanded)
                    .semantics { stateDescription = if (expanded) "已展开" else "已收起" }
                    .testTag("agent_activity_toggle")
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    Modifier.size(36.dp).background(accent.copy(alpha = 0.10f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (activity.state == AgentActivityState.RUNNING) {
                        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 1.5.dp, color = accent, trackColor = accent.copy(alpha = 0.10f))
                    }
                    Icon(activity.kind.activityIcon(), null, Modifier.size(17.dp), tint = accent)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        "运行过程" + if (activity.items.isEmpty()) "" else " · ${activity.items.size} 个节点",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        activity.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("agent_activity_status")
                    )
                }
                Icon(Icons.Filled.ExpandMore, null, Modifier.size(20.dp).rotate(rotation), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (activity.subtitle.isNotBlank()) {
                Text(
                    activity.subtitle,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 9.dp, bottom = if (visibleItems.isEmpty()) 12.dp else 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (expanded) 5 else 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (visibleItems.isNotEmpty()) {
                Column(Modifier.padding(start = 14.dp, end = 12.dp, top = 6.dp, bottom = 4.dp)) {
                    visibleItems.forEachIndexed { index, item ->
                        key(item.id) {
                            AgentActivityRow(item, last = index == visibleItems.lastIndex)
                        }
                    }
                }
            }
            val waiting = activity.state == AgentActivityState.WAITING
            val canAnswer = waiting && onAnswerQuestion != null &&
                (activity.kind == AgentActivityKind.QUESTION || activity.items.any {
                    it.kind == AgentActivityKind.QUESTION && it.state == AgentActivityState.WAITING
                })
            val canReview = waiting && onReviewWrites != null &&
                (activity.kind == AgentActivityKind.CONFIRMATION || activity.items.any {
                    it.kind == AgentActivityKind.CONFIRMATION && it.state == AgentActivityState.WAITING
                })
            if (canAnswer || canReview) {
                Column(Modifier.align(Alignment.End).padding(end = 6.dp)) {
                    if (canAnswer) {
                        TextButton(
                            onClick = { onAnswerQuestion?.invoke() },
                            colors = ButtonDefaults.textButtonColors(contentColor = accent),
                            modifier = Modifier.align(Alignment.End).testTag("agent_activity_pending_action")
                        ) { Text("回答问题") }
                    }
                    if (canReview) {
                        TextButton(
                            onClick = { onReviewWrites?.invoke() },
                            colors = ButtonDefaults.textButtonColors(contentColor = accent),
                            modifier = Modifier.align(Alignment.End).testTag(
                                if (canAnswer) "agent_activity_review_writes" else "agent_activity_pending_action"
                            )
                        ) { Text("查看待确认内容") }
                    }
                }
            }
            if (visibleItems.isNotEmpty()) {
                TextButton(
                    onClick = onToggleExpanded,
                    colors = ButtonDefaults.textButtonColors(contentColor = accent),
                    modifier = Modifier.align(Alignment.CenterHorizontally).testTag("agent_activity_show_all")
                ) {
                    Text(
                        if (expanded) "收起运行过程"
                        else if (activity.items.size > visibleItems.size) "展开全部 ${activity.items.size} 个节点"
                        else "展开详情",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun AgentActivityRow(item: AgentActivityItem, last: Boolean) {
    var detailsExpanded by remember(item.id) { mutableStateOf(false) }
    val color = item.state.activityColor()
    val lineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    Row(
        Modifier.fillMaxWidth().drawBehind {
            if (!last) {
                drawLine(lineColor, Offset(12.dp.toPx(), 29.dp.toPx()), Offset(12.dp.toPx(), size.height + 3.dp.toPx()), 1.dp.toPx())
            }
        }.testTag("agent_activity_item_${item.id}"),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier.padding(top = 3.dp).size(24.dp).background(color.copy(alpha = 0.10f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (item.state == AgentActivityState.RUNNING) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 1.5.dp, color = color, trackColor = color.copy(alpha = 0.10f))
            } else {
                val icon = when (item.state) {
                    AgentActivityState.SUCCEEDED -> Icons.Filled.Check
                    AgentActivityState.FAILED -> Icons.Filled.WarningAmber
                    AgentActivityState.STOPPED -> Icons.Filled.Close
                    AgentActivityState.WAITING -> if (item.kind == AgentActivityKind.QUESTION) Icons.AutoMirrored.Filled.Chat else Icons.Filled.Pause
                    else -> item.kind.activityIcon()
                }
                Icon(icon, null, Modifier.size(14.dp), tint = color)
            }
        }
        Column(Modifier.weight(1f).padding(bottom = 14.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().then(
                    if (item.details.isNotEmpty()) Modifier.clickable(
                        role = Role.Button,
                        onClickLabel = if (detailsExpanded) "收起${item.title}详情" else "查看${item.title}详情",
                        onClick = { detailsExpanded = !detailsExpanded }
                    ) else Modifier
                ).semantics {
                    if (item.details.isNotEmpty()) stateDescription = if (detailsExpanded) "已展开" else "已收起"
                }.testTag("agent_activity_item_toggle_${item.id}").padding(vertical = 3.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(item.kind.activityIcon(), null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        item.title,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                        maxLines = if (detailsExpanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.details.isNotEmpty()) {
                        Icon(Icons.Filled.ExpandMore, null, Modifier.size(16.dp).rotate(if (detailsExpanded) 180f else 0f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(
                    Modifier.padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        item.state.activityLabel(),
                        style = MaterialTheme.typography.labelSmall,
                        color = color,
                        modifier = Modifier.background(color.copy(alpha = 0.08f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                    item.durationMs?.let { duration ->
                        Text(formatAgentActivityDuration(duration), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (item.subtitle.isNotBlank()) {
                    Text(
                        item.subtitle,
                        modifier = Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (detailsExpanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (detailsExpanded) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("agent_activity_details_${item.id}"),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                ) {
                    SelectionContainer {
                        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())
                            .testTag("agent_activity_details_scroll_${item.id}").padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            item.details.forEachIndexed { index, (label, value) ->
                                if (index > 0) HorizontalDivider(color = lineColor)
                                Text(label, style = MaterialTheme.typography.labelSmall, color = color)
                                remember(value) { agentActivityDetailChunks(value) }.forEachIndexed { chunkIndex, chunk ->
                                    Text(chunk, modifier = Modifier.testTag("agent_activity_detail_${item.id}_${index}_$chunkIndex"),
                                        style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentActivityState.activityColor(): Color = when (this) {
    AgentActivityState.FAILED -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun AgentActivityKind.activityIcon(): ImageVector = when (this) {
    AgentActivityKind.THINKING, AgentActivityKind.GENERATION -> Icons.Filled.AutoAwesome
    AgentActivityKind.TOOL -> Icons.Filled.Build
    AgentActivityKind.QUESTION -> Icons.AutoMirrored.Filled.Chat
    AgentActivityKind.STEP -> Icons.Filled.AccountTree
    AgentActivityKind.CONFIRMATION -> Icons.Filled.Shield
    AgentActivityKind.RECOVERY -> Icons.Filled.Refresh
}

private fun AgentActivityState.activityLabel(): String = when (this) {
    AgentActivityState.RUNNING -> "进行中"
    AgentActivityState.WAITING -> "等待中"
    AgentActivityState.SUCCEEDED -> "已完成"
    AgentActivityState.FAILED -> "失败"
    AgentActivityState.STOPPED -> "已停止"
    AgentActivityState.PENDING -> "待执行"
}

internal fun formatAgentActivityDuration(durationMs: Long): String = when {
    durationMs < 1_000 -> "${durationMs.coerceAtLeast(0)} ms"
    durationMs < 60_000 -> String.format(Locale.ROOT, "%.1f 秒", durationMs / 1_000.0)
    else -> "${durationMs / 60_000} 分 ${(durationMs % 60_000) / 1_000} 秒"
}
