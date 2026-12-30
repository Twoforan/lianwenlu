package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.ui.theme.overlayColor
import androidx.compose.foundation.border
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.components.revealOnIme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Rule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.agent.rules.AgentPreferenceRuleLimits
import com.lianwenqi.app.ui.components.CenteredDialog
import com.lianwenqi.app.ui.components.dialogContentTouchShield

/** 按规则设计稿独立布局，标题与操作固定，表单随键盘和大字体在内部滚动。 */
@Composable
internal fun AgentPreferenceRuleEditor(
    id: Long?, originalName: String, originalContent: String, originalEnabled: Boolean,
    saving: Boolean, error: String?, onSave: (String, String, Boolean) -> Unit, onDismiss: () -> Unit
) {
    val colors = agentHistoryPalette()
    var name by rememberSaveable(id, originalName) { mutableStateOf(originalName) }
    var content by rememberSaveable(id, originalContent) { mutableStateOf(originalContent) }
    var enabled by rememberSaveable(id) { mutableStateOf(false) }
    val invalidName = name.length > AgentPreferenceRuleLimits.MAX_NAME_CHARS ||
        name.any { it.isISOControl() || it == '\u2028' || it == '\u2029' }
    val invalidContent = content.length > AgentPreferenceRuleLimits.MAX_CONTENT_CHARS
    val valid = name.isNotBlank() && !invalidName && content.isNotBlank() && !invalidContent
    val changed = name.trim() != originalName || content.trim() != originalContent
    val dismiss = { if (!saving) onDismiss() }

    CenteredDialog(onDismissRequest = dismiss, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Surface(
            modifier = Modifier.widthIn(max = 381.dp).fillMaxWidth()
                .heightIn(max = minOf(600.dp, maxHeight))
                .testTag("agent-preference-rule-editor")
                .dialogContentTouchShield(),
            shape = RoundedCornerShape(10.dp), color = overlayColor(colors.surface),
            border = uiBorderStroke(1.dp, colors.line)
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        Modifier.size(48.dp).background(colors.soft, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Rule, null, Modifier.size(26.dp), tint = colors.accent)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(if (id == null) "新增规则" else "编辑规则", color = colors.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                        Text(
                            if (id == null) "新增一条全局规则" else "修改规则名称和内容",
                            color = colors.muted, fontSize = 10.sp, lineHeight = 16.sp
                        )
                    }
                }
                HorizontalDivider(color = colors.line)
                Column(
                    Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = 17.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Box(Modifier.width(3.dp).height(12.dp).background(colors.accent, RoundedCornerShape(2.dp)))
                        Text("规则信息", color = colors.ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                    RuleEditorField(
                        label = "规则名称", value = name, onValueChange = { name = it },
                        placeholder = "例如：人设规则", tag = "agent-preference-rule-name", enabled = !saving,
                        singleLine = true, invalid = invalidName,
                        errorMessage = if (name.length > AgentPreferenceRuleLimits.MAX_NAME_CHARS)
                            "规则名称最多 ${AgentPreferenceRuleLimits.MAX_NAME_CHARS} 字" else "规则名称不能包含换行或控制字符"
                    )
                    RuleEditorField(
                        label = "规则内容", value = content, onValueChange = { content = it },
                        placeholder = "填写你希望agent遵守的规则", tag = "agent-preference-rule-content", enabled = !saving,
                        singleLine = false, invalid = invalidContent,
                        errorMessage = "每条规则最多 ${AgentPreferenceRuleLimits.MAX_CONTENT_CHARS} 字"
                    )
                    Spacer(Modifier.height(6.dp))
                    if (id == null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp),
                            color = colors.surface, border = uiBorderStroke(1.dp, colors.line)
                        ) {
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 60.dp)
                                    .testTag("agent-preference-rule-enable")
                                    .toggleable(value = enabled, enabled = !saving, role = Role.Switch, onValueChange = { enabled = it })
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("启用该规则", color = colors.ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    Text("新增后，立即启用该规则", color = colors.muted, fontSize = 11.sp, lineHeight = 16.sp)
                                }
                                // 整行提供开关语义及点击区域，避免两个独立的切换控件。
                                Box(
                                    Modifier.size(width = 40.dp, height = 25.dp)
                                        .background(if (enabled) colors.accent else appColors.switchOffTrack, CircleShape).padding(4.dp),
                                    contentAlignment = if (enabled) Alignment.CenterEnd else Alignment.CenterStart
                                ) {
                                    Box(Modifier.size(16.dp).background(if (enabled) appColors.onAccent else appColors.switchOffThumb, CircleShape))
                                }
                            }
                        }
                    } else {
                        Text(
                            "当前${if (originalEnabled) "已启用" else "已关闭"}，保存不会改变启用状态。",
                            color = colors.muted, fontSize = 11.sp, lineHeight = 17.sp
                        )
                    }
                    error?.let { message ->
                        Text(
                            message, Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(8.dp)).padding(10.dp),
                            color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 12.sp, lineHeight = 18.sp
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                }
                HorizontalDivider(color = colors.line)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RuleEditorAction("取消", dismiss, Modifier.weight(1f), enabled = !saving)
                    RuleEditorAction(
                        if (saving) "保存中…" else if (id == null) "添加规则" else "确认保存",
                        { onSave(name.trim(), content.trim(), enabled) }, Modifier.weight(1f), primary = true,
                        enabled = valid && !saving && (id == null || changed)
                    )
                }
            }
        }
    }
}

@Composable
private fun RuleEditorField(
    label: String, value: String, onValueChange: (String) -> Unit, placeholder: String, tag: String,
    enabled: Boolean, singleLine: Boolean, invalid: Boolean, errorMessage: String
) {
    val colors = agentHistoryPalette()
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val focusManager = LocalFocusManager.current
    val shape = RoundedCornerShape(10.dp)
    val textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink, fontSize = 13.sp, lineHeight = 20.sp)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = colors.muted, fontSize = 11.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium)
        CompositionLocalProvider(LocalTextSelectionColors provides TextSelectionColors(colors.accent, colors.accent.copy(alpha = .22f))) {
            BasicTextField(
                value = value, onValueChange = onValueChange, enabled = enabled,
                singleLine = singleLine, maxLines = if (singleLine) 1 else 6,
                textStyle = textStyle, cursorBrush = SolidColor(colors.accent), interactionSource = interactionSource,
                keyboardOptions = KeyboardOptions(imeAction = if (singleLine) ImeAction.Next else ImeAction.Default),
                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                modifier = Modifier.revealOnIme().fillMaxWidth().heightIn(min = 40.dp)
                    .clip(shape).background(colors.surface)
                    .border(1.dp, if (invalid) MaterialTheme.colorScheme.error else if (focused) colors.accent else colors.line.decorativeBorder(), shape)
                    .padding(horizontal = 14.dp, vertical = 10.dp).testTag(tag)
                    .semantics {
                        contentDescription = label
                        if (invalid) error(errorMessage)
                    },
                decorationBox = { input ->
                    Box(contentAlignment = Alignment.TopStart) {
                        if (value.isEmpty()) Text(placeholder, style = textStyle.copy(color = colors.muted, fontSize = 11.sp))
                        input()
                    }
                }
            )
        }
        if (invalid) Text(errorMessage, color = MaterialTheme.colorScheme.error, fontSize = 10.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun RuleEditorAction(label: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean, primary: Boolean = false) {
    val colors = agentHistoryPalette()
    val shape = RoundedCornerShape(13.dp)
    val primaryInk = appColors.onAccent
    Box(
        modifier.heightIn(min = 48.dp)
            .then(if (primary && enabled) Modifier.shadow(7.dp, shape, ambientColor = colors.accent.copy(alpha = .23f), spotColor = colors.accent.copy(alpha = .23f)) else Modifier)
            .clip(shape)
            .background(if (primary) Brush.horizontalGradient(listOf(colors.accent, colors.accentEnd)) else SolidColor(colors.surface))
            .border(1.dp, if (primary) Color.Transparent else colors.line.decorativeBorder(), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val ink = (if (primary) primaryInk else colors.muted).copy(alpha = if (enabled) 1f else .45f)
            Text(label, color = ink, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
            if (primary) Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(15.dp), tint = ink)
        }
    }
}
