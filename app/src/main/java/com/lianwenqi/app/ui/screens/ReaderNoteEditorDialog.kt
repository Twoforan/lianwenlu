package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.data.entity.ReaderNote
import com.lianwenqi.app.ui.components.CenteredDialog
import com.lianwenqi.app.ui.components.DeleteConfirmDialog
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import com.lianwenqi.app.ui.components.revealOnIme
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.uiBorderStroke
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val noteEffects = linkedMapOf(
    "solid" to "实线", "wavy" to "波浪线", "dashed" to "虚线", "strike" to "删除线",
    "marker" to "荧光笔", "background" to "背景", "foreground" to "字色"
)
private val notePalette = listOf(
    0xFFF44848, 0xFFFF7417, 0xFFFFC107, 0xFFFFEB3B, 0xFF9CCC65, 0xFF22C55E, 0xFF18B5A4, 0xFF26C6DA,
    0xFF3B82F6, 0xFF5C6BC0, 0xFF9C27B0, 0xFFA855F7, 0xFFEC4899, 0xFF9A4D0F, 0xFF607D8B, 0xFF111111
).map { it.toInt() }

/** 与阅读页共用原文坐标，弹窗独立处理系统栏和输入法，不改变正文的测量范围。 */
@Composable
internal fun ReaderNoteEditorDialog(editor: ReaderNoteEditor, notes: List<ReaderNote>) {
    val colors = readerChromeColors()
    val anchor = editor.anchor
    val draft = editor.draft
    val enabled = !editor.finishing
    var deleting by remember(editor) { mutableStateOf(false) }
    var picker by remember(editor) { mutableStateOf<Int?>(null) }
    val title = if (editor.quick) "笔记" else "编辑笔记"
    val gap = with(LocalDensity.current) { 12.dp.roundToPx() }
    var top by remember { mutableIntStateOf(0) }
    val alignment = if (anchor == null) Alignment.Center else Alignment { size, space, _ ->
        val above = anchor.top.roundToInt() - top - gap - size.height
        val below = anchor.bottom.roundToInt() - top + gap
        val limit = (space.height - size.height).coerceAtLeast(0)
        val y = when {
            below <= limit -> below
            above >= 0 -> above
            anchor.center.y - top > space.height / 2 -> 0
            else -> limit
        }
        IntOffset((space.width - size.width) / 2, y.coerceIn(0, limit))
    }
    CenteredDialog(onDismissRequest = editor::dismiss, modifier = Modifier.padding(horizontal = 12.dp)) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { top = it.positionInRoot().y.roundToInt() },
            contentAlignment = alignment) {
            Surface(
                modifier = Modifier.widthIn(max = 408.dp).fillMaxWidth()
                    .testTag("reader-note-editor").semantics { paneTitle = title }.dialogContentTouchShield(),
                shape = RoundedCornerShape(18.dp), color = overlayColor(colors.surface),
                contentColor = colors.text, border = uiBorderStroke(1.dp, colors.divider), shadowElevation = 8.dp
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!editor.quick) {
                            Text(title, Modifier.padding(top = 10.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            ReaderNotePreview(draft, Modifier.fillMaxWidth().padding(vertical = 6.dp), maxLines = 5)
                            HorizontalDivider(color = colors.divider)
                        }
                        NoteStylePicker(editor, notes, onPick = { picker = it })
                        BasicTextField(
                            value = draft.note, onValueChange = { editor.change(draft.copy(note = it)) },
                            enabled = enabled, minLines = if (editor.quick) 1 else 3, maxLines = 5,
                            textStyle = TextStyle(color = colors.text, fontSize = 15.sp, lineHeight = 22.sp),
                            cursorBrush = SolidColor(colors.accent),
                            modifier = Modifier.fillMaxWidth().background(colors.secondary.copy(alpha = .08f), RoundedCornerShape(12.dp))
                                .padding(12.dp).revealOnIme().testTag("reader-note-input")
                                .semantics { contentDescription = "笔记内容" },
                            decorationBox = { inner ->
                                Box {
                                    if (draft.note.isEmpty()) Text("写下想法（可选）", color = colors.secondary, fontSize = 15.sp)
                                    inner()
                                }
                            }
                        )
                        editor.error?.let { Text(it, color = appColors.danger, fontSize = 13.sp) }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { deleting = true }, enabled = enabled) {
                            Icon(Icons.Outlined.Delete, "删除笔记", tint = appColors.danger)
                        }
                        Box(Modifier.weight(1f))
                        if (!editor.quick) {
                            TextButton(onClick = editor::dismiss, enabled = enabled) { Text("取消", color = colors.secondary) }
                        } else if (editor.error != null) {
                            TextButton(onClick = editor::discardUnsaved, enabled = enabled) { Text("放弃未保存的修改", color = appColors.danger) }
                        } else {
                            Text("自动保存", color = colors.secondary, fontSize = 12.sp)
                        }
                        TextButton(onClick = editor::finish, enabled = enabled) {
                            Text(if (editor.quick) "完成" else "保存", color = colors.accent, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
    picker?.let { color ->
        ReaderColorPickerDialog("笔记颜色", color, onConfirm = {
            editor.change(editor.draft.copy(color = it))
            picker = null
        }, onDismiss = { picker = null })
    }
    if (deleting) {
        DeleteConfirmDialog("笔记", draft.content.take(48), onDismiss = { deleting = false }, onConfirm = {
            deleting = false
            editor.remove()
        }, note = "仅删除这条笔记和标注，保留正文及书签。")
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoteStylePicker(editor: ReaderNoteEditor, notes: List<ReaderNote>, onPick: (Int) -> Unit) {
    val colors = readerChromeColors()
    val draft = editor.draft
    val enabled = !editor.finishing
    val recent = remember(editor) {
        // 仓储按最近编辑时间降序返回。打开之后保持顺序，避免自动保存让样式在手指下移动。
        notes.asSequence().map { it.style to it.color }.distinct().take(16).toList()
    }
    var reuse by remember(editor) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ reuse = false; onPick(draft.color) }, enabled = enabled) {
            Icon(Icons.Outlined.Palette, "自定义颜色", tint = Color(draft.color))
        }
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
            for (argb in notePalette) {
                val color = Color(argb)
                val active = argb == draft.color
                Box(Modifier.size(42.dp).clip(CircleShape).semantics {
                    contentDescription = "笔记颜色 #" + argb.toUInt().toString(16).takeLast(6).uppercase()
                    selected = active
                }.combinedClickable(enabled = enabled, role = Role.RadioButton,
                    onLongClickLabel = "微调颜色", onLongClick = { reuse = false; onPick(argb) },
                    onClick = { reuse = false; editor.change(draft.copy(color = argb)) }),
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.size(28.dp).background(color, CircleShape).border(1.dp, colors.divider, CircleShape),
                        contentAlignment = Alignment.Center) {
                        if (active) Icon(Icons.Filled.Check, null, Modifier.size(18.dp),
                            tint = if (color.luminance() > .43f) Color.Black else Color.White)
                    }
                }
            }
        }
        if (recent.isNotEmpty()) TextButton({ reuse = !reuse }, enabled = enabled) {
            Text(if (reuse) "自选" else "最近", color = colors.accent, fontSize = 13.sp)
        }
    }
    val options = if (reuse) recent else noteEffects.keys.map { it to draft.color }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((effect, color) in options) {
            val active = effect == draft.style && color == draft.color
            val shape = RoundedCornerShape(10.dp)
            val sample = draft.copy(content = noteEffects[effect] ?: effect, style = effect, color = color)
            ReaderNotePreview(sample, Modifier.clip(shape)
                .background(if (active) colors.accent.copy(alpha = .12f) else Color.Transparent)
                .border(1.dp, if (active) colors.accent else colors.divider, shape)
                .testTag(if (reuse) "reader-note-recent-$effect-$color" else "reader-note-style-$effect")
                .selectable(selected = active, enabled = enabled, role = Role.RadioButton) {
                    editor.change(draft.copy(style = effect, color = color))
                }.padding(horizontal = 12.dp, vertical = 9.dp), maxLines = 1)
        }
    }
}

@Composable
internal fun ReaderNoteDeleteDialog(deleting: ReaderNote, onDismiss: () -> Unit, onDelete: suspend (ReaderNote) -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember(deleting.id) { mutableStateOf(false) }
    var error by remember(deleting.id) { mutableStateOf<String?>(null) }
    DeleteConfirmDialog("笔记", deleting.content.take(48), onDismiss = { if (!busy) onDismiss() }, onConfirm = {
        if (!busy) {
            busy = true
            scope.launch {
                try {
                    onDelete(deleting)
                    onDismiss()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    error = failure.message ?: "删除笔记失败，请重试"
                    busy = false
                }
            }
        }
    }, confirmEnabled = !busy, note = error ?: "仅删除这条笔记和标注，保留正文及书签。",
        noteColor = if (error == null) appColors.muted else appColors.danger)
}

@Composable
internal fun ReaderNoteLocationDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text("无法确定笔记位置") },
        text = { Text("原文可能已修改，或有多处相同内容。要跳到记录笔记时的位置吗？") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("跳转") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}
