package com.lianwenqi.app.ui.screens

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.data.entity.ReaderNote

/** 当前 Text 内的 UTF-16 半开区间，分页时已扣除页首偏移。 */
internal data class ReaderNoteRange(val note: ReaderNote, val start: Int, val end: Int)

/** 仅追加颜色，保留标题、段落、缩进及原有注解。没有配色笔记时复用原文。 */
internal fun AnnotatedString.withNoteColors(ranges: List<ReaderNoteRange>): AnnotatedString {
    var builder: AnnotatedString.Builder? = null
    for ((note, start, end) in ranges) {
        if (!note.enabled) continue
        val from = start.coerceAtLeast(0)
        val to = end.coerceAtMost(length)
        if (from >= to) continue
        val style = when (note.style) {
            "foreground" -> SpanStyle(color = Color(note.color))
            "background" -> SpanStyle(background = Color(note.color).copy(alpha = .2f))
            else -> continue
        }
        if (builder == null) builder = AnnotatedString.Builder(this)
        builder.addStyle(style, from, to)
    }
    return builder?.toAnnotatedString() ?: this
}

private fun ReaderNote.hasDecoration() = enabled && when (style) {
    "solid", "wavy", "dashed", "strike", "marker" -> true
    else -> false
}

internal fun Modifier.drawReaderNotes(
    ranges: List<ReaderNoteRange>,
    layout: () -> TextLayoutResult?
): Modifier {
    if (ranges.none { it.note.hasDecoration() }) return this
    return drawBehind {
        val text = layout() ?: return@drawBehind
        if (text.lineCount == 0 || size.isEmpty()) return@drawBehind
        // 滚动模式可能一次排完整章。先裁到可见行，再构造笔记路径。
        val clip = drawContext.canvas.nativeCanvas.clipBounds
        val top = maxOf(clip.top.toFloat(), 0f)
        val bottom = minOf(clip.bottom.toFloat(), size.height)
        if (top >= bottom) return@drawBehind
        val first = text.getLineForVerticalPosition(top)
        val last = text.getLineForVerticalPosition(bottom - 1f)
        val visibleStart = text.getLineStart(first)
        val visibleEnd = text.getLineEnd(last, visibleEnd = true)
        clipRect(top = top, bottom = bottom) {
            for ((note, start, end) in ranges) {
                if (!note.hasDecoration()) continue
                val from = maxOf(start, visibleStart)
                val to = minOf(end, visibleEnd)
                if (from >= to) continue
                for (line in text.getLineForOffset(from)..text.getLineForOffset(to - 1)) {
                    val left = maxOf(from, text.getLineStart(line))
                    val right = minOf(to, text.getLineEnd(line, visibleEnd = true))
                    if (left >= right) continue
                    // 混排时单行选区也可能分裂成数块，按实际选区裁切，避免误画中间的文字。
                    val path = text.getPathForRange(left, right)
                    val bounds = path.getBounds()
                    if (bounds.isEmpty) continue
                    clipPath(path) {
                        drawNoteLine(note, text, line, bounds.left, bounds.right)
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawNoteLine(
    note: ReaderNote, text: TextLayoutResult, line: Int, left: Float, right: Float
) {
    val color = Color(note.color)
    val top = text.getLineTop(line)
    val bottom = text.getLineBottom(line)
    val height = bottom - top
    if (note.style == "marker") {
        drawRect(color, Offset(left, top + height / 2), Size(right - left, height / 2))
        return
    }
    val stroke = 1.dp.toPx().coerceAtLeast(1f)
    val amplitude = minOf(1.2.dp.toPx(), height * .06f)
    val y = if (note.style == "strike") top + height * .52f
        else minOf(text.getLineBaseline(line) + height * .12f, bottom - amplitude - stroke / 2)
    if (note.style == "wavy") {
        val step = 4.dp.toPx()
        val wave = Path().apply {
            moveTo(left, y)
            var x = left
            var delta = -2 * amplitude
            while (x < right) {
                quadraticTo(x + step / 2, y + delta, x + step, y)
                delta = -delta
                x += step
            }
        }
        drawPath(wave, color, style = Stroke(stroke))
    } else {
        val dash = if (note.style == "dashed") {
            PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx()))
        } else null
        drawLine(color, Offset(left, y), Offset(right, y), stroke, pathEffect = dash)
    }
}

@Composable
internal fun ReaderNotePreview(note: ReaderNote, modifier: Modifier = Modifier, maxLines: Int = 2) {
    val ranges = remember(note) { listOf(ReaderNoteRange(note, 0, note.content.length)) }
    val text = remember(ranges) { AnnotatedString(note.content).withNoteColors(ranges) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text, modifier.drawReaderNotes(ranges) { layout }, color = readerChromeColors().text,
        fontSize = 14.sp, lineHeight = 21.sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        onTextLayout = { layout = it }
    )
}
