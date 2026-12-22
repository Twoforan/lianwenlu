package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.ui.theme.uiBorderStroke
import com.lianwenqi.app.ui.components.revealOnIme
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.ui.theme.appPalette
import com.lianwenqi.app.agent.preview.AgentContentPreview
import com.lianwenqi.app.agent.preview.AgentContentPreviewType
import com.lianwenqi.app.ui.components.DeleteConfirmDialog
import com.lianwenqi.app.ui.screens.BookDetailWorkspaceDialog
import com.lianwenqi.app.ui.screens.bookDetailColors

/** 同组草稿共用一排；窄屏先收紧留白，大字号或更多草稿时允许横向滚动。 */
@Composable
internal fun AgentContentPreviewButtons(
    entries: List<AgentPreviewEntry>,
    onPreview: (Long) -> Unit
) {
    if (entries.isEmpty()) return
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
        val spacing = 8.dp
        val buttonWidth = ((maxWidth - spacing * (entries.size - 1)) / entries.size)
            .coerceIn((80 * fontScale).dp, (105 * fontScale).dp)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .testTag("agent_preview_buttons"),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.CenterVertically
        ) {
            entries.forEach { entry ->
                key(entry.messageId) {
                    AgentContentPreviewButton(
                        messageId = entry.messageId,
                        preview = entry.preview,
                        modifier = Modifier.width(buttonWidth),
                        onClick = { onPreview(entry.messageId) }
                    )
                }
            }
        }
    }
}

/** 独立于 AI 回复正文和卡片操作栏，点击后由页面选择相应的预览窗口。 */
@Composable
internal fun AgentContentPreviewButton(
    messageId: Long,
    preview: AgentContentPreview,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val shape = RoundedCornerShape(50)
    val label = when (preview.type) {
        AgentContentPreviewType.CONTENT -> "预览正文"
        AgentContentPreviewType.OUTLINE -> "预览大纲"
        else -> "预览梗概"
    }
    Box(modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
        // 点击区域保留 48dp，阴影只附着在 30dp 的胶囊上，避免跟随触控留白放大。
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            OutlinedButton(
                onClick = onClick,
                modifier = Modifier
                    .width((105 * fontScale).dp)
                    .height((30 * fontScale).dp)
                    .shadow(
                        elevation = 1.dp,
                        shape = shape,
                        ambientColor = Color.Black.copy(alpha = 0.12f),
                        spotColor = Color.Black.copy(alpha = 0.12f)
                    )
                    .testTag("agent_preview_button_$messageId"),
                shape = shape,
                border = uiBorderStroke(1.dp, appPalette(dark).divider),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = appPalette(dark).accentSoft,
                    contentColor = appPalette(dark).accent
                ),
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) {
                Text(
                    label,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 0.sp,
                    maxLines = 1
                )
            }
        }
    }
}

/** 草稿共用预览入口；大纲确认写入和章节写入由页面连接到各自的持久化操作。 */
@Composable
internal fun AgentContentPreviewDialog(
    preview: AgentContentPreview,
    saving: Boolean,
    error: String?,
    onSave: (AgentContentPreview) -> Unit,
    onWriteChapter: ((AgentContentPreview) -> Unit)? = null,
    onPreviewChapter: ((AgentContentPreview) -> Unit)? = null,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    onWriteSynopsis: ((AgentContentPreview) -> Unit)? = null,
    onDeleteSynopsis: ((AgentContentPreview) -> Unit)? = null,
    onDeleteChapterContent: ((AgentContentPreview) -> Unit)? = null
) {
    require(preview.type != AgentContentPreviewType.CONTENT ||
        (onWriteChapter != null && onPreviewChapter != null)) {
        "正文草稿预览需要显式的写入与阅读预览操作"
    }
    if (preview.type == AgentContentPreviewType.CONTENT) {
        AgentChapterContentPreviewDialog(
            preview = preview,
            saving = saving,
            error = error,
            subtitle = subtitle,
            onWriteChapter = requireNotNull(onWriteChapter),
            onPreviewChapter = requireNotNull(onPreviewChapter),
            onDeleteChapterContent = onDeleteChapterContent,
            onDismiss = onDismiss
        )
        return
    }
    if (preview.type == AgentContentPreviewType.OUTLINE) {
        AgentOutlinePreviewDialog(preview, saving, error, onSave, onDismiss)
        return
    }
    var draft by remember(preview) { mutableStateOf(preview) }
    var confirmDeleteSynopsis by remember(preview) { mutableStateOf(false) }
    val canWriteSynopsis = preview.type == AgentContentPreviewType.SYNOPSIS &&
        draft.chapterId != null && onWriteSynopsis != null
    val canDeleteSynopsis = preview.type == AgentContentPreviewType.SYNOPSIS &&
        draft.chapterId != null && onDeleteSynopsis != null
    val colors = bookDetailColors()
    val dismiss = { if (!saving) onDismiss() }
    BookDetailWorkspaceDialog(
        title = "梗概预览",
        subtitle = subtitle ?: preview.title,
        onDismissRequest = dismiss,
        footer = {
            Column(Modifier.testTag("agent_preview_footer")) {
                if (!error.isNullOrBlank()) {
                    Text(
                        error,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                            .testTag("agent_preview_error"),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = dismiss,
                        enabled = !saving,
                        shape = RoundedCornerShape(12.dp),
                        border = uiBorderStroke(1.dp, colors.divider),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.text),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("agent_preview_cancel")
                    ) { Text("取消") }
                    Button(
                        onClick = {
                            if (canWriteSynopsis) onWriteSynopsis?.invoke(draft) else onSave(draft)
                        },
                        enabled = !saving && draft.text.isNotBlank() &&
                            (!canWriteSynopsis || draft.chapterId != null),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = appColors.onAccent,
                            disabledContainerColor = appColors.accentSoft,
                            disabledContentColor = colors.secondary
                        ),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            .testTag(if (canWriteSynopsis) "agent_preview_write_synopsis" else "agent_preview_save")
                    ) {
                        if (saving) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp,
                                color = colors.secondary)
                            Spacer(Modifier.width(6.dp))
                        } else if (canWriteSynopsis) {
                            Icon(Icons.Outlined.Save, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            when {
                                saving -> if (canWriteSynopsis) "写入中" else "保存中"
                                canWriteSynopsis -> "写入梗概"
                                else -> "保存修改"
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    ) {
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false)
                .verticalScroll(rememberScrollState()).padding(20.dp)
                .testTag("agent_preview_synopsis"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = colors.page,
                border = uiBorderStroke(1.dp, colors.divider)
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "字数：${draft.text.length}",
                            color = colors.secondary,
                            fontSize = 12.sp,
                            modifier = Modifier.testTag("agent_preview_synopsis_count")
                        )
                        Spacer(Modifier.weight(1f))
                        if (canDeleteSynopsis) {
                            IconButton(
                                onClick = { if (!saving) confirmDeleteSynopsis = true },
                                enabled = !saving,
                                modifier = Modifier.size(36.dp).testTag("agent_preview_delete_synopsis")
                            ) {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = "删除本章梗概",
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                    BasicTextField(
                        value = draft.text,
                        onValueChange = { draft = draft.copy(text = it) },
                        enabled = !saving,
                        modifier = Modifier.revealOnIme().fillMaxWidth().heightIn(min = 320.dp)
                            .padding(top = 10.dp).testTag("agent_preview_synopsis_text"),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = colors.text,
                            lineHeight = 24.sp
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.accent),
                        decorationBox = { innerTextField ->
                            Box {
                                if (draft.text.isBlank()) {
                                    Text("请输入本章梗概…", color = colors.secondary,
                                        fontSize = 14.sp, lineHeight = 24.sp)
                                }
                                innerTextField()
                            }
                        }
                    )
                }
            }
        }
    }
    if (confirmDeleteSynopsis && canDeleteSynopsis) {
        DeleteConfirmDialog(
            type = "章节梗概",
            name = subtitle ?: draft.title,
            onDismiss = { confirmDeleteSynopsis = false },
            onConfirm = {
                confirmDeleteSynopsis = false
                if (!saving) onDeleteSynopsis?.invoke(draft)
            },
            note = "确认后将清空本章梗概，章节正文不会受影响。",
            confirmEnabled = !saving
        )
    }
}

/** 仅显示打开现有阅读页的校验状态；正文不在 Agent 内另建阅读页面。 */
@Composable
internal fun AgentChapterPreviewStatus(
    title: String,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit
) {
    val colors = bookDetailColors()
    BookDetailWorkspaceDialog(
        title = if (loading) "正在打开本章" else "暂时无法预览",
        subtitle = title,
        onDismissRequest = onDismiss,
        footer = {
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()
                .heightIn(min = 48.dp).testTag("agent_chapter_preview_close"),
                colors = ButtonDefaults.textButtonColors(contentColor = colors.accent)) { Text("关闭") }
        }
    ) {
        Row(Modifier.fillMaxWidth().padding(20.dp).testTag("agent_chapter_preview_status"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = colors.accent, strokeWidth = 2.dp)
            Text(if (loading) "正在核对已保存的正文…" else error.orEmpty(),
                color = colors.secondary, fontSize = 14.sp, lineHeight = 24.sp,
                modifier = Modifier.testTag("agent_chapter_preview_status_text"))
        }
    }
}
