package com.lianwenqi.app.ui.navigation

import android.view.KeyEvent
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.dialog
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.appContainer
import com.lianwenqi.app.ui.screens.SettingsScreen
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AboutNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun aboutOpensEveryEntryAndReturnsOneLevelAtATime() {
        compose.setContent {
            LianWenQiTheme(darkTheme = false) {
                val controller = rememberNavController()
                NavHost(controller, startDestination = Routes.SHELL) {
                    guardedComposable(controller, Routes.SHELL) { _, navigation ->
                        SettingsScreen(onOpenAbout = { navigation.navigate(Routes.ABOUT) })
                    }
                    aboutDestinations(controller)
                    // 用本地弹窗验证更新路由，避免对真实发布源发起请求。
                    dialog(Routes.UPDATE) { Text("已打开更新弹窗") }
                }
            }
        }
        compose.onNodeWithText("使用说明").assertDoesNotExist()
        compose.onNodeWithText("关于软件").performClick()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val version = instrumentation.targetContext.appContainer.updateChecker.currentVersionName()
        compose.onNodeWithText("Android $version").assertIsDisplayed()
        val destinations = listOf(
            "使用说明" to "在应用里阅读",
            "检查更新" to "已打开更新弹窗",
            "用户隐私与协议" to "本机数据",
            "开源许可" to "MIT License",
            "免责声明" to "AI 生成内容"
        )
        for ((label, content) in destinations) {
            compose.onNodeWithText(label).performScrollTo().performClick()
            if (label == "检查更新") {
                compose.onNodeWithText(content).assertIsDisplayed()
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            } else {
                compose.onNodeWithText(content).performScrollTo().assertIsDisplayed()
                compose.onNodeWithContentDescription("返回").performClick()
            }
            compose.onNodeWithText("关于软件").assertIsDisplayed()
        }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.onNodeWithText("通用").assertIsDisplayed()
        compose.onNodeWithText("关于软件").assertIsDisplayed()
        compose.onNodeWithText("使用说明").assertDoesNotExist()
    }
}
