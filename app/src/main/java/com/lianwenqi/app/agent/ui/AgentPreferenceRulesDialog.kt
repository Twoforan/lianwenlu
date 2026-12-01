package com.lianwenqi.app.agent.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.outlined.Rule
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.agent.rules.AgentPreferenceRule
import com.lianwenqi.app.agent.rules.AgentPreferenceRuleLimits

data class AgentPreferenceRulesUiState(
    val rules: List<AgentPreferenceRule> = emptyList(),
    val loading: Boolean = true,
    val saving: Boolean = false,
    val error: String? = null
)

private data class RuleConfirmation(
    val ids: List<Long>,
    val enabled: Boolean? = null,
    val delete: Boolean = false
)

internal const val AGENT_PREFERENCE_RULE_EXPLANATION =
    "规则全局生效，不绑定书籍；未绑定书籍、切换书籍或解绑后都共用同一份规则。启用的规则会在 Agent 写入或生成前优先载入，勾选启用后即生效。Agent 新增规则属于低风险操作，默认关闭；编辑、删除和启停规则都需要确认。"

@Composable
internal fun AgentPreferenceRulesCard(state: AgentPreferenceRulesUiState, onManage: () -> Unit) {
    val colors = agentHistoryPalette()
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
        color = colors.surface, border = BorderStroke(1.dp, colors.line)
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
            if (state.error != null) RuleError(state.error)
            AgentHistoryAction("管理规则偏好", onManage, Modifier.fillMaxWidth())
        }
    }
}

/** 管理、编辑与确认共用现有弹窗容器；长列表、长正文和小屏键盘均在内部滚动。 */
@Composable
internal fun AgentPreferenceRulesDialog(
    state: AgentPreferenceRulesUiState,
    onCreate: (String, Boolean, () -> Unit) -> Unit,
    onUpdate: (Long, String, () -> Unit) -> Unit,
    onSetEnabled: (List<Long>, Boolean, () -> Unit) -> Unit,
    onDelete: (List<Long>, () -> Unit) -> Unit,
    onClearError: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editorOriginal by rememberSaveable { mutableStateOf("") }
    var editorOriginalEnabled by rememberSaveable { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf<RuleConfirmation?>(null) }
    val colors = agentHistoryPalette()
    val dismiss = { if (!state.saving) onDismiss() }
    LaunchedEffect(state.rules) {
        selectedIds = selectedIds.intersect(state.rules.mapTo(mutableSetOf()) { it.id })
    }

    if (adding || editingId != null) {
        AgentPreferenceRuleEditor(
            id = editingId, originalContent = editorOriginal, originalEnabled = editorOriginalEnabled,
            saving = state.saving, error = state.error,
            onSave = { content, enabled ->
                val saved = { adding = false; editingId = null; Unit }
                val id = editingId
                if (id == null) onCreate(content, enabled, saved) else onUpdate(id, content, saved)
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
        val title = if (pending.delete) "确认删除规则" else if (pending.enabled == true) "确认启用规则" else "确认关闭规则"
        val dismissConfirmation = { if (!state.saving) confirmation = null }
        AgentHistoryDialog(onDismiss = dismissConfirmation) {
            AgentPreferenceRulesHeading(title, "请核对以下 ${pending.ids.size} 条规则", dismissConfirmation, enabled = !state.saving)
            HorizontalDivider(color = colors.line)
            Column(
                Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    when {
                        pending.delete -> "将永久删除选中的 ${pending.ids.size} 条规则，无法撤销。"
                        pending.enabled == true -> "将启用选中的 ${pending.ids.size} 条规则，在 Agent 后续写入或生成前载入。"
                        else -> "将关闭选中的 ${pending.ids.size} 条规则，后续写入或生成不再载入这些规则。"
                    },
                    color = colors.muted, fontSize = 13.sp, lineHeight = 20.sp
                )
                state.rules.filter { it.id in pending.ids }.forEach { rule ->
                    Text(
                        "#${rule.id} · ${if (rule.enabled) "已启用" else "已关闭"}\n${rule.content}",
                        modifier = Modifier.testTag("agent-preference-rule-confirmation-${rule.id}"),
                        color = colors.ink, fontSize = 12.sp, lineHeight = 18.sp
                    )
                }
                state.error?.let { RuleError(it) }
            }
            HorizontalDivider(color = colors.line)
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AgentHistoryAction("取消", { confirmation = null; onClearError() }, Modifier.weight(1f), enabled = !state.saving)
                AgentHistoryAction(
                    if (state.saving) "保存中…" else title.removePrefix("确认"),
                    {
                        val saved = { selectedIds = emptySet(); confirmation = null; Unit }
                        if (pending.delete) onDelete(pending.ids, saved)
                        else onSetEnabled(pending.ids, pending.enabled == true, saved)
                    },
                    Modifier.weight(1f), primary = true, destructive = pending.delete, enabled = !state.saving
                )
            }
        }
        return
    }

    AgentHistoryDialog(onDismiss = dismiss) {
        AgentPreferenceRulesHeading(
            "规则偏好", "${state.rules.size}/${AgentPreferenceRuleLimits.MAX_RULES} 条 · 已启用 ${state.rules.count { it.enabled }} 条",
            dismiss, enabled = !state.saving
        )
        HorizontalDivider(color = colors.line)
        LazyColumn(
            Modifier.weight(1f, fill = false).fillMaxWidth().testTag("agent-preference-rules-list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 独立 item 避免说明与批量操作拼成超出视口的大卡片。
            item { Text(AGENT_PREFERENCE_RULE_EXPLANATION, color = colors.muted, fontSize = 11.sp, lineHeight = 17.sp) }
            if (state.error != null) {
                item { RuleError(state.error) }
                item { RuleTextButton("重新读取规则", onRetry, enabled = !state.saving) }
            }
            item {
                AgentHistoryAction(
                    "新增规则（默认关闭）",
                    { onClearError(); editorOriginal = ""; editorOriginalEnabled = false; adding = true },
                    Modifier.fillMaxWidth(), primary = true,
                    enabled = !state.loading && !state.saving && state.rules.size < AgentPreferenceRuleLimits.MAX_RULES
                )
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("已选择 ${selectedIds.size} 条", Modifier.weight(1f), color = colors.muted, fontSize = 12.sp)
                    RuleTextButton(
                        if (selectedIds.size == state.rules.size && state.rules.isNotEmpty()) "取消全选" else "全选",
                        onClick = {
                            selectedIds = if (selectedIds.size == state.rules.size) emptySet()
                            else state.rules.mapTo(mutableSetOf()) { it.id }
                        }, enabled = state.rules.isNotEmpty() && !state.saving
                    )
                }
            }
            if (selectedIds.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AgentHistoryAction("批量启用", { onClearError(); confirmation = RuleConfirmation(selectedIds.sorted(), enabled = true) }, Modifier.weight(1f), enabled = !state.saving)
                        AgentHistoryAction("批量关闭", { onClearError(); confirmation = RuleConfirmation(selectedIds.sorted(), enabled = false) }, Modifier.weight(1f), enabled = !state.saving)
                    }
                }
                item {
                    AgentHistoryAction("删除选中（${selectedIds.size}）", { onClearError(); confirmation = RuleConfirmation(selectedIds.sorted(), delete = true) }, Modifier.fillMaxWidth(), destructive = true, enabled = !state.saving)
                }
            }
            if (state.loading) {
                item { Text("正在读取规则…", color = colors.muted, fontSize = 13.sp) }
            } else if (state.rules.isEmpty()) {
                item { Text("暂无规则。新增后默认关闭，可主动勾选启用。", color = colors.muted, fontSize = 13.sp, lineHeight = 20.sp) }
            }
            items(state.rules, key = { it.id }) { rule ->
                AgentPreferenceRuleItem(
                    rule = rule, selected = rule.id in selectedIds, saving = state.saving,
                    onSelect = { checked -> selectedIds = if (checked) selectedIds + rule.id else selectedIds - rule.id },
                    onEdit = { onClearError(); editorOriginal = rule.content; editorOriginalEnabled = rule.enabled; editingId = rule.id },
                    onToggle = { onClearError(); confirmation = RuleConfirmation(listOf(rule.id), enabled = !rule.enabled) },
                    onDelete = { onClearError(); confirmation = RuleConfirmation(listOf(rule.id), delete = true) }
                )
            }
        }
        HorizontalDivider(color = colors.line)
        AgentHistoryAction("完成", dismiss, Modifier.fillMaxWidth().padding(16.dp), primary = true, enabled = !state.saving)
    }
}

@Composable
private fun AgentPreferenceRulesHeading(title: String, subtitle: String, onDismiss: () -> Unit, enabled: Boolean = true) {
    val colors = agentHistoryPalette()
    Row(
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(46.dp).background(colors.soft, RoundedCornerShape(15.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.AutoMirrored.Outlined.Rule, null, Modifier.size(25.dp), tint = colors.accent)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = colors.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = colors.muted, fontSize = 12.sp, lineHeight = 18.sp)
        }
        IconButton(onClick = onDismiss, enabled = enabled) {
            Icon(Icons.Filled.Close, "关闭", Modifier.size(20.dp), tint = colors.muted)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AgentPreferenceRuleItem(
    rule: AgentPreferenceRule, selected: Boolean, saving: Boolean,
    onSelect: (Boolean) -> Unit, onEdit: () -> Unit, onToggle: () -> Unit, onDelete: () -> Unit
) {
    val colors = agentHistoryPalette()
    var truncated by remember(rule.content) { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("agent-preference-rule-${rule.id}"),
        shape = RoundedCornerShape(14.dp), color = colors.surface,
        border = BorderStroke(1.dp, if (selected) colors.accent else colors.line)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = selected, onCheckedChange = onSelect, enabled = !saving,
                    colors = ruleCheckboxColors(),
                    modifier = Modifier.semantics { contentDescription = "选择规则 #${rule.id}" }
                )
                Text(
                    "规则 #${rule.id}", Modifier.weight(1f), color = colors.ink, fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(if (rule.enabled) "已启用" else "已关闭", color = if (rule.enabled) colors.accent else colors.muted, fontSize = 12.sp)
            }
            // 限制单个 Lazy item 的正文高度，完整内容仍由编辑与确认页独立滚动展示。
            Text(
                rule.content, color = colors.ink, fontSize = 13.sp, lineHeight = 20.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                onTextLayout = { truncated = it.hasVisualOverflow }
            )
            if (truncated) Text("编辑或确认可查看全文", color = colors.muted, fontSize = 11.sp, lineHeight = 17.sp)
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                RuleTextButton("编辑", onEdit, enabled = !saving)
                RuleTextButton(if (rule.enabled) "关闭" else "启用", onToggle, enabled = !saving)
                RuleTextButton("删除", onDelete, enabled = !saving, destructive = true)
            }
        }
    }
}

@Composable
private fun ruleCheckboxColors() = agentHistoryPalette().let { colors ->
    CheckboxDefaults.colors(
        checkedColor = colors.accent, uncheckedColor = colors.muted, checkmarkColor = colors.surface,
        disabledCheckedColor = colors.accent.copy(alpha = 0.45f), disabledUncheckedColor = colors.muted.copy(alpha = 0.45f)
    )
}

@Composable
private fun RuleTextButton(label: String, onClick: () -> Unit, enabled: Boolean = true, destructive: Boolean = false) {
    val colors = agentHistoryPalette()
    TextButton(
        onClick = onClick, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp),
        colors = ButtonDefaults.textButtonColors(
            contentColor = if (destructive) MaterialTheme.colorScheme.error else colors.accent,
            disabledContentColor = colors.muted.copy(alpha = 0.45f)
        )
    ) {
        Text(label, fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun AgentPreferenceRuleEditor(
    id: Long?, originalContent: String, originalEnabled: Boolean, saving: Boolean, error: String?,
    onSave: (String, Boolean) -> Unit, onDismiss: () -> Unit
) {
    val colors = agentHistoryPalette()
    var content by rememberSaveable(id, originalContent) { mutableStateOf(originalContent) }
    var enabled by rememberSaveable(id) { mutableStateOf(false) }
    val valid = content.isNotBlank() && content.length <= AgentPreferenceRuleLimits.MAX_CONTENT_CHARS
    AgentHistoryDialog(onDismiss = onDismiss) {
        AgentPreferenceRulesHeading(
            if (id == null) "新增规则" else "编辑规则 #$id",
            if (id == null) "新增默认关闭，可主动启用" else "全局生效 · 当前${if (originalEnabled) "已启用" else "已关闭"}",
            onDismiss, enabled = !saving
        )
        HorizontalDivider(color = colors.line)
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                if (id == null) "新增默认关闭。请检查内容，按需主动勾选启用。"
                else "保存前请确认修改内容；当前${if (originalEnabled) "已启用" else "已关闭"}，编辑不会改变启用状态。",
                color = colors.muted, fontSize = 12.sp, lineHeight = 18.sp
            )
            OutlinedTextField(
                value = content, onValueChange = { content = it }, enabled = !saving,
                modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 260.dp).testTag("agent-preference-rule-content"),
                label = { Text("规则内容") }, minLines = 5, maxLines = 10,
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 20.sp),
                shape = RoundedCornerShape(12.dp),
                isError = content.length > AgentPreferenceRuleLimits.MAX_CONTENT_CHARS,
                supportingText = { Text("${content.length}/${AgentPreferenceRuleLimits.MAX_CONTENT_CHARS} 字") },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent, unfocusedBorderColor = colors.line,
                    disabledBorderColor = colors.line,
                    focusedTextColor = colors.ink, unfocusedTextColor = colors.ink,
                    disabledTextColor = colors.ink.copy(alpha = 0.45f), errorTextColor = colors.ink,
                    focusedContainerColor = colors.surface, unfocusedContainerColor = colors.surface,
                    disabledContainerColor = colors.surface, errorContainerColor = colors.surface,
                    focusedLabelColor = colors.accent, unfocusedLabelColor = colors.muted,
                    disabledLabelColor = colors.muted.copy(alpha = 0.45f),
                    focusedSupportingTextColor = colors.muted, unfocusedSupportingTextColor = colors.muted,
                    disabledSupportingTextColor = colors.muted.copy(alpha = 0.45f),
                    cursorColor = colors.accent,
                    selectionColors = TextSelectionColors(colors.accent, colors.accent.copy(alpha = 0.22f))
                )
            )
            if (id == null) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(value = enabled, enabled = !saving, role = Role.Checkbox, onValueChange = { enabled = it }),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = enabled, onCheckedChange = null, enabled = !saving, colors = ruleCheckboxColors())
                    Text("创建后立即启用", color = colors.ink, fontSize = 13.sp)
                }
            }
            error?.let { RuleError(it) }
        }
        HorizontalDivider(color = colors.line)
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AgentHistoryAction("取消", onDismiss, Modifier.weight(1f), enabled = !saving)
            AgentHistoryAction(
                if (saving) "保存中…" else if (id == null) "确认新增" else "确认保存",
                { onSave(content, enabled) }, Modifier.weight(1f), primary = true,
                enabled = valid && !saving && (id == null || content != originalContent)
            )
        }
    }
}

@Composable
private fun RuleError(message: String) {
    Text(
        message, modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(8.dp)).padding(10.dp),
        color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 12.sp, lineHeight = 18.sp
    )
}
