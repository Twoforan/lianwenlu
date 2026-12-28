package com.lianwenqi.desktop

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ExecutionException
import javax.swing.SwingWorker

internal enum class UpdatePhase { IDLE, CHECKING, CURRENT, AVAILABLE, DOWNLOADING, READY, VERIFYING, FAILED }

internal data class UpdateState(
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val release: WindowsRelease? = null,
    val asset: WindowsAsset? = null,
    val file: Path? = null,
    val percent: Int = 0,
    val message: String = ""
)

/** One session per main window. Only the worker touches the network and reads package bytes. */
internal class DesktopUpdateSession(
    private val settings: DesktopUpdateSettings,
    val portable: Boolean = DesktopUpdates.isPortable(),
    private val fetch: () -> WindowsRelease = { DesktopUpdates.fetch() },
    private val download: (WindowsAsset, Path, (Long, Long) -> Unit) -> Path = DesktopUpdateDownload::download,
    private val verify: (WindowsAsset, Path) -> Unit = DesktopUpdateDownload::verify,
    private val openVerified: (WindowsAsset, Path) -> Unit,
    private val changed: (UpdateState, Boolean) -> Unit
) {
    var state = UpdateState()
        private set
    private var active: SwingWorker<*, *>? = null
    private var started = false
    private var notifyOnResult = false

    fun start() {
        if (started) return
        started = true
        if (settings.read().automaticCheck) check(automatic = true)
    }

    fun check(automatic: Boolean = false) {
        if (active != null) return
        started = true
        val previous = state
        notifyOnResult = automatic
        update(UpdateState(UpdatePhase.CHECKING))
        work({ fetch() }) { result ->
            val release = result.getOrNull()
            if (release == null) {
                val cached = previous.release
                val hint = if (cached == null) "无法获取 Windows 版本，请检查网络或稍后重试。"
                    else "刷新失败，以下是上次检查的结果。"
                update(previous.copy(phase = if (previous.file == null) UpdatePhase.FAILED else UpdatePhase.READY,
                    message = hint))
            } else if (!DesktopUpdates.newer(release.version)) {
                update(UpdateState(UpdatePhase.CURRENT))
            } else {
                val match = release.preferred(portable)
                val selected = match ?: release.downloadable.firstOrNull()
                val prefs = settings.read()
                val auto = automatic && prefs.automaticCheck && prefs.automaticDownload && match != null
                val next = UpdateState(UpdatePhase.AVAILABLE, release, selected)
                update(next, notifyOnResult)
                if (match != null && (auto || Files.isRegularFile(settings.downloads.resolve(match.name)))) {
                    // A cached package must pass fresh release metadata. Never re-download silently on a cache miss.
                    if (auto) download(match) else verifyCached(match)
                }
            }
        }
    }

    private fun verifyCached(asset: WindowsAsset) {
        val available = state
        val file = settings.downloads.resolve(asset.name)
        update(available.copy(phase = UpdatePhase.VERIFYING))
        work({ verify(asset, file) }) { result ->
            if (result.isSuccess) update(available.copy(phase = UpdatePhase.READY, file = file))
            else update(available.copy(message = "本地更新包校验失败，请重新下载。"))
        }
    }

    fun switchFormat() {
        if (state.phase != UpdatePhase.READY) return
        val release = state.release ?: return
        val other = release.downloadable.firstOrNull { it.portable != state.asset?.portable } ?: return
        update(UpdateState(UpdatePhase.AVAILABLE, release, other))
    }

    fun download(asset: WindowsAsset) {
        if (active != null || asset !in state.release?.downloadable.orEmpty()) return
        val next = UpdateState(UpdatePhase.DOWNLOADING, state.release, asset)
        update(next)
        work({ progress -> download(asset, settings.downloads) { received, total ->
            progress((received * 100 / total).toInt().coerceIn(0, 100))
        } }) { result ->
            result.fold({ file -> update(next.copy(phase = UpdatePhase.READY, file = file), true) }, { error ->
                val message = error.message?.takeIf { it.startsWith("更新包") || it.startsWith("下载") }
                    ?: "下载失败，请检查网络和磁盘空间后重试。"
                update(next.copy(phase = UpdatePhase.FAILED, message = message), true)
            })
        }
    }

    /** Called only after an explicit open/install action, never by a download completion. */
    fun open() {
        val ready = state
        if (ready.phase != UpdatePhase.READY || active != null) return
        val file = ready.file ?: return
        val asset = ready.asset ?: return
        update(ready.copy(phase = UpdatePhase.VERIFYING, message = ""))
        work({ verify(asset, file) }) { result ->
            if (result.isFailure) {
                update(ready.copy(phase = UpdatePhase.FAILED, file = null, message = "更新包已变化或校验失败，请重新下载。"))
            } else {
                update(ready)
                try { openVerified(asset, file) } catch (_: Exception) {
                    update(ready.copy(message = "无法打开更新包，请重试或前往发布页。"))
                }
            }
        }
    }

    fun dismissCheck() { notifyOnResult = false }

    fun cancel() {
        val worker = active ?: return
        active = null
        worker.cancel(true)
        update(if (state.release == null) UpdateState() else state.copy(
            phase = if (state.file == null) UpdatePhase.AVAILABLE else UpdatePhase.READY, percent = 0, message = ""))
    }

    private fun update(value: UpdateState, show: Boolean = false) {
        state = value
        changed(value, show)
    }

    private fun <T> work(block: ((Int) -> Unit) -> T, complete: (Result<T>) -> Unit) {
        val worker = object : SwingWorker<T, Unit>() {
            override fun doInBackground() = block { setProgress(it) }
            override fun done() {
                if (active !== this) return
                active = null
                val result = try { Result.success(get()) }
                    catch (failure: ExecutionException) { Result.failure(failure.cause ?: failure) }
                complete(result)
            }
        }
        worker.addPropertyChangeListener {
            if (active === worker && it.propertyName == "progress") update(state.copy(percent = it.newValue as Int))
        }
        active = worker
        worker.execute()
    }
}
