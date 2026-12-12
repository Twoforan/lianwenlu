package com.lianwenqi.app.creativepersona.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.creativepersona.data.CreativePersonaDetails
import com.lianwenqi.app.creativepersona.data.CreativePersonaHistory
import com.lianwenqi.app.creativepersona.data.CreativePersonaScene
import com.lianwenqi.app.ui.appViewModel
import com.lianwenqi.app.ui.screens.rememberStyleSettingsPalette

@Composable
fun CreativePersonaDetailScreen(profileId: Long, onBack: () -> Unit) {
    val vm = appViewModel(key = "creative-persona-$profileId") { container ->
        CreativePersonaViewModel(container.creativePersonaRepository, container.personaCommands(), container.configRepository, container.context, profileId)
    }
    val details by vm.details.collectAsState()
    val readError by vm.detailsReadError.collectAsState()
    val busy by vm.busy.collectAsState()
    val error by vm.error.collectAsState()
    val models by vm.models.collectAsState()
    val providers by vm.providers.collectAsState()
    val location by vm.location.collectAsState()
    val history by vm.history.collectAsState()
    val historyEntries by vm.historyEntries.collectAsState()
    var startMode by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var showCancel by rememberSaveable { mutableStateOf(false) }
    val editingWriting by vm.writingEdit.collectAsState()
    val writingDraft by vm.writingDraft.collectAsState()
    var showCompose by rememberSaveable { mutableStateOf(false) }
    val profile = details?.profile
    val palette = rememberStyleSettingsPalette()
    Scaffold(containerColor = palette.page, topBar = { PersonaHeader(profile?.name ?: "创作人格档案", onBack) }) { padding ->
        when {
            readError != null && details == null -> Column(Modifier.padding(padding).padding(20.dp)) {
                PersonaCard {
                    PersonaSectionHeading("档案暂时无法读取", readError)
                    PersonaActionButton("重新读取", vm::retryRead, Modifier.fillMaxWidth(), secondary = true)
                }
            }
            details == null -> PersonaLoading("正在读取档案…", Modifier.padding(padding))
            profile == null -> Column(Modifier.padding(padding).padding(20.dp)) {
                PersonaEmptyState("档案不存在", "此档案可能已被删除，请返回创作人格列表。")
                PersonaTextAction("返回档案列表", onBack, Modifier.fillMaxWidth())
            }
            else -> Column(Modifier.padding(padding)) {
                if (readError != null) {
                    PersonaNotice("档案更新失败，当前显示上次读取的内容。", Modifier.padding(horizontal = 20.dp), error = true)
                    PersonaTextAction("重新读取", vm::retryRead, Modifier.align(Alignment.End).padding(end = 16.dp))
                }
                CreativePersonaDetailContent(
                    details = requireNotNull(details), busy = busy,
                    onStart = { if (personaIsWritingTask(profile.analysisStage) && !it) showCompose = true else startMode = it },
                    onPause = { vm.pause(profileId) }, onResume = { vm.resume(profileId) }, onCancel = { showCancel = true },
                    onSource = vm::showSource, onOpenHistory = vm::openHistory, historyEntries = historyEntries,
                    onComposePersona = { showCompose = true },
                    onEditWritingPersona = vm::openWritingEditor,
                    onRestoreWritingPersona = { expectedRaw -> vm.restoreWritingPersona(expectedRaw) {} }
                )
            }
        }
    }
    startMode?.let { reanalyze ->
        if (profile != null) PersonaStartDialog(
            profile = profile, models = models, providers = providers, reanalyze = reanalyze, busy = busy,
            onDismiss = { startMode = null },
            onStart = { scene, work -> vm.start(profileId, scene, work, reanalyze) { startMode = null } }
        )
    }
    if (showCompose && profile != null) PersonaComposeDialog(
        profile = profile, models = models, providers = providers,
        hasPersona = details?.let { personaWritingPresentation(it).hasText } == true, busy = busy,
        onDismiss = { showCompose = false },
        onCompose = { workModelId -> vm.composePersona(workModelId) { showCompose = false } }
    )
    editingWriting?.let { snapshot ->
        PersonaWritingEditor(
            text = snapshot.text, draft = writingDraft, onDraftChange = vm::updateWritingDraft,
            busy = busy, onDismiss = vm::closeWritingEditor,
            onSave = { text -> vm.editWritingPersona(text, snapshot.expectedRaw, vm::closeWritingEditor) }
        )
    }
    if (showCancel) PersonaConfirmation(
        "取消本次任务", "已完成的素材与当前人格正文会保留，取消后停止本次任务。", "取消任务", busy,
        onDismiss = { showCancel = false }, onConfirm = { vm.cancel(profileId) { showCancel = false } }
    )
    location?.let { PersonaSourceDialog(it, vm::closeSource) }
    history?.let { PersonaHistoryDialog(it, vm::closeHistory) }
    PersonaErrorDialog(error, vm::dismissError)
}

@Composable
internal fun CreativePersonaDetailContent(
    details: CreativePersonaDetails, busy: Boolean, modifier: Modifier = Modifier,
    onStart: (Boolean) -> Unit, onPause: () -> Unit, onResume: () -> Unit, onCancel: () -> Unit,
    onSource: (Int, Int, String) -> Unit,
    onOpenHistory: (Long) -> Unit = {}, historyEntries: List<CreativePersonaHistory> = details.history,
    onComposePersona: () -> Unit = {},
    onEditWritingPersona: (String, String) -> Unit = { _, _ -> },
    onRestoreWritingPersona: (String) -> Unit = {},
    onCopyWritingPersona: ((String) -> Unit)? = null
) {
    val profile = details.profile ?: return
    var selectedName by rememberSaveable(profile.id) { mutableStateOf(PersonaTab.Overview.name) }
    var expandedChapters by rememberSaveable(profile.id) { mutableStateOf(listOf<Long>()) }
    val selected = PersonaTab.entries.firstOrNull { it.name == selectedName } ?: PersonaTab.Overview
    val palette = rememberStyleSettingsPalette()
    val scenesByChapter = if (selected == PersonaTab.Work) remember(details.scenes) {
        details.scenes.groupBy { it.chapterId }.mapValues { (_, scenes) -> scenes.sortedBy { it.sceneIndex } }
    } else emptyMap()
    Column(modifier.fillMaxSize()) {
        PersonaTabs(selected) { selectedName = it.name }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp), color = palette.accent, trackColor = palette.tile)
        LazyColumn(
            Modifier.fillMaxSize().testTag("persona-detail-${selected.name}"),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (selected) {
                PersonaTab.Overview -> {
                    item {
                        PersonaSectionHeading(profile.workTitle, "${personaWorkType(profile.workType)} · ${personaNumber(profile.wordCount)} 字 · ${details.chapters.size} 章")
                    }
                    if (profile.status !in setOf("CREATED", "COMPLETED")) {
                        item { PersonaProgressCard(details, busy, onStart, onPause, onResume, onCancel) }
                    }
                    item {
                        PersonaWritingPersonaCard(
                            details, busy, historyEntries.any { it.version < 2 }, onStart,
                            onComposePersona, onEditWritingPersona, onRestoreWritingPersona, onCopyWritingPersona
                        )
                    }
                }
                PersonaTab.Work -> {
                    item {
                        PersonaCard {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                PersonaIconTile(Icons.AutoMirrored.Outlined.MenuBook)
                                PersonaSectionHeading(profile.workTitle, "${personaWorkType(profile.workType)} · ${personaNumber(profile.wordCount)} 字", Modifier.weight(1f))
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                PersonaWorkStat("章节", details.chapters.size, Modifier.weight(1f))
                                PersonaWorkStat("场景", details.scenes.size, Modifier.weight(1f))
                            }
                        }
                    }
                    item { PersonaProgressCard(details, busy, onStart, onPause, onResume, onCancel) }
                    personaChapterItems(details, scenesByChapter, busy, onSource, expandedChapters.toSet()) { chapterId ->
                        expandedChapters = if (chapterId in expandedChapters) expandedChapters - chapterId else expandedChapters + chapterId
                    }
                }
                PersonaTab.History -> personaHistoryItems(historyEntries, busy, onOpenHistory)
            }
        }
    }
}

@Composable
private fun PersonaWorkStat(label: String, count: Int, modifier: Modifier = Modifier) {
    val palette = rememberStyleSettingsPalette()
    Row(modifier.background(palette.page, RoundedCornerShape(10.dp)).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(personaNumber(count), color = palette.title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Text(label, color = palette.secondary, fontSize = 12.sp)
    }
}

internal fun personaIsRunning(status: String) = status in setOf(
    "IMPORTING", "PARSING", "ANALYZING_SCENES", "ANALYZING_WORK", "COMPOSING_PERSONA", "EXTRACTING_RULES", "VERIFYING"
)
internal fun personaIsWritingTask(analysisStage: String) = analysisStage.startsWith("创作人格提炼")
internal fun personaSceneSucceeded(status: String) = status in setOf("COMPLETED", "SUCCESS", "ANALYZED")

/** Old persisted stages map to the closest current step without restoring the old analysis UI. */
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
    val succeeded = details.scenes.count { personaSceneSucceeded(it.status) }
    val failed = details.scenes.count { it.status == "FAILED" }
    val pending = (details.scenes.size - succeeded - failed).coerceAtLeast(0)
    val writingTask = personaIsWritingTask(profile.analysisStage)
    val hasPersona = personaWritingPresentation(details).hasText
    val current = personaProgressStep(profile.status, profile.analysisStage, hasPersona)
    val stages = listOf("原文准备", "场景素材", "章节整理", "人格提炼")
    PersonaCard(modifier = Modifier.testTag("persona-progress")) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (writingTask) "人格提炼进度" else "作品处理进度", color = palette.title, fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            PersonaStatusBadge(profile.status)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
            Text("${profile.progress.coerceIn(0, 100)}%", color = palette.accent, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
            Text(profile.analysisStage.ifBlank { if (profile.status == "CREATED") "作品已就绪，选择模型开始分析" else personaStatus(profile.status) },
                color = palette.secondary, fontSize = 12.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f).padding(bottom = 4.dp))
        }
        LinearProgressIndicator(progress = { profile.progress.coerceIn(0, 100) / 100f }, modifier = Modifier.fillMaxWidth(),
            color = palette.accent, trackColor = palette.tile)
        Column(Modifier.fillMaxWidth().background(palette.page, RoundedCornerShape(10.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            stages.forEachIndexed { index, label ->
                val completed = index < current || (index == 0 && profile.sourceContentRef != null && details.chapters.isNotEmpty())
                val state = when {
                    completed -> "已完成"
                    profile.status == "COMPLETED" && index == 3 && !hasPersona -> "待提炼"
                    index == current && profile.status == "PAUSED" -> "已暂停"
                    index == current && profile.status == "FAILED" -> "失败"
                    index == current && profile.status == "CANCELLED" -> "已取消"
                    index == current && profile.status == "CREATED" -> "待开始"
                    index == 1 -> "$succeeded / ${details.scenes.size}"
                    index == current -> "进行中"
                    else -> "等待中"
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(22.dp).background(if (completed || index == current) palette.tile else palette.border.copy(alpha = .45f), CircleShape),
                        contentAlignment = Alignment.Center) {
                        if (completed) Icon(Icons.Default.Check, null, Modifier.size(13.dp), tint = palette.accent)
                        else Text("${index + 1}", color = if (index == current) palette.accent else palette.secondary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Text(label, color = if (index == current) palette.title else palette.secondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text(state, color = if (index == current && profile.status == "FAILED") MaterialTheme.colorScheme.error else palette.secondary, fontSize = 11.sp)
                }
            }
        }
        Text("场景：成功 $succeeded · 失败 $failed · 待处理 $pending", color = palette.secondary, fontSize = 11.sp,
            lineHeight = 18.sp, modifier = Modifier.testTag("persona-scene-counts"))
        if (profile.errorMessage.isNotBlank()) PersonaNotice(profile.errorMessage, error = true)
        when {
            personaIsRunning(profile.status) -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PersonaActionButton(if (writingTask) "暂停提炼" else "暂停处理", onPause,
                    Modifier.weight(1f).testTag("persona-pause"), enabled = !busy, icon = Icons.Outlined.Pause, secondary = true)
                PersonaTextAction("取消任务", onCancel, Modifier.weight(1f), enabled = !busy)
            }
            profile.status == "PAUSED" -> {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PersonaActionButton(if (writingTask) "继续提炼" else "继续处理", onResume,
                        Modifier.weight(1f).testTag("persona-resume"), enabled = !busy, icon = Icons.Outlined.PlayArrow)
                    PersonaTextAction("取消任务", onCancel, Modifier.weight(1f), enabled = !busy)
                }
                PersonaActionButton("更换模型并继续", { onStart(false) }, Modifier.fillMaxWidth().testTag("persona-change-models"), enabled = !busy, secondary = true)
            }
            profile.status == "COMPLETED" -> PersonaActionButton("重新分析作品", { onStart(true) }, Modifier.fillMaxWidth(), enabled = !busy, icon = Icons.Outlined.Refresh, secondary = true)
            else -> PersonaActionButton(
                when {
                    writingTask && profile.status == "FAILED" -> "重试人格提炼"
                    writingTask -> "继续人格提炼"
                    profile.status == "FAILED" -> "重试失败项目"
                    profile.status == "CANCELLED" -> "继续未完成任务"
                    else -> "开始分析"
                }, { onStart(false) }, Modifier.fillMaxWidth().testTag("persona-start"),
                enabled = !busy && (writingTask || details.scenes.isNotEmpty()), icon = Icons.Outlined.PlayArrow)
        }
        Text("进度自动保存，离开页面后任务仍会继续。", color = palette.secondary, fontSize = 11.sp, lineHeight = 18.sp)
    }
}

private fun LazyListScope.personaChapterItems(
    details: CreativePersonaDetails, scenesByChapter: Map<Long, List<CreativePersonaScene>>,
    busy: Boolean, onSource: (Int, Int, String) -> Unit,
    expandedChapters: Set<Long>, onToggleChapter: (Long) -> Unit
) {
    val failed = details.scenes.filter { it.status == "FAILED" || it.errorMessage.isNotBlank() }
    if (failed.isNotEmpty()) {
        item { PersonaSectionHeading("失败项目（${failed.size}）", "可查看对应原文，或重试未完成的项目。") }
        items(failed, key = { "failed-${it.id}" }) { scene ->
            PersonaCard {
                PersonaSectionHeading("场景 ${scene.sceneIndex + 1}", details.chapters.firstOrNull { it.id == scene.chapterId }?.title.orEmpty())
                PersonaNotice(scene.errorMessage.ifBlank { "处理失败，请重试失败项目。" }, error = true)
                PersonaTextAction("查看场景原文", { onSource(scene.startOffset, scene.endOffset, "场景 ${scene.sceneIndex + 1}") }, enabled = !busy, icon = Icons.Outlined.Description)
            }
        }
    }
    item { PersonaSectionHeading("章节与场景", "查看原文，了解作品素材的整理状态。", Modifier.testTag("persona-chapters")) }
    if (details.chapters.isEmpty()) item { PersonaEmptyState("暂未识别到章节", "导入后的章节和场景会在此显示。", Icons.AutoMirrored.Outlined.MenuBook) }
    details.chapters.sortedBy { it.chapterIndex }.forEach { chapter ->
        val scenes = scenesByChapter[chapter.id].orEmpty()
        val expanded = chapter.id in expandedChapters
        item(key = "chapter-${chapter.id}") {
            val palette = rememberStyleSettingsPalette()
            PersonaCard {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).background(palette.tile, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                        Text("${chapter.chapterIndex + 1}".padStart(2, '0'), color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    PersonaSectionHeading(chapter.title, "${personaNumber(chapter.wordCount)} 字 · ${scenes.size} 个场景", Modifier.weight(1f))
                }
                chapter.summary?.takeIf { it.isNotBlank() }?.let { Text(it, color = palette.secondary, fontSize = 13.sp, lineHeight = 22.sp) }
                HorizontalDivider(color = palette.border)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PersonaTextAction("查看章节原文", { onSource(chapter.startOffset, chapter.endOffset, chapter.title) },
                        Modifier.weight(1f).testTag("persona-chapter-source-${chapter.id}"), enabled = !busy, icon = Icons.Outlined.Description)
                    PersonaTextAction(if (expanded) "收起场景" else "展开场景（${scenes.size}）", { onToggleChapter(chapter.id) }, Modifier.weight(1f),
                        icon = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore)
                }
            }
        }
        if (expanded) {
            items(scenes, key = { "scene-${it.id}" }) { scene ->
                val palette = rememberStyleSettingsPalette()
                PersonaCard(Modifier.padding(start = 12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("场景 ${scene.sceneIndex + 1}", color = palette.title, fontWeight = FontWeight.Medium, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        PersonaStatusBadge(scene.status)
                    }
                    Text("${personaNumber(scene.wordCount)} 字", color = palette.secondary, fontSize = 11.sp)
                    if (scene.summary.isNotBlank()) Text(scene.summary, color = palette.secondary, fontSize = 13.sp, lineHeight = 22.sp)
                    if (scene.errorMessage.isNotBlank()) PersonaNotice(scene.errorMessage, error = true)
                    PersonaTextAction("定位场景原文", { onSource(scene.startOffset, scene.endOffset, "场景 ${scene.sceneIndex + 1}") },
                        enabled = !busy, icon = Icons.Outlined.Description)
                }
            }
            if (scenes.isEmpty()) item(key = "empty-chapter-${chapter.id}") { PersonaNotice("这一章暂未识别到场景。") }
        }
    }
}
