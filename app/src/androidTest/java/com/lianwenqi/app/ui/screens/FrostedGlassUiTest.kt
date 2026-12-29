package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.asAndroidBitmap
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
    fun highTransparencySwipeNeverExposesTheLightBaseBetweenWallpapers() {
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val files = List(2) { File.createTempFile("glass-tab", ".png", cache) }
        try {
            files.forEachIndexed { index, file ->
                val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(if (index == 0) Color.BLUE else Color.GREEN)
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            var useDefault by mutableStateOf(false)
            compose.setContent {
                LianWenQiTheme(darkTheme = false, frosted = true) {
                    CompositionLocalProvider(LocalNavigationTransparency provides 100) {
                        val pager = rememberPagerState { files.size }
                        FrostedPage(if (useDefault) null else files[pager.settledPage].path) {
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
            // 两张壁纸都没有红色分量，浅色底则有。逐帧检查，不能只断言滑动结束后的截图。
            compose.mainClock.autoAdvance = false
            for (left in listOf(true, false)) {
                root.performTouchInput { if (left) swipeLeft() else swipeRight() }
                compose.waitUntil(8_000) {
                    compose.mainClock.advanceTimeByFrame()
                    val pixel = centerPixel()
                    assertTrue("Unexpected light frame: ${Color.red(pixel)}", Color.red(pixel) < 120)
                    if (left) Color.green(pixel) > 200 else Color.blue(pixel) > 200
                }
            }
            compose.mainClock.autoAdvance = true
            compose.runOnIdle { useDefault = true }
            assertTrue(Color.red(centerPixel()) > 180)
        } finally {
            compose.mainClock.autoAdvance = true
            files.forEach { it.delete() }
        }
    }

    @Test
    fun settingsTabsKeepTheSameBackgroundAsGeneral() {
        compose.setContent {
            LianWenQiTheme(darkTheme = false, frosted = true) {
                FrostedPage { SettingsScreen() }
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
