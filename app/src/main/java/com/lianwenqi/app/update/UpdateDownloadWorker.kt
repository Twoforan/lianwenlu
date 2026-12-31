package com.lianwenqi.app.update

import android.content.Context
import android.os.SystemClock
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.lianwenqi.app.firstUseAccepted
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException

/** The only download executor. It never starts an Activity from the background. */
class UpdateDownloadWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        if (!applicationContext.firstUseAccepted) return Result.retry()
        val version = inputData.getString(UpdateManager.KEY_VERSION).orEmpty()
        val info = UpdateInfo(
            versionName = version,
            releaseNotes = "",
            htmlUrl = "",
            apkUrl = inputData.getString(UpdateManager.KEY_URL),
            apkName = inputData.getString(UpdateManager.KEY_APK_NAME).orEmpty(),
            apkSizeBytes = inputData.getLong(UpdateManager.KEY_EXPECTED_SIZE, 0L),
            apkSha256 = inputData.getString(UpdateManager.KEY_SHA256)
        )
        val target = File(File(applicationContext.filesDir, UpdateChecker.UPDATE_DIRECTORY),
            UpdateDownloadFiles.apkFileName(info))
        return com.lianwenqi.app.data.storage.StorageFileSafety.withProtectedFileSuspending(target) {
            var artifact: File? = null
            try {
                if (version.isBlank() || info.apkUrl.isNullOrBlank()) throw IOException("更新任务信息不完整")
                UpdateNotifications.cancelResult(applicationContext)
                setProgress(UpdateManager.progressData(version, 0L, info.apkSizeBytes))
                // Fail visibly rather than pretending a long download can survive without foreground mode.
                setForeground(UpdateNotifications.foregroundInfo(applicationContext, version, 0L, info.apkSizeBytes))
                var lastProgressAt = 0L
                val checker = UpdateChecker(applicationContext)
                val apk = checker.downloadApk(info) { downloaded, total ->
                    if (isStopped) throw CancellationException("更新下载已停止")
                    val now = SystemClock.elapsedRealtime()
                    if (downloaded == 0L || now - lastProgressAt >= 500L || (total > 0L && downloaded == total)) {
                        lastProgressAt = now
                        setProgressAsync(UpdateManager.progressData(version, downloaded, total))
                        UpdateNotifications.progress(applicationContext, version, downloaded, total)
                    }
                }
                artifact = apk
                currentCoroutineContext().ensureActive()
                val targetVersionCode = checker.archiveVersionCode(apk)
                val output = workDataOf(
                    UpdateManager.KEY_VERSION to version,
                    UpdateManager.KEY_DOWNLOADED to apk.length(),
                    UpdateManager.KEY_TOTAL to apk.length(),
                    UpdateManager.KEY_VERSION_CODE to targetVersionCode,
                    UpdateManager.KEY_FILE_NAME to apk.name
                )
                setProgress(output)
                currentCoroutineContext().ensureActive()
                if (targetVersionCode > checker.currentVersionCode()) {
                    UpdateNotifications.ready(applicationContext, id.toString(), version)
                }
                Result.success(output)
            } catch (e: CancellationException) {
                // A constraint loss/process stop is rescheduled by WorkManager, never shown as failure.
                artifact?.delete()
                throw e
            } catch (e: Exception) {
                artifact?.delete()
                val message = (e.message ?: "下载失败，请检查网络后重试").take(600)
                UpdateNotifications.failed(applicationContext, version, message)
                Result.failure(workDataOf(
                    UpdateManager.KEY_VERSION to version,
                    UpdateManager.KEY_ERROR to message
                ))
            }
        }
    }
}
