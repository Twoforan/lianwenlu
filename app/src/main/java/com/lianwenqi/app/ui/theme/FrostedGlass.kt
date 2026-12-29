package com.lianwenqi.app.ui.theme

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private data class Backdrop(val image: ImageBitmap, val size: IntSize, val origin: Offset)
private val LocalBackdrop = compositionLocalOf<Backdrop?> { null }

private data class Wallpaper(val path: String, val photo: Bitmap, val blurred: ImageBitmap?)

/** 路径改变只重启加载任务，不重置已显示的图。原图和磨砂底图就绪后在同一帧替换。 */
@Composable
private fun rememberWallpaper(path: String?, blurSize: IntSize?, step: Float): Wallpaper? {
    // 明确恢复默认时立即移除旧图，同时取消未完成的解码。
    if (path == null) return null
    var wallpaper by remember { mutableStateOf<Wallpaper?>(null) }
    LaunchedEffect(path, blurSize, step) {
        if (blurSize != null && (blurSize.width <= 0 || blurSize.height <= 0)) return@LaunchedEffect
        // 窗口尺寸变化只重新模糊，不重复读取原图。解码失败则回退到默认背景。
        val source = wallpaper?.takeIf { it.path == path }?.photo
            ?: withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path) }
        wallpaper = source?.let { photo ->
            val blurred = if (blurSize == null) null else withContext(Dispatchers.Default) {
                blurWallpaper(photo, blurSize, step)
            }
            Wallpaper(path, photo, blurred)
        }
    }
    return wallpaper
}

/** 仅在主界面与设置子页提供透明色板。页面树保持稳定，切换时保留滚动位置和输入。 */
@Composable
internal fun FrostedPage(path: String? = null, content: @Composable () -> Unit) {
    val enabled = LocalFrostedGlass.current
    val base = appColors
    val original = LocalThemeAccent.current.palette(base.night, enabled)
    val percent = LocalNavigationTransparency.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val step = with(LocalDensity.current) { 3.dp.toPx() }
    val wallpaper = rememberWallpaper(path, if (enabled) size else null, step)
    val photo = wallpaper?.photo
    val backdrop = wallpaper?.blurred?.let { Backdrop(it, size, origin) }
    val wallpaperOnly = !enabled && photo != null
    val palette = remember(original, percent, wallpaperOnly) {
        original.adjusted(percent, wallpaperOnly)
    }
    val scheme = MaterialTheme.colorScheme
    val colors = remember(scheme, palette) {
        if (!enabled) scheme.copy(background = palette.page) else scheme.copy(
            background = palette.page, surface = palette.surface, surfaceVariant = palette.page,
            surfaceContainerLowest = palette.surface, surfaceContainerLow = palette.surface,
            surfaceContainer = palette.surface, surfaceBright = palette.surface, surfaceDim = palette.page,
            // 弹窗背后可能有正文，保留足够的遮盖力。
            surfaceContainerHigh = palette.overlay,
            surfaceContainerHighest = palette.overlay,
            primaryContainer = palette.accentSoft, secondaryContainer = palette.accentSoft,
            tertiaryContainer = palette.accentSoft, onSurfaceVariant = palette.muted,
            outlineVariant = palette.divider
        )
    }

    val background = if (!enabled) Modifier else Modifier
        .onGloballyPositioned {
            size = it.size
            origin = it.positionInRoot()
        }
        .background(Brush.linearGradient(listOf(
            lerp(base.page, base.accent, 0.23f), base.page,
            lerp(base.page, base.accent, 0.15f), lerp(base.page, base.accent, 0.32f)
        )))
    Box(Modifier.fillMaxSize().then(background)) {
        if (photo != null) {
            Image(photo.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            // 给标题、图墙书名等直接位于壁纸上的文字留出明暗对比。
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                base.page.copy(alpha = 0.66f), base.page.copy(alpha = 0.24f),
                base.page.copy(alpha = 0.28f)
            ))))
        }
        CompositionLocalProvider(LocalPagePalette provides palette, LocalFrostedSurfaces provides enabled, LocalBackdrop provides backdrop) {
            MaterialTheme(colorScheme = colors, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes,
                content = content)
        }
    }
}

/**
 * 所有 Android 版本共用一张低分辨率磨砂底图。按屏幕中心裁切后，在约 3dp 的采样网格上
 * 进行两轮横纵盒式模糊。只在背景或窗口尺寸改变时生成，与列表项数量、滚动位置无关。
 */
private fun blurWallpaper(source: Bitmap, size: IntSize, step: Float): ImageBitmap {
    val w = (size.width / step).roundToInt().coerceAtLeast(1)
    val h = (size.height / step).roundToInt().coerceAtLeast(1)
    val scale = maxOf(w.toFloat() / source.width, h.toFloat() / source.height)
    val dx = (w - source.width * scale) / 2f
    val dy = (h - source.height * scale) / 2f
    val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    Canvas(result).drawBitmap(source, null, RectF(dx, dy, w - dx, h - dy), Paint(Paint.FILTER_BITMAP_FLAG))
    val pixels = IntArray(w * h)
    val temp = IntArray(w * h)
    result.getPixels(pixels, 0, w, 0, 0, w, h)
    // 背景存储为不透明 JPEG。每次把结果转置，复用同一水平方向的滑动窗口。
    fun pass(input: IntArray, output: IntArray, width: Int, height: Int) {
        for (y in 0 until height) {
            var r = 0
            var g = 0
            var b = 0
            fun add(x: Int, sign: Int) {
                val pixel = input[y * width + x.coerceIn(0, width - 1)]
                r += ((pixel shr 16) and 255) * sign
                g += ((pixel shr 8) and 255) * sign
                b += (pixel and 255) * sign
            }
            for (x in -3..3) add(x, 1)
            for (x in 0 until width) {
                output[x * height + y] = android.graphics.Color.rgb(r / 7, g / 7, b / 7)
                add(x - 3, -1)
                add(x + 4, 1)
            }
        }
    }
    repeat(2) {
        pass(pixels, temp, w, h)
        pass(temp, pixels, h, w)
    }
    result.setPixels(pixels, 0, w, 0, 0, w, h)
    return result.asImageBitmap()
}

/** 只裁切背景绘制，不给长对话创建整卡图层。滚动坐标仅在绘制阶段读取。 */
@Composable
internal fun Modifier.frostedBackdrop(radius: Dp = 0.dp, transparency: Int = LocalNavigationTransparency.current): Modifier {
    if (!LocalFrostedSurfaces.current) return this
    val strength = glassAlpha(1f, transparency)
    val backdrop = LocalBackdrop.current
    val night = appColors.night
    var position by remember { mutableStateOf(Offset.Zero) }
    val tracking = if (backdrop == null) Modifier else Modifier.onGloballyPositioned {
        position = it.positionInRoot()
    }
    return then(tracking).drawWithCache {
        val path = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(radius.toPx()))) }
        val sheen = Brush.linearGradient(listOf(Color.White.copy(alpha = if (night) 0.10f else 0.25f),
            Color.Transparent, Color.White.copy(alpha = if (night) 0.04f else 0.12f)))
        onDrawBehind {
            clipPath(path) {
                if (backdrop != null) drawImage(
                    backdrop.image, dstOffset = (backdrop.origin - position).round(), dstSize = backdrop.size, alpha = strength
                )
                drawRect(sheen, alpha = strength)
            }
        }
    }
}
