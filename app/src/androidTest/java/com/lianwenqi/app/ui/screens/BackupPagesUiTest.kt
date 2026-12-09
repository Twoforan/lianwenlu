package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.LianWenQiApplication
import com.lianwenqi.app.data.*
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import com.lianwenqi.app.data.entity.PromptType
import com.lianwenqi.app.data.entity.StyleProfile
import com.lianwenqi.app.ui.theme.AppTypography
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Real screens in an independent installation, no API/model calls. */
@RunWith(AndroidJUnit4::class)
class BackupPagesUiTest {
    @get:Rule val compose = createComposeRule()
    private val container get() = ApplicationProvider.getApplicationContext<LianWenQiApplication>().container
    private val db get() = container.database
    private val stores = mutableListOf<ViewModelStore>()
    private val ids = mutableListOf<Long>()
    private val groups = mutableListOf<BookGroup>()
    private val styleNames = mutableListOf<String>()
    private var originalNight: Boolean? = null

    private fun owner() = object : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore().also { stores += it }
    }

    @After
    fun clean() {
        compose.runOnIdle { stores.forEach { it.clear() } }
        runBlocking {
            ids.forEach { db.bookDao().deleteById(it) }
            groups.forEach { db.bookGroupDao().delete(it) }
            styleNames.forEach { name -> db.styleProfileDao().findByName(name)?.let { db.styleProfileDao().deleteById(it.id) } }
            db.promptDao().findByTypeAndTitle(PromptType.QUICK, "回归测试提示词")?.let { db.promptDao().deleteById(it.id) }
            originalNight?.let { container.prefs.setNightMode(it) }
        }
    }

    private fun theme(night: Boolean) = runBlocking {
        originalNight = container.prefs.nightMode.first()
        container.prefs.setNightMode(night)
    }

    private fun capture(name: String) {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        compose.waitForIdle()
        File(target.getExternalFilesDir(null), "$name.png").outputStream().use {
            InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun backupFilterSelectionAndRestorationWorkOnRealPage() {
        theme(false)
        val total = runBlocking {
            val groupId = db.bookGroupDao().insert(BookGroup(name = "筛选测试组"))
            groups += BookGroup(id = groupId, name = "筛选测试组")
            ids += db.bookDao().insert(Book(title = "风起长安", groupId = groupId))
            ids += db.bookDao().insert(Book(title = "星河手稿"))
            db.bookDao().getAll().size
        }
        val owner = owner()
        val restore = StateRestorationTester(compose)
        restore.setContent {
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                MaterialTheme(colorScheme = lightColorScheme(), typography = AppTypography) { DataBackupScreen {} }
            }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("已选 4 类数据 · $total/$total 本书", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("保存为 ZIP").assertIsEnabled()
        capture("backup-page-light")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("选择书籍"))
        compose.onNodeWithText("全部分组").performClick()
        compose.onNode(hasText("筛选测试组") and hasAnyAncestor(isPopup())).performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(isPopup()).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("取消当前筛选").performClick()
        val expected = "已选 4 类数据 · ${total - 1}/$total 本书"
        capture("backup-after-filter")
        File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),
            "backup-filter-semantics.txt").writeText(compose.onRoot().printToString())
        compose.onNodeWithText(expected, substring = true).assertIsDisplayed()
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText(expected, substring = true).assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("选择书籍"))
        compose.onNodeWithText("全选当前筛选").assertIsDisplayed()
        capture("backup-books-filter-light")
    }

    @Test
    fun recoveryPreviewsPartialBackupAndOnlyPromptsCanRestoreWithoutBookConflict() {
        theme(true)
        runBlocking { ids += db.bookDao().insert(Book(title = "同名恢复测试")) }
        val owner = owner()
        val vm = ViewModelProvider(owner, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = BackupRestoreViewModel(container) as T
        })[BackupRestoreViewModel::class.java]
        val payload = BackupPayload(sections = listOf(BackupSections.BOOKS, BackupSections.PROMPTS),
            books = listOf(BackupBook("同名恢复测试")),
            prompts = listOf(BackupPrompt("回归测试提示词", "仅恢复提示词")),
            bookContentSections = listOf(BackupBookContentSections.OUTLINES))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val zip = File(context.cacheDir, "backup-ui-test.zip")
        ZipOutputStream(zip.outputStream()).use {
            it.putNextEntry(ZipEntry(BackupRepository.ENTRY_NAME))
            it.write(Json.encodeToString(BackupPayload.serializer(), payload).toByteArray())
            it.closeEntry()
        }
        compose.setContent {
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                MaterialTheme(colorScheme = darkColorScheme(), typography = AppTypography) { DataRecoveryScreen {} }
            }
        }
        compose.runOnIdle { vm.inspectBackup(Uri.fromFile(zip)) { it.getOrThrow() } }
        compose.waitUntil(10_000) { vm.recoveryPayload != null && vm.busyText == null }
        capture("recovery-page-dark")
        compose.onNodeWithText("开始恢复").performClick()
        compose.onNodeWithText("处理同名书籍").assertIsDisplayed()
        capture("recovery-conflict-dark")
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("书籍内容").performClick()
        capture("recovery-prompts-only-dark")
        compose.onNodeWithText("开始恢复").performClick()
        compose.waitUntil(10_000) { vm.recoveryPayload == null && vm.busyText == null }
        runBlocking {
            assertEquals(ids.single(), db.bookDao().findByTitle("同名恢复测试")!!.id)
            assertEquals("仅恢复提示词", db.promptDao().findByTypeAndTitle(PromptType.QUICK, "回归测试提示词")!!.content)
        }
        zip.delete()
    }

    @Test
    fun backupCanChooseMultipleAnalyzedStylesWithoutBooksAndSaveSelection() {
        theme(false)
        val names = listOf("冷峻叙事", "市井对白", "轻快节奏")
        runBlocking {
            names.forEach { name ->
                styleNames += name
                db.styleProfileDao().insert(StyleProfile(name = name, analysisJson = BackupStyleTestData.analysis,
                    sourceType = "CHAPTERS", modelName = "本地测试模型"))
            }
            styleNames += "尚未分析测试档案"
            db.styleProfileDao().insert(StyleProfile(name = "尚未分析测试档案"))
        }
        val owner = owner()
        val restore = StateRestorationTester(compose)
        restore.setContent {
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                MaterialTheme(colorScheme = lightColorScheme(), typography = AppTypography) { DataBackupScreen {} }
            }
        }
        listOf("提示词库", "系统设置", "书籍").forEach { title ->
            compose.onNode(hasScrollAction()).performScrollToNode(hasText(title))
            compose.onNodeWithText(title).performClick()
        }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("选择文风方案"))
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("已选 1 类数据 · 不含书籍 · 3 个文风方案").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("清空").performClick()
        compose.onNodeWithText("保存为 ZIP").assertIsNotEnabled()
        listOf(names[0], names[2]).forEach { name ->
            compose.onNode(hasScrollAction()).performScrollToNode(hasText(name))
            compose.onNodeWithText(name).performClick().assertIsOn()
        }
        compose.onNodeWithText("保存为 ZIP").assertIsEnabled()
        compose.onNodeWithText("已选 1 类数据 · 不含书籍 · 2 个文风方案").assertIsDisplayed()
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("已选 1 类数据 · 不含书籍 · 2 个文风方案").assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(names[0]))
        compose.onNodeWithText(names[0]).assertIsOn()
        compose.onNodeWithText("尚未分析测试档案").assertDoesNotExist()
        capture("backup-styles-light")
    }

    @Test
    fun recoveryCanRestoreOnlyChosenStylesFromLegacyBookBackup() {
        theme(true)
        val names = listOf("恢复冷峻叙事", "不选的对白方案", "恢复轻快节奏")
        styleNames += names
        val owner = owner()
        val vm = ViewModelProvider(owner, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = BackupRestoreViewModel(container) as T
        })[BackupRestoreViewModel::class.java]
        val payload = BackupPayload(format = 1, sections = listOf(BackupSections.BOOKS),
            books = listOf(BackupBook("不恢复的书")),
            styleProfiles = names.map { BackupStyleProfile(name = it, analysisJson = BackupStyleTestData.analysis) })
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val zip = File(context.cacheDir, "backup-style-ui-test.zip")
        ZipOutputStream(zip.outputStream()).use {
            it.putNextEntry(ZipEntry(BackupRepository.ENTRY_NAME))
            it.write(Json.encodeToString(BackupPayload.serializer(), payload).toByteArray())
            it.closeEntry()
        }
        compose.setContent {
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                MaterialTheme(colorScheme = darkColorScheme(), typography = AppTypography) { DataRecoveryScreen {} }
            }
        }
        compose.runOnIdle { vm.inspectBackup(Uri.fromFile(zip)) { it.getOrThrow() } }
        compose.waitUntil(10_000) { vm.recoveryPayload != null && vm.busyText == null }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("书籍内容"))
        compose.onNodeWithText("书籍内容").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("选择文风方案"))
        compose.onNodeWithText("清空").performClick()
        compose.onNodeWithText("开始恢复").assertIsNotEnabled()
        compose.onNodeWithText("全选").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(names[1]))
        compose.onNodeWithText(names[1]).performClick().assertIsOff()
        compose.runOnIdle { assertEquals(setOf(0, 2), vm.recoveryStyleIndexes) }
        capture("recovery-styles-dark")
        compose.onNodeWithText("开始恢复").performClick()
        compose.waitUntil(10_000) { vm.recoveryPayload == null && vm.busyText == null }
        runBlocking {
            assertNotNull(db.styleProfileDao().findByName(names[0]))
            assertNotNull(db.styleProfileDao().findByName(names[2]))
            assertNull(db.styleProfileDao().findByName(names[1]))
            assertNull(db.bookDao().findByTitle("不恢复的书"))
        }
        zip.delete()
    }

}
