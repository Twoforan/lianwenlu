package com.lianwenqi.app.background.style

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.lianwenqi.app.MainActivity
import com.lianwenqi.app.R
import com.lianwenqi.app.appContainer
import com.lianwenqi.app.firstUseAccepted
import com.lianwenqi.app.data.style.StyleDistillationTask
import com.lianwenqi.app.data.style.StyleDistillationTaskManager
import com.lianwenqi.app.data.style.StyleDistillationTaskStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** WorkManager scheduler and foreground Worker for the durable style-distillation task. */
class WorkManagerStyleDistillationScheduler(private val context: Context) :
    com.lianwenqi.app.data.style.StyleDistillationScheduler {

    private val appContext = context.applicationContext
    private val workManager: WorkManager get() = WorkManager.getInstance(appContext)

    override suspend fun enqueue(taskId: String, generation: Long) {
        require(taskId.isNotBlank()) { "后台蒸馏任务标识不能为空" }
        await {
            workManager.enqueueUniqueWork(
                uniqueName(taskId, generation),
                ExistingWorkPolicy.KEEP,
                request(taskId, generation)
            )
        }
        // A resumed generation replaces the previous pause/failure result notification.
        StyleDistillationNotifications.cancel(appContext, taskId, generation - 1L)
    }

    override suspend fun cancel(taskId: String, generation: Long) {
        if (taskId.isBlank()) return
        await { workManager.cancelUniqueWork(uniqueName(taskId, generation)) }
        StyleDistillationNotifications.cancel(appContext, taskId, generation)
    }

    private suspend fun await(operation: () -> androidx.work.Operation) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            operation().result.get(10, TimeUnit.SECONDS)
        }
    }

    private fun request(taskId: String, generation: Long) =
        OneTimeWorkRequestBuilder<StyleDistillationWorker>()
            .setInputData(
                workDataOf(
                    StyleDistillationWorker.KEY_TASK_ID to taskId,
                    StyleDistillationWorker.KEY_GENERATION to generation
                )
            )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(TAG)
            .build()

    companion object {
        const val TAG = "style-distillation"

        fun uniqueName(taskId: String, generation: Long): String =
            "style-distillation-$taskId-$generation"
    }
}

class StyleDistillationWorker @JvmOverloads constructor(
    context: Context,
    params: WorkerParameters,
    private val taskManager: StyleDistillationTaskManager? = null
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (!applicationContext.firstUseAccepted) return Result.retry()
        val taskId = inputData.getString(KEY_TASK_ID).orEmpty()
        val generation = inputData.getLong(KEY_GENERATION, Long.MIN_VALUE)
        if (taskId.isBlank() || generation == Long.MIN_VALUE) return Result.success()

        val tasks = taskManager ?: applicationContext.appContainer.styleDistillationTasks
        tasks.awaitReady()
        val notifications = StyleDistillationNotifications
        val initial = tasks.state.value.task
        if (initial == null || !initial.matches(taskId, generation)) {
            notifications.cancelProgress(applicationContext, taskId, generation)
            return Result.success()
        }

        return try {
            try {
                setForeground(notifications.foregroundInfo(applicationContext, initial))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                withContext(NonCancellable) {
                    tasks.interrupted(taskId, generation, "无法启动后台通知，任务已暂停；请回到应用后重试。")
                    notifications.pausedIfCurrent(
                        applicationContext, tasks.state.value.task, taskId, generation
                    )
                }
                return Result.success()
            }

            coroutineScope {
                val updates = launch {
                    tasks.state.collect { state ->
                        val task = state.task ?: return@collect
                        if (task.matches(taskId, generation)) {
                            notifications.progress(applicationContext, task)
                        }
                    }
                }
                try {
                    tasks.run(taskId, generation)
                    currentCoroutineContext().ensureActive()
                    val completed = tasks.state.value.task
                    notifications.resultFor(applicationContext, completed, taskId, generation)
                    notifications.pausedIfCurrent(applicationContext, completed, taskId, generation)
                    Result.success()
                } finally {
                    updates.cancel()
                }
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                tasks.interrupted(taskId, generation, "后台蒸馏被系统中断，已保留成功批次，可继续蒸馏。")
                notifications.pausedIfCurrent(applicationContext, tasks.state.value.task, taskId, generation)
            }
            throw cancelled
        } catch (error: Exception) {
            withContext(NonCancellable) {
                tasks.interrupted(taskId, generation, "后台执行失败，已保留成功批次，请回到应用继续蒸馏。")
                notifications.pausedIfCurrent(applicationContext, tasks.state.value.task, taskId, generation)
                notifications.failed(applicationContext, tasks.state.value.task, taskId, generation, error.message)
            }
            Result.failure()
        } finally {
            notifications.cancelProgress(applicationContext, taskId, generation)
        }
    }

    private fun StyleDistillationTask.matches(id: String, generation: Long): Boolean =
        this.id == id && this.generation == generation &&
            status in setOf(StyleDistillationTaskStatus.QUEUED, StyleDistillationTaskStatus.RUNNING)

    companion object {
        const val KEY_TASK_ID = "styleDistillationTaskId"
        const val KEY_GENERATION = "styleDistillationGeneration"
    }
}

/** Notifications deliberately contain only task name and progress, never sample text or model output. */
object StyleDistillationNotifications {
    const val EXTRA_OPEN_DISTILLATION = "com.lianwenqi.app.OPEN_STYLE_DISTILLATION"
    const val ACTION_PAUSE = "com.lianwenqi.app.style.action.PAUSE"
    const val ACTION_RESUME = "com.lianwenqi.app.style.action.RESUME"
    const val EXTRA_TASK_ID = "styleDistillationTaskId"
    const val EXTRA_GENERATION = "styleDistillationGeneration"

    private const val PROGRESS_CHANNEL = "style_distillation_progress"
    private const val RESULT_CHANNEL = "style_distillation_result"
    private const val NOTIFICATION_ID_BASE = 43_000
    private const val RESULT_NOTIFICATION_ID_BASE = 44_000

    fun foregroundInfo(context: Context, task: StyleDistillationTask): ForegroundInfo {
        channels(context)
        val notification = progressNotification(context, task)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId(task.id, task.generation), notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId(task.id, task.generation), notification)
        }
    }

    fun progress(context: Context, task: StyleDistillationTask) {
        channels(context)
        notify(context, notificationId(task.id, task.generation), progressNotification(context, task))
    }

    fun pausedIfCurrent(context: Context, task: StyleDistillationTask?, taskId: String, oldGeneration: Long) {
        if (task?.id == taskId && task.generation == oldGeneration + 1L &&
            task.status == StyleDistillationTaskStatus.PAUSED
        ) {
            result(context, task.id, task.generation, "文风蒸馏已暂停",
                "${task.profileName} 已暂停，可回到应用继续蒸馏。", ongoing = false)
        }
    }

    fun paused(context: Context, taskId: String, generation: Long) {
        result(context, taskId, generation, "文风蒸馏已暂停", "已保留成功批次，可回到应用继续蒸馏。", ongoing = false)
    }

    fun failed(context: Context, task: StyleDistillationTask?, taskId: String, generation: Long, @Suppress("UNUSED_PARAMETER") message: String?) {
        if (task?.id != taskId || task.generation != generation || task.status != StyleDistillationTaskStatus.FAILED) return
        val name = task.profileName.takeIf { it.isNotBlank() } ?: "文风档案"
        val noSuccessfulResult = task.processedBatches >= task.totalBatches && task.successfulBatches == 0
        val hint = when {
            noSuccessfulResult -> "没有成功结果可保存，请回到应用放弃任务后重新开始。"
            task.canSkipBatch && task.canSaveCurrent -> "可回到应用重试本批、跳过或保存已有文风。"
            task.canSkipBatch -> "可回到应用重试本批或跳过继续。"
            task.canSaveCurrent -> "可回到应用重试当前阶段或保存已有文风。"
            else -> "请回到应用检查任务后重试。"
        }
        result(context, taskId, generation, "文风蒸馏遇到问题", "$name · $hint", ongoing = false)
    }

    fun resultFor(context: Context, task: StyleDistillationTask?, taskId: String, generation: Long) {
        if (task?.id != taskId || task.generation != generation) return
        when (task.status) {
            StyleDistillationTaskStatus.PAUSED -> paused(context, taskId, generation)
            StyleDistillationTaskStatus.FAILED -> failed(context, task, taskId, generation, null)
            StyleDistillationTaskStatus.READY_TO_SAVE -> result(context, taskId, generation,
                "文风蒸馏完成", "${task.profileName} 的最终整理已完成，可回到应用确认保存。", ongoing = false)
            StyleDistillationTaskStatus.SAVED -> result(context, taskId, generation,
                "文风档案已保存", task.profileName, ongoing = false)
            else -> Unit
        }
    }

    fun notificationId(taskId: String, generation: Long): Int =
        NOTIFICATION_ID_BASE + Math.floorMod((taskId.hashCode() * 31L + generation).toInt(), 900_000)

    private fun resultNotificationId(taskId: String, generation: Long): Int =
        RESULT_NOTIFICATION_ID_BASE + Math.floorMod((taskId.hashCode() * 31L + generation).toInt(), 900_000)

    private fun progressNotification(context: Context, task: StyleDistillationTask): Notification {
        val active = task.status == StyleDistillationTaskStatus.QUEUED ||
            task.status == StyleDistillationTaskStatus.RUNNING
        val percent = if (task.totalChars > 0) {
            ((task.processedChars.toDouble() / task.totalChars) * 100).toInt().coerceIn(0, 100)
        } else 0
        val builder = NotificationCompat.Builder(context, PROGRESS_CHANNEL)
            .setSmallIcon(R.drawable.ic_general_style)
            .setContentTitle(if (active) "正在蒸馏文风" else "文风蒸馏")
            .setContentText("${task.profileName} · 已处理 ${task.processedBatches}/${task.totalBatches} 批")
            .setStyle(NotificationCompat.BigTextStyle().bigText(
                "${task.profileName} · 已处理 ${task.processedBatches}/${task.totalBatches} 批\n" +
                    "成功 ${task.successfulBatches} 批 · 跳过 ${task.skippedBatches.size} 批 · " +
                    "剩余 ${(task.totalBatches - task.processedBatches).coerceAtLeast(0)} 批"
            ))
            .setProgress(100, percent, task.totalChars <= 0)
            .setContentIntent(openPendingIntent(context, task.id, task.generation))
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOngoing(active)
        if (active) builder.addAction(0, "暂停", actionPendingIntent(context, ACTION_PAUSE, task.id, task.generation))
        else if ((task.status == StyleDistillationTaskStatus.PAUSED || task.status == StyleDistillationTaskStatus.FAILED) &&
            (task.processedBatches < task.totalBatches || task.successfulBatches > 0)) {
            builder.addAction(0, "继续", actionPendingIntent(context, ACTION_RESUME, task.id, task.generation))
        }
        return builder.build()
    }

    private fun result(context: Context, taskId: String, generation: Long, title: String, text: String, ongoing: Boolean) {
        channels(context)
        notify(context, resultNotificationId(taskId, generation), NotificationCompat.Builder(context, RESULT_CHANNEL)
            .setSmallIcon(R.drawable.ic_general_style)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openPendingIntent(context, taskId, generation))
            .setAutoCancel(!ongoing)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .build())
    }

    fun cancelProgress(context: Context, taskId: String, generation: Long) {
        runCatching {
            context.getSystemService(NotificationManager::class.java)?.cancel(notificationId(taskId, generation))
        }
    }

    fun cancel(context: Context, taskId: String, generation: Long) {
        cancelProgress(context, taskId, generation)
        runCatching {
            context.getSystemService(NotificationManager::class.java)?.cancel(resultNotificationId(taskId, generation))
        }
    }

    private fun openPendingIntent(context: Context, taskId: String, generation: Long): PendingIntent =
        PendingIntent.getActivity(context, notificationId(taskId, generation),
            Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(EXTRA_OPEN_DISTILLATION, true)
            }, pendingFlags())

    private fun actionPendingIntent(context: Context, action: String, taskId: String, generation: Long): PendingIntent =
        PendingIntent.getBroadcast(context, notificationId(taskId, generation) + action.hashCode(),
            Intent(context, StyleDistillationActionReceiver::class.java).apply {
                this.action = action
                putExtra(EXTRA_TASK_ID, taskId)
                putExtra(EXTRA_GENERATION, generation)
            }, pendingFlags())

    private fun pendingFlags() = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun channels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannels(listOf(
            NotificationChannel(PROGRESS_CHANNEL, "文风蒸馏进度", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(RESULT_CHANNEL, "文风蒸馏结果", NotificationManager.IMPORTANCE_DEFAULT)
        ))
    }

    private fun notify(context: Context, id: Int, notification: Notification) {
        runCatching { context.getSystemService(NotificationManager::class.java)?.notify(id, notification) }
    }
}

/** Notification actions are generation-fenced and wait for the application command Job. */
class StyleDistillationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!context.firstUseAccepted && intent.action != StyleDistillationNotifications.ACTION_PAUSE) return
        val taskId = intent.getStringExtra(StyleDistillationNotifications.EXTRA_TASK_ID).orEmpty()
        val generation = intent.getLongExtra(StyleDistillationNotifications.EXTRA_GENERATION, Long.MIN_VALUE)
        if (taskId.isBlank() || generation == Long.MIN_VALUE) return
        val pending = goAsync()
        val manager: StyleDistillationTaskManager = context.applicationContext.appContainer.styleDistillationTasks
        manager.runAction(intent.action, taskId, generation) {
            pending.finish()
        }
    }

    private fun StyleDistillationTaskManager.runAction(action: String?, taskId: String, generation: Long, done: () -> Unit) {
        val job = when (action) {
            StyleDistillationNotifications.ACTION_PAUSE -> pause(taskId, generation)
            StyleDistillationNotifications.ACTION_RESUME -> resume(taskId, generation)
            else -> null
        }
        if (job == null) {
            done()
        } else {
            job.invokeOnCompletion { done() }
        }
    }
}
