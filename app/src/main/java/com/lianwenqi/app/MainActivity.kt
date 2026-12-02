package com.lianwenqi.app

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import com.lianwenqi.app.background.style.StyleDistillationNotifications
import com.lianwenqi.app.ui.navigation.RootNavHost
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var openDistillationRequest by mutableLongStateOf(0L)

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consumeDistillationIntent(intent)
        setContent {
            val prefs = applicationContext.appContainer.prefs
            val night by prefs.nightMode.collectAsState(initial = false)
            LianWenQiTheme(darkTheme = night) {
                RootNavHost(openDistillationRequest = openDistillationRequest)
            }
        }
    }
}