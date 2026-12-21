package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 设置页顶部「主题」入口改为纯图标后的验收截图。
 * 只渲染无 ViewModel 的真实生产组件，不访问用户数据库或真实 API。
 */
@RunWith(AndroidJUnit4::class)
class SettingsHeaderIconOnlyUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun themeEntryIsIconOnlyAndScreenshotsAreSaved() {
        var dark by mutableStateOf(false)
        composeRule.setContent {
            LianWenQiTheme(darkTheme = dark) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Column(
                        Modifier.width(420.dp).fillMaxHeight()
                            .background(settingsPageBackground(dark)).testTag(PAGE_TAG)
                    ) {
                        SettingsPageHeader(
                            selectedTabIndex = 2,
                            nightMode = dark,
                            onSelectTab = {},
                            onOpenPersonalization = {},
                            onOpenUpdate = {}
                        )
                        GeneralSettingsTab(
                            nightMode = dark,
                            onOpenManual = {}, onOpenPrefix = {}, onOpenBackup = {},
                            onOpenRestore = {}, onOpenAiTools = {}, onOpenCompression = {},
                            onOpenMemory = {}, onOpenStyle = {}, onOpenBackgroundRunning = {}
                        )
                    }
                }
            }
        }
        // 按钮不再有「主题」文字；无障碍名称仍保留。
        composeRule.onNodeWithText("主题").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("个性化设置").assertIsDisplayed()
        capture("theme-icon-only-light")

        composeRule.runOnIdle { dark = true }
        composeRule.onNodeWithText("主题").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("个性化设置").assertIsDisplayed()
        capture("theme-icon-only-dark")
    }

    private fun capture(name: String) {
        composeRule.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir(null))
        check(directory.isDirectory || directory.mkdirs()) { "无法创建截图目录：$directory" }
        val output = File(directory, "settings-header-$name.png")
        val bitmap = composeRule.onNodeWithTag(PAGE_TAG).captureToImage().asAndroidBitmap()
        output.outputStream().use { stream ->
            assertTrue("PNG 保存失败：$output", bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
        }
        assertTrue("截图为空：$output", output.length() > 0L)
        Log.i("SettingsHeaderIconOnlyUiTest", "Saved ${output.absolutePath}")

        // 顶部区域局部图，便于直接核对「主题」按钮只剩图标。
        val cropHeight = minOf(170, bitmap.height)
        val cropped = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, cropHeight)
        val cropOutput = File(directory, "settings-header-$name-crop.png")
        cropOutput.outputStream().use { stream ->
            assertTrue("局部 PNG 保存失败：$cropOutput", cropped.compress(Bitmap.CompressFormat.PNG, 100, stream))
        }
        Log.i("SettingsHeaderIconOnlyUiTest", "Saved ${cropOutput.absolutePath}")
    }

    private companion object {
        const val PAGE_TAG = "settings-header-icon-only-fixture"
    }
}
