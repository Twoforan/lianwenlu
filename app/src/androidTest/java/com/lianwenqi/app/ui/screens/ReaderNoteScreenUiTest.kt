package com.lianwenqi.app.ui.screens

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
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
import com.lianwenqi.app.data.ReaderNoteRepository
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ReaderNote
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

/** 使用真实阅读器和 Room，验证相同正文位置的笔记与书签可以独立存在。 */
@RunWith(AndroidJUnit4::class)
class ReaderNoteScreenUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val db get() = context.appContainer.database
    private val notes by lazy { ReaderNoteRepository(db) }
    private val bookmarks by lazy { ReaderBookmarkRepository(db) }
    private var bookId = 0L
    private var owner by mutableStateOf<ViewModelStoreOwner?>(null)
    private var visible by mutableStateOf(false)

    @Test
    fun selectionAutosavesAndReopensOnMarkedTextThenCatalogEditsAndDeletesOnlyTheNote() {
        val store = productionPreferences()
        val original = runBlocking { store.data.first() }
        val immersive = booleanPreferencesKey("reader_immersive")
        val hideMenu = booleanPreferencesKey("reader_hide_menu_bar")
        val tapGrid = stringPreferencesKey("reader_tap_grid")
        val pageStyle = stringPreferencesKey("reader_page_style")
        val noteStyle = stringPreferencesKey("reader_note_style")
        val noteColor = intPreferencesKey("reader_note_color")
        val touched = mutableListOf<Preferences.Key<*>>(
            longPreferencesKey("last_book_id"), longPreferencesKey("last_chapter_id"),
            immersive, hideMenu, tapGrid, pageStyle, noteStyle, noteColor
        )
        var failure: Throwable? = null
        try {
            bookId = runBlocking { db.bookDao().insert(Book(title = "笔记测试-${UUID.randomUUID()}")) }
            val chapterId = runBlocking {
                db.chapterDao().insert(Chapter(bookId = bookId, title = "灯火", content = BODY, lastCursor = 4))
            }
            val book = runBlocking { requireNotNull(db.bookDao().getById(bookId)) }
            val chapter = runBlocking { requireNotNull(db.chapterDao().getById(chapterId)) }
            val offset = BODY.indexOf(GLYPH)
            val bookmark = runBlocking {
                bookmarks.saveBookmark(bookId, chapterId, offset, offset.toFloat() / BODY.length,
                    note = "同一位置的书签", content = "独立的书签摘录")
            }
            val progress = stringPreferencesKey("reader_progress_$bookId")
            touched += progress
            runBlocking {
                store.edit {
                    it[immersive] = false
                    it[hideMenu] = false
                    it[pageStyle] = ReaderPageStyle.NONE
                    it.remove(tapGrid)
                    it.remove(progress)
                    it.remove(noteStyle)
                    it.remove(noteColor)
                }
            }
            showReader()
            compose.setContent {
                MaterialTheme {
                    if (visible) CompositionLocalProvider(LocalViewModelStoreOwner provides requireNotNull(owner)) {
                        ReaderScreen(bookId, chapterId, resume = true, onBack = { visible = false })
                    }
                }
            }
            awaitReader(emptyList())
            touchGlyph(longPress = true)
            if (compose.onAllNodesWithText("笔记").fetchSemanticsNodes().isEmpty()) {
                compose.onNodeWithContentDescription("更多选文操作").performClick()
            }
            compose.onNodeWithText("笔记").performClick()
            compose.onNodeWithTag(EDITOR).assertIsDisplayed()
            compose.onNodeWithTag("reader-note-style-wavy").performScrollTo().performClick()
            val firstText = "此处天气转晴"
            compose.onNodeWithTag(INPUT).performTextReplacement(firstText)

            // 在点“完成”之前读回，单独验证浮层输入的延迟自动保存。
            val saved = awaitNote(firstText)
            assertTrue(saved.id > 0L && saved.createdAt > 0L && saved.enabled)
            assertEquals(bookId, saved.bookId)
            assertEquals(chapterId, saved.chapterId)
            assertEquals(offset, saved.characterOffset)
            assertEquals(GLYPH, saved.content)
            assertEquals(BODY.substring(0, offset), saved.contextBefore)
            assertEquals(BODY.substring(offset + GLYPH.length), saved.contextAfter)
            assertEquals("wavy", saved.style)
            closeEditor("完成")
            val preferences = runBlocking { store.data.first() }
            assertEquals(saved.style, preferences[noteStyle])
            assertEquals(saved.color, preferences[noteColor])
            assertEquals(listOf(bookmark), runBlocking { bookmarks.observeBookmarks(bookId).first() })

            // 重建 ViewModel 后直接点击原字形，只有从数据库恢复的标注才能响应。
            stopReader()
            compose.runOnIdle { showReader() }
            awaitReader(listOf(saved))
            touchGlyph(longPress = false)
            val revisedText = "晴是转折"
            replaceNote(firstText, revisedText)
            closeEditor("完成")
            val revised = awaitNote(revisedText)
            assertEquals(saved.copy(note = revisedText, updatedAt = revised.updatedAt), revised)

            openNoteCatalog()
            awaitText(revisedText)
            compose.onNodeWithText(revisedText).performClick()
            val catalogText = "从目录补充的心得"
            replaceNote(revisedText, catalogText)
            assertEquals(listOf(revised), runBlocking { notes.observeNotes(bookId).first() })
            closeEditor("保存")
            awaitText(catalogText)
            val edited = awaitNote(catalogText)
            assertEquals(saved.copy(note = catalogText, updatedAt = edited.updatedAt), edited)
            compose.onNodeWithContentDescription("笔记操作").performClick()
            compose.onNodeWithText("删除笔记").performClick()
            compose.onNodeWithText("删除").performClick()
            awaitText("暂无笔记")
            compose.onNodeWithText("书签").performClick().assertIsSelected()
            compose.onNodeWithText(bookmark.note).assertIsDisplayed()
            compose.onNodeWithText(bookmark.content).assertIsDisplayed()
            runBlocking {
                assertTrue(notes.observeNotes(bookId).first().isEmpty())
                assertEquals(listOf(bookmark), bookmarks.observeBookmarks(bookId).first())
                assertEquals(book, db.bookDao().getById(bookId))
                assertEquals(chapter, db.chapterDao().getById(chapterId))
            }
        } catch (error: Throwable) {
            failure = error
            throw error
        } finally {
            // 先停止阅读进度和样式写入，再独立清理测试书籍与恢复偏好。
            val errors = mutableListOf<Throwable>()
            fun cleanup(block: () -> Unit) {
                runCatching(block).exceptionOrNull()?.let { errors += it }
            }
            cleanup { stopReader() }
            cleanup {
                if (bookId > 0L) runBlocking {
                    db.withTransaction {
                        db.chapterDao().deleteByBook(bookId)
                        db.volumeDao().deleteByBook(bookId)
                        db.bookDao().deleteById(bookId)
                    }
                    assertTrue(notes.observeNotes(bookId).first().isEmpty())
                    assertTrue(bookmarks.observeBookmarks(bookId).first().isEmpty())
                    assertTrue(db.chapterDao().getByBook(bookId).isEmpty())
                    assertEquals(null, db.bookDao().getById(bookId))
                }
            }
            cleanup {
                runBlocking {
                    store.edit { current -> touched.forEach { restoreKey(current, original, it) } }
                    val restored = store.data.first()
                    touched.forEach { key ->
                        assertEquals(key.name, original.asMap()[key], restored.asMap()[key])
                    }
                }
            }
            if (errors.isNotEmpty()) {
                val error = AssertionError("Reader note E2E cleanup failed")
                errors.forEach(error::addSuppressed)
                failure?.addSuppressed(error) ?: throw error
            }
        }
    }

    private fun showReader() {
        owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        visible = true
    }

    private fun readerViewModel() = ViewModelProvider(requireNotNull(owner))["reader-$bookId", ReaderViewModel::class.java]

    private fun stopReader() {
        val current = owner ?: return
        var job: Job? = null
        instrumentation.runOnMainSync {
            job = runCatching { readerViewModel() }.getOrNull()?.viewModelScope?.coroutineContext?.get(Job)
            visible = false
        }
        try {
            compose.waitForIdle()
        } finally {
            instrumentation.runOnMainSync {
                current.viewModelStore.clear()
                owner = null
            }
            runBlocking { withTimeout(TIMEOUT_MS) { job?.cancelAndJoin() } }
        }
    }

    private fun awaitReader(expected: List<ReaderNote>) {
        val button = hasTestTag("reader-bookmark-button") and isEnabled() and
            SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(button).fetchSemanticsNodes().size == 1 }
        val vm = compose.runOnIdle { readerViewModel() }
        compose.waitUntil(TIMEOUT_MS) { vm.notes.value?.all == expected && vm.noteStyle.value != null }
        compose.onNode(button).assertIsDisplayed()
    }

    private fun touchGlyph(longPress: Boolean) {
        val body = compose.onNodeWithText(BODY, substring = true, useUnmergedTree = true)
        val layouts = mutableListOf<TextLayoutResult>()
        body.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val glyph = layout.getBoundingBox(layout.layoutInput.text.text.indexOf(GLYPH))
        val point = Offset(glyph.left + glyph.width * .3f, glyph.center.y)
        body.performTouchInput { if (longPress) longClick(point) else click(point) }
    }

    private fun awaitNote(text: String): ReaderNote = runBlocking {
        withTimeout(TIMEOUT_MS) {
            notes.observeNotes(bookId).first { it.singleOrNull()?.note == text }.single()
        }
    }

    private fun replaceNote(expected: String, replacement: String) {
        compose.onNodeWithTag(EDITOR).assertIsDisplayed()
        val input = compose.onNodeWithTag(INPUT)
        assertEquals(expected, input.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        input.performTextReplacement(replacement)
    }

    private fun closeEditor(label: String) {
        compose.onNodeWithText(label).performClick()
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithTag(EDITOR).fetchSemanticsNodes().isEmpty() }
        compose.waitForIdle()
    }

    private fun awaitText(text: String) {
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithText(text).fetchSemanticsNodes().size == 1 }
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    private fun openNoteCatalog() {
        if (compose.onAllNodesWithContentDescription("目录").fetchSemanticsNodes().isEmpty()) {
            // 阅读器忽略早于入场的点击，使用系统时钟向 Activity 派发菜单区点击。
            compose.runOnIdle {
                val view = compose.activity.window.decorView
                val time = SystemClock.uptimeMillis()
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(time, time, action, view.width / 2f, view.height / 2f, 0)
                    try { compose.activity.dispatchTouchEvent(event) } finally { event.recycle() }
                }
            }
        }
        compose.onNodeWithContentDescription("目录").performClick()
        compose.onNodeWithText("笔记").performClick().assertIsSelected()
    }

    // 复用生产委托，避免为同一份 settings.preferences_pb 创建第二个 DataStore。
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

    private companion object {
        const val BODY = "雨过天晴，灯火如初。"
        const val GLYPH = "晴"
        const val EDITOR = "reader-note-editor"
        const val INPUT = "reader-note-input"
        const val TIMEOUT_MS = 15_000L
    }
}
