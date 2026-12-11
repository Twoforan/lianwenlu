package com.lianwenqi.app.creativepersona.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
            onRename = { renaming = it }, onDelete = { deleting = it }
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
            onConfirm = { vm.delete(profile.id) { deleting = null } }
        )
    }
    PersonaErrorDialog(error, vm::dismissError)
}

@Composable
internal fun CreativePersonaListContent(
    profiles: List<CreativePersonaProfile>, busy: Boolean, modifier: Modifier = Modifier,
    onCreate: () -> Unit, onOpen: (Long) -> Unit,
    onRename: (CreativePersonaProfile) -> Unit, onDelete: (CreativePersonaProfile) -> Unit
) {
    val palette = rememberStyleSettingsPalette()
    LazyColumn(
        modifier.fillMaxSize().testTag("persona-library"),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            PersonaHint("从作品提炼创作人格", "生成可直接交给模型创作小说、安排人物和情节的人格设定。每个档案对应一部作品，可查看原文与历史报告。")
        }
        item {
            Button(onCreate, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("persona-create")) {
                Icon(Icons.Default.Add, contentDescription = null)
                Text("新建创作人格档案")
            }
        }
        if (profiles.isEmpty()) item {
            PersonaHint("还没有创作人格档案", "导入 TXT、EPUB 或 DOCX 作品后，可以先查看章节和场景，再选择已配置模型开始分析。")
        }
        items(profiles, key = { it.id }) { profile ->
            PersonaCard {
                Column(
                    Modifier.fillMaxWidth().clickable(enabled = !busy) { onOpen(profile.id) }
                        .testTag("persona-profile-${profile.id}"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(profile.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                    Text("${profile.workTitle} · ${personaWorkType(profile.workType)}", color = palette.secondary)
                    Text("${profile.wordCount} 字 · ${profile.chapterCount} 章 · ${personaStatus(profile.status)}", color = palette.secondary, style = MaterialTheme.typography.bodySmall)
                    Text("创建于 ${personaDate(profile.createdAt)}", color = palette.secondary, style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton({ onOpen(profile.id) }, enabled = !busy) { Text("查看档案") }
                    TextButton({ onRename(profile) }, enabled = !busy, modifier = Modifier.testTag("persona-rename-${profile.id}")) { Text("重命名") }
                    TextButton({ onDelete(profile) }, enabled = !busy, modifier = Modifier.testTag("persona-delete-${profile.id}")) { Text("删除") }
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
    LaunchedEffect(imported?.fileName) {
        imported?.let { work ->
            val suggestion = personaFileBaseName(work.fileName)
            if (name.isBlank()) name = suggestion
            if (title.isBlank()) title = suggestion
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("新建创作人格档案") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, enabled = !busy, label = { Text("档案名称") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("persona-new-name"))
                OutlinedTextField(title, { title = it }, enabled = !busy, label = { Text("作品名称") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("persona-new-title"))
                Text("作品类型", style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    listOf("NOVEL", "ESSAY", "OTHER").forEach { option ->
                        Row(Modifier.weight(1f).clickable(enabled = !busy) { type = option }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(type == option, onClick = { type = option }, enabled = !busy)
                            Text(personaWorkType(option), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                OutlinedButton(onPick, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("persona-pick-file")) {
                    Text(if (imported == null) "导入 TXT / EPUB / DOCX" else "重新选择作品")
                }
                if (busy) { CircularProgressIndicator(); Text("正在读取或保存作品…") }
                imported?.let {
                    Text(it.fileName, fontWeight = FontWeight.Medium)
                    Text("已提取 ${it.text.length} 字符；创建后可查看章节和场景。", style = MaterialTheme.typography.bodySmall)
                    Text(it.text.take(240), maxLines = 5, style = MaterialTheme.typography.bodySmall)
                }
                Text("创建档案只在本机保存原文。点击“开始分析”并确认模型后，才会发送作品内容进行分析。", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton({ onCreate(name.trim(), title.trim(), type) }, enabled = !busy && name.isNotBlank() && title.isNotBlank() && imported != null, modifier = Modifier.testTag("persona-confirm-create")) { Text("创建档案") }
        },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text("取消") } }
    )
}

@Composable
internal fun PersonaRenameDialog(currentName: String, busy: Boolean, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by rememberSaveable(currentName) { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() }, title = { Text("重命名档案") },
        text = { OutlinedTextField(name, { name = it }, enabled = !busy, label = { Text("档案名称") }, singleLine = true, modifier = Modifier.testTag("persona-rename-name")) },
        confirmButton = { TextButton({ onConfirm(name.trim()) }, enabled = !busy && name.isNotBlank()) { Text("保存") } },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text("取消") } }
    )
}

@Composable
internal fun PersonaConfirmation(title: String, message: String, confirmText: String, busy: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() }, title = { Text(title) }, text = { Text(message) },
        confirmButton = { TextButton(onConfirm, enabled = !busy) { Text(confirmText) } },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text("取消") } }
    )
}

@Composable
internal fun PersonaErrorDialog(error: String?, onDismiss: () -> Unit) {
    if (error != null) AlertDialog(
        onDismissRequest = onDismiss, title = { Text("操作未完成") }, text = { Text(error) },
        confirmButton = { TextButton(onDismiss) { Text("知道了") } }
    )
}

internal fun personaFileBaseName(fileName: String): String = fileName.substringBeforeLast('.').trim().ifBlank { "未命名作品" }
internal fun personaDate(value: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(value))
internal fun personaWorkType(value: String): String = when (value) { "NOVEL" -> "小说"; "ESSAY" -> "散文"; else -> "其他" }
internal fun personaStatus(value: String): String = when (value) {
    "CREATED" -> "待分析"; "IMPORTING" -> "导入中"; "PARSING" -> "识别章节与场景"
    "ANALYZING_SCENES" -> "场景素材整理中"; "ANALYZING_WORK" -> "章节整理中"
    "EXTRACTING_RULES", "VERIFYING" -> "章节整理中"; "COMPOSING_PERSONA" -> "人格提炼中"
    "COMPLETED" -> "分析完成"; "PAUSED" -> "已暂停"; "FAILED" -> "分析失败"; "CANCELLED" -> "已取消"
    "PENDING" -> "待处理"; "ANALYZING" -> "处理中"; "ACTIVE" -> "已认可"; "UNCONFIRMED" -> "待确认"; "REJECTED" -> "不认可"
    else -> value
}
