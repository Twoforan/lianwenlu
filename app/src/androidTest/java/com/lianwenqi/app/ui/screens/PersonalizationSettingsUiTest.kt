package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.ui.theme.AppTypography
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Exercises presentation state only; never changes the user's saved backgrounds. */
@RunWith(AndroidJUnit4::class)
class PersonalizationSettingsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun defaultBackgroundsDisableRestoreAndPickersStayIndependent() {
        val events = mutableListOf<String>()
        compose.setContent { TestTheme { Page(events = events) } }
        compose.onNodeWithTag("shelf_restore_default").assertIsNotEnabled()
        compose.onNodeWithTag("chat_restore_default").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("shelf_pick_image").performScrollTo().performClick()
        compose.onNodeWithTag("chat_pick_image").performScrollTo().performClick()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.runOnIdle { assertEquals(listOf("pick-shelf", "pick-chat", "back"), events) }
    }

    @Test
    fun customImagesEnableRestoreAndBusyDisablesEveryImageAction() {
        val events = mutableListOf<String>()
        var busy by mutableStateOf(false)
        val image = createPreviewImage()
        compose.setContent { TestTheme { Page(image.absolutePath, image.absolutePath, busy, events) } }
        compose.onNodeWithTag("shelf_restore_default").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithTag("chat_restore_default").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf("restore-shelf", "restore-chat"), events)
            busy = true
        }
        listOf("shelf_pick_image", "shelf_restore_default", "chat_pick_image", "chat_restore_default").forEach {
            compose.onNodeWithTag(it).performScrollTo().assertIsNotEnabled()
        }
        compose.onNodeWithTag("personalization_busy").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun failedPreviewOffersRecoveryWithoutDisablingReplacement() {
        compose.setContent { TestTheme { Page(shelfPath = "/missing/personalization-test.png") } }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("图片暂时无法预览，可尝试更换图片或恢复默认。").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("书架背景效果示意，默认背景").assertIsDisplayed()
        compose.onNodeWithTag("shelf_pick_image").performScrollTo().assertIsEnabled()
        compose.onNodeWithTag("shelf_restore_default").assertIsEnabled()
    }

    @Test
    fun lightDarkCustomAndLargeFontLayoutsRemainUsable() {
        var dark by mutableStateOf(false)
        var scale by mutableStateOf(1f)
        var path by mutableStateOf<String?>(null)
        val image = createPreviewImage()
        compose.setContent { TestTheme(dark, scale) { Page(path, path) } }
        screenshot("personalization-light.png")
        compose.runOnIdle { dark = true }
        screenshot("personalization-dark.png")
        compose.runOnIdle { path = image.absolutePath }
        compose.waitForIdle()
        screenshot("personalization-custom-dark.png")
        compose.runOnIdle { scale = 2f }
        compose.onNodeWithText("个性化设置").assertIsDisplayed()
        compose.onNodeWithTag("shelf_pick_image").performScrollTo().assertIsDisplayed()
        assertUnclippedText("更换图片", 0)
        assertUnclippedText("恢复默认", 0)
        val pick = compose.onNodeWithTag("shelf_pick_image").fetchSemanticsNode().boundsInRoot
        val restore = compose.onNodeWithTag("shelf_restore_default").fetchSemanticsNode().boundsInRoot
        assertTrue("窄屏大字体操作应纵向排列且不重叠", restore.top >= pick.bottom)
        screenshot("personalization-dark-large-font.png")
        compose.onNodeWithTag("chat_pick_image").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("chat_restore_default").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun restoreConfirmationSeparatesCancelFromConfirm() {
        val events = mutableListOf<String>()
        var visible by mutableStateOf(true)
        compose.setContent {
            TestTheme {
                if (visible) PersonalizationRestoreDialog(chat = true,
                    onConfirm = { events += "confirm"; visible = false },
                    onDismiss = { events += "cancel"; visible = false })
            }
        }
        compose.onNodeWithText("将移除已导入的 AI 聊天背景图，书架背景保持不变。").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle {
            assertEquals(listOf("cancel"), events)
            visible = true
        }
        compose.onNodeWithText("恢复默认").performClick()
        compose.runOnIdle { assertEquals(listOf("cancel", "confirm"), events) }
    }

    @Composable
    private fun Page(shelfPath: String? = null, chatPath: String? = null, busy: Boolean = false,
                     events: MutableList<String> = mutableListOf()) {
        PersonalizationSettingsPage(shelfPath, chatPath, busy,
            onBack = { events += "back" }, onPickShelfImage = { events += "pick-shelf" },
            onPickAiChatImage = { events += "pick-chat" }, onRestoreShelf = { events += "restore-shelf" },
            onRestoreAiChat = { events += "restore-chat" })
    }

    @Composable
    private fun TestTheme(dark: Boolean = false, fontScale: Float = 1f, content: @Composable () -> Unit) {
        val density = LocalDensity.current.density
        CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme(), typography = AppTypography) {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.width(320.dp).fillMaxHeight().testTag("personalization_test_screen")) { content() }
                }
            }
        }
    }

    private fun assertUnclippedText(text: String, index: Int) {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onAllNodesWithText(text, useUnmergedTree = true)[index]
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue("按钮必须提供文字布局", layouts.isNotEmpty())
        layouts.forEach { assertFalse("按钮文字不应被裁切：$text", it.hasVisualOverflow) }
    }

    private fun createPreviewImage(): File {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return File(context.cacheDir, "personalization-ui-test.png").also { file ->
            val bitmap = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(AndroidColor.rgb(79, 91, 119))
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir("ui-test-screenshots"))
        check(directory.isDirectory || directory.mkdirs())
        val bitmap = compose.onNodeWithTag("personalization_test_screen").captureToImage().asAndroidBitmap()
        File(directory, name).outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
