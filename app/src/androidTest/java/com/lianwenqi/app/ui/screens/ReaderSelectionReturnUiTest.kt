package com.lianwenqi.app.ui.screens

import android.app.SearchManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowInsets
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.content.IntentCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.lianwenqi.app.appContainer
import com.lianwenqi.app.data.ReaderNoteRepository
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.util.ReaderPageStyle
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 真实窗口交接。选文只在内存里核对，前台接收页是测试清单中的空白 Activity。 */
@RunWith(AndroidJUnit4::class)
class ReaderSelectionReturnUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val nonce = UUID.randomUUID().toString()
    private val requests = mutableListOf<Intent>()
    private lateinit var host: ComponentActivity
    @Volatile private var ready = false
    @Volatile private var exited = false

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun immersiveMiddlePageSurvivesShareSearchDictionaryAndNoteKeyboard() {
        // 新模拟器第一次全屏会出现系统教学层，拦截整个测试窗口的输入焦点。
        val tutorial = "immersive_mode_confirmations"
        val resolver = instrumentation.targetContext.contentResolver
        val original = Settings.Secure.getString(resolver, tutorial)
        fun setTutorial(value: String?) {
            if (Build.VERSION.SDK_INT < 29 || !original.isNullOrEmpty()) return
            val automation = instrumentation.uiAutomation
            automation.adoptShellPermissionIdentity(android.Manifest.permission.WRITE_SECURE_SETTINGS)
            try {
                check(Settings.Secure.putString(resolver, tutorial, value))
            } finally {
                automation.dropShellPermissionIdentity()
            }
        }
        try {
            setTutorial("confirmed")
            checkSelectionReturn(immersiveMode = true)
        } finally {
            setTutorial(original)
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun dictionaryKeyboardPreservesPageAndSelectionWithSystemBars() {
        checkSelectionReturn(immersiveMode = false)
    }

    private fun checkSelectionReturn(immersiveMode: Boolean) {
        host = compose.activity
        val context = object : ContextWrapper(host) {
            override fun startActivity(intent: Intent) {
                requests += intent
                // 不转发原始 Intent 或 extras，也不依赖测试机安装浏览器和字典。
                host.startActivity(Intent(host, ComponentActivity::class.java).setAction(nonce))
            }
            override fun startActivity(intent: Intent, options: Bundle?) = startActivity(intent)
        }
        val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        val mounted = mutableStateOf(true)
        val db = host.appContainer.database
        val store = preferences()
        val original = runBlocking { store.data.first() }
        val immersive = booleanPreferencesKey("reader_immersive")
        val hideMenu = booleanPreferencesKey("reader_hide_menu_bar")
        val style = stringPreferencesKey("reader_page_style")
        val grid = stringPreferencesKey("reader_tap_grid")
        val touched = mutableListOf<Preferences.Key<*>>(
            immersive, hideMenu, style, grid, longPreferencesKey("last_book_id"), longPreferencesKey("last_chapter_id"),
            stringPreferencesKey("reader_note_style"), intPreferencesKey("reader_note_color")
        )
        val body = (1..500).joinToString("\n") { "小舟第" + it + "段。" }
        val bookId = runBlocking { db.bookDao().insert(Book(title = "选文返回-$nonce")) }
        val progress = stringPreferencesKey("reader_progress_$bookId")
        touched += progress
        try {
            val chapterId = runBlocking {
                db.chapterDao().insert(Chapter(bookId = bookId, title = "渡口", content = body))
            }
            runBlocking {
                store.edit {
                    it[immersive] = immersiveMode
                    it[hideMenu] = true
                    it[style] = ReaderPageStyle.NONE
                    it[grid] = "222202222" // 除中央菜单区外，误触均会退到上一页。
                    it[progress] = "$chapterId|0.5"
                }
            }
            val restoration = StateRestorationTester(compose)
            restoration.setContent {
                MaterialTheme {
                    CompositionLocalProvider(LocalContext provides context, LocalViewModelStoreOwner provides owner) {
                        if (mounted.value) Box(Modifier.fillMaxSize().imePadding()) {
                            ReaderScreen(bookId, chapterId, resume = true, onReady = { ready = true }, onBack = { exited = true })
                        }
                    }
                }
            }
            compose.waitUntil(TIMEOUT) { ready }
            awaitReader(immersiveMode)
            val page = pageLayout().layoutInput.text.text
            val pageStart = body.indexOf(page.lineSequence().first { it.startsWith("小舟") })
            assertTrue("必须从章节中间开始", pageStart in body.length / 4..body.length * 3 / 4)

            selectAndClick("字典")
            compose.waitUntil(TIMEOUT) {
                compose.onAllNodesWithTag("reader-dictionary-result").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("reader-selection-toolbar").assertDoesNotExist()
            val query = compose.onNodeWithTag("reader-dictionary-input").assertIsDisplayed()
            query.performTouchInput { click() }
            query.assertIsFocused()
            awaitKeyboardIfAvailable()
            compose.mainClock.advanceTimeBy(300L)
            query.performTextReplacement("晨曦")
            compose.waitUntil(TIMEOUT) {
                compose.onAllNodesWithText("清晨的阳光").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("关闭字典").performTouchInput { click() }
            awaitReader(immersiveMode)
            compose.onNodeWithTag("reader-selection-toolbar").assertIsDisplayed()
            assertEquals(page, pageLayout().layoutInput.text.text)
            compose.runOnIdle { assertTrue(requests.isEmpty()) }
            pageNode().performTouchInput { click(Offset(width * .1f, height * .15f)) }
            assertPage("关闭离线字典后取消选文", page)
            if (!immersiveMode) return

            for ((label, action) in listOf(
                "分享" to Intent.ACTION_CHOOSER,
                "浏览器搜索" to Intent.ACTION_WEB_SEARCH,
                "字典" to Intent.ACTION_WEB_SEARCH
            )) {
                selectAndClick(label)
                if (label == "字典") {
                    compose.onNodeWithTag("reader-dictionary").assertIsDisplayed()
                    compose.waitUntil(TIMEOUT) {
                        compose.onAllNodesWithTag("reader-dictionary-result").fetchSemanticsNodes().isNotEmpty()
                    }
                    compose.runOnIdle { assertTrue("离线查词不应向外发送选文", requests.isEmpty()) }
                    compose.onNodeWithText("系统字典").assertIsDisplayed().performTouchInput { click() }
                    compose.onNodeWithText("返回离线字典").assertIsDisplayed().performTouchInput { click() }
                    compose.runOnIdle { assertTrue("取消选择字典不应向外发送选文", requests.isEmpty()) }
                    compose.onNodeWithTag("reader-dictionary-result").assertIsDisplayed()
                    // 设备上可能没有字典应用。由用户明确选择网页搜索后再验证窗口交接。
                    compose.onNodeWithText("网页搜索").assertIsDisplayed().performTouchInput { click() }
                }
                awaitWindow {
                    receiver()?.hasWindowFocus() == true && !host.hasWindowFocus() &&
                        host.lifecycle.currentState != Lifecycle.State.RESUMED
                }
                instrumentation.runOnMainSync { requireNotNull(receiver()).finish() }
                awaitReader(immersiveMode)
                val intent = requests.single()
                requests.clear()
                assertEquals(action, intent.action)
                val payload = if (action == Intent.ACTION_CHOOSER) {
                    requireNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java))
                } else intent
                val key = if (action == Intent.ACTION_WEB_SEARCH) SearchManager.QUERY else Intent.EXTRA_TEXT
                assertEquals("小", payload.getStringExtra(key))
                assertPage(label, page)
            }

            val selectedLine = selectAndClick("笔记")
            val input = compose.onNodeWithTag("reader-note-input").assertIsDisplayed()
            input.performTouchInput { click() }
            input.assertIsFocused()
            awaitKeyboardIfAvailable()
            input.performTextReplacement("原页笔记")
            compose.onNodeWithText("完成").performTouchInput { click() }
            compose.waitUntil(TIMEOUT) { compose.onAllNodesWithTag("reader-note-editor").fetchSemanticsNodes().isEmpty() }
            awaitReader(immersiveMode)
            assertPage("笔记", page)
            val saved = runBlocking { ReaderNoteRepository(db).observeNotes(bookId).first().single() }
            assertEquals("原页笔记", saved.note)
            assertEquals("小", saved.content)
            assertEquals(body.indexOf(selectedLine), saved.characterOffset)
            assertTrue(requests.isEmpty())

            // 模拟系统保存后重建当前导航页；持久化进度仍指向其他位置时也应恢复原页。
            compose.mainClock.advanceTimeBy(800L)
            compose.waitForIdle()
            runBlocking { store.edit { it[progress] = "$chapterId|0.0" } }
            ready = false
            restoration.emulateSavedInstanceStateRestore()
            compose.waitUntil(TIMEOUT) { ready }
            awaitReader(immersiveMode)
            assertPage("阅读器重建", page)

            // 主动翻页后立即退出，在 700 ms 的自动保存延迟结束前也要写入新页。
            pageNode().performTouchInput { click(Offset(width * .1f, height * .15f)) }
            compose.waitForIdle()
            val previous = pageLayout().layoutInput.text.text
            assertTrue(previous != page)
            compose.runOnIdle { mounted.value = false }
            compose.waitForIdle()
            val written = runBlocking {
                withTimeout(TIMEOUT) {
                    host.appContainer.prefs.readerProgress(bookId).first {
                        it != null && it.fraction > 0f && it.fraction < .5f
                    }
                }
            }
            assertEquals(chapterId, requireNotNull(written).chapterId)
        } finally {
            try {
                var job: Job? = null
                instrumentation.runOnMainSync {
                    receiver()?.finish()
                    mounted.value = false
                    job = runCatching { ViewModelProvider(owner)["reader-$bookId", ReaderViewModel::class.java] }
                        .getOrNull()?.viewModelScope?.coroutineContext?.get(Job)
                }
                try { compose.waitForIdle() } finally {
                    instrumentation.runOnMainSync { owner.viewModelStore.clear() }
                    runBlocking { withTimeout(TIMEOUT) { job?.cancelAndJoin() } }
                }
            } finally {
                try {
                    runBlocking {
                        db.withTransaction {
                            db.chapterDao().deleteByBook(bookId)
                            db.volumeDao().deleteByBook(bookId)
                            db.bookDao().deleteById(bookId)
                        }
                    }
                } finally {
                    runBlocking {
                        store.edit { current ->
                            touched.forEach {
                                @Suppress("UNCHECKED_CAST") val key = it as Preferences.Key<Any>
                                val value = original[key]
                                if (value == null) current.remove(key) else current[key] = value
                            }
                        }
                    }
                }
            }
        }
    }

    private fun receiver() = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
        .firstOrNull { it !== host && it.intent.action == nonce }

    private fun awaitWindow(test: () -> Boolean) {
        compose.waitUntil(TIMEOUT) {
            var matches = false
            instrumentation.runOnMainSync { matches = test() }
            matches
        }
    }

    private fun awaitKeyboardIfAvailable() {
        // 连接实体键盘的设备可能完全不显示软键盘，不修改系统输入法设置。
        val showKeyboard = host.resources.configuration.keyboard == Configuration.KEYBOARD_NOKEYS ||
            Settings.Secure.getInt(host.contentResolver, "show_ime_with_hard_keyboard", 0) == 1
        if (Build.VERSION.SDK_INT >= 30 && showKeyboard) {
            awaitWindow {
                WindowInspector.getGlobalWindowViews().any {
                    it.hasWindowFocus() && it.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true
                }
            }
        }
    }

    private fun awaitReader(immersiveMode: Boolean) {
        awaitWindow {
            val insets = ViewCompat.getRootWindowInsets(host.window.decorView)
            host.lifecycle.currentState == Lifecycle.State.RESUMED && host.hasWindowFocus() && insets != null &&
                insets.isVisible(WindowInsetsCompat.Type.statusBars()) != immersiveMode &&
                (!immersiveMode || !insets.isVisible(WindowInsetsCompat.Type.navigationBars())) &&
                !insets.isVisible(WindowInsetsCompat.Type.ime())
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(300L) // 越过分页尺寸防抖，不能只检查返回的第一帧。
        compose.waitForIdle()
    }

    private fun pageNode() = compose.onNodeWithText("小舟", substring = true, useUnmergedTree = true)

    private fun pageLayout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        pageNode().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    private fun selectAndClick(label: String): String {
        val layout = pageLayout()
        val text = layout.layoutInput.text.text
        val offset = text.indexOf("小舟", text.length / 3).takeIf { it >= 0 } ?: text.indexOf("小舟")
        val glyph = layout.getBoundingBox(offset)
        pageNode().performTouchInput { longClick(Offset(glyph.left + glyph.width * .3f, glyph.center.y)) }
        compose.onNodeWithTag("reader-selection-toolbar").assertIsDisplayed()
        if (compose.onAllNodesWithText(label).fetchSemanticsNodes().isEmpty()) {
            compose.onNodeWithContentDescription("更多选文操作").performTouchInput { click() }
        }
        compose.onNodeWithText(label).assertIsDisplayed().performTouchInput { click() }
        return text.substring(offset).substringBefore('\n')
    }

    private fun assertPage(action: String, before: String) {
        assertTrue("$action 后退出阅读器", !exited)
        compose.onNodeWithTag("reader-selection-toolbar").assertDoesNotExist()
        assertEquals("$action 返回后正文页改变", before, pageLayout().layoutInput.text.text)
    }

    @Suppress("UNCHECKED_CAST")
    private fun preferences(): DataStore<Preferences> {
        val getter = Class.forName("com.lianwenqi.app.data.PrefsKt")
            .getDeclaredMethod("getDataStore", Context::class.java).apply { isAccessible = true }
        return getter.invoke(null, instrumentation.targetContext) as DataStore<Preferences>
    }

    private companion object { const val TIMEOUT = 15_000L }
}
