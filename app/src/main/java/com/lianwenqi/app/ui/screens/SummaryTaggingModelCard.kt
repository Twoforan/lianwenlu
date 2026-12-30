package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import androidx.compose.foundation.BorderStroke
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.ui.components.CenteredDialog
import com.lianwenqi.app.ui.components.dialogContentTouchShield

/** 只回传标注模型设置；打开、关闭及选择均不发起标注，也不修改正文模型。 */
@Composable
internal fun SummaryTaggingModelCard(
    models: List<AiModel>,
    providers: List<Provider>,
    selectedModelId: Long,
    activeModelId: Long,
    palette: StyleSettingsPalette,
    onSelectModel: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val selectableModels = remember(models) { models.filter { it.id > 0L }.distinctBy { it.id } }
    val activeModel = selectableModels.firstOrNull { it.id == activeModelId }
    val selectedModel = selectableModels.firstOrNull { it.id == selectedModelId }
    val followsCurrent = selectedModelId == 0L
    val missingSelection = !followsCurrent && selectedModel == null
    val selectedProvider = providers.firstOrNull { it.id == selectedModel?.providerId }
    var choosing by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth().testTag("summary-tagging-model-card"),
        shape = RoundedCornerShape(12.dp),
        color = palette.card,
        border = uiBorderStroke(1.dp, palette.border),
        shadowElevation = surfaceElevation(2.dp)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    Icons.AutoMirrored.Filled.Label,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(palette.tile)
                        .padding(9.dp).size(20.dp)
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        "梗概标签标注模型", color = palette.title, fontSize = 14.sp,
                        lineHeight = 20.sp, fontWeight = FontWeight.SemiBold
                    )
                    Text("正文前独立标注使用的模型", color = palette.secondary, fontSize = 11.sp, lineHeight = 16.sp)
                }
            }
            Surface(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClickLabel = "选择梗概标签标注模型") { choosing = true }
                    .testTag("summary-tagging-model-selector"),
                shape = RoundedCornerShape(10.dp),
                color = palette.page,
                border = uiBorderStroke(1.dp, palette.border)
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            when {
                                followsCurrent -> "跟随当前写作模型"
                                missingSelection -> "所选模型已删除，请重新选择"
                                else -> selectedModel!!.displayName
                            },
                            modifier = Modifier.testTag("summary-tagging-model-value"),
                            color = if (missingSelection) palette.accent else palette.title,
                            fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            when {
                                followsCurrent && activeModel != null -> "当前：${activeModel.displayName}"
                                followsCurrent -> "尚未设置当前模型，请先到设置配置供应商和模型"
                                missingSelection -> "原选择已保留，不会自动改用当前写作模型"
                                else -> "${selectedProvider?.name ?: "未配置供应商"} · 仅用于梗概标签"
                            },
                            modifier = Modifier.testTag("summary-tagging-model-detail"),
                            color = palette.secondary, fontSize = 11.sp, lineHeight = 16.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(19.dp), tint = palette.secondary)
                }
            }
            Text(
                "独立标注请求交给所选模型，正文继续使用当前写作模型；已有有效标签直接复用。",
                color = palette.secondary, fontSize = 12.sp, lineHeight = 18.sp
            )
            Text(
                "标注仍是独立请求，两个模型共用额度池时仍按其规则计次。",
                color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp
            )
        }
    }
    if (choosing) {
        SummaryTaggingModelDialog(
            models = selectableModels,
            providers = providers,
            selectedModelId = selectedModelId,
            activeModel = activeModel,
            palette = palette,
            onDismiss = { choosing = false },
            onSelect = { modelId ->
                choosing = false
                onSelectModel(modelId)
            }
        )
    }
}

@Composable
private fun SummaryTaggingModelDialog(
    models: List<AiModel>,
    providers: List<Provider>,
    selectedModelId: Long,
    activeModel: AiModel?,
    palette: StyleSettingsPalette,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit
) {
    val groups = remember(models, providers) { chatModelGroups(models, providers) }
    CenteredDialog(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Surface(
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().heightIn(max = minOf(640.dp, maxHeight))
                .testTag("summary-tagging-model-dialog").dialogContentTouchShield(),
            shape = RoundedCornerShape(20.dp), color = overlayColor(palette.card),
            border = uiBorderStroke(1.dp, palette.border), shadowElevation = surfaceElevation(16.dp)
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, top = 8.dp, end = 6.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            "梗概标签标注模型", color = palette.title, fontSize = 16.sp,
                            lineHeight = 23.sp, fontWeight = FontWeight.SemiBold
                        )
                        Text("正文前独立标注使用的模型", color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, "关闭标注模型选择", Modifier.size(19.dp), tint = palette.secondary)
                    }
                }
                HorizontalDivider(color = palette.border)
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false).fillMaxWidth().selectableGroup()
                        .testTag("summary-tagging-model-options"),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item(key = "follow") {
                        SummaryTaggingModelOption(
                            title = "跟随当前写作模型",
                            subtitle = activeModel?.let { "当前：${it.displayName}" }
                                ?: "尚未设置当前模型，可先保留跟随选项",
                            selected = selectedModelId == 0L,
                            tag = "summary-tagging-follow",
                            palette = palette,
                            onClick = { onSelect(0L) }
                        )
                    }
                    if (models.isEmpty()) {
                        item(key = "empty") {
                            Column(Modifier.padding(horizontal = 10.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("暂无已配置模型", color = palette.title, fontSize = 13.sp, lineHeight = 19.sp)
                                Text(
                                    "请到设置添加供应商和文本模型，再回来选择。",
                                    color = palette.secondary, fontSize = 12.sp, lineHeight = 18.sp
                                )
                            }
                        }
                    }
                    groups.forEach { group ->
                        item(key = "provider-${group.providerId}") {
                            Text(
                                group.name,
                                modifier = Modifier.fillMaxWidth().padding(start = 10.dp, top = 12.dp, bottom = 3.dp)
                                    .testTag("summary-tagging-model-provider-${group.providerId}"),
                                color = palette.accent, fontSize = 12.sp, lineHeight = 18.sp,
                                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        items(group.models, key = { "model-${it.id}" }) { model ->
                            SummaryTaggingModelOption(
                                title = model.displayName,
                                subtitle = model.name + if (model.id == activeModel?.id) " · 正文当前使用" else "",
                                selected = selectedModelId == model.id,
                                tag = "summary-tagging-model-option-${model.id}",
                                palette = palette,
                                onClick = { onSelect(model.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryTaggingModelOption(
    title: String,
    subtitle: String,
    selected: Boolean,
    tag: String,
    palette: StyleSettingsPalette,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        modifier = Modifier.fillMaxWidth().clip(shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick).testTag(tag),
        shape = shape,
        color = if (selected) palette.tile else palette.page,
        border = BorderStroke(1.dp, if (selected) palette.accent.copy(alpha = 0.45f) else palette.border.decorativeBorder())
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 10.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RadioButton(
                selected = selected, onClick = null,
                colors = RadioButtonDefaults.colors(selectedColor = palette.accent, unselectedColor = palette.secondary)
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    title, color = palette.title, fontSize = 13.sp, lineHeight = 19.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle, color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
