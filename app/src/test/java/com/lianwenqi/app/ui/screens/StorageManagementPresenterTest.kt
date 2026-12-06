package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.data.storage.StorageCategory
import com.lianwenqi.app.data.storage.StorageCategoryUsage
import com.lianwenqi.app.data.storage.StorageCleanupResult
import com.lianwenqi.app.data.storage.StorageSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StorageManagementPresenterTest {
    @Test
    fun firstEntryOnlyScansAndPreviewsAndNeverExecutes() = runTest {
        val operations = FakeOperations()
        val presenter = StorageManagementPresenter(operations, this)
        advanceUntilIdle()
        assertEquals(1, operations.scans)
        assertEquals(StorageAction.entries.filter { it != StorageAction.REBUILD }, operations.previewed)
        assertTrue(operations.executed.isEmpty())
        assertFalse(presenter.state.value.busy)
    }

    @Test
    fun cancelDoesNothingAndConfirmBusyGuardsRepeatedTapsThenRefreshes() = runTest {
        val operations = FakeOperations()
        val presenter = StorageManagementPresenter(operations, this)
        advanceUntilIdle()
        presenter.request(StorageAction.TEMPORARY)
        assertEquals(1024L, presenter.state.value.confirmation?.preview?.candidateBytes)
        presenter.dismissConfirmation()
        presenter.confirm()
        assertTrue(operations.executed.isEmpty())

        operations.executionGate = CompletableDeferred()
        presenter.request(StorageAction.TEMPORARY)
        presenter.confirm()
        presenter.confirm()
        presenter.request(StorageAction.MODELS)
        presenter.refresh()
        assertTrue(presenter.state.value.busy)
        runCurrent()
        assertEquals(listOf(StorageAction.TEMPORARY), operations.executed)
        assertEquals(1, operations.scans)
        operations.executionGate?.complete(cleanup(preview = false, freed = 512))
        advanceUntilIdle()
        assertEquals(2, operations.scans)
        assertFalse(presenter.state.value.busy)
        assertTrue(storageOutcomeText(requireNotNull(presenter.state.value.outcome)).contains("512 B"))
    }

    @Test
    fun leavingPageCancelsRebuildAndReentryOnlyScansWithoutRepeatingIt() = runTest {
        val operations = FakeOperations().apply { executionGate = CompletableDeferred() }
        val pageScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val presenter = StorageManagementPresenter(operations, pageScope)
        advanceUntilIdle()
        presenter.request(StorageAction.REBUILD)
        presenter.confirm()
        presenter.confirm()
        runCurrent()
        assertEquals(listOf(StorageAction.REBUILD), operations.executed)
        pageScope.cancel()
        runCurrent()
        assertEquals(1, operations.scans)
        StorageManagementPresenter(operations, this)
        advanceUntilIdle()
        assertEquals(2, operations.scans)
        assertEquals(listOf(StorageAction.REBUILD), operations.executed)
    }

    @Test
    fun scanFailureRetainsKnownDataAndDisablesCleanupInsteadOfReportingZero() = runTest {
        val operations = FakeOperations()
        val presenter = StorageManagementPresenter(operations, this)
        advanceUntilIdle()
        operations.failScan = true
        presenter.refresh()
        advanceUntilIdle()
        assertEquals(8192L, presenter.state.value.snapshot?.totalPhysicalBytes)
        assertTrue(presenter.state.value.warning.orEmpty().contains("上次结果"))
        assertFalse(presenter.state.value.canRequest(StorageAction.TEMPORARY))
        assertEquals("暂不可用", formatStorageBytes(null))
    }

    @Test
    fun partialScanRetainsKnownValuesAndShowsWarning() = runTest {
        val operations = FakeOperations()
        val presenter = StorageManagementPresenter(operations, this)
        advanceUntilIdle()
        operations.snapshot = snapshot().copy(totalPhysicalBytes = null, databasePhysicalBytes = null,
            categories = listOf(StorageCategoryUsage(StorageCategory.CREATION_DATA, null, null)), warnings = listOf("部分占用无法读取"))
        presenter.refresh()
        advanceUntilIdle()
        val state = presenter.state.value
        assertEquals(8192L, state.snapshot?.totalPhysicalBytes)
        assertEquals(4096L, state.snapshot?.databasePhysicalBytes)
        assertEquals(2048L, state.snapshot?.categories?.single()?.logicalBytes)
        assertTrue(state.warning.orEmpty().contains("未能更新"))
        // Physical total never adds the database's logical classification estimate.
        assertEquals(8192L, state.snapshot?.totalPhysicalBytes)
    }

    @Test
    fun emptyUnknownAndFailedPreviewsCannotBeConfirmed() = runTest {
        val operations = FakeOperations()
        operations.previews[StorageAction.TEMPORARY] = cleanup(count = 0, bytes = 0)
        operations.previews[StorageAction.ATTACHMENTS] = cleanup(count = 1, bytes = 0)
        operations.previews[StorageAction.MODELS] = cleanup(failed = 1)
        operations.failPreview = StorageAction.INDEX
        val presenter = StorageManagementPresenter(operations, this)
        advanceUntilIdle()
        StorageAction.entries.filter { it != StorageAction.REBUILD }.forEach {
            assertFalse(presenter.state.value.canRequest(it))
            presenter.request(it)
            assertNull(presenter.state.value.confirmation)
        }
        assertTrue(presenter.state.value.previewWarnings.any { it.contains("暂时无法预估") })
    }

    @Test
    fun indexRebuildRequiresSecondConfirmationAndWorksWithNoIndex() = runTest {
        val operations = FakeOperations()
        operations.previews[StorageAction.INDEX] = cleanup(count = 0, bytes = 0)
        val presenter = StorageManagementPresenter(operations, this)
        advanceUntilIdle()
        assertFalse(presenter.state.value.canRequest(StorageAction.INDEX))
        assertTrue(presenter.state.value.canRequest(StorageAction.REBUILD))
        presenter.request(StorageAction.REBUILD)
        presenter.confirm()
        assertTrue(presenter.state.value.confirmation?.finalRebuildConfirmation == true)
        assertTrue(operations.executed.isEmpty())
        presenter.confirm()
        advanceUntilIdle()
        assertEquals(listOf(StorageAction.REBUILD), operations.executed)
        assertEquals(2, operations.scans)
    }

    @Test
    fun zeroManuscriptDisablesRebuildButUnknownManuscriptDoesNotPretendToBeEmpty() {
        assertFalse(StorageManagementState(snapshot = snapshot(creationBytes = 0)).canRequest(StorageAction.REBUILD))
        assertTrue(StorageManagementState(snapshot = snapshot(creationBytes = null)).canRequest(StorageAction.REBUILD))
    }

    @Test
    fun indexResultNeverPresentsLogicalDeletionAsFreedDiskSpace() {
        val text = storageOutcomeText(StorageOperationOutcome(StorageAction.INDEX, cleanup(preview = false, freed = 4096)))
        assertTrue(text.contains("不会立即缩小"))
        assertFalse(text.contains("实际释放"))
        assertFalse(text.contains("4.0 KB"))
    }

    @Test
    fun failedMutationStillRefreshesAndDoesNotClaimAllDataWasPreserved() = runTest {
        val operations = FakeOperations().apply { failExecution = true }
        val presenter = StorageManagementPresenter(operations, this)
        advanceUntilIdle()
        presenter.request(StorageAction.ATTACHMENTS)
        presenter.confirm()
        advanceUntilIdle()
        assertEquals(2, operations.scans)
        assertNull(presenter.state.value.outcome)
        assertTrue(presenter.state.value.warning.orEmpty().contains("部分项目"))
        assertFalse(presenter.state.value.busy)
    }

    private class FakeOperations : StorageManagementOperations {
        var scans = 0
        var snapshot = snapshot()
        var failScan = false
        var failPreview: StorageAction? = null
        var failExecution = false
        var executionGate: CompletableDeferred<StorageCleanupResult>? = null
        val previewed = mutableListOf<StorageAction>()
        val executed = mutableListOf<StorageAction>()
        val previews = mutableMapOf<StorageAction, StorageCleanupResult>()

        override suspend fun scan(): StorageSnapshot {
            scans++
            check(!failScan)
            return snapshot
        }

        override suspend fun preview(action: StorageAction): StorageCleanupResult {
            previewed += action
            check(action != failPreview)
            return previews[action] ?: cleanup()
        }

        override suspend fun execute(action: StorageAction, onProgress: (String) -> Unit): StorageCleanupResult {
            executed += action
            check(!failExecution)
            onProgress("正在处理…")
            return executionGate?.await() ?: cleanup(preview = false)
        }
    }

    companion object {
        private fun snapshot(creationBytes: Long? = 2048L) = StorageSnapshot(
            scannedAtMillis = 1L, totalPhysicalBytes = 8192L, databasePhysicalBytes = 4096L,
            categories = listOf(StorageCategoryUsage(StorageCategory.CREATION_DATA, 0L, creationBytes)), warnings = emptyList()
        )

        private fun cleanup(preview: Boolean = true, count: Int = 1, bytes: Long = 1024,
                            freed: Long = 512, failed: Int = 0) = StorageCleanupResult(
            isPreview = preview, candidateCount = count, candidateBytes = bytes,
            deletedCount = if (preview) 0 else count, freedBytes = if (preview) 0 else freed,
            failedCount = failed, warnings = emptyList()
        )
    }
}
