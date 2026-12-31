package com.lianwenqi.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lianwenqi.app.AcceptedTermsRule
import com.lianwenqi.app.LianWenQiApplication
import com.lianwenqi.app.MainActivity
import com.lianwenqi.app.data.GroupFilterPage
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import com.lianwenqi.app.update.UpdateCheckResult
import com.lianwenqi.app.update.UpdateDownloadPhase
import com.lianwenqi.app.update.UpdateDownloadWorker
import com.lianwenqi.app.update.UpdateInfo
import com.lianwenqi.app.update.UpdateManager
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Run explicitly on a backed-up device; seed/verify methods intentionally span separate processes. */
@RunWith(AndroidJUnit4::class)
class OutlineUpdateDeviceFlowTest {
    @get:Rule val terms = AcceptedTermsRule()
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<LianWenQiApplication>()
    private val container get() = app.container
    private val currentVersionCode get() = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(
        app.packageManager.getPackageInfo(app.packageName, 0)
    )
    private val stores = mutableListOf<ViewModelStore>()
    private val ownedBooks = mutableListOf<Long>()

    private fun owner() = object : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore().also { stores += it }
    }
    private inline fun <reified T : ViewModel> model(owner: ViewModelStoreOwner, crossinline create: () -> T): T =
        ViewModelProvider(owner, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = create() as VM
        })[T::class.java]

    @After fun cleanup() = runBlocking {
        withContext(Dispatchers.Main) { stores.forEach { it.clear() } }
        ownedBooks.forEach { container.bookRepository.deleteBook(it) }
    }
    private fun shot(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val file = File(app.getExternalFilesDir(null), "mumu-$name.png")
        instrumentation.uiAutomation.takeScreenshot().let { image ->
            file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            image.recycle()
        }
    }
    private fun waitForText(text: String) {
        compose.waitUntil(15_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun selectAll() {
        compose.onNodeWithTag("outline-footer").performTouchInput { longClick(Offset(32f, height / 2f)) }
        compose.onNodeWithText("全选当前分类").performClick()
    }

    @Test fun realBookDetailBatchMoveAndDeleteReachRoom() {
        val ids = runBlocking {
            val book = container.bookRepository.createBook("MuMu owned batch fixture", "Device test", null, 0,
                "卷%n", "章%n", null).also { ownedBooks += it }
            (listOf("CHARACTER", "CHARACTER", "WORLD").mapIndexed { index, category ->
                container.outlineRepository.insertOutline(OutlineItem(bookId = book, category = category,
                    title = "MuMu outline $index", content = "fixture $index"))
            })
        }
        runBlocking {
            container.prefs.groupFilter(GroupFilterPage.BOOKSHELF, container.appScope).select(null).join()
            container.prefs.setShelfPreviewMode(false)
            container.prefs.setListMode(true)
            container.prefs.setSortMode(com.lianwenqi.app.data.SortMode.TIME.name)
            container.prefs.setSortAsc(false)
        }
        app.getSharedPreferences("update_announcement", Context.MODE_PRIVATE).edit()
            .putLong("last_version_code", currentVersionCode)
            .putLong("acknowledged_version_code", currentVersionCode).commit()
        ActivityScenario.launch(MainActivity::class.java).use {
        waitForText("MuMu owned batch fixture")
        compose.onNodeWithText("MuMu owned batch fixture").performClick()
        waitForText("大纲")
        compose.onNodeWithText("大纲").performClick()
        waitForText("MuMu outline 0")
        compose.onNodeWithText("人设").performClick()
        selectAll()
        compose.onNodeWithText("已选择2条大纲").assertIsDisplayed()
        shot("outline-selection-real-screen")
        compose.onNodeWithText("移动大纲").performClick()
        compose.onAllNodesWithText("世界观").onLast().performClick()
        compose.waitUntil(10_000) { runBlocking { ids.take(2).all { container.outlineRepository.getById(it)?.category == "WORLD" } } }
        compose.onNodeWithText("世界观").performClick()
        selectAll()
        compose.onNodeWithText("删除大纲").performClick()
        compose.onNodeWithText("取消").performClick()
        runBlocking { assertTrue(ids.all { container.outlineRepository.getById(it) != null }) }
        compose.onNodeWithText("删除大纲").performClick()
        compose.onNodeWithText("删除").performClick()
        compose.waitUntil(10_000) { runBlocking { ids.all { container.outlineRepository.getById(it) == null } } }
        }
    }

    @Test fun groupSelectionsSeedForProcessRestart() = runBlocking {
        val fixture = app.getSharedPreferences("mumu_device_fixture", Context.MODE_PRIVATE)
        check(!fixture.contains("shelf")) { "Owned fixture already exists" }
        val a = container.bookRepository.createGroup("MuMu shelf fixture")
        val b = container.bookRepository.createGroup("MuMu memory fixture")
        fixture.edit().putLong("shelf", a).putLong("memory", b).commit()
        val shelf = container.prefs.groupFilter(GroupFilterPage.BOOKSHELF, container.appScope)
        val memory = container.prefs.groupFilter(GroupFilterPage.MEMORY_PROGRESS, container.appScope)
        shelf.select(a).join()
        memory.select(b).join()
        val owner = owner()
        var page by mutableStateOf(false)
        compose.setContent { CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
            LianWenQiTheme { if (page) MemoryProgressScreen({}) else BookshelfScreen({}, { _, _ -> }, {}) }
        } }
        waitForText("MuMu shelf fixture")
        compose.onNodeWithText("MuMu shelf fixture").assertIsDisplayed()
        compose.runOnUiThread { page = true }
        waitForText("MuMu memory fixture")
        shot("memory-group-before-restart")
        assertEquals(a, shelf.selection.value?.groupId)
        assertEquals(b, memory.selection.value?.groupId)
    }

    @Test fun groupSelectionsRestoreAfterProcessRestartAndDeletedGroupsFallback(): Unit = runBlocking {
        val fixture = app.getSharedPreferences("mumu_device_fixture", Context.MODE_PRIVATE)
        val a = fixture.getLong("shelf", 0); val b = fixture.getLong("memory", 0)
        check(a > 0 && b > 0) { "Run seed in a separate instrumentation process first" }
        val shelf = container.prefs.groupFilter(GroupFilterPage.BOOKSHELF, container.appScope)
        val memory = container.prefs.groupFilter(GroupFilterPage.MEMORY_PROGRESS, container.appScope)
        assertEquals(a, withTimeout(10_000) { shelf.selection.filterNotNull().first().groupId })
        assertEquals(b, withTimeout(10_000) { memory.selection.filterNotNull().first().groupId })
        val owner = owner()
        val shelfVm = withContext(Dispatchers.Main) { model(owner) { BookshelfViewModel(container) } }
        val memoryVm = withContext(Dispatchers.Main) { model(owner) { MemoryProgressViewModel(container) } }
        withTimeout(10_000) { shelfVm.groups.first { it.any { g -> g.id == a } }; memoryVm.groups.first { it.any { g -> g.id == b } } }
        assertEquals(a, shelfVm.groupFilter.value)
        assertEquals(b, memoryVm.selectedGroupId.value)
        compose.setContent { CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
            LianWenQiTheme { MemoryProgressScreen({}) }
        } }
        waitForText("MuMu memory fixture")
        shot("memory-group-restored")
        container.bookRepository.deleteGroup(a)
        withTimeout(10_000) { shelfVm.groupFilter.first { it == null } }
        assertEquals(b, memoryVm.selectedGroupId.value)
        container.bookRepository.deleteGroup(b)
        withTimeout(10_000) { memoryVm.selectedGroupId.first { it == null } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("MuMu memory fixture").fetchSemanticsNodes().isEmpty() }
        compose.onAllNodesWithText("全部书籍").onFirst().assertIsDisplayed()
        fixture.edit().clear().commit()
    }

    @Test fun downloadStaysOpenUntilBackgroundExitAndCloseCancels() { exerciseDownload(valid = true) }
    @Test fun invalidEnqueueLeavesDialogOpenWithError() { exerciseDownload(valid = false) }

    private fun exerciseDownload(valid: Boolean) {
        check(app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            "Grant notification permission from the host before this isolated device probe"
        }
        val work = WorkManager.getInstance(app)
        val updates = UpdateManager.get(app)
        check(work.getWorkInfosForUniqueWork(UpdateManager.UNIQUE_WORK_NAME)
            .get(10, TimeUnit.SECONDS).none { !it.state.isFinished })
        work.pruneWork().result.get(10, TimeUnit.SECONDS)
        runBlocking { updates.cancelDownload().join(); updates.awaitCancellation() }
        val info = UpdateInfo("owned-ui-fixture", "Device-only enqueue fixture", "https://example.invalid/",
            if (valid) "https://example.invalid/fixture.apk" else "http://example.invalid/fixture.apk", "fixture.apk")
        val checks = AtomicInteger(0)
        val enqueues = AtomicInteger(0)
        val closed = AtomicInteger(0)
        class ScreenLifecycleOwner : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        val screenLifecycleOwner = runBlocking(Dispatchers.Main) {
            ScreenLifecycleOwner().also { it.lifecycle.currentState = Lifecycle.State.RESUMED }
        }
        val sentinelIds = mutableListOf<java.util.UUID>()
        var screenOwner by mutableStateOf(owner())
        fun makeVm(target: ViewModelStoreOwner): CheckUpdateViewModel = runBlocking(Dispatchers.Main) {
            model(target) {
                CheckUpdateViewModel(
                    container,
                    checkForUpdate = { checks.incrementAndGet(); UpdateCheckResult.Newer(info) },
                    enqueueDownload = { requested ->
                        enqueues.incrementAndGet()
                        if (valid) {
                            withContext(Dispatchers.IO) {
                                val sentinel = OneTimeWorkRequestBuilder<UpdateDownloadWorker>()
                                    .setInitialDelay(1, TimeUnit.DAYS)
                                    .addTag(UpdateManager.VERSION_TAG_PREFIX + info.versionName).build()
                                work.enqueueUniqueWork(UpdateManager.UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, sentinel)
                                    .result.get(10, TimeUnit.SECONDS)
                                sentinelIds += sentinel.id
                            }
                        }
                        updates.start(requested)
                    }
                )
            }
        }
        var vm = makeVm(screenOwner)
        var visible by mutableStateOf(true)
        fun reopen() {
            val next = owner()
            vm = makeVm(next)
            compose.runOnUiThread { screenOwner = next; visible = true }
        }
        try {
            compose.setContent {
                CompositionLocalProvider(LocalViewModelStoreOwner provides screenOwner) {
                    LianWenQiTheme {
                        if (visible) Dialog(
                            onDismissRequest = { error("Platform must not bypass the screen close handler") },
                            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
                                dismissOnBackPress = false, dismissOnClickOutside = false)
                        ) {
                            CompositionLocalProvider(LocalLifecycleOwner provides screenLifecycleOwner) {
                                CheckUpdateScreen { closed.incrementAndGet(); visible = false }
                            }
                        }
                    }
                }
            }
            waitForText("下载并安装")
            compose.onNodeWithText("下载并安装").performClick()
            compose.waitUntil(15_000) { enqueues.get() == 1 && !vm.starting.value }
            if (valid) {
                runBlocking { withTimeout(10_000) { updates.state.first { it.phase == UpdateDownloadPhase.QUEUED } } }
                assertEquals(0, closed.get())
                compose.onNodeWithContentDescription("关闭检查更新").assertIsDisplayed()
                compose.onNodeWithText("后台下载").performClick()
                compose.waitUntil(5_000) { closed.get() == 1 }
                compose.waitForIdle()
                assertTrue(work.getWorkInfoById(sentinelIds.single()).get(10, TimeUnit.SECONDS).state.isFinished.not())
                reopen()
                waitForText("后台下载")
                // Simulate this destination being paused by a permission screen. Closing must
                // cancel immediately, but defer the navigation callback until it is resumed.
                compose.runOnUiThread { screenLifecycleOwner.lifecycle.currentState = Lifecycle.State.STARTED }
                compose.onNodeWithContentDescription("关闭检查更新").performClick()
                compose.waitUntil(5_000) { vm.isClosed }
                assertEquals(1, closed.get())
                runBlocking { updates.awaitCancellation() }
                assertEquals(androidx.work.WorkInfo.State.CANCELLED,
                    work.getWorkInfoById(sentinelIds.single()).get(10, TimeUnit.SECONDS).state)
                compose.runOnUiThread { screenLifecycleOwner.lifecycle.currentState = Lifecycle.State.RESUMED }
                compose.waitUntil(5_000) { closed.get() == 2 }
                compose.waitForIdle()
                assertEquals(UpdateDownloadPhase.IDLE, updates.state.value.phase)
                reopen()
                waitForText("下载并安装")
                compose.waitUntil(5_000) { checks.get() == 2 }
            } else {
                waitForText("安装包下载地址无效，必须使用 HTTPS")
                assertEquals(0, closed.get())
                compose.onNodeWithContentDescription("关闭检查更新").assertIsDisplayed()
                shot("enqueue-failure-dialog")
            }
            compose.onNodeWithContentDescription("关闭检查更新").performClick()
            compose.waitUntil(5_000) { vm.isClosed }
            runBlocking { updates.awaitCancellation() }
            // Simulate a late permission/start callback after this dialog was explicitly closed.
            val before = enqueues.get()
            compose.runOnUiThread { vm.result.value = UpdateCheckResult.Newer(info); vm.download() }
            compose.waitForIdle()
            assertEquals(before, enqueues.get())
            assertFalse(work.getWorkInfosForUniqueWork(UpdateManager.UNIQUE_WORK_NAME)
                .get(10, TimeUnit.SECONDS).any { !it.state.isFinished })
        } finally {
            compose.runOnUiThread {
                vm.close(cancelDownload = true)
                visible = false
                screenLifecycleOwner.lifecycle.currentState = Lifecycle.State.DESTROYED
            }
            runBlocking { updates.cancelDownload().join(); updates.awaitCancellation() }
            work.pruneWork().result.get(10, TimeUnit.SECONDS)
        }
    }

    @Test fun announcementStoreDistinguishesFreshInstallFromLegacyUpgrade() {
        val fixtureName = "mumu_announcement_policy_fixture"
        val isolated = object : android.content.ContextWrapper(app) {
            override fun getSharedPreferences(name: String, mode: Int) = app.getSharedPreferences(fixtureName, mode)
        }
        try {
            app.deleteSharedPreferences(fixtureName)
            var store = com.lianwenqi.app.update.UpdateAnnouncementStore(isolated)
            assertFalse(store.shouldShowForLaunch(107, 10_000, 10_000))
            store = com.lianwenqi.app.update.UpdateAnnouncementStore(isolated)
            assertFalse(store.shouldShowForLaunch(107, 10_000, 10_000))
            assertTrue(store.shouldShowForLaunch(108, 10_000, 20_000))
            assertFalse(store.shouldShowForLaunch(108, 10_000, 20_000))
            app.deleteSharedPreferences(fixtureName)
            store = com.lianwenqi.app.update.UpdateAnnouncementStore(isolated)
            assertTrue(store.shouldShowForLaunch(107, 10_000, 20_000))
            assertFalse(store.shouldShowForLaunch(107, 10_000, 20_000))
        } finally { app.deleteSharedPreferences(fixtureName) }
    }

    @Test fun upgradedMainActivityShowsAnnouncementOnceAcrossRecreation() {
        val prefs = app.getSharedPreferences("update_announcement", Context.MODE_PRIVATE)
        val old = prefs.all.toMap()
        try {
            prefs.edit().clear().putLong("last_version_code", currentVersionCode - 1L).commit()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                waitForText("更新公告")
                compose.onNodeWithText("更新公告").assertIsDisplayed()
                shot("upgrade-announcement-real-activity")
                scenario.recreate()
                compose.onNodeWithText("更新公告").assertIsDisplayed()
                compose.onNodeWithText("我知道了").performClick()
                scenario.recreate()
                compose.onNodeWithText("更新公告").assertDoesNotExist()
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitForIdle()
                compose.onNodeWithText("更新公告").assertDoesNotExist()
            }
        } finally {
            prefs.edit().clear().apply { old.forEach { (key, value) -> if (value is Long) putLong(key, value) } }.commit()
        }
    }
}
