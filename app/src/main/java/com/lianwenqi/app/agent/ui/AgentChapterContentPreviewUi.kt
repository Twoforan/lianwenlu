package com.lianwenqi.app.agent.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.agent.preview.AgentContentPreview
import com.lianwenqi.app.ui.components.CenteredDialog
import com.lianwenqi.app.ui.components.DeleteConfirmDialog
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import com.lianwenqi.app.ui.screens.bookDetailColors

/** 正文草稿沿用原有编辑与阅读预览；写入和清空章节只由各自的显式操作触发。 */
@Composable
internal fun AgentChapterContentPreviewDialog(
    preview: AgentContentPreview,
    saving: Boolean,
    error: String?,
    subtitle: String?,
    onWriteChapter: (AgentContentPreview) -> Unit,
    onPreviewChapter: (AgentContentPreview) -> Unit,
    onDeleteChapterContent: ((AgentContentPreview) -> Unit)?,
    onDismiss: () -> Unit
) {
    // 清空章节只刷新正文基线；当前尚未写入的编辑继续留在弹窗中。
    var text by remember(preview.text, preview.chapterId, preview.title) { mutableStateOf(preview.text) }
    var confirmDeleteContent by remember(preview.chapterId, preview.title) { mutableStateOf(false) }
    val draft = preview.copy(text = text)
    val colors = bookDetailColors()
    val dark = colors.page.luminance() < 0.5f
    val density = LocalDensity.current
    val fontScale = density.fontScale.coerceIn(1f, 1.5f)
    val actionHeight = maxOf(48.dp, with(density) { 18.sp.toDp() } + 24.dp)
    val buttonShape = RoundedCornerShape(13.dp)
    val muted = if (dark) colors.secondary else Color(0xFF8B93A5)
    val canUseDraft = !saving && text.isNotBlank() && preview.chapterId != null
    val canDeleteContent = !saving && preview.chapterId != null && onDeleteChapterContent != null
    val dismiss = { if (!saving) onDismiss() }

    CenteredDialog(
        onDismissRequest = dismiss,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        val compact = maxHeight < 420.dp
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
                .height(minOf(maxHeight, (604 * fontScale).dp))
                .dialogContentTouchShield().testTag("agent_preview_content_dialog"),
            shape = RoundedCornerShape(10.dp),
            color = colors.page,
            contentColor = colors.text,
            border = BorderStroke(1.dp, colors.divider)
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = if (compact) 67.dp else 79.dp)
                        .padding(start = 15.dp, top = if (compact) 8.dp else 14.dp,
                            end = 4.dp, bottom = if (compact) 8.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        Modifier.size(if (compact) 40.dp else 48.dp).background(
                            Brush.linearGradient(
                                if (dark) listOf(Color(0xFF38304E), Color(0xFF302A4D))
                                else listOf(Color(0xFFEEEAFF), Color(0xFFE5E2FF))
                            ),
                            RoundedCornerShape(15.dp)
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.FormatListBulleted, null,
                            Modifier.size(24.dp), tint = colors.accent)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("正文预览", color = colors.text, fontSize = 21.sp, lineHeight = 30.sp,
                            fontWeight = FontWeight.Bold)
                        Text(subtitle ?: preview.title, Modifier.padding(top = 3.dp)
                            .testTag("agent_preview_content_subtitle"),
                            color = muted, fontSize = 10.sp, lineHeight = 16.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = dismiss, enabled = !saving,
                        modifier = Modifier.testTag("agent_preview_content_close")) {
                        Icon(Icons.Outlined.Close, "关闭", Modifier.size(18.dp), tint = colors.secondary)
                    }
                }
                HorizontalDivider(color = colors.divider)
                Column(
                    Modifier.fillMaxWidth().weight(1f)
                        .padding(start = 19.dp, end = 19.dp, bottom = if (compact) 12.dp else 23.dp)
                        .testTag("agent_preview_content")
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("字数：${text.length}", color = muted, fontSize = 12.sp,
                            modifier = Modifier.weight(1f).testTag("agent_preview_content_count"))
                        IconButton(
                            onClick = { if (canUseDraft) onPreviewChapter(draft) },
                            enabled = canUseDraft,
                            modifier = Modifier.testTag("agent_preview_open_reader")
                        ) {
                            Icon(Icons.Outlined.Visibility, "预览", Modifier.size(18.dp),
                                tint = if (canUseDraft) colors.accent else muted.copy(alpha = 0.5f))
                        }
                        IconButton(
                            onClick = { if (canDeleteContent) confirmDeleteContent = true },
                            enabled = canDeleteContent,
                            modifier = Modifier.testTag("agent_preview_delete_content")
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, "删除本章正文", Modifier.size(18.dp),
                                tint = if (!saving && preview.chapterId != null && onDeleteChapterContent != null) {
                                    if (dark) MaterialTheme.colorScheme.error else Color(0xFFE6535B)
                                } else muted.copy(alpha = 0.5f))
                        }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        shape = RoundedCornerShape(10.dp), color = colors.page,
                        border = BorderStroke(1.dp, colors.divider)
                    ) {
                        Column(Modifier.clip(RoundedCornerShape(10.dp))
                            .verticalScroll(rememberScrollState()).padding(14.dp)) {
                            BasicTextField(
                                value = text, onValueChange = { text = it }, enabled = !saving,
                                modifier = Modifier.fillMaxWidth().testTag("agent_preview_content_text"),
                                minLines = 12,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = colors.text, lineHeight = 24.sp),
                                cursorBrush = SolidColor(colors.accent),
                                decorationBox = { innerTextField ->
                                    Box {
                                        if (text.isBlank()) Text("暂无正文草稿", color = muted,
                                            fontSize = 14.sp, lineHeight = 24.sp)
                                        innerTextField()
                                    }
                                }
                            )
                        }
                    }
                }
                HorizontalDivider(color = colors.divider)
                Column(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp,
                        bottom = if (compact) 8.dp else 22.dp).testTag("agent_preview_footer")
                ) {
                    if (!error.isNullOrBlank()) {
                        Text(error, Modifier.fillMaxWidth().heightIn(max = if (compact) 48.dp else 88.dp)
                            .verticalScroll(rememberScrollState()).padding(bottom = 8.dp)
                            .testTag("agent_preview_error"), color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = dismiss, enabled = !saving,
                            modifier = Modifier.weight(1f).height(actionHeight).testTag("agent_preview_cancel"),
                            shape = buttonShape, border = BorderStroke(1.dp, colors.divider),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.secondary),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) { Text("取消", fontSize = 12.sp) }
                        Button(
                            onClick = { if (canUseDraft) onWriteChapter(draft) }, enabled = canUseDraft,
                            modifier = Modifier.weight(1f).height(actionHeight)
                                .shadow(if (canUseDraft) 7.dp else 0.dp, buttonShape,
                                    ambientColor = colors.accent.copy(alpha = 0.23f),
                                    spotColor = colors.accent.copy(alpha = 0.23f))
                                .background(
                                    Brush.linearGradient(
                                        if (canUseDraft) listOf(colors.accent,
                                            if (dark) Color(0xFFB2A9FF) else Color(0xFF8376F1))
                                        else listOf(colors.accent.copy(alpha = 0.1f), colors.accent.copy(alpha = 0.1f))
                                    ), buttonShape
                                ).testTag("agent_preview_write_chapter"),
                            shape = buttonShape,
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent,
                                contentColor = if (dark) colors.page else Color.White,
                                disabledContainerColor = Color.Transparent, disabledContentColor = colors.secondary),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            if (saving) {
                                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp,
                                    color = colors.secondary)
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(if (saving) "处理中" else "写入正文", fontSize = 12.sp, maxLines = 1)
                            if (!saving) {
                                Spacer(Modifier.width(8.dp))
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(15.dp))
                            }
                        }
                    }
                }
            }
        }
    }
    if (confirmDeleteContent) {
        DeleteConfirmDialog(
            type = "章节正文",
            name = subtitle ?: preview.title,
            onDismiss = { confirmDeleteContent = false },
            onConfirm = {
                if (confirmDeleteContent && canDeleteContent) {
                    confirmDeleteContent = false
                    onDeleteChapterContent?.invoke(draft)
                }
            },
            note = "确认后将清空本章已保存正文，保留本次草稿。取消或关闭预览无法撤销此次清空。",
            confirmLabel = "清空正文",
            confirmEnabled = canDeleteContent
        )
    }
}
