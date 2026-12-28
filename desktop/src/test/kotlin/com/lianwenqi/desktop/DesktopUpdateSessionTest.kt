package com.lianwenqi.desktop

import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.SwingUtilities
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopUpdateSessionTest {
    @get:Rule val temp = TemporaryFolder()
    private val version = "99.0.0"
    private val exe = asset("exe")
    private val zip = asset("zip")
    private val release = WindowsRelease(version, "更新说明", listOf(zip, exe))
    private val automatic = UpdatePreferences(automaticDownload = true)

    private fun asset(extension: String): WindowsAsset {
        val name = "Lianwenlu-$version-Windows.$extension"
        val url = URI.create("https://github.com/Twoforan/lianwenlu/releases/download/v$version/$name")
        return WindowsAsset(version, name, url, 100L, "a".repeat(64))
    }

    private fun <T> edt(action: () -> T): T {
        val task = FutureTask<T> { action() }
        SwingUtilities.invokeAndWait(task)
        return task.get()
    }

    private inner class Fixture(
        portable: Boolean = false,
        prefs: UpdatePreferences = UpdatePreferences(),
        fetch: () -> WindowsRelease = { release },
        onDownload: (Int, (Long, Long) -> Unit) -> Unit = { _, _ -> }
    ) {
        val settings = DesktopUpdateSettings(temp.newFolder().toPath()).apply { save(prefs) }
        val checks = AtomicInteger()
        val downloads = CopyOnWriteArrayList<WindowsAsset>()
        val verified = CopyOnWriteArrayList<Path>()
        val opened = mutableListOf<Pair<WindowsAsset, Path>>()
        val shown = mutableListOf<UpdatePhase>()
        private val events = LinkedBlockingQueue<UpdateState>()
        private val session = edt {
            DesktopUpdateSession(settings, portable, fetch = {
                checks.incrementAndGet()
                check(!SwingUtilities.isEventDispatchThread())
                fetch()
            }, download = { asset, directory, progress ->
                check(!SwingUtilities.isEventDispatchThread())
                downloads.add(asset)
                onDownload(downloads.size, progress)
                Files.writeString(Files.createDirectories(directory).resolve(asset.name), asset.name)
            }, verify = { asset, file ->
                check(!SwingUtilities.isEventDispatchThread())
                verified.add(file)
                if (Files.readString(file) != asset.name) throw IOException("changed")
            }, openVerified = { asset, file ->
                check(SwingUtilities.isEventDispatchThread())
                opened.add(asset to file)
            }, changed = { state, show ->
                check(SwingUtilities.isEventDispatchThread())
                if (show) shown.add(state.phase)
                events.add(state)
            })
        }

        fun act(action: DesktopUpdateSession.() -> Unit) = edt { session.action() }
        val state get() = edt { session.state }

        fun await(phase: UpdatePhase, percent: Int? = null): UpdateState {
            while (true) {
                val event = events.poll(5, TimeUnit.SECONDS) ?: error("Expected $phase, found $state")
                if (event.phase == phase && (percent == null || event.percent == percent)) {
                    // The callback can be followed by another action (e.g. opening) on the same EDT turn.
                    edt { }
                    return event
                }
            }
        }
    }

    @Test fun disabledStartupAllowsManualCheckWithoutAutomaticDownload() {
        val f = Fixture(prefs = automatic.copy(automaticCheck = false))
        f.act { start() }
        assertEquals(UpdatePhase.IDLE, f.state.phase)
        assertEquals(0, f.checks.get())
        f.act { check() }
        f.await(UpdatePhase.AVAILABLE)
        assertEquals(1, f.checks.get())
        assertEquals(UpdatePhase.AVAILABLE, f.state.phase)
        assertTrue(f.downloads.isEmpty())
        assertTrue(f.shown.isEmpty())
    }

    @Test fun startupChecksOnceAndKeepsCurrentAndOfflineResultsSilent() {
        val current = Fixture(fetch = { WindowsRelease(DesktopUpdates.current, "", emptyList()) })
        current.act { start() }
        current.await(UpdatePhase.CURRENT)
        current.act { start() }
        assertEquals(UpdatePhase.CURRENT, current.state.phase)
        assertEquals(1, current.checks.get())
        assertTrue(current.shown.isEmpty())

        val offline = Fixture(fetch = { throw IOException("offline") })
        offline.act { start() }
        assertTrue(offline.await(UpdatePhase.FAILED).message.isNotBlank())
        assertTrue(offline.shown.isEmpty())
    }

    @Test fun dismissingAnInFlightCheckSuppressesItsPopup() {
        val f = Fixture()
        f.act { start(); dismissCheck() }
        assertEquals(exe, f.await(UpdatePhase.AVAILABLE).asset)
        assertTrue(f.shown.isEmpty())
        assertTrue(f.downloads.isEmpty())
    }

    @Test fun backgroundDownloadMatchesTheRunningEditionAndNeverOpensIt() {
        for (expected in listOf(exe, zip)) {
            val f = Fixture(portable = expected.portable, prefs = automatic)
            f.act { start() }
            assertEquals(f.settings.downloads.resolve(expected.name), f.await(UpdatePhase.READY).file)
            assertEquals(listOf(expected), f.downloads)
            assertTrue(f.shown.contains(UpdatePhase.READY))
            assertTrue(f.opened.isEmpty())
        }
    }

    @Test fun missingOrUnverifiableMatchingPackageDoesNotAutoDownloadAnotherEdition() {
        for (assets in listOf(listOf(zip), listOf(zip, exe.copy(sha256 = null)), emptyList())) {
            val f = Fixture(prefs = automatic, fetch = { release.copy(assets = assets) })
            Files.writeString(Files.createDirectories(f.settings.downloads).resolve(zip.name), zip.name)
            f.act { start() }
            f.await(UpdatePhase.AVAILABLE)
            assertEquals(UpdatePhase.AVAILABLE, f.state.phase)
            assertEquals(listOf(UpdatePhase.AVAILABLE), f.shown)
            assertTrue(f.verified.isEmpty())
            assertTrue(f.downloads.isEmpty())
        }
    }

    @Test fun cachedPackageAllowsChangingFormatAndKeepingTheLastResultWhenRefreshFails() {
        var offline = false
        val f = Fixture(fetch = { if (offline) throw IOException() else release })
        Files.writeString(Files.createDirectories(f.settings.downloads).resolve(exe.name), exe.name)
        f.act { check() }
        f.await(UpdatePhase.READY)
        f.act { switchFormat() }
        assertEquals(zip, f.await(UpdatePhase.AVAILABLE).asset)
        assertNull(f.state.file)
        offline = true
        f.act { check() }
        assertEquals(release, f.await(UpdatePhase.FAILED).release)
        f.act { download(zip) }
        assertEquals(zip, f.await(UpdatePhase.READY).asset)
        assertTrue(f.opened.isEmpty())
    }

    @Test fun cancelledAndFailedDownloadsCanBeRetriedWithoutOpeningAnything() {
        val interrupted = CountDownLatch(1)
        val f = Fixture(onDownload = { attempt, progress ->
            when (attempt) {
                1 -> {
                    progress(25L, 100L)
                    try { CountDownLatch(1).await(10, TimeUnit.SECONDS) }
                    catch (e: InterruptedException) { interrupted.countDown(); throw e }
                }
                2 -> throw IOException("offline")
                else -> Unit
            }
        })
        f.act { check() }
        f.await(UpdatePhase.AVAILABLE)
        f.act { download(exe); download(exe) }
        f.await(UpdatePhase.DOWNLOADING, 25)
        f.act { cancel() }
        assertEquals(0, f.await(UpdatePhase.AVAILABLE).percent)
        assertTrue(interrupted.await(5, TimeUnit.SECONDS))
        f.act { download(exe) }
        assertNull(f.await(UpdatePhase.FAILED).file)
        f.act { download(exe) }
        f.await(UpdatePhase.READY)
        assertEquals(listOf(exe, exe, exe), f.downloads)
        assertTrue(f.opened.isEmpty())
    }

    @Test fun openingRequiresFreshVerificationAndRejectsChangedFilesUntilRedownloaded() {
        val f = Fixture(prefs = automatic)
        f.act { start() }
        val file = requireNotNull(f.await(UpdatePhase.READY).file)
        Files.writeString(file, "changed")
        f.act { open() }
        assertNull(f.await(UpdatePhase.FAILED).file)
        assertEquals(listOf(file), f.verified)
        assertTrue(f.opened.isEmpty())
        f.act { download(exe) }
        f.await(UpdatePhase.READY)
        assertTrue(f.opened.isEmpty())
        f.act { open(); open() }
        f.await(UpdatePhase.READY)
        assertEquals(listOf(file, file), f.verified)
        assertEquals(listOf(exe to file), f.opened)
    }

    @Test fun manualCheckVerifiesCacheAndLeavesBrokenPackageForManualRetry() {
        val f = Fixture(prefs = automatic)
        val file = Files.createDirectories(f.settings.downloads).resolve(exe.name)
        Files.writeString(file, exe.name)
        f.act { check() }
        assertEquals(file, f.await(UpdatePhase.READY).file)
        Files.writeString(file, "changed")
        f.act { check() }
        f.await(UpdatePhase.VERIFYING)
        val available = f.await(UpdatePhase.AVAILABLE)
        assertNull(available.file)
        assertTrue(available.message.isNotBlank())
        assertEquals(listOf(file, file), f.verified)
        assertTrue(f.downloads.isEmpty())
        assertTrue(f.opened.isEmpty())
    }
}
