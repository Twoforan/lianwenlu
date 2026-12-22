package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import org.junit.Assert.assertTrue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.lianwenqi.app.util.CurlStyle
import com.lianwenqi.app.util.ReaderSettings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CurlFlipReaderTest {
    @get:Rule val compose = createComposeRule()

    @Test fun classic() = exercise(CurlStyle.CLASSIC)
    @Test fun google() = exercise(CurlStyle.GOOGLE)
    @Test fun ios() = exercise(CurlStyle.IOS)

    @Test fun classicDiagonals() = diagonals(CurlStyle.CLASSIC)
    @Test fun googleDiagonals() = diagonals(CurlStyle.GOOGLE)
    @Test fun iosDiagonals() = diagonals(CurlStyle.IOS)

    private fun diagonals(style: CurlStyle) {
        var page by mutableIntStateOf(0)
        compose.setContent {
            Box(Modifier.fillMaxSize().testTag("reader")) {
                CurlFlipReader(ReaderSettings(curlStyle = style), Color.White, 3, "chapter",
                    page, 0, 1, { page = it }, {}, {}, {}) {
                    Box(Modifier.fillMaxSize().background(if (it % 2 == 0) Color.Red else Color.Blue))
                }
            }
        }
        val reader = compose.onNodeWithTag("reader")
        fun revealed(index: Int): Int {
            val pixels = reader.captureToImage().toPixelMap()
            var count = 0
            for (y in 0 until pixels.height step 10) for (x in 0 until pixels.width step 10) {
                val c = pixels[x, y]
                if (if (index == 0) c.blue > c.red else c.red > c.blue) count++
            }
            return count
        }
        repeat(2) { index ->
            fun y(t: Float) = if (index == 0) t else 1f - t
            reader.performTouchInput {
                down(Offset(width * .96f, height * y(.04f)))
                moveTo(Offset(width * .82f, height * y(.21f)))
            }
            val early = revealed(index)
            reader.performTouchInput { moveTo(Offset(width * .42f, height * y(.73f))) }
            val late = revealed(index)
            assertTrue("$style direction $index: $early -> $late", early > 0 && late > early)
            compose.runOnIdle { assertEquals(index, page) }
            reader.performTouchInput { up() }
            compose.runOnIdle { assertEquals(index + 1, page) }
        }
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
