package com.lianwenqi.app.ui.screens

import android.icu.text.BreakIterator
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.ResolvedTextDirection
import com.lianwenqi.app.data.entity.ReaderNote

internal class ReaderSelectionState {
    var current by mutableStateOf<ReaderSelection?>(null)
    var revealed by mutableStateOf<ReaderSeekRequest?>(null)
    val active get() = current != null
    fun clear() { current = null }
}

/** 全章排版坐标用于选段、摘录，只有命中检测和绘制使用本页坐标。 */
internal class ReaderSelection(
    private val chapterId: Long,
    private val map: ReaderBookmarkTextMap,
    val layout: TextLayoutResult,
    val origin: Offset,
    private val pageStart: Int,
    private val anchor: TextRange,
    private val breaks: BreakIterator
) {
    private val pageEnd = pageStart + layout.layoutInput.text.length
    private var range by mutableStateOf(anchor)
    var dragging by mutableStateOf(false)
    val start get() = (range.start - pageStart).coerceAtLeast(0)
    val end get() = minOf(range.end, pageEnd) - pageStart
    val extendsPastPage get() = range.start < pageStart || range.end > pageEnd

    fun excerpt() = map.excerpt(chapterId, range.start, range.end)

    fun selectParagraph() {
        map.paragraphAt(anchor.start)?.let { range = TextRange(it.first, it.last + 1) }
    }

    // 长按拖动时固定最初的字，拖动手柄时固定另一端，越过后交换起止。
    fun dragTo(point: Offset, fixed: Int? = null, visibleStart: Int = 0, visibleEnd: Int = pageEnd - pageStart) {
        val cursor = layout.getOffsetForPosition(point).coerceIn(0, pageEnd - pageStart)
        val nearest = if (breaks.isBoundary(cursor)) cursor else breaks.preceding(cursor)
        val moving = (nearest + pageStart).coerceAtLeast(map.bodyStart)
        val other = fixed ?: if (moving <= anchor.start) anchor.end else anchor.start
        if (moving == other) return
        var left = minOf(moving, other)
        var right = maxOf(moving, other)
        while (left < right && map.text[left] == '\n') left++
        while (right > left && map.text[right - 1] == '\n') right--
        if (left < right && left < pageStart + visibleEnd && right > pageStart + visibleStart &&
            (left until right).any { !map.text[it].isWhitespace() }) {
            range = TextRange(left, right)
        }
    }

    fun fixedEnd(dragStart: Boolean) = if (dragStart) range.end else range.start

    /** 用首尾字形各自所在行的边界，避免换行处的光标落在下一行行首。 */
    fun caret(first: Boolean, visible: TextRange): Rect {
        val index = if (first) visible.start else breaks.preceding(visible.end).coerceAtLeast(0)
        val glyph = layout.getBoundingBox(index)
        val rtl = layout.getBidiRunDirection(index) == ResolvedTextDirection.Rtl
        val x = if (first != rtl) glyph.left else glyph.right
        return Rect(x, glyph.top, x, glyph.bottom)
    }
}

private class ReaderTextPlacement {
    var layout: TextLayoutResult? = null
    var coordinates: LayoutCoordinates? = null

    /** 仅命中字形才打开笔记，行末留白仍属于阅读器的翻页热区。 */
    fun noteHit(point: Offset, ranges: List<ReaderNoteRange>): Pair<ReaderNote, Rect>? {
        if (ranges.isEmpty()) return null
        val origin = coordinates?.takeIf { it.isAttached }?.positionInRoot() ?: return null
        val result = layout ?: return null
        val cursor = result.getOffsetForPosition(point)
        for (i in cursor downTo cursor - 1) {
            if (i !in result.layoutInput.text.indices) continue
            val box = result.getBoundingBox(i)
            if (!box.contains(point)) continue
            val range = ranges.lastOrNull { i in it.start until it.end } ?: continue
            return range.note to box.translate(origin)
        }
        return null
    }

    fun hit(point: Offset, chapterId: Long, pageStart: Int, map: ReaderBookmarkTextMap): ReaderSelection? {
        val position = coordinates?.takeIf { it.isAttached }?.positionInRoot() ?: return null
        val result = layout ?: return null
        val text = result.layoutInput.text.text
        if (text.isEmpty() || point.y !in 0f..result.size.height.toFloat()) return null
        // 最近插入点可能在字形右侧。空行、缩进、标题和空章提示不能创建正文选区。
        val cursor = result.getOffsetForPosition(point)
        val line = result.getLineForVerticalPosition(point.y)
        val breaks = BreakIterator.getCharacterInstance().apply { setText(text) }
        // 组合字符的宽度可能全部记在首个 UTF-16 单元上，检查插入点两侧的完整字素。
        val first = listOf(cursor, cursor - 1).firstNotNullOfOrNull { i ->
            if (i !in text.indices || result.getLineForOffset(i) != line) return@firstNotNullOfOrNull null
            val start = if (breaks.isBoundary(i)) i else breaks.preceding(i)
            start.takeIf {
                (start until breaks.following(i)).any { j ->
                    result.getBoundingBox(j).let { point.x >= it.left && point.x < it.right }
                }
            }
        } ?: return null
        if (text[first].isWhitespace() || map.paragraphAt(pageStart + first) == null) return null
        val last = breaks.following(first)
        return ReaderSelection(chapterId, map, result, position, pageStart,
            TextRange(pageStart + first, pageStart + last), breaks)
    }
}

@Composable
internal fun ReaderSelectableText(
    text: AnnotatedString,
    style: TextStyle,
    chapterId: Long,
    pageStart: Int,
    selection: ReaderSelectionState,
    sourceMap: () -> ReaderBookmarkTextMap,
    selectable: Boolean = true,
    notes: ReaderNotes? = null,
    onNoteTap: ((ReaderNote, Rect) -> Unit)? = null,
    onTextLayout: (TextLayoutResult) -> Unit = {}
) {
    val placement = remember { ReaderTextPlacement() }
    val currentMap by rememberUpdatedState(sourceMap)
    val currentTap by rememberUpdatedState(onNoteTap)
    val ranges = remember(notes, chapterId, pageStart, text) {
        if (notes?.byChapter?.containsKey(chapterId) == true) {
            notes.ranges(chapterId, sourceMap(), pageStart, text.length)
        } else emptyList()
    }
    val marked = remember(text, ranges) { text.withNoteColors(ranges) }
    val noteModifier = Modifier.drawReaderNotes(ranges) { placement.layout }
    if (!selectable) {
        Text(text = marked, style = style, modifier = noteModifier, onTextLayout = { placement.layout = it })
        return
    }
    val haptics = LocalHapticFeedback.current
    val accent = readerChromeColors().accent
    val bookmark = selection.revealed?.takeIf { it.chapterId == chapterId }
    val highlight = remember(bookmark, text, pageStart) {
        bookmark?.characterOffset?.let { sourceMap().excerptRange(it, bookmark.excerpt.orEmpty()) }
    }
    DisposableEffect(selection, chapterId, pageStart, text, style) {
        onDispose { if (selection.current?.layout === placement.layout) selection.clear() }
    }
    Text(
        text = marked, style = style,
        onTextLayout = { placement.layout = it; onTextLayout(it) },
        modifier = noteModifier.onGloballyPositioned { placement.coordinates = it }
            .drawBehind {
                if (highlight == null) return@drawBehind
                val from = (highlight.first - pageStart).coerceAtLeast(0)
                val to = (highlight.last + 1 - pageStart).coerceAtMost(text.length)
                if (from < to) placement.layout?.let {
                    drawPath(it.getPathForRange(from, to), accent.copy(alpha = .25f))
                }
            }
            .pointerInput(selection, chapterId, pageStart, text, ranges) {
                awaitEachGesture {
                    val down = awaitFirstDown(pass = PointerEventPass.Initial)
                    // 确认长按之前不消费事件，快速点击、翻页和滚动继续由阅读器处理。
                    val cancelled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                            if (change.id != down.id || change.isConsumed ||
                                (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                            if (!change.pressed) {
                                val handler = currentTap
                                val hit = placement.noteHit(down.position, ranges)
                                if (handler != null && hit != null) {
                                    change.consume()
                                    handler(hit.first, hit.second)
                                }
                                break
                            }
                            if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed }) break
                        }
                        true
                    }
                    if (cancelled == true) return@awaitEachGesture
                    val selected = placement.hit(down.position, chapterId, pageStart, currentMap())
                    if (selected == null) {
                        // 长按落在缩进、标题或空行时也不能在松手时当成翻页点击。
                        do {
                            val changes = awaitPointerEvent(PointerEventPass.Initial).changes
                            changes.forEach { it.consume() }
                        } while (changes.any { it.pressed })
                        return@awaitEachGesture
                    }
                    selection.current = selected
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.forEach { it.consume() }
                            val change = event.changes.singleOrNull() ?: break
                            if (change.id != down.id || !change.pressed || selection.current !== selected) break
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                selected.dragging = true
                                selected.dragTo(change.position)
                            }
                        }
                    } finally {
                        selected.dragging = false
                    }
                }
            }
    )
}
