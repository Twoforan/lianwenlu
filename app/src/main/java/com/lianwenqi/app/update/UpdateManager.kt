package com.lianwenqi.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Application-scoped owner. UI scopes only enqueue/observe; they never own the download. */
class UpdateManager private constructor(context: Context) {
    private val context = context.applicationContext
    private val workManager = WorkManager.getInstance(this.context)
    private val checker = UpdateChecker(this.context)
    private val installedVersionCode by lazy { checker.currentVersionCode() }
    private val preferences = this.context.getSharedPreferences("app_update_download", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val enqueueMutex = Mutex()
    private val cancellationLock = Any()
    private var cancellationGeneration = 0L
    private var cancellationJob: Job? = null
    private val installationLock = Any()
    private val installationGate = UpdateInstallationGate(SystemClock::elapsedRealtime)
    private val mutableState = MutableStateFlow(UpdateDownloadState())
    val state: StateFlow<UpdateDownloadState> = mutableState.asStateFlow()
    @Volatile private var currentWork: WorkInfo? = null

    init {
        scope.launch {
            workManager.getWorkInfosForUniqueWorkFlow(UNIQUE_WORK_NAME).collect {
                enqueueMutex.withLock {
                    // A flow value may have waited behind cancel/start. Re-read after acquiring
                    // the same lock rather than reviving a stale DOWNLOADING snapshot.
                    runCatching { currentWorks() }.onSuccess { publish(selectCurrent(it)) }
                }
            }
        }
    }

    /** Returns after WorkManager has durably enqueued the unique job, never after downloading. */
    suspend fun start(info: UpdateInfo) {
        val generation = synchronized(cancellationLock) { cancellationGeneration }
        // Backgrounding may destroy the UI scope; finish the durable enqueue. An explicit
        // close invalidates older starts and serializes its WorkManager cancellation below.
        withContext(NonCancellable + Dispatchers.IO) {
            awaitCancellation()
            enqueueMutex.withLock {
                if (generation != synchronized(cancellationLock) { cancellationGeneration }) {
                    throw CancellationException("更新下载已取消")
                }
                try {
                    val existing = currentWorks()
                    val active = existing.firstOrNull { !it.state.isFinished }
                    if (active != null) {
                        publish(active)
                        return@withLock
                    }
                    validateInfo(info)
                    val key = UpdateDownloadFiles.requestKey(info)
                    val ready = existing.firstOrNull {
                        it.state == WorkInfo.State.SUCCEEDED &&
                            it.tags.contains(REQUEST_TAG_PREFIX + key) && readyFile(it) != null
                    }
                    if (ready != null) {
                        publish(ready)
                        return@withLock
                    }
                    val request = downloadRequest(info)
                    currentWork = null
                    mutableState.value = UpdateDownloadState(
                        versionName = info.versionName,
                        phase = UpdateDownloadPhase.QUEUED
                    )
                    workManager.enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, request)
                        .result.get(10, TimeUnit.SECONDS)
                    val scheduled = currentWorks()
                    val accepted = scheduled.firstOrNull { !it.state.isFinished }
                        ?: scheduled.firstOrNull { it.id == request.id }
                        ?: throw IOException("更新下载未能入队，请重试")
                    preferences.edit().putString(KEY_LAST_WORK, accepted.id.toString()).commit()
                    publish(accepted)
                } catch (e: Exception) {
                    mutableState.value = UpdateDownloadState(
                        versionName = info.versionName,
                        phase = UpdateDownloadPhase.FAILED,
                        error = e.cause?.message ?: e.message ?: "无法安排更新下载，请重试"
                    )
                    throw e
                }
            }
        }
    }

    /**
     * Explicit close invalidates earlier starts immediately. The application job outlives the
     * dialog and serializes cancellation with enqueue; no WorkManager wait runs on the UI thread.
     * Finished work and its verified APK remain available for the existing installation flow.
     */
    fun cancelDownload(): Job = synchronized(cancellationLock) {
        cancellationGeneration++
        val previousCancellation = cancellationJob
        scope.launch {
            previousCancellation?.join()
            enqueueMutex.withLock {
                try {
                    val active = currentWorks().firstOrNull { !it.state.isFinished }
                    if (active != null) {
                        preferences.edit().putString(KEY_LAST_WORK, active.id.toString()).commit()
                    }
                    workManager.cancelUniqueWork(UNIQUE_WORK_NAME).result.get(10, TimeUnit.SECONDS)
                    publish(selectCurrent(currentWorks()))
                } catch (e: Exception) {
                    mutableState.update { it.copy(error = "无法停止更新下载，请重试：${e.cause?.message ?: e.message.orEmpty()}") }
                }
            }
        }.also { cancellationJob = it }
    }

    /** A newly opened dialog waits for the previous close before deciding whether to check. */
    suspend fun awaitCancellation() {
        while (true) {
            val pending = synchronized(cancellationLock) { cancellationJob } ?: return
            pending.join()
            if (pending === synchronized(cancellationLock) { cancellationJob }) return
        }
    }

    private fun currentWorks(): List<WorkInfo> =
        workManager.getWorkInfosForUniqueWork(UNIQUE_WORK_NAME).get(10, TimeUnit.SECONDS)

    /** Explicit user action. Unknown-source permission is handled by the private bridge Activity. */
    fun install(): Boolean = synchronized(installationLock) {
        val work = currentWork
        if (work == null || work.state != WorkInfo.State.SUCCEEDED || readyFile(work) == null) {
            installationError("安装包尚未就绪或已被清理，请重新下载")
            return@synchronized false
        }
        if (!canInstallPackages()) {
            return@synchronized launchBridge(work.id.toString())
        }
        launchInstaller(work)
    }

    /**
     * Call only while the host Activity is RESUMED. Never called from a Worker.
     * One persisted claim per Work id prevents installer/permission-return loops across recreation.
     */
    fun installReadyUpdateAutomatically(): Boolean = synchronized(installationLock) {
        val work = currentWork ?: return@synchronized false
        if (mutableState.value.phase != UpdateDownloadPhase.READY ||
            !canInstallPackages() || readyFile(work) == null ||
            preferences.getString(KEY_AUTO_OPENED_WORK, null) == work.id.toString()
        ) return@synchronized false
        launchInstaller(work)
    }

    fun canInstallPackages(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openUnknownSourceSettings() {
        runCatching { context.startActivity(checker.unknownSourceSettingsIntent()) }
            .onFailure { installationError("无法打开安装未知应用设置，请在系统设置中授权") }
    }

    fun openReleasePage(url: String) {
        val uri = Uri.parse(url)
        if (uri.scheme != "https" && uri.scheme != "http") {
            installationError("发布页面地址无效")
            return
        }
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }.onFailure { installationError("没有可打开发布页面的应用") }
    }

    internal suspend fun notificationUpdateIsReady(workId: String): Boolean =
        withContext(Dispatchers.IO) {
            val work = notificationWork(workId) ?: return@withContext false
            readyFile(work) != null
        }

    internal suspend fun installFromNotification(workId: String): Boolean = withContext(Dispatchers.IO) {
        val work = notificationWork(workId) ?: run {
            installationError("此更新任务已失效，请重新检查更新")
            return@withContext false
        }
        synchronized(installationLock) {
            if (!canInstallPackages()) return@synchronized false
            launchInstaller(work)
        }
    }

    private suspend fun notificationWork(workId: String): WorkInfo? {
        val id = runCatching { UUID.fromString(workId) }.getOrNull() ?: return null
        // The tap may arrive between notify() and WorkManager committing Result.success().
        val finished = withTimeoutOrNull(10_000L) {
            workManager.getWorkInfoByIdFlow(id).first { it == null || it.state.isFinished }
        }
        if (finished?.state != WorkInfo.State.SUCCEEDED) return null
        val works = workManager.getWorkInfosForUniqueWork(UNIQUE_WORK_NAME).get(10, TimeUnit.SECONDS)
        val current = selectCurrent(works)
        return current?.takeIf { it.id == id && it.state == WorkInfo.State.SUCCEEDED }
    }

    private fun launchBridge(workId: String): Boolean {
        if (!installationGate.claim(workId, UpdateInstallationGate.Route.AUTHORIZATION)) return true
        return runCatching {
            context.startActivity(UpdateInstallActivity.intent(context, workId))
            true
        }.getOrElse {
            installationError("无法打开安装授权页面，请重试")
            false
        }
    }

    private fun launchInstaller(work: WorkInfo): Boolean {
        val file = readyFile(work) ?: run {
            installationError("安装包已被清理，请重新下载")
            return false
        }
        // Already accepted in this short transition window; a later explicit retry is still allowed.
        if (!installationGate.claim(work.id.toString(), UpdateInstallationGate.Route.INSTALLER)) return true
        // Record before launch: a recreated/resumed Activity must not open it again after cancel.
        if (!preferences.edit().putString(KEY_AUTO_OPENED_WORK, work.id.toString()).commit()) {
            installationError("无法保存安装状态，请重试")
            return false
        }
        return runCatching {
            context.startActivity(checker.installIntent(file))
            // Keep the ready notification as a fallback if the OS suppresses an Activity launch.
            mutableState.update { it.copy(error = null) }
            true
        }.getOrElse {
            installationError("无法启动系统安装器，请点击安装重试")
            false
        }
    }

    private fun installationError(message: String) {
        mutableState.update { it.copy(error = message) }
    }

    private fun selectCurrent(works: List<WorkInfo>): WorkInfo? =
        works.firstOrNull { !it.state.isFinished }
            ?: works.firstOrNull { it.id.toString() == preferences.getString(KEY_LAST_WORK, null) }
            ?: works.firstOrNull()

    private fun publish(work: WorkInfo?) {
        currentWork = work
        mutableState.value = stateFor(work)
    }

    private fun stateFor(work: WorkInfo?): UpdateDownloadState {
        if (work == null || work.state == WorkInfo.State.CANCELLED || alreadyInstalled(work)) return UpdateDownloadState()
        val data = if (work.state.isFinished) work.outputData else work.progress
        val version = data.getString(KEY_VERSION)
            ?: work.tags.firstOrNull { it.startsWith(VERSION_TAG_PREFIX) }?.removePrefix(VERSION_TAG_PREFIX)
        val phase = when (work.state) {
            WorkInfo.State.RUNNING -> UpdateDownloadPhase.DOWNLOADING
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> UpdateDownloadPhase.QUEUED
            WorkInfo.State.SUCCEEDED -> if (readyFile(work) != null) UpdateDownloadPhase.READY else UpdateDownloadPhase.FAILED
            WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> UpdateDownloadPhase.FAILED
        }
        return UpdateDownloadState(
            versionName = version,
            phase = phase,
            downloadedBytes = data.getLong(KEY_DOWNLOADED, 0L).coerceAtLeast(0L),
            totalBytes = data.getLong(KEY_TOTAL, 0L).coerceAtLeast(0L),
            error = when {
                work.state == WorkInfo.State.SUCCEEDED && phase == UpdateDownloadPhase.FAILED -> "安装包已被清理，请重新下载"
                else -> data.getString(KEY_ERROR)
            }
        )
    }

    private fun alreadyInstalled(work: WorkInfo): Boolean {
        val targetCode = work.outputData.getLong(KEY_VERSION_CODE, 0L)
        return work.state == WorkInfo.State.SUCCEEDED && targetCode > 0L && installedVersionCode >= targetCode
    }

    private fun readyFile(work: WorkInfo): File? {
        if (work.state != WorkInfo.State.SUCCEEDED || alreadyInstalled(work)) return null
        val name = work.outputData.getString(KEY_FILE_NAME) ?: return null
        if (name != File(name).name || name.contains('/') || name.contains('\\') || !name.endsWith(".apk")) return null
        val directory = File(context.filesDir, UpdateChecker.UPDATE_DIRECTORY)
        val file = File(directory, name)
        val size = work.outputData.getLong(KEY_DOWNLOADED, 0L)
        return file.takeIf { size > 0L && it.isFile && it.length() == size &&
            it.canonicalFile.parentFile == directory.canonicalFile }
    }

    companion object {
        internal const val UNIQUE_WORK_NAME = "app-update-download"
        internal const val VERSION_TAG_PREFIX = "app-update-version:"
        internal const val REQUEST_TAG_PREFIX = "app-update-request:"
        internal const val KEY_VERSION = "version"
        internal const val KEY_URL = "apk_url"
        internal const val KEY_APK_NAME = "apk_name"
        internal const val KEY_EXPECTED_SIZE = "expected_size"
        internal const val KEY_SHA256 = "sha256"
        internal const val KEY_DOWNLOADED = "downloaded"
        internal const val KEY_TOTAL = "total"
        internal const val KEY_FILE_NAME = "file_name"
        internal const val KEY_VERSION_CODE = "target_version_code"
        internal const val KEY_ERROR = "error"
        private const val KEY_LAST_WORK = "last_work"
        private const val KEY_AUTO_OPENED_WORK = "auto_opened_work"
        @Volatile private var instance: UpdateManager? = null

        fun get(context: Context): UpdateManager = instance ?: synchronized(this) {
            instance ?: UpdateManager(context).also { instance = it }
        }

        internal fun downloadRequest(info: UpdateInfo): OneTimeWorkRequest =
            OneTimeWorkRequestBuilder<UpdateDownloadWorker>()
                .setInputData(workDataOf(
                    KEY_VERSION to info.versionName,
                    KEY_URL to info.apkUrl,
                    KEY_APK_NAME to UpdateDownloadFiles.safeApkName(info.apkName),
                    KEY_EXPECTED_SIZE to info.apkSizeBytes,
                    KEY_SHA256 to info.apkSha256
                ))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .keepResultsForAtLeast(30, TimeUnit.DAYS)
                .addTag(VERSION_TAG_PREFIX + info.versionName)
                .addTag(REQUEST_TAG_PREFIX + UpdateDownloadFiles.requestKey(info))
                .build()

        private fun validateInfo(info: UpdateInfo) {
            require(info.versionName.isNotBlank() && info.versionName.length <= 128) { "版本信息无效" }
            val url = info.apkUrl?.toHttpUrlOrNull()
            require(url?.isHttps == true && url.toString().length <= 4096) { "安装包下载地址无效，必须使用 HTTPS" }
            require(info.apkSizeBytes >= 0L) { "安装包大小无效" }
            require(info.apkSha256 == null || info.apkSha256.matches(Regex("(?i)[0-9a-f]{64}"))) { "安装包校验信息无效" }
        }

        internal fun progressData(version: String, downloaded: Long, total: Long): Data = workDataOf(
            KEY_VERSION to version,
            KEY_DOWNLOADED to downloaded,
            KEY_TOTAL to total
        )
    }
}
