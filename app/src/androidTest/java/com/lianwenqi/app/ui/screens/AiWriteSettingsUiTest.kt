package com.lianwenqi.app.ui.screens

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.appContainer
import com.lianwenqi.app.data.GeneratedContentWriteMode
import com.lianwenqi.app.data.Prefs
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.ui.appViewModel
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import com.lianwenqi.app.util.TextTool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AiWriteSettingsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun editorWritesToAnEmptyChapterAsksBeforeReplacingAndKeepsUndo() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName != "com.lianwenqi.app") { "Run in an isolated test application" }
        val books = context.appContainer.bookRepository
        val prefs = context.appContainer.prefs
        val getter = Class.forName("com.lianwenqi.app.data.PrefsKt")
            .getDeclaredMethod("getDataStore", Context::class.java).apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val store = getter.invoke(null, context) as DataStore<Preferences>
        val original = store.data.first()
        val bookId = books.createBook("正文自动写入测试", "", null, 0, "第%n卷", "第%n章")
        val chat = context.appContainer.chatRepository
        val sid = chat.createSession("正文自动写入测试", bookId, null)
        val activeSession = MutableStateFlow<Long?>(sid)
        val show = mutableStateOf(true)
        try {
            val id = books.getChapters(bookId).first().id
            val other = books.createChapter(bookId)
            prefs.setAutoWriteGeneratedContent(true)
            prefs.setAutoOverwriteChapterContent(false)
            prefs.setFilterAiMarkdown(true)
            val format = prefs.format.first()
            lateinit var writes: GeneratedContentWrites
            compose.setContent {
                if (show.value) LianWenQiTheme(darkTheme = false) {
                    val editor = appViewModel(key = "editor-$bookId-$id") { ChapterEditorViewModel(it, bookId, id) }
                    writes = editor.contentWrites
                    ChapterEditorScreen(bookId, id, {}, { _, _ -> }, {})
                }
            }
            compose.waitForIdle()
            compose.waitUntil(10_000) { writes.editor?.chapterId == id }
            suspend fun generate(raw: String, target: Long = id) = withContext(Dispatchers.Main) {
                val userId = chat.addMessage(sid, ChatRole.USER, "生成正文", chapterId = target)
                writes.generated(ChapterGenerationTarget(sid, bookId, target, userId), activeSession, raw)
            }
            suspend fun awaitText(text: String) {
                val expected = TextTool.oneKeyFormat(text, format)
                withTimeout(10_000) { books.observeChapter(id).first { it?.content == expected } }
                compose.runOnIdle { assertEquals(expected, writes.editor?.content?.invoke()) }
            }
            generate("**第一稿**")
            awaitText("第一稿")
            generate("取消的版本")
            compose.onNodeWithTag("chapter-overwrite-dialog").assertExists()
            compose.onNodeWithText("取消").performClick()
            awaitText("第一稿")
            generate("第二稿")
            compose.onNodeWithText("覆盖并排版").performClick()
            awaitText("第二稿")
            prefs.setAutoOverwriteChapterContent(true)
            generate("第三稿")
            compose.onNodeWithTag("chapter-overwrite-dialog").assertDoesNotExist()
            awaitText("第三稿")
            compose.onNodeWithContentDescription("撤回").performClick()
            awaitText("第二稿")
            generate("另一章", other)
            assertEquals(TextTool.oneKeyFormat("另一章", format), books.getChapter(other)!!.content)
            awaitText("第二稿")
            // 确认弹窗出现后切换会话或解除书籍绑定，旧确认不能再覆盖编辑器中的第二稿。
            prefs.setAutoOverwriteChapterContent(false)
            generate("切换前的旧稿")
            withContext(Dispatchers.Main) {
                activeSession.value = null
                writes.confirm(checkNotNull(writes.pending))
                activeSession.value = sid
            }
            awaitText("第二稿")
            generate("换绑前的旧稿")
            chat.updateSession(checkNotNull(chat.getSession(sid)).copy(bookId = null))
            withContext(Dispatchers.Main) { writes.confirm(checkNotNull(writes.pending)) }
            awaitText("第二稿")
        } finally {
            compose.runOnIdle { show.value = false }
            compose.waitForIdle()
            chat.deleteSession(sid)
            books.deleteBook(bookId)
            store.updateData { original }
        }
        Unit
    }

    @Test
    fun overwriteIsRememberedButOnlyAvailableWithAutomaticWriting() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = Prefs(context)
        // Reuse the production store so the test can restore originally absent keys, too.
        val getter = Class.forName("com.lianwenqi.app.data.PrefsKt")
            .getDeclaredMethod("getDataStore", Context::class.java).apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val store = getter.invoke(null, context) as DataStore<Preferences>
        val keys = listOf(booleanPreferencesKey("auto_write_generated_content"),
            booleanPreferencesKey("auto_overwrite_chapter_content"))
        val original = runBlocking { store.data.first() }
        try {
            runBlocking {
                store.edit { values -> keys.forEach { values.remove(it) } }
                assertFalse(prefs.autoWriteGeneratedContent.first())
                assertFalse(prefs.autoOverwriteChapterContent.first())
            }
            compose.setContent { LianWenQiTheme(darkTheme = false) { AiToolsScreen(onBack = {}) } }
            compose.onNodeWithText("写入设置").performScrollTo().performClick()
            compose.onNodeWithContentDescription("过滤 Markdown 格式字符").assertExists()
            val write = compose.onNodeWithContentDescription("生成正文后自动写入")
            val overwrite = compose.onNodeWithContentDescription("自动覆盖已有正文")
            overwrite.assertDoesNotExist()
            write.performScrollTo().assertIsOff().performClick()
            compose.waitUntil(5_000) { runCatching { overwrite.assertIsOff() }.isSuccess }
            compose.onNodeWithText("包括手动修改的内容", substring = true).assertExists()
            overwrite.performScrollTo().performClick()
            compose.waitUntil(5_000) { runCatching { overwrite.assertIsOn() }.isSuccess }
            assertEquals(GeneratedContentWriteMode.from(true, true),
                runBlocking { Prefs(context).generatedContentWriteMode.first() })

            write.performScrollTo().performClick()
            compose.waitUntil(5_000) { runCatching { overwrite.assertDoesNotExist() }.isSuccess }
            runBlocking {
                assertTrue(prefs.autoOverwriteChapterContent.first())
                assertEquals(GeneratedContentWriteMode.from(false, false), prefs.generatedContentWriteMode.first())
            }
            write.performScrollTo().performClick()
            compose.waitUntil(5_000) { runCatching { overwrite.assertIsOn() }.isSuccess }
        } finally {
            runBlocking {
                store.edit { values ->
                    keys.forEach { key ->
                        val old = original[key]
                        if (old == null) values.remove(key) else values[key] = old
                    }
                }
            }
        }
    }
}
