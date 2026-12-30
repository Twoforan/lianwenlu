package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.util.FormatSettings
import com.lianwenqi.app.util.IMPORTED_IMAGE_PREFIX
import com.lianwenqi.app.util.ReaderBackgroundType
import com.lianwenqi.app.util.ReaderPageStyle
import com.lianwenqi.app.util.ReaderSettings
import com.lianwenqi.app.util.StyleSettings
import com.lianwenqi.app.util.importedSpec
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReaderPageBackgroundUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun coverKeepsOneFullScreenImage() = checkBackground(ReaderPageStyle.COVER)
    @Test fun curlKeepsOneFullScreenImage() = checkBackground(ReaderPageStyle.SIMULATION)

    private fun checkBackground(mode: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val image = File.createTempFile("reader-bars", ".png", context.cacheDir)
        try {
            val bitmap = Bitmap.createBitmap(320, 480, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).apply {
                drawColor(Color.BLUE)
                drawRect(0f, 0f, 320f, 32f, Paint().apply { color = Color.RED })
                drawRect(0f, 456f, 320f, 480f, Paint().apply { color = Color.GREEN })
            }
            image.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            val reader = ReaderSettings(pageStyle = mode, backgroundType = ReaderBackgroundType.IMAGE,
                backgroundImage = IMPORTED_IMAGE_PREFIX + image.name,
                importedImages = setOf(importedSpec(image.name, image.absolutePath)))
            val chapter = Chapter(id = 1, bookId = 1, title = "", sortOrder = 0,
                content = (1..240).joinToString("\n") { "line $it" })
            val visibleBars = WindowInsets(top = 48, bottom = 32)
            var bars by mutableStateOf(visibleBars)
            var ready by mutableStateOf(false)
            var pageCount by mutableStateOf(0)
            compose.setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Box(Modifier.requiredSize(320.dp, 480.dp).testTag("paper")) {
                                PagedReader(
                                    chapter = chapter, style = StyleSettings(fontSizeSp = 16f),
                                    format = FormatSettings(indent = 0, readerPadTop = 12),
                                    reader = reader, pageStyle = mode, systemBars = bars,
                                    navTick = 0, navDir = 1, seekRequest = null, onSeekApplied = {},
                                    previousChapterData = null, nextChapterData = null,
                                    onToggleMenu = {}, onPrevChapter = {}, onNextChapter = {},
                                    onBackgroundReady = { ready = true }, onProgress = { _, count -> pageCount = count }
                                )
                            }
                        }
                    }
                }
            }
            compose.waitUntil(10_000) { ready && pageCount > 1 }
            fun checkPage(textTop: Float) {
                val paper = compose.onNodeWithTag("paper")
                val pixels = paper.captureToImage().toPixelMap()
                // 左边距内的色带应始终贴住屏幕两端，在系统栏边界处不能再次出现。
                assertTrue(pixels[4, 8].let { it.red > it.blue + .5f })
                assertTrue(pixels[4, 56].let { it.blue > it.red + .5f })
                assertTrue(pixels[4, 440].let { it.blue > it.green + .5f })
                assertTrue(pixels[4, 472].let { it.green > it.blue + .5f })
                val text = compose.onNodeWithText("line 1", substring = true).fetchSemanticsNode()
                assertEquals(textTop, text.positionInRoot.y - paper.fetchSemanticsNode().positionInRoot.y, 1f)
            }
            checkPage(60f)
            val visibleCount = pageCount
            compose.runOnIdle { bars = WindowInsets(0) }
            compose.mainClock.advanceTimeBy(240)
            compose.waitUntil(10_000) { pageCount < visibleCount }
            checkPage(12f)
            compose.runOnIdle { bars = visibleBars }
            compose.mainClock.advanceTimeBy(240)
            compose.waitUntil(10_000) { pageCount == visibleCount }
            checkPage(60f)
        } finally {
            image.delete()
        }
    }
}
