package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.theme.overlayColor
import com.lianwenqi.app.ui.theme.uiBorder
import com.lianwenqi.app.ui.theme.uiBorderStroke
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.ui.components.CenteredDialog
import com.lianwenqi.app.ui.components.dialogContentTouchShield
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** 阅读预览与章节编辑共用；颜色暂存在弹窗内，确认后才应用。 */
@Composable
fun ReaderColorPickerDialog(
    title: String,
    initial: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = bookDetailColors()
    val hsv = remember(initial) {
        FloatArray(3).also { AndroidColor.colorToHSV(initial, it) }
    }
    var hue by rememberSaveable(initial) { mutableFloatStateOf(hsv[0]) }
    var saturation by rememberSaveable(initial) { mutableFloatStateOf(hsv[1]) }
    var value by rememberSaveable(initial) { mutableFloatStateOf(hsv[2]) }
    val argb = AndroidColor.HSVToColor(floatArrayOf(hue, saturation, value))
    val actionShape = RoundedCornerShape(12.dp)

    CenteredDialog(onDismissRequest = onDismiss, modifier = Modifier.padding(24.dp)) {
        Surface(
            modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth().heightIn(max = maxHeight)
                .testTag("reader-color-picker-dialog").dialogContentTouchShield(),
            color = overlayColor(colors.page),
            contentColor = colors.text,
            shape = RoundedCornerShape(24.dp),
            border = uiBorderStroke(1.dp, colors.divider)
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        Modifier.size(42.dp).background(appColors.accentSoft, actionShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Palette, null, Modifier.size(22.dp), tint = colors.accent)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            title, Modifier.semantics { heading() },
                            fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold
                        )
                        Text("选择喜欢的颜色，确认后应用", color = colors.secondary, fontSize = 12.sp, lineHeight = 18.sp)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, "关闭$title", Modifier.size(20.dp), tint = colors.secondary)
                    }
                }
                HorizontalDivider(color = colors.divider)
                Column(
                    Modifier.weight(1f, fill = false).fillMaxWidth()
                        .verticalScroll(rememberScrollState()).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = colors.statusBar,
                        border = uiBorderStroke(1.dp, colors.divider)
                    ) {
                        Column(
                            Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            ReaderColorWheel(hue, saturation, value) { h, s, v ->
                                hue = h
                                saturation = s
                                value = v
                            }
                            Text(
                                "拖动色环选择色相，方块调整深浅",
                                color = colors.secondary, fontSize = 11.sp, lineHeight = 18.sp
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ColorPreview("原色", initial, colors, Modifier.weight(1f))
                        ColorPreview("新色", argb, colors, Modifier.weight(1f).testTag("reader-color-value"))
                    }
                }
                HorizontalDivider(color = colors.divider)
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = actionShape,
                        border = uiBorderStroke(1.dp, colors.divider),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.text)
                    ) { Text("取消", fontSize = 14.sp) }
                    Button(
                        onClick = { onConfirm(argb) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = actionShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = if (colors.page.luminance() < 0.5f) colors.page else Color.White
                        )
                    ) { Text("确定", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

@Composable
private fun ColorPreview(label: String, argb: Int, colors: BookDetailColors, modifier: Modifier) {
    Column(
        modifier.background(colors.statusBar, RoundedCornerShape(12.dp))
            .uiBorder(1.dp, colors.divider, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(20.dp).background(Color(argb), CircleShape).uiBorder(1.dp, colors.divider, CircleShape))
            Text(label, color = colors.secondary, fontSize = 12.sp, lineHeight = 18.sp)
        }
        Text(
            "#%06X".format(0xFFFFFF and argb), color = colors.text,
            fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 20.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun ReaderColorWheel(
    hue: Float,
    saturation: Float,
    value: Float,
    onChange: (Float, Float, Float) -> Unit
) {
    // 绘制和触摸使用同一几何尺寸；手势开始后固定调节色相或方块，避免拖动越界跳色。
    val latestOnChange by androidx.compose.runtime.rememberUpdatedState(onChange)
    val latestHsv by androidx.compose.runtime.rememberUpdatedState(floatArrayOf(hue, saturation, value))
    Canvas(
        Modifier.widthIn(max = 236.dp).fillMaxWidth().aspectRatio(1f)
            .testTag("reader-color-wheel").semantics { contentDescription = "色环与明度选色区" }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val minSide = min(size.width, size.height).toFloat()
                    val outer = minSide / 2f
                    val inner = outer - minSide * 0.13f
                    val half = minSide * 0.201f
                    val dx = down.position.x - center.x
                    val dy = down.position.y - center.y
                    val distance = hypot(dx, dy)
                    val changingHue = distance in inner..outer
                    val changingSquare = abs(dx) <= half && abs(dy) <= half
                    if (!changingHue && !changingSquare) return@awaitEachGesture
                    fun apply(position: Offset) {
                        val current = latestHsv
                        val x = position.x - center.x
                        val y = position.y - center.y
                        if (changingHue) {
                            val angle = (Math.toDegrees(atan2(y.toDouble(), x.toDouble())).toFloat() + 360f) % 360f
                            latestOnChange(angle, current[1], current[2])
                        } else {
                            latestOnChange(
                                current[0],
                                ((x + half) / (half * 2f)).coerceIn(0f, 1f),
                                (1f - (y + half) / (half * 2f)).coerceIn(0f, 1f)
                            )
                        }
                    }
                    apply(down.position)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        apply(change.position)
                        change.consume()
                    }
                }
            }
    ) {
        val outer = size.minDimension / 2f
        val ringStroke = size.minDimension * 0.13f
        val radius = outer - ringStroke / 2f
        for (i in 0 until 360) {
            drawArc(
                color = Color(AndroidColor.HSVToColor(floatArrayOf(i.toFloat(), 1f, 1f))),
                startAngle = i.toFloat(), sweepAngle = 1.3f, useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2f, radius * 2f), style = Stroke(width = ringStroke)
            )
        }
        val half = size.minDimension * 0.201f
        val topLeft = Offset(center.x - half, center.y - half)
        val square = Size(half * 2f, half * 2f)
        drawRect(
            brush = Brush.horizontalGradient(
                listOf(Color.White, Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))),
                startX = topLeft.x, endX = topLeft.x + square.width
            ),
            topLeft = topLeft, size = square
        )
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color.Transparent, Color.Black), startY = topLeft.y, endY = topLeft.y + square.height
            ),
            topLeft = topLeft, size = square
        )
        val angle = Math.toRadians(hue.toDouble())
        val huePosition = Offset(center.x + cos(angle).toFloat() * radius, center.y + sin(angle).toFloat() * radius)
        val selection = Offset(topLeft.x + saturation * square.width, topLeft.y + (1f - value) * square.height)
        listOf(huePosition, selection).forEach { point ->
            drawCircle(Color.Black.copy(alpha = 0.5f), radius = 8.dp.toPx(), center = point, style = Stroke(4.dp.toPx()))
            drawCircle(Color.White, radius = 8.dp.toPx(), center = point, style = Stroke(2.dp.toPx()))
        }
    }
}
