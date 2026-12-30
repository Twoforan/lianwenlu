package com.lianwenqi.app.creativepersona.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.creativepersona.data.*
import com.lianwenqi.app.creativepersona.service.*
import com.lianwenqi.app.data.PersonaPreferences
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.ui.appViewModel
import com.lianwenqi.app.ui.screens.rememberStyleSettingsPalette

@Composable
fun CreativePersonaDetailScreen(profileId: Long, onBack: () -> Unit, onOpenProfile: (Long) -> Unit = {}) {
    val vm = appViewModel(key = "creative-persona-$profileId") { container ->
        CreativePersonaViewModel(container.creativePersonaRepository, container.personaCommands(), container.configRepository, container.context, profileId, container.prefs)
    }
    val details by vm.details.collectAsState()
    val readError by vm.detailsReadError.collectAsState()
    val busy by vm.busy.collectAsState()
    val error by vm.error.collectAsState()
    val models by vm.models.collectAsState()
    val providers by vm.providers.collectAsState()
    val profiles by vm.profiles.collectAsState()
    val preferences by vm.preferences.collectAsState()
    val history by vm.history.collectAsState()
    val historyEntries by vm.historyEntries.collectAsState()
    val editingWriting by vm.writingEdit.collectAsState()
    val writingDraft by vm.writingDraft.collectAsState()
    val textEdit by vm.textEdit.collectAsState()
    val textDraft by vm.textDraft.collectAsState()
    val inputSettings by vm.inputSettings.collectAsState()
    val inputPreview by vm.inputPreview.collectAsState()
    var startMode by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var showCancel by rememberSaveable { mutableStateOf(false) }
    var showCompose by rememberSaveable { mutableStateOf(false) }
    var showRebuild by rememberSaveable { mutableStateOf(false) }
    var showBindings by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showRetry by rememberSaveable { mutableStateOf(false) }
    var historyRestore by remember { mutableStateOf<Pair<Long, String>?>(null) }
    val profile = details?.profile
    val palette = rememberStyleSettingsPalette()
    val configured = profile?.copy(sceneAnalysisModelId = preferences.sceneModelId, analysisModelId = preferences.workModelId)
    if (showSettings) PersonaGlobalSettingsScreen(vm, { showSettings = false }, onOpenProfile)
    else Scaffold(containerColor = palette.page, topBar = { PersonaHeader(profile?.name ?: "创作人格档案", onBack) }) { padding ->
        when {
            readError != null && details == null -> Column(Modifier.padding(padding).padding(16.dp)) {
                PersonaCard { PersonaSectionHeading("档案暂时无法读取", readError); PersonaActionButton("重新读取", vm::retryRead, Modifier.fillMaxWidth(), secondary = true) }
            }
            details == null -> PersonaLoading("正在读取档案…", Modifier.padding(padding))
            profile == null -> Column(Modifier.padding(padding).padding(16.dp)) {
                PersonaEmptyState("档案不存在", "此档案可能已被删除，请返回创作人格列表。")
                PersonaTextAction("返回档案列表", onBack, Modifier.fillMaxWidth())
            }
            else -> Column(Modifier.padding(padding)) {
                if (readError != null) { PersonaNotice("档案更新失败，当前显示上次读取的内容。", Modifier.padding(horizontal = 16.dp), error = true); PersonaTextAction("重新读取", vm::retryRead) }
                CreativePersonaDetailContent(
                    details = requireNotNull(details), busy = busy,
                    onStart = { if (personaIsWritingTask(profile.analysisStage) && !it) showCompose = true else startMode = it },
                    onPause = { vm.pause(profileId) }, onResume = { vm.resume(profileId) }, onCancel = { showCancel = true },
                    onOpenHistory = vm::openHistory, historyEntries = historyEntries,
                    onComposePersona = { showCompose = true }, onEditWritingPersona = vm::openWritingEditor,
                    onRestoreWritingPersona = { expected -> vm.restoreWritingPersona(expected) {} },
                    onEditText = vm::openTextEditor,
                    onEditInsight = { id, raw, enabled, removed -> vm.editInsight(id, raw, enabled, removed) },
                    onRestoreInsight = vm::restoreInsight,
                    onRetryMissing = { showRetry = true },
                    preferences = preferences, boundModels = models.filter { it.creativePersonaProfileId == profileId },
                    onBindings = { showBindings = true }, onSettings = { showSettings = true },
                    onRebuildAnalysis = { showRebuild = true }, onResolveRoleCandidate = vm::resolveRoleCandidate
                )
            }
        }
    }
    startMode?.let { reanalyze -> if (configured != null) PersonaStartDialog(
        configured, models, providers, reanalyze, busy, { startMode = null },
        onStart = { scene, work -> vm.start(profileId, scene, work, reanalyze) { startMode = null } },
        inputSettings = inputSettings,
        scenes = details?.scenes.orEmpty(), onPreview = vm::previewInput, onEditSummary = vm::editSummary
    ) }
    if (showCompose && configured != null) PersonaComposeDialog(configured, models, providers,
        details?.let { personaWritingPresentation(it).hasText } == true, busy,
        { showCompose = false }, { model -> vm.composePersona(model) { showCompose = false } })
    if (showRebuild && configured != null) PersonaRebuildDialog(configured, models, providers, busy,
        { showRebuild = false }, { vm.rebuildAnalysis(it) { showRebuild = false } })
    editingWriting?.let { snapshot -> PersonaWritingEditor(snapshot.text, writingDraft, vm::updateWritingDraft, busy,
        vm::closeWritingEditor, { vm.editWritingPersona(it, snapshot.expectedRaw, vm::closeWritingEditor) }) }
    textEdit?.let { snapshot ->
        var title by rememberSaveable(snapshot.insightId, snapshot.kind, snapshot.category) { mutableStateOf(snapshot.title) }
        val (heading, label) = when (snapshot.kind) {
            PersonaEditKind.REPORT -> "编辑完整分析报告" to "完整报告"
            PersonaEditKind.INSIGHT -> "编辑观点" to "观点正文"
            PersonaEditKind.NEW_INSIGHT -> "补写观点" to "观点正文"
            PersonaEditKind.SUMMARY -> "补充已确认概要" to "非露骨概要"
        }
        PersonaLongTextEditor(heading, label, snapshot.text, textDraft, vm::updateTextDraft, busy, vm::closeTextEditor,
            { vm.saveTextEdit(title) }, saveEnabled = textDraft.isNotBlank() && (snapshot.kind != PersonaEditKind.NEW_INSIGHT || title.isNotBlank()),
            subtitle = if (snapshot.kind == PersonaEditKind.SUMMARY) "仅填写关系、选择、后果等中性信息；保存后只失效受影响场景与下游。" else if (snapshot.kind == PersonaEditKind.REPORT) "保存将按标题重新拆分观点，替换当前观点及采纳状态。旧版本会归档。" else "旧版本会归档。若报告已变更，本次保存不会覆盖新版本。",
            beforeText = { if (snapshot.kind == PersonaEditKind.NEW_INSIGHT) PersonaTextField(title, { title = it }, "观点标题", enabled = !busy) })
    }
    if (showCancel) PersonaConfirmation("取消本次任务", "已完成的素材与当前报告、人格正文会保留。", "取消任务", busy,
        { showCancel = false }, { vm.cancel(profileId) { showCancel = false } })
    if (showRetry) PersonaConfirmation("只补做可重试项", "使用已保存的分析模型与当前输入设置，仅补做可重试的遗漏；已成功素材继续复用。明确拒绝且未增加安全概要的项目不会重发，可能产生模型费用。", "确认补做", busy,
        { showRetry = false }, { showRetry = false; vm.retryMissing() })
    if (showBindings && profile != null) PersonaBindingDialog(profile, models, profiles, busy, { showBindings = false }, { vm.bindModels(it) { showBindings = false } })
    history?.let { record -> PersonaHistoryDialog(record, vm::closeHistory,
        onRestore = { historyRestore = record.id to details?.analysis?.rawResultJson.orEmpty() }, busy = busy) }
    historyRestore?.let { (id, raw) -> PersonaConfirmation("恢复历史画像与人格", "此操作会替换当前画像和最终创作人格，并影响 ${models.count { it.creativePersonaProfileId == profileId }} 个绑定模型的后续请求。当前版本将先归档，原文与模型参数不变。", "确认恢复", busy,
        { historyRestore = null }, { vm.restoreHistory(id, raw) { historyRestore = null; vm.closeHistory() } }) }
    inputPreview?.let { PersonaInputPreviewDialog(it, vm::closePreview) }
    PersonaErrorDialog(error, vm::dismissError)
}

@Composable
internal fun CreativePersonaDetailContent(
    details: CreativePersonaDetails, busy: Boolean, modifier: Modifier = Modifier,
    onStart: (Boolean) -> Unit, onPause: () -> Unit, onResume: () -> Unit, onCancel: () -> Unit,
    onOpenHistory: (Long) -> Unit = {}, historyEntries: List<CreativePersonaHistory> = details.history,
    onComposePersona: () -> Unit = {}, onEditWritingPersona: (String, String) -> Unit = { _, _ -> },
    onRestoreWritingPersona: (String) -> Unit = {}, onCopyWritingPersona: ((String) -> Unit)? = null,
    onEditText: (PersonaTextEditSnapshot) -> Unit = {},
    onEditInsight: (String, String, Boolean?, Boolean?) -> Unit = { _, _, _, _ -> },
    onRestoreInsight: (String, String) -> Unit = { _, _ -> },
    onRetryMissing: () -> Unit = {},
    preferences: PersonaPreferences = PersonaPreferences(), boundModels: List<AiModel> = emptyList(),
    onBindings: () -> Unit = {}, onSettings: () -> Unit = {},
    initialTab: PersonaTab = PersonaTab.Overview,
    onRebuildAnalysis: () -> Unit = {}, onResolveRoleCandidate: (String, Boolean) -> Unit = { _, _ -> }
) {
    val profile = details.profile ?: return
    val raw = details.analysis?.rawResultJson.orEmpty()
    val document = remember(details.analysis, details.scenes) { personaAnalysisDocument(details) }
    var selectedName by rememberSaveable(profile.id) { mutableStateOf(initialTab.name) }
    var historyOpen by rememberSaveable(profile.id) { mutableStateOf(false) }
    var reportOpen by rememberSaveable(profile.id) { mutableStateOf(false) }
    val selected = PersonaTab.entries.firstOrNull { it.name == selectedName } ?: PersonaTab.Overview
    val holder = rememberSaveableStateHolder()
    val palette = rememberStyleSettingsPalette()
    val add: (String) -> Unit = { category -> onEditText(PersonaTextEditSnapshot(PersonaEditKind.NEW_INSIGHT, "", raw, category = category)) }
    val insightCard: @Composable (PersonaInsight) -> Unit = { insight -> PersonaInsightCard(insight, raw, busy, onEditText, onEditInsight, onRestoreInsight) }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(profile.workTitle, color = palette.secondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
            PersonaStatusBadge(profile.status)
        }
        PersonaTabs(selected) { selectedName = it.name }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp), color = palette.accent, trackColor = palette.tile)
        holder.SaveableStateProvider(selected.name) {
            val listState = rememberLazyListState()
            LazyColumn(Modifier.fillMaxSize().testTag("persona-detail-${selected.name}"), state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (selected) {
                    PersonaTab.Overview -> {
                        val running = personaIsRunning(profile.status)
                        val coverage = PersonaCoverage.from(details.scenes)
                        item {
                            when (profile.status) {
                                "CREATED", "COMPLETED" -> PersonaCard {
                                    PersonaSectionHeading("作品分析", "${personaNumber(profile.wordCount)} 字  ·  ${profile.chapterCount} 章  ·  ${coverage.total} 个场景")
                                    if (profile.status == "CREATED") {
                                        PersonaActionButton("开始分析", { onStart(false) }, Modifier.fillMaxWidth().testTag("persona-start"),
                                            enabled = !busy && details.scenes.isNotEmpty(), icon = Icons.Outlined.PlayArrow)
                                    } else {
                                        if (coverage.hasGaps) PersonaNotice("当前使用 ${coverage.usable} 个场景，部分内容未能完整分析。")
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            PersonaTextAction("重新分析作品", { onStart(true) }, Modifier.testTag("persona-start"), enabled = !busy)
                                            if (coverage.hasGaps) PersonaTextAction("补做遗漏", onRetryMissing, Modifier.testTag("persona-retry-missing"), enabled = !busy)
                                        }
                                    }
                                    if (profile.errorMessage.isNotBlank()) PersonaNotice(profile.errorMessage, error = true)
                                }
                                else -> PersonaProgressCard(details, busy, onStart, onPause, onResume, onCancel)
                            }
                        }
                        if (personaWritingPresentation(details).hasText || boundModels.isNotEmpty() || !document?.roleError.isNullOrBlank() || !document?.roleCandidate.isNullOrBlank()) item {
                            PersonaRoleBindingCard(details, boundModels, preferences, busy || running, onBindings, onSettings, onResolveRoleCandidate)
                        }
                        if (historyEntries.isNotEmpty()) {
                            item { PersonaTextAction(if (historyOpen) "收起历史版本" else "历史版本 · ${historyEntries.size}",
                                { historyOpen = !historyOpen }, Modifier.testTag("persona-show-history")) }
                            if (historyOpen) personaHistoryItems(historyEntries, busy || running, onOpenHistory)
                        }
                        item { PersonaWritingPersonaCard(details, busy, historyEntries.any { it.version < 2 }, onComposePersona, onEditWritingPersona, onRestoreWritingPersona, onCopyWritingPersona) }
                    }
                    PersonaTab.Portrait -> {
                        item { PersonaAnalysisOverview(details, busy, { reportOpen = true }, add, onRebuildAnalysis) }
                        items(document?.insights.orEmpty().filter { it.category in setOf("CORE", "INSTINCT", "MOTIFS", "OTHER") }, key = { it.id }) { insightCard(it) }
                    }
                    PersonaTab.Psychology -> {
                        item { PersonaSectionHeading("深层心理", "欲望、匮乏、防御与矛盾可以有不同解释。展开观点后决定是否采纳。") }
                        val insights = document?.insights.orEmpty().filter { it.category == "PSYCHOLOGY" }
                        if (insights.isEmpty()) item { PersonaEmptyState("暂无有依据的心理观点", "不强制补齐心理维度，可自行补写。") }
                        items(insights, key = { it.id }) { insightCard(it) }
                        item { PersonaActionButton("补写心理观点", { add("PSYCHOLOGY") }, Modifier.fillMaxWidth(), enabled = !busy && details.analysis != null, secondary = true) }
                    }
                    PersonaTab.Values -> {
                        val present = document?.insights.orEmpty().filterNot { it.removed || it.text.startsWith("依据不足") }.map { it.category }.toSet()
                        val count = PersonaDocuments.valueCategories.count { it in present }
                        item {
                            PersonaSectionHeading("六价值  ·  已分析 $count / 6", if (document == null) "开始分析后，六项判断会分别显示在这里。" else "展开查看判断与创作影响。只有已采纳的观点参与最终人格提炼。")
                            if (document != null && count < 6) PersonaTextAction("从已有素材重新分析画像", onRebuildAnalysis,
                                Modifier.testTag("persona-values-rebuild"), enabled = !busy && !personaIsRunning(profile.status))
                        }
                        PersonaDocuments.valueCategories.forEach { category ->
                            val values = document?.insights.orEmpty().filter { it.category == category }
                            if (values.firstOrNull()?.title != PersonaDocuments.categoryNames[category]) item(key = "value-heading-$category") { PersonaSectionHeading(PersonaDocuments.categoryNames[category].orEmpty()) }
                            if (values.isEmpty()) item(key = "value-empty-$category") { PersonaCard { Text(if (document == null) "等待分析" else "报告未单独列出这一项", color = palette.secondary, fontSize = 14.sp); if (document != null) PersonaTextAction("补写观点", { add(category) }, enabled = !busy && details.analysis != null) } }
                            items(values, key = { it.id }) { insightCard(it) }
                        }
                    }
                }
            }
        }
    }
    if (reportOpen && document != null) PersonaReportReader(document.report, { reportOpen = false }) {
        reportOpen = false; onEditText(PersonaTextEditSnapshot(PersonaEditKind.REPORT, document.report, raw))
    }
}

@Composable
internal fun PersonaRoleBindingCard(details: CreativePersonaDetails, models: List<AiModel>, preferences: PersonaPreferences, busy: Boolean, onBindings: () -> Unit, onSettings: () -> Unit, onResolveCandidate: (String, Boolean) -> Unit = { _, _ -> }) {
    val raw = details.analysis?.rawResultJson.orEmpty()
    val current = CreativePersonaWritingPersona.currentText(raw)
    val document = PersonaDocuments.read(raw)
    var candidate by remember { mutableStateOf<PersonaRoleCandidateSnapshot?>(null) }
    PersonaCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PersonaSectionHeading("人格应用", if (current.isNullOrBlank()) "等待更新" else "已绑定 ${models.size} 个写作模型", Modifier.weight(1f))
            PersonaTextAction("绑定模型", onBindings, Modifier.testTag("persona-open-bindings"), enabled = !busy)
        }
        if (document?.roleInvalidated == true && document.roleError.isBlank() && !personaIsRunning(details.profile?.status.orEmpty())) PersonaNotice("观点已变更 · 旧稿保留可读，已停止注入。请从已启用观点重新提炼，或直接修订正文并保存。", Modifier.testTag("persona-role-invalidated"))
        if (!document?.roleError.isNullOrBlank()) PersonaNotice(document?.roleError.orEmpty(), error = true)
        if (!document?.roleCandidate.isNullOrBlank()) {
            PersonaNotice(if (document?.roleCandidateIsDraft == true) "已保留未完成的候选草稿，暂不能采用。可查看并复制，人工补全或重新提炼。" else "已有新版候选，因人工修订冲突未覆盖。请对比后决定采用或保留。")
            PersonaTextAction("对比候选人格", { candidate = PersonaRoleCandidateSnapshot(raw, personaWritingPresentation(details).text, document?.roleCandidate.orEmpty(), isDraft = document?.roleCandidateIsDraft == true) }, Modifier.testTag("persona-open-candidate"))
        }
        if (models.isNotEmpty()) PersonaTextAction(personaScopeSummary(preferences), onSettings, Modifier.testTag("persona-open-global-settings"))
    }
    candidate?.let { PersonaRoleCandidateDialog(it, busy, { candidate = null }, onResolveCandidate) }
}

internal fun personaIsRunning(status: String) = status in setOf("IMPORTING", "PARSING", "ANALYZING_SCENES", "ANALYZING_WORK", "COMPOSING_PERSONA", "EXTRACTING_RULES", "VERIFYING")
internal fun personaIsWritingTask(analysisStage: String) = analysisStage.startsWith("创作人格提炼")
internal fun personaSceneSucceeded(status: String) = status in setOf("COMPLETED", "SUCCESS", "ANALYZED")
internal fun personaProgressStep(status: String, analysisStage: String, hasPersona: Boolean): Int = when {
    status == "COMPLETED" -> if (hasPersona) 4 else 3
    status == "COMPOSING_PERSONA" || personaIsWritingTask(analysisStage) || analysisStage.startsWith("生成创作人格") -> 3
    status in setOf("ANALYZING_WORK", "EXTRACTING_RULES", "VERIFYING") -> 2
    status == "ANALYZING_SCENES" -> 1
    status in setOf("IMPORTING", "PARSING") -> 0
    analysisStage.contains("章节") || analysisStage.contains("汇总") || analysisStage.contains("综合") -> 2
    else -> 1
}

@Composable
internal fun PersonaProgressCard(details: CreativePersonaDetails, busy: Boolean, onStart: (Boolean) -> Unit, onPause: () -> Unit, onResume: () -> Unit, onCancel: () -> Unit) {
    val profile = details.profile ?: return
    val palette = rememberStyleSettingsPalette()
    val coverage = PersonaCoverage.from(details.scenes)
    val writingTask = personaIsWritingTask(profile.analysisStage)
    val current = personaProgressStep(profile.status, profile.analysisStage, personaWritingPresentation(details).hasText)
    PersonaCard(Modifier.testTag("persona-progress")) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (writingTask) "人格提炼进度" else "作品处理进度", color = palette.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            PersonaStatusBadge(profile.status)
        }
        Text("${profile.progress.coerceIn(0, 100)}% · ${profile.analysisStage.ifBlank { if (profile.status == "CREATED") "作品已就绪，选择模型开始分析" else personaStatus(profile.status) }}", color = palette.secondary, lineHeight = 24.sp)
        LinearProgressIndicator(progress = { profile.progress.coerceIn(0, 100) / 100f }, modifier = Modifier.fillMaxWidth(), color = palette.accent, trackColor = palette.tile)
        listOf("原文准备", "场景素材", "探索性画像", "最终创作人格").forEachIndexed { index, label ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(22.dp).background(palette.tile, CircleShape), contentAlignment = Alignment.Center) {
                    if (index < current) Icon(Icons.Default.Check, null, Modifier.size(13.dp), tint = palette.accent)
                    else Text("${index + 1}", color = palette.secondary, fontSize = 10.sp)
                }
                Text(label, color = if (index == current) palette.title else palette.secondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text(if (index < current) "已完成" else if (index == current) personaStatus(profile.status) else "等待中", color = palette.secondary, fontSize = 11.sp)
            }
        }
        Text(coverage.label, color = palette.secondary, fontSize = 12.sp, lineHeight = 20.sp, modifier = Modifier.testTag("persona-scene-counts"))
        if (profile.errorMessage.isNotBlank()) PersonaNotice(profile.errorMessage, error = true)
        when {
            personaIsRunning(profile.status) -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PersonaActionButton("暂停处理", onPause, Modifier.weight(1f).testTag("persona-pause"), enabled = !busy, secondary = true, icon = Icons.Outlined.Pause)
                PersonaTextAction("取消任务", onCancel, Modifier.weight(1f), enabled = !busy)
            }
            profile.status == "PAUSED" -> {
                PersonaActionButton("继续处理", onResume, Modifier.fillMaxWidth().testTag("persona-resume"), enabled = !busy)
                PersonaTextAction("取消任务", onCancel, enabled = !busy)
                PersonaActionButton("按首页配置重新启动", { onStart(false) }, Modifier.fillMaxWidth().testTag("persona-change-models"), enabled = !busy, secondary = true)
            }
            profile.status == "COMPLETED" -> PersonaActionButton("重新分析作品", { onStart(true) }, Modifier.fillMaxWidth(), enabled = !busy, secondary = true, icon = Icons.Outlined.Refresh)
            else -> PersonaActionButton(when { writingTask -> "重试人格提炼"; profile.status == "FAILED" -> "重试失败项目"; profile.status == "CANCELLED" -> "继续未完成任务"; else -> "开始分析" },
                { onStart(false) }, Modifier.fillMaxWidth().testTag("persona-start"), enabled = !busy && (writingTask || details.scenes.isNotEmpty()), icon = Icons.Outlined.PlayArrow)
        }
        Text("分析进度自动保存，离开页面后任务仍会继续。", color = palette.secondary, fontSize = 11.sp, lineHeight = 18.sp)
    }
}
