package com.lianwenqi.app.ui.theme

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private data class Backdrop(val frame: State<WallpaperFrame>, val gradient: Brush, val size: IntSize, val origin: Offset)
private val LocalBackdrop = compositionLocalOf<Backdrop?> { null }

private data class Wallpaper(
    val path: String,
    val photo: Bitmap,
    val blurred: ImageBitmap?,
    val blurSize: IntSize?,
    val step: Float
) {
    val image = photo.asImageBitmap()
}

/** 底图不淡出，另一张按位移覆盖，避免两层都半透明时露出浅色底。默认渐变始终放在上层。 */
private data class WallpaperFrame(val base: Wallpaper?, val top: Wallpaper? = null, val fraction: Float = 0f)

private fun List<Wallpaper?>.frameAt(position: Float): WallpaperFrame {
    val offset = position.coerceIn(0f, lastIndex.toFloat())
    val index = offset.toInt()
    val fraction = offset - index
    val left = this[index]
    val right = getOrNull(index + 1)
    return when {
        fraction == 0f || left === right -> WallpaperFrame(left)
        left == null -> WallpaperFrame(right, fraction = 1f - fraction)
        else -> WallpaperFrame(left, right, fraction)
    }
}

/** 每张图只准备一次，整组就绪后再替换，避免滑向还在解码的标签时透出默认底色。 */
@Composable
private fun rememberWallpapers(paths: List<String?>, blurSize: IntSize?, step: Float): List<Wallpaper?> {
    var pages by remember { mutableStateOf<List<Wallpaper?>>(emptyList()) }
    LaunchedEffect(paths, blurSize, step) {
        if (blurSize != null && (blurSize.width <= 0 || blurSize.height <= 0)) return@LaunchedEffect
        val pending = paths.filterNotNull().distinct().associateWith { path ->
            val cached = pages.firstOrNull { it?.path == path }
            async {
                if (cached != null && cached.blurSize == blurSize && cached.step == step) return@async cached
                // 窗口尺寸变化只重新模糊，不重复读取原图。解码失败则回退到默认背景。
                val photo = cached?.photo ?: withContext(Dispatchers.IO) {
                    BitmapFactory.decodeFile(path)?.apply { prepareToDraw() }
                } ?: return@async null
                val blurred = if (blurSize == null) null else withContext(Dispatchers.Default) {
                    blurWallpaper(photo, blurSize, step)
                }
                Wallpaper(path, photo, blurred, blurSize, step)
            }
        }
        pages = paths.map { path -> path?.let { pending.getValue(it).await() } }
    }
    // 换图期间保留本页原图；明确恢复默认则立即清除。开关磨砂时不能沿用另一标签的下标。
    return paths.mapIndexed { index, path ->
        if (path == null) null else pages.firstOrNull { it?.path == path }
            ?: pages.getOrNull(index)?.takeIf { paths.size == pages.size }
    }
}

/** 仅在主界面与设置子页提供透明色板。页面树保持稳定，切换时保留滚动位置和输入。 */
@Composable
internal fun FrostedPage(path: String? = null, content: @Composable () -> Unit) {
    FrostedPage(listOf(path), position = { 0f }, content = content)
}

@Composable
internal fun FrostedPage(paths: List<String?>, position: () -> Float, content: @Composable () -> Unit) {
    val enabled = LocalFrostedGlass.current
    val base = appColors
    val original = LocalThemeAccent.current.palette(base.night, enabled)
    val percent = LocalNavigationTransparency.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val step = with(LocalDensity.current) { 3.dp.toPx() }
    val pages = rememberWallpapers(paths, if (enabled) size else null, step)
    // 原图、卡片和导航栏只在绘制时读同一帧，不随手势重组页面；同图时无需跟踪位移。
    val frame = remember(pages, position) {
        val fixed = pages.all { it === pages.first() }
        derivedStateOf { pages.frameAt(if (fixed) 0f else position()) }
    }
    val gradient = remember(base) {
        Brush.linearGradient(listOf(
            lerp(base.page, base.accent, 0.23f), base.page,
            lerp(base.page, base.accent, 0.15f), lerp(base.page, base.accent, 0.32f)
        ))
    }
    val backdrop = if (enabled && pages.any { it?.blurred != null }) Backdrop(frame, gradient, size, origin) else null
    val wallpaperOnly = !enabled && pages.first() != null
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

    val tracking = if (!enabled) Modifier else Modifier.onGloballyPositioned {
        size = it.size
        origin = it.positionInRoot()
    }
    Box(Modifier.fillMaxSize().then(tracking)) {
        if (enabled || wallpaperOnly) {
            Box(Modifier.matchParentSize().drawWithCache {
                val tint = Brush.verticalGradient(listOf(
                    base.page.copy(alpha = 0.66f), base.page.copy(alpha = 0.24f), base.page.copy(alpha = 0.28f)
                ))
                onDrawBehind {
                    val (bottom, top, fraction) = frame.value
                    if (bottom == null) {
                        drawRect(gradient)
                    } else {
                        clipRect {
                            drawCropped(bottom.image)
                            if (top != null) drawCropped(top.image, fraction)
                        }
                        // 文字对比遮罩只叠一次。过渡到默认背景时连同照片一起淡出。
                        drawRect(tint)
                        if (top == null && fraction > 0f) drawRect(gradient, alpha = fraction)
                    }
                }
            })
        }
        CompositionLocalProvider(LocalPagePalette provides palette, LocalFrostedSurfaces provides enabled, LocalBackdrop provides backdrop) {
            MaterialTheme(colorScheme = colors, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes,
                content = content)
        }
    }
}

private fun DrawScope.drawCropped(image: ImageBitmap, alpha: Float = 1f) {
    val scale = maxOf(size.width / image.width, size.height / image.height)
    val width = (image.width * scale).roundToInt()
    val height = (image.height * scale).roundToInt()
    val offset = IntOffset(((size.width - width) / 2).roundToInt(), ((size.height - height) / 2).roundToInt())
    drawImage(image, dstOffset = offset, dstSize = IntSize(width, height), alpha = alpha)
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
    result.prepareToDraw()
    return result.asImageBitmap()
}

private fun DrawScope.drawBackdrop(backdrop: Backdrop, position: Offset, strength: Float) {
    val (bottom, top, fraction) = backdrop.frame.value
    val blurred = bottom?.blurred ?: return
    val offset = (backdrop.origin - position).round()
    // 上层会再遮挡底层；补偿后两图的实际权重之和仍是用户设置的磨砂强度。
    val topAlpha = strength * fraction
    val bottomAlpha = if (strength == 1f) 1f else (strength - topAlpha) / (1f - topAlpha)
    drawImage(blurred, dstOffset = offset, dstSize = backdrop.size, alpha = bottomAlpha)
    if (topAlpha == 0f) return
    if (top?.blurred != null) {
        drawImage(top.blurred, dstOffset = offset, dstSize = backdrop.size, alpha = topAlpha)
    } else {
        // 默认渐变也按整个窗口取样，不能在每张卡片内从头开始。
        inset(offset.x.toFloat(), offset.y.toFloat(), size.width - offset.x - backdrop.size.width,
            size.height - offset.y - backdrop.size.height) {
            drawRect(backdrop.gradient, alpha = topAlpha)
        }
    }
}

/** 只裁切背景绘制，不给长对话创建整卡图层。滚动坐标仅在绘制阶段读取。 */
@Composable
internal fun Modifier.frostedBackdrop(radius: Dp = 0.dp, transparency: Int = LocalNavigationTransparency.current): Modifier {
    if (!LocalFrostedSurfaces.current || transparency == 100) return this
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
                if (backdrop != null) drawBackdrop(backdrop, position, strength)
                drawRect(sheen, alpha = strength)
            }
        }
    }
}
