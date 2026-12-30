package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Rule
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.agent.rules.AgentPreferenceRule
import com.lianwenqi.app.agent.rules.AgentPreferenceRuleLimits
import com.lianwenqi.app.agent.rules.displayName
import com.lianwenqi.app.ui.components.CenteredDialog
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import kotlinx.coroutines.delay

data class AgentPreferenceRulesUiState(
    val rules: List<AgentPreferenceRule> = emptyList(),
    val loading: Boolean = true,
    val saving: Boolean = false,
    val error: String? = null
)

private data class RuleConfirmation(val ids: List<Long>)

internal const val AGENT_PREFERENCE_RULE_EXPLANATION =
    "规则全局生效，不绑定书籍。右上角开关可直接启用或停用，长按规则可批量编辑；Agent 新增规则默认关闭，Agent 编辑、删除和启停规则仍需确认。"

@Composable
internal fun AgentPreferenceRulesCard(state: AgentPreferenceRulesUiState, onManage: () -> Unit) {
    val colors = agentHistoryPalette()
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
        color = colors.surface, border = uiBorderStroke(1.dp, colors.line)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.size(36.dp).background(colors.soft, RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Rule, null, Modifier.size(20.dp), tint = colors.accent)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("规则偏好", color = colors.ink, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text("配置写入或生成前优先载入的全局规则。", color = colors.muted, fontSize = 11.sp, lineHeight = 17.sp)
                }
            }
            Text(
                if (state.loading) "正在读取规则…"
                else "${state.rules.size}/${AgentPreferenceRuleLimits.MAX_RULES} 条规则 · 已启用 ${state.rules.count { it.enabled }} 条",
                color = colors.accent, fontSize = 12.sp
            )
            Text(AGENT_PREFERENCE_RULE_EXPLANATION, color = colors.muted, fontSize = 11.sp, lineHeight = 17.sp)
            if (state.error != null) RuleError(state.error)
            AgentHistoryAction("管理规则偏好", onManage, Modifier.fillMaxWidth())
        }
    }
}

/** 普通模式只展示规则；长按进入多选，标题和操作区固定，列表在内部滚动。 */
@Composable
internal fun AgentPreferenceRulesDialog(
    state: AgentPreferenceRulesUiState,
    onCreate: (String, String, Boolean, () -> Unit) -> Unit,
    onUpdate: (Long, String, String, () -> Unit) -> Unit,
    onSetEnabled: (List<Long>, Boolean, () -> Unit) -> Unit,
    onDelete: (List<Long>, () -> Unit) -> Unit,
    onClearError: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
    var batchEditing by remember { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editorOriginal by rememberSaveable { mutableStateOf("") }
    var editorOriginalName by rememberSaveable { mutableStateOf("") }
    var editorOriginalEnabled by rememberSaveable { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf<RuleConfirmation?>(null) }
    val colors = agentHistoryPalette()
    val leaveBatch = {
        selectedIds = emptySet()
        batchEditing = false
        onClearError()
    }
    val dismiss = {
        if (!state.saving) {
            if (batchEditing) leaveBatch() else onDismiss()
        }
    }
    LaunchedEffect(state.rules) {
        val currentIds = state.rules.mapTo(mutableSetOf()) { it.id }
        selectedIds = selectedIds.intersect(currentIds)
        // 实时列表可能被其它入口更新；已失效的删除目标必须重新选择确认。
        if (confirmation?.ids?.any { it !in currentIds } == true) confirmation = null
        if (state.rules.isEmpty()) batchEditing = false
    }

    if (adding || editingId != null) {
        AgentPreferenceRuleEditor(
            id = editingId, originalName = editorOriginalName,
            originalContent = editorOriginal, originalEnabled = editorOriginalEnabled,
            saving = state.saving, error = state.error,
            onSave = { name, content, enabled ->
                val saved = { adding = false; editingId = null; Unit }
                val id = editingId
                if (id == null) onCreate(name, content, enabled, saved) else onUpdate(id, name, content, saved)
            },
            onDismiss = {
                if (!state.saving) {
                    adding = false
                    editingId = null
                    onClearError()
                }
            }
        )
        return
    }

    val pending = confirmation
    if (pending != null) {
        val dismissConfirmation = {
            if (!state.saving) {
                confirmation = null
                onClearError()
            }
        }
        AgentHistoryDialog(onDismiss = dismissConfirmation) {
            AgentPreferenceRulesHeading("确认删除规则", "请核对以下 ${pending.ids.size} 条规则", dismissConfirmation, enabled = !state.saving)
            HorizontalDivider(color = colors.line)
            Column(
                Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "将永久删除选中的 ${pending.ids.size} 条规则，无法撤销。",
                    color = colors.muted, fontSize = 13.sp, lineHeight = 20.sp
                )
                state.rules.filter { it.id in pending.ids }.forEach { rule ->
                    Text(
                        "${rule.displayName} · ${if (rule.enabled) "已启用" else "已关闭"}\n${rule.content}",
                        modifier = Modifier.testTag("agent-preference-rule-confirmation-${rule.id}"),
                        color = colors.ink, fontSize = 12.sp, lineHeight = 18.sp
                    )
                }
                state.error?.let { RuleError(it) }
            }
            HorizontalDivider(color = colors.line)
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RuleFooterButton("取消", dismissConfirmation, Modifier.weight(1f), enabled = !state.saving)
                RuleFooterButton(
                    if (state.saving) "删除中…" else "删除规则",
                    { onDelete(pending.ids) { confirmation = null; leaveBatch() } },
                    Modifier.weight(1f), primary = true, destructive = true, enabled = !state.saving
                )
            }
        }
        return
    }

    val interactive = !state.loading && !state.saving
    CenteredDialog(onDismissRequest = dismiss, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Surface(
            modifier = Modifier.widthIn(max = 381.dp).fillMaxWidth().height(minOf(535.dp, maxHeight))
                .testTag("agent-preference-rules-dialog").dialogContentTouchShield(),
            shape = RoundedCornerShape(10.dp), color = overlayColor(colors.page), border = uiBorderStroke(1.dp, colors.line)
        ) {
            Column {
                AgentPreferenceRulesHeading(
                    "规则偏好", "${state.rules.size}/${AgentPreferenceRuleLimits.MAX_RULES} 条 · 已启用 ${state.rules.count { it.enabled }} 条"
                )
                HorizontalDivider(color = colors.line)
                if (batchEditing) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("已选择 ${selectedIds.size} 条", Modifier.weight(1f), color = colors.muted, fontSize = 11.sp)
                        RuleTextAction(
                            "退出多选", leaveBatch, Modifier.testTag("agent-preference-rules-batch-exit"),
                            enabled = !state.saving
                        )
                        RuleTextAction(
                            if (selectedIds.size == state.rules.size) "取消全选" else "全选",
                            {
                                selectedIds = if (selectedIds.size == state.rules.size) emptySet()
                                else state.rules.mapTo(mutableSetOf()) { it.id }
                            }, enabled = interactive
                        )
                    }
                }
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth().testTag("agent-preference-rules-list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (state.error != null) {
                        item { RuleError(state.error) }
                        item { RuleTextAction("重新读取规则", onRetry, enabled = !state.saving) }
                    }
                    if (state.loading) {
                        item { Text("正在读取规则…", color = colors.muted, fontSize = 13.sp) }
                    } else if (state.rules.isEmpty()) {
                        item {
                            Text("暂无规则，点击下方“新建”添加。", color = colors.muted, fontSize = 13.sp, lineHeight = 20.sp)
                        }
                    } else if (!batchEditing) {
                        item { Text("长按规则可批量编辑", color = colors.muted, fontSize = 10.sp, lineHeight = 16.sp) }
                    }
                    items(state.rules, key = { it.id }) { rule ->
                        AgentPreferenceRuleItem(
                            rule = rule, batchEditing = batchEditing, selected = rule.id in selectedIds,
                            enabled = interactive,
                            onSelect = { selectedIds = if (rule.id in selectedIds) selectedIds - rule.id else selectedIds + rule.id },
                            onLongPress = { batchEditing = true; selectedIds = selectedIds + rule.id },
                            onEdit = {
                                onClearError()
                                editorOriginal = rule.content
                                editorOriginalName = rule.displayName
                                editorOriginalEnabled = rule.enabled
                                editingId = rule.id
                            },
                            onToggle = { onClearError(); onSetEnabled(listOf(rule.id), !rule.enabled) {} },
                            onDelete = { onClearError(); confirmation = RuleConfirmation(listOf(rule.id)) }
                        )
                    }
                }
                HorizontalDivider(color = colors.line)
                Row(
                    Modifier.fillMaxWidth().testTag("agent-preference-rules-footer").padding(horizontal = 16.dp, vertical = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (batchEditing) {
                        RuleFooterButton(
                            "删除", { onClearError(); confirmation = RuleConfirmation(selectedIds.sorted()) },
                            Modifier.weight(1f).testTag("agent-preference-rules-batch-delete"),
                            destructive = true, enabled = interactive && selectedIds.isNotEmpty()
                        )
                        RuleFooterButton(
                            "关闭", { onClearError(); onSetEnabled(selectedIds.sorted(), false, leaveBatch) },
                            Modifier.weight(1f).testTag("agent-preference-rules-batch-close"),
                            enabled = interactive && selectedIds.isNotEmpty()
                        )
                        RuleFooterButton(
                            if (state.saving) "保存中…" else "启用",
                            { onClearError(); onSetEnabled(selectedIds.sorted(), true, leaveBatch) },
                            Modifier.weight(1f).testTag("agent-preference-rules-batch-enable"),
                            primary = true, enabled = interactive && selectedIds.isNotEmpty()
                        )
                    } else {
                        RuleFooterButton(
                            "新建",
                            {
                                onClearError()
                                editorOriginal = ""
                                editorOriginalName = ""
                                editorOriginalEnabled = false
                                adding = true
                            },
                            Modifier.weight(1f).testTag("agent-preference-rules-create"),
                            enabled = interactive && state.rules.size < AgentPreferenceRuleLimits.MAX_RULES
                        )
                        RuleFooterButton("完成", dismiss, Modifier.weight(1f), primary = true, enabled = !state.saving)
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentPreferenceRulesHeading(title: String, subtitle: String, onDismiss: (() -> Unit)? = null, enabled: Boolean = true) {
    val colors = agentHistoryPalette()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(48.dp).background(colors.soft, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.AutoMirrored.Outlined.Rule, null, Modifier.size(26.dp), tint = colors.accent)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = colors.ink, fontSize = 21.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = colors.muted, fontSize = 10.sp, lineHeight = 16.sp)
        }
        if (onDismiss != null) {
            IconButton(onClick = onDismiss, enabled = enabled) {
                Icon(Icons.Filled.Close, "关闭", Modifier.size(20.dp), tint = colors.muted)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun AgentPreferenceRuleItem(
    rule: AgentPreferenceRule, batchEditing: Boolean, selected: Boolean, enabled: Boolean,
    onSelect: () -> Unit, onLongPress: () -> Unit, onEdit: () -> Unit, onToggle: () -> Unit, onDelete: () -> Unit
) {
    val colors = agentHistoryPalette()
    val clipboard = LocalClipboardManager.current
    var expanded by rememberSaveable(rule.id, rule.content) { mutableStateOf(false) }
    var copied by remember(rule.content) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2_000)
            copied = false
        }
    }
    val shape = RoundedCornerShape(10.dp)
    Surface(
        modifier = Modifier.fillMaxWidth().shadow(surfaceElevation(3.dp), shape)
            .testTag("agent-preference-rule-${rule.id}")
            .combinedClickable(
                enabled = enabled, onClickLabel = if (batchEditing) "选择规则" else "展开或收起规则",
                onClick = { if (batchEditing) onSelect() else expanded = !expanded },
                onLongClickLabel = "批量编辑规则", onLongClick = onLongPress
            ),
        shape = shape, color = colors.surface,
        border = BorderStroke(1.dp, if (selected) colors.accent else colors.line.decorativeBorder())
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(start = if (batchEditing) 2.dp else 14.dp, end = 4.dp, top = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (batchEditing) {
                    Box(
                        Modifier.size(40.dp, 48.dp).toggleable(
                            value = selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onSelect() }
                        ).semantics { contentDescription = "选择规则 #${rule.id}" },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier.size(20.dp).clip(CircleShape)
                                .background(if (selected) colors.accent else colors.surface)
                                .border(1.dp, if (selected) colors.accent else colors.line.decorativeBorder(), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) Icon(Icons.Filled.Check, null, Modifier.size(14.dp), tint = colors.surface)
                        }
                    }
                }
                Text(
                    rule.displayName, Modifier.weight(1f).testTag("agent-preference-rule-title-${rule.id}"),
                    color = colors.ink, fontSize = 14.sp, lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                RuleQuickSwitch(rule, enabled, onToggle)
            }
            Text(
                rule.content,
                modifier = Modifier.padding(horizontal = 14.dp).testTag("agent-preference-rule-preview-${rule.id}")
                    .then(if (expanded) Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState()) else Modifier),
                color = colors.muted, fontSize = 12.sp, lineHeight = 19.sp,
                maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis
            )
            RuleTextAction(
                if (expanded) "收起内容" else "展开内容", { expanded = !expanded },
                Modifier.padding(start = 6.dp).testTag("agent-preference-rule-expand-${rule.id}"),
                enabled = enabled, fontSize = 10
            )
            HorizontalDivider(color = colors.line)
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.End
            ) {
                RuleTextAction("编辑", onEdit, icon = Icons.Outlined.Edit, enabled = enabled)
                RuleTextAction(
                    if (copied) "已复制" else "复制", { clipboard.setText(AnnotatedString(rule.content)); copied = true },
                    icon = Icons.Outlined.ContentCopy, enabled = enabled,
                    tint = appColors.success
                )
                RuleTextAction("删除", onDelete, icon = Icons.Outlined.DeleteOutline, enabled = enabled, tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun RuleQuickSwitch(rule: AgentPreferenceRule, enabled: Boolean, onToggle: () -> Unit) {
    val colors = agentHistoryPalette()
    Box(
        Modifier.size(48.dp).testTag("agent-preference-rule-toggle-${rule.id}")
            .toggleable(value = rule.enabled, enabled = enabled, role = Role.Switch, onValueChange = { onToggle() })
            .semantics {
                contentDescription = "${if (rule.enabled) "停用" else "启用"}规则 #${rule.id}"
                stateDescription = if (rule.enabled) "已启用" else "已关闭"
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(32.dp, 18.dp).clip(CircleShape)
                .background(if (rule.enabled) colors.accent.copy(alpha = if (enabled) 1f else .45f) else appColors.switchOffTrack)
                .padding(2.dp),
            contentAlignment = if (rule.enabled) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(Modifier.size(14.dp).background(if (rule.enabled) appColors.surface else appColors.switchOffThumb, CircleShape))
        }
    }
}

@Composable
private fun RuleTextAction(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    icon: ImageVector? = null, enabled: Boolean = true, tint: Color? = null, fontSize: Int = 11
) {
    val ink = (tint ?: agentHistoryPalette().accent).copy(alpha = if (enabled) 1f else .45f)
    Row(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(12.dp), tint = ink)
        Text(label, color = ink, fontSize = fontSize.sp, lineHeight = (fontSize + 6).sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun RuleFooterButton(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    primary: Boolean = false, destructive: Boolean = false, enabled: Boolean = true
) {
    val colors = agentHistoryPalette()
    val accent = if (destructive) MaterialTheme.colorScheme.error else colors.accent
    val primaryInk = appColors.onAccent
    val shape = RoundedCornerShape(13.dp)
    Box(
        modifier.heightIn(min = 48.dp).clip(shape)
            .background(if (primary) accent.copy(alpha = if (enabled) 1f else .45f) else colors.surface)
            .border(1.dp, if (primary) Color.Transparent else if (destructive) accent else colors.line.decorativeBorder(), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 8.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, color = (if (primary) primaryInk else if (destructive) accent else colors.muted).copy(alpha = if (enabled) 1f else .45f),
            fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun RuleError(message: String) {
    Text(
        message, modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(8.dp)).padding(10.dp),
        color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 12.sp, lineHeight = 18.sp
    )
}
