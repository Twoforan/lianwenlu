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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import com.lianwenqi.app.LianWenQiApplication
import com.lianwenqi.app.MainActivity
import com.lianwenqi.app.data.GroupFilterPage
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import com.lianwenqi.app.update.UpdateCheckResult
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

    @Test fun downloadAndBackgroundCloseOnlyAfterDurableEnqueue() { exerciseDownload(valid = true) }
    @Test fun invalidEnqueueLeavesDialogOpenWithError() { exerciseDownload(valid = false) }

    private fun exerciseDownload(valid: Boolean) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val permission = Manifest.permission.POST_NOTIFICATIONS
        val hadPermission = app.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        check(hadPermission) { "Grant notification permission from the host before this backed-up device probe" }
        val work = WorkManager.getInstance(app)
        // Refuse to touch a real active update on a device.
        check(work.getWorkInfosForUniqueWork(UpdateManager.UNIQUE_WORK_NAME).get(10, TimeUnit.SECONDS).none { !it.state.isFinished })
        val owner = owner()
        val vm = model(owner) { CheckUpdateViewModel(container) }
        val closed = AtomicInteger(0)
        var visible by mutableStateOf(false)
        val info = UpdateInfo("mumu-fixture", "Device-only enqueue fixture", "https://127.0.0.1:9/",
            if (valid) "https://127.0.0.1:9/fixture.apk" else "http://127.0.0.1:9/fixture.apk", "fixture.apk")
        try {
            if (!hadPermission) automation.grantRuntimePermission(app.packageName, permission)
            compose.setContent { CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                LianWenQiTheme { if (visible) CheckUpdateScreen { closed.incrementAndGet(); visible = false } }
            } }
            for ((index, label) in (if (valid) listOf("下载并安装", "后台更新") else listOf("下载并安装")).withIndex()) {
                compose.runOnUiThread { vm.result.value = UpdateCheckResult.Newer(info); vm.checking.value = true; visible = true }
                compose.waitForIdle()
                compose.runOnUiThread { vm.checking.value = false }
                val actualLabel = if (label == "下载并安装" && vm.updates.state.value.phase == com.lianwenqi.app.update.UpdateDownloadPhase.FAILED) "重新下载" else label
                waitForText(actualLabel)
                compose.onNodeWithText(actualLabel).performClick()
                if (valid) {
                    compose.waitUntil(15_000) { closed.get() == index + 1 }
                    compose.onNodeWithContentDescription("关闭检查更新").assertDoesNotExist()
                    val queued = work.getWorkInfosForUniqueWork(UpdateManager.UNIQUE_WORK_NAME).get(10, TimeUnit.SECONDS)
                    assertTrue(queued.any { it.tags.contains(UpdateManager.VERSION_TAG_PREFIX + "mumu-fixture") })
                    compose.waitUntil(20_000) { work.getWorkInfosForUniqueWork(UpdateManager.UNIQUE_WORK_NAME).get(5, TimeUnit.SECONDS).all { it.state.isFinished } }
                } else {
                    waitForText("安装包下载地址无效，必须使用 HTTPS")
                    assertEquals(0, closed.get())
                    compose.onNodeWithContentDescription("关闭检查更新").assertIsDisplayed()
                    shot("enqueue-failure-dialog")
                }
            }
        } finally {
            work.cancelUniqueWork(UpdateManager.UNIQUE_WORK_NAME).result.get(10, TimeUnit.SECONDS)
            if (!hadPermission) automation.revokeRuntimePermission(app.packageName, permission)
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
