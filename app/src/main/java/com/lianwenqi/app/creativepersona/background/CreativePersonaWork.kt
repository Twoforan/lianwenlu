package com.lianwenqi.app.creativepersona.background

import android.Manifest
import android.content.pm.PackageManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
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
import com.lianwenqi.app.creativepersona.data.CreativePersonaProfile
import com.lianwenqi.app.creativepersona.service.PERSONA_PROMPT_VERSION
import com.lianwenqi.app.creativepersona.service.PERSONA_RUNNING_STATES
import com.lianwenqi.app.creativepersona.service.PersonaRunSuperseded
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class WorkManagerCreativePersonaScheduler(context: Context) : CreativePersonaScheduler {
    private val manager = WorkManager.getInstance(context.applicationContext)
    override suspend fun enqueue(profileId: Long, generation: Long) {
        val request = OneTimeWorkRequestBuilder<CreativePersonaWorker>()
            .setInputData(workDataOf("profileId" to profileId, "generation" to generation))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag("creative-persona").build()
        withContext(Dispatchers.IO) {
            manager.enqueueUniqueWork(uniqueName(profileId, generation), ExistingWorkPolicy.KEEP, request)
                .result.get(10, TimeUnit.SECONDS)
        }
    }
    override suspend fun cancel(profileId: Long, generation: Long) {
        withContext(Dispatchers.IO) {
            manager.cancelUniqueWork(uniqueName(profileId, generation)).result.get(10, TimeUnit.SECONDS)
        }
    }
    companion object {
        fun uniqueName(profileId: Long, generation: Long) = "creative-persona-$profileId-$generation"
    }
}

class CreativePersonaWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!applicationContext.firstUseAccepted) return Result.retry()
        val id = inputData.getLong("profileId", -1)
        val generation = inputData.getLong("generation", -1)
        if (id <= 0 || generation < 0) return Result.failure()
        val container = applicationContext.appContainer
        val repository = container.creativePersonaRepository
        val initial = container.database.creativePersonaDao().getProfile(id) ?: return Result.success()
        if (initial.generation != generation || initial.status !in PERSONA_RUNNING_STATES ||
            initial.promptVersion != PERSONA_PROMPT_VERSION) return Result.success()
        return try {
            setForeground(foreground(initial))
            coroutineScope {
                val updates = launch {
                    repository.observeProfile(id).collect { profile ->
                        if (profile != null && profile.generation == generation && profile.status in PERSONA_RUNNING_STATES) {
                            notifyIfAllowed(notificationId(id), profile)
                        }
                    }
                }
                try {
                    container.creativePersonaAnalysisService.run(id, generation)
                } finally {
                    updates.cancel()
                }
            }
            val result = container.database.creativePersonaDao().getProfile(id)
            if (result?.generation == generation && result.status in setOf("COMPLETED", "FAILED", "PAUSED")) {
                notifyIfAllowed(notificationId(id) + 1_000_000, result, ongoing = false)
            }
            Result.success()
        } catch (_: PersonaRunSuperseded) {
            Result.success()
        } catch (cancelled: CancellationException) {
            // WorkManager will recover system interruptions; explicit commands already fenced the generation.
            throw cancelled
        } catch (_: Exception) {
            val dao = container.database.creativePersonaDao()
            container.database.withTransaction {
                val current = dao.getProfile(id)
                if (current?.generation == generation && current.status in PERSONA_RUNNING_STATES) {
                    dao.updateProfile(current.copy(status = "FAILED", errorMessage = "后台执行中断，请打开档案继续分析",
                        updatedAt = System.currentTimeMillis()))
                }
            }
            Result.failure()
        }
    }

    private fun foreground(profile: CreativePersonaProfile): ForegroundInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId(profile.id), notification(profile), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else ForegroundInfo(notificationId(profile.id), notification(profile))

    private fun notifyIfAllowed(id: Int, profile: CreativePersonaProfile, ongoing: Boolean = true) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(applicationContext,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        try { notificationManager().notify(id, notification(profile, ongoing)) } catch (_: SecurityException) { }
    }

    private fun notificationManager() = applicationContext.getSystemService(NotificationManager::class.java)

    private fun notification(profile: CreativePersonaProfile, ongoing: Boolean = true): android.app.Notification {
        notificationManager().createNotificationChannel(NotificationChannel(
            CHANNEL, "创作人格分析", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(applicationContext, profile.id.toInt(),
            Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val status = when (profile.status) { "COMPLETED" -> profile.analysisStage.ifBlank { "分析完成" }; "FAILED" -> "分析中断，可继续"; "PAUSED" -> "分析已暂停，请打开档案查看"; else -> profile.analysisStage }
        return NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_general_style)
            .setContentTitle("创作人格分析")
            .setContentText(status)
            .setContentIntent(open).setOngoing(ongoing).setOnlyAlertOnce(true)
            .setAutoCancel(!ongoing)
            .apply { if (ongoing) setProgress(100, profile.progress, false) }
            .build()
    }
    companion object {
        private const val CHANNEL = "creative_persona_analysis"
        private fun notificationId(id: Long) = 150_000 + Math.floorMod(id, 800_000).toInt()
    }
}
