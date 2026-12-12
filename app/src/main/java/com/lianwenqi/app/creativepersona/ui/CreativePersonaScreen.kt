package com.lianwenqi.app.creativepersona.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.lianwenqi.app.creativepersona.data.CreativePersonaProfile
import com.lianwenqi.app.ui.appViewModel
import com.lianwenqi.app.ui.screens.rememberStyleSettingsPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CreativePersonaScreen(onBack: () -> Unit, onOpenProfile: (Long) -> Unit) {
    val vm = appViewModel { container ->
        CreativePersonaViewModel(container.creativePersonaRepository, container.personaCommands(), container.configRepository, container.context)
    }
    val profiles by vm.profiles.collectAsState()
    val loading by vm.profilesLoading.collectAsState()
    val readError by vm.profilesReadError.collectAsState()
    val busy by vm.busy.collectAsState()
    val error by vm.error.collectAsState()
    val imported by vm.imported.collectAsState()
    var showNew by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<CreativePersonaProfile?>(null) }
    var deleting by remember { mutableStateOf<CreativePersonaProfile?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importFile(uri)
    }
    val palette = rememberStyleSettingsPalette()
    Scaffold(containerColor = palette.page, topBar = { PersonaHeader("创作人格分析", onBack) }) { padding ->
        CreativePersonaListContent(
            profiles = profiles, busy = busy, modifier = Modifier.padding(padding),
            onCreate = { vm.clearImport(); showNew = true }, onOpen = onOpenProfile,
            onRename = { renaming = it }, onDelete = { deleting = it },
            loading = loading, readError = readError, onRetry = vm::retryRead
        )
    }
    if (showNew) PersonaCreateDialog(
        imported = imported, busy = busy,
        onPick = { picker.launch(arrayOf("text/plain", "application/epub+zip", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/octet-stream")) },
        onDismiss = { if (!busy) { showNew = false; vm.clearImport() } },
        onCreate = { name, title, type -> vm.create(name, title, type) { showNew = false; onOpenProfile(it) } }
    )
    renaming?.let { profile ->
        PersonaRenameDialog(profile.name, busy, { renaming = null }) { name ->
            vm.rename(profile.id, name) { renaming = null }
        }
    }
    deleting?.let { profile ->
        PersonaConfirmation(
            title = "删除创作人格档案", message = "确定删除“${profile.name}”？原文、章节、分析结果和人工修订将一并删除，进行中的任务也会取消。",
            confirmText = "删除档案", busy = busy, onDismiss = { deleting = null },
            onConfirm = { vm.delete(profile.id) { deleting = null } }, destructive = true
        )
    }
    PersonaErrorDialog(error, vm::dismissError)
}

@Composable
internal fun CreativePersonaListContent(
    profiles: List<CreativePersonaProfile>, busy: Boolean, modifier: Modifier = Modifier,
    onCreate: () -> Unit, onOpen: (Long) -> Unit,
    onRename: (CreativePersonaProfile) -> Unit, onDelete: (CreativePersonaProfile) -> Unit,
    loading: Boolean = false, readError: String? = null, onRetry: () -> Unit = {}
) {
    val palette = rememberStyleSettingsPalette()
    LazyColumn(
        modifier.fillMaxSize().testTag("persona-library"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            PersonaCard {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    PersonaIconTile(Icons.Default.AutoAwesome)
                    PersonaSectionHeading("让作品成为创作的起点", "从故事、人物与情节中，提炼你的创作人格。", Modifier.weight(1f))
                }
                Text("每部作品独立保存原文、分析进度与人格正文，随时查看、修订和复制。",
                    color = palette.secondary, fontSize = 13.sp, lineHeight = 21.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("01 导入作品", "02 整理素材", "03 提炼人格").forEach { step ->
                        Text(step, color = palette.accent, fontSize = 10.sp, lineHeight = 16.sp,
                            modifier = Modifier.weight(1f).background(palette.tile, RoundedCornerShape(7.dp)).padding(horizontal = 6.dp, vertical = 8.dp))
                    }
                }
                PersonaActionButton("新建创作人格档案", onCreate, Modifier.fillMaxWidth().testTag("persona-create"),
                    enabled = !busy, icon = Icons.Default.Add)
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                PersonaSectionHeading("我的档案")
                Text("${profiles.size} 个档案", color = palette.secondary, fontSize = 12.sp)
            }
        }
        when {
            readError != null -> item {
                PersonaCard {
                    PersonaSectionHeading("档案暂时无法读取", readError)
                    PersonaActionButton("重新读取", onRetry, Modifier.fillMaxWidth(), secondary = true)
                }
            }
            loading && profiles.isEmpty() -> item { PersonaLoading("正在读取创作人格档案…") }
            profiles.isEmpty() -> item {
                PersonaEmptyState("还没有创作人格档案", "导入一部 TXT、EPUB 或 DOCX 作品，\n开始整理属于这部作品的创作方式。", Icons.AutoMirrored.Outlined.MenuBook)
            }
        }
        items(profiles, key = { it.id }) { profile ->
            PersonaCard {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(enabled = !busy, role = Role.Button) { onOpen(profile.id) }
                        .testTag("persona-profile-${profile.id}"),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    PersonaIconTile(Icons.AutoMirrored.Outlined.MenuBook)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(profile.name, color = palette.title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(profile.workTitle, color = palette.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Default.ChevronRight, null, Modifier.size(20.dp), tint = palette.secondary)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${personaWorkType(profile.workType)} · ${personaNumber(profile.wordCount)} 字 · ${profile.chapterCount} 章",
                        modifier = Modifier.weight(1f), color = palette.secondary, fontSize = 11.sp, lineHeight = 18.sp)
                    PersonaStatusBadge(profile.status)
                }
                if (personaIsRunning(profile.status)) {
                    LinearProgressIndicator(progress = { profile.progress.coerceIn(0, 100) / 100f }, modifier = Modifier.fillMaxWidth(),
                        color = palette.accent, trackColor = palette.tile)
                }
                Text("创建于 ${personaDate(profile.createdAt)}", color = palette.secondary, fontSize = 11.sp)
                HorizontalDivider(color = palette.border)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    PersonaTextAction("查看档案", { onOpen(profile.id) }, Modifier.weight(1f), enabled = !busy)
                    PersonaTextAction("重命名", { onRename(profile) }, Modifier.weight(1f).testTag("persona-rename-${profile.id}"),
                        enabled = !busy, icon = Icons.Outlined.DriveFileRenameOutline)
                    PersonaTextAction("删除", { onDelete(profile) }, Modifier.weight(1f).testTag("persona-delete-${profile.id}"),
                        enabled = !busy, icon = Icons.Outlined.DeleteOutline, destructive = true)
                }
            }
        }
    }
}

@Composable
internal fun PersonaCreateDialog(
    imported: PersonaImportedWork?, busy: Boolean, onPick: () -> Unit,
    onDismiss: () -> Unit, onCreate: (String, String, String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var title by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf("NOVEL") }
    var suggestedName by rememberSaveable { mutableStateOf("") }
    val palette = rememberStyleSettingsPalette()
    LaunchedEffect(imported?.fileName) {
        imported?.let { work ->
            val suggestion = personaFileBaseName(work.fileName)
            if (name.isBlank() || name == suggestedName) name = suggestion
            if (title.isBlank() || title == suggestedName) title = suggestion
            suggestedName = suggestion
        }
    }
    PersonaDialog(
        title = "新建创作人格档案", subtitle = "导入作品，建立独立的创作档案", icon = Icons.Outlined.Description,
        onDismiss = onDismiss, busy = busy, confirmText = "创建档案", confirmTag = "persona-confirm-create",
        confirmEnabled = name.isNotBlank() && title.isNotBlank() && imported != null,
        onConfirm = { onCreate(name.trim(), title.trim(), type) }
    ) {
        PersonaSectionHeading("作品信息", "支持 TXT、EPUB 和 DOCX 格式")
        PersonaActionButton(if (imported == null) "选择作品文件" else "重新选择作品", onPick,
            Modifier.fillMaxWidth().testTag("persona-pick-file"), enabled = !busy, icon = Icons.Outlined.FileUpload, secondary = true)
        if (busy) {
            Row(Modifier.fillMaxWidth().background(palette.tile, RoundedCornerShape(10.dp)).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), color = palette.accent, strokeWidth = 2.dp)
                Text("正在读取或保存作品…", color = palette.secondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
            }
        }
        imported?.let { work ->
            Column(Modifier.fillMaxWidth().background(palette.page, RoundedCornerShape(10.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CheckCircle, null, Modifier.size(18.dp), tint = palette.accent)
                    Text(work.fileName, color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
                Text("已提取 ${personaNumber(work.text.length)} 字符 · 创建后可查看章节和场景", color = palette.secondary, fontSize = 11.sp, lineHeight = 18.sp)
                HorizontalDivider(color = palette.border)
                Text(work.text.take(240), color = palette.secondary, fontSize = 12.sp, lineHeight = 20.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
        }
        PersonaTextField(name, { name = it }, "档案名称", Modifier.testTag("persona-new-name"), enabled = !busy)
        PersonaTextField(title, { title = it }, "作品名称", Modifier.testTag("persona-new-title"), enabled = !busy)
        Text("作品类型", color = palette.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("NOVEL", "ESSAY", "OTHER").forEach { option ->
                val selected = type == option
                Text(personaWorkType(option), color = if (selected) palette.accent else palette.secondary,
                    fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                        .background(if (selected) palette.tile else palette.page)
                        .selectable(selected, enabled = !busy, role = Role.RadioButton) { type = option }
                        .padding(vertical = 14.dp, horizontal = 6.dp))
            }
        }
        PersonaNotice("创建档案只在本机保存原文。点击“开始分析”并确认模型后，才会发送作品内容进行分析。")
    }
}

@Composable
internal fun PersonaRenameDialog(currentName: String, busy: Boolean, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by rememberSaveable(currentName) { mutableStateOf(currentName) }
    PersonaDialog(title = "重命名档案", subtitle = "为这部作品设置更易辨认的名称", icon = Icons.Outlined.DriveFileRenameOutline,
        onDismiss = onDismiss, busy = busy, confirmText = "保存", confirmEnabled = name.isNotBlank(),
        onConfirm = { onConfirm(name.trim()) }) {
        PersonaTextField(name, { name = it }, "档案名称", Modifier.testTag("persona-rename-name"), enabled = !busy)
    }
}

@Composable
internal fun PersonaConfirmation(
    title: String, message: String, confirmText: String, busy: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit,
    destructive: Boolean = false
) {
    val palette = rememberStyleSettingsPalette()
    PersonaDialog(title = title, onDismiss = onDismiss, busy = busy,
        icon = if (destructive) Icons.Outlined.DeleteOutline else Icons.Outlined.Info,
        confirmText = confirmText, onConfirm = onConfirm, destructive = destructive) {
        Text(message, color = palette.secondary, fontSize = 14.sp, lineHeight = 24.sp)
        if (destructive) PersonaNotice("删除后无法恢复，请确认已保存需要保留的内容。", error = true)
    }
}

@Composable
internal fun PersonaErrorDialog(error: String?, onDismiss: () -> Unit) {
    if (error != null) PersonaDialog(
        title = "操作未完成", subtitle = "请检查后重试", icon = Icons.Outlined.ErrorOutline,
        onDismiss = onDismiss, confirmText = "知道了", onConfirm = onDismiss, dismissText = null
    ) { PersonaNotice(error, error = true) }
}

internal fun personaFileBaseName(fileName: String): String = fileName.substringBeforeLast('.').trim().ifBlank { "未命名作品" }
internal fun personaDate(value: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(value))
internal fun personaNumber(value: Int): String = String.format(Locale.getDefault(), "%,d", value)
internal fun personaWorkType(value: String): String = when (value) { "NOVEL" -> "小说"; "ESSAY" -> "散文"; else -> "其他" }
internal fun personaStatus(value: String): String = when (value) {
    "CREATED" -> "待分析"; "IMPORTING" -> "导入中"; "PARSING" -> "识别章节与场景"
    "ANALYZING_SCENES" -> "场景素材整理中"; "ANALYZING_WORK" -> "章节整理中"
    "EXTRACTING_RULES", "VERIFYING" -> "章节整理中"; "COMPOSING_PERSONA" -> "人格提炼中"
    "COMPLETED", "SUCCESS", "ANALYZED" -> "分析完成"; "PAUSED" -> "已暂停"; "FAILED" -> "分析失败"; "CANCELLED" -> "已取消"
    "PENDING" -> "待处理"; "ANALYZING" -> "处理中"; "ACTIVE" -> "已认可"; "UNCONFIRMED" -> "待确认"; "REJECTED" -> "不认可"
    else -> value
}
