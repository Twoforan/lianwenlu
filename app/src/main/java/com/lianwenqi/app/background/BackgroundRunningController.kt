package com.lianwenqi.app.background

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.lianwenqi.app.data.Prefs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Application-owned request guard. All service state is confined to Main; the mutex serializes
 * preference changes and request entry/exit while a service-start acknowledgement is pending.
 * Restoring an enabled preference never starts an idle service.
 */
class BackgroundRunningController(
    context: Context,
    private val prefs: Prefs,
    private val scope: CoroutineScope
) : AiRequestGuard {
    private val context = context.applicationContext
    private val mutex = Mutex()
    private val requests = ActiveAiRequests()
    private val mutableError = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = mutableError.asStateFlow()

    private var enabled = false
    private var blockedByFailure = false
    private class StartAttempt {
        val acknowledgement = CompletableDeferred<Result<Unit>>()
        var candidate: BackgroundRunningService? = null
    }

    private var service: BackgroundRunningService? = null
    private var starting: StartAttempt? = null

    init {
        scope.launch {
            prefs.backgroundRunning.catch { cause ->
                withContext(Dispatchers.Main.immediate) {
                    mutex.withLock { failLocked(cause) }
                }
            }.collect { refresh() }
        }
    }

    /** An explicit enable requires the current battery-optimization exemption. */
    suspend fun setEnabled(enabled: Boolean): Result<Unit> =
        withContext(NonCancellable + Dispatchers.Main.immediate) {
            mutex.withLock {
                try {
                    if (!enabled) {
                        this@BackgroundRunningController.enabled = false
                        stopLocked()
                        prefs.setBackgroundRunning(false)
                    } else {
                        check(hasPermission()) { PERMISSION_ERROR }
                        blockedByFailure = false
                        this@BackgroundRunningController.enabled = true
                        if (requests.count > 0) ensureServiceLocked()
                        // Persist true only after any necessary service start has actually succeeded.
                        prefs.setBackgroundRunning(true)
                        check(this@BackgroundRunningController.enabled && !blockedByFailure) {
                            mutableError.value ?: "后台运行服务已停止，请重新开启"
                        }
                    }
                    mutableError.value = null
                    Result.success(Unit)
                } catch (cause: Exception) {
                    failLocked(cause)
                    Result.failure(cause)
                }
            }
        }

    /** Called on app resume and preference emissions, including process-start restoration. */
    fun refresh() {
        scope.launch(Dispatchers.Main.immediate) {
            mutex.withLock {
                try {
                    reconcileLocked()
                } catch (cause: Exception) {
                    failLocked(cause)
                }
            }
        }
    }

    override suspend fun begin(): Long = withContext(Dispatchers.Main.immediate) {
        mutex.withLock {
            val token = requests.begin()
            try {
                // Reading here also covers a request arriving before initial preference collection.
                reconcileLocked()
            } catch (cause: Exception) {
                failLocked(cause)
            }
            token
        }
    }

    override suspend fun end(token: Long) = withContext(Dispatchers.Main.immediate) {
        mutex.withLock {
            requests.end(token)
            if (requests.count == 0) stopLocked()
        }
    }

    private suspend fun reconcileLocked() {
        if (!prefs.backgroundRunning.first()) {
            enabled = false
            stopLocked()
            return
        }
        if (blockedByFailure) {
            enabled = false
            stopLocked()
            prefs.setBackgroundRunning(false)
            return
        }
        check(hasPermission()) { PERMISSION_ERROR }
        enabled = true
        if (requests.count > 0) ensureServiceLocked() else stopLocked()
    }

    private suspend fun ensureServiceLocked() {
        if (service != null) return
        val attempt = StartAttempt()
        starting = attempt
        try {
            // May throw ForegroundServiceStartNotAllowedException / SecurityException on newer OSes.
            ContextCompat.startForegroundService(
                context,
                Intent(context, BackgroundRunningService::class.java)
            )
            val result = withTimeoutOrNull(START_TIMEOUT_MS) { attempt.acknowledgement.await() }
                ?: Result.failure(IllegalStateException("后台运行服务启动超时，请回到应用后重新开启"))
            result.getOrThrow()
            check(enabled && !blockedByFailure && service != null) {
                mutableError.value ?: "后台运行服务已停止，请重新开启"
            }
        } finally {
            if (starting === attempt) starting = null
        }
    }

    private fun stopLocked() {
        val running = service
        service = null
        if (running != null) running.stopProtection()
        // Also cancel a start intent that has not reached onStartCommand yet.
        runCatching { context.stopService(Intent(context, BackgroundRunningService::class.java)) }
    }

    private suspend fun failLocked(cause: Throwable) {
        enabled = false
        blockedByFailure = true
        mutableError.value = cause.message?.takeIf { it.isNotBlank() }
            ?: "后台运行不可用，请回到应用后重新开启"
        stopLocked()
        // A storage failure must not escape an AI request or an Android lifecycle callback.
        runCatching { prefs.setBackgroundRunning(false) }
    }

    private fun hasPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || runCatching {
            context.getSystemService(PowerManager::class.java)
                ?.isIgnoringBatteryOptimizations(context.packageName) == true
        }.getOrDefault(false)

    /** Main-thread Android callback; deliberately does not take the suspended caller's mutex. */
    internal fun onServiceStart(candidate: BackgroundRunningService) {
        val attempt = starting
        if (attempt != null && attempt.candidate == null) attempt.candidate = candidate
        if (!enabled || blockedByFailure || requests.count == 0 || !hasPermission()) {
            val cause = IllegalStateException("后台运行条件已失效，请检查电池优化权限后重新开启")
            if (attempt?.candidate === candidate) {
                attempt.acknowledgement.complete(Result.failure(cause))
            }
            candidate.stopProtection()
            if (enabled && !hasPermission()) onServiceFailure(candidate, cause)
            return
        }
        val result = runCatching { candidate.startProtection() }
        if (result.isSuccess) service = candidate
        if (attempt?.candidate === candidate) attempt.acknowledgement.complete(result)
        if (result.isFailure) {
            onServiceFailure(candidate, result.exceptionOrNull()!!)
        }
    }

    internal fun onServiceFailure(candidate: BackgroundRunningService, cause: Throwable) {
        val attempt = starting
        val belongsToCurrentStart = attempt?.candidate === candidate
        if (service !== candidate && !belongsToCurrentStart) {
            candidate.stopProtection()
            return
        }
        if (service === candidate) service = null
        enabled = false
        blockedByFailure = true
        mutableError.value = cause.message ?: "后台运行服务已停止，请回到应用后重新开启"
        if (belongsToCurrentStart) attempt?.acknowledgement?.complete(Result.failure(cause))
        candidate.stopProtection()
        scope.launch(Dispatchers.Main.immediate) {
            mutex.withLock {
                // Do not overwrite an explicit, later successful re-enable.
                if (blockedByFailure) runCatching { prefs.setBackgroundRunning(false) }
            }
        }
    }

    internal fun onServiceDestroyed(candidate: BackgroundRunningService) {
        if (service === candidate) {
            onServiceFailure(candidate, IllegalStateException("后台运行服务被系统停止，请回到应用后重新开启"))
        }
    }

    private companion object {
        const val START_TIMEOUT_MS = 4_000L
        const val PERMISSION_ERROR = "请先允许应用不受电池优化限制，再开启后台运行"
    }
}
