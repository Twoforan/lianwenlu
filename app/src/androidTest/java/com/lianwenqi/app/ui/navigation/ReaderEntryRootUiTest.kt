package com.lianwenqi.app.ui.navigation

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.appContainer
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.util.ReaderPageStyle
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Real shelf -> captured source -> ReaderScreen -> shelf, on a normal Android frame clock. */
@RunWith(AndroidJUnit4::class)
class ReaderEntryRootUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun shelfScrollReaderHandsOffAndReturnsToTheShelf() = exercise(ReaderPageStyle.SCROLL, false)
    @Test fun immersiveSimulationHandsOffAfterRestoringTheSecondChapter() = exercise(ReaderPageStyle.SIMULATION, true)

    private fun exercise(pageStyle: String, immersive: Boolean) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val container = context.appContainer
        val store = productionPreferences(context)
        val original = runBlocking { store.data.first() }
        val touched = mutableListOf<Preferences.Key<*>>(
            booleanPreferencesKey("shelf_preview_mode"), booleanPreferencesKey("reader_immersive"),
            booleanPreferencesKey("reader_hide_menu_bar"), stringPreferencesKey("reader_page_style"),
            longPreferencesKey("last_book_id"), longPreferencesKey("last_chapter_id")
        )
        var bookId = 0L
        var recomposer: Recomposer? = null
        var scope: CoroutineScope? = null
        val mounted = mutableStateOf(true)
        try {
            val title = "无缝阅读回归-${UUID.randomUUID().toString().take(8)}"
            bookId = runBlocking { container.database.bookDao().insert(Book(title = title)) }
            val ids = runBlocking {
                (1..2).map { index ->
                    container.database.chapterDao().insert(Chapter(
                        bookId = bookId, title = "首帧回归第${index}章", sortOrder = index,
                        content = (1..60).joinToString("\n") { "第${it}段，阅读恢复位置及无白屏交接测试。" }
                    ))
                }
            }
            touched += stringPreferencesKey("reader_progress_$bookId")
            runBlocking {
                container.prefs.setShelfPreviewMode(true)
                container.prefs.setReaderImmersive(immersive)
                container.prefs.setReaderHideMenuBar(false)
                container.prefs.updateReaderSettings { it.copy(pageStyle = pageStyle) }
                container.prefs.setReaderProgress(bookId, ids[1], .6f)
            }
            compose.runOnUiThread {
                val dispatcher = AndroidUiDispatcher.Main
                recomposer = Recomposer(dispatcher)
                scope = CoroutineScope(dispatcher + Job()).also { owner ->
                    owner.launch { requireNotNull(recomposer).runRecomposeAndApplyChanges() }
                }
                compose.activity.setContent(parent = recomposer) {
                    LianWenQiTheme(darkTheme = false) { if (mounted.value) RootNavHost() }
                }
            }
            compose.waitUntil(15_000) { compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(title).performClick()
            // While the source snapshot covers the reader, its semantics are deliberately hidden.
            compose.waitUntil(15_000) {
                compose.onAllNodesWithTag("reader-bookmark-button").fetchSemanticsNodes().size == 1
            }
            compose.onNodeWithContentDescription("返回").assertIsDisplayed()
            assertTrue(compose.onAllNodesWithText("首帧回归第2章", substring = true).fetchSemanticsNodes().isNotEmpty())
            compose.onNodeWithContentDescription("返回").performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithContentDescription("返回").fetchSemanticsNodes().isEmpty() &&
                    compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(ids[1], runBlocking { container.prefs.readerProgress(bookId).first()?.chapterId })
        } finally {
            compose.runOnUiThread { mounted.value = false }
            compose.waitForIdle()
            compose.runOnUiThread {
                recomposer?.cancel()
                scope?.cancel()
                compose.activity.viewModelStore.clear()
            }
            runBlocking {
                if (bookId > 0L) {
                    container.database.chapterDao().deleteByBook(bookId)
                    container.database.bookDao().deleteById(bookId)
                }
                store.edit { current -> touched.forEach { restoreKey(current, original, it) } }
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun productionPreferences(context: Context): DataStore<Preferences> {
        val getter = Class.forName("com.lianwenqi.app.data.PrefsKt")
            .getDeclaredMethod("getDataStore", Context::class.java).apply { isAccessible = true }
        return getter.invoke(null, context) as DataStore<Preferences>
    }

    @Suppress("UNCHECKED_CAST")
    private fun restoreKey(current: MutablePreferences, original: Preferences, key: Preferences.Key<*>) {
        val typed = key as Preferences.Key<Any>
        val value = original[typed]
        if (value == null) current.remove(typed) else current[typed] = value
    }
}
