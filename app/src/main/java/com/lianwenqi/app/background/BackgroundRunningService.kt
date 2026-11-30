package com.lianwenqi.app.background

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.lianwenqi.app.MainActivity
import com.lianwenqi.app.R
import com.lianwenqi.app.appContainer

/** Carries only live AI requests. No sticky restart, scheduled work, or idle wake-lock renewal. */
class BackgroundRunningService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null
    private var foreground = false
    private val handler = Handler(Looper.getMainLooper())
    private val deadline = Runnable {
        appContainer.backgroundRunningController.onServiceFailure(
            this,
            IllegalStateException("本次后台运行已到时限，已释放后台保护，请回到应用后重新开启")
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopProtection()
        } else {
            appContainer.backgroundRunningController.onServiceStart(this)
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    internal fun startProtection() {
        if (foreground) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "AI 生成后台运行", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "仅在 AI 正在生成时维持后台执行" }
        )
        val notification = notification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        foreground = true
        // Both a platform timeout and a service deadline bound this lease, including on older OSes.
        // No request or retry extends it while the same service is running.
        val powerManager = getSystemService(PowerManager::class.java)
            ?: error("无法获取系统电源管理服务")
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "$packageName:ai-generation"
        ).apply {
            setReferenceCounted(false)
            acquire(MAX_PROTECTION_MS)
        }
        handler.postDelayed(deadline, MAX_PROTECTION_MS)
    }

    internal fun stopProtection() {
        releaseProtection()
        stopSelf()
    }

    private fun releaseProtection() {
        handler.removeCallbacks(deadline)
        wakeLock?.let { lock -> runCatching { if (lock.isHeld) lock.release() } }
        wakeLock = null
        if (foreground) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            foreground = false
        }
    }

    /** Android 15 dataSync budget exhausted: stop synchronously within the system grace period. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        appContainer.backgroundRunningController.onServiceFailure(
            this,
            IllegalStateException("系统已限制后台运行时长，已停止后台保护，请回到应用后重试")
        )
        // Keep this unconditional even if the controller no longer owns this service instance.
        stopProtection()
    }

    override fun onDestroy() {
        releaseProtection()
        appContainer.backgroundRunningController.onServiceDestroyed(this)
        super.onDestroy()
    }

    private fun notification(): Notification {
        val openApp = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_nav_settings)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("AI 正在生成，完成后自动结束后台运行")
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private companion object {
        const val CHANNEL_ID = "ai_generation_background"
        const val NOTIFICATION_ID = 4107
        // Android 15's dataSync budget is shared across starts; onTimeout remains authoritative.
        const val MAX_PROTECTION_MS = (6 * 60 * 60 - 60) * 1_000L
    }
}
