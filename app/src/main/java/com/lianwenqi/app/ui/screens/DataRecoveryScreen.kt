package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.frostedBackdrop
import com.lianwenqi.app.ui.theme.surfaceElevation
import com.lianwenqi.app.ui.theme.decorativeBorder
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import com.lianwenqi.app.ui.theme.appPalette
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.data.BackupBook
import com.lianwenqi.app.data.BackupBookContentSections
import com.lianwenqi.app.data.BackupPayload
import com.lianwenqi.app.data.BackupSections
import com.lianwenqi.app.data.BackupStyleSelection
import com.lianwenqi.app.data.entity.StyleSourceType
import com.lianwenqi.app.data.RestoreResult
import com.lianwenqi.app.ui.appViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataRecoveryScreen(onBack: () -> Unit) {
    val vm = appViewModel { BackupRestoreViewModel(it) }
    val nightMode by vm.nightMode.collectAsState()
    val palette = appPalette(nightMode)
    val colors = remember(palette) { BackupPageColors(palette) }
    val context = LocalContext.current

    val payload = vm.recoveryPayload
    val conflicts = vm.recoveryConflicts
    var selectedSections by vm::recoverySections
    var selectedBookTitles by vm::recoveryBookTitles
    var selectedStyleIndexes by vm::recoveryStyleIndexes
    var styleQuery by rememberSaveable(payload?.exportedAt) { mutableStateOf("") }
    val busy = vm.busyText != null
    var showConflictDialog by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = showConflictDialog) { showConflictDialog = false }
    BackHandler(enabled = busy) { }

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            vm.inspectBackup(uri) { result ->
                result.onFailure {
                    Toast.makeText(context, "读取备份失败：${it.message ?: "文件无效"}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun runRestore(overwrite: Boolean) {
        val source = payload ?: return
        val titles = selectedBookTitles
        val restoreSections = selectedSections
        vm.restoreBackup(source, overwrite, restoreSections, titles, selectedStyleIndexes) { result ->
            result.onSuccess { summary ->
                Toast.makeText(context, restoreResultMessage(summary, restoreSections), Toast.LENGTH_LONG).show()
                vm.clearRecovery()
            }.onFailure {
                Toast.makeText(context, "恢复失败：${it.message ?: "操作未完成"}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val sectionAvailable = payload?.let(vm::sectionsOf).orEmpty()
    val selectedConflictTitles = conflicts.filter { it in selectedBookTitles }
    val selectedBookCount = payload?.books?.count { it.title.trim() in selectedBookTitles } ?: 0
    val requiredStyleIndexes = payload?.let {
        BackupStyleSelection.requiredForBooks(it, selectedSections, selectedBookTitles)
    }.orEmpty()
    val effectiveStyleIndexes = payload?.let {
        BackupStyleSelection.restoreIndexes(it, selectedSections, selectedBookTitles, selectedStyleIndexes)
    }.orEmpty()
    val selectedStyleProfileCount = effectiveStyleIndexes.size
    val allStylesSelected = payload?.styleProfiles?.indices?.let { indexes ->
        indexes.any() && indexes.all { it in selectedStyleIndexes }
    } ?: false
    val allBookNames = payload?.books?.map { it.title.trim() }?.filter { it.isNotBlank() }.orEmpty()
    val allBooksSelected = allBookNames.isNotEmpty() && allBookNames.all { it in selectedBookTitles }
    val canRestore = payload != null && selectedSections.isNotEmpty() &&
        (BackupSections.PROMPTS in selectedSections || BackupSections.SETTINGS in selectedSections ||
            (BackupSections.BOOKS in selectedSections && selectedBookCount > 0) ||
            (BackupSections.STYLES in selectedSections && selectedStyleProfileCount > 0)) &&
        !busy

    Scaffold(
        containerColor = colors.canvas,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("数据恢复", fontWeight = FontWeight.Bold, fontSize = 19.sp)
                        Text("检查备份后再选择恢复内容", color = colors.muted, fontSize = 11.sp, lineHeight = 15.sp)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !busy) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = colors.text)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.canvas, titleContentColor = colors.text)
            )
        },
        bottomBar = {
            Surface(color = colors.surface, shadowElevation = surfaceElevation(12.dp), tonalElevation = 2.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 18.dp, vertical = 12.dp)) {
                    Text(
                        if (payload == null) "先选择一个本应用生成的 ZIP 备份文件" else "已选 ${selectedSections.size} 类内容 · ${if (BackupSections.BOOKS in selectedSections) "$selectedBookCount 本书" else "不恢复书籍"} · $selectedStyleProfileCount 个文风方案",
                        color = colors.muted, fontSize = 11.sp, modifier = Modifier.padding(bottom = 9.dp)
                    )
                    Button(
                        onClick = {
                            if (BackupSections.BOOKS in selectedSections && selectedConflictTitles.isNotEmpty()) showConflictDialog = true
                            else runRestore(overwrite = false)
                        },
                        enabled = canRestore,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = appColors.onAccent)
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = appColors.onAccent, strokeWidth = 2.dp)
                        else Icon(Icons.Outlined.CloudDownload, contentDescription = null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(vm.busyText ?: "开始恢复", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            item {
                RecoveryPickerCard(
                    colors = colors,
                    loaded = payload != null,
                    busy = busy,
                    onPick = {
                        openLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                    }
                )
            }
            payload?.let { loaded ->
                item { BackupManifestCard(loaded, colors) }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        BackupSectionHeading("恢复内容", "只会处理此备份实际包含的项目", colors)
                        if (BackupSections.BOOKS in sectionAvailable) {
                            RecoverySectionRow(
                                title = "书籍内容",
                                description = "${loaded.books.size} 本书 · ${bookContentDescription(loaded)} · 关联文风随书恢复",
                                icon = Icons.AutoMirrored.Outlined.MenuBook,
                                checked = BackupSections.BOOKS in selectedSections,
                                colors = colors,
                                onCheckedChange = { selectedSections = selectedSections.toggle(BackupSections.BOOKS, it) }
                            )
                        }
                        if (BackupSections.STYLES in sectionAvailable) {
                            RecoverySectionRow(
                                title = "文风方案",
                                description = "${loaded.styleProfiles.size} 个方案，可单独勾选恢复",
                                icon = Icons.Outlined.AutoAwesome,
                                checked = BackupSections.STYLES in selectedSections,
                                colors = colors,
                                onCheckedChange = { selectedSections = selectedSections.toggle(BackupSections.STYLES, it) }
                            )
                        }
                        if (BackupSections.PROMPTS in sectionAvailable) {
                            RecoverySectionRow(
                                title = "提示词库",
                                description = "${loaded.prompts.size} 条提示词",
                                icon = Icons.Outlined.AutoAwesome,
                                checked = BackupSections.PROMPTS in selectedSections,
                                colors = colors,
                                onCheckedChange = { selectedSections = selectedSections.toggle(BackupSections.PROMPTS, it) }
                            )
                        }
                        if (BackupSections.SETTINGS in sectionAvailable) {
                            RecoverySectionRow(
                                title = "系统设置",
                                description = "${loaded.settings.size} 项偏好设置",
                                icon = Icons.Outlined.Settings,
                                checked = BackupSections.SETTINGS in selectedSections,
                                colors = colors,
                                onCheckedChange = { selectedSections = selectedSections.toggle(BackupSections.SETTINGS, it) }
                            )
                        }
                    }
                }
                if ((BackupSections.STYLES in selectedSections || requiredStyleIndexes.isNotEmpty()) && loaded.styleProfiles.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BackupSectionHeading("选择文风方案", "已选 $selectedStyleProfileCount / ${loaded.styleProfiles.size} 个", colors, Modifier.weight(1f))
                                if (BackupSections.STYLES in selectedSections) TextButton(onClick = {
                                    selectedStyleIndexes = if (allStylesSelected) emptySet() else loaded.styleProfiles.indices.toSet()
                                }) { Text(if (allStylesSelected) "清空" else "全选", color = colors.accent, fontSize = 12.sp) }
                            }
                            BackupSearchField(styleQuery, { styleQuery = it }, colors, placeholder = "搜索文风方案")
                            Text("同名方案复用本机已有结果，不覆盖；所选书籍关联的方案随书恢复。", color = colors.muted, fontSize = 10.sp, lineHeight = 15.sp)
                        }
                    }
                    val visibleStyles = loaded.styleProfiles.withIndex().filter { (index, profile) ->
                        (BackupSections.STYLES in selectedSections || index in requiredStyleIndexes) &&
                            profile.name.contains(styleQuery.trim(), ignoreCase = true)
                    }
                    if (visibleStyles.isEmpty()) {
                        item { WarningCard(colors, "没有匹配的文风方案", warning = false) }
                    }
                    items(visibleStyles, key = { "restore-style-${it.index}" }) { (index, profile) ->
                        BackupStyleProfileRow(
                            name = profile.name,
                            description = listOf(StyleSourceType.fromKey(profile.sourceType).label, profile.modelName)
                                .filter { it.isNotBlank() }.joinToString(" · "),
                            checked = index in effectiveStyleIndexes,
                            requiredLabel = if (index in requiredStyleIndexes) "随书恢复" else null,
                            colors = colors,
                            onCheckedChange = { checked ->
                                selectedStyleIndexes = if (checked) selectedStyleIndexes + index else selectedStyleIndexes - index
                            }
                        )
                    }
                }
                if (BackupSections.BOOKS in selectedSections && loaded.books.isNotEmpty()) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BackupSectionHeading("选择书籍", "勾选要恢复的书", colors, modifier = Modifier.weight(1f))
                            TextButton(
                                onClick = {
                                    selectedBookTitles = if (allBooksSelected) emptySet() else allBookNames.toSet()
                                }
                            ) {
                                Text(if (allBooksSelected) "清空" else "全选", color = colors.accent, fontSize = 12.sp)
                            }
                        }
                    }
                    itemsIndexed(loaded.books, key = { index, book -> "restore-$index-${book.title}" }) { _, book ->
                        RecoveryBookRow(
                            book = book,
                            conflict = book.title.trim() in conflicts,
                            checked = book.title.trim() in selectedBookTitles,
                            colors = colors,
                            onCheckedChange = { checked ->
                                val title = book.title.trim()
                                selectedBookTitles = if (checked) selectedBookTitles + title else selectedBookTitles - title
                            }
                        )
                    }
                }
                if (BackupSections.BOOKS in selectedSections && selectedConflictTitles.isNotEmpty()) {
                    item {
                        WarningCard(
                            colors,
                            "${selectedConflictTitles.size} 本书与当前书架同名。你可以跳过这些书，或明确确认后整本覆盖。",
                            warning = true
                        )
                    }
                }
                if (BackupSections.BOOKS in selectedSections && !hasFullBookContent(loaded)) {
                    item {
                        WarningCard(
                            colors,
                            "这是部分内容备份。覆盖同名书会整本替换原书；备份未包含的正文、梗概或大纲将无法从本文件恢复。",
                            warning = true
                        )
                    }
                }
            }
        }
    }

    if (showConflictDialog && payload != null) {
        AlertDialog(
            onDismissRequest = { showConflictDialog = false },
            title = { Text("处理同名书籍") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("备份中有 ${selectedConflictTitles.size} 本书与当前书架同名。")
                    Text(
                        "覆盖会整本替换原书；若这是部分备份，未包含的大纲、梗概或正文内容将为空。",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showConflictDialog = false; runRestore(overwrite = true) }) {
                    Text("确认覆盖")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { showConflictDialog = false; runRestore(overwrite = false) }) { Text("跳过同名") }
                    TextButton(onClick = { showConflictDialog = false }) { Text("取消") }
                }
            }
        )
    }
}

@Composable
private fun RecoveryPickerCard(colors: BackupPageColors, loaded: Boolean, busy: Boolean, onPick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).frostedBackdrop().background(colors.soft)
            .border(1.dp, colors.accent.copy(alpha = 0.16f), RoundedCornerShape(16.dp)).padding(15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(43.dp).clip(RoundedCornerShape(13.dp)).background(colors.surface), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.FolderZip, contentDescription = null, tint = colors.accent, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(if (loaded) "更换备份文件" else "选择备份文件", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(if (busy) "正在检查清单和封面附件…" else "ZIP 内只会读取本应用支持的数据清单", color = colors.muted, fontSize = 10.sp, lineHeight = 14.sp)
        }
        OutlinedButton(onClick = onPick, enabled = !busy, shape = RoundedCornerShape(11.dp), contentPadding = PaddingValues(horizontal = 11.dp, vertical = 8.dp)) {
            Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(if (loaded) "更换" else "浏览", fontSize = 11.sp)
        }
    }
}

@Composable
private fun BackupManifestCard(payload: BackupPayload, colors: BackupPageColors) {
    val time = remember(payload.exportedAt) {
        runCatching { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(payload.exportedAt)) }
            .getOrDefault("未知时间")
    }
    Card(Modifier.frostedBackdrop(14.dp), colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                Text("备份文件已通过检查", color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            HorizontalDivider(color = colors.border)
            Text("导出时间：$time", color = colors.muted, fontSize = 11.sp)
            Text("应用版本：${payload.appVersion.ifBlank { "旧版本备份" }} · 文件格式 ${payload.format}", color = colors.muted, fontSize = 11.sp)
            val coverCount = payload.books.count { it.coverImageEntry != null }
            if (coverCount > 0) Text("含 $coverCount 张导入封面图片", color = colors.accent, fontSize = 11.sp)
        }
    }
}

@Composable
private fun RecoverySectionRow(
    title: String,
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    checked: Boolean,
    colors: BackupPageColors,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
            .frostedBackdrop()
            .background(if (checked) colors.selected else colors.surface)
            .border(1.dp, if (checked) colors.accent.copy(alpha = 0.3f) else colors.border.decorativeBorder(), RoundedCornerShape(13.dp))
            .clickable(role = Role.Checkbox) { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(colors.soft), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(19.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(description, color = colors.muted, fontSize = 10.sp, lineHeight = 14.sp)
        }
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun RecoveryBookRow(
    book: BackupBook,
    conflict: Boolean,
    checked: Boolean,
    colors: BackupPageColors,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).frostedBackdrop().background(colors.surface)
            .border(1.dp, if (conflict) MaterialTheme.colorScheme.error.copy(alpha = 0.45f) else colors.border.decorativeBorder(), RoundedCornerShape(13.dp))
            .clickable(role = Role.Checkbox) { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(book.title, color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${book.groupName.ifBlank { "未分组" }} · ${book.chapters.size} 章${if (conflict) " · 同名" else ""}", color = if (conflict) MaterialTheme.colorScheme.error else colors.muted, fontSize = 10.sp)
        }
        if (book.coverImageEntry != null) Icon(Icons.Outlined.Image, contentDescription = "含导入封面", tint = colors.accent, modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun WarningCard(colors: BackupPageColors, message: String, warning: Boolean) {
    val color = if (warning) appColors.warning else colors.muted
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).frostedBackdrop()
            .background(if (warning) color.copy(alpha = 0.09f) else colors.surface)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.CloudDownload, contentDescription = null, tint = color, modifier = Modifier.size(17.dp))
        Text(message, color = if (warning) colors.text else colors.muted, fontSize = 10.sp, lineHeight = 15.sp)
    }
}

private fun bookContentDescription(payload: BackupPayload): String {
    val included = payload.bookContentSections?.toSet() ?: BackupBookContentSections.all
    val names = buildList {
        if (BackupBookContentSections.OUTLINES in included) add("大纲")
        if (BackupBookContentSections.CHAPTER_SUMMARIES in included) add("章节梗概")
        if (BackupBookContentSections.VOLUME_SUMMARIES in included) add("卷梗概")
        if (BackupBookContentSections.CHAPTER_CONTENT in included) add("章节正文")
    }
    return names.ifEmpty { listOf("书籍基本信息") }.joinToString("、")
}

private fun hasFullBookContent(payload: BackupPayload): Boolean =
    (payload.bookContentSections?.toSet() ?: BackupBookContentSections.all).containsAll(BackupBookContentSections.all)

private fun restoreResultMessage(result: RestoreResult, sections: Set<String>): String {
    val details = buildList {
        if (BackupSections.BOOKS in sections) add("书籍新建 ${result.created} 本、覆盖 ${result.replaced} 本、跳过 ${result.skipped} 本")
        if (result.styleProfiles > 0) add("文风方案 ${result.styleProfiles} 个")
        if (result.prompts > 0) add("提示词 ${result.prompts} 条")
        if (result.settingsRestored > 0) add("设置 ${result.settingsRestored} 项")
    }
    return if (details.isEmpty()) "恢复完成" else "恢复完成：${details.joinToString("；")}"
}
