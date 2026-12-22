package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import com.lianwenqi.app.util.TapAction
import com.lianwenqi.app.util.CurlStyle
import com.lianwenqi.app.util.ReaderSettings
import io.legado.app.feature.reader.ReaderCurlRenderPaths
import io.legado.app.feature.reader.drawClassic
import io.legado.app.feature.reader.components.ioscurl.IosCurlGraphics
import io.legado.app.feature.reader.components.ioscurl.IosCurlTurn
import io.legado.app.feature.reader.core.transition.ReaderCurlTouchPolicy as Touch
import io.legado.app.feature.reader.core.transition.ReaderTurnDirection
import io.legado.app.feature.reader.core.transition.ioscurl.gesture.CurlTouchKind
import io.legado.app.feature.reader.platform.googlecurl.GoogleCurlRenderer
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sqrt

private class Turn(val step: Int, val origin: Offset, val size: IntSize) {
    val direction = if (step > 0) ReaderTurnDirection.NEXT else ReaderTurnDirection.PREVIOUS
    val width = size.width.toFloat()
    val height = size.height.toFloat()
    val corner = Touch.cornerY(direction, origin.y, height)
    var x by mutableFloatStateOf(Touch.programmaticX(direction, width))
    var y by mutableFloatStateOf(Touch.programmaticY(direction, origin.y, height))
    var progress by mutableFloatStateOf(0f)
    var settling = false
    var prepared = false

    fun drag(point: Offset) {
        progress = ((origin.x - point.x) * step / width).coerceIn(0f, 1f)
        x = Touch.dragX(direction, point.x, width)
        val rawY = Touch.dragY(direction, origin.y, point.y, height)
        // Keep the fold on the sheet without pulling its horizontal grip back toward the corner.
        // The Bezier start is 3/4 * (dx + dy² / dx) away from the right edge.
        val dx = width - x
        val reach = sqrt(dx * (4f * width / 3f - dx)) * .999f
        y = if (step > 0) rawY.coerceIn(corner - reach, corner + reach) else rawY
    }

    suspend fun settle(commit: Boolean, classic: Boolean, millis: Int) {
        val end = if (commit) 1f else 0f
        val targetX = Touch.settledX(direction, commit, width)
        val targetY = Touch.settledY(corner, height)
        val startX = x
        val startY = y
        val start = progress
        val duration = if (classic) Touch.settleDurationMillis(x, targetX, width, millis)
            else (millis * abs(end - start)).toInt()
        animate(0f, 1f, animationSpec = tween(duration, easing = if (classic) LinearEasing else FastOutSlowInEasing)) { t, _ ->
            x = startX + (targetX - startX) * t
            y = startY + (targetY - startY) * t
            progress = start + (end - start) * t
        }
    }
}

private class Snapshot {
    var bitmap: Bitmap? = null
    fun capture(size: IntSize, draw: (androidx.compose.ui.graphics.Canvas) -> Unit) {
        val image = bitmap ?: Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        draw(androidx.compose.ui.graphics.Canvas(image.asImageBitmap()))
        bitmap = image
    }
}

@Composable
internal fun CurlFlipReader(
    reader: ReaderSettings, pageColor: Color, pageCount: Int, contentKey: Any,
    currentPage: Int, navTick: Int, navDir: Int,
    onPageChange: (Int) -> Unit, onPrevChapter: () -> Unit, onNextChapter: () -> Unit,
    onToggleMenu: () -> Unit, pageContent: @Composable (Int) -> Unit
) {
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current.density
    val style = reader.curlStyle
    val speed = reader.pageTurnSpeed
    val change by rememberUpdatedState(onPageChange)
    val previous by rememberUpdatedState(onPrevChapter)
    val next by rememberUpdatedState(onNextChapter)
    val menu by rememberUpdatedState(onToggleMenu)
    var handled by remember { mutableIntStateOf(navTick) }
    val ios = remember(style) { if (style == CurlStyle.IOS) IosCurlGraphics() else null }
    val google = remember(style) { if (style == CurlStyle.GOOGLE) GoogleCurlRenderer() else null }
    DisposableEffect(style) { onDispose { ios?.close(); google?.close() } }
    val paths = remember { ReaderCurlRenderPaths() }
    val front = remember(viewport) { Snapshot() }
    val back = remember(viewport) { Snapshot() }

    key(currentPage, contentKey, viewport, reader, pageColor, density) {
        val scope = rememberCoroutineScope()
        val control = remember { IosCurlTurn() }
        DisposableEffect(control) { onDispose { control.reset() } }
        var active by remember { mutableStateOf<Turn?>(null) }
        fun available(step: Int) = currentPage + step in 0 until pageCount
        fun boundary(step: Int) = if (step > 0) next() else previous()
        fun begin(step: Int, origin: Offset, automatic: Boolean): Turn {
            val turn = Turn(step, origin, viewport)
            if (ios != null) control.begin(turn.direction, viewport.width, viewport.height,
                density, scope, automatic, speed.timing)
            active = turn
            return turn
        }
        fun finish(turn: Turn, commit: Boolean, velocity: Double = 0.0) {
            if (turn.settling) return
            turn.settling = true
            scope.launch {
                try {
                    if (ios != null) control.settle(commit, velocity, speed.timing)
                    else {
                        withFrameNanos { }
                        turn.settle(commit, style == CurlStyle.CLASSIC, speed.millis)
                    }
                    if (commit) change(currentPage + turn.step)
                } finally {
                    control.reset()
                    active = null
                }
            }
        }
        fun automatic(step: Int, y: Float = viewport.height * .9f) {
            if (active != null || viewport.width < 2 || viewport.height < 2) return
            if (!available(step)) return boundary(step)
            finish(begin(step, Offset(0f, y), true), true)
        }
        LaunchedEffect(navTick, viewport) {
            if (navTick != handled && viewport.width > 1) {
                handled = navTick
                automatic(if (navDir > 0) 1 else -1)
            }
        }
        Box(Modifier.fillMaxSize().onSizeChanged { viewport = it }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (active != null || viewport.width < 2 || viewport.height < 2) return@awaitEachGesture
                val start = down.position
                val slop = viewConfiguration.touchSlop
                if (ios != null) control.down(size.width, size.height, density, start.x, start.y,
                    down.uptimeMillis, currentPage > 0, currentPage < pageCount - 1, slop)
                var step = 0
                var moved = false
                var point = start
                var cancelled = true
                while (true) {
                    val event = awaitPointerEvent()
                    val pointer = event.changes.singleOrNull { it.id == down.id } ?: break
                    if (event.changes.size > 1 || pointer.isConsumed) break
                    point = pointer.position
                    val dx = point.x - start.x
                    if ((point - start).getDistance() > slop) moved = true
                    if (ios != null) control.event(if (pointer.pressed) CurlTouchKind.Move else CurlTouchKind.Up,
                        point.x, point.y, pointer.uptimeMillis)
                    // A portrait corner-to-corner gesture travels farther vertically than horizontally.
                    // Lock only after the horizontal component clears touch slop, then track both axes.
                    if (step == 0 && abs(dx) >= slop) {
                        step = if (dx < 0) 1 else -1
                        if (available(step)) begin(step, start, false)
                    }
                    if (step != 0) {
                        pointer.consume()
                        active?.drag(point)
                        if (ios != null) control.drag()
                    }
                    if (!pointer.pressed) {
                        cancelled = false
                        break
                    }
                }
                val turn = active
                if (turn != null) {
                    val release = control.release(turn.direction, cancelled)
                    val commit = !cancelled && (turn.progress > .18f || release.first)
                    finish(turn, commit, release.second)
                } else if (!cancelled && step != 0) {
                    if ((start.x - point.x) * step > size.width * .18f) boundary(step)
                } else if (!cancelled && !moved) {
                    when (reader.tapGrid.actionAt(start.x, start.y, size.width, size.height)) {
                        TapAction.PREVIOUS -> automatic(-1, start.y)
                        TapAction.NEXT -> automatic(1, start.y)
                        TapAction.MENU -> menu()
                        TapAction.NONE -> Unit
                    }
                }
            }
        }) {
            val turn = active
            @Composable
            fun sheet(index: Int, snapshot: Snapshot, hidden: Boolean) {
                Box(Modifier.fillMaxSize()
                    .then(if (hidden) Modifier.clearAndSetSemantics { } else Modifier)
                    .drawWithContent {
                        if (turn == null) drawContent()
                        else if (!turn.prepared) {
                            val original = drawContext.canvas
                            try {
                                snapshot.capture(turn.size) {
                                    drawContext.canvas = it
                                    drawContent()
                                }
                            } finally { drawContext.canvas = original }
                        }
                    }.background(pageColor)) { pageContent(index) }
            }
            sheet(currentPage, front, false)
            if (turn != null) {
                sheet(currentPage + turn.step, back, true)
                Canvas(Modifier.fillMaxSize()) {
                    val a = front.bitmap ?: return@Canvas
                    val b = back.bitmap ?: return@Canvas
                    if (!turn.prepared) {
                        google?.prepare(a, b)
                        ios?.prepare(a, b, pageColor.alpha == 1f)
                        control.rendererReady()
                        turn.prepared = true
                    }
                    val ink = reader.paperInkPercent / 100f
                    val native = drawContext.canvas.nativeCanvas
                    val config = control.config
                    when {
                        google != null -> google.draw(native, turn.direction, turn.progress, size.width, size.height, density)
                        ios != null && config != null && ios.draw(native, config, control.values, pageColor, ink) -> Unit
                        else -> {
                            val forward = turn.step > 0
                            drawClassic(paths, (if (forward) a else b).asImageBitmap(),
                                (if (forward) b else a).asImageBitmap(), pageColor, ink,
                                turn.x, turn.y, turn.corner, if (forward) turn.progress else 1f - turn.progress)
                        }
                    }
                }
            }
        }
    }
}
