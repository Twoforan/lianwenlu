package com.lianwenqi.app.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import java.io.File
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import com.lianwenqi.app.update.UpdateCheckResult
import com.lianwenqi.app.update.UpdateDownloadPhase
import com.lianwenqi.app.update.UpdateDownloadState
import com.lianwenqi.app.update.UpdateInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 不访问发布源，不下载真实 APK；覆盖弹窗状态和固定底部操作。 */
@RunWith(AndroidJUnit4::class)
class CheckUpdateDialogUiTest {
    @get:Rule val compose = createComposeRule()
    private var backgroundClicks = 0
    private var downloadClicks = 0
    private var checkClicks = 0
    private var dismissClicks = 0
    private var installClicks = 0
    private var releaseClicks = 0
    private var permissionClicks = 0

    private val release = UpdateInfo(
        versionName = "5.0.0",
        releaseNotes = "优化创作体验\n修复已知问题",
        htmlUrl = "https://example.invalid/releases/5.0.0",
        apkUrl = "https://example.invalid/app.apk",
        apkName = "app.apk"
    )

    @Test fun teaPreview() {
        show(info = release.copy(versionName = "5.1.1"), currentVersion = "5.1.0")
        compose.onNodeWithText("请作者喝杯奶茶 ☕").assertIsDisplayed()
        SystemClock.sleep(500)
        screenshot("tea-update.png")
        compose.onNodeWithText("请作者喝杯奶茶 ☕").performClick()
        compose.onNodeWithContentDescription("作者微信收款码").assertIsDisplayed()
        SystemClock.sleep(500)
        screenshot("tea-support.png")
    }

    @Test fun newVersionOffersSeparateBackgroundAndInstallActions() {
        show()
        compose.onNodeWithText("发现新版本").assertIsDisplayed()
        screenshot("update-dialog-light.png")
        compose.onNodeWithText("后台下载").performClick()
        compose.onNodeWithText("下载并安装").performClick()
        compose.onNodeWithContentDescription("关闭检查更新").performClick()
        compose.runOnIdle {
            assertEquals(1, backgroundClicks)
            assertEquals(1, downloadClicks)
            assertEquals(1, dismissClicks)
        }
    }

    @Test fun cachedVersionStillOffersDownloadAndExplicitRefresh() {
        show(result = UpdateCheckResult.Newer(release, fromCache = true, refreshError = "连接超时"))
        compose.onNodeWithText("已知有新版本").assertIsDisplayed()
        compose.onNodeWithText("上次成功检查到 v5.0.0，仍可继续下载；本次刷新失败：连接超时。").assertIsDisplayed()
        compose.onNodeWithText("下载并安装").performClick()
        compose.onNodeWithText("重新检查").performClick()
        compose.runOnIdle {
            assertEquals(1, downloadClicks)
            assertEquals(1, checkClicks)
        }
    }

    @Test fun authorQqIsVisibleAndCopiesOnTap() {
        show()
        compose.onNodeWithText("如果有什么改进建议和发现ui有未覆盖到的地方，添加作者qq：").assertIsDisplayed()
        compose.onNodeWithText("1983845064").performClick()
        compose.runOnIdle {
            val clipboard = InstrumentationRegistry.getInstrumentation().targetContext
                .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            assertEquals("1983845064", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        }
    }

    @Test fun downloadingKeepsProgressUntilExplicitBackgroundOrClose() {
        show(download = UpdateDownloadState(
            versionName = "5.0.0", phase = UpdateDownloadPhase.DOWNLOADING,
            downloadedBytes = 5L * 1024 * 1024, totalBytes = 10L * 1024 * 1024
        ))
        compose.onNodeWithText("50%").assertIsDisplayed()
        compose.onNode(isDialog()).performTouchInput { click(Offset(2f, 2f)) }
        pressBack()
        compose.runOnIdle { assertEquals(0, dismissClicks) }
        compose.onNodeWithText("后台下载").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(0, dismissClicks)
            assertEquals(1, backgroundClicks)
            assertEquals(0, downloadClicks)
        }
        compose.onNodeWithContentDescription("关闭检查更新").performClick()
        compose.runOnIdle { assertEquals(1, dismissClicks) }
    }

    @Test fun preparingDownloadAlsoSeparatesBackgroundFromExplicitClose() {
        show(starting = true)
        compose.onNodeWithText("后台下载").assertIsEnabled().performClick()
        compose.onNodeWithContentDescription("关闭检查更新").performClick()
        compose.runOnIdle {
            assertEquals(1, backgroundClicks)
            assertEquals(1, dismissClicks)
            assertEquals(0, downloadClicks)
        }
    }

    @Test fun outsideAndBackCanCloseBeforeDownloading() {
        show()
        compose.onNode(isDialog()).performTouchInput { click(Offset(2f, 2f)) }
        compose.runOnIdle { assertEquals(1, dismissClicks) }
        pressBack()
        // Injected key events travel through the Android input queue before Compose callbacks.
        compose.waitUntil(5_000) { dismissClicks == 2 }
        compose.runOnIdle { assertEquals(2, dismissClicks) }
    }

    @Test fun longReleaseNotesKeepFooterAndCloseVisibleInDarkTheme() {
        show(info = release.copy(releaseNotes = (1..100).joinToString("\n") { "改进 $it：优化创作功能和应用体验" }), dark = true)
        compose.onNodeWithText("后台下载").assertIsDisplayed().performClick()
        compose.onNodeWithText("下载并安装").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭检查更新").assertIsDisplayed()
        screenshot("update-dialog-dark-long.png")
    }

    @Test fun readyPackageCanInstallAgainOrStayForLater() {
        show(result = null, download = UpdateDownloadState(versionName = "5.0.0", phase = UpdateDownloadPhase.READY))
        compose.onNodeWithText("安装包已就绪").assertIsDisplayed()
        compose.onNodeWithText("立即安装").performClick()
        compose.onNodeWithText("稍后安装").performClick()
        compose.runOnIdle {
            assertEquals(1, installClicks)
            assertEquals(1, dismissClicks)
        }
    }

    @Test fun checkingDisablesRepeatRequestsAndCanBeClosed() {
        show(result = null, checking = true)
        compose.onNodeWithText("检查中…").assertIsNotEnabled()
        compose.onNodeWithContentDescription("关闭检查更新").performClick()
        compose.runOnIdle { assertEquals(1, dismissClicks) }
    }

    @Test fun unknownDownloadLengthAndDeniedInstallPermissionRemainActionable() {
        show(canInstall = false, download = UpdateDownloadState(versionName = "5.0.0", phase = UpdateDownloadPhase.DOWNLOADING))
        compose.onNodeWithText("正在连接下载服务…").assertIsDisplayed()
        compose.onNodeWithText("去授权").performClick()
        compose.onNodeWithText("后台下载").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, permissionClicks) }
    }

    @Test fun releaseWithoutApkOpensReleasePage() {
        show(info = release.copy(apkUrl = null))
        compose.onNodeWithText("前往发布页").performClick()
        compose.runOnIdle { assertEquals(1, releaseClicks) }
    }

    private fun pressBack() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val downTime = SystemClock.uptimeMillis()
        val down = KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK,
            0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD)
        val up = KeyEvent(downTime, downTime + 1, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK,
            0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD)
        assertTrue("Android rejected Back down", automation.injectInputEvent(down, true))
        assertTrue("Android rejected Back up", automation.injectInputEvent(up, true))
        compose.waitForIdle()
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val file = File(instrumentation.targetContext.getExternalFilesDir(null), name)
        instrumentation.uiAutomation.takeScreenshot().let { bitmap ->
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    private fun show(
        info: UpdateInfo = release,
        result: UpdateCheckResult? = UpdateCheckResult.Newer(info),
        download: UpdateDownloadState = UpdateDownloadState(),
        checking: Boolean = false,
        starting: Boolean = false,
        canInstall: Boolean = true,
        dark: Boolean = false, currentVersion: String = "4.8.7"
    ) {
        compose.setContent {
            LianWenQiTheme(darkTheme = dark) {
                Dialog(
                    onDismissRequest = { dismissClicks++ },
                    properties = DialogProperties(
                        usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
                        dismissOnBackPress = false, dismissOnClickOutside = false
                    )
                ) {
                    CheckUpdateDialogContent(
                        currentVersion = currentVersion, checking = checking, result = result, download = download,
                        starting = starting, canInstall = canInstall, onCheck = { checkClicks++ }, onDownload = { downloadClicks++ },
                        onBackgroundUpdate = { backgroundClicks++ }, onInstall = { installClicks++ },
                        onAllowInstall = { permissionClicks++ }, onOpenRelease = { releaseClicks++ },
                        onDismiss = { dismissClicks++ }
                    )
                }
            }
        }
    }
}
