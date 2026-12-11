package com.lianwenqi.app.creativepersona.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.creativepersona.data.CreativePersonaProfile
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider

@Composable
internal fun PersonaStartDialog(
    profile: CreativePersonaProfile, models: List<AiModel>, providers: List<Provider>,
    reanalyze: Boolean, busy: Boolean, onDismiss: () -> Unit, onStart: (Long, Long) -> Unit
) {
    var sceneModelId by rememberSaveable(profile.id, reanalyze) { mutableStateOf(profile.sceneAnalysisModelId ?: 0L) }
    var workModelId by rememberSaveable(profile.id, reanalyze) { mutableStateOf(profile.analysisModelId ?: 0L) }
    val valid = models.any { it.id == sceneModelId } && models.any { it.id == workModelId }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (reanalyze) "重新分析作品" else "生成创作人格") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("《${profile.workTitle}》 · ${profile.wordCount} 字")
                Text("将作品内容与整理后的素材发送给所选模型供应商，生成可用于小说创作的人格正文，并消耗模型额度。")
                Text("场景模型阅读原文并整理素材；综合模型整理章节并提炼人格。两者可以选择同一模型。")
                PersonaModelSelector("场景素材模型", "scene", sceneModelId, models, providers, !busy) { sceneModelId = it }
                PersonaModelSelector("综合与人格模型", "work", workModelId, models, providers, !busy) { workModelId = it }
                if (models.isEmpty()) Text("尚未配置模型。请先到设置 → 模型与供应商添加模型。")
                if (reanalyze) Text("新正文生成成功后替换当前版本，包括人工修订；原有内容会保留在历史中。")
                else if (profile.status in setOf("PAUSED", "FAILED", "CANCELLED")) Text("将继续处理未完成的作品素材。更换模型或处理方式更新时，部分步骤需要重新调用模型。")
            }
        },
        confirmButton = {
            TextButton({ onStart(sceneModelId, workModelId) }, enabled = !busy && valid, modifier = Modifier.testTag("persona-confirm-start")) { Text("确认并开始") }
        },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text("取消") } }
    )
}

@Composable
internal fun PersonaModelSelector(label: String, tag: String, selectedId: Long, models: List<AiModel>, providers: List<Provider>, enabled: Boolean, onSelect: (Long) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val selected = models.firstOrNull { it.id == selectedId }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, fontWeight = FontWeight.Medium)
        Box {
            OutlinedButton({ expanded = true }, enabled = enabled && models.isNotEmpty(), modifier = Modifier.fillMaxWidth().testTag("persona-model-$tag")) {
                Text(selected?.let { model -> "${model.displayName} · ${providers.firstOrNull { it.id == model.providerId }?.name ?: "供应商"}" }
                    ?: if (selectedId > 0L) "原模型已不可用，请重新选择" else "选择已配置模型")
            }
            DropdownMenu(expanded && enabled, { expanded = false }) {
                models.forEach { model ->
                    DropdownMenuItem(
                        text = { Text("${model.displayName} · ${providers.firstOrNull { it.id == model.providerId }?.name ?: "供应商"}") },
                        onClick = { onSelect(model.id); expanded = false },
                        modifier = Modifier.testTag("persona-model-$tag-${model.id}")
                    )
                }
            }
        }
    }
}
