package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.ui.components.BookCover
import com.lianwenqi.app.ui.theme.FrostedPage
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import com.lianwenqi.app.ui.theme.LocalNavigationTransparency
import com.lianwenqi.app.ui.theme.LocalShelfTransparency
import com.lianwenqi.app.ui.theme.ThemeAccent
import com.lianwenqi.app.ui.theme.appColors
import com.lianwenqi.app.ui.theme.frostedBackdrop
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FrostedGlassUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun highTransparencySwipeNeverExposesTheLightBaseBetweenWallpapers() = withWallpapers { blue, green ->
        var useDefault by mutableStateOf(false)
        compose.setContent {
            LianWenQiTheme(darkTheme = false, frosted = true) {
                CompositionLocalProvider(LocalNavigationTransparency provides 100) {
                    val pager = rememberPagerState { 2 }
                    FrostedPage(if (useDefault) listOf(null, null) else listOf(blue, green),
                        position = { pager.currentPage + pager.currentPageOffsetFraction }) {
                        HorizontalPager(pager, Modifier.fillMaxSize().frostedBackdrop().background(appColors.surface)) {}
                    }
                }
            }
        }
        val root = compose.onRoot()
        fun centerPixel(): Int = root.captureToImage().asAndroidBitmap().let {
            it.getPixel(it.width / 2, it.height / 2)
        }
        compose.waitUntil(8_000) { Color.green(centerPixel()) < 120 }
        val initial = centerPixel()
        // 手指未抬起时已经过渡；往回拖时立刻反向，松手回弹不残留另一张图。
        root.performTouchInput {
            down(Offset(width * .90f, centerY))
            moveTo(Offset(width * .38f, centerY), 120)
        }
        val middle = centerPixel()
        assertTrue("mid-drag: ${Integer.toHexString(middle)}", Color.red(middle) < 120 &&
            Color.green(middle) in 130..185 && Color.blue(middle) in 130..185)
        root.performTouchInput { moveTo(Offset(width * .80f, centerY), 120) }
        assertTrue(Color.green(centerPixel()) < 105)
        root.performTouchInput { advanceEventTime(160); up() }
        assertEquals(initial, centerPixel())

        // 两张壁纸都没有红色分量，浅色底则有。逐帧检查，不能只断言滑动结束后的截图。
        compose.mainClock.autoAdvance = false
        for (left in listOf(true, false)) {
            root.performTouchInput { if (left) swipeLeft() else swipeRight() }
            compose.waitUntil(8_000) {
                compose.mainClock.advanceTimeByFrame()
                val pixel = centerPixel()
                assertTrue("Unexpected light frame: ${Color.red(pixel)}", Color.red(pixel) < 120)
                if (left) Color.green(pixel) > 240 else Color.blue(pixel) > 240
            }
        }
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { useDefault = true }
        assertTrue(Color.red(centerPixel()) > 180)
    }

    @Test
    fun wallpaperAndGlassTrackTheSamePositionInBothDirections() = withWallpapers { blue, green ->
        var position by mutableStateOf(0f)
        compose.setContent {
            LianWenQiTheme(darkTheme = false, frosted = true) {
                FrostedPage(listOf(blue, green, null, blue, blue), position = { position }) {
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxWidth().weight(1f))
                        Box(Modifier.fillMaxWidth().weight(1f).frostedBackdrop(transparency = 50))
                        Box(Modifier.fillMaxWidth().weight(1f).frostedBackdrop(transparency = 75))
                    }
                }
            }
        }
        fun sample(at: Float): List<Int> {
            compose.runOnIdle { position = at }
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            return listOf(1, 3, 5).map { image.getPixel(image.width / 2, image.height * it / 6) }
        }
        compose.waitUntil(8_000) { Color.green(sample(0f)[1]) < 30 && Color.blue(sample(1f)[1]) < 30 }
        val start = sample(0f)
        val end = sample(1f)
        val plain = sample(2f)
        fun checkBlend(at: Float, from: List<Int>, to: List<Int>) {
            val pixels = sample(at)
            val fraction = at - at.toInt()
            pixels.indices.forEach { i ->
                for (shift in listOf(16, 8, 0)) {
                    fun channel(color: Int) = (color shr shift) and 255
                    val expected = channel(from[i]) * (1f - fraction) + channel(to[i]) * fraction
                    assertEquals("position=$at layer=$i channel=$shift", expected, channel(pixels[i]).toFloat(), 3f)
                }
            }
        }
        for (at in listOf(.25f, .49f, .51f, .75f, .5f, .25f)) checkBlend(at, start, end)
        checkBlend(1.5f, end, plain)
        checkBlend(2.5f, plain, start)
        assertEquals(start, sample(3.5f))
    }

    private fun withWallpapers(test: (String, String) -> Unit) {
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val files = List(2) { File.createTempFile("glass-tab", ".png", cache) }
        try {
            files.forEachIndexed { index, file ->
                val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(if (index == 0) Color.BLUE else Color.GREEN)
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            test(files[0].path, files[1].path)
        } finally {
            compose.mainClock.autoAdvance = true
            files.forEach { it.delete() }
        }
    }

    @Test
    fun settingsTintCoversBothSidesOfTheSwipeWithoutASeam() = withWallpapers { blue, green ->
        compose.setContent {
            LianWenQiTheme(darkTheme = false, frosted = true) {
                val pager = rememberPagerState(initialPageOffsetFraction = .5f) { 2 }
                val position = { pager.currentPage + pager.currentPageOffsetFraction }
                FrostedPage(listOf(blue, green), position) {
                    HorizontalPager(pager, Modifier.fillMaxSize().settingsTabTint(position)) { page ->
                        if (page == 1) SettingsScreen()
                    }
                }
            }
        }
        compose.onNodeWithText("设置").assertIsDisplayed()
        fun shot() = compose.onRoot().captureToImage().asAndroidBitmap()
        // 纯色壁纸在同一高度没有横向色差。取分页缝两侧的留白，不采到标题和卡片。
        val margin = with(compose.density) { 4.dp.roundToPx() }
        compose.waitUntil(8_000) {
            val image = shot()
            Color.red(image.getPixel(image.width / 2 - margin, image.height / 2)) in 95..135
        }
        val image = shot()
        for (y in listOf(image.height / 10, image.height / 2)) {
            val left = image.getPixel(image.width / 2 - margin, y)
            val right = image.getPixel(image.width / 2 + margin, y)
            assertEquals("settings seam at y=$y", Color.red(left).toFloat(), Color.red(right).toFloat(), 2f)
        }
    }

    @Test
    fun generalSettingsUsesTheCurrentThemeFromTheFirstFrame() {
        var dark by mutableStateOf(true)
        var open by mutableStateOf(false)
        compose.setContent {
            LianWenQiTheme(darkTheme = dark) {
                FrostedPage { if (open) SettingsScreen() }
            }
        }
        // 先建立夜间主题，再打开设置。每次只推进一帧，避免等到偏好加载完才取色。
        compose.mainClock.autoAdvance = false
        try {
            val margin = with(compose.density) { 4.dp.roundToPx() }
            for (night in listOf(true, false, true)) {
                compose.runOnIdle {
                    dark = night
                    open = true
                }
                compose.mainClock.advanceTimeByFrame()
                val colors = ThemeAccent.WISTERIA.palette(night)
                val page = compose.onRoot().captureToImage().asAndroidBitmap()
                val headerY = compose.onNodeWithText("设置").fetchSemanticsNode().boundsInRoot.center.y.toInt()
                assertEquals("header night=$night", colors.page.toArgb(), page.getPixel(margin, headerY))
                assertEquals("page night=$night", colors.page.toArgb(), page.getPixel(margin, page.height / 2))
                val card = compose.onNodeWithText("关于软件").captureToImage().asAndroidBitmap()
                assertEquals("card night=$night", colors.surface.toArgb(), card.getPixel(card.width / 2, card.height / 10))
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun settingsTabsKeepTheSameBackgroundAsGeneral() {
        compose.setContent {
            LianWenQiTheme(darkTheme = false, frosted = true) {
                FrostedPage { Box(Modifier.fillMaxSize().settingsTabTint { 1f }) { SettingsScreen() } }
            }
        }
        // 在内容区左侧留白的相同位置取色，避开卡片和控件。
        fun backgroundPixels(): List<Int> {
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            val x = with(compose.density) { 4.dp.roundToPx() }
            return (2..4).map { image.getPixel(x, image.height * it / 5) }
        }
        compose.onNodeWithText("关于软件").assertIsDisplayed()
        val general = backgroundPixels()
        for (tab in listOf("模型与供应商", "提示词库")) {
            compose.onNodeWithText(tab).performClick().assertIsSelected()
            assertEquals(tab, general, backgroundPixels())
        }
    }

    @Test
    fun settingsCardsBlurWallpaperIndependentlyOfShelfTransparency() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val wallpaper = File.createTempFile("settings-stripes", ".png", context.cacheDir)
        try {
            val stripes = Bitmap.createBitmap(480, 960, Bitmap.Config.ARGB_8888)
            val row = IntArray(stripes.width) { x -> Color.rgb(if (x % 12 < 6) 0 else 255, 150, 235) }
            for (y in 0 until stripes.height) stripes.setPixels(row, 0, row.size, 0, y, row.size, 1)
            wallpaper.outputStream().use { stripes.compress(Bitmap.CompressFormat.PNG, 100, it) }
            var navigation by mutableStateOf(100)
            var opened = false
            compose.setContent {
                LianWenQiTheme(darkTheme = false, frosted = true) {
                    CompositionLocalProvider(LocalNavigationTransparency provides navigation,
                        LocalShelfTransparency provides 100) {
                        FrostedPage(wallpaper.absolutePath) {
                            Column(Modifier.fillMaxSize().background(settingsPageBackground(false))) {
                                SettingsPageHeader(2, false, {}, {}, {})
                                GeneralSettingsTab(false, { opened = true }, {}, {}, {}, {}, {}, {}, {}, {})
                            }
                        }
                    }
                }
            }
            val card = compose.onNodeWithText("关于软件")
            // 只测卡片顶部空白处的局部边缘，避免把玻璃高光的缓慢渐变当成壁纸条纹。
            fun stripeEdge(): Int {
                val image = card.captureToImage().asAndroidBitmap()
                val step = (image.width / 240).coerceAtLeast(1)
                fun red(x: Int) = Color.red(image.getPixel(x, image.height / 10))
                return (image.width / 3 until image.width * 2 / 3).maxOf { x ->
                    kotlin.math.abs(red(x + step) - red(x))
                }
            }
            compose.waitUntil(8_000) { stripeEdge() > 60 }
            compose.runOnIdle { navigation = 50 }
            compose.waitUntil(8_000) { stripeEdge() < 8 }
            compose.runOnIdle { navigation = 100 }
            compose.waitUntil(8_000) { stripeEdge() > 60 }
            card.performClick()
            compose.runOnIdle { assertTrue(opened) }
        } finally {
            wallpaper.delete()
        }
    }

    @Test
    fun glassKeepsImportedPixelsAndExpandableReplies() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cover = File.createTempFile("glass-cover", ".png", context.cacheDir)
        val wallpaper = File.createTempFile("glass-wallpaper", ".png", context.cacheDir)
        val original = Color.rgb(162, 75, 34)
        try {
            val image = Bitmap.createBitmap(160, 320, Bitmap.Config.ARGB_8888)
            image.eraseColor(original)
            cover.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            for (y in 0 until image.height) for (x in 0 until image.width) {
                val stripe = if ((x + y / 3) % 8 < 4) 45 else 0
                image.setPixel(x, y, Color.rgb(95 + y / 3, 115 + stripe, 205 + stripe))
            }
            wallpaper.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            var night by mutableStateOf(false)
            var collapsed by mutableStateOf(true)
            compose.setContent {
                LianWenQiTheme(darkTheme = night, frosted = true) {
                    FrostedPage(wallpaper.absolutePath) {
                        Column(Modifier.fillMaxSize().testTag("glass").padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                BookCover(Book(title = "雾中灯塔", coverGlyph = "☾", coverColor = 0xFFA68FBC.toInt()),
                                    Modifier.size(78.dp, 107.dp), titleSize = 10)
                                BookCover(Book(title = "长安旧梦", coverPath = cover.absolutePath),
                                    Modifier.size(78.dp, 107.dp).testTag("original"))
                                BookCover(Book(title = "星河回声", coverGlyph = "✦", coverColor = 0xFF3E446D.toInt()),
                                    Modifier.size(78.dp, 107.dp), titleSize = 10)
                            }
                            ChapterGroupCard("第一章", 1, 32, "雾中的灯塔", true, {}) {}
                            ChapterGroupCard("第二章", 1, 36, "海边的夜晚", collapsed, { collapsed = !collapsed }) {
                                MessageCard(false, {}) { Text("描写海边的夜晚", color = appColors.text) }
                                MessageCard(true, {}) { Text("潮水漫过沙滩，远处亮起了灯。", color = appColors.text) }
                            }
                        }
                    }
                }
            }
            compose.onNodeWithText("海边的夜晚").performClick()
            compose.onNodeWithText("潮水漫过沙滩，远处亮起了灯。").assertIsDisplayed()
            fun pixels() = compose.onNodeWithTag("original").captureToImage().asAndroidBitmap()
            compose.waitUntil(8000) { pixels().let { it.getPixel(it.width / 2, it.height / 2) == original } }
            val bitmap = pixels()
            for (i in 1..9) {
                assertEquals(original, bitmap.getPixel(bitmap.width * i / 10, bitmap.height / 2))
            }
            for (dark in listOf(false, true)) {
                compose.runOnIdle { night = dark }
                val shot = compose.onNodeWithTag("glass").captureToImage().asAndroidBitmap()
                File(context.getExternalFilesDir("ui-test-screenshots"), "glass-$dark.png").outputStream().use {
                    assertTrue(shot.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            }
            compose.onNodeWithText("第二章").performClick()
            compose.onNodeWithText("海边的夜晚").assertIsDisplayed()
        } finally {
            cover.delete()
            wallpaper.delete()
        }
    }
}
