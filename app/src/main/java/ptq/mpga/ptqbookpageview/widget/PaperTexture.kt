package ptq.mpga.ptqbookpageview.widget

import android.graphics.Bitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb

/** 前后页共用一张无字底图。仅在组件生成页面快照时绘制，翻动期间复用。 */
class PaperTexture(private val base: Color) {
    internal var bitmap: Bitmap? = null
        private set

    val capture = Modifier.drawWithContent {
        val original = drawContext.canvas
        val width = size.width.toInt()
        val height = size.height.toInt()
        if (original.nativeCanvas.isHardwareAccelerated || width <= 0 || height <= 0) {
            drawContent()
        } else {
            val texture = bitmap?.takeIf { it.width == width && it.height == height }
                ?: Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565).also { bitmap = it }
            texture.eraseColor(base.toArgb())
            drawContext.canvas = Canvas(texture.asImageBitmap())
            try {
                drawContent()
            } finally {
                drawContext.canvas = original
            }
            original.nativeCanvas.drawBitmap(texture, 0f, 0f, null)
        }
    }
}

/** 折痕是原始纸角 C 和翻起纸角 H 的垂直平分线。 */
internal fun paperReflection(cx: Float, cy: Float, hx: Float, hy: Float): FloatArray? {
    val dx = hx - cx
    val dy = hy - cy
    val lengthSquared = dx * dx + dy * dy
    if (!lengthSquared.isFinite() || lengthSquared < 0.0001f) return null
    val a = (dy * dy - dx * dx) / lengthSquared
    val b = -2f * dx * dy / lengthSquared
    return floatArrayOf(
        a, b, hx - a * cx - b * cy,
        b, -a, hy - b * cx + a * cy,
        0f, 0f, 1f
    )
}
