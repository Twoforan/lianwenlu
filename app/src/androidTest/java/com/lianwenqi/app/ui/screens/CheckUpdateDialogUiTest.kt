package com.lianwenqi.app.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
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
import java.io.File
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import com.lianwenqi.app.update.UpdateCheckResult
import com.lianwenqi.app.update.UpdateDownloadPhase
import com.lianwenqi.app.update.UpdateDownloadState
import com.lianwenqi.app.update.UpdateInfo
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 不访问发布源，不下载真实 APK；覆盖弹窗状态和固定底部操作。 */
@RunWith(AndroidJUnit4::class)
class CheckUpdateDialogUiTest {
    @get:Rule val compose = createComposeRule()
    private var backgroundClicks = 0
    private var downloadClicks = 0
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

    @Test fun newVersionOffersSeparateBackgroundAndInstallActions() {
        show()
        compose.onNodeWithText("发现新版本").assertIsDisplayed()
        screenshot("update-dialog-light.png")
        compose.onNodeWithText("后台更新").performClick()
        compose.onNodeWithText("下载并安装").performClick()
        compose.onNodeWithContentDescription("关闭检查更新").performClick()
        compose.runOnIdle {
            assertEquals(1, backgroundClicks)
            assertEquals(1, downloadClicks)
            assertEquals(1, dismissClicks)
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

    @Test fun downloadingCanDismissWithoutStartingAnotherTask() {
        show(download = UpdateDownloadState(
            versionName = "5.0.0", phase = UpdateDownloadPhase.DOWNLOADING,
            downloadedBytes = 5L * 1024 * 1024, totalBytes = 10L * 1024 * 1024
        ))
        compose.onNodeWithText("50%").assertIsDisplayed()
        compose.onNodeWithText("后台更新").performClick()
        compose.runOnIdle {
            assertEquals(1, dismissClicks)
            assertEquals(0, backgroundClicks)
            assertEquals(0, downloadClicks)
        }
    }

    @Test fun longReleaseNotesKeepFooterAndCloseVisibleInDarkTheme() {
        show(info = release.copy(releaseNotes = (1..100).joinToString("\n") { "改进 $it：优化创作功能和应用体验" }), dark = true)
        compose.onNodeWithText("后台更新").assertIsDisplayed().performClick()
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
        compose.onNodeWithText("后台更新").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, permissionClicks) }
    }

    @Test fun releaseWithoutApkOpensReleasePage() {
        show(info = release.copy(apkUrl = null))
        compose.onNodeWithText("前往发布页").performClick()
        compose.runOnIdle { assertEquals(1, releaseClicks) }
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
        canInstall: Boolean = true,
        dark: Boolean = false
    ) {
        compose.setContent {
            LianWenQiTheme(darkTheme = dark) {
                Dialog(onDismissRequest = { dismissClicks++ }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                    CheckUpdateDialogContent(
                        currentVersion = "4.8.7", checking = checking, result = result, download = download,
                        canInstall = canInstall, onCheck = {}, onDownload = { downloadClicks++ },
                        onBackgroundUpdate = { backgroundClicks++ }, onInstall = { installClicks++ },
                        onAllowInstall = { permissionClicks++ }, onOpenRelease = { releaseClicks++ },
                        onDismiss = { dismissClicks++ }
                    )
                }
            }
        }
    }
}
