package com.lianwenqi.app.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import com.lianwenqi.app.data.ReaderBookmarkTextCapacity
import com.lianwenqi.app.ui.theme.uiBorderStroke
import kotlin.math.roundToInt

/** 与翻页动画、滚动列表同级，手柄和浮条不参与正文排版与翻页截图。 */
@Composable
internal fun ReaderSelectionOverlay(
    state: ReaderSelectionState,
    onBookmark: ((ReaderExcerpt) -> Unit)?,
    onNote: ((ReaderExcerpt, Rect) -> Unit)?
) {
    val selected = state.current ?: return
    BackHandler { state.clear() }
    val actions = rememberReaderExcerptActions()
    var dictionaryText by remember(selected) { mutableStateOf<String?>(null) }
    dictionaryText?.let { text ->
        ReaderDictionaryDialog(text, actions, onDismiss = { dictionaryText = null }, onLeaveReader = state::clear)
    }
    val colors = readerChromeColors()
    val radius = with(LocalDensity.current) { 7.dp.toPx() }
    var overlayOrigin by remember { mutableStateOf<Offset?>(null) }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().onGloballyPositioned {
        overlayOrigin = it.positionInRoot()
    }) {
        val origin = selected.origin - (overlayOrigin ?: return@BoxWithConstraints)
        // 滚动模式按整章排版。仅绘制可见行，选段后仍可用屏幕内的手柄收窄整段摘录。
        val viewportHeight = constraints.maxHeight
        val layout = selected.layout
        val from = layout.getLineStart(layout.getLineForVerticalPosition(-origin.y))
        val to = layout.getLineEnd(layout.getLineForVerticalPosition(viewportHeight - origin.y - 1f))
        val start = maxOf(from, selected.start)
        val end = minOf(to, selected.end)
        if (end <= start) return@BoxWithConstraints
        val visible = TextRange(start, end)
        val first = selected.caret(true, visible).translate(origin)
        val last = selected.caret(false, visible).translate(origin)
        val path = remember(selected, visible) { layout.getPathForRange(start, end) }
        fun handle(point: Offset) = Offset(
            point.x.coerceIn(radius, (constraints.maxWidth - radius).coerceAtLeast(radius)),
            point.y.coerceIn(0f, (viewportHeight - 2 * radius).coerceAtLeast(0f))
        )
        val currentFirst by rememberUpdatedState(first)
        val currentLast by rememberUpdatedState(last)
        Canvas(Modifier.fillMaxSize()) {
            translate(origin.x, origin.y) { drawPath(path, colors.accent.copy(alpha = .29f)) }
            for (caret in listOf(first, last)) {
                drawLine(colors.accent, caret.topLeft, caret.bottomLeft, 1.8.dp.toPx())
            }
        }
        if (dictionaryText != null) return@BoxWithConstraints
        // 选中单字时两个手柄的触摸范围重叠，按距离选取最近的一端。
        Box(Modifier.fillMaxSize().pointerInput(selected, origin) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val a = currentFirst
                val b = currentLast
                val da = (down.position - handle(a.bottomLeft) - Offset(0f, radius)).getDistance()
                val db = (down.position - handle(b.bottomLeft) - Offset(0f, radius)).getDistance()
                if (minOf(da, db) > 24.dp.toPx()) {
                    state.clear()
                    return@awaitEachGesture
                }
                actions.stop()
                val fixed = selected.fixedEnd(da <= db)
                val initial = (if (da <= db) a else b).center - origin
                try {
                    while (true) {
                        val change = awaitPointerEvent().changes.singleOrNull() ?: break
                        change.consume()
                        if (!change.pressed || change.id != down.id) break
                        selected.dragging = true
                        selected.dragTo(initial + (change.position - down.position), fixed, from, to)
                    }
                } finally {
                    selected.dragging = false
                }
            }
        })
        @Composable fun knob(bottom: Offset, tag: String, label: String) {
            Box(Modifier.offset { (bottom - Offset(radius, 0f)).round() }.size(14.dp)
                .background(Color.White, CircleShape).border(2.dp, colors.accent, CircleShape)
                .testTag(tag).semantics { contentDescription = label })
        }
        knob(handle(first.bottomLeft), "reader-selection-start", "选区起点")
        knob(handle(last.bottomLeft), "reader-selection-end", "选区终点")
        if (!selected.dragging) {
            val margin = with(LocalDensity.current) { 10.dp.roundToPx() }
            var height by remember { mutableIntStateOf(0) }
            // 浮条优先跟在选区下方，底部空间不足时放到上方。
            ReaderSelectionToolbar(
                selected, actions, onBookmark, onNote?.let { open ->
                    { excerpt ->
                        val root = requireNotNull(overlayOrigin)
                        open(excerpt, Rect(first.topLeft + root, last.bottomRight + root))
                    }
                }, state::clear,
                onDictionary = { dictionaryText = it },
                showLength = selected.extendsPastPage || start > selected.start || end < selected.end ||
                    first.top < 0 || last.bottom > viewportHeight,
                modifier = Modifier.align(Alignment.TopCenter).padding(horizontal = 12.dp)
                    .widthIn(max = 400.dp).fillMaxWidth().onSizeChanged { height = it.height }
                    .offset {
                        val below = (last.bottom + 2 * radius + margin).roundToInt()
                        val above = first.top.roundToInt() - margin - height
                        val maxY = (viewportHeight - height - margin).coerceAtLeast(margin)
                        val y = when {
                            below <= maxY -> below
                            above >= margin -> above
                            last.top - height - margin > first.bottom + 2 * radius ->
                                (last.top - height - margin).roundToInt()
                            first.top > viewportHeight - last.bottom -> margin
                            else -> maxY
                        }
                        IntOffset(0, y.coerceIn(margin, maxY))
                    }
            )
        }
    }
}

private class SelectionAction(val label: String, val icon: ImageVector, val run: () -> Unit)

@Composable
private fun ReaderSelectionToolbar(
    selected: ReaderSelection,
    actions: ReaderExcerptActions,
    onBookmark: ((ReaderExcerpt) -> Unit)?,
    onNote: ((ReaderExcerpt) -> Unit)?,
    dismiss: () -> Unit,
    onDictionary: (String) -> Unit,
    showLength: Boolean,
    modifier: Modifier
) {
    val colors = readerChromeColors()
    val context = LocalContext.current
    var more by remember { mutableStateOf(false) }
    fun send(action: (String) -> Boolean) {
        val excerpt = selected.excerpt() ?: return
        if (action(excerpt.content)) dismiss()
    }
    fun edit(action: (ReaderExcerpt) -> Unit) {
        val excerpt = selected.excerpt() ?: return
        try {
            ReaderBookmarkTextCapacity.requireFits("", excerpt.content)
        } catch (error: IllegalArgumentException) {
            Toast.makeText(context, error.message, Toast.LENGTH_SHORT).show()
            return
        }
        dismiss()
        action(excerpt)
    }
    val buttons = buildList {
        add(SelectionAction("复制", Icons.Outlined.ContentCopy) { send(actions::copy) })
        add(SelectionAction("分享", Icons.Outlined.Share) { send(actions::share) })
        if (onBookmark != null) add(SelectionAction("书签", Icons.Filled.Bookmark) { edit(onBookmark) })
        add(SelectionAction("选段", Icons.Outlined.SelectAll) { actions.stop(); selected.selectParagraph() })
        if (actions.speaking) add(SelectionAction("停止", Icons.Outlined.Stop, actions::stop))
        else add(SelectionAction("朗读", Icons.AutoMirrored.Outlined.VolumeUp) {
            selected.excerpt()?.let { actions.speak(it.content) }
        })
        if (onNote != null) add(SelectionAction("笔记", Icons.Outlined.Edit) {
            selected.excerpt()?.let { excerpt -> dismiss(); onNote(excerpt) }
        })
        add(SelectionAction("浏览器搜索", Icons.Outlined.Language) { send(actions::search) })
        add(SelectionAction("字典", Icons.AutoMirrored.Outlined.MenuBook) {
            actions.stop()
            selected.excerpt()?.let { onDictionary(it.content) }
        })
    }
    Surface(
        modifier = modifier.testTag("reader-selection-toolbar"), shape = RoundedCornerShape(16.dp),
        color = colors.surface.copy(alpha = 1f), contentColor = colors.text,
        border = uiBorderStroke(1.dp, colors.divider), shadowElevation = 6.dp
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (showLength) Text("选区包含屏幕外的原文",
                modifier = Modifier.padding(top = 6.dp), color = colors.secondary, fontSize = 12.sp)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val width = maxOf(48.dp, with(LocalDensity.current) { 30.sp.toDp() })
                val count = ((maxWidth - 48.dp) / width).toInt().coerceIn(1, buttons.size - 2)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    buttons.take(count).forEach { item ->
                        Column(
                            Modifier.weight(1f).heightIn(min = 60.dp).clickable(role = Role.Button, onClick = item.run)
                                .padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(item.icon, null, Modifier.size(19.dp))
                            Text(item.label, fontSize = 13.sp, lineHeight = 18.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Box {
                        IconButton(onClick = { more = true }) { Icon(Icons.Filled.MoreVert, "更多选文操作") }
                        DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                            buttons.drop(count).forEach { item ->
                                DropdownMenuItem(text = { Text(item.label) }, leadingIcon = { Icon(item.icon, null) },
                                    onClick = { more = false; item.run() })
                            }
                        }
                    }
                }
            }
        }
    }
}
