package com.lianwenqi.app

import android.content.Intent
import android.content.pm.PackageInfo
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lianwenqi.app.background.style.StyleDistillationNotifications
import com.lianwenqi.app.ui.navigation.RootNavHost
import com.lianwenqi.app.ui.screens.UpdateAnnouncementDialog
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import com.lianwenqi.app.ui.theme.ThemeAccent
import com.lianwenqi.app.update.UpdateAnnouncementStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var openDistillationRequest by mutableLongStateOf(0L)
    private var showUpdateAnnouncement by mutableStateOf(false)
    private var announcementVersionCode: Long = 0L
    private val updateAnnouncementStore by lazy { UpdateAnnouncementStore(applicationContext) }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeDistillationIntent(intent)
    }

    private fun consumeDistillationIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(StyleDistillationNotifications.EXTRA_OPEN_DISTILLATION, false) == true) {
            intent.removeExtra(StyleDistillationNotifications.EXTRA_OPEN_DISTILLATION)
            openDistillationRequest++
        }
    }

    override fun onResume() {
        super.onResume()
        // 从系统授权页或后台返回时重新校验；撤权不能继续显示为已启用。
        val container = applicationContext.appContainer
        container.backgroundRunningController.refresh()
        // 后台中断的任务可能仍为 RUNNING，但已经没有执行租约；回到前台时立即交给现有恢复调度器。
        container.appScope.launch {
            try {
                container.agentTaskScheduler.enqueueRecoveryScan("FOREGROUND")
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w("AgentRecovery", "无法安排前台任务恢复", error)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_UPDATE_ANNOUNCEMENT_VISIBLE, showUpdateAnnouncement)
        outState.putLong(STATE_UPDATE_ANNOUNCEMENT_VERSION, announcementVersionCode)
        super.onSaveInstanceState(outState)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consumeDistillationIntent(intent)
        val packageInfo = runCatching { packageManager.getPackageInfo(packageName, 0) }.getOrNull()
        announcementVersionCode = packageInfo?.let(::longVersionCode) ?: 0L
        val restoredVersionCode = savedInstanceState?.getLong(STATE_UPDATE_ANNOUNCEMENT_VERSION, 0L)
        showUpdateAnnouncement = if (
            restoredVersionCode == announcementVersionCode &&
            savedInstanceState?.containsKey(STATE_UPDATE_ANNOUNCEMENT_VISIBLE) == true
        ) {
            savedInstanceState?.getBoolean(STATE_UPDATE_ANNOUNCEMENT_VISIBLE) == true &&
                !updateAnnouncementStore.isAcknowledged(announcementVersionCode)
        } else if (packageInfo != null) {
            updateAnnouncementStore.shouldShowForLaunch(
                currentVersionCode = announcementVersionCode,
                firstInstallTime = packageInfo.firstInstallTime,
                lastUpdateTime = packageInfo.lastUpdateTime
            )
        } else false
        setContent {
            val prefs = applicationContext.appContainer.prefs
            val night by prefs.nightMode.collectAsState(initial = false)
            val accentId by prefs.themeAccentId.collectAsState(initial = null)
            val frosted by prefs.frostedGlass.collectAsState(initial = false)
            LianWenQiTheme(darkTheme = night, theme = ThemeAccent.fromId(accentId), frosted = frosted) {
                RootNavHost(openDistillationRequest = openDistillationRequest)
                if (showUpdateAnnouncement) {
                    UpdateAnnouncementDialog {
                        updateAnnouncementStore.acknowledge(announcementVersionCode)
                        showUpdateAnnouncement = false
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun longVersionCode(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()

    private companion object {
        const val STATE_UPDATE_ANNOUNCEMENT_VISIBLE = "update_announcement_visible"
        const val STATE_UPDATE_ANNOUNCEMENT_VERSION = "update_announcement_version"
    }
}
