package com.lianwenqi.app.ui.screens

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.appContainer
import com.lianwenqi.app.data.ReaderBookmarkRepository
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ReaderBookmark
import com.lianwenqi.app.util.ReaderPageStyle
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * One real ReaderScreen -> appViewModel -> AppContainer -> Room round trip.
 * Only this test's unique book/chapter rows are written. The existing DataStore delegate is reused,
 * and only touched keys are restored, including their original absence. No font/system setting,
 * database close/delete, model request, or screenshot file is involved.
 */
@RunWith(AndroidJUnit4::class)
class ReaderBookmarkScreenUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val container get() = context.appContainer
    private val stores = mutableListOf<ViewModelStoreOwner>()
    private var readerVisible by mutableStateOf(false)
    private var readerOwner by mutableStateOf<ViewModelStoreOwner?>(null)
    private var bookId = 0L

    @Test
    fun actualReaderAddsOutlinedPurpleBookmarkReopensFromRoomEditsAndDeletesThroughCatalog() {
        // Resolve the same instance Prefs uses BEFORE making any changes; do not create a competing
        // DataStore for settings.preferences_pb. Existing Prefs instrumentation tests use this hook.
        val store = productionPreferences()
        val originalPreferences = runBlocking { store.data.first() }
        val touchedKeys = mutableListOf<Preferences.Key<*>>(
            longPreferencesKey("last_book_id"),
            longPreferencesKey("last_chapter_id"),
            booleanPreferencesKey("reader_immersive"),
            booleanPreferencesKey("reader_hide_menu_bar"),
            stringPreferencesKey("reader_tap_grid"),
            stringPreferencesKey("reader_page_style")
        )
        var originalFailure: Throwable? = null
        try {
            val suffix = UUID.randomUUID().toString()
            bookId = runBlocking { container.database.bookDao().insert(Book(title = "书签端到端-$suffix")) }
            val chapterId = runBlocking {
                container.database.chapterDao().insert(Chapter(
                    bookId = bookId, title = "唯一测试章节-$suffix",
                    content = "书签端到端测试原文。修改摘录不能改动本章正文。",
                    lastCursor = 4
                ))
            }
            val originalBook = runBlocking { container.database.bookDao().getById(bookId) }
            val originalChapter = requireNotNull(runBlocking { container.database.chapterDao().getById(chapterId) })
            val progressKey = stringPreferencesKey("reader_progress_$bookId")
            touchedKeys += progressKey
            runBlocking {
                store.edit {
                    it[booleanPreferencesKey("reader_immersive")] = false
                    it[booleanPreferencesKey("reader_hide_menu_bar")] = false
                    it.remove(stringPreferencesKey("reader_tap_grid"))
                    it[stringPreferencesKey("reader_page_style")] = ReaderPageStyle.NONE
                    it.remove(progressKey)
                }
            }
            compose.runOnIdle { assertSame(container, compose.activity.appContainer) }
            readerOwner = newOwner()
            readerVisible = true
            compose.setContent {
                MaterialTheme(colorScheme = lightColorScheme()) {
                    Box(Modifier.fillMaxSize().testTag(READER_HOST)) {
                        if (readerVisible) {
                            val owner = requireNotNull(readerOwner)
                            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                                key(owner) {
                                    // Keep the production appViewModel lookup and its actual container.
                                    ReaderScreen(bookId, chapterId, resume = true, onBack = { readerVisible = false })
                                }
                            }
                        }
                    }
                }
            }

            awaitBookmarkButton(selected = false)
            assertBookmarkColor(selected = false)
            compose.onNodeWithTag(BOOKMARK_BUTTON).performClick()
            compose.onNodeWithContentDescription("书签内容").assertIsDisplayed()
                .assertTextEquals("${originalChapter.title}\n\n${originalChapter.content}")
            val note = "初次备注-${suffix.take(8)}"
            val excerpt = "自己编辑的摘录，独立于章节原文。"
            compose.onNodeWithContentDescription("书签备注，可留空").performScrollTo().performTextReplacement(note)
            compose.onNodeWithContentDescription("书签内容").performScrollTo().performTextReplacement(excerpt)
            compose.onNode(hasText("添加书签") and hasClickAction()).performScrollTo().performClick()
            awaitDialogClosed()
            awaitBookmarkButton(selected = true)
            assertBookmarkColor(selected = true)
            val saved = readBookmarks().single()
            assertEquals(bookId, saved.bookId)
            assertEquals(chapterId, saved.chapterId)
            assertEquals(note, saved.note)
            assertEquals(excerpt, saved.content)
            assertTrue(saved.id > 0 && saved.createdAt > 0)
            assertTrue(saved.characterOffset in 0..originalChapter.content.length)
            assertPersistedOnDisk(saved)

            // The same visible page must open its existing bookmark, not add a second row.
            compose.onNodeWithTag(BOOKMARK_BUTTON).performClick()
            compose.onNodeWithText("编辑书签").assertIsDisplayed()
            compose.onNodeWithContentDescription("书签备注，可留空").assertTextEquals(note)
            compose.onNodeWithText("取消").performScrollTo().performClick()
            awaitDialogClosed()
            assertEquals(listOf(saved), readBookmarks())
            openBookmarkCatalog()
            compose.onNodeWithText(excerpt).assertIsDisplayed()
            compose.onNodeWithText(note).assertIsDisplayed()
            compose.onNodeWithText("未分卷·${originalChapter.title}").assertIsDisplayed()

            // Dispose the whole screen and its ViewModel, then create a new production ViewModel.
            // This proves the catalog is fed by Room rather than an in-memory callback fixture.
            stopReaderAndJoinViewModels()
            compose.runOnIdle {
                readerOwner = newOwner()
                readerVisible = true
            }
            awaitBookmarkButton(selected = true)
            assertBookmarkColor(selected = true)
            openBookmarkCatalog()
            compose.onNodeWithText(excerpt).assertIsDisplayed()
            compose.onNodeWithText(note).assertIsDisplayed()
            compose.onNodeWithContentDescription("书签操作").performClick()
            compose.onNodeWithText("编辑书签").performClick()
            compose.onNodeWithContentDescription("书签备注，可留空").assertTextEquals(note)
            compose.onNodeWithContentDescription("书签内容").assertTextEquals(excerpt)
            val editedNote = "编辑后的备注"
            val editedExcerpt = "编辑后的内容摘录，仍使用原来的字符锚点。"
            compose.onNodeWithContentDescription("书签备注，可留空").performScrollTo().performTextReplacement(editedNote)
            compose.onNodeWithContentDescription("书签内容").performScrollTo().performTextReplacement(editedExcerpt)
            compose.onNodeWithText("保存修改").performScrollTo().performClick()
            awaitDialogClosed()
            compose.onNodeWithText(editedNote).assertIsDisplayed()
            compose.onNodeWithText(editedExcerpt).assertIsDisplayed()
            val edited = readBookmarks().single()
            assertEquals(saved.copy(note = editedNote, content = editedExcerpt), edited)
            assertPersistedOnDisk(edited)

            compose.onNodeWithContentDescription("书签操作").performClick()
            compose.onNodeWithText("删除书签").performClick()
            compose.onNodeWithText("确定删除 $editedNote 吗？").assertIsDisplayed()
            compose.onNodeWithText("此操作不可撤销，请谨慎操作").assertIsDisplayed()
            compose.onNodeWithText("取消").performClick()
            assertEquals(listOf(edited), readBookmarks())
            compose.onNodeWithContentDescription("书签操作").performClick()
            compose.onNodeWithText("删除书签").performClick()
            compose.onNodeWithText("删除").performClick()
            compose.waitUntil(TIMEOUT_MS) {
                compose.onAllNodesWithText("暂无书签").fetchSemanticsNodes().size == 1
            }
            compose.onNodeWithText("暂无书签").assertIsDisplayed()
            assertTrue(readBookmarks().isEmpty())
            assertPersistedOnDisk(null, saved.id)
            compose.onNodeWithContentDescription("关闭章节目录").performClick()
            awaitBookmarkButton(selected = false)
            assertBookmarkColor(selected = false)
            // 同一页中间选出的摘录必须按原文偏移入库，不能退回到本页的开头。
            val phrase = "修改摘录"
            val body = compose.onNodeWithText(originalChapter.content, substring = true, useUnmergedTree = true)
            val layouts = mutableListOf<TextLayoutResult>()
            body.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            val start = layout.layoutInput.text.text.indexOf(phrase)
            val first = layout.getBoundingBox(start)
            val last = layout.getBoundingBox(start + phrase.lastIndex)
            body.performTouchInput { longClick(Offset(first.left + first.width * .3f, first.center.y)) }
            compose.onNodeWithTag("reader-selection-end").performTouchInput {
                swipe(center, center + (last.bottomRight - first.bottomRight))
            }
            compose.onNodeWithText("书签").performClick()
            compose.onNodeWithContentDescription("书签内容").assertTextEquals(phrase)
            compose.onNode(hasText("添加书签") and hasClickAction()).performScrollTo().performClick()
            awaitDialogClosed()
            val selectionBookmark = readBookmarks().single()
            assertEquals(chapterId, selectionBookmark.chapterId)
            assertEquals(originalChapter.content.indexOf(phrase), selectionBookmark.characterOffset)
            assertEquals(phrase, selectionBookmark.content)
            assertPersistedOnDisk(selectionBookmark)
            // 阅读器会过滤入场之前的触摸。以真实系统时钟向当前 Activity 发送中心点击。
            compose.runOnIdle {
                val view = compose.activity.window.decorView
                val time = SystemClock.uptimeMillis()
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(time, time, action, view.width / 2f, view.height / 2f, 0)
                    try { compose.activity.dispatchTouchEvent(event) } finally { event.recycle() }
                }
            }
            compose.onNodeWithContentDescription("目录").assertIsDisplayed()
            awaitBookmarkButton(selected = true)
            openBookmarkCatalog()
            compose.onNodeWithText(phrase).assertIsDisplayed().performClick()
            compose.onNodeWithContentDescription("关闭章节目录").assertDoesNotExist()
            body.assertIsDisplayed()
            assertEquals(originalBook, runBlocking { container.database.bookDao().getById(bookId) })
            assertEquals(originalChapter, runBlocking { container.database.chapterDao().getById(chapterId) })
        } catch (error: Throwable) {
            originalFailure = error
            throw error
        } finally {
            // Every cleanup step is attempted even if UI assertions failed. Stop/join the writers
            // BEFORE restoring preferences, so a late rememberProgress cannot overwrite the restore.
            val failures = mutableListOf<Throwable>()
            fun cleanup(action: () -> Unit) {
                runCatching(action).exceptionOrNull()?.let { failures += it }
            }
            cleanup { stopReaderAndJoinViewModels() }
            cleanup {
                if (bookId > 0L) runBlocking {
                    container.database.withTransaction {
                        container.database.chapterDao().deleteByBook(bookId)
                        container.database.volumeDao().deleteByBook(bookId)
                        container.database.bookDao().deleteById(bookId)
                    }
                    assertTrue(ReaderBookmarkRepository(container.database).observeBookmarks(bookId).first().isEmpty())
                    assertEquals(null, container.database.bookDao().getById(bookId))
                    assertTrue(container.database.chapterDao().getByBook(bookId).isEmpty())
                }
            }
            cleanup {
                runBlocking {
                    store.edit { current -> touchedKeys.forEach { restoreKey(current, originalPreferences, it) } }
                    val restored = store.data.first()
                    touchedKeys.forEach { key ->
                        assertEquals("Preference ${key.name} must be restored, including missing keys",
                            originalPreferences.asMap()[key], restored.asMap()[key])
                    }
                }
            }
            if (failures.isNotEmpty()) {
                val cleanupError = AssertionError("Reader bookmark E2E cleanup failed")
                failures.forEach { cleanupError.addSuppressed(it) }
                val failedTest = originalFailure
                if (failedTest != null) failedTest.addSuppressed(cleanupError) else throw cleanupError
            }
        }
    }

    private fun newOwner(): ViewModelStoreOwner = object : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
    }.also { stores += it }

    private fun stopReaderAndJoinViewModels() {
        val jobs = mutableListOf<Job>()
        instrumentation.runOnMainSync {
            // A failed mount may not have created a ViewModel; its store is still cleared below.
            stores.forEach { owner ->
                runCatching { ViewModelProvider(owner)["reader-$bookId", ReaderViewModel::class.java] }
                    .getOrNull()?.viewModelScope?.coroutineContext?.get(Job)?.let { jobs += it }
            }
            readerVisible = false
        }
        try {
            compose.waitForIdle()
        } finally {
            instrumentation.runOnMainSync { stores.forEach { it.viewModelStore.clear() }; stores.clear() }
            runBlocking { withTimeout(TIMEOUT_MS) { jobs.forEach { it.cancelAndJoin() } } }
        }
    }

    private fun awaitBookmarkButton(selected: Boolean) {
        val matcher = hasTestTag(BOOKMARK_BUTTON) and isEnabled() and
            SemanticsMatcher.expectValue(SemanticsProperties.Selected, selected)
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(matcher).fetchSemanticsNodes().size == 1 }
        val button = compose.onNodeWithTag(BOOKMARK_BUTTON).assertIsDisplayed()
        if (selected) button.assertIsSelected() else button.assertIsNotSelected()
    }

    private fun awaitDialogClosed() {
        compose.waitUntil(TIMEOUT_MS) {
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
                .fetchSemanticsNodes().isEmpty()
        }
        compose.waitForIdle()
    }

    private fun openBookmarkCatalog() {
        compose.onNodeWithContentDescription("目录").performClick()
        compose.onNodeWithText("书签").performClick().assertIsSelected()
    }

    private fun assertBookmarkColor(selected: Boolean) {
        compose.waitForIdle()
        val pixels = compose.onNodeWithTag(BOOKMARK_BUTTON).captureToImage().toPixelMap()
        var purplePixels = 0
        var purpleCenterPixels = 0
        var redPixels = 0
        for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
            val color = pixels[x, y]
            val purple = color.alpha > .9f && color.blue > .7f &&
                color.blue - color.red > .25f && color.blue - color.green > .25f
            if (purple) {
                purplePixels++
                if (kotlin.math.abs(x - pixels.width / 2f) < pixels.width * .04f &&
                    kotlin.math.abs(y - pixels.height / 2f) < pixels.height * .04f) purpleCenterPixels++
            }
            if (color.alpha > .9f && color.red > .7f && color.green < .4f && color.blue < .4f) redPixels++
        }
        assertEquals("The bookmark icon must not render red", 0, redPixels)
        if (selected) {
            assertTrue("The selected production icon must render purple", purplePixels > 12)
            assertEquals("The bookmark must keep an unfilled center", 0, purpleCenterPixels)
        } else assertFalse("An unselected bookmark icon must not remain purple", purplePixels > 12)
    }

    private fun readBookmarks(): List<ReaderBookmark> = runBlocking {
        withTimeout(TIMEOUT_MS) { ReaderBookmarkRepository(container.database).observeBookmarks(bookId).first() }
    }

    private fun assertPersistedOnDisk(expected: ReaderBookmark?, id: Long = requireNotNull(expected).id) {
        // Independent read-only connection sees committed WAL data without closing the shared Room DB.
        val path = requireNotNull(container.database.openHelper.readableDatabase.path) { "Room database must have an on-disk path" }
        SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READONLY).use { sqlite ->
            sqlite.rawQuery("SELECT * FROM reader_bookmark WHERE bookId = ? AND id = ?", arrayOf(bookId.toString(), id.toString())).use { row ->
                if (expected == null) {
                    assertFalse("Deleted bookmark must also be absent on disk", row.moveToFirst())
                } else {
                    assertTrue("The UI save must commit a real Room row", row.moveToFirst())
                    assertEquals(expected.chapterId, row.getLong(row.getColumnIndexOrThrow("chapterId")))
                    assertEquals(expected.characterOffset, row.getInt(row.getColumnIndexOrThrow("characterOffset")))
                    assertEquals(expected.fraction, row.getFloat(row.getColumnIndexOrThrow("fraction")), .0001f)
                    assertEquals(expected.note, row.getString(row.getColumnIndexOrThrow("note")))
                    assertEquals(expected.content, row.getString(row.getColumnIndexOrThrow("content")))
                    assertEquals(expected.createdAt, row.getLong(row.getColumnIndexOrThrow("createdAt")))
                    assertFalse(row.moveToNext())
                }
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun productionPreferences(): DataStore<Preferences> {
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

    companion object {
        private const val BOOKMARK_BUTTON = "reader-bookmark-button"
        private const val READER_HOST = "reader-bookmark-e2e-host"
        private const val TIMEOUT_MS = 15_000L
    }
}
