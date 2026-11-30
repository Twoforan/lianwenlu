package com.lianwenqi.app.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/**
 * 仅检查 Android 电池优化豁免，供电池单项状态展示与测试使用；不代表通知等后台运行条件齐全。
 */
fun isBackgroundRunningPermissionGranted(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val powerManager = context.getSystemService(PowerManager::class.java)
    return powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
}

/** 优先打开当前应用的电池优化授权页，系统不支持时回退到电池优化列表。 */
fun openBackgroundRunningPermissionSettings(context: Context): Boolean {
    val requestIntent = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching {
        context.startActivity(requestIntent)
        true
    }.getOrElse {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrDefault(false)
    }
}

/** 打开本应用的系统通知页；提供渠道 ID 时优先打开该常驻通知渠道。 */
fun openBackgroundNotificationSettings(context: Context, channelId: String? = null): Boolean {
    val appNotificationsIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    val preferredIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !channelId.isNullOrBlank()) {
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    } else {
        appNotificationsIntent
    }

    if (runCatching {
            context.startActivity(preferredIntent)
            true
        }.getOrDefault(false)
    ) {
        return true
    }

    if (preferredIntent !== appNotificationsIntent && runCatching {
            context.startActivity(appNotificationsIntent)
            true
        }.getOrDefault(false)
    ) {
        return true
    }
    return openAppDetailsSettings(context)
}

/** 打开系统应用详情页，作为厂商定制后台权限页的通用兜底入口。 */
fun openAppDetailsSettings(context: Context): Boolean = runCatching {
    context.startActivity(
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    true
}.getOrDefault(false)
