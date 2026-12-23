package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.frostedBackdrop
import com.lianwenqi.app.ui.theme.overlayColor
import androidx.compose.foundation.border
import com.lianwenqi.app.ui.theme.decorativeBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Schema
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.data.VectorizeProgress
import com.lianwenqi.app.data.entity.BookGroup
import com.lianwenqi.app.ui.components.BookCover

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MemoryProgressPage(
    title: String,
    subtitle: String,
    palette: MemorySettingsPalette,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Scaffold(
        containerColor = palette.page,
        topBar = {
            TopAppBar(
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(title, color = palette.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(subtitle, color = palette.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = palette.title)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.page, scrolledContainerColor = palette.page)
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), content = content)
    }
}

/** 与 AI 聊天选书弹窗相同的横向标签；分组名称完整展示，超出屏幕可左右滑动。 */
@Composable
internal fun MemoryProgressGroups(
    groups: List<BookGroup>,
    selectedId: Long?,
    scrollState: ScrollState,
    palette: MemorySettingsPalette,
    onSelect: (Long?) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(scrollState).selectableGroup()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        @Composable
        fun GroupPill(label: String, id: Long?) {
            val selected = selectedId == id
            val shape = RoundedCornerShape(12.dp)
            Box(
                Modifier.clip(shape)
                    .background(if (selected) palette.accentSoft else palette.card)
                    .border(1.dp, if (selected) palette.accent.copy(alpha = 0.28f) else palette.border.decorativeBorder(), shape)
                    .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(id) })
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = if (selected) palette.accent else palette.muted, fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, softWrap = false)
            }
        }
        GroupPill("全部书籍", null)
        GroupPill("未分组", -1L)
        groups.forEach { GroupPill(it.name, it.id) }
    }
}

@Composable
internal fun MemoryProgressSummary(
    total: Int,
    done: Int,
    outdated: Int,
    caption: String,
    palette: MemorySettingsPalette
) {
    val fraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
    MemorySettingsCard(palette) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(palette.accentSoft), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Schema, null, tint = palette.accent, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("正文向量化", color = palette.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(caption, color = palette.muted, fontSize = 11.sp, lineHeight = 16.sp)
            }
            Text("${(fraction * 100).toInt()}%", color = palette.accent, fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
        }
        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = palette.accent, trackColor = palette.accentSoft)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("已完成 $done / $total 章", color = palette.title, fontSize = 12.sp)
            Text(if (outdated > 0) "$outdated 章需更新" else "待处理 ${(total - done).coerceAtLeast(0)} 章",
                color = if (outdated > 0) appColors.warning else palette.muted, fontSize = 12.sp)
        }
    }
}

@Composable
internal fun MemoryProgressBookCard(
    item: BookMemoryProgress,
    groupName: String,
    busy: Boolean,
    running: Boolean,
    palette: MemorySettingsPalette,
    onOpen: () -> Unit,
    onUpdate: () -> Unit,
    onRebuild: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    val fraction = if (item.totalChapters > 0) (item.doneChapters.toFloat() / item.totalChapters).coerceIn(0f, 1f) else 0f
    val status = when {
        running -> "向量化中"
        item.totalChapters == 0 -> "暂无正文"
        item.outdatedChapters > 0 -> "需要更新"
        item.doneChapters == item.totalChapters -> "已完成"
        item.doneChapters > 0 -> "待继续"
        else -> "未向量化"
    }
    val statusColor = when {
        running -> palette.accent
        item.outdatedChapters > 0 -> appColors.warning
        fraction == 1f -> palette.accent
        else -> palette.muted
    }
    Column(Modifier.fillMaxWidth().clip(shape).frostedBackdrop().background(palette.card)
        .border(1.dp, if (running) palette.accent.copy(alpha = 0.4f) else palette.border.decorativeBorder(), shape)) {
        Column(Modifier.fillMaxWidth().clickable(enabled = !busy, role = Role.Button, onClickLabel = "查看章节进度", onClick = onOpen)
            .padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                BookCover(item.book, modifier = Modifier.size(width = 40.dp, height = 55.dp), cornerRadius = 6.dp, titleSize = 8)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(item.book.title, color = palette.title, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(groupName, color = palette.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = palette.muted, modifier = Modifier.size(18.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("已完成 ${item.doneChapters} / ${item.totalChapters} 章", color = palette.muted, fontSize = 12.sp)
                Text(status, color = statusColor, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                color = palette.accent, trackColor = palette.accentSoft)
            val lastChapter = listOf(item.lastVolumeTitle, item.lastChapterTitle).filter { it.isNotBlank() }.joinToString(" · ")
            Text(
                when {
                    item.totalChapters == 0 -> "添加正文后即可建立记忆"
                    item.outdatedChapters > 0 -> "${item.outdatedChapters} 章正文已修改，更新后可检索最新内容"
                    lastChapter.isNotBlank() -> "最近完成：$lastChapter"
                    else -> "尚未建立正文记忆"
                },
                color = palette.muted, fontSize = 11.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
        HorizontalDivider(color = palette.border)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onRebuild, enabled = !busy && item.totalChapters > 0, modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                shape = RoundedCornerShape(9.dp), border = uiBorderStroke(1.dp, palette.border),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.muted)
            ) {
                Icon(Icons.Outlined.Schema, null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("重新向量化", fontSize = 11.sp, maxLines = 1)
            }
            Button(
                onClick = onUpdate, enabled = !busy && item.totalChapters > 0, modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                shape = RoundedCornerShape(9.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accentSoft, contentColor = palette.accent)
            ) {
                Icon(Icons.Filled.Sync, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text("更新向量化", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun MemoryProgressStatus(progress: VectorizeProgress?, palette: MemorySettingsPalette) {
    if (progress == null) return
    val error = progress.error
    val color = if (error == null) palette.accent else MaterialTheme.colorScheme.error
    MemorySettingsCard(palette) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (error == null) CircularProgressIndicator(Modifier.size(16.dp), color = color, strokeWidth = 2.dp)
            else Icon(Icons.Outlined.Info, null, tint = color, modifier = Modifier.size(18.dp))
            Text(if (error == null) "正在向量化" else "向量化遇到问题", color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("${progress.done} / ${progress.total} 章", color = palette.muted, fontSize = 11.sp)
        }
        val where = listOf(progress.volumeTitle, progress.chapterTitle).filter { it.isNotBlank() }.joinToString(" · ")
        Text(where.ifBlank { "正在准备正文，请稍候…" }, color = palette.muted, fontSize = 12.sp, lineHeight = 18.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (progress.total > 0) {
            LinearProgressIndicator(progress = { (progress.done.toFloat() / progress.total).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)), color = color, trackColor = palette.accentSoft)
        }
        if (error != null) Text(error, color = color, fontSize = 11.sp, lineHeight = 17.sp)
    }
}

@Composable
internal fun MemoryProgressEmpty(title: String, description: String, palette: MemorySettingsPalette) {
    MemorySettingsCard(palette) {
        Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(palette.accentSoft), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = palette.accent, modifier = Modifier.size(24.dp))
            }
            Text(title, color = palette.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(description, color = palette.muted, fontSize = 12.sp, lineHeight = 18.sp)
        }
    }
}

@Composable
internal fun MemoryProgressHint(text: String, palette: MemorySettingsPalette) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Icon(Icons.Outlined.Info, null, tint = palette.muted, modifier = Modifier.size(15.dp))
        Text(text, color = palette.muted, fontSize = 11.sp, lineHeight = 17.sp)
    }
}

@Composable
internal fun MemoryChapterRow(chapter: ChapterMemoryStatus, enabled: Boolean, palette: MemorySettingsPalette, onClick: () -> Unit) {
    val done = chapter.vectorized && !chapter.outdated
    val color = when {
        chapter.outdated -> appColors.warning
        done -> palette.accent
        else -> palette.muted
    }
    Row(Modifier.fillMaxWidth().background(palette.card).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(if (done) Icons.Outlined.CheckCircle else Icons.Filled.Sync, null, tint = color, modifier = Modifier.size(17.dp))
        Text(chapter.title, color = palette.title, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f),
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(when { chapter.outdated -> "需要更新"; done -> "已向量化"; else -> "未向量化" },
            color = color, fontSize = 10.sp, modifier = Modifier.clip(RoundedCornerShape(6.dp))
                .background(color.copy(alpha = 0.08f)).padding(horizontal = 7.dp, vertical = 5.dp))
    }
}

@Composable
internal fun MemoryProgressConfirmation(title: String, text: String, palette: MemorySettingsPalette, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = overlayColor(palette.card),
        shape = RoundedCornerShape(16.dp),
        icon = { Icon(Icons.Outlined.Schema, null, tint = palette.accent) },
        title = { Text(title, color = palette.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
        text = { Text(text, color = palette.muted, fontSize = 13.sp, lineHeight = 21.sp) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("确定", color = palette.accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = palette.muted) } }
    )
}
