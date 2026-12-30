package com.lianwenqi.app.background

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** System facts only: visiting a settings screen never counts as granting permission. */
data class BackgroundRunningPermissionState(
    val batteryExempt: Boolean,
    val notificationPermissionGranted: Boolean,
    val notificationsEnabled: Boolean,
    val channelEnabled: Boolean
) {
    val canRun: Boolean
        get() = batteryExempt && notificationPermissionGranted && notificationsEnabled && channelEnabled

    val missingPermissionMessage: String?
        get() = when {
            !notificationPermissionGranted -> "请先允许系统通知权限，再开启后台运行"
            !notificationsEnabled -> "请先在系统设置中允许炼文炉发送通知，再开启后台运行"
            !channelEnabled -> "请先开启“后台运行常驻通知”通知渠道，再开启后台运行"
            !batteryExempt -> "请先允许应用不受电池优化限制，再开启后台运行"
            else -> null
        }
}

object BackgroundRunningPermissions {
    // Keep the original ID so upgrading does not bypass a user's existing channel settings.
    const val CHANNEL_ID = "ai_generation_background"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
            ?: error("无法获取系统通知管理服务")
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "后台运行常驻通知", NotificationManager.IMPORTANCE_LOW).apply {
                description = "开启后台运行期间持续显示，点击可返回炼文炉；在应用设置中关闭后台运行后移除"
                setShowBadge(false)
            }
        )
    }

    fun read(context: Context): BackgroundRunningPermissionState {
        val batteryExempt = runCatching {
            context.getSystemService(PowerManager::class.java)
                ?.isIgnoringBatteryOptimizations(context.packageName) == true
        }.getOrDefault(false)
        val notificationPermissionGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        val notificationsEnabled = runCatching {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }.getOrDefault(false)
        val channelEnabled = runCatching {
            ensureChannel(context)
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = manager?.getNotificationChannel(CHANNEL_ID)
            channel != null && channel.importance != NotificationManager.IMPORTANCE_NONE &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || channel.group == null ||
                    manager.getNotificationChannelGroup(channel.group)?.isBlocked != true)
        }.getOrDefault(false)
        return BackgroundRunningPermissionState(
            batteryExempt, notificationPermissionGranted, notificationsEnabled, channelEnabled
        )
    }
}
