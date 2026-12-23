package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.ui.theme.overlayColor
import androidx.compose.foundation.BorderStroke
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider

/** 自动化模型设置：沿用历史与资料选择弹窗的配色、容器和固定底部操作。 */
@Composable
internal fun AgentModelSettingsDialog(
    models: List<AiModel>,
    providers: List<Provider>,
    taskModelId: Long,
    contentModelId: Long,
    onSelectTaskModel: (Long) -> Unit,
    onSelectContentModel: (Long) -> Unit,
    preferenceRulesState: AgentPreferenceRulesUiState,
    onManagePreferenceRules: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = agentHistoryPalette()
    val providerNames = remember(providers) { providers.associate { it.id to it.name } }

    AgentHistoryDialog(onDismiss = onDismiss) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(46.dp).background(colors.soft, RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Tune, null, Modifier.size(25.dp), tint = colors.accent)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("自动化设置", color = colors.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text("配置执行模型与全局规则偏好", color = colors.muted, fontSize = 12.sp, lineHeight = 18.sp)
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, "关闭自动化设置", Modifier.size(20.dp), tint = colors.muted)
            }
        }
        HorizontalDivider(color = colors.line)

        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AgentModelSettingCard(
                title = "任务模型",
                description = "用于生成计划、思考与工具调用。",
                icon = Icons.Outlined.AccountTree,
                currentModelId = taskModelId,
                fallbackLabel = "跟随当前会话模型",
                models = models,
                providerNames = providerNames,
                onSelect = onSelectTaskModel
            )
            AgentModelSettingCard(
                title = "正文生成模型",
                description = "执行正文生成步骤时使用，可独立指定模型。",
                icon = Icons.Outlined.AutoAwesome,
                currentModelId = contentModelId,
                fallbackLabel = "跟随任务模型",
                models = models,
                providerNames = providerNames,
                followLabel = "跟随任务模型",
                onSelect = onSelectContentModel
            )
            AgentPreferenceRulesCard(preferenceRulesState, onManagePreferenceRules)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(Icons.Outlined.Info, null, Modifier.padding(top = 1.dp).size(16.dp), tint = colors.muted)
                Text(
                    if (models.isEmpty()) "暂无可用模型，请先在设置中添加模型。"
                    else "选择后自动保存；正文模型未单独指定时，将跟随任务模型。",
                    color = colors.muted, fontSize = 11.sp, lineHeight = 17.sp
                )
            }
        }

        HorizontalDivider(color = colors.line)
        AgentHistoryAction(
            label = "完成",
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            primary = true
        )
    }
}

@Composable
private fun AgentModelSettingCard(
    title: String,
    description: String,
    icon: ImageVector,
    currentModelId: Long,
    fallbackLabel: String,
    models: List<AiModel>,
    providerNames: Map<Long, String>,
    onSelect: (Long) -> Unit,
    followLabel: String? = null
) {
    val colors = agentHistoryPalette()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = uiBorderStroke(1.dp, colors.line)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.size(36.dp).background(colors.soft, RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, null, Modifier.size(20.dp), tint = colors.accent)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, color = colors.ink, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text(description, color = colors.muted, fontSize = 11.sp, lineHeight = 17.sp)
                }
            }
            AgentSettingsModelPicker(
                title = title,
                currentModelId = currentModelId,
                fallbackLabel = fallbackLabel,
                models = models,
                providerNames = providerNames,
                followLabel = followLabel,
                onSelect = onSelect
            )
        }
    }
}

@Composable
private fun AgentSettingsModelPicker(
    title: String,
    currentModelId: Long,
    fallbackLabel: String,
    models: List<AiModel>,
    providerNames: Map<Long, String>,
    followLabel: String?,
    onSelect: (Long) -> Unit
) {
    val colors = agentHistoryPalette()
    var expanded by remember { mutableStateOf(false) }
    val currentModel = models.firstOrNull { it.id == currentModelId }
    val currentLabel = currentModel?.let { it.alias.ifBlank { it.name } } ?: fallbackLabel
    val currentProvider = currentModel?.let { providerNames[it.providerId] }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val menuWidth = maxWidth
        Surface(
            onClick = { expanded = true },
            enabled = models.isNotEmpty() || followLabel != null,
            modifier = Modifier.fillMaxWidth().semantics {
                role = Role.Button
                contentDescription = "选择$title，当前：$currentLabel" +
                    (currentProvider?.takeIf { it.isNotBlank() }?.let { "，$it" } ?: "")
                stateDescription = if (expanded) "已展开" else "已收起"
            },
            shape = RoundedCornerShape(11.dp),
            color = colors.page,
            border = BorderStroke(1.dp, if (expanded) colors.accent else colors.line.decorativeBorder())
        ) {
            Row(
                Modifier.heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        currentLabel, color = colors.ink, fontSize = 13.sp, lineHeight = 19.sp,
                        fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    if (!currentProvider.isNullOrBlank()) {
                        Text(currentProvider, color = colors.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Icon(
                    if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    null, Modifier.size(20.dp), tint = colors.accent
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.width(menuWidth).heightIn(max = 320.dp),
            shape = RoundedCornerShape(12.dp),
            containerColor = overlayColor(colors.surface),
            tonalElevation = 0.dp,
            border = uiBorderStroke(1.dp, colors.line)
        ) {
            if (followLabel != null) {
                AgentSettingsModelMenuItem(
                    label = followLabel,
                    provider = null,
                    selected = currentModelId == 0L,
                    onClick = {
                        onSelect(0L)
                        expanded = false
                    }
                )
                if (models.isNotEmpty()) HorizontalDivider(color = colors.line)
            }
            models.forEach { model ->
                AgentSettingsModelMenuItem(
                    label = model.alias.ifBlank { model.name },
                    provider = providerNames[model.providerId],
                    selected = model.id == currentModelId,
                    onClick = {
                        onSelect(model.id)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun AgentSettingsModelMenuItem(label: String, provider: String?, selected: Boolean, onClick: () -> Unit) {
    val colors = agentHistoryPalette()
    DropdownMenuItem(
        modifier = Modifier.background(if (selected) colors.soft else colors.surface)
            .semantics { this.selected = selected },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    label, color = if (selected) colors.accent else colors.ink,
                    fontSize = 13.sp, lineHeight = 19.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                if (!provider.isNullOrBlank()) {
                    Text(provider, color = colors.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        trailingIcon = {
            if (selected) Icon(Icons.Filled.Check, null, Modifier.size(18.dp), tint = colors.accent)
            else Spacer(Modifier.size(18.dp))
        },
        onClick = onClick
    )
}
