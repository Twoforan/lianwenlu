package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.ui.theme.appColors
import kotlin.random.Random

/** 以 360 × 144 为画幅。山脊和水纹只在尺寸、色板变化时重建。 */
@Composable
internal fun InkLandscape(modifier: Modifier) {
    val colors = appColors
    val ink = colors.accent
    Box(modifier.drawWithCache {
        val random = Random(43)
        // 在手绘山脊的折点间逐级细分，保留远山的细碎轮廓。
        fun ridge(vararg points: Pair<Int, Int>) = Path().apply {
            fun slope(x: Float, y: Float, right: Float, end: Float) {
                if (right - x < 1.2f) {
                    lineTo(right, end)
                    return
                }
                val mid = (x + right) / 2
                val peak = (y + end) / 2 + (random.nextFloat() - 0.5f) * (right - x) * 0.34f
                slope(x, y, mid, peak)
                slope(mid, peak, right, end)
            }
            moveTo(points.first().first.toFloat(), points.first().second.toFloat())
            points.toList().zipWithNext { a, b ->
                slope(a.first.toFloat(), a.second.toFloat(), b.first.toFloat(), b.second.toFloat())
            }
            lineTo(points.last().first.toFloat(), 144f)
            lineTo(points.first().first.toFloat(), 144f)
            close()
        }
        val far = ridge(95 to 100, 158 to 78, 184 to 55, 195 to 60, 216 to 44, 256 to 72,
            289 to 49, 295 to 50, 327 to 24, 360 to 47)
        val middle = ridge(85 to 118, 177 to 87, 196 to 68, 224 to 79, 271 to 52,
            281 to 61, 297 to 53, 335 to 71, 360 to 58)
        val near = ridge(184 to 110, 245 to 90, 289 to 74, 313 to 51, 323 to 54,
            346 to 35, 360 to 27)
        val bank = ridge(259 to 123, 299 to 110, 329 to 89, 337 to 90, 360 to 72)
        val shore = ridge(0 to 108, 31 to 114, 55 to 112, 77 to 120, 148 to 139, 173 to 144)
        val ripples = Path().apply {
            repeat(45) {
                val x = 146f + random.nextFloat() * 192f
                val y = 104f + random.nextFloat() * 40f
                moveTo(x, y)
                relativeLineTo(2f + random.nextFloat() * 19f, 0f)
            }
        }
        val sun = Path().apply { addOval(Rect(Offset(264f, 34f), 17f)) }
        val sky = if (colors.night) {
            val cutout = Path().apply { addOval(Rect(Offset(270f, 29f), 15f)) }
            Path.combine(PathOperation.Difference, sun, cutout)
        } else sun
        val bird = Path().apply {
            moveTo(-6f, -2f)
            quadraticTo(-2f, -2f, 0f, 1f)
            quadraticTo(1f, -3f, 5f, -4f)
            quadraticTo(1f, -1f, 0f, 3f)
            quadraticTo(-2f, 0f, -6f, -2f)
        }
        val boat = Path().apply {
            moveTo(213f, 117f)
            quadraticTo(228f, 120f, 244f, 116f)
            lineTo(239f, 121f)
            lineTo(218f, 121f)
            close()
            moveTo(222f, 118f)
            cubicTo(222f, 111f, 234f, 110f, 235f, 118f)
            close()
        }
        // 七字题诗放大时也要在文字下方留白，晕染覆盖整张卡片，避免窄屏出现接缝。
        val textEnd = 22.dp.toPx() + 7 * 15.sp.toPx()
        val veil = Brush.horizontalGradient(
            listOf(colors.surface, colors.surface.copy(alpha = 0f)),
            startX = textEnd - 40.dp.toPx(), endX = textEnd + 64.dp.toPx()
        )
        fun wash(top: Float, bottom: Float, opacity: Float) = Brush.verticalGradient(
            listOf(ink.copy(alpha = opacity), ink.copy(alpha = 0f)), top, bottom
        )
        val distantWash = wash(44f, 95f, 0.20f)
        val middleWash = wash(57f, 100f, 0.32f)
        val nearWash = wash(52f, 111f, 0.64f)
        val bankWash = wash(72f, 125f, 0.84f)
        onDrawBehind {
            // 等比绘制日月和飞鸟，宽屏时把画面靠右，留出题字。
            val scale = minOf(size.width / 360f, size.height / 144f)
            translate(size.width - 360f * scale, size.height - 144f * scale) {
                scale(scale, scale, Offset.Zero) {
                    drawPath(sky, ink, alpha = 0.80f)
                    drawPath(far, distantWash)
                    drawPath(middle, middleWash)
                    drawPath(near, nearWash)
                    drawPath(bank, bankWash)
                    drawPath(shore, ink, alpha = 0.16f)
                    drawPath(ripples, ink, alpha = 0.28f, style = Stroke(0.55f))
                    drawPath(boat, ink, alpha = 0.90f)
                    drawLine(ink, Offset(218f, 113f), Offset(212f, 123f), strokeWidth = 0.8f)
                    translate(207f, 30f) { drawPath(bird, ink) }
                    translate(193f, 37f) { scale(0.68f, Offset.Zero) { drawPath(bird, ink) } }
                    translate(221f, 34f) { scale(0.55f, Offset.Zero) { drawPath(bird, ink) } }
                }
            }
            drawRect(veil)
        }
    })
}
