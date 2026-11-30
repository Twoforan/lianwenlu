package com.lianwenqi.app.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import com.lianwenqi.app.R
import com.lianwenqi.app.ui.components.CenteredDialogLayout
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import com.lianwenqi.app.data.AttachmentStore
import com.lianwenqi.app.data.ChatAttachment
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class AttachmentColors(
    val surface: Color,
    val canvas: Color,
    val text: Color,
    val secondary: Color,
    val border: Color,
    val accent: Color,
    val tint: Color
)

@Composable
private fun attachmentColors(): AttachmentColors {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    return if (dark) {
        AttachmentColors(colors.surface, colors.background, colors.onSurface,
            colors.onSurfaceVariant, colors.outlineVariant, colors.primary,
            colors.primary.copy(alpha = 0.12f))
    } else {
        AttachmentColors(Color.White, Color(0xFFF5F6FA), Color(0xFF22232A),
            Color(0xFF70798C), Color(0xFFE3E6EE), Color(0xFF6658E8), Color(0xFFF0EDFF))
    }
}

/** 普通聊天和 Agent 共用；查看与移除是两个独立的点击区域。 */
@Composable
internal fun PendingAttachmentTray(
    attachments: List<ChatAttachment>,
    onPreview: (ChatAttachment) -> Unit,
    onRemove: (ChatAttachment) -> Unit,
    modifier: Modifier = Modifier
) {
    if (attachments.isEmpty()) return
    val colors = attachmentColors()
    Column(modifier.fillMaxWidth().background(colors.surface).padding(top = 4.dp, bottom = 2.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cardWidth = (maxWidth - 32.dp).coerceIn(180.dp, 288.dp)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(attachments) { attachment ->
                    Surface(
                        modifier = Modifier.width(cardWidth),
                        shape = RoundedCornerShape(15.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.border)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Row(
                                Modifier.weight(1f).heightIn(min = 56.dp)
                                    .clickable(role = Role.Button, onClickLabel = "查看附件") { onPreview(attachment) }
                                    .padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AttachmentThumbnail(attachment, colors, Modifier.size(32.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(attachment.name, color = colors.text, fontSize = 13.sp,
                                        lineHeight = 18.sp, fontWeight = FontWeight.Medium,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(attachmentTypeLabel(attachment), color = colors.secondary,
                                        fontSize = 10.sp, lineHeight = 14.sp,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            IconButton(onClick = { onRemove(attachment) }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Filled.Close, "移除附件：${attachment.name}", Modifier.size(16.dp), tint = colors.secondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentThumbnail(
    attachment: ChatAttachment,
    colors: AttachmentColors,
    modifier: Modifier = Modifier.size(44.dp)
) {
    Box(
        modifier.clip(RoundedCornerShape(11.dp)).background(colors.tint),
        contentAlignment = Alignment.Center
    ) {
        if (attachment.type == "image") {
            SubcomposeAsyncImage(
                model = File(attachment.path), contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                loading = { AttachmentTypeIcon(attachment, colors) },
                error = { AttachmentTypeIcon(attachment, colors) }
            )
        } else {
            AttachmentTypeIcon(attachment, colors)
        }
    }
}

@Composable
private fun AttachmentTypeIcon(attachment: ChatAttachment, colors: AttachmentColors) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Icon(
            painterResource(when (attachment.type) {
                "image" -> R.drawable.ic_chat_image
                "link" -> R.drawable.ic_chat_link
                else -> R.drawable.ic_chat_file
            }), null, Modifier.size(21.dp), tint = colors.accent
        )
    }
}

private fun attachmentTypeLabel(attachment: ChatAttachment): String = when (attachment.type) {
    "image" -> "图片"
    "link" -> "网页链接"
    else -> attachment.name.substringAfterLast('.', "").takeIf { it.length in 1..8 }
        ?.uppercase(Locale.ROOT)?.let { "$it 文件" } ?: "文本文件"
}

private data class AttachmentPreviewState(
    val loading: Boolean = true,
    val available: Boolean = false,
    val text: String? = null,
    val bytes: Long = 0,
    val imageWidth: Int = 0,
    val imageHeight: Int = 0
)

/** 预览读取的仍是发送时使用的缓存正文；图片只读取尺寸，不按文本解码。 */
@Composable
internal fun AttachmentPreviewDialog(
    attachment: ChatAttachment,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val colors = attachmentColors()
    var state by remember(attachment.path, attachment.type) { mutableStateOf(AttachmentPreviewState()) }
    LaunchedEffect(attachment.path, attachment.type) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(attachment.path)
                if (!file.isFile || !file.canRead()) return@runCatching AttachmentPreviewState(loading = false)
                if (attachment.type == "image") {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.absolutePath, bounds)
                    AttachmentPreviewState(loading = false, available = bounds.outWidth > 0 && bounds.outHeight > 0,
                        bytes = file.length(), imageWidth = bounds.outWidth, imageHeight = bounds.outHeight)
                } else {
                    val text = AttachmentStore(context).textContent(attachment.path)
                    AttachmentPreviewState(loading = false, available = text != null, text = text, bytes = file.length())
                }
            }.getOrElse { AttachmentPreviewState(loading = false) }
        }
        state = loaded
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        CenteredDialogLayout(
            onDismissRequest = onDismiss,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()
                    .heightIn(max = minOf(maxHeight, 720.dp))
                    .dialogContentTouchShield(),
                shape = RoundedCornerShape(24.dp), color = colors.surface, contentColor = colors.text
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(when (attachment.type) { "image" -> "图片预览"; "link" -> "链接预览"; else -> "文件预览" },
                            modifier = Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.Close, "关闭预览", Modifier.size(20.dp), tint = colors.secondary)
                        }
                    }
                    HorizontalDivider(color = colors.border)
                    // 文件信息也参与滚动，横屏或放大字号时仍为底部操作保留空间。
                    BoxWithConstraints(Modifier.weight(1f, fill = false).fillMaxWidth().background(colors.canvas)) {
                        val maxImageHeight = (maxHeight - 32.dp).coerceIn(1.dp, 480.dp)
                        val imageHeight = if (state.imageWidth > 0 && state.imageHeight > 0) {
                            ((maxWidth - 32.dp).coerceAtLeast(1.dp) *
                                (state.imageHeight.toFloat() / state.imageWidth) + 32.dp)
                                .coerceIn(1.dp, maxImageHeight)
                        } else {
                            minOf(180.dp, maxImageHeight)
                        }
                        val scroll = remember(attachment.path) { androidx.compose.foundation.ScrollState(0) }
                        Column(Modifier.fillMaxWidth().verticalScroll(scroll)) {
                            Row(
                                Modifier.fillMaxWidth().background(colors.surface).padding(20.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AttachmentThumbnail(attachment, colors)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(attachment.name, fontSize = 14.sp, lineHeight = 20.sp,
                                        fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    val detail = when {
                                        state.loading -> "正在读取"
                                        !state.available -> "本地内容不可用"
                                        attachment.type == "image" -> "${state.imageWidth} × ${state.imageHeight} · ${attachmentSizeLabel(state.bytes)}"
                                        else -> "${attachmentSizeLabel(state.bytes)} · ${state.text.orEmpty().length} 字"
                                    }
                                    Text("${attachmentTypeLabel(attachment)} · $detail", color = colors.secondary,
                                        fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            HorizontalDivider(color = colors.border)
                            if (attachment.type == "link" && attachment.url.isNotBlank()) {
                                SelectionContainer {
                                    Text(attachment.url, color = colors.accent, fontSize = 11.sp, lineHeight = 17.sp,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp))
                                }
                            }
                            when {
                                state.loading -> AttachmentPreviewMessage(colors, loading = true)
                                !state.available -> AttachmentPreviewMessage(colors,
                                    title = "暂时无法查看", message = "本地附件可能已被清理，请移除后重新选择。")
                                attachment.type == "image" -> SubcomposeAsyncImage(
                                    model = File(attachment.path), contentDescription = attachment.name,
                                    modifier = Modifier.fillMaxWidth().height(imageHeight).padding(16.dp), contentScale = ContentScale.Fit,
                                    loading = { AttachmentPreviewMessage(colors, loading = true) },
                                    error = { AttachmentPreviewMessage(colors, title = "图片无法显示", message = "请重新选择图片后再试。") }
                                )
                                state.text.isNullOrBlank() -> AttachmentPreviewMessage(colors,
                                    title = "暂无可预览的正文", message = "此附件没有可显示的文本内容。")
                                else -> {
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Text("文本内容", color = colors.secondary, fontSize = 11.sp, modifier = Modifier.weight(1f))
                                        Text("长按选择文字", color = colors.secondary, fontSize = 10.sp)
                                    }
                                    SelectionContainer(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(), color = colors.surface,
                                            shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, colors.border)
                                        ) {
                                            Text(state.text.orEmpty(), color = colors.text, fontSize = 14.sp, lineHeight = 25.sp,
                                                modifier = Modifier.fillMaxWidth().padding(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = colors.border)
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDelete, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, colors.border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, null, Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("移除附件", fontSize = 13.sp)
                        }
                        Button(
                            onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent,
                                contentColor = if (colors.accent.luminance() > 0.5f) Color(0xFF20212A) else Color.White),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
                        ) { Text("完成", fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentPreviewMessage(
    colors: AttachmentColors,
    loading: Boolean = false,
    title: String = "正在读取内容…",
    message: String? = null
) {
    Column(
        Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(28.dp), color = colors.accent, strokeWidth = 2.dp)
        } else {
            Icon(Icons.Outlined.Description, null, Modifier.size(32.dp), tint = colors.secondary)
        }
        Text(title, color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        message?.let { Text(it, color = colors.secondary, fontSize = 12.sp, lineHeight = 20.sp) }
    }
}

private fun attachmentSizeLabel(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(Locale.getDefault(), "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.getDefault(), "%.1f MB", bytes / (1024.0 * 1024.0))
}
