package com.lianwenqi.app.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.lianwenqi.app.ui.theme.uiBorder
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.util.ReaderBackgroundType
import com.lianwenqi.app.util.ReaderImport
import com.lianwenqi.app.util.ReadingBackground
import com.lianwenqi.app.util.StyleSettings
import com.lianwenqi.app.util.readerBackgroundModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 底部三个主入口（进度 / 设置 / 样式），再次点击当前入口即收起 */
const val READER_PANEL_PROGRESS = "progress"
const val READER_PANEL_CATALOG = "catalog"
const val READER_PANEL_SETTINGS = "settings"
const val READER_PANEL_STYLE = "style"

/** 在页面上注册选择器，样式面板收起后仍可接收系统返回的图片。 */
@Composable
internal fun rememberBackgroundImagePicker(onImported: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch(Dispatchers.Main.immediate) {
            val result = withContext(Dispatchers.IO) { ReaderImport.importImage(context, uri) }
            Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
            result.entry?.let(onImported)
        }
    }
    return {
        runCatching { picker.launch(arrayOf("image/*")) }.onFailure {
            Toast.makeText(context, "无法打开图片选择器", Toast.LENGTH_SHORT).show()
        }
    }
}

/** 阅读和编辑共用纸面。加载中、文件丢失或解码失败时保留该页的纯色。 */
@Composable
internal fun ReaderBackgroundLayer(style: StyleSettings, background: ReadingBackground, onReady: () -> Unit = {}) {
    Box(Modifier.fillMaxSize().background(Color(style.backgroundColor))) {
        val model = remember(background) {
            if (background.type == ReaderBackgroundType.IMAGE) {
                readerBackgroundModel(background.image, background.importedImages)
            } else null
        }
        if (model != null) {
            // 仿真翻页会把这一层连同正文一起渲染进软件 Bitmap，
            // 背景图若被 Coil 解码成硬件 Bitmap 绘制到软件 Canvas 会直接抛
            // IllegalArgumentException（Software rendering doesn't support hardware bitmaps），
            // 所以阅读区背景一律禁用硬件 Bitmap。
            val context = LocalContext.current
            val request = remember(context, model) {
                ImageRequest.Builder(context).data(model).allowHardware(false).build()
            }
            var loaded by remember(request) { mutableStateOf(false) }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true; onReady() },
                onError = { loaded = false; onReady() },
                modifier = Modifier.fillMaxSize()
            )
            if (loaded) {
                // 深色纸面切换到浅色图片时，保留已选的浅色文字和光标。
                val tint = if (Color(style.textColor).luminance() > 0.6f) {
                    Color.Black.copy(alpha = 0.65f)
                } else appColors.surface.copy(alpha = 0.22f)
                Box(Modifier.fillMaxSize().background(tint))
            }
        } else {
            SideEffect { onReady() }
        }
    }
}

/**
 * 进度面板：显示当前分卷与章节，拖动进度条可在本章内快速跳页。
 * 与设置 / 样式面板共用底部弹窗的展示方式。
 */
@Composable
fun ReaderProgressPanel(
    volumeTitle: String,
    chapterTitle: String,
    chapterPosition: String,
    progress: Float,
    totalPages: Int,
    volumeProgress: Float?,
    bookProgress: Float,
    onSeek: (Float) -> Unit
) {
    // 拖动中的本地值：避免阅读器实时回传的进度把滑块拉回去造成抖动
    var draggingValue by remember { mutableStateOf<Float?>(null) }
    val shown = (draggingValue ?: progress).coerceIn(0f, 1f)
    val pageCount = totalPages.coerceAtLeast(1)
    val currentPage = readerPageNumber(shown, pageCount)
    val accent = appColors.accent
    val muted = appColors.muted
    val cardColor = appColors.page
    val trackColor = appColors.divider

    // 阅读进度弹窗保持与顶部/底部栏一致的纯色背景（日间为纯白）。
    // 不再叠加 tonalElevation，否则 Material3 的高度着色会把白色染成灰色。
    Surface(
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        color = appColors.surface
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
        ) {
            // 把手和标题沿用参考稿的轻量底部抽屉样式
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(bottom = 12.dp)
                    .size(width = 34.dp, height = 4.dp)
                    .background(appColors.divider, RoundedCornerShape(50))
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(36.dp)
                        .background(appColors.accentSoft, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.size(17.dp)) {
                        val stroke = 1.6.dp.toPx()
                        drawRoundRect(
                            color = accent,
                            topLeft = Offset(size.width * 0.13f, size.height * 0.1f),
                            size = Size(size.width * 0.72f, size.height * 0.8f),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
                            style = Stroke(width = stroke)
                        )
                        drawLine(accent, Offset(size.width * 0.3f, size.height * 0.38f), Offset(size.width * 0.68f, size.height * 0.38f), stroke)
                        drawLine(accent, Offset(size.width * 0.3f, size.height * 0.58f), Offset(size.width * 0.62f, size.height * 0.58f), stroke)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    "阅读进度",
                    style = MaterialTheme.typography.titleMedium,
                    color = appColors.text,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.weight(1f))
                Text("⌄", color = muted, fontSize = 20.sp, lineHeight = 20.sp)
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .background(cardColor, RoundedCornerShape(16.dp))
                    .uiBorder(1.dp, appColors.divider, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        volumeTitle.ifBlank { "未分卷" },
                        modifier = Modifier.weight(1f),
                        color = muted,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        chapterPosition,
                        color = accent,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        chapterTitle.ifBlank { "未命名章节" },
                        modifier = Modifier.weight(1f),
                        color = appColors.text,
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text("分页估算", color = muted, fontSize = 11.sp, lineHeight = 16.sp)
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        currentPage.toString(),
                        modifier = Modifier.alignByBaseline(),
                        color = appColors.text,
                        fontSize = 36.sp,
                        lineHeight = 42.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "/$pageCount",
                        modifier = Modifier.alignByBaseline(),
                        color = muted,
                        fontSize = 18.sp,
                        lineHeight = 24.sp
                    )
                }
                CompositionLocalProvider(
                    LocalMinimumInteractiveComponentSize provides Dp.Unspecified
                ) {
                    Slider(
                        value = shown,
                        onValueChange = {
                            draggingValue = it
                            onSeek(it)
                        },
                        onValueChangeFinished = { draggingValue = null },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp),
                        colors = androidx.compose.material3.SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = trackColor,
                            activeTickColor = Color.Transparent,
                            inactiveTickColor = Color.Transparent
                        )
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ProgressSeekButton("上一页", enabled = currentPage > 1, onClick = {
                        onSeek((currentPage - 2).toFloat() / (pageCount - 1))
                    })
                    Spacer(Modifier.weight(1f))
                    ProgressSeekButton("下一页", enabled = currentPage < pageCount, onClick = {
                        onSeek(currentPage.toFloat() / (pageCount - 1))
                    })
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                ProgressSummary(
                    label = if (volumeProgress == null) "本章进度" else "本卷进度",
                    value = volumeProgress ?: shown,
                    accent = accent,
                    track = trackColor,
                    modifier = Modifier.weight(1f)
                )
                ProgressSummary(
                    label = "全书进度",
                    value = bookProgress,
                    accent = accent,
                    track = trackColor,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ProgressSeekButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        modifier = Modifier
            .background(appColors.surface, RoundedCornerShape(9.dp))
            .uiBorder(1.dp, appColors.divider, RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        color = appColors.muted.copy(alpha = if (enabled) 1f else 0.5f),
        fontSize = 11.sp,
        lineHeight = 16.sp
    )
}

@Composable
private fun ProgressSummary(
    label: String,
    value: Float,
    accent: Color,
    track: Color,
    modifier: Modifier = Modifier
) {
    val fraction = value.coerceIn(0f, 1f)
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, modifier = Modifier.weight(1f), color = appColors.muted, fontSize = 11.sp, maxLines = 1)
            Text(String.format(java.util.Locale.US, "%.1f%%", fraction * 100f), color = accent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(7.dp))
        Canvas(Modifier.fillMaxWidth().height(4.dp)) {
            val radius = size.height / 2f
            drawRoundRect(track, cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius))
            if (fraction > 0f) {
                drawRoundRect(
                    accent.copy(alpha = 0.7f),
                    size = Size(size.width * fraction, size.height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius)
                )
            }
        }
    }
}

