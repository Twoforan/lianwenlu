package com.lianwenqi.app.ui.screens

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.lianwenqi.app.data.GroupFilterPage
import com.lianwenqi.app.data.GroupFilterPreference
import com.lianwenqi.app.data.GroupFilterSelection
import com.lianwenqi.app.data.entity.BookGroup
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 使用真实 DataStore 文件验证跨实例持久化；可控源流覆盖偏好、Room 加载和慢写入的竞态。 */
@OptIn(ExperimentalCoroutinesApi::class)
class GroupFilterPersistenceTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun allUngroupedAndConcreteSelectionsSurviveClosingAndReopeningDataStore() = runTest {
        val file = File(temporaryFolder.root, "round-trip.preferences_pb")
        for (id in listOf(42L, -1L, null)) {
            withStore(file) { store ->
                val preference = GroupFilterPreference(store, GroupFilterPage.BOOKSHELF.key, backgroundScope)
                preference.loaded()
                preference.select(id).join()
            }
            withStore(file) { store ->
                val restored = GroupFilterPreference(store, GroupFilterPage.BOOKSHELF.key, backgroundScope)
                assertEquals(id, restored.loaded().groupId)
                assertEquals(id, store.data.first()[GroupFilterPage.BOOKSHELF.key])
            }
        }
    }

    @Test
    fun bookshelfAndMemoryProgressUseIndependentKeysAfterReopening() = runTest {
        val file = File(temporaryFolder.root, "independent-pages.preferences_pb")
        withStore(file) { store ->
            val shelf = GroupFilterPreference(store, GroupFilterPage.BOOKSHELF.key, backgroundScope)
            val memory = GroupFilterPreference(store, GroupFilterPage.MEMORY_PROGRESS.key, backgroundScope)
            shelf.select(42L).join()
            memory.select(-1L).join()
            // 修改、清除其中一页不能影响另一页。
            shelf.select(null).join()
            assertEquals(-1L, memory.loaded().groupId)
        }
        withStore(file) { store ->
            val shelf = GroupFilterPreference(store, GroupFilterPage.BOOKSHELF.key, backgroundScope)
            val memory = GroupFilterPreference(store, GroupFilterPage.MEMORY_PROGRESS.key, backgroundScope)
            assertNull(shelf.loaded().groupId)
            assertEquals(-1L, memory.loaded().groupId)
        }
    }

    @Test
    fun rapidSwitchesAndPageRecreationKeepLatestSelectionWhileOldWriteIsBlocked() = runTest {
        val file = File(temporaryFolder.root, "rapid-switches.preferences_pb")
        withStore(file) { store ->
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            var firstWrite = true
            val slowStore = object : DataStore<Preferences> by store {
                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                    if (firstWrite) {
                        firstWrite = false
                        started.complete(Unit)
                        release.await()
                    }
                    return store.updateData(transform)
                }
            }
            val preference = GroupFilterPreference(slowStore, GroupFilterPage.BOOKSHELF.key, backgroundScope)
            preference.loaded()
            val pageScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
            try {
                val page = PersistentGroupFilter(pageScope, preference, flowOf(groups(10L, 20L)))
                val oldWrite = preference.select(10L)
                started.await()
                val intermediate = preference.select(null)
                val latestWrite = page.select(20L)
                pageScope.cancel()

                // 同一应用级偏好实例保留最新待写入值，重建页面不能先恢复旧磁盘值。
                val recreated = PersistentGroupFilter(backgroundScope, preference, flowOf(groups(10L, 20L)))
                assertEquals(20L, recreated.selectedGroupId.value)
                release.complete(Unit)
                joinAll(oldWrite, intermediate, latestWrite)
                store.data.first { it[GroupFilterPage.BOOKSHELF.key] == 20L }
                assertEquals(20L, recreated.selectedGroupId.first { it == 20L })
            } finally {
                release.complete(Unit)
                pageScope.cancel()
            }
        }
        withStore(file) { store ->
            val restored = GroupFilterPreference(store, GroupFilterPage.BOOKSHELF.key, backgroundScope)
            assertEquals(20L, restored.loaded().groupId)
        }
    }

    @Test
    fun initialDisplayEmptyListDoesNotClearSavedGroupBeforeRoomEmits() = runTest {
        withStore(File(temporaryFolder.root, "groups-loading.preferences_pb")) { store ->
            store.edit { it[GroupFilterPage.BOOKSHELF.key] = 42L }
            val preference = GroupFilterPreference(store, GroupFilterPage.BOOKSHELF.key, backgroundScope)
            assertEquals(42L, preference.loaded().groupId)
            val source = MutableSharedFlow<List<BookGroup>>(replay = 1)
            val filter = PersistentGroupFilter(backgroundScope, preference, source)
            runCurrent()
            assertTrue(filter.groups.value.isEmpty())
            assertEquals(42L, filter.selectedGroupId.value)
            assertEquals(42L, store.data.first()[GroupFilterPage.BOOKSHELF.key])

            source.emit(groups(42L))
            runCurrent()
            assertEquals(42L, filter.selectedGroupId.value)
            assertEquals(listOf(42L), filter.groups.value.map { it.id })
        }
    }

    @Test
    fun groupsArrivingBeforePreferencesDoNotResetDelayedSavedSelection() = runTest {
        withStore(File(temporaryFolder.root, "preferences-loading.preferences_pb")) { store ->
            store.edit { it[GroupFilterPage.BOOKSHELF.key] = 42L }
            val allowRead = CompletableDeferred<Unit>()
            val delayedStore = object : DataStore<Preferences> by store {
                override val data: Flow<Preferences> = flow {
                    allowRead.await()
                    emitAll(store.data)
                }
            }
            val preference = GroupFilterPreference(delayedStore, GroupFilterPage.BOOKSHELF.key, backgroundScope)
            val filter = PersistentGroupFilter(backgroundScope, preference, flowOf(groups(42L)))
            runCurrent()
            assertNull(preference.selection.value)
            assertEquals(listOf(42L), filter.groups.value.map { it.id })
            allowRead.complete(Unit)
            assertEquals(42L, filter.selectedGroupId.first { it == 42L })
            assertEquals(42L, store.data.first()[GroupFilterPage.BOOKSHELF.key])
        }
    }

    @Test
    fun choosingBeforeInitialReadWinsOverOldStoredValue() = runTest {
        withStore(File(temporaryFolder.root, "choose-before-read.preferences_pb")) { store ->
            store.edit { it[GroupFilterPage.BOOKSHELF.key] = 42L }
            val allowRead = CompletableDeferred<Unit>()
            val readStarted = CompletableDeferred<Unit>()
            val delayedStore = object : DataStore<Preferences> by store {
                override val data: Flow<Preferences> = flow {
                    val oldSnapshot = store.data.first()
                    readStarted.complete(Unit)
                    allowRead.await()
                    emit(oldSnapshot)
                }
            }
            val preference = GroupFilterPreference(delayedStore, GroupFilterPage.BOOKSHELF.key, backgroundScope)
            readStarted.await()
            preference.select(11L).join()
            allowRead.complete(Unit)
            runCurrent()
            assertEquals(11L, preference.loaded().groupId)
            assertEquals(11L, store.data.first()[GroupFilterPage.BOOKSHELF.key])
        }
    }

    @Test
    fun deletingSelectedLastGroupFallsBackToAllAndPersistsTheFallback() = runTest {
        val file = File(temporaryFolder.root, "deleted-group.preferences_pb")
        withStore(file) { store ->
            val preference = GroupFilterPreference(store, GroupFilterPage.BOOKSHELF.key, backgroundScope)
            preference.select(42L).join()
            val source = MutableSharedFlow<List<BookGroup>>(replay = 1)
            source.emit(groups(42L, 11L))
            val filter = PersistentGroupFilter(backgroundScope, preference, source)
            runCurrent()

            // 删除其他分组不改变当前筛选。
            source.emit(groups(42L))
            runCurrent()
            assertEquals(42L, filter.selectedGroupId.value)
            assertEquals(42L, store.data.first()[GroupFilterPage.BOOKSHELF.key])

            // 这里是 Room 实际返回的空列表，与尚未加载时的显示占位不同。
            source.emit(emptyList())
            store.data.first { it[GroupFilterPage.BOOKSHELF.key] == null }
            assertNull(filter.selectedGroupId.first { it == null })
        }
        withStore(file) { store ->
            val restored = GroupFilterPreference(store, GroupFilterPage.BOOKSHELF.key, backgroundScope)
            assertNull(restored.loaded().groupId)
        }
    }

    @Test
    fun alreadyDeletedSavedGroupFallsBackOnFirstActualRoomResult() = runTest {
        withStore(File(temporaryFolder.root, "deleted-before-open.preferences_pb")) { store ->
            store.edit { it[GroupFilterPage.MEMORY_PROGRESS.key] = 42L }
            val preference = GroupFilterPreference(store, GroupFilterPage.MEMORY_PROGRESS.key, backgroundScope)
            val filter = PersistentGroupFilter(backgroundScope, preference, flowOf(groups(11L)))
            store.data.first { it[GroupFilterPage.MEMORY_PROGRESS.key] == null }
            assertNull(preference.loaded().groupId)
            assertNull(filter.selectedGroupId.first { it == null })
        }
    }

    @Test
    fun allAndUngroupedRemainValidWithNoGroupsAndStaleDeletionCannotClearNewChoice() = runTest {
        withStore(File(temporaryFolder.root, "special-selections.preferences_pb")) { store ->
            val preference = GroupFilterPreference(store, GroupFilterPage.MEMORY_PROGRESS.key, backgroundScope)
            preference.select(-1L).join()
            val filter = PersistentGroupFilter(backgroundScope, preference, flowOf(emptyList()))
            runCurrent()
            assertEquals(-1L, filter.selectedGroupId.value)
            assertEquals(-1L, store.data.first()[GroupFilterPage.MEMORY_PROGRESS.key])
            preference.select(null).join()
            runCurrent()
            assertNull(filter.selectedGroupId.value)
            assertNull(store.data.first()[GroupFilterPage.MEMORY_PROGRESS.key])
        }
        withStore(File(temporaryFolder.root, "stale-deletion.preferences_pb")) { store ->
            val preference = GroupFilterPreference(store, GroupFilterPage.BOOKSHELF.key, backgroundScope)
            preference.select(42L).join()
            val stale = preference.loaded()
            preference.select(11L).join()
            preference.clearDeletedSelection(stale)
            runCurrent()
            assertEquals(11L, preference.loaded().groupId)
            assertEquals(11L, store.data.first()[GroupFilterPage.BOOKSHELF.key])
        }
    }

    private fun groups(vararg ids: Long): List<BookGroup> = ids.map { BookGroup(id = it, name = "Group $it") }

    private suspend fun GroupFilterPreference.loaded(): GroupFilterSelection = selection.filterNotNull().first()

    private suspend fun <T> withStore(file: File, block: suspend (DataStore<Preferences>) -> T): T {
        val job = SupervisorJob()
        val store = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + job),
            produceFile = { file }
        )
        return try {
            block(store)
        } finally {
            job.cancelAndJoin()
        }
    }
}
