package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ReaderNote
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.uiBorderStroke
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ReaderNoteList(
    notes: List<ReaderNote>,
    chapters: List<Chapter>,
    chapterNumbers: Map<Long, Int>,
    currentId: Long,
    descending: Boolean,
    onSelect: (ReaderNote) -> Unit,
    onEdit: (ReaderNote) -> Unit,
    onDelete: (ReaderNote) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = readerChromeColors()
    val chapterById = remember(chapters) { chapters.associateBy { it.id } }
    val ordered = remember(notes, chapterNumbers, descending) {
        val ascending = notes.sortedWith(
            compareBy<ReaderNote> { chapterNumbers[it.chapterId] ?: Int.MAX_VALUE }
                .thenBy { it.characterOffset }.thenBy { it.createdAt }.thenBy { it.id }
        )
        if (descending) ascending.asReversed() else ascending
    }
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 19.dp, end = 19.dp, top = 10.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (ordered.isEmpty()) {
            item(key = "empty-notes") {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("暂无笔记", color = colors.secondary, fontSize = 13.sp, lineHeight = 20.sp)
                    Text(
                        "长按正文选中文字，点击「笔记」添加标注", color = colors.secondary,
                        fontSize = 11.sp, lineHeight = 17.sp, textAlign = TextAlign.Center
                    )
                }
            }
        }
        items(ordered, key = { it.id }, contentType = { "note" }) { note ->
            val chapter = chapterById[note.chapterId]
            ReaderNoteCard(
                note = note,
                chapterTitle = chapter?.title?.ifBlank { "第${chapterNumbers[note.chapterId]}章" } ?: "章节已删除",
                createdTime = remember(note.createdAt) { dateFormat.format(Date(note.createdAt)) },
                current = note.chapterId == currentId,
                onSelect = { onSelect(note) },
                onEdit = { onEdit(note) },
                onDelete = { onDelete(note) }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReaderNoteCard(
    note: ReaderNote,
    chapterTitle: String,
    createdTime: String,
    current: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = readerChromeColors()
    var menuOpen by remember(note.id) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier.fillMaxWidth().combinedClickable(
                role = Role.Button,
                onClickLabel = "编辑笔记", onClick = onEdit,
                onLongClickLabel = "跳转到原文", onLongClick = onSelect
            ),
            shape = RoundedCornerShape(12.dp),
            border = uiBorderStroke(1.dp, colors.divider),
            color = if (current) colors.accent.copy(alpha = .08f).compositeOver(colors.surface) else colors.surface,
            contentColor = colors.text
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 30.dp).padding(end = 34.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(createdTime, color = colors.secondary, fontSize = 10.sp, lineHeight = 18.sp, maxLines = 1)
                    Text(
                        chapterTitle, Modifier.weight(1f), color = if (current) colors.accent else colors.secondary,
                        fontSize = 11.sp, lineHeight = 18.sp, textAlign = TextAlign.End,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    if (current) Icon(Icons.Filled.LocationOn, "当前章节", Modifier.size(14.dp), tint = colors.accent)
                }
                ReaderNotePreview(note, modifier = Modifier.fillMaxWidth(), maxLines = 2)
                if (note.note.isNotBlank()) Text(
                    note.note, color = colors.secondary, fontSize = 12.sp, lineHeight = 18.sp,
                    maxLines = 3, overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(Modifier.align(Alignment.TopEnd)) {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.MoreVert, "笔记操作", Modifier.size(18.dp), tint = colors.secondary)
            }
            DropdownMenu(
                expanded = menuOpen, onDismissRequest = { menuOpen = false },
                containerColor = overlayColor(colors.surface)
            ) {
                DropdownMenuItem(
                    text = { Text("跳转到原文", color = colors.text, fontSize = 13.sp) },
                    onClick = { menuOpen = false; onSelect() }
                )
                DropdownMenuItem(
                    text = { Text("删除笔记", color = appColors.danger, fontSize = 13.sp) },
                    onClick = { menuOpen = false; onDelete() }
                )
            }
        }
    }
}
