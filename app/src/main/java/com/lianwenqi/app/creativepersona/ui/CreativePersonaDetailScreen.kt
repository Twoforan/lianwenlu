package com.lianwenqi.app.creativepersona.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lianwenqi.app.creativepersona.data.CreativePersonaDetails
import com.lianwenqi.app.creativepersona.data.CreativePersonaHistory
import com.lianwenqi.app.ui.appViewModel
import com.lianwenqi.app.ui.screens.rememberStyleSettingsPalette

@Composable
fun CreativePersonaDetailScreen(profileId: Long, onBack: () -> Unit) {
    val vm = appViewModel(key = "creative-persona-$profileId") { container ->
        CreativePersonaViewModel(container.creativePersonaRepository, container.personaCommands(), container.configRepository, container.context, profileId)
    }
    val details by vm.details.collectAsState()
    val busy by vm.busy.collectAsState()
    val error by vm.error.collectAsState()
    val models by vm.models.collectAsState()
    val providers by vm.providers.collectAsState()
    val location by vm.location.collectAsState()
    val history by vm.history.collectAsState()
    val historyEntries by vm.historyEntries.collectAsState()
    var startMode by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var showCancel by rememberSaveable { mutableStateOf(false) }
    var editingWriting by remember { mutableStateOf<PersonaWritingEditSnapshot?>(null) }
    var showCompose by rememberSaveable { mutableStateOf(false) }
    val profile = details?.profile
    val palette = rememberStyleSettingsPalette()
    Scaffold(containerColor = palette.page, topBar = { PersonaHeader(profile?.name ?: "创作人格档案", onBack) }) { padding ->
        when {
            details == null -> Column(Modifier.padding(padding).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator()
                Text("正在读取档案…")
            }
            profile == null -> Column(Modifier.padding(padding).padding(18.dp)) {
                PersonaHint("档案不存在", "此档案可能已被删除，请返回创作人格列表。")
            }
            else -> CreativePersonaDetailContent(
                details = requireNotNull(details), busy = busy, modifier = Modifier.padding(padding),
                onStart = { if (personaIsWritingTask(profile.analysisStage) && !it) showCompose = true else startMode = it },
                onPause = { vm.pause(profileId) }, onResume = { vm.resume(profileId) }, onCancel = { showCancel = true },
                onSource = vm::showSource, onOpenHistory = vm::openHistory, historyEntries = historyEntries,
                onComposePersona = { showCompose = true },
                onEditWritingPersona = { text, expectedRaw -> editingWriting = PersonaWritingEditSnapshot(text, expectedRaw) },
                onRestoreWritingPersona = { expectedRaw -> vm.restoreWritingPersona(expectedRaw) {} }
            )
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
        PersonaWritingEditor(snapshot.text, busy, { editingWriting = null }) { text ->
            vm.editWritingPersona(text, snapshot.expectedRaw) { editingWriting = null }
        }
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
    var selectedName by rememberSaveable { mutableStateOf(PersonaTab.Overview.name) }
    val selected = PersonaTab.entries.firstOrNull { it.name == selectedName } ?: PersonaTab.Overview
    val profile = details.profile ?: return
    val palette = rememberStyleSettingsPalette()
    Column(modifier.fillMaxSize()) {
        PersonaTabs(selected) { selectedName = it.name }
        LazyColumn(
            Modifier.fillMaxSize().testTag("persona-detail-${selected.name}"),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (selected) {
                PersonaTab.Overview -> {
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
                            Text(profile.workTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("${personaWorkType(profile.workType)} · ${profile.wordCount} 字 · ${details.chapters.size} 章 · ${details.scenes.size} 个场景", color = palette.secondary, style = MaterialTheme.typography.bodySmall)
                            if (busy) Text("正在处理操作，请稍候…", color = palette.accent, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    item { PersonaProgressCard(details, busy, onStart, onPause, onResume, onCancel) }
                    personaChapterItems(details, busy, onSource)
                }
                PersonaTab.History -> personaHistoryItems(historyEntries, busy, onOpenHistory)
            }
        }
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
    val pending = details.scenes.size - succeeded - failed
    val writingTask = personaIsWritingTask(profile.analysisStage)
    val hasPersona = remember(details.analysis) { personaWritingPresentation(details).hasText }
    val current = personaProgressStep(profile.status, profile.analysisStage, hasPersona)
    val stages = listOf("原文准备", "场景素材", "章节整理", "人格提炼")
    PersonaCard(modifier = Modifier.testTag("persona-progress")) {
        Text("${if (writingTask) "人格提炼进度" else "作品处理进度"} · ${personaStatus(profile.status)}", fontWeight = FontWeight.SemiBold)
        Text("当前进度 ${profile.progress.coerceIn(0, 100)}%", color = palette.accent)
        if (profile.analysisStage.isNotBlank()) Text(profile.analysisStage, color = palette.secondary, style = MaterialTheme.typography.bodySmall)
        LinearProgressIndicator(progress = { profile.progress.coerceIn(0, 100) / 100f }, modifier = Modifier.fillMaxWidth())
        stages.forEachIndexed { index, label ->
            val state = when {
                index < current -> "已完成"
                profile.status == "COMPLETED" && index == 3 && !hasPersona -> "待提炼"
                index == 0 && profile.sourceContentRef != null && details.chapters.isNotEmpty() -> "已完成"
                index == current && profile.status == "PAUSED" -> "已暂停"
                index == current && profile.status == "FAILED" -> "失败"
                index == current && profile.status == "CANCELLED" -> "已取消"
                index == 1 -> "$succeeded / ${details.scenes.size}"
                index == current -> "进行中"
                else -> "等待中"
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, style = MaterialTheme.typography.bodySmall)
                Text(state, color = palette.secondary, style = MaterialTheme.typography.bodySmall)
            }
        }
        Text("场景：成功 $succeeded · 失败 $failed · 待处理 $pending", style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("persona-scene-counts"))
        if (profile.errorMessage.isNotBlank()) Text(profile.errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        when {
            personaIsRunning(profile.status) -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onPause, enabled = !busy, modifier = Modifier.testTag("persona-pause")) { Text(if (writingTask) "暂停提炼" else "暂停处理") }
                TextButton(onCancel, enabled = !busy) { Text("取消任务") }
            }
            profile.status == "PAUSED" -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onResume, enabled = !busy, modifier = Modifier.testTag("persona-resume")) { Text(if (writingTask) "继续提炼" else "继续处理") }
                    TextButton(onCancel, enabled = !busy) { Text("取消任务") }
                }
                OutlinedButton({ onStart(false) }, enabled = !busy, modifier = Modifier.testTag("persona-change-models")) { Text("更换模型并继续") }
            }
            profile.status == "COMPLETED" -> OutlinedButton({ onStart(true) }, enabled = !busy) { Text("重新分析作品") }
            else -> Button({ onStart(false) }, enabled = !busy && (writingTask || details.scenes.isNotEmpty()), modifier = Modifier.testTag("persona-start")) {
                Text(when {
                    writingTask && profile.status == "FAILED" -> "重试人格提炼"
                    writingTask -> "继续人格提炼"
                    profile.status == "FAILED" -> "重试失败项目"
                    profile.status == "CANCELLED" -> "继续未完成任务"
                    else -> "开始分析"
                })
            }
        }
        Text("离开页面后任务仍会继续，返回即可查看进度。", color = palette.secondary, style = MaterialTheme.typography.bodySmall)
    }
}

private fun LazyListScope.personaChapterItems(details: CreativePersonaDetails, busy: Boolean, onSource: (Int, Int, String) -> Unit) {
    val failed = details.scenes.filter { it.status == "FAILED" || it.errorMessage.isNotBlank() }
    if (failed.isNotEmpty()) {
        item { Text("失败项目（${failed.size}）", fontWeight = FontWeight.SemiBold) }
        items(failed, key = { "failed-${it.id}" }) { scene ->
            PersonaCard {
                Text("场景 ${scene.sceneIndex + 1} · ${details.chapters.firstOrNull { it.id == scene.chapterId }?.title.orEmpty()}", fontWeight = FontWeight.Medium)
                Text(scene.errorMessage.ifBlank { "处理失败，请重试失败项目。" }, color = MaterialTheme.colorScheme.error)
                TextButton({ onSource(scene.startOffset, scene.endOffset, "场景 ${scene.sceneIndex + 1}") }, enabled = !busy) { Text("查看场景原文") }
            }
        }
    }
    item { Text("章节与场景", fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("persona-chapters")) }
    if (details.chapters.isEmpty()) item { PersonaHint("暂未识别到章节", "导入后的章节和场景会在此显示。") }
    details.chapters.sortedBy { it.chapterIndex }.forEach { chapter ->
        item(key = "chapter-${chapter.id}") {
            var expanded by rememberSaveable(chapter.id) { mutableStateOf(false) }
            val scenes = details.scenes.filter { it.chapterId == chapter.id }.sortedBy { it.sceneIndex }
            PersonaCard {
                Text(chapter.title, fontWeight = FontWeight.SemiBold)
                Text("${chapter.wordCount} 字 · ${scenes.size} 场景", style = MaterialTheme.typography.bodySmall)
                chapter.summary?.takeIf { it.isNotBlank() }?.let { Text(it) }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton({ onSource(chapter.startOffset, chapter.endOffset, chapter.title) }, enabled = !busy, modifier = Modifier.testTag("persona-chapter-source-${chapter.id}")) { Text("查看章节原文") }
                    TextButton({ expanded = !expanded }) { Text(if (expanded) "收起场景" else "展开场景（${scenes.size}）") }
                }
                if (expanded) scenes.forEach { scene ->
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("场景 ${scene.sceneIndex + 1} · ${personaStatus(scene.status)} · ${scene.wordCount} 字", fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodySmall)
                        if (scene.summary.isNotBlank()) Text(scene.summary, style = MaterialTheme.typography.bodySmall)
                        if (scene.errorMessage.isNotBlank()) Text(scene.errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        TextButton({ onSource(scene.startOffset, scene.endOffset, "场景 ${scene.sceneIndex + 1}") }, enabled = !busy) { Text("定位场景原文") }
                    }
                }
            }
        }
    }
}
