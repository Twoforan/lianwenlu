package com.lianwenqi.app.background

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.lianwenqi.app.MainActivity
import com.lianwenqi.app.R
import com.lianwenqi.app.appContainer
import com.lianwenqi.app.firstUseAccepted

/** User-enabled writing session: visible until switched off, with a wake lock only during AI work. */
class BackgroundRunningService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null
    private var foreground = false
    private var activeRequests = 0
    private val handler = Handler(Looper.getMainLooper())
    private val permissionCheck = object : Runnable {
        override fun run() {
            if (!foreground) return
            validatePermissions()
            if (foreground) handler.postDelayed(this, PERMISSION_CHECK_MS)
        }
    }
    private val permissionChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = validatePermissions()
    }

    override fun onCreate() {
        super.onCreate()
        ContextCompat.registerReceiver(
            this,
            permissionChanges,
            IntentFilter().apply {
                addAction("android.os.action.POWER_SAVE_WHITELIST_CHANGED")
                addAction("android.app.action.APP_BLOCK_STATE_CHANGED")
                addAction("android.app.action.NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED")
                addAction("android.app.action.NOTIFICATION_CHANNEL_GROUP_BLOCK_STATE_CHANGED")
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!firstUseAccepted) {
            stopSelf()
            return START_NOT_STICKY
        }
        // A null intent is Android's own sticky restart, not an instruction to disable protection.
        appContainer.backgroundRunningController.onServiceStart(this)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    internal fun startProtection() {
        if (foreground) return
        val permissions = BackgroundRunningPermissions.read(this)
        check(permissions.canRun) { permissions.missingPermissionMessage ?: "后台运行权限未允许" }
        val notification = notification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // This is a user-controlled, ongoing writing session, not a finite data-sync job.
            // Its specific purpose is also declared in PROPERTY_SPECIAL_USE_FGS_SUBTYPE.
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        foreground = true
        handler.postDelayed(permissionCheck, PERMISSION_CHECK_MS)
    }

    internal fun setActiveRequestCount(count: Int) {
        val changed = activeRequests != count
        activeRequests = count
        if (count > 0 && wakeLock?.isHeld != true) {
            val powerManager = getSystemService(PowerManager::class.java)
                ?: error("无法获取系统电源管理服务")
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK, "$packageName:ai-generation"
            ).apply {
                setReferenceCounted(false)
                acquire(MAX_REQUEST_WAKE_MS)
            }
        } else if (count == 0) {
            releaseWakeLock()
        }
        if (foreground && changed) {
            val permissions = BackgroundRunningPermissions.read(this)
            check(permissions.canRun) { permissions.missingPermissionMessage ?: "后台运行权限未允许" }
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification())
        }
    }

    private fun validatePermissions() {
        if (!foreground) return
        val permissions = BackgroundRunningPermissions.read(this)
        if (!permissions.canRun) {
            appContainer.backgroundRunningController.onServiceFailure(
                this, IllegalStateException(permissions.missingPermissionMessage ?: "后台运行权限已撤销")
            )
        }
    }

    internal fun stopProtection() {
        releaseProtection()
        stopSelf()
    }

    private fun releaseWakeLock() {
        wakeLock?.let { lock -> runCatching { if (lock.isHeld) lock.release() } }
        wakeLock = null
    }

    private fun releaseProtection() {
        handler.removeCallbacks(permissionCheck)
        releaseWakeLock()
        if (foreground) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            foreground = false
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        appContainer.backgroundRunningController.onServiceFailure(
            this, IllegalStateException("系统已停止后台服务，请回到应用后重新开启")
        )
        stopProtection()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(permissionChanges) }
        releaseProtection()
        if (firstUseAccepted) appContainer.backgroundRunningController.onServiceDestroyed(this)
        super.onDestroy()
    }

    private fun notification(): Notification {
        val openApp = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, NOTIFICATION_ID, openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getBroadcast(
            this, NOTIFICATION_ID,
            Intent(this, BackgroundRunningReceiver::class.java).setAction(BackgroundRunningReceiver.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, BackgroundRunningPermissions.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_nav_settings)
            .setContentTitle("${getString(R.string.app_name)} · 后台运行中")
            .setContentText(
                if (activeRequests > 0) "正在处理 $activeRequests 个 AI 请求，点击返回应用"
                else "后台运行已开启，等待生成任务；点击返回应用"
            )
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "关闭后台运行", stop)
            .build()
    }

    companion object {
        const val NOTIFICATION_ID = 4107
        private const val PERMISSION_CHECK_MS = 10_000L
        // Bounded protection for live requests only. An idle session never prevents CPU sleep.
        private const val MAX_REQUEST_WAKE_MS = 6 * 60 * 60 * 1_000L
    }
}
