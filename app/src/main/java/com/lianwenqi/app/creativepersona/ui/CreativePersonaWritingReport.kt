package com.lianwenqi.app.creativepersona.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.creativepersona.data.CreativePersonaDetails
import com.lianwenqi.app.creativepersona.data.CreativePersonaProfile
import com.lianwenqi.app.creativepersona.service.CreativePersonaWritingPersona
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider

/** Metadata stays outside text so copying can never include review details or source identities. */
internal data class PersonaWritingPresentation(
    val text: String = "",
    val edited: Boolean = false
) {
    val hasText: Boolean get() = text.isNotBlank()
}

internal fun personaWritingPresentation(details: CreativePersonaDetails): PersonaWritingPresentation {
    val analysis = details.analysis ?: return PersonaWritingPresentation()
    val value = CreativePersonaWritingPersona.read(analysis.rawResultJson) ?: return PersonaWritingPresentation()
    return PersonaWritingPresentation(
        text = CreativePersonaWritingPersona.text(value),
        edited = value.editedText != null
    )
}

internal data class PersonaWritingEditSnapshot(val text: String, val expectedRaw: String)

@Composable
internal fun PersonaWritingPersonaCard(
    details: CreativePersonaDetails,
    busy: Boolean,
    hasLegacyHistory: Boolean,
    onStart: (Boolean) -> Unit,
    onCompose: () -> Unit,
    onEdit: (String, String) -> Unit,
    onRestore: (String) -> Unit,
    onCopy: ((String) -> Unit)? = null
) {
    val profile = details.profile ?: return
    val analysis = details.analysis
    val writing = remember(analysis) { personaWritingPresentation(details) }
    val clipboard = LocalClipboardManager.current
    val canChange = !busy && !personaIsRunning(profile.status)
    val hasUnfinishedAnalysis = profile.status != "COMPLETED" && !personaIsWritingTask(profile.analysisStage)
    val canCompose = canChange && !hasUnfinishedAnalysis
    var copiedText by remember { mutableStateOf<String?>(null) }
    var restoreRaw by remember { mutableStateOf<String?>(null) }
    PersonaCard(modifier = Modifier.testTag("persona-writing-report")) {
        Text("创作人格", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
        if (analysis != null && hasUnfinishedAnalysis) Text(
            "请先继续或完成当前作品分析，再提炼人格。",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.testTag("persona-compose-blocked")
        )
        if (writing.hasText) {
            if (writing.edited) Text("已人工修订 · 可恢复 AI 原稿", style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("persona-writing-edited"))
            Button(
                onClick = {
                    if (onCopy != null) onCopy(writing.text) else clipboard.setText(AnnotatedString(writing.text))
                    copiedText = writing.text
                },
                modifier = Modifier.fillMaxWidth().testTag("persona-copy-writing")
            ) { Text(if (copiedText == writing.text) "已复制全文" else "复制全文") }
            OutlinedButton(
                onClick = { onEdit(writing.text, requireNotNull(analysis).rawResultJson) },
                enabled = canChange,
                modifier = Modifier.fillMaxWidth().testTag("persona-edit-writing")
            ) { Text("编辑人格正文") }
            if (writing.edited) TextButton(
                onClick = { restoreRaw = requireNotNull(analysis).rawResultJson },
                enabled = canChange,
                modifier = Modifier.testTag("persona-restore-writing")
            ) { Text("恢复 AI 原稿") }
            OutlinedButton(onCompose, enabled = canCompose, modifier = Modifier.fillMaxWidth().testTag("persona-compose-writing")) { Text("重新提炼") }
            SelectionContainer {
                Text(writing.text, modifier = Modifier.testTag("persona-writing-text"), style = MaterialTheme.typography.bodyLarge)
            }
        } else if (analysis != null) {
            Text("已有作品分析，尚未生成人格正文。可将现有分析提炼为供模型创作小说、安排人物和情节的设定。")
            Button(onCompose, enabled = canCompose, modifier = Modifier.fillMaxWidth().testTag("persona-compose-writing")) { Text("从现有分析提炼") }
        } else {
            Text(if (hasLegacyHistory) "旧版报告已归档" else "尚未生成创作人格")
            Text(if (hasLegacyHistory) "旧版内容可在“历史”中查阅。选择模型阅读作品后，生成人格正文。" else "先选择模型阅读作品，再生成可直接用于小说创作的人格设定。章节与场景可在“作品”中查看。")
            if (profile.status in setOf("CREATED", "COMPLETED")) Button(
                onClick = { onStart(profile.status == "COMPLETED") },
                enabled = canChange && details.scenes.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().testTag("persona-start")
            ) { Text(if (profile.status == "COMPLETED") "重新分析作品" else "选择模型并分析作品") }
        }
    }
    restoreRaw?.let { expectedRaw ->
        PersonaConfirmation(
            "恢复 AI 人格原稿", "将用保留的 AI 原稿替换当前人工修订正文。", "恢复原稿", busy,
            onDismiss = { restoreRaw = null },
            onConfirm = { onRestore(expectedRaw); restoreRaw = null }
        )
    }
}

@Composable
internal fun PersonaWritingEditor(text: String, busy: Boolean, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var edited by rememberSaveable(text) { mutableStateOf(text) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("编辑创作人格") },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("保存后以此正文展示和复制，保留 AI 原稿供恢复。")
                OutlinedTextField(
                    value = edited, onValueChange = { edited = it }, enabled = !busy,
                    label = { Text("人格正文") }, minLines = 12, maxLines = 22,
                    modifier = Modifier.fillMaxWidth().testTag("persona-writing-editor")
                )
            }
        },
        confirmButton = {
            TextButton({ onSave(edited) }, enabled = !busy && edited.isNotBlank(), modifier = Modifier.testTag("persona-save-writing")) { Text("保存修订") }
        },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text("取消") } }
    )
}

@Composable
internal fun PersonaComposeDialog(
    profile: CreativePersonaProfile,
    models: List<AiModel>,
    providers: List<Provider>,
    hasPersona: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onCompose: (Long) -> Unit
) {
    var modelId by rememberSaveable(profile.id) { mutableStateOf(profile.analysisModelId ?: 0L) }
    val valid = models.any { it.id == modelId }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (hasPersona) "重新提炼创作人格" else "从现有分析提炼") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("《${profile.workTitle}》")
                Text("将已保存的作品素材或旧报告发送给所选模型供应商，生成人格正文，并消耗模型额度。此次不重新逐场景阅读作品。")
                PersonaModelSelector("人格提炼模型", "compose", modelId, models, providers, !busy) { modelId = it }
                if (models.isEmpty()) Text("尚未配置模型。请先到设置 → 模型与供应商添加模型。")
                if (hasPersona) Text("新正文生成成功后会替换当前版本，包括人工修订；生成期间仍可查看和复制现有正文。")
            }
        },
        confirmButton = {
            TextButton({ onCompose(modelId) }, enabled = !busy && valid, modifier = Modifier.testTag("persona-confirm-compose")) { Text("确认并提炼") }
        },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text("取消") } }
    )
}
