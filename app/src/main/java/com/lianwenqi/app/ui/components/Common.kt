package com.lianwenqi.app.ui.components

import com.lianwenqi.app.ui.theme.LocalFrostedGlass
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lianwenqi.app.data.entity.Book
import java.io.File

/** 封面配色（与添加书籍设计稿一致的 7 组低饱和渐变底色） */
val CoverColors = listOf(
    0xFF3E446D.toInt(), 0xFFB17D6B.toInt(), 0xFFD9D3C6.toInt(), 0xFF8699B6.toInt(),
    0xFFC5A461.toInt(), 0xFFA68FBC.toInt(), 0xFF5A8178.toInt()
)

/** 封面装饰符号：按书籍 id 轮换，避免每本书封面完全一样 */
private val CoverGlyphs = listOf("✦", "❀", "❧", "☾", "✿", "✧")

/**
 * 书籍封面：渐变底色 + 斜向反光 + 左侧书脊阴影 + 内侧装饰边框。
 * 磨砂主题下只为程序生成的封面增加通透光泽，导入图片保留原图。
 */
@Composable
fun BookCover(
    book: Book,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp,
    titleSize: Int = 13
) {
    val shape = RoundedCornerShape(
        topStart = cornerRadius * 0.7f,
        topEnd = cornerRadius,
        bottomEnd = cornerRadius,
        bottomStart = cornerRadius * 0.7f
    )
    val glass = LocalFrostedGlass.current
    if (glass && !book.coverPath.isNullOrBlank()) {
        AsyncImage(
            model = File(book.coverPath),
            contentDescription = book.title,
            contentScale = ContentScale.Crop,
            modifier = modifier.shadow(6.dp, shape, clip = false).clip(shape)
        )
        return
    }
    val base = Color(book.coverColor)
    val topColor = lerp(base, Color.White, 0.28f)
    val bottomColor = lerp(base, Color.Black, 0.42f)
    val ink = Color(0xFFF7EEDC)
    val glyph = book.coverGlyph?.takeIf { it.isNotBlank() }
        ?: CoverGlyphs[((book.id + book.title.length) % CoverGlyphs.size).toInt()]
    val coverTitle = if (book.coverTitleMode == 1) book.title.take(4) else book.title

    Box(
        modifier = modifier
            .shadow(elevation = if (glass) 0.dp else 6.dp, shape = shape, clip = false)
            .clip(shape)
            .then(if (glass) Modifier.gemFinish(base, shape, cornerRadius)
                else Modifier.background(Brush.linearGradient(listOf(topColor, bottomColor))))
    ) {
        if (!book.coverPath.isNullOrBlank()) {
            AsyncImage(
                model = File(book.coverPath),
                contentDescription = book.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = glyph,
                    color = ink.copy(alpha = 0.85f),
                    fontSize = (titleSize * 1.7f).sp,
                    lineHeight = (titleSize * 1.9f).sp
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = coverTitle,
                    color = ink,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        fontSize = titleSize.sp,
                        lineHeight = (titleSize * 1.45f).sp,
                        letterSpacing = (titleSize * 0.15f).sp,
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.22f),
                            offset = Offset(0f, 1f),
                            blurRadius = 3f
                        )
                    )
                )
                if (book.coverEnglish.isNotBlank()) {
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = book.coverEnglish,
                        color = ink.copy(alpha = 0.7f),
                        fontSize = (titleSize * 0.42f).coerceAtLeast(4.5f).sp,
                        letterSpacing = (titleSize * 0.2f).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (glass) return@Box

        // 三层光影：整体光照 → 斜向反光带 → 左侧书脊阴影
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.linearGradient(
                    0f to Color.White.copy(alpha = 0.28f),
                    0.18f to Color.White.copy(alpha = 0.10f),
                    0.42f to Color.Transparent,
                    0.72f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.12f),
                    start = Offset(0f, 0f),
                    end = Offset(size.width * 0.45f, size.height)
                )
            )
            rotate(28f, pivot = center) {
                val bandWidth = size.width * 0.44f
                val left = size.width * 0.28f
                drawRect(
                    brush = Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.12f to Color.White.copy(alpha = 0.02f),
                        0.28f to Color.White.copy(alpha = 0.06f),
                        0.42f to Color.White.copy(alpha = 0.13f),
                        0.52f to Color.White.copy(alpha = 0.18f),
                        0.64f to Color.White.copy(alpha = 0.14f),
                        0.80f to Color.White.copy(alpha = 0.07f),
                        0.92f to Color.White.copy(alpha = 0.02f),
                        1f to Color.Transparent,
                        startX = left,
                        endX = left + bandWidth
                    ),
                    topLeft = Offset(left, -size.height),
                    size = Size(bandWidth, size.height * 3f)
                )
            }
            val spineWidth = (size.width * 0.08f).coerceAtLeast(3f)
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = 0.20f),
                    0.45f to Color.White.copy(alpha = 0.10f),
                    1f to Color.Transparent,
                    startX = 0f,
                    endX = spineWidth
                ),
                size = Size(spineWidth, size.height)
            )
        }

        // 内侧装饰边框
        Box(
            Modifier
                .fillMaxSize()
                .padding(5.dp)
                .border(1.dp, Color.White.copy(alpha = 0.35f))
        )
    }
}

/** 在文字下绘制透色底、折射带、细书脊和底缘聚光，避免高光冲淡书名。 */
private fun Modifier.gemFinish(base: Color, shape: RoundedCornerShape, radius: Dp) = drawWithCache {
    val w = size.width
    val h = size.height
    val white = Color.White
    val tint = Brush.linearGradient(listOf(
        lerp(base, white, 0.28f).copy(alpha = 0.64f),
        lerp(base, Color.Black, 0.12f).copy(alpha = 0.78f),
        lerp(base, Color.Black, 0.26f).copy(alpha = 0.74f),
        base.copy(alpha = 0.66f)
    ))
    val reflection = Brush.linearGradient(
        0f to white.copy(alpha = 0.16f), 0.30f to Color.Transparent,
        0.31f to white.copy(alpha = 0.12f), 0.39f to Color.Transparent,
        0.78f to Color.Transparent, 0.86f to white.copy(alpha = 0.09f), 0.87f to Color.Transparent,
        start = Offset.Zero, end = Offset(w * 0.85f, h * 0.96f)
    )
    val spine = Brush.horizontalGradient(
        0f to Color.Black.copy(alpha = 0.30f), 0.35f to white.copy(alpha = 0.27f),
        0.68f to Color.Black.copy(alpha = 0.18f), 0.85f to white.copy(alpha = 0.46f),
        1f to Color.Transparent, endX = w * 0.108f
    )
    val edge = Brush.verticalGradient(
        0f to white.copy(alpha = 0.68f), 0.028f to Color.Transparent,
        0.94f to Color.Transparent, 0.99f to base.copy(alpha = 0.54f), 1f to white.copy(alpha = 0.58f)
    )
    val glint = Brush.radialGradient(listOf(white.copy(alpha = 0.87f), Color.Transparent),
        center = Offset(w * 0.57f, h * 0.985f), radius = w * 0.31f)
    val inset = 3.dp.toPx()
    val left = size.width * 0.108f
    val r = (radius.toPx() - inset).coerceAtLeast(0f)
    onDrawBehind {
        drawRect(tint)
        drawRect(reflection)
        drawRect(spine)
        drawRect(edge)
        scale(1f, 0.15f, pivot = Offset(w / 2f, h * 0.985f)) {
            drawRect(glint, topLeft = Offset(0f, h * 0.985f - w / 3f), size = Size(w, w * 2f / 3f))
        }
        drawRoundRect(white.copy(alpha = 0.35f), Offset(left, inset),
            Size(size.width - left - inset, size.height - 2 * inset),
            CornerRadius(r), style = Stroke(0.55.dp.toPx()))
    }
}.border(0.7.dp, Color.White.copy(alpha = 0.48f), shape)

@Composable
fun EmptyHint(text: String, modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}