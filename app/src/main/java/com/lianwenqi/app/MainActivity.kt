package com.lianwenqi.app

import com.lianwenqi.app.ui.theme.LocalShelfBorder
import com.lianwenqi.app.ui.theme.LocalUiBorder
import android.content.Intent
import androidx.compose.foundation.layout.BoxWithConstraints
import com.lianwenqi.app.data.LayoutMode
import com.lianwenqi.app.ui.LocalWindowLayout
import com.lianwenqi.app.ui.WindowLayout
import android.os.Bundle
import androidx.compose.runtime.CompositionLocalProvider
import com.lianwenqi.app.ui.theme.LocalShelfTransparency
import com.lianwenqi.app.ui.theme.LocalNavigationTransparency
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
import com.lianwenqi.app.ui.screens.FirstUseDialog
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import com.lianwenqi.app.ui.theme.ThemeAccent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var openDistillationRequest by mutableLongStateOf(0L)
    private var termsAccepted by mutableStateOf(false)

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
        termsAccepted = applicationContext.firstUseAccepted
        if (!termsAccepted) return
        refreshForegroundTasks()
    }

    private fun refreshForegroundTasks() {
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consumeDistillationIntent(intent)
        val app = application as LianWenQiApplication
        termsAccepted = app.hasAcceptedTerms
        setContent {
            if (!termsAccepted) {
                LianWenQiTheme {
                    FirstUseDialog(
                        consent = app.firstUseConsent,
                        onDecline = ::finish,
                        onAccepted = {
                            app.startIfAccepted()
                            termsAccepted = app.hasAcceptedTerms
                            if (termsAccepted) refreshForegroundTasks()
                        }
                    )
                }
                return@setContent
            }
            val prefs = applicationContext.appContainer.prefs
            val night by prefs.nightMode.collectAsState(initial = false)
            val accentId by prefs.themeAccentId.collectAsState(initial = null)
            val frosted by prefs.frostedGlass.collectAsState(initial = false)
            LianWenQiTheme(darkTheme = night, theme = ThemeAccent.fromId(accentId), frosted = frosted) {
                val shelf by prefs.shelfTransparency.collectAsState(initial = 50)
                val navigation by prefs.navigationTransparency.collectAsState(initial = 50)
                val shelfBorder by prefs.shelfBorder.collectAsState(initial = true)
                val uiBorder by prefs.uiBorder.collectAsState(initial = true)
                CompositionLocalProvider(
                    LocalShelfBorder provides shelfBorder,
                    LocalUiBorder provides uiBorder,
                    LocalShelfTransparency provides shelf,
                    LocalNavigationTransparency provides navigation
                ) {
                    val layoutMode by prefs.layoutMode.collectAsState(initial = LayoutMode.AUTO)
                    BoxWithConstraints {
                        val layout = WindowLayout(layoutMode, maxWidth.value.toInt())
                        CompositionLocalProvider(LocalWindowLayout provides layout) {
                            RootNavHost(openDistillationRequest = openDistillationRequest)
                        }
                    }
                }
            }
        }
    }

}
