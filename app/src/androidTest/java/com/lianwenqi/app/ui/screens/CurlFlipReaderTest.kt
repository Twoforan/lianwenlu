package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
