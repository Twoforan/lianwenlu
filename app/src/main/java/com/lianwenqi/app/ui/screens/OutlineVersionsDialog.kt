package com.lianwenqi.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.data.OutlineEdit
import com.lianwenqi.app.data.OutlineSnapshot
import com.lianwenqi.app.data.OutlineVersionInfo
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.outlineCategoryLabel
import com.lianwenqi.app.data.mergeOutlineEdits
import com.lianwenqi.app.data.outlineDisplayName
import com.lianwenqi.app.data.outlineEdits
import com.lianwenqi.app.data.readableText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class VersionPreview(
    val info: OutlineVersionInfo,
    val saved: OutlineSnapshot,
    val current: OutlineSnapshot
)

private data class OriginalMerge(
    val original: OutlineVersionInfo,
    val target: OutlineSnapshot,
    val source: OutlineSnapshot,
    val edits: List<OutlineEdit>
)

private enum class VersionAction { RESTORE, REPLACE_ORIGINAL, DELETE }

private fun OutlineVersionInfo.timeLabel() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date(createdAt))

@Composable
internal fun OutlineVersionsDialog(book: Book, vm: BookDetailViewModel, shelfVm: BookshelfViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val list by vm.versionList.collectAsState(initial = null)
    val original = list?.firstOrNull { it.isOriginal }
    var preview by remember { mutableStateOf<VersionPreview?>(null) }
    var merge by remember { mutableStateOf<OriginalMerge?>(null) }
    var confirmation by remember { mutableStateOf<Pair<VersionAction, OutlineVersionInfo>?>(null) }
    var copy by remember { mutableStateOf<OutlineVersionInfo?>(null) }
    var naming by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun message(value: String) = Toast.makeText(context, value, Toast.LENGTH_SHORT).show()
    fun execute(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                block()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                message(error.message ?: "大纲版本操作失败，请重试")
            } finally {
                busy = false
            }
        }
    }
    fun open(info: OutlineVersionInfo) = execute {
        preview = VersionPreview(info, vm.versions.load(book.id, info.id), vm.versions.snapshot(book.id))
    }
    fun saveOriginal() = execute {
        vm.versions.saveOriginal(book.id, vm.versions.snapshot(book.id))
        message("已保存原始大纲")
    }
    VersionListDialog(
        book.title, list, busy, onDismiss = { if (!busy) onDismiss() }, onOpen = ::open,
        onSaveOriginal = ::saveOriginal, onManual = { naming = true },
        onDelete = { confirmation = VersionAction.DELETE to it }
    )
    preview?.let { view ->
        val info = view.info
        VersionPreviewDialog(
            view, busy, original != null, onDismiss = { if (!busy) preview = null },
            onCopy = { copy = info }, onRestore = { confirmation = VersionAction.RESTORE to info },
            onReplace = { confirmation = VersionAction.REPLACE_ORIGINAL to info },
            onMerge = {
                execute {
                    val base = checkNotNull(original) { "请先保存原始大纲" }
                    val target = vm.versions.load(book.id, base.id)
                    val source = if (info.isOriginal) vm.versions.snapshot(book.id) else view.saved
                    val changes = withContext(Dispatchers.Default) { outlineEdits(target, source) }
                    if (changes.isEmpty()) message("没有可补入的条目或字段")
                    else merge = OriginalMerge(base, target, source, changes)
                }
            }
        )
    }
    merge?.let { pending ->
        MergeDialog(pending.edits, busy, onDismiss = { if (!busy) merge = null }) { indexes ->
            execute {
                val merged = withContext(Dispatchers.Default) {
                    mergeOutlineEdits(pending.target, pending.source, pending.edits.filterIndexed { i, _ -> i in indexes })
                }
                vm.versions.saveOriginal(book.id, merged, pending.original.id)
                merge = null
                preview = null
                message("已补入 ${indexes.size} 项设定，当前大纲未改动")
            }
        }
    }
    if (naming) NameInputDialog("手动保存大纲版本", "", { naming = false }) { name ->
        naming = false
        execute {
            vm.versions.saveManual(book.id, name)
            message("已保存大纲版本")
        }
    }
    copy?.let { selected ->
        ShelfCopyBookDialog(book = book, vm = shelfVm, initialVersionId = selected.id, onDismiss = { copy = null })
    }
    confirmation?.let { (action, info) ->
        val title = when (action) {
            VersionAction.RESTORE -> "恢复为当前大纲？"
            VersionAction.REPLACE_ORIGINAL -> "用当前大纲覆盖原始大纲？"
            VersionAction.DELETE -> "删除这条历史版本？"
        }
        val detail = when (action) {
            VersionAction.RESTORE -> "当前大纲和分类模板将被替换，未保存的改动会丢失。正文、梗概、长期记忆和已有会话保持不变。"
            VersionAction.REPLACE_ORIGINAL -> "原始大纲将整体替换为当前设定，原有内容无法撤销。若只想更新部分字段，请选「补入设定」。"
            VersionAction.DELETE -> "删除后无法撤销。原始大纲、当前大纲、其他版本、正文和卷梗概均会保留。"
        }
        AlertDialog(
            onDismissRequest = { confirmation = null }, title = { Text(title) },
            text = { Text("${info.name}　${info.timeLabel()}\n\n$detail") },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("取消") } },
            confirmButton = {
                TextButton(onClick = {
                    confirmation = null
                    execute {
                        when (action) {
                            VersionAction.DELETE -> {
                                vm.versions.deleteHistory(book.id, info.id)
                                message("已删除这条历史版本")
                            }
                            VersionAction.RESTORE -> {
                                vm.restoreOutlineVersion(info.id, checkNotNull(preview).current)
                                preview = null
                                message("已恢复当前大纲")
                            }
                            VersionAction.REPLACE_ORIGINAL -> {
                                vm.versions.saveOriginal(book.id, vm.versions.snapshot(book.id), info.id)
                                preview = null
                                message("已替换原始大纲")
                            }
                        }
                    }
                }) {
                    Text(when (action) {
                        VersionAction.DELETE -> "确认删除"
                        VersionAction.RESTORE -> "确认恢复"
                        VersionAction.REPLACE_ORIGINAL -> "确认覆盖"
                    }, color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }
}

@Composable
internal fun VersionListDialog(
    title: String, records: List<OutlineVersionInfo>?, busy: Boolean,
    onDismiss: () -> Unit, onOpen: (OutlineVersionInfo) -> Unit, onSaveOriginal: () -> Unit,
    onManual: () -> Unit, onDelete: (OutlineVersionInfo) -> Unit
) {
    val colors = bookDetailColors()
    val original = records?.firstOrNull { it.isOriginal }
    val groups = remember(records) { records.orEmpty().filterNot { it.isOriginal }.groupBy { it.volumeId } }
    var expanded by remember { mutableStateOf(emptySet<Long?>()) }
    BookDetailWorkspaceDialog(
        "大纲版本", "$title · 写作使用当前大纲", onDismiss,
        footer = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.weight(1f)) { Text("关闭") }
                Button(onClick = onManual, enabled = !busy && records != null) { Text(if (busy) "处理中…" else "手动保存版本") }
            }
        }
    ) {
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) {
            if (records == null) {
                item { Text("正在读取大纲版本…", Modifier.padding(vertical = 18.dp)) }
                return@LazyColumn
            }
            item {
                VersionRow("原始大纲", original?.let { "${it.itemCount} 条 · ${it.timeLabel()}" }
                    ?: "尚未保存 · 点此将当前大纲存为原始大纲", !busy) {
                    if (original != null) onOpen(original) else onSaveOriginal()
                }
                HorizontalDivider(color = colors.divider)
                Text("历史版本", Modifier.padding(top = 16.dp, bottom = 4.dp), color = colors.secondary, fontSize = 13.sp)
                if (groups.isEmpty()) Text("暂无历史版本。卷压缩后，只有写入的大纲发生变化才会保存一版。",
                    Modifier.padding(vertical = 16.dp), color = colors.secondary, fontSize = 14.sp)
            }
            groups.forEach { (volume, versions) ->
                val show = volume in expanded
                item(key = "group-$volume") {
                    VersionRow(if (volume == null) "手动保存" else versions.first().name,
                        "${versions.size} 个版本", !busy, show) {
                        expanded = if (show) expanded - volume else expanded + volume
                    }
                }
                if (show) items(versions, key = { it.id }) { entry ->
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            VersionRow(if (volume == null) entry.name else "卷压缩 · ${entry.timeLabel()}",
                                (if (volume == null) entry.timeLabel() else entry.name) + " · ${entry.itemCount} 条", !busy) {
                                onOpen(entry)
                            }
                        }
                        IconButton(onClick = { onDelete(entry) }, enabled = !busy) {
                            Icon(Icons.Outlined.Delete, "删除版本 ${entry.name} ${entry.timeLabel()}", tint = colors.secondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VersionRow(title: String, detail: String, enabled: Boolean, expanded: Boolean = false, onClick: () -> Unit) {
    val colors = bookDetailColors()
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(detail, color = colors.secondary, fontSize = 12.sp, lineHeight = 18.sp)
        }
        Icon(if (expanded) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight, null, tint = colors.secondary)
    }
}

@Composable
private fun VersionPreviewDialog(
    view: VersionPreview, busy: Boolean, hasOriginal: Boolean, onDismiss: () -> Unit, onCopy: () -> Unit,
    onRestore: () -> Unit, onReplace: () -> Unit, onMerge: () -> Unit
) {
    val colors = bookDetailColors()
    val info = view.info
    val current = remember(view) { view.current.items.associateBy { it.id } }
    val groups = remember(view) { view.saved.items.groupBy { it.category } }
    val missing = remember(view) { (current.keys - view.saved.items.map { it.id }.toSet()).size }
    var expanded by remember(view) { mutableStateOf(emptySet<Long>()) }
    BookDetailWorkspaceDialog(info.name, "${info.timeLabel()} · ${info.itemCount} 条", onDismiss, footer = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("返回") }
            Button(onClick = onCopy, enabled = !busy) { Text("用这版开新书") }
        }
    }) {
        LazyColumn(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) {
            item {
                if (hasOriginal) TextButton(onClick = onMerge, enabled = !busy) {
                    Text(if (info.isOriginal) "从当前大纲补入设定" else "补入原始大纲")
                }
                if (info.isOriginal) TextButton(onClick = onReplace, enabled = !busy) { Text("用当前大纲覆盖原始大纲") }
                TextButton(onClick = onRestore, enabled = !busy && !view.saved.sameOutline(view.current)) { Text("恢复为当前大纲") }
                HorizontalDivider(color = colors.divider)
                Text(if (missing == 0) "点开条目查看此版内容" else "当前大纲另有 $missing 条设定，恢复后将移除。",
                    Modifier.padding(vertical = 8.dp), fontSize = 13.sp, color = colors.secondary)
            }
            groups.forEach { (category, entries) ->
                item { Text(outlineCategoryLabel(category), Modifier.padding(top = 10.dp), color = colors.accent, fontWeight = FontWeight.Bold) }
                items(entries, key = { it.id }) { item ->
                    val now = current[item.id]
                    val status = when {
                        now == null -> "仅此版有"
                        now.copy(updatedAt = item.updatedAt, sortOrder = item.sortOrder) == item -> "与当前一致"
                        else -> "与当前不同"
                    }
                    val show = item.id in expanded
                    Column {
                        VersionRow(outlineDisplayName(item.title, item.content), listOfNotNull(status, item.tag.takeIf { it.isNotBlank() },
                            "常驻".takeIf { item.pinned }, "可更新".takeIf { item.updatable }).joinToString(" · "), true, show) {
                            expanded = if (show) expanded - item.id else expanded + item.id
                        }
                        if (show) {
                            Text(item.readableText(), Modifier.padding(bottom = 12.dp), fontSize = 14.sp)
                            if (now != null && now.content != item.content) {
                                Text("当前大纲", color = colors.secondary, fontSize = 12.sp)
                                Text(now.readableText(), Modifier.padding(bottom = 12.dp), color = colors.secondary, fontSize = 14.sp)
                            }
                        }
                        HorizontalDivider(color = colors.divider)
                    }
                }
            }
        }
    }
}

@Composable
private fun MergeDialog(edits: List<OutlineEdit>, busy: Boolean, onDismiss: () -> Unit, onApply: (Set<Int>) -> Unit) {
    var selected by remember(edits) { mutableStateOf(emptySet<Int>()) }
    val colors = bookDetailColors()
    BookDetailWorkspaceDialog("补入原始大纲", "仅修改勾选的条目或字段，当前大纲和历史记录保持不变。", onDismiss, footer = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") }
            Button(onClick = { onApply(selected) }, enabled = !busy && selected.isNotEmpty()) { Text("确认补入 (${selected.size})") }
        }
    }) {
        LazyColumn(contentPadding = PaddingValues(horizontal = 18.dp)) {
            itemsIndexed(edits) { index, edit ->
                val checked = index in selected
                Row(Modifier.fillMaxWidth().toggleable(checked, enabled = !busy, role = Role.Checkbox) {
                    selected = if (it) selected + index else selected - index
                }.padding(vertical = 12.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Checkbox(checked, onCheckedChange = null)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val label = outlineDisplayName(edit.source.title, edit.source.content)
                        Text("${outlineCategoryLabel(edit.source.category)} · $label · ${edit.label}", fontWeight = FontWeight.SemiBold)
                        edit.before?.let { Text("原始　" + it.ifBlank { "（空）" }, color = colors.secondary, fontSize = 13.sp) }
                        Text("补入　" + edit.after.ifBlank { "（空）" }, fontSize = 14.sp)
                    }
                }
                HorizontalDivider(color = colors.divider)
            }
        }
    }
}
