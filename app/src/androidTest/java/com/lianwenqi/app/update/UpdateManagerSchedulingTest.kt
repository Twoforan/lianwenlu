package com.lianwenqi.app.update

import android.content.ComponentName
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Uses a delayed sentinel Work: verifies real persistence/KEEP without network or installers. */
@RunWith(AndroidJUnit4::class)
class UpdateManagerSchedulingTest {
    private lateinit var context: Context
    private lateinit var workManager: WorkManager
    private lateinit var manager: UpdateManager

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        workManager = WorkManager.getInstance(context)
        manager = UpdateManager.get(context)
        runBlocking { manager.cancelDownload().join(); manager.awaitCancellation() }
        workManager.pruneWork().result.get(10, TimeUnit.SECONDS)
    }

    @After fun tearDown() {
        runBlocking { manager.cancelDownload().join(); manager.awaitCancellation() }
        workManager.pruneWork().result.get(10, TimeUnit.SECONDS)
    }

    @Test fun singletonUsesApplicationContext() {
        assertSame(manager, UpdateManager.get(context))
    }

    @Test fun repeatedAndConcurrentStartsKeepTheExistingPersistentTask() = runBlocking {
        val sentinel = OneTimeWorkRequestBuilder<UpdateDownloadWorker>()
            .setInitialDelay(1, TimeUnit.DAYS)
            .addTag(UpdateManager.VERSION_TAG_PREFIX + "999.0")
            .build()
        workManager.enqueueUniqueWork(UpdateManager.UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, sentinel)
            .result.get(10, TimeUnit.SECONDS)
        coroutineScope {
            (1..8).map { version ->
                async { manager.start(info("999.$version")) }
            }.awaitAll()
        }
        val active = workManager.getWorkInfosForUniqueWork(UpdateManager.UNIQUE_WORK_NAME)
            .get(10, TimeUnit.SECONDS).filter { !it.state.isFinished }
        assertEquals(1, active.size)
        assertEquals(sentinel.id, active.single().id)
        val state = withTimeout(5_000) {
            manager.state.first { it.phase == UpdateDownloadPhase.QUEUED && it.versionName == "999.0" }
        }
        assertTrue(state.isActive)
    }

    @Test fun downloadRequestPersistsOnlyBoundedDownloadMetadataAndRequiresNetwork() {
        val info = info("999.2").copy(releaseNotes = "notes".repeat(10_000), apkName = "../../unsafe.apk")
        val request = UpdateManager.downloadRequest(info)
        assertEquals(NetworkType.CONNECTED, request.workSpec.constraints.requiredNetworkType)
        assertEquals(info.versionName, request.workSpec.input.getString(UpdateManager.KEY_VERSION))
        assertEquals(info.apkUrl, request.workSpec.input.getString(UpdateManager.KEY_URL))
        assertFalse(request.workSpec.input.getString(UpdateManager.KEY_APK_NAME)!!.contains('/'))
        assertFalse(request.workSpec.input.keyValueMap.values.contains(info.releaseNotes))
        assertTrue(request.tags.contains(UpdateManager.REQUEST_TAG_PREFIX + UpdateDownloadFiles.requestKey(info)))
    }

    @Test fun staleNotificationCannotInstallAnotherTask() = runBlocking {
        assertFalse(manager.notificationUpdateIsReady(UUID.randomUUID().toString()))
        assertFalse(manager.installFromNotification("not-a-work-id"))
    }

    @Test fun notificationInstallBridgeIsNotExported() {
        val info = context.packageManager.getActivityInfo(ComponentName(context, UpdateInstallActivity::class.java), 0)
        assertFalse(info.exported)
    }

    @Test fun explicitCloseCancelsQueuedWorkAndResetsObservedState() = runBlocking {
        val sentinel = enqueueSentinel("999.cancel")
        manager.start(info("999.cancel"))
        assertTrue(manager.state.value.isActive)
        manager.cancelDownload().join()
        manager.awaitCancellation()
        assertEquals(androidx.work.WorkInfo.State.CANCELLED,
            workManager.getWorkInfoById(sentinel).get(10, TimeUnit.SECONDS).state)
        assertEquals(UpdateDownloadPhase.IDLE, manager.state.value.phase)
        assertFalse(workManager.getWorkInfosForUniqueWork(UpdateManager.UNIQUE_WORK_NAME)
            .get(10, TimeUnit.SECONDS).any { !it.state.isFinished })
    }

    @Test fun closeInvalidatesConcurrentStartsAndNextSessionCanUseAFreshTask() = runBlocking {
        val old = enqueueSentinel("999.old")
        coroutineScope {
            // UNDISPATCHED enters start before close, fixing the generation captured by every call.
            val starts = (1..12).map { index ->
                async(start = CoroutineStart.UNDISPATCHED) {
                    runCatching { manager.start(info("999.$index")) }
                }
            }
            val closes = (1..4).map { manager.cancelDownload() }
            closes.forEach { it.join() }
            starts.awaitAll()
            manager.awaitCancellation()
        }
        assertEquals(androidx.work.WorkInfo.State.CANCELLED,
            workManager.getWorkInfoById(old).get(10, TimeUnit.SECONDS).state)
        assertFalse(workManager.getWorkInfosForUniqueWork(UpdateManager.UNIQUE_WORK_NAME)
            .get(10, TimeUnit.SECONDS).any { !it.state.isFinished })
        assertEquals(UpdateDownloadPhase.IDLE, manager.state.value.phase)
        val fresh = enqueueSentinel("999.fresh")
        manager.start(info("999.fresh"))
        val active = workManager.getWorkInfosForUniqueWork(UpdateManager.UNIQUE_WORK_NAME)
            .get(10, TimeUnit.SECONDS).filter { !it.state.isFinished }
        assertEquals(fresh, active.single().id)
        assertEquals("999.fresh", manager.state.value.versionName)
    }

    private fun enqueueSentinel(version: String): UUID {
        val request = OneTimeWorkRequestBuilder<UpdateDownloadWorker>()
            .setInitialDelay(1, TimeUnit.DAYS)
            .addTag(UpdateManager.VERSION_TAG_PREFIX + version)
            .build()
        workManager.enqueueUniqueWork(UpdateManager.UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, request)
            .result.get(10, TimeUnit.SECONDS)
        return request.id
    }

    private fun info(version: String) = UpdateInfo(
        versionName = version,
        releaseNotes = "",
        htmlUrl = "https://example.com/releases",
        apkUrl = "https://example.com/update.apk",
        apkName = "update.apk"
    )
}
