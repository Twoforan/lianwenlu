package io.legado.app.feature.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import io.legado.app.feature.reader.core.transition.*
import kotlin.math.*

internal fun DrawScope.drawClassic(
    renderPaths: ReaderCurlRenderPaths,
    background: Color, ink: Float, x: Float, y: Float, corner: CurlPoint, progress: Float,
    drawBase: DrawScope.(alpha: Float) -> Unit, drawReveal: DrawScope.() -> Unit
) {
    val frame = PageCurlGeometry.calculate(size.width, size.height, x, y, corner)
    if (frame == null) {
        drawReveal()
        val travel = if (corner.x == 0f) size.width else -size.width
        translate(left = travel * progress) { drawBase(1f) }
        return
    }
    val paths = renderPaths.update(frame, size.width, size.height)
    drawBase(1f)
    clipPath(paths.front) {
        clipPath(paths.reveal) {
            drawReveal()
            drawCurlBackShadow(frame)
        }
        clipPath(paths.back) {
            drawRect(background)
            if (ink > 0f) withTransform({
                transform(paths.mirror)
                clipRect(0f, 0f, size.width, size.height)
            }) { drawBase(ink) }
            drawCurlFolderShadow(frame)
        }
    }
    drawCurlFrontShadows(frame, paths)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCurlFrontShadows(
    frame: PageCurlFrame,
    paths: ReaderCurlRenderPaths,
) {
    val curlPath = paths.front
    val reverse = frame.corner.x == 0f && frame.corner.y == size.height || frame.corner.x == size.width && frame.corner.y == 0f
    // 两条正面阴影共用同一个"折页之外"的裁剪：合成一次裁剪遮罩，别为每条阴影各来一次。
    clipPath(curlPath, ClipOp.Difference) {
        clipPath(paths.frontShadowHorizontal) {
            val left = if (reverse) frame.control1.x else frame.control1.x - 25f
            val right = if (reverse) frame.control1.x + 25f else frame.control1.x + 1f
            val rotation = (atan2(
                (frame.touch.x - frame.control1.x).toDouble(),
                (frame.control1.y - frame.touch.y).toDouble()
            ) * 180.0 / PI).toFloat()
            withTransform({ rotate(rotation, Offset(frame.control1.x, frame.control1.y)) }) {
                drawRect(
                    Brush.horizontalGradient(
                        if (reverse) listOf(
                            Color(ReaderCurlVisualPolicy.frontShadowDarkArgb),
                            Color.Transparent
                        ) else listOf(
                            Color.Transparent,
                            Color(ReaderCurlVisualPolicy.frontShadowDarkArgb)
                        ),
                        left,
                        right
                    ),
                    Offset(
                        left,
                        frame.control1.y - hypot(
                            size.width.toDouble(),
                            size.height.toDouble()
                        ).toFloat()
                    ),
                    Size(
                        right - left,
                        hypot(size.width.toDouble(), size.height.toDouble()).toFloat()
                    )
                )
            }
        }
        clipPath(paths.frontShadowVertical) {
            val top = if (reverse) frame.control2.y else frame.control2.y - 25f
            val bottom = if (reverse) frame.control2.y + 25f else frame.control2.y + 1f
            val rotation = (atan2(
                (frame.control2.y - frame.touch.y).toDouble(),
                (frame.control2.x - frame.touch.x).toDouble()
            ) * 180.0 / PI).toFloat()
            val diagonal = hypot(size.width.toDouble(), size.height.toDouble()).toFloat()
            val adjustedY =
                if (frame.control2.y < 0f) frame.control2.y - size.height else frame.control2.y
            val hmg = hypot(frame.control2.x.toDouble(), adjustedY.toDouble()).toFloat()
            val left =
                if (hmg > diagonal) frame.control2.x - 25f - hmg else frame.control2.x - diagonal
            val right = if (hmg > diagonal) frame.control2.x + diagonal - hmg else frame.control2.x
            withTransform({ rotate(rotation, Offset(frame.control2.x, frame.control2.y)) }) {
                drawRect(
                    Brush.verticalGradient(
                        if (reverse) listOf(
                            Color(ReaderCurlVisualPolicy.frontShadowDarkArgb),
                            Color.Transparent
                        ) else listOf(
                            Color.Transparent,
                            Color(ReaderCurlVisualPolicy.frontShadowDarkArgb)
                        ),
                        top,
                        bottom
                    ), Offset(left, top), Size(right - left, bottom - top)
                )
            }
        }
    }
}

/** 清空并重建一个复用的 [Path]（`rewind()` 保留内部缓冲，不逐帧新建）。 */
private inline fun Path.rebuild(block: Path.() -> Unit) {
    rewind()
    block()
}

/**
 * 折页每帧重用的绘制载体，对照旧 `SimulationPageDelegate` 的成员 `mPath0/mPath1/mMatrix`：
 * 折页是 60/120fps 热路径，逐帧新建 5 个 `Path` 只会给 GC 添压力。
 */
internal class ReaderCurlRenderPaths {
    val front = Path()
    val reveal = Path()
    val back = Path()
    val frontShadowHorizontal = Path()
    val frontShadowVertical = Path()
    val mirror = Matrix()

    fun update(frame: PageCurlFrame, width: Float, height: Float): ReaderCurlRenderPaths {
        val reverse = frame.corner.x == 0f && frame.corner.y == height ||
                frame.corner.x == width && frame.corner.y == 0f
        val angle = if (reverse) {
            PI / 4 - atan2(
                (frame.control1.y - frame.touch.y).toDouble(),
                (frame.touch.x - frame.control1.x).toDouble()
            )
        } else {
            PI / 4 - atan2(
                (frame.touch.y - frame.control1.y).toDouble(),
                (frame.touch.x - frame.control1.x).toDouble()
            )
        }
        val shadowX = (frame.touch.x + 25f * 1.414f * cos(angle)).toFloat()
        val shadowY =
            (frame.touch.y + (if (reverse) 1 else -1) * 25f * 1.414f * sin(angle)).toFloat()
        front.rebuild {
            moveTo(frame.start1.x, frame.start1.y)
            quadraticTo(frame.control1.x, frame.control1.y, frame.end1.x, frame.end1.y)
            lineTo(frame.touch.x, frame.touch.y); lineTo(frame.end2.x, frame.end2.y)
            quadraticTo(frame.control2.x, frame.control2.y, frame.start2.x, frame.start2.y)
            lineTo(frame.corner.x, frame.corner.y); close()
        }
        reveal.rebuild {
            moveTo(frame.start1.x, frame.start1.y); lineTo(frame.vertex1.x, frame.vertex1.y)
            lineTo(frame.vertex2.x, frame.vertex2.y)
            lineTo(frame.start2.x, frame.start2.y); lineTo(frame.corner.x, frame.corner.y); close()
        }
        back.rebuild {
            moveTo(frame.vertex2.x, frame.vertex2.y); lineTo(frame.vertex1.x, frame.vertex1.y)
            lineTo(frame.end1.x, frame.end1.y)
            lineTo(frame.touch.x, frame.touch.y); lineTo(frame.end2.x, frame.end2.y); close()
        }
        frontShadowHorizontal.rebuild {
            moveTo(shadowX, shadowY); lineTo(frame.touch.x, frame.touch.y)
            lineTo(frame.control1.x, frame.control1.y)
            lineTo(frame.start1.x, frame.start1.y); close()
        }
        frontShadowVertical.rebuild {
            moveTo(shadowX, shadowY); lineTo(frame.touch.x, frame.touch.y)
            lineTo(frame.control2.x, frame.control2.y)
            lineTo(frame.start2.x, frame.start2.y); close()
        }
        mirror.values[Matrix.ScaleX] = frame.mirror.scaleX
        mirror.values[Matrix.SkewX] = frame.mirror.skewX
        mirror.values[Matrix.SkewY] = frame.mirror.skewY
        mirror.values[Matrix.ScaleY] = frame.mirror.scaleY
        mirror.values[Matrix.TranslateX] = frame.mirror.translateX
        mirror.values[Matrix.TranslateY] = frame.mirror.translateY
        return this
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCurlBackShadow(frame: PageCurlFrame) {
    val reverse = frame.corner.x == 0f && frame.corner.y == size.height || frame.corner.x == size.width && frame.corner.y == 0f
    val shadowWidth = frame.touchToCornerDistance / 4f
    val left = if (reverse) frame.start1.x else frame.start1.x - shadowWidth
    val right = if (reverse) frame.start1.x + shadowWidth else frame.start1.x
    if (right <= left) return
    withTransform({ rotate(frame.degrees, Offset(frame.start1.x, frame.start1.y)) }) {
        drawRect(Brush.horizontalGradient(if (reverse) listOf(Color(ReaderCurlVisualPolicy.backShadowDarkArgb), Color.Transparent) else listOf(Color.Transparent, Color(ReaderCurlVisualPolicy.backShadowDarkArgb)), left, right), Offset(left, frame.start1.y), Size(right - left, hypot(size.width.toDouble(), size.height.toDouble()).toFloat()))
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCurlFolderShadow(frame: PageCurlFrame) {
    val width = minOf(abs((frame.start1.x - frame.control1.x) / 2f), abs((frame.start2.y - frame.control2.y) / 2f)).coerceAtLeast(1f)
    val reverse = frame.corner.x == 0f && frame.corner.y == size.height || frame.corner.x == size.width && frame.corner.y == 0f
    val left = if (reverse) frame.start1.x - 1f else frame.start1.x - width - 1f
    val right = if (reverse) frame.start1.x + width + 1f else frame.start1.x + 1f
    withTransform({ rotate(frame.degrees, Offset(frame.start1.x, frame.start1.y)) }) {
        drawRect(Brush.horizontalGradient(if (reverse) listOf(Color.Transparent, Color(ReaderCurlVisualPolicy.folderShadowDarkArgb)) else listOf(Color(ReaderCurlVisualPolicy.folderShadowDarkArgb), Color.Transparent), left, right), Offset(left, frame.start1.y), Size(right - left, hypot(size.width.toDouble(), size.height.toDouble()).toFloat()))
    }
}
