package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.frostedBackdrop
import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.surfaceElevation
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.components.revealOnIme
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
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
import com.lianwenqi.app.ui.theme.AppPalette
import com.lianwenqi.app.ui.theme.appPalette
import com.lianwenqi.app.data.BackupBookContentSections
import com.lianwenqi.app.data.BackupSections
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import com.lianwenqi.app.ui.appViewModel
import com.lianwenqi.app.util.ExportUtil

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataBackupScreen(onBack: () -> Unit) {
    val vm = appViewModel { BackupRestoreViewModel(it) }
    val books by vm.books.collectAsState()
    val groups by vm.groups.collectAsState()
    val styleProfiles by vm.styleProfiles.collectAsState()
    val analyzedStyles by vm.analyzedStyleProfiles.collectAsState()
    val nightMode by vm.nightMode.collectAsState()
    val context = LocalContext.current
    val palette = appPalette(nightMode)
    val colors = remember(palette) { BackupPageColors(palette) }

    var sections by rememberSaveable { mutableStateOf(BackupSections.all.toSet()) }
    var contentSections by rememberSaveable { mutableStateOf(BackupBookContentSections.all) }
    // null 表示默认全选；有手动操作后以 id 集合为准。
    var chosenBookIds by rememberSaveable { mutableStateOf<Set<Long>?>(null) }
    var chosenStyleIds by rememberSaveable { mutableStateOf<Set<Long>?>(null) }
    var styleQuery by rememberSaveable { mutableStateOf("") }
    var groupFilter by rememberSaveable { mutableStateOf<Long?>(null) }
    var groupMenuExpanded by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val busy = vm.busyText != null
    var pendingSelection by rememberSaveable { mutableStateOf<BackupExportSelection?>(null) }
    BackHandler(enabled = busy) { }

    val allBookIds = remember(books) { books.map { it.id }.toSet() }
    val selectedBookIds = chosenBookIds?.intersect(allBookIds) ?: allBookIds
    val filteredBooks = remember(books, groups, groupFilter, query) {
        val normalizedQuery = query.trim()
        books.filter { book ->
            val matchesGroup = when (groupFilter) {
                null -> true
                UNGROUPED_FILTER -> book.groupId == null
                else -> book.groupId == groupFilter
            }
            matchesGroup && (normalizedQuery.isEmpty() || book.title.contains(normalizedQuery, ignoreCase = true))
        }
    }
    val visibleBookIds = remember(filteredBooks) { filteredBooks.map { it.id }.toSet() }
    val allVisibleSelected = visibleBookIds.isNotEmpty() && visibleBookIds.all { it in selectedBookIds }
    val analyzedStyleIds = analyzedStyles.map { it.id }.toSet()
    val selectedIndependentStyleIds = chosenStyleIds?.intersect(analyzedStyleIds) ?: analyzedStyleIds
    val requiredStyleIds = if (BackupSections.BOOKS in sections) books
        .filter { it.id in selectedBookIds }.map { it.styleId }.filter { it > 0L }.toSet() else emptySet()
    val effectiveStyleIds = requiredStyleIds + if (BackupSections.STYLES in sections) selectedIndependentStyleIds else emptySet()
    val exportStyleCount = styleProfiles.count { it.id in effectiveStyleIds }
    val visibleStyles = (analyzedStyles + styleProfiles.filter { it.id in requiredStyleIds }).distinctBy { it.id }
        .filter { it.name.contains(styleQuery.trim(), ignoreCase = true) }
    val allIndependentStylesSelected = analyzedStyleIds.isNotEmpty() && analyzedStyleIds.all { it in selectedIndependentStyleIds }
    val selection = BackupExportSelection(
        sections = sections,
        bookIds = selectedBookIds,
        bookContentSections = contentSections,
        styleProfileIds = selectedIndependentStyleIds
    )
    val hasExportContent = BackupSections.PROMPTS in sections ||
        BackupSections.SETTINGS in sections ||
        (BackupSections.BOOKS in sections && selectedBookIds.isNotEmpty()) ||
        (BackupSections.STYLES in sections && selectedIndependentStyleIds.isNotEmpty())

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        val pending = pendingSelection
        pendingSelection = null
        if (uri != null && pending != null) {
            vm.saveBackupTo(uri, pending) { result ->
                result.onSuccess { count ->
                    Toast.makeText(context, "备份已保存（${if (BackupSections.BOOKS in pending.sections) count else 0} 本书${if (BackupSections.STYLES in pending.sections) " · ${pending.styleProfileIds.size} 个所选文风方案" else ""}）", Toast.LENGTH_LONG).show()
                }.onFailure {
                    Toast.makeText(context, "备份失败：${it.message ?: "写入失败"}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun share(selectionToShare: BackupExportSelection) {
        vm.createBackup(selectionToShare) { result ->
            result.onSuccess { file ->
                runCatching { ExportUtil.shareFile(context, file, "application/zip", "分享备份") }
                    .onFailure { Toast.makeText(context, "分享失败：${it.message ?: "无法打开分享面板"}", Toast.LENGTH_LONG).show() }
            }.onFailure {
                Toast.makeText(context, "备份失败：${it.message ?: "打包失败"}", Toast.LENGTH_LONG).show()
            }
        }
    }

    Scaffold(
        containerColor = colors.canvas,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("数据备份", fontWeight = FontWeight.Bold, fontSize = 19.sp)
                        Text("选择要带走的数据", color = colors.muted, fontSize = 11.sp, lineHeight = 15.sp)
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
                        "已选 ${sections.size} 类数据 · ${if (BackupSections.BOOKS in sections) "${selectedBookIds.size}/${books.size} 本书" else "不含书籍"} · $exportStyleCount 个文风方案",
                        color = colors.muted,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(bottom = 9.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { share(selection) },
                            enabled = hasExportContent && !busy,
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(13.dp),
                            border = uiBorderStroke(1.dp, colors.border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.accent)
                        ) {
                            if (busy) CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Outlined.Share, contentDescription = null, Modifier.size(18.dp))
                            Spacer(Modifier.width(7.dp))
                            Text("分享备份", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = {
                                pendingSelection = selection
                                saveLauncher.launch(vm.defaultBackupName())
                            },
                            enabled = hasExportContent && !busy,
                            modifier = Modifier.weight(1.25f).height(48.dp),
                            shape = RoundedCornerShape(13.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = appColors.onAccent)
                        ) {
                            Icon(Icons.Outlined.FileDownload, contentDescription = null, Modifier.size(18.dp))
                            Spacer(Modifier.width(7.dp))
                            Text("保存为 ZIP", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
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
                BackupInfoCard(colors)
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    BackupSectionHeading("备份内容", "提示词、偏好、书籍与文风方案可独立选择", colors)
                    BackupCheckCard(
                        title = "提示词库",
                        description = "模型提示词与快捷提示词",
                        icon = Icons.Outlined.AutoAwesome,
                        checked = BackupSections.PROMPTS in sections,
                        colors = colors,
                        onCheckedChange = { checked -> sections = sections.toggle(BackupSections.PROMPTS, checked) }
                    )
                    BackupCheckCard(
                        title = "系统设置",
                        description = "包含应用偏好，可能含向量接口密钥。分享前请取消勾选此项。",
                        icon = Icons.Outlined.Tune,
                        checked = BackupSections.SETTINGS in sections,
                        colors = colors,
                        onCheckedChange = { checked -> sections = sections.toggle(BackupSections.SETTINGS, checked) }
                    )
                    BackupCheckCard(
                        title = "文风方案",
                        description = "多选已保存的分析结果，也可单独备份",
                        icon = Icons.Outlined.AutoAwesome,
                        checked = BackupSections.STYLES in sections,
                        colors = colors,
                        onCheckedChange = { checked -> sections = sections.toggle(BackupSections.STYLES, checked) }
                    )
                    BackupCheckCard(
                        title = "书籍",
                        description = "按分组筛选书籍，关联的文风方案随书备份",
                        icon = Icons.AutoMirrored.Outlined.MenuBook,
                        checked = BackupSections.BOOKS in sections,
                        colors = colors,
                        onCheckedChange = { checked -> sections = sections.toggle(BackupSections.BOOKS, checked) }
                    )
                }
            }
            if (BackupSections.STYLES in sections) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BackupSectionHeading("选择文风方案", "已选 $exportStyleCount 个 · 关联方案随书携带", colors, Modifier.weight(1f))
                            TextButton(onClick = {
                                chosenStyleIds = if (allIndependentStylesSelected) emptySet() else analyzedStyleIds
                            }) { Text(if (allIndependentStylesSelected) "清空" else "全选", color = colors.accent, fontSize = 12.sp) }
                        }
                        BackupSearchField(styleQuery, { styleQuery = it }, colors, placeholder = "搜索文风方案")
                        Text("只保存分析结果与来源信息，不包含原始样本文本。", color = colors.muted, fontSize = 10.sp, lineHeight = 15.sp)
                    }
                }
                if (visibleStyles.isEmpty()) {
                    item { EmptyBooksCard(colors, if (analyzedStyles.isEmpty()) "暂无已分析并保存的文风方案" else "没有匹配的文风方案") }
                } else {
                    items(visibleStyles, key = { "style-${it.id}" }) { profile ->
                        val required = profile.id in requiredStyleIds
                        BackupStyleProfileRow(
                            name = profile.name,
                            description = listOf(profile.sourceTypeEnum.label, profile.modelName).filter { it.isNotBlank() }.joinToString(" · "),
                            checked = profile.id in effectiveStyleIds,
                            requiredLabel = if (required) "随书备份" else null,
                            colors = colors,
                            onCheckedChange = { checked ->
                                chosenStyleIds = if (checked) selectedIndependentStyleIds + profile.id else selectedIndependentStyleIds - profile.id
                            }
                        )
                    }
                }
            }
            if (BackupSections.BOOKS in sections) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        BackupSectionHeading("书籍内容", "未勾选的章节内容不会写入备份", colors)
                        BackupCheckCard(
                            title = "大纲",
                            description = "分类、字段模板与大纲条目",
                            icon = Icons.Outlined.Tune,
                            checked = BackupBookContentSections.OUTLINES in contentSections,
                            colors = colors,
                            onCheckedChange = { checked -> contentSections = contentSections.toggle(BackupBookContentSections.OUTLINES, checked) }
                        )
                        BackupCheckCard(
                            title = "章节梗概",
                            description = "每章保存的梗概文本",
                            icon = Icons.Outlined.AutoAwesome,
                            checked = BackupBookContentSections.CHAPTER_SUMMARIES in contentSections,
                            colors = colors,
                            onCheckedChange = { checked -> contentSections = contentSections.toggle(BackupBookContentSections.CHAPTER_SUMMARIES, checked) }
                        )
                        BackupCheckCard(
                            title = "章节正文",
                            description = "章节正文文本（通常占用空间较大）",
                            icon = Icons.Outlined.FolderZip,
                            checked = BackupBookContentSections.CHAPTER_CONTENT in contentSections,
                            colors = colors,
                            onCheckedChange = { checked -> contentSections = contentSections.toggle(BackupBookContentSections.CHAPTER_CONTENT, checked) }
                        )
                        BackupCheckCard(
                            title = "卷梗概",
                            description = "当前生效版本与最近归档版本",
                            icon = Icons.Outlined.CloudDownload,
                            checked = BackupBookContentSections.VOLUME_SUMMARIES in contentSections,
                            colors = colors,
                            onCheckedChange = { checked -> contentSections = contentSections.toggle(BackupBookContentSections.VOLUME_SUMMARIES, checked) }
                        )
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                BackupSectionHeading("选择书籍", "已选 ${selectedBookIds.size} / ${books.size} 本", colors)
                            }
                            Box {
                                OutlinedButton(
                                    onClick = { groupMenuExpanded = true },
                                    shape = RoundedCornerShape(11.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    border = uiBorderStroke(1.dp, colors.border),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.accent)
                                ) {
                                    Text(groupFilterLabel(groupFilter, groups), fontSize = 11.sp, maxLines = 1)
                                }
                                DropdownMenu(expanded = groupMenuExpanded, onDismissRequest = { groupMenuExpanded = false }, containerColor = overlayColor(androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer)) {
                                    DropdownMenuItem(
                                        text = { Text("全部分组") },
                                        onClick = { groupFilter = null; groupMenuExpanded = false }
                                    )
                                    groups.forEach { group ->
                                        DropdownMenuItem(
                                            text = { Text(group.name) },
                                            onClick = { groupFilter = group.id; groupMenuExpanded = false }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("未分组") },
                                        onClick = { groupFilter = UNGROUPED_FILTER; groupMenuExpanded = false }
                                    )
                                }
                            }
                        }
                        BackupSearchField(query, { query = it }, colors)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(
                                selected = allVisibleSelected,
                                onClick = {
                                    val base = selectedBookIds
                                    chosenBookIds = if (allVisibleSelected) base - visibleBookIds else base + visibleBookIds
                                },
                                label = { Text(if (allVisibleSelected) "取消当前筛选" else "全选当前筛选", fontSize = 11.sp) }
                            )
                            Text("${filteredBooks.size} 本", color = colors.muted, fontSize = 11.sp)
                        }
                    }
                }
                if (filteredBooks.isEmpty()) {
                    item {
                        EmptyBooksCard(colors, if (books.isEmpty()) "书架里还没有书籍" else "当前筛选下没有匹配书籍")
                    }
                } else {
                    items(filteredBooks, key = { it.id }) { book ->
                        BackupBookRow(
                            book = book,
                            groupName = groups.firstOrNull { it.id == book.groupId }?.name ?: "未分组",
                            checked = book.id in selectedBookIds,
                            colors = colors,
                            onCheckedChange = { checked ->
                                val base = selectedBookIds
                                chosenBookIds = if (checked) base + book.id else base - book.id
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun BackupStyleProfileRow(
    name: String,
    description: String,
    checked: Boolean,
    requiredLabel: String?,
    colors: BackupPageColors,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
            .frostedBackdrop()
            .background(if (checked) colors.selected else colors.surface)
            .border(1.dp, if (checked) colors.accent.copy(alpha = 0.3f) else colors.border.decorativeBorder(), RoundedCornerShape(13.dp))
            .toggleable(value = checked, enabled = requiredLabel == null, role = Role.Checkbox, onValueChange = onCheckedChange)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = requiredLabel == null)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(name, color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (description.isNotBlank()) Text(description, color = colors.muted, fontSize = 10.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (requiredLabel != null) Text(requiredLabel, color = colors.accent, fontSize = 10.sp)
    }
}

private const val UNGROUPED_FILTER = -1L

internal fun Set<String>.toggle(value: String, enabled: Boolean): Set<String> =
    if (enabled) this + value else this - value

@Composable
private fun BackupInfoCard(colors: BackupPageColors) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).frostedBackdrop().background(colors.soft)
            .border(1.dp, colors.accent.copy(alpha = 0.16f), RoundedCornerShape(16.dp)).padding(15.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier.size(43.dp).clip(RoundedCornerShape(13.dp)).background(colors.surface),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.FolderZip, contentDescription = null, tint = colors.accent, modifier = Modifier.size(22.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("备份 ZIP 未加密，请妥善保管", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                "内置封面只保存绘制参数；导入的封面图片会作为附件放入 ZIP。",
                color = colors.muted, fontSize = 11.sp, lineHeight = 17.sp
            )
        }
    }
}

@Composable
internal fun BackupSectionHeading(
    title: String,
    subtitle: String,
    colors: BackupPageColors,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = colors.muted, fontSize = 11.sp, lineHeight = 16.sp)
    }
}

@Composable
internal fun BackupCheckCard(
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
internal fun BackupSearchField(value: String, onValueChange: (String) -> Unit, colors: BackupPageColors, placeholder: String = "搜索书名") {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).frostedBackdrop().background(colors.surface)
            .uiBorder(1.dp, colors.border, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.muted, modifier = Modifier.size(18.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.revealOnIme().weight(1f),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.text, fontSize = 12.sp),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(placeholder, color = colors.muted, fontSize = 12.sp)
                inner()
            }
        )
    }
}

@Composable
private fun BackupBookRow(
    book: Book,
    groupName: String,
    checked: Boolean,
    colors: BackupPageColors,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).frostedBackdrop().background(colors.surface)
            .border(1.dp, if (checked) colors.accent.copy(alpha = 0.25f) else colors.border.decorativeBorder(), RoundedCornerShape(13.dp))
            .clickable(role = Role.Checkbox) { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(book.title, color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(groupName, color = colors.muted, fontSize = 10.sp, maxLines = 1)
        }
        if (!book.coverPath.isNullOrBlank()) {
            Icon(Icons.Outlined.Image, contentDescription = "含导入封面", tint = colors.accent, modifier = Modifier.size(17.dp))
        }
    }
}

@Composable
private fun EmptyBooksCard(colors: BackupPageColors, message: String) {
    Card(Modifier.frostedBackdrop(14.dp), colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.AutoMirrored.Outlined.MenuBook, contentDescription = null, tint = colors.muted, modifier = Modifier.size(26.dp))
            Spacer(Modifier.height(8.dp))
            Text(message, color = colors.muted, fontSize = 12.sp)
        }
    }
}

private fun groupFilterLabel(filter: Long?, groups: List<BookGroup>): String = when (filter) {
    null -> "全部分组"
    UNGROUPED_FILTER -> "未分组"
    else -> groups.firstOrNull { it.id == filter }?.name ?: "全部分组"
}

internal class BackupPageColors(palette: AppPalette) {
    val canvas = palette.page
    val surface = palette.surface
    val selected = palette.accentSoft
    val soft = palette.accentSoft
    val text = palette.text
    val muted = palette.muted
    val accent = palette.accent
    val border = palette.divider
}
