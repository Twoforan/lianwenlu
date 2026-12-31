package com.lianwenqi.app.background

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.lianwenqi.app.data.Prefs
import com.lianwenqi.app.firstUseAccepted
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
 * An enabled setting owns a continuous, visible service, including between AI requests.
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
    private val mutableRunning = MutableStateFlow(false)
    /** True only after Android has actually promoted the service to the foreground. */
    val running: StateFlow<Boolean> = mutableRunning.asStateFlow()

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

    /** Persist enabled only after checking every system permission and starting the notification. */
    suspend fun setEnabled(enabled: Boolean): Result<Unit> =
        withContext(NonCancellable + Dispatchers.Main.immediate) {
            mutex.withLock {
                try {
                    if (!enabled) {
                        this@BackgroundRunningController.enabled = false
                        stopLocked()
                        prefs.setBackgroundRunning(false)
                    } else {
                        requirePermissions()
                        blockedByFailure = false
                        this@BackgroundRunningController.enabled = true
                        ensureServiceLocked()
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
        scope.launch { restore() }
    }

    /** Boot/package-replaced receiver also uses the same persisted consent and permission gate. */
    suspend fun restore(): Result<Unit> = withContext(NonCancellable + Dispatchers.Main.immediate) {
        // 升级后，旧通知的暂停或取消动作也可能初始化容器，此时不能恢复常驻服务。
        if (!context.firstUseAccepted) return@withContext Result.success(Unit)
        mutex.withLock {
            try {
                reconcileLocked()
                Result.success(Unit)
            } catch (cause: Exception) {
                failLocked(cause)
                Result.failure(cause)
            }
        }
    }

    override suspend fun begin(): Long = withContext(Dispatchers.Main.immediate) {
        mutex.withLock {
            val token = requests.begin()
            try {
                // Reading here also covers a request arriving before initial preference collection.
                reconcileLocked()
                service?.setActiveRequestCount(requests.count)
            } catch (cause: Exception) {
                failLocked(cause)
            }
            token
        }
    }

    override suspend fun end(token: Long) = withContext(Dispatchers.Main.immediate) {
        mutex.withLock {
            requests.end(token)
            // Finishing the last request releases its wake lock, not the user's background session.
            runCatching { service?.setActiveRequestCount(requests.count) }.onFailure { cause ->
                failLocked(cause)
            }
            Unit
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
        requirePermissions()
        enabled = true
        ensureServiceLocked()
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
        mutableRunning.value = false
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

    private fun requirePermissions() {
        val state = BackgroundRunningPermissions.read(context)
        check(state.canRun) { state.missingPermissionMessage ?: "后台运行权限未允许" }
    }

    private fun attachService(candidate: BackgroundRunningService) {
        requirePermissions()
        candidate.startProtection()
        candidate.setActiveRequestCount(requests.count)
        service = candidate
        mutableRunning.value = true
        mutableError.value = null
    }

    /** A pending explicit start must acknowledge without taking its suspended caller's mutex. */
    internal fun onServiceStart(candidate: BackgroundRunningService) {
        val attempt = starting
        if (attempt != null) {
            if (attempt.candidate == null) attempt.candidate = candidate
            val result = runCatching {
                check(enabled && !blockedByFailure) { "后台运行已关闭" }
                attachService(candidate)
            }
            if (attempt.candidate === candidate) attempt.acknowledgement.complete(result)
            if (result.isFailure) onServiceFailure(candidate, result.exceptionOrNull()!!)
            return
        }
        // START_STICKY can recreate the service with a null intent before preference collection.
        // Read persisted consent here; never depend on the new controller's default false value.
        scope.launch(Dispatchers.Main.immediate) {
            mutex.withLock {
                try {
                    if (!prefs.backgroundRunning.first() || blockedByFailure) {
                        candidate.stopProtection()
                    } else {
                        requirePermissions()
                        enabled = true
                        attachService(candidate)
                    }
                } catch (cause: Exception) {
                    candidate.stopProtection()
                    failLocked(cause)
                }
            }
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
        mutableRunning.value = false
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
            service = null
            mutableRunning.value = false
            // Keep explicit user consent for Android's sticky restart; explicit stop/failure clears it.
            mutableError.value = "后台服务已停止，等待系统恢复；也可回到应用重新开启"
        }
    }

    private companion object {
        const val START_TIMEOUT_MS = 4_000L
    }
}
