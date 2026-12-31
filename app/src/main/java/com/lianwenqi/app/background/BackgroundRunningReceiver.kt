package com.lianwenqi.app.background

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.lianwenqi.app.appContainer
import com.lianwenqi.app.firstUseAccepted
import kotlinx.coroutines.launch

/** System boot/update restoration and our immutable notification's explicit stop action. */
class BackgroundRunningReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, ACTION_STOP)) return
        if (intent.action != ACTION_STOP && !context.firstUseAccepted) return
        val pending = goAsync()
        val container = context.applicationContext.appContainer
        container.appScope.launch {
            try {
                if (intent.action == ACTION_STOP) {
                    container.backgroundRunningController.setEnabled(false)
                } else {
                    // A stored opt-in is required. Recheck permissions; never turn on after a denial.
                    container.backgroundRunningController.restore()
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_STOP = "com.lianwenqi.app.background.STOP"
    }
}
