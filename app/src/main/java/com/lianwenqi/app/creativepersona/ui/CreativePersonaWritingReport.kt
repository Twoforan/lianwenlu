package com.lianwenqi.app.creativepersona.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.creativepersona.data.CreativePersonaDetails
import com.lianwenqi.app.creativepersona.data.CreativePersonaProfile
import com.lianwenqi.app.creativepersona.service.CreativePersonaWritingPersona
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.ui.screens.rememberStyleSettingsPalette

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PersonaWritingPersonaCard(
    details: CreativePersonaDetails,
    busy: Boolean,
    hasLegacyHistory: Boolean,
    onCompose: () -> Unit,
    onEdit: (String, String) -> Unit,
    onRestore: (String) -> Unit,
    onCopy: ((String) -> Unit)? = null
) {
    val profile = details.profile ?: return
    val analysis = details.analysis
    val writing = remember(analysis) { personaWritingPresentation(details) }
    val palette = rememberStyleSettingsPalette()
    val clipboard = LocalClipboardManager.current
    val running = personaIsRunning(profile.status)
    val canChange = !busy && !running
    val hasUnfinishedAnalysis = profile.status != "COMPLETED" && !personaIsWritingTask(profile.analysisStage) &&
        details.analysis == null && details.scenes.none { it.summary.isNotBlank() }
    val canCompose = canChange && !hasUnfinishedAnalysis
    var copiedText by remember { mutableStateOf<String?>(null) }
    var restoreRaw by remember(profile.id) { mutableStateOf<String?>(null) }
    PersonaCard(modifier = Modifier.testTag("persona-writing-report")) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            PersonaIconTile(Icons.Default.AutoAwesome)
            PersonaSectionHeading("最终创作人格", if (writing.hasText) "${writing.text.length} 字符" else null, Modifier.weight(1f))
        }
        if (analysis != null && hasUnfinishedAnalysis) PersonaNotice(
            "请先继续或完成当前作品分析，再提炼人格。", modifier = Modifier.testTag("persona-compose-blocked")
        )
        if (writing.hasText) {
            if (writing.edited) Text(
                "已人工修订 · 可恢复 AI 原稿", color = palette.accent, fontSize = 12.sp, lineHeight = 19.sp,
                modifier = Modifier.testTag("persona-writing-edited")
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PersonaActionButton(
                    text = if (copiedText == writing.text) "已复制全文" else "复制全文",
                    onClick = {
                        if (onCopy != null) onCopy(writing.text) else clipboard.setText(AnnotatedString(writing.text))
                        copiedText = writing.text
                    },
                    icon = Icons.Outlined.ContentCopy,
                    modifier = Modifier.weight(1f).testTag("persona-copy-writing")
                )
                PersonaActionButton(
                    text = "编辑人格正文", onClick = { onEdit(writing.text, requireNotNull(analysis).rawResultJson) },
                    enabled = canChange, secondary = true, icon = Icons.Outlined.Edit,
                    modifier = Modifier.weight(1f).testTag("persona-edit-writing")
                )
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                PersonaTextAction("重新提炼", onCompose, enabled = canCompose, icon = Icons.Default.AutoAwesome,
                    modifier = Modifier.testTag("persona-compose-writing"))
                if (writing.edited) PersonaTextAction(
                    "恢复 AI 原稿", { restoreRaw = requireNotNull(analysis).rawResultJson }, enabled = canChange,
                    icon = Icons.Outlined.RestartAlt, modifier = Modifier.testTag("persona-restore-writing")
                )
            }
            if (running) PersonaNotice("正在生成新版本，仍可查看和复制现有正文；任务结束后可编辑或恢复原稿。")
            HorizontalDivider(color = palette.border)
            SelectionContainer {
                Text(writing.text, color = palette.title, modifier = Modifier.testTag("persona-writing-text"),
                    style = MaterialTheme.typography.bodyLarge, lineHeight = 28.sp)
            }
        } else {
            val generating = running || busy
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PersonaIconTile(when {
                    generating -> Icons.Outlined.HourglassEmpty
                    hasLegacyHistory -> Icons.Outlined.History
                    else -> Icons.Outlined.Description
                })
                Text(
                    when {
                        generating -> "正在生成创作人格"
                        analysis != null -> "作品分析已就绪"
                        hasLegacyHistory -> "旧版报告已归档"
                        else -> "尚未生成创作人格"
                    }, color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center
                )
                Text(
                    when {
                        generating -> "作品处理完成后，人格正文会显示在这里。可在进度卡中查看当前阶段。"
                        analysis != null -> "已有作品分析，尚未生成人格正文。可将现有分析提炼为供模型创作小说、安排人物和情节的设定。"
                        hasLegacyHistory -> "旧版内容可在“历史”中查阅。重新分析作品后，生成人格正文。"
                        else -> "分析完成后，这里会显示可跨作品使用的创作人格。"
                    }, color = palette.secondary, fontSize = 13.sp, lineHeight = 22.sp, textAlign = TextAlign.Center
                )
            }
            if (analysis != null) PersonaActionButton(
                "从现有分析提炼", onCompose, enabled = canCompose, icon = Icons.Default.AutoAwesome,
                modifier = Modifier.fillMaxWidth().testTag("persona-compose-writing")
            )
        }
    }
    restoreRaw?.let { expectedRaw ->
        PersonaConfirmation(
            "恢复 AI 人格原稿", "将用保留的 AI 原稿替换当前人工正文，并确认其按当前画像生效。若已停用观点，旧 AI 原稿可能仍含相关倾向，恢复前请检查正文；此更改影响绑定模型后续请求。", "恢复原稿", busy || running,
            onDismiss = { restoreRaw = null },
            onConfirm = { onRestore(expectedRaw); restoreRaw = null }
        )
    }
}

@Composable
internal fun PersonaWritingEditor(text: String, busy: Boolean, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var draft by remember(text) { mutableStateOf(text) }
    PersonaWritingEditor(text, draft, { draft = it }, busy, onDismiss, onSave)
}

/** The screen keeps the unrestricted draft and report snapshot in its ViewModel across rotation. */
@Composable
internal fun PersonaWritingEditor(
    text: String, draft: String, onDraftChange: (String) -> Unit, busy: Boolean,
    onDismiss: () -> Unit, onSave: (String) -> Unit
) {
    PersonaLongTextEditor(
        title = "编辑创作人格", label = "人格正文", original = text, draft = draft, onChange = onDraftChange,
        busy = busy, onDismiss = onDismiss, onSave = { onSave(draft) }, editorTag = "persona-writing-editor", saveTag = "persona-save-writing",
        subtitle = "人工修订 · 保留 AI 原稿供恢复；保存后按当前画像确认正文生效。"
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
    val palette = rememberStyleSettingsPalette()
    val modelId = profile.analysisModelId ?: 0L
    val valid = models.any { it.id == modelId }
    PersonaDialog(
        title = if (hasPersona) "重新提炼创作人格" else "从现有分析提炼",
        subtitle = "《${profile.workTitle}》", onDismiss = onDismiss, busy = busy,
        confirmText = "确认并提炼", confirmEnabled = valid, confirmTag = "persona-confirm-compose",
        onConfirm = { onCompose(modelId) }
    ) {
        PersonaSectionHeading("只更新最终创作人格", "仅从已采纳的观点提炼，不重新发送作品原文、不重新分析画像。")
        PersonaSectionHeading("综合模型", models.find { it.id == modelId }?.displayName ?: "请返回创作人格首页配置分析模型。")
        if (models.isEmpty()) PersonaNotice("尚未配置模型。请先到设置 → 模型与供应商添加模型。")
        Text("本次请求会发送已采纳的观点或旧版报告，并消耗模型额度。",
            color = palette.secondary, fontSize = 12.sp, lineHeight = 20.sp)
        if (hasPersona) PersonaNotice("将生成新版人格候选。当前人工修订会保留；若存在修订冲突，新稿需你对比后明确采用，不会覆写人工稿。")
    }
}
