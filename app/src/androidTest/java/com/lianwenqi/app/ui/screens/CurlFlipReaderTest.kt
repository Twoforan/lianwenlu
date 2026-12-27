package com.lianwenqi.app.ui.screens

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
        compose.mainClock.autoAdvance = false
        repeat(2) {
            reader.performTouchInput { click(Offset(width * .9f, centerY)) }
            compose.mainClock.advanceTimeBy(48)
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(2, page)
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

    private fun SemanticsNodeInteraction.revealed(index: Int): Pair<Int, Int> {
        val pixels = captureToImage().toPixelMap()
        var top = 0
        var bottom = 0
        for (y in 0 until pixels.height step 10) for (x in 0 until pixels.width step 10) {
            val c = pixels[x, y]
            if (if (index % 2 == 0) c.blue > c.red else c.red > c.blue) {
                if (y < pixels.height / 2) top++ else bottom++
            }
        }
        return top to bottom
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
            fun sample(delay: Long): Float {
                compose.mainClock.advanceTimeBy(delay)
                val area = reader.revealed(index)
                return (area.first + area.second).toFloat() / full
            }
            val first = sample(64)
            val middle = sample(millis * 2L / 5)
            val late = sample(millis / 3L)
            val label = "$style tap=$tap step=$step areas=$first, $middle, $late"
            assertTrue(label, first < .2f && middle > first && middle < .98f && late > middle)
            compose.mainClock.autoAdvance = true
            compose.runOnIdle { assertEquals(label, index + step, page) }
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
        for (sign in listOf(-1, 1)) {
            reader.performTouchInput {
                down(Offset(centerX - sign * width * .1f, centerY))
                moveTo(Offset(centerX - sign * width * .02f, centerY), 200)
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
