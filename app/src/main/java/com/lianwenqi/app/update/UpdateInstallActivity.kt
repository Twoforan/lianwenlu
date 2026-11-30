package com.lianwenqi.app.update

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/** User-clicked notification/Install entry point; never launched by a Worker. */
class UpdateInstallActivity : ComponentActivity() {
    private val manager by lazy { UpdateManager.get(applicationContext) }
    private var settingsOpened = false
    private var handled = false
    private val settingsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (!handled) {
            lifecycleScope.launch {
                if (manager.canInstallPackages()) installAndFinish()
                else finishWithMessage("尚未允许安装未知应用，可稍后点击安装重试")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsOpened = savedInstanceState?.getBoolean(KEY_SETTINGS_OPENED) ?: false
        handled = savedInstanceState?.getBoolean(KEY_HANDLED) ?: false
        if (handled) {
            finish()
            return
        }
        lifecycleScope.launch {
            val ready = runCatching { manager.notificationUpdateIsReady(workId()) }.getOrDefault(false)
            if (!ready) {
                finishWithMessage("安装包尚未就绪或更新任务已失效，请重新检查更新")
            } else if (manager.canInstallPackages()) {
                installAndFinish()
            } else if (!settingsOpened) {
                settingsOpened = true
                runCatching {
                    settingsLauncher.launch(UpdateChecker(this@UpdateInstallActivity).unknownSourceSettingsIntent().apply {
                        removeFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }.onFailure { finishWithMessage("无法打开安装授权设置，请在系统设置中授权") }
            }
            // After recreation while Settings is open, wait for its registered result, do not relaunch.
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(KEY_SETTINGS_OPENED, settingsOpened)
        outState.putBoolean(KEY_HANDLED, handled)
        super.onSaveInstanceState(outState)
    }

    private suspend fun installAndFinish() {
        if (handled) return
        handled = true
        val installed = runCatching { manager.installFromNotification(workId()) }.getOrDefault(false)
        if (!installed) Toast.makeText(this, "无法启动安装，请在应用中点击安装重试", Toast.LENGTH_LONG).show()
        finish()
    }

    private fun workId(): String = intent.getStringExtra(EXTRA_WORK_ID).orEmpty()

    private fun finishWithMessage(message: String) {
        handled = true
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        finish()
    }

    companion object {
        private const val EXTRA_WORK_ID = "update_work_id"
        private const val KEY_SETTINGS_OPENED = "settings_opened"
        private const val KEY_HANDLED = "handled"

        internal fun intent(context: Context, workId: String): Intent =
            Intent(context, UpdateInstallActivity::class.java).apply {
                putExtra(EXTRA_WORK_ID, workId)
                // Make pending intents from different tasks distinct; an old one cannot install a new task.
                data = android.net.Uri.Builder().scheme("lianwenlu-update").authority("install").appendPath(workId).build()
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
    }
}
