package com.lianwenqi.app.ui.screens

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.lianwenqi.app.util.CurlStyle
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.volumeKeyNavDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CurlFlipReaderTest {
    @get:Rule val compose = createComposeRule()

    @Test fun rapidClassicTaps() = rapidTaps(CurlStyle.CLASSIC)
    @Test fun rapidGoogleTaps() = rapidTaps(CurlStyle.GOOGLE)
    @Test fun rapidIosTaps() = rapidTaps(CurlStyle.IOS)

    private fun rapidTaps(style: CurlStyle) {
        val reader = colorReader(style)
        compose.waitForIdle()
        for ((x, expected) in listOf(.9f to 2, .1f to 0)) {
            compose.mainClock.autoAdvance = false
            repeat(2) {
                reader.performTouchInput { click(Offset(width * x, centerY)) }
                compose.mainClock.advanceTimeBy(48)
            }
            compose.mainClock.autoAdvance = true
            compose.runOnIdle { assertEquals("$style x=$x", expected, page) }
        }
    }

    @Test fun classic() = exercise(CurlStyle.CLASSIC)
    @Test fun google() = exercise(CurlStyle.GOOGLE)
    @Test fun ios() = exercise(CurlStyle.IOS)

    @Test fun classicDiagonals() = diagonals(CurlStyle.CLASSIC)
    @Test fun googleDiagonals() = diagonals(CurlStyle.GOOGLE)
    @Test fun iosDiagonals() = diagonals(CurlStyle.IOS)

    @Test fun classicAutomaticTurns() = automaticTurns(CurlStyle.CLASSIC)
    @Test fun googleAutomaticTurns() = automaticTurns(CurlStyle.GOOGLE)
    @Test fun iosAutomaticTurns() = automaticTurns(CurlStyle.IOS)

    @Test fun classicReusesCapturedPagesDuringAnimation() {
        val draws = Array(2) { mutableListOf<Boolean>() }
        compose.setContent {
            Box(Modifier.fillMaxSize().testTag("reader")) {
                CurlFlipReader(ReaderSettings(curlStyle = CurlStyle.CLASSIC), Color.White, 2, "chapter",
                    page, tick, direction, { page = it }, {}, {}, {}) { index ->
                    Box(Modifier.fillMaxSize().drawBehind {
                        draws[index].add(drawContext.canvas.nativeCanvas.isHardwareAccelerated)
                        drawRect(if (index == 0) Color.Red else Color.Blue)
                    })
                }
            }
        }
        val reader = compose.onNodeWithTag("reader")
        val hardware = compose.runOnIdle { draws[0].last() }
        compose.mainClock.autoAdvance = false
        reader.performTouchInput { click(Offset(width * .9f, centerY)) }
        compose.mainClock.advanceTimeBy(144)
        val first = reader.revealed(0)
        val captured = compose.runOnUiThread { draws.map { it.toList() } }
        assertEquals(listOf(hardware), captured[1])
        compose.mainClock.advanceTimeBy(160)
        val second = reader.revealed(0)
        assertTrue(second.first + second.second > first.first + first.second)
        compose.runOnUiThread { assertEquals(captured, draws.map { it.toList() }) }
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { assertEquals(1, page) }
    }

    private var page by mutableIntStateOf(0)
    private var tick by mutableIntStateOf(0)
    private var direction = 1

    private fun colorReader(style: CurlStyle): SemanticsNodeInteraction {
        compose.setContent {
            Box(Modifier.fillMaxSize().testTag("reader")) {
                CurlFlipReader(ReaderSettings(curlStyle = style), Color.White, 3, "chapter",
                    page, tick, direction, { page = it }, {}, {}, {}) {
                    Box(Modifier.fillMaxSize().background(if (it % 2 == 0) Color.Red else Color.Blue))
                }
            }
        }
        return compose.onNodeWithTag("reader")
    }

    private fun SemanticsNodeInteraction.revealed(index: Int, splitByX: Boolean = false): Pair<Int, Int> {
        val pixels = captureToImage().toPixelMap()
        var first = 0
        var second = 0
        for (y in 0 until pixels.height step 10) for (x in 0 until pixels.width step 10) {
            val c = pixels[x, y]
            if (if (index % 2 == 0) c.blue > c.red else c.red > c.blue) {
                val firstHalf = if (splitByX) x < pixels.width / 2 else y < pixels.height / 2
                if (firstHalf) first++ else second++
            }
        }
        return first to second
    }

    private fun automaticTurns(style: CurlStyle) {
        page = 1
        val reader = colorReader(style)
        val full = reader.revealed(0).let { it.first + it.second }
        val millis = ReaderSettings().pageTurnSpeed.millis * if (style == CurlStyle.CLASSIC) 2 else 1
        for (tap in listOf(true, false)) for (step in listOf(-1, 1)) {
            val index = page
            compose.mainClock.autoAdvance = false
            if (tap) reader.performTouchInput { click(Offset(width * (if (step < 0) .1f else .9f), centerY)) }
            else compose.runOnUiThread {
                val key = if (step < 0) KeyEvent.KEYCODE_VOLUME_UP else KeyEvent.KEYCODE_VOLUME_DOWN
                direction = requireNotNull(volumeKeyNavDirection(key))
                tick++
            }
            fun sample(delay: Long, checkDirection: Boolean = false): Float {
                compose.mainClock.advanceTimeBy(delay)
                val (left, right) = reader.revealed(index, splitByX = true)
                if (checkDirection) {
                    val message = "$style tap=$tap step=$step left=$left right=$right"
                    assertTrue(message, if (step > 0) right > left else left > right)
                }
                return (left + right).toFloat() / full
            }
            val first = sample(64)
            val middle = sample(millis * 2L / 5, checkDirection = true)
            val late = sample(millis / 3L)
            val label = "$style tap=$tap step=$step areas=$first, $middle, $late"
            assertTrue(label, first < .2f && middle > first && middle < .98f && late > middle)
            compose.mainClock.autoAdvance = true
            compose.runOnIdle { assertEquals(label, index + step, page) }
        }
    }

    @Test fun queuedPreviousTapAndRightSwipeBothRevealFromTheLeft() {
        val reader = colorReader(CurlStyle.GOOGLE)
        compose.waitForIdle()
        for (tap in listOf(true, false)) {
            compose.mainClock.autoAdvance = false
            reader.performTouchInput { click(Offset(width * .9f, centerY)) }
            compose.mainClock.advanceTimeBy(64)
            reader.performTouchInput {
                if (tap) click(Offset(width * .1f, centerY)) else swipeRight(durationMillis = 100)
            }
            compose.mainClock.advanceTimeUntil(2_000) { page == 1 }
            // The new page first consumes the pending gesture, then composes and captures both sheets.
            compose.mainClock.advanceTimeBy(64)
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(144)
            val (left, right) = reader.revealed(1, splitByX = true)
            assertTrue("tap=$tap left=$left right=$right", left > right)
            compose.mainClock.autoAdvance = true
            compose.runOnIdle { assertEquals(0, page) }
        }
    }

    @Test fun googlePreviousTapsStayLevelLikeHorizontalRightSwipes() {
        val reader = colorReader(CurlStyle.GOOGLE)
        for (y in listOf(.1f, .9f)) {
            compose.runOnIdle { page = 1 }
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            reader.performTouchInput { click(Offset(width * .1f, height * y)) }
            compose.mainClock.advanceTimeBy(64)
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(144)
            val (left, right) = reader.revealed(1, splitByX = true)
            val (top, bottom) = reader.revealed(1)
            val label = "y=$y left=$left right=$right top=$top bottom=$bottom"
            assertTrue(label, left > right)
            assertTrue(label, minOf(top, bottom) > maxOf(top, bottom) * .95f)
            compose.mainClock.autoAdvance = true
            compose.runOnIdle { assertEquals(label, 0, page) }
        }
    }

    @Test fun classicPreviousTapPreservesTheTouchedBandEvenWhenQueued() {
        val reader = colorReader(CurlStyle.CLASSIC)
        // 横屏时折线走过相同的屏宽比例会更接近竖直，提前在折角仍明显时采样。
        val size = reader.fetchSemanticsNode().size
        val sampleDelay = ReaderSettings().pageTurnSpeed.millis * 2L / 3
        val foldDelay = if (size.width > size.height) sampleDelay * size.height / size.width else sampleDelay
        for (queued in listOf(false, true)) for (y in listOf(.1f, .5f, .9f)) {
            compose.runOnIdle { page = if (queued) 0 else 1 }
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            if (queued) {
                reader.performTouchInput { click(Offset(width * .9f, centerY)) }
                compose.mainClock.advanceTimeBy(64)
            }
            reader.performTouchInput { click(Offset(width * .1f, height * y)) }
            if (queued) compose.mainClock.advanceTimeUntil(2_000) { page == 1 }
            // Allow the reader to capture both sheets before sampling the moving fold.
            compose.mainClock.advanceTimeBy(64)
            compose.waitForIdle()
            // 中间区域走直线，动画时长是折角的两倍，仍按原时刻取样。
            compose.mainClock.advanceTimeBy(if (y == .5f) sampleDelay else foldDelay)
            val (left, right) = reader.revealed(1, splitByX = true)
            val (top, bottom) = reader.revealed(1)
            val label = "queued=$queued y=$y left=$left right=$right top=$top bottom=$bottom"
            assertTrue(label, left > right)
            when (y) {
                .1f -> assertTrue(label, top > bottom * 1.1f)
                .9f -> assertTrue(label, bottom > top * 1.1f)
                else -> assertTrue(label, minOf(top, bottom) > maxOf(top, bottom) * .95f)
            }
            compose.mainClock.autoAdvance = true
            compose.runOnIdle { assertEquals(label, 0, page) }
        }
    }

    private fun diagonals(style: CurlStyle) {
        val reader = colorReader(style)
        // Visit 0 → 1 → 2 → 1 → 0. A page index alone cannot distinguish a fold from a horizontal slide.
        for ((index, step) in listOf(0 to 1, 1 to 1, 2 to -1, 1 to -1)) {
            val fromTop = index % 2 == 0
            fun x(t: Float) = if (step > 0) 1f - t else t
            fun y(t: Float) = if (fromTop) t else 1f - t
            reader.performTouchInput {
                down(Offset(width * x(.04f), height * y(.04f)))
                moveTo(Offset(width * x(.18f), height * y(.21f)))
            }
            val early = reader.revealed(index)
            reader.performTouchInput { moveTo(Offset(width * x(.58f), height * y(.73f))) }
            val late = reader.revealed(index)
            val label = "$style page=$index step=$step top=$fromTop: $early -> $late"
            val firstArea = early.first + early.second
            assertTrue(label, firstArea > 0 && late.first + late.second > firstArea)
            val (near, far) = if (fromTop) late else late.second to late.first
            assertTrue(label, near > far * 1.05f)
            reader.performTouchInput { moveTo(Offset(width * x(.8f), height * y(.9f))) }
            val further = reader.revealed(index)
            assertTrue("$label -> $further", further.first + further.second > late.first + late.second)
            compose.runOnIdle { assertEquals(index, page) }
            reader.performTouchInput { up() }
            compose.runOnIdle { assertEquals(index + step, page) }
        }
    }

    @Test fun classicShortDrag() = shortDrag(CurlStyle.CLASSIC)
    @Test fun iosShortDrag() = shortDrag(CurlStyle.IOS)
    @Test fun googleShortDrag() = shortDrag(CurlStyle.GOOGLE)

    private fun shortDrag(style: CurlStyle) {
        page = 1
        val reader = colorReader(style)
        val full = reader.revealed(0).let { it.first + it.second }
        // 滑动 8% 屏宽时控制在 200 dp/s 以内，避免宽屏上被识别为快速甩动。
        val widthDp = reader.fetchSemanticsNode().size.width / compose.density.density
        val dragMillis = maxOf(200L, kotlin.math.ceil(widthDp * .4f).toLong())
        for (sign in listOf(-1, 1)) {
            reader.performTouchInput {
                down(Offset(centerX - sign * width * .1f, centerY))
                moveTo(Offset(centerX - sign * width * .02f, centerY), dragMillis)
            }
            val area = reader.revealed(1)
            assertTrue("$area out of $full", area.first + area.second < full / 5)
            reader.performTouchInput { up() }
            compose.runOnIdle { assertEquals(1, page) }
        }
    }

    @Test fun quickIosBackFlickKeepsItsCornerAndNeverFlashesTheOldPage() {
        page = 1
        val reader = colorReader(CurlStyle.IOS)
        val full = reader.revealed(0).let { it.first + it.second }
        compose.mainClock.autoAdvance = false
        reader.performTouchInput {
            down(Offset(width * .04f, height * .04f))
            moveTo(Offset(width * .72f, height * .79f), 32)
            up()
        }
        // The Android draw pass that captures both sheets runs outside the Compose test clock.
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(224)
        val fold = reader.revealed(1)
        assertTrue("upper-left fold: $fold", fold.first > fold.second * 1.1f)
        var almostDone = false
        repeat(24) {
            compose.mainClock.advanceTimeByFrame()
            val area = reader.revealed(1).let { it.first + it.second }
            if (almostDone) assertTrue("old page flashed: $area of $full", area > .85f * full)
            if (area > .95f * full) almostDone = true
        }
        assertTrue(almostDone)
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { assertEquals(0, page) }
    }

    @Test fun cancellingEitherLeftCornerReturnsToTheSamePage() {
        var changes = 0
        compose.setContent {
            Box(Modifier.fillMaxSize().testTag("reader")) {
                CurlFlipReader(ReaderSettings(), Color.White, 2, "chapter",
                    1, 0, 1, { changes++ }, {}, {}, {}) { Text("Page $it") }
            }
        }
        val reader = compose.onNodeWithTag("reader")
        for (startY in listOf(.04f, .96f)) {
            reader.performTouchInput {
                down(Offset(width * .04f, height * startY))
                moveTo(Offset(width * .55f, height * (1f - startY)))
                cancel()
            }
            compose.runOnIdle { assertEquals(0, changes) }
        }
        reader.performTouchInput { swipeRight() }
        compose.runOnIdle { assertEquals(1, changes) }
    }

    private fun exercise(style: CurlStyle) {
        var page by mutableIntStateOf(1)
        var tick by mutableIntStateOf(0)
        var menus = 0
        var boundaries = 0
        compose.setContent {
            Box(Modifier.fillMaxSize().testTag("reader")) {
                CurlFlipReader(ReaderSettings(curlStyle = style), Color.White, 3, "chapter",
                    page, tick, 1, { page = it }, { boundaries++ }, { boundaries++ }, { menus++ }) {
                    Text("Page $it")
                }
            }
        }
        val reader = compose.onNodeWithTag("reader")
        reader.performTouchInput { click(center) }
        compose.runOnIdle { assertEquals(1, menus) }
        reader.performTouchInput { click(Offset(centerX, height * .85f)) }
        compose.runOnIdle { assertEquals(2, page) }
        reader.performTouchInput { click(Offset(width * .85f, centerY)) }
        compose.runOnIdle { assertEquals(1, boundaries) }
        reader.performTouchInput { swipeRight() }
        compose.runOnIdle { assertEquals(1, page) }
        reader.performTouchInput {
            down(Offset(width * .9f, centerY))
            moveTo(Offset(width * .45f, centerY))
            cancel()
        }
        compose.runOnIdle { assertEquals(1, page); tick++ }
        compose.runOnIdle { assertEquals(2, page) }
    }
}
