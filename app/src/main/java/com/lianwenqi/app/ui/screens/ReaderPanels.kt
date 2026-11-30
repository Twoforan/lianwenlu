package com.lianwenqi.app.ui.screens

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lianwenqi.app.util.ReaderBackgroundType
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.StyleSettings
import com.lianwenqi.app.util.readerBackgroundModel
import kotlin.math.roundToInt

/** 底部三个主入口（进度 / 设置 / 样式），再次点击当前入口即收起 */
const val READER_PANEL_PROGRESS = "progress"
const val READER_PANEL_CATALOG = "catalog"
const val READER_PANEL_SETTINGS = "settings"
const val READER_PANEL_STYLE = "style"

/** 阅读区背景：纯色或图片（图片上覆盖极淡白纱保证正文可读，不遮挡文字） */
@Composable
fun ReaderBackgroundLayer(style: StyleSettings, reader: ReaderSettings) {
    Box(Modifier.fillMaxSize()) {
        val model = if (reader.backgroundType == ReaderBackgroundType.IMAGE) {
            readerBackgroundModel(reader.backgroundImage, reader.importedImages)
        } else {
            null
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
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.22f))
            )
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(style.backgroundColor))
            )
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
    val currentPage = (shown * (pageCount - 1)).roundToInt() + 1
    val accent = Color(0xFF6658E8)
    val muted = Color(0xFF9299AB)
    val cardColor = Color(0xFFF5F6FA)
    val trackColor = Color(0xFFE1DDEA)

    Surface(
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        color = Color.White,
        tonalElevation = 4.dp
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
                    .background(Color(0xFFD8D9E0), RoundedCornerShape(50))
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
                        .background(Color(0xFFF0EDFF), RoundedCornerShape(12.dp)),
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
                    color = Color(0xFF202126),
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.weight(1f))
                Text("⌄", color = muted, fontSize = 20.sp, lineHeight = 20.sp)
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .background(cardColor, RoundedCornerShape(16.dp))
                    .border(1.dp, Color(0xFFECEAF0), RoundedCornerShape(16.dp))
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
                        color = Color(0xFF202126),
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
                        color = Color(0xFF202126),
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
            .background(Color.White, RoundedCornerShape(9.dp))
            .border(1.dp, Color(0xFFECEAF0), RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        color = if (enabled) Color(0xFF9299AB) else Color(0xFFC5C7CF),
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
            Text(label, modifier = Modifier.weight(1f), color = Color(0xFF9299AB), fontSize = 11.sp, maxLines = 1)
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

/** 字体 / 背景自定义颜色弹窗：色环选色相 + 内嵌方块选饱和度与明度 */
@Composable
fun ReaderColorPickerDialog(
    title: String,
    initial: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val hsv = remember(initial) {
        FloatArray(3).also { AndroidColor.colorToHSV(initial, it) }
    }
    var hue by remember(initial) { mutableFloatStateOf(hsv[0]) }
    var saturation by remember(initial) { mutableFloatStateOf(hsv[1].coerceIn(0f, 1f)) }
    var value by remember(initial) { mutableFloatStateOf(hsv[2].coerceIn(0f, 1f)) }
    val argb = AndroidColor.HSVToColor(floatArrayOf(hue, saturation, value))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(236.dp)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                fun apply(pos: Offset) {
                                    val center = Offset(size.width / 2f, size.height / 2f)
                                    val dx = pos.x - center.x
                                    val dy = pos.y - center.y
                                    val dist = kotlin.math.hypot(dx, dy)
                                    val minSide = kotlin.math.min(size.width, size.height).toFloat()
                                    val outer = minSide / 2f
                                    val inner = outer - minSide * 0.13f
                                    val half = outer - minSide * 0.30f
                                    if (dist in inner..outer) {
                                        var angle = Math.toDegrees(
                                            kotlin.math.atan2(dy.toDouble(), dx.toDouble())
                                        ).toFloat()
                                        if (angle < 0f) angle += 360f
                                        hue = angle
                                    } else if (kotlin.math.abs(dx) <= half && kotlin.math.abs(dy) <= half) {
                                        saturation = ((dx + half) / (half * 2f)).coerceIn(0f, 1f)
                                        value = (1f - (dy + half) / (half * 2f)).coerceIn(0f, 1f)
                                    }
                                }
                                apply(down.position)
                                down.consume()
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.pressed } ?: break
                                    apply(change.position)
                                    change.consume()
                                }
                            }
                        }
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val center = this.center
                        val outer = size.minDimension / 2f
                        val ringStroke = size.minDimension * 0.13f
                        val r = outer - ringStroke / 2f
                        for (i in 0 until 360) {
                            drawArc(
                                color = Color(
                                    AndroidColor.HSVToColor(floatArrayOf(i.toFloat(), 0.92f, 0.96f))
                                ),
                                startAngle = i.toFloat(),
                                sweepAngle = 1.3f,
                                useCenter = false,
                                topLeft = Offset(center.x - r, center.y - r),
                                size = Size(r * 2, r * 2),
                                style = Stroke(width = ringStroke)
                            )
                        }
                        val half = outer - ringStroke * 2.3f
                        val topLeft = Offset(center.x - half, center.y - half)
                        val square = Size(half * 2, half * 2)
                        drawRect(
                            brush = Brush.horizontalGradient(
                                listOf(
                                    Color.White,
                                    Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
                                )
                            ),
                            topLeft = topLeft,
                            size = square
                        )
                        drawRect(
                            brush = Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black)
                            ),
                            topLeft = topLeft,
                            size = square
                        )
                        val sel = Offset(
                            center.x - half + saturation * half * 2,
                            center.y - half + (1f - value) * half * 2
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 8.dp.toPx(),
                            center = sel,
                            style = Stroke(width = 2.5.dp.toPx())
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(28.dp)
                            .background(Color(argb), CircleShape)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("#%06X".format(0xFFFFFF and argb), style = MaterialTheme.typography.labelLarge)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(0xFF000000.toInt() or (argb and 0xFFFFFF)) }) {
                Text("确定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}


