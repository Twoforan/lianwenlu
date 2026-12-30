package com.lianwenqi.app.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo

internal object UpdateNotifications {
    private const val PROGRESS_CHANNEL = "app_update_download"
    private const val RESULT_CHANNEL = "app_update_result"
    private const val PROGRESS_ID = 20501
    private const val RESULT_ID = 20502

    fun foregroundInfo(context: Context, version: String, downloaded: Long, total: Long): ForegroundInfo {
        val notification = progressNotification(context, version, downloaded, total)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(PROGRESS_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else ForegroundInfo(PROGRESS_ID, notification)
    }

    fun progress(context: Context, version: String, downloaded: Long, total: Long) {
        notify(context, PROGRESS_ID, progressNotification(context, version, downloaded, total))
    }

    fun ready(context: Context, workId: String, version: String) {
        channels(context)
        notify(context, RESULT_ID, NotificationCompat.Builder(context, RESULT_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("$version 下载完成")
            .setContentText("点击安装更新；安装前仍需系统确认")
            .setContentIntent(PendingIntent.getActivity(context, workId.hashCode(),
                UpdateInstallActivity.intent(context, workId), pendingFlags()))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build())
    }

    fun failed(context: Context, version: String, error: String) {
        channels(context)
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pending = launch?.let {
            PendingIntent.getActivity(context, RESULT_ID, it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), pendingFlags())
        }
        notify(context, RESULT_ID, NotificationCompat.Builder(context, RESULT_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("$version 更新下载失败")
            .setContentText(error)
            .setStyle(NotificationCompat.BigTextStyle().bigText(error))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build())
    }

    fun cancelResult(context: Context) {
        manager(context).cancel(RESULT_ID)
    }

    private fun progressNotification(context: Context, version: String, downloaded: Long, total: Long): Notification {
        channels(context)
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pending = launch?.let { PendingIntent.getActivity(context, PROGRESS_ID, it, pendingFlags()) }
        val percent = if (total > 0L) ((downloaded.toDouble() / total) * 100).toInt().coerceIn(0, 100) else 0
        return NotificationCompat.Builder(context, PROGRESS_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("正在下载 $version")
            .setContentText(if (total > 0L) "已下载 $percent%" else "正在下载安装包…")
            .setProgress(100, percent, total <= 0L)
            .setContentIntent(pending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun pendingFlags(): Int = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun channels(context: Context) {
        manager(context).createNotificationChannels(listOf(
            NotificationChannel(PROGRESS_CHANNEL, "更新下载进度", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(RESULT_CHANNEL, "更新下载结果", NotificationManager.IMPORTANCE_DEFAULT)
        ))
    }

    private fun manager(context: Context): NotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun notify(context: Context, id: Int, notification: Notification) {
        // POST_NOTIFICATIONS denial does not prevent WorkManager's foreground service from running.
        try {
            manager(context).notify(id, notification)
        } catch (_: SecurityException) {
            // READY/FAILED remain observable when the user has disabled app notifications.
        }
    }
}
