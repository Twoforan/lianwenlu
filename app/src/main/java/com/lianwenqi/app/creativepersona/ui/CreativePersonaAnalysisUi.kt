package com.lianwenqi.app.creativepersona.ui

import com.lianwenqi.app.ui.theme.overlayColor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.creativepersona.data.CreativePersonaDetails
import com.lianwenqi.app.creativepersona.service.*
import com.lianwenqi.app.ui.screens.rememberStyleSettingsPalette

internal fun personaAnalysisDocument(details: CreativePersonaDetails): PersonaAnalysisDocument? {
    val analysis = details.analysis ?: return null
    return PersonaDocuments.read(analysis.rawResultJson) ?: PersonaAnalysisDocument(
        originalReport = analysis.profileSummary,
        insights = PersonaDocuments.parse(analysis.profileSummary), coverage = PersonaCoverage.from(details.scenes))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PersonaAnalysisOverview(
    details: CreativePersonaDetails, busy: Boolean,
    onReport: () -> Unit, onAdd: (String) -> Unit, onRebuild: () -> Unit = {}
) {
    val analysis = details.analysis
    val document = remember(analysis, details.scenes) { personaAnalysisDocument(details) }
    val palette = rememberStyleSettingsPalette()
    val clipboard = LocalClipboardManager.current
    PersonaCard(Modifier.testTag("persona-analysis-overview")) {
        PersonaSectionHeading("人格画像", "只讨论虚构作品所呈现的创作人格，保留矛盾、反例与未确认的假设。")
        if (document == null) {
            Text("尚无分析报告。在总览开始分析后，可在这里阅读并修订画像。", color = palette.secondary, lineHeight = 24.sp)
        } else {
            Text("共 ${document.insights.size} 条观点  ·  已采纳 ${document.enabledInsights.size} 条", color = palette.secondary, fontSize = 13.sp, modifier = Modifier.testTag("persona-analysis-summary"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                PersonaTextAction("查看完整报告", onReport, Modifier.testTag("persona-view-analysis"))
                PersonaTextAction("复制报告", { clipboard.setText(AnnotatedString(document.report)) }, icon = Icons.Outlined.ContentCopy)
                PersonaTextAction("补写观点", { onAdd("CORE") }, enabled = !busy)
                PersonaTextAction("从已有素材重新分析画像", onRebuild, Modifier.testTag("persona-rebuild-analysis"), enabled = !busy && !personaIsRunning(details.profile?.status.orEmpty()))
            }
            if (document.editedReport != null) Text("完整报告已人工修订 · 历史保留原版本", color = palette.accent, fontSize = 12.sp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PersonaInsightCard(
    insight: PersonaInsight, raw: String, busy: Boolean,
    onEdit: (PersonaTextEditSnapshot) -> Unit,
    onToggle: (String, String, Boolean?, Boolean?) -> Unit,
    onRestore: (String, String) -> Unit
) {
    var expanded by rememberSaveable(insight.id) { mutableStateOf(false) }
    var restoring by remember { mutableStateOf<String?>(null) }
    val palette = rememberStyleSettingsPalette()
    PersonaCard(Modifier.testTag("persona-insight-${insight.id}")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(insight.title, color = palette.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("${if (insight.hypothesis) "探索性推测" else "文本观察"} · ${if (insight.removed) "已移除" else if (insight.enabled) "已采纳" else "未采纳"}" +
                    if (insight.editedText != null) " · 人工修订" else "", color = palette.secondary, fontSize = 12.sp, lineHeight = 20.sp)
            }
            IconButton(onClick = { expanded = !expanded }, modifier = Modifier.testTag("persona-insight-expand-${insight.id}")) {
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, if (expanded) "收起观点" else "展开观点", tint = palette.accent)
            }
        }
        if (!expanded) Text(insight.text, color = palette.secondary, fontSize = 14.sp, lineHeight = 23.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (expanded) {
            SelectionContainer { Text(insight.text, color = palette.title, fontSize = 15.sp, lineHeight = 26.sp) }
            if (insight.hypothesis) PersonaNotice("这是可修订的文学假设。依据不足的推测默认不参与提炼，可由你决定采纳。")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (insight.removed) {
                    PersonaTextAction("撤销移除", { onToggle(insight.id, raw, null, false) }, Modifier.testTag("persona-insight-undo-${insight.id}"), enabled = !busy)
                } else {
                    PersonaTextAction("编辑", { onEdit(PersonaTextEditSnapshot(PersonaEditKind.INSIGHT, insight.text, raw, insightId = insight.id, title = insight.title)) },
                        Modifier.testTag("persona-insight-edit-${insight.id}"), enabled = !busy)
                    PersonaTextAction(if (insight.enabled) "停用" else "启用", { onToggle(insight.id, raw, !insight.enabled, null) },
                        Modifier.testTag("persona-insight-toggle-${insight.id}"), enabled = !busy)
                    PersonaTextAction("移除", { onToggle(insight.id, raw, null, true) },
                        Modifier.testTag("persona-insight-remove-${insight.id}"), enabled = !busy, destructive = true)
                    if (insight.editedText != null && insight.originalText.isNotBlank()) PersonaTextAction("恢复 AI 观点", { restoring = raw }, enabled = !busy)
                }
            }
        }
    }
    restoring?.let { expected -> PersonaConfirmation("恢复 AI 观点", "将恢复这条观点的 AI 原文及默认采纳状态，并使最终创作人格待更新。", "恢复观点", busy,
        { restoring = null }, { onRestore(insight.id, expected); restoring = null }) }
}

@Composable
internal fun PersonaReportReader(text: String, onDismiss: () -> Unit, onEdit: () -> Unit) {
    val palette = rememberStyleSettingsPalette()
    var page by rememberSaveable { mutableIntStateOf(0) }
    val scroll = rememberScrollState()
    LaunchedEffect(page) { scroll.scrollTo(0) }
    PersonaReaderDialog("完整分析报告", "保留自然段与原有排版", onDismiss) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(16.dp)) {
            SelectionContainer { Text(personaHistoryWindow(text, page), color = palette.title, fontSize = 16.sp, lineHeight = 28.sp, modifier = Modifier.testTag("persona-analysis-report")) }
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            PersonaTextAction("上一页", { page-- }, enabled = page > 0)
            Text("${page + 1}/${personaHistoryPageCount(text)}", color = palette.secondary)
            PersonaTextAction("下一页", { page++ }, enabled = page + 1 < personaHistoryPageCount(text))
            PersonaTextAction("编辑", onEdit)
        }
    }
}

/** Full-screen editing reuses the persona fields/actions and keeps the draft in the owning VM. */
@Composable
internal fun PersonaLongTextEditor(
    title: String, label: String, original: String, draft: String, onChange: (String) -> Unit,
    busy: Boolean, onDismiss: () -> Unit, onSave: () -> Unit,
    editorTag: String = "persona-text-editor", saveTag: String = "persona-save-text",
    saveEnabled: Boolean = draft.isNotBlank(), subtitle: String = "保留原版本，保存时检查并发修订。",
    beforeText: @Composable ColumnScope.() -> Unit = {}
) {
    val palette = rememberStyleSettingsPalette()
    var discard by rememberSaveable { mutableStateOf(false) }
    val requestDismiss = { if (!busy) { if (draft != original) discard = true else onDismiss() } }
    Dialog(onDismissRequest = requestDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BackHandler { requestDismiss() }
        Surface(Modifier.fillMaxSize(), color = overlayColor(palette.page)) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = palette.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 2)
                    IconButton(requestDismiss, enabled = !busy, modifier = Modifier.testTag("persona-dialog-close")) { Icon(Icons.Default.Close, "关闭编辑", tint = palette.secondary) }
                }
                Text(subtitle, color = palette.secondary, fontSize = 12.sp, lineHeight = 19.sp, modifier = Modifier.padding(horizontal = 16.dp))
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), content = beforeText)
                PersonaTextField(draft, onChange, label, Modifier.weight(1f).padding(16.dp).testTag(editorTag), enabled = !busy,
                    singleLine = false, minLines = 1, maxLines = Int.MAX_VALUE)
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PersonaActionButton("取消", requestDismiss, Modifier.weight(1f), enabled = !busy, secondary = true)
                    PersonaActionButton(if (busy) "保存中…" else "保存修订", onSave, Modifier.weight(1f).testTag(saveTag), enabled = !busy && saveEnabled)
                }
            }
        }
    }
    if (discard) PersonaConfirmation("放弃未保存的修改", "关闭后，本次未保存的正文修改将丢失。", "放弃修改", busy,
        { discard = false }, { discard = false; onDismiss() })
}

@Composable
internal fun PersonaInputPreviewDialog(preview: PersonaAnalysisInputPreview, onDismiss: () -> Unit) {
    val palette = rememberStyleSettingsPalette()
    var page by rememberSaveable(preview.sceneId) { mutableIntStateOf(0) }
    PersonaDialog("实际外发输入预览", onDismiss, subtitle = "场景 ${preview.sceneId} · ${if (preview.mode == PersonaAnalysisInputMode.CONFIRMED_SUMMARY) "仅已确认摘要" else "自动抽象"}", dismissText = "关闭") {
        PersonaNotice(if (preview.waitingForSummary) "此场景缺少可用内容，会等待补充或跳过。" else "已省略 ${preview.omittedParagraphs} 个需处理段落。原文仍保留在本机；此处仅为本场景实际输入。")
        SelectionContainer { Text(personaHistoryWindow(preview.text, page).ifBlank { "当前没有可发送内容。" }, color = palette.title, fontSize = 15.sp, lineHeight = 26.sp, modifier = Modifier.testTag("persona-input-preview-text")) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            PersonaTextAction("上一页", { page-- }, enabled = page > 0)
            PersonaTextAction("下一页", { page++ }, enabled = page + 1 < personaHistoryPageCount(preview.text))
        }
    }
}
