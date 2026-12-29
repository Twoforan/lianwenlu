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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.lerp
import com.lianwenqi.app.util.CurlStyle
import com.lianwenqi.app.util.PageTurnSpeed
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.TapAction
import io.legado.app.feature.reader.ReaderCurlRenderPaths
import io.legado.app.feature.reader.drawClassic
import io.legado.app.feature.reader.components.ioscurl.IosCurlGraphics
import io.legado.app.feature.reader.components.ioscurl.IosCurlTurn
import io.legado.app.feature.reader.core.transition.ReaderCurlTouchPolicy as Touch
import io.legado.app.feature.reader.core.transition.ReaderTurnDirection
import io.legado.app.feature.reader.core.transition.ioscurl.gesture.CurlTouchKind
import io.legado.app.feature.reader.platform.googlecurl.GoogleCurlRenderer
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

private data class PendingTurn(val direction: ReaderTurnDirection, val origin: Offset)

private class Turn(
    val direction: ReaderTurnDirection, val origin: Offset, val size: IntSize,
    val automatic: Boolean, val style: CurlStyle,
) {
    val step = direction.step
    val width = size.width.toFloat()
    val height = size.height.toFloat()
    val corner = Touch.corner(direction, origin.y, width, height, automatic)
    val curlsIncoming = direction == ReaderTurnDirection.PREVIOUS && corner.x == width
    private val restX = Touch.settledX(direction, committed = false, width, corner.x)
    private val endX = Touch.settledX(direction, committed = true, width, corner.x)
    private val cornerDrag = Touch.isCornerDrag(origin.y, height)
    private var gripX by mutableFloatStateOf(restX)
    private var gripY by mutableFloatStateOf(corner.y)
    private var reveal by mutableFloatStateOf(if (automatic || style == CurlStyle.IOS) 1f else 0f)
    val x get() = lerp(restX, gripX, reveal)
    val y get() = lerp(corner.y, gripY, reveal)
    var entryJob: Job? = null
    var progress by mutableFloatStateOf(0f)
    val visibleProgress get() = progress * reveal
    var tilt by mutableFloatStateOf(0f)
    var settling = false
    var prepared = false

    fun drag(point: Offset, control: IosCurlTurn) {
        progress = ((origin.x - point.x) * step / width).coerceIn(0f, 1f)
        // In the middle band the folded edge tracks displacement, regardless of where the drag started.
        gripX = if (cornerDrag) Touch.dragX(direction, point.x, width) else lerp(restX, endX, progress)
        gripY = Touch.dragY(corner, origin.y, gripX, point.y, width, height)
        if (cornerDrag) tilt = (point.y - origin.y) / height
        if (style == CurlStyle.IOS) control.drag(progress, point)
    }

    // A previous-page tap drives the real drag path to the right edge, then releases it.
    suspend fun swipeRight(speed: PageTurnSpeed, control: IosCurlTurn) {
        val distance = (width - origin.x).coerceIn(0f, width)
        // A straight classic fold travels two page widths per full swipe.
        val travel = if (style == CurlStyle.CLASSIC && !cornerDrag) 2f * distance else distance
        val duration = (speed.millis * travel / width).toInt()
        animate(origin.x, width, animationSpec = tween(duration, easing = LinearEasing)) { x, _ ->
            drag(origin.copy(x = x), control)
        }
    }

    suspend fun awaitSheets() {
        // Don't spend the animation on a cold capture, or wait forever if the view disappears.
        repeat(30) {
            if (prepared) return
            withFrameNanos { }
        }
    }

    suspend fun enter() {
        awaitSheets()
        animate(0f, 1f, animationSpec = tween(100, easing = FastOutSlowInEasing)) { t, _ -> reveal = t }
    }

    suspend fun settle(commit: Boolean, speed: PageTurnSpeed, control: IosCurlTurn, velocity: Double) {
        // A short flick still gets its first fold. A cancellation returns from the exact visible frame.
        if (commit) entryJob?.join() else entryJob?.cancel()
        val end = if (commit) 1f else 0f
        val targetX = if (commit) endX else restX
        val startX = x
        val startY = y
        val startTilt = tilt
        val start = visibleProgress
        gripX = startX
        gripY = startY
        progress = start
        reveal = 1f
        fun move(t: Float) {
            gripX = lerp(startX, targetX, t)
            gripY = if (automatic) Touch.automaticY(corner.y, width, height, t) else lerp(startY, corner.y, t)
            tilt = startTilt * (1f - t)
            progress = lerp(start, end, t)
        }
        if (style == CurlStyle.IOS) {
            // Keep the Canvas fallback on the same clock even if the mesh fails partway through.
            control.settle(commit, velocity, speed.timing, ::move)
            return
        }
        val classic = style == CurlStyle.CLASSIC
        val duration = if (classic) Touch.settleDurationMillis(startX, targetX, width, speed.millis)
            else (speed.millis * abs(end - start)).toInt()
        val easing = if (classic) LinearEasing else FastOutSlowInEasing
        animate(0f, 1f, animationSpec = tween(duration, easing = easing)) { t, _ -> move(t) }
    }
}

private class Snapshot(private val layer: GraphicsLayer?) {
    var bitmap: Bitmap? = null
        private set
    private var image: ImageBitmap? = null

    fun capture(scope: ContentDrawScope, size: IntSize) = with(scope) {
        if (layer != null) {
            // 正面和镜像共用 GPU 缓存，移动折线时不重复栅格化整页文字。
            layer.compositingStrategy = CompositingStrategy.Offscreen
            layer.record(size = size) { scope.drawContent() }
        } else {
            val target = bitmap ?: Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
                .also { bitmap = it; image = it.asImageBitmap() }
            val original = drawContext.canvas
            try {
                drawContext.canvas = androidx.compose.ui.graphics.Canvas(requireNotNull(image))
                drawContent()
            } finally {
                drawContext.canvas = original
            }
            target.prepareToDraw()
        }
    }

    fun draw(scope: DrawScope, paper: Color, alpha: Float = 1f) = with(scope) {
        if (layer != null) {
            drawLayer(layer)
            // 不透明纸背上叠一层纸色，避免为同一图层的镜像单独创建透明缓冲区。
            if (alpha < 1f) drawRect(paper, alpha = 1f - alpha)
        } else {
            drawImage(requireNotNull(image), alpha = alpha)
        }
    }
}

@Composable
private fun rememberSnapshot(viewport: IntSize, useLayer: Boolean): Snapshot {
    val layer = if (useLayer) rememberGraphicsLayer() else null
    return remember(viewport, layer) { Snapshot(layer) }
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
    // 普通折页直接复用两页的绘制指令。网格渲染器及半透明纸张仍使用位图。
    val useLayers = style == CurlStyle.CLASSIC && pageColor.alpha == 1f && LocalView.current.isHardwareAccelerated
    val front = rememberSnapshot(viewport, useLayers)
    val back = rememberSnapshot(viewport, useLayers)

    val turnState = remember(currentPage, contentKey, viewport, reader, pageColor, density) {
        mutableStateOf<Turn?>(null)
    }
    var active by turnState
    val latestState by rememberUpdatedState(turnState)
    var pending by remember(contentKey, viewport, reader) { mutableStateOf<PendingTurn?>(null) }
    // Keep the second gesture alive across the page change, but buffer only one turn.
    Box(Modifier.fillMaxSize().pointerInput(contentKey, viewport, reader) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (latestState.value?.settling != true) return@awaitEachGesture
            var moved = false
            while (true) {
                val pointer = awaitPointerEvent().changes.singleOrNull() ?: return@awaitEachGesture
                if (pointer.id != down.id || pointer.isConsumed) return@awaitEachGesture
                val delta = pointer.position - down.position
                moved = moved || delta.getDistance() > viewConfiguration.touchSlop
                if (pointer.pressed) continue
                if (abs(delta.x) > size.width * .18f) {
                    val direction = if (delta.x < 0) ReaderTurnDirection.NEXT else ReaderTurnDirection.PREVIOUS
                    pending = PendingTurn(direction, down.position)
                } else if (!moved && pointer.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) {
                    when (reader.tapGrid.actionAt(down.position.x, down.position.y, size.width, size.height)) {
                        TapAction.PREVIOUS -> pending = PendingTurn(ReaderTurnDirection.PREVIOUS, down.position)
                        TapAction.NEXT -> pending = PendingTurn(ReaderTurnDirection.NEXT, down.position)
                        else -> Unit
                    }
                }
                break
            }
        }
    }) {
        key(currentPage, contentKey, viewport, reader, pageColor, density) {
            val scope = rememberCoroutineScope()
            val control = remember { IosCurlTurn() }
            DisposableEffect(control) { onDispose { control.reset() } }

            fun available(step: Int) = currentPage + step in 0 until pageCount
            fun boundary(step: Int) = if (step > 0) next() else previous()
            fun begin(direction: ReaderTurnDirection, origin: Offset, automatic: Boolean): Turn {
                val turn = Turn(direction, origin, viewport, automatic, style)
                if (ios != null) control.begin(turn.direction, viewport.width, viewport.height,
                    density, scope, automatic, origin, speed.timing, fromLeft = turn.corner.x == 0f)
                else if (!automatic) turn.entryJob = scope.launch { turn.enter() }
                active = turn
                return turn
            }
            fun finish(turn: Turn, commit: Boolean, velocity: Double = 0.0, swipeRight: Boolean = false) {
                if (turn.settling) return
                turn.settling = true
                scope.launch {
                    try {
                        turn.awaitSheets()
                        if (swipeRight) turn.swipeRight(speed, control)
                        turn.settle(commit, speed, control, velocity)
                        if (commit) change(currentPage + turn.step)
                    } finally {
                        // The outgoing Canvas can draw once more before recomposition. Keep its final
                        // mesh until disposal or the next begin, so it cannot flash the old drag pose.
                        active = null
                    }
                }
            }
            fun automatic(action: ReaderTurnDirection, origin: Offset? = null) {
                if (active != null || viewport.width < 2 || viewport.height < 2) return
                if (!available(action.step)) return boundary(action.step)
                val swipeRight = action == ReaderTurnDirection.PREVIOUS && origin != null
                val start = origin ?: Offset(0f, viewport.height * .9f)
                finish(begin(action, start, automatic = !swipeRight), commit = true, swipeRight = swipeRight)
            }
            LaunchedEffect(navTick, viewport, active, pending) {
                if (active != null) return@LaunchedEffect
                if (navTick != handled && viewport.width > 1) {
                    pending = null
                    handled = navTick
                    automatic(if (navDir > 0) ReaderTurnDirection.NEXT else ReaderTurnDirection.PREVIOUS)
                } else {
                    val action = pending ?: return@LaunchedEffect
                    pending = null
                    automatic(action.direction, action.origin)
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
                    var longPress = false
                    while (true) {
                        val event = awaitPointerEvent()
                        if (active?.settling == true) return@awaitEachGesture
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
                            val action = if (dx < 0) ReaderTurnDirection.NEXT else ReaderTurnDirection.PREVIOUS
                            step = action.step
                            if (available(step)) begin(action, start, false)
                        }
                        if (step != 0) {
                            pointer.consume()
                            active?.drag(point, control)
                        }
                        if (!pointer.pressed) {
                            longPress = pointer.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis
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
                    } else if (!cancelled && !moved && !longPress) {
                        when (reader.tapGrid.actionAt(start.x, start.y, size.width, size.height)) {
                            TapAction.PREVIOUS -> automatic(ReaderTurnDirection.PREVIOUS, start)
                            TapAction.NEXT -> automatic(ReaderTurnDirection.NEXT, start)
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
                            else if (!turn.prepared) snapshot.capture(this, turn.size)
                        }.background(pageColor)) { pageContent(index) }
                }
                sheet(currentPage, front, false)
                if (turn != null) {
                    sheet(currentPage + turn.step, back, true)
                    Canvas(Modifier.fillMaxSize().graphicsLayer()) {
                        if (!turn.prepared) {
                            if (!useLayers) {
                                val a = front.bitmap ?: return@Canvas
                                val b = back.bitmap ?: return@Canvas
                                google?.prepare(a, b)
                                ios?.prepare(a, b, pageColor.alpha == 1f)
                            }
                            control.rendererReady()
                            turn.prepared = true
                        }
                        val ink = reader.paperInkPercent / 100f
                        val native = drawContext.canvas.nativeCanvas
                        val config = control.config
                        when {
                            google != null -> google.draw(native, turn.direction, turn.visibleProgress,
                                size.width, size.height, density, turn.tilt)
                            ios != null && config != null &&
                                ios.draw(native, config, control.values, pageColor, ink) -> Unit
                            else -> {
                                val incoming = turn.curlsIncoming
                                val base = if (incoming) back else front
                                val reveal = if (incoming) front else back
                                drawClassic(paths, pageColor, ink, turn.x, turn.y, turn.corner,
                                    if (incoming) 1f - turn.visibleProgress else turn.visibleProgress,
                                    drawBase = { alpha -> base.draw(this, pageColor, alpha) },
                                    drawReveal = { reveal.draw(this, pageColor) })
                            }
                        }
                    }
                }
            }
        }
    }
}
