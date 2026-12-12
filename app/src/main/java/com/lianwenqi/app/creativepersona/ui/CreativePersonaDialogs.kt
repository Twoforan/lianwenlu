package com.lianwenqi.app.creativepersona.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.creativepersona.data.CreativePersonaProfile
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.ui.screens.rememberStyleSettingsPalette

@Composable
internal fun PersonaStartDialog(
    profile: CreativePersonaProfile, models: List<AiModel>, providers: List<Provider>,
    reanalyze: Boolean, busy: Boolean, onDismiss: () -> Unit, onStart: (Long, Long) -> Unit
) {
    val palette = rememberStyleSettingsPalette()
    var sceneModelId by rememberSaveable(profile.id, reanalyze) { mutableStateOf(profile.sceneAnalysisModelId ?: 0L) }
    var workModelId by rememberSaveable(profile.id, reanalyze) { mutableStateOf(profile.analysisModelId ?: 0L) }
    val valid = models.any { it.id == sceneModelId } && models.any { it.id == workModelId }
    PersonaDialog(
        title = if (reanalyze) "重新分析作品" else "生成创作人格",
        subtitle = "《${profile.workTitle}》 · ${personaNumber(profile.wordCount)} 字",
        onDismiss = onDismiss, busy = busy, confirmText = "确认并开始",
        confirmEnabled = valid, confirmTag = "persona-confirm-start",
        onConfirm = { onStart(sceneModelId, workModelId) }
    ) {
        PersonaSectionHeading("选择分析模型", "场景模型阅读原文并整理素材，综合模型整理章节并提炼人格。两者可以选择同一模型。")
        PersonaModelSelector("场景素材模型", "scene", sceneModelId, models, providers, !busy) { sceneModelId = it }
        PersonaModelSelector("综合与人格模型", "work", workModelId, models, providers, !busy) { workModelId = it }
        if (models.isEmpty()) PersonaNotice("尚未配置模型。请先到设置 → 模型与供应商添加模型。")
        Text(
            "将作品内容与整理后的素材发送给所选模型供应商，生成可用于小说创作的人格正文，并消耗模型额度。",
            color = palette.secondary, fontSize = 12.sp, lineHeight = 20.sp
        )
        if (reanalyze) PersonaNotice("新正文生成成功后替换当前版本，包括人工修订；原有内容会保留在历史中。")
        else if (profile.status in setOf("PAUSED", "FAILED", "CANCELLED")) PersonaNotice(
            "将继续处理未完成的作品素材。更换模型或处理方式更新时，部分步骤需要重新调用模型。"
        )
    }
}

@Composable
internal fun PersonaModelSelector(
    label: String, tag: String, selectedId: Long, models: List<AiModel>, providers: List<Provider>,
    enabled: Boolean, onSelect: (Long) -> Unit
) {
    val palette = rememberStyleSettingsPalette()
    var expanded by rememberSaveable(tag) { mutableStateOf(false) }
    val selectedModel = models.firstOrNull { it.id == selectedId }
    val canSelect = enabled && models.isNotEmpty()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(label, color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val menuWidth = maxWidth
            OutlinedButton(
                onClick = { expanded = true }, enabled = canSelect,
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).testTag("persona-model-$tag"),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, if (expanded && canSelect) palette.accent else palette.border),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = palette.page, contentColor = palette.title,
                    disabledContainerColor = palette.page, disabledContentColor = palette.secondary
                )
            ) {
                Icon(Icons.Default.AutoAwesome, null, Modifier.padding(end = 10.dp).size(18.dp),
                    tint = if (canSelect) palette.accent else palette.secondary)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        selectedModel?.displayName ?: if (selectedId > 0L) "原模型已不可用，请重新选择" else "选择已配置模型",
                        color = if (selectedModel != null) palette.title else palette.secondary,
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium
                    )
                    if (selectedModel != null) Text(
                        providers.firstOrNull { it.id == selectedModel.providerId }?.name ?: "供应商",
                        color = palette.secondary, fontSize = 11.sp, lineHeight = 16.sp
                    )
                }
                Icon(Icons.Default.ExpandMore, null, Modifier.padding(start = 8.dp).size(20.dp), tint = palette.secondary)
            }
            DropdownMenu(
                expanded = expanded && canSelect, onDismissRequest = { expanded = false },
                modifier = Modifier.width(menuWidth).heightIn(max = 360.dp),
                shape = RoundedCornerShape(10.dp), containerColor = palette.card,
                border = BorderStroke(1.dp, palette.border), tonalElevation = 0.dp, shadowElevation = 8.dp
            ) {
                models.forEach { model ->
                    val active = model.id == selectedId
                    DropdownMenuItem(
                        text = {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(model.displayName, color = if (active) palette.accent else palette.title,
                                        fontSize = 13.sp, lineHeight = 20.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium)
                                    Text(providers.firstOrNull { it.id == model.providerId }?.name ?: "供应商",
                                        color = palette.secondary, fontSize = 11.sp, lineHeight = 17.sp)
                                }
                                if (active) Icon(Icons.Default.Check, "已选择", Modifier.size(18.dp), tint = palette.accent)
                            }
                        },
                        onClick = { onSelect(model.id); expanded = false },
                        colors = MenuDefaults.itemColors(textColor = palette.title),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                            .background(if (active) palette.selectedTab else Color.Transparent)
                            .semantics { selected = active }.testTag("persona-model-$tag-${model.id}")
                    )
                }
            }
        }
    }
}
