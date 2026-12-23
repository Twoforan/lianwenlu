package io.legado.app.feature.reader.core.transition

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

data class CurlPoint(val x: Float, val y: Float) {
    val isFinite: Boolean get() = x.isFinite() && y.isFinite()
}

data class CurlMirror(
    val scaleX: Float,
    val skewX: Float,
    val skewY: Float,
    val scaleY: Float,
    val translateX: Float,
    val translateY: Float,
)

data class PageCurlFrame(
    val touch: CurlPoint,
    val corner: CurlPoint,
    val control1: CurlPoint,
    val control2: CurlPoint,
    val start1: CurlPoint,
    val start2: CurlPoint,
    val end1: CurlPoint,
    val end2: CurlPoint,
    val vertex1: CurlPoint,
    val vertex2: CurlPoint,
    val degrees: Float,
    val touchToCornerDistance: Float,
    val mirror: CurlMirror,
) {
    val isValid: Boolean get() = listOf(
        touch, corner, control1, control2, start1, start2, end1, end2, vertex1, vertex2,
    ).all(CurlPoint::isFinite)
}

/**
 * 折页三道阴影的峰值颜色。渐变结构与色相沿用原版 GradientDrawable
 * （0xFF111111 / 0x80111111 / 0xB0333333），峰值 alpha 整体按约六成调轻：
 * 全不透明的折缝黑边是"阴影偏重"观感的主要来源。
 */
object ReaderCurlVisualPolicy {
    val backShadowDarkArgb: Int = 0x99111111.toInt()
    val frontShadowDarkArgb: Int = 0x4D111111.toInt()
    val folderShadowDarkArgb: Int = 0x73333333.toInt()
}

object ReaderCurlTouchPolicy {
    /**
     * 收尾下限占基准的比例。
     *
     * 下限跟着基准走而不是写死 90ms：写死会让快速挡的短距离收尾慢得不成比例
     * （90 / 240 = 37%，而 90 / 540 只有 17%），换挡就不再是「整体快慢」。
     * 360ms 基准下这正好是原来的 90ms，默认挡逐帧不变。
     */
    private const val MIN_SETTLE_FRACTION = .25f

    /**
     * 仿真折页收尾时长：按剩余折页距离折算到 [baseDurationMillis]（由当前挡位给定，
     * 见 [ReaderPageTurnSpeed]）。
     */
    fun settleDurationMillis(
        currentX: Float,
        targetX: Float,
        pageWidth: Float,
        baseDurationMillis: Int = ReaderPageTurnSpeed.BASE_DURATION_MILLIS,
    ): Int {
        if (pageWidth <= 0f || baseDurationMillis <= 0) return 0
        val distance = abs(targetX - currentX)
        if (distance < .01f) return 0
        // A one- or two-pixel final travel previously rounded to 0 ms, committing the page
        // before Compose had a chance to present the final curl frame.
        val minDurationMillis = (baseDurationMillis * MIN_SETTLE_FRACTION).toInt().coerceAtLeast(1)
        return (baseDurationMillis * distance / pageWidth).toInt().coerceAtLeast(minDurationMillis)
    }

    /**
     * Keeps the first visible curl clear of its locked corner after horizontal drag capture.
     * This creates a small, deterministic "snap" into a drawable fold instead of allowing the
     * Bezier controls to collapse while the finger is still on the page edge.
     */
    fun dragX(
        direction: ReaderTurnDirection,
        rawX: Float,
        pageWidth: Float,
        snapFraction: Float = .04f,
    ): Float {
        if (pageWidth <= 0f) return rawX
        val inset = (pageWidth * snapFraction).coerceAtLeast(1f)
        return when (direction) {
            ReaderTurnDirection.PREVIOUS -> rawX.coerceIn(inset, pageWidth)
            ReaderTurnDirection.NEXT -> rawX.coerceIn(0f, pageWidth - inset)
        }
    }

    fun settledX(
        direction: ReaderTurnDirection,
        committed: Boolean,
        pageWidth: Float,
        cornerX: Float = pageWidth,
    ): Float = when {
        // A left-hand fold travels twice the sheet width to clear the right edge.
        cornerX == 0f -> if (committed) 2f * pageWidth else 0f
        direction == ReaderTurnDirection.PREVIOUS -> if (committed) pageWidth else -pageWidth
        else -> if (committed) -pageWidth else pageWidth
    }

    fun isCornerDrag(capturedY: Float, pageHeight: Float): Boolean =
        capturedY <= pageHeight / 3f || capturedY >= pageHeight * 2f / 3f

    /** Lock the physical corner on down. A tap or a middle-band back turn brings the previous sheet in. */
    fun corner(
        direction: ReaderTurnDirection,
        capturedY: Float,
        pageWidth: Float,
        pageHeight: Float,
        automatic: Boolean,
    ): CurlPoint {
        val previous = direction == ReaderTurnDirection.PREVIOUS
        if (previous && (automatic || !isCornerDrag(capturedY, pageHeight))) {
            return CurlPoint(pageWidth, pageHeight)
        }
        return CurlPoint(if (previous) 0f else pageWidth, if (capturedY <= pageHeight / 2f) 0f else pageHeight)
    }

    fun settledY(cornerY: Float, pageHeight: Float): Float =
        if (cornerY <= pageHeight / 2f) 1f else pageHeight

    fun dragY(
        corner: CurlPoint,
        capturedY: Float,
        currentX: Float,
        currentY: Float,
        pageWidth: Float,
        pageHeight: Float,
    ): Float {
        if (!isCornerDrag(capturedY, pageHeight)) return settledY(corner.y, pageHeight)
        // The first Bezier start lies 3/4 * (dx + dy² / dx) from the gripped edge.
        // Limit only the height so a steep drag never pulls the fold back horizontally.
        val dx = abs(currentX - corner.x).coerceAtMost(pageWidth)
        val reach = sqrt(dx * (4f * pageWidth / 3f - dx)) * .999f
        return currentY.coerceIn(corner.y - reach, corner.y + reach)
    }

    /** A tap starts and ends flat. Lift the paper only while the fold is crossing the page. */
    fun automaticY(cornerY: Float, width: Float, height: Float, fraction: Float): Float {
        val lift = minOf(height * .1f, width * .2f) * 4f * fraction * (1f - fraction)
        return if (cornerY == 0f) lift else height - lift
    }
}

/** Pure page-curl geometry, ported from the mature SimulationPageDelegate algorithm. */
object PageCurlGeometry {
    fun calculate(
        width: Float,
        height: Float,
        inputX: Float,
        inputY: Float,
        lockedCorner: CurlPoint? = null,
    ): PageCurlFrame? {
        if (width <= 0f || height <= 0f) return null
        val corner = lockedCorner ?: CurlPoint(
            if (inputX <= width / 2f) 0f else width,
            if (inputY <= height / 2f) 0f else height,
        )
        // 收尾动画把触点送出页外让折页连同阴影滑出屏幕；页外触点保持原值走原始
        // 贝塞尔计算（对照原版 calcPoints 仅在触点页内时做收拢修正），页内仍收敛
        // 到 .1f 边界避免 0 值退化。
        var touch = CurlPoint(
            if (inputX < 0f || inputX > width) inputX else inputX.coerceIn(.1f, width - .1f),
            inputY.coerceIn(.1f, height - .1f),
        )
        fun controls(point: CurlPoint): Pair<CurlPoint, CurlPoint> {
            val middleX = (point.x + corner.x) / 2f
            val middleY = (point.y + corner.y) / 2f
            val dx = (corner.x - middleX).takeUnless { abs(it) < .0001f } ?: .0001f
            val dy = (corner.y - middleY).takeUnless { abs(it) < .0001f } ?: .1f
            return CurlPoint(middleX - (corner.y - middleY) * (corner.y - middleY) / dx, corner.y) to
                CurlPoint(corner.x, middleY - (corner.x - middleX) * (corner.x - middleX) / dy)
        }
        var (control1, control2) = controls(touch)
        var start1 = CurlPoint(control1.x - (corner.x - control1.x) / 2f, corner.y)
        if (touch.x > 0f && touch.x < width && start1.x !in 0f..width) {
            if (start1.x < 0f) start1 = CurlPoint(width - start1.x, start1.y)
            val f1 = abs(corner.x - touch.x).coerceAtLeast(.1f)
            val f2 = width * f1 / start1.x
            val adjustedX = abs(corner.x - f2)
            val f3 = abs(corner.x - adjustedX) * abs(corner.y - touch.y) / f1
            touch = CurlPoint(adjustedX, abs(corner.y - f3))
            val controls = controls(touch)
            control1 = controls.first
            control2 = controls.second
            start1 = CurlPoint(control1.x - (corner.x - control1.x) / 2f, corner.y)
        }
        val start2 = CurlPoint(corner.x, control2.y - (corner.y - control2.y) / 2f)
        // The start1–start2 line bisects both touch-to-control segments. Taking their
        // midpoints also works at 45°, where one segment is vertical and has no slope.
        val end1 = midpoint(touch, control1)
        val end2 = midpoint(touch, control2)
        val vertex1 = CurlPoint((start1.x + 2f * control1.x + end1.x) / 4f, (2f * control1.y + start1.y + end1.y) / 4f)
        val vertex2 = CurlPoint((start2.x + 2f * control2.x + end2.x) / 4f, (2f * control2.y + start2.y + end2.y) / 4f)
        val distance = hypot((touch.x - corner.x).toDouble(), (touch.y - corner.y).toDouble()).toFloat()
        val degrees = (atan2((control1.x - corner.x).toDouble(), (control2.y - corner.y).toDouble()) * 180.0 / PI).toFloat()
        val mirror = mirror(corner, control1, control2)
        return PageCurlFrame(touch, corner, control1, control2, start1, start2, end1, end2, vertex1, vertex2, degrees, distance, mirror).takeIf(PageCurlFrame::isValid)
    }

    private fun midpoint(a: CurlPoint, b: CurlPoint) = CurlPoint((a.x + b.x) / 2f, (a.y + b.y) / 2f)

    private fun mirror(corner: CurlPoint, c1: CurlPoint, c2: CurlPoint): CurlMirror {
        val distance = hypot((corner.x - c1.x).toDouble(), (c2.y - corner.y).toDouble()).toFloat().coerceAtLeast(.0001f)
        val f8 = (corner.x - c1.x) / distance
        val f9 = (c2.y - corner.y) / distance
        val sx = 1f - 2f * f9 * f9
        val skew = 2f * f8 * f9
        val sy = 1f - 2f * f8 * f8
        return CurlMirror(sx, skew, skew, sy, c1.x - (sx * c1.x + skew * c1.y), c1.y - (skew * c1.x + sy * c1.y))
    }
}
