package com.lianwenqi.app.ui.screens

import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.LianWenQiApplication
import com.lianwenqi.app.agent.ui.AgentChatMode
import com.lianwenqi.app.data.BackupPreference
import com.lianwenqi.app.data.Prefs
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.Prompt
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.ProviderKey
import com.lianwenqi.app.ui.appViewModel
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okio.buffer
import okio.source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 仅在空白隔离包运行，用回环服务核对两处按钮实际发出的内容。 */
@RunWith(AndroidJUnit4::class)
class PinnedQuickPromptUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun bothEntrancesSendOnlyThePinAndLongPressStillInserts() = runBlocking<Unit> {
        val app = ApplicationProvider.getApplicationContext<LianWenQiApplication>()
        assumeTrue(app.packageName != "com.lianwenqi.app")
        val container = app.container
        val prefs = container.prefs
        val config = container.configRepository
        val chats = container.chatRepository
        assumeTrue(config.getProviders().isEmpty() && prefs.pinnedQuickPromptId.first() == null)
        val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        val server = ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 15_000 }
        val file = File.createTempFile("draft", ".txt", app.cacheDir).apply { writeText("待发附件正文") }
        val prompt = Prompt(title = "接着写", content = "继续")
        val id = container.database.promptDao().insert(prompt)
        val other = container.database.promptDao().insert(Prompt(title = "备选", content = "只填入输入框"))
        var providerId = 0L
        var bookId = 0L
        var sid = 0L
        try {
            providerId = config.saveProvider(Provider(name = "fixture", baseUrl = "http://127.0.0.1:${server.localPort}/v1"))
            val key = config.saveProviderKey(ProviderKey(providerId = providerId, apiKey = "fixture-only"))
            val model = config.saveModel(AiModel(providerId = providerId, providerKeyId = key, name = "fixture"))
            prefs.setActiveModelId(model)
            bookId = container.bookRepository.createBook("固定词测试", "", null, 0, "第%n卷", "第%n章", aiModelId = model)
            val chapter = container.bookRepository.getChapters(bookId).first().id
            sid = chats.createSession("测试", bookId, model)
            val original = chats.addMessage(sid, ChatRole.USER, "原消息")
            val oldMessage = requireNotNull(chats.getMessage(original))
            var drawer by mutableStateOf(false)
            lateinit var main: AiChatViewModel
            compose.setContent {
                CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                    LianWenQiTheme(darkTheme = false) {
                        if (drawer) {
                            AiAssistantDrawer(true, bookId, chapter, {}, {}, {}, {}, {}, {}, { _, _ -> })
                        } else {
                            main = appViewModel(key = "ai-main") { AiChatViewModel(it) }
                            NormalAiChatScreen(null, AgentChatMode.NORMAL, {}, main)
                        }
                    }
                }
            }
            compose.runOnIdle { main.openSession(sid) }
            compose.waitUntil(10_000) { main.quickPrompts.value.items.any { it.id == id } && main.activeModelId.value == model }
            compose.onNodeWithContentDescription("常用提示词").performClick()
            compose.onNodeWithText("备选").performClick()
            assertEquals("只填入输入框", main.input.value)
            prefs.togglePinnedQuickPrompt(other)
            prefs.togglePinnedQuickPrompt(id)
            assertTrue(prefs.exportSettings().none { it.key == "pinned_quick_prompt_id" })
            prefs.importSettings(listOf(BackupPreference("pinned_quick_prompt_id", "long", "$other")))
            assertEquals(id, Prefs(app).pinnedQuickPromptId.first())
            val button = "发送快捷提示词：接着写"
            fun waitForButton(label: String) = compose.waitUntil(10_000) {
                compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty()
            }
            waitForButton(button)
            val attach = compose.runOnIdle {
                main.beginEditUserMessage(oldMessage)
                main.input.value = "未发草稿"
                main.attachFile(Uri.fromFile(file), file.name)
            }
            attach.join()
            val attachment = main.pendingAttachments.value.single()
            compose.onNodeWithContentDescription(button).performTouchInput { longClick() }
            compose.onNodeWithText("备选").performClick()
            assertEquals("未发草稿\n只填入输入框", main.input.value)
            assertEquals(1, chats.getMessages(sid).size)
            compose.onNodeWithContentDescription(button).performTouchInput { click() }
            compose.onNodeWithTag("quick-prompt-panel").assertDoesNotExist()
            val request = reply(server)
            assertTrue(request.contains("继续"))
            assertFalse(request.contains("未发草稿") || request.contains("待发附件正文"))
            withTimeout(10_000) { main.sending.first { !it } }
            assertEquals(original, main.editingUserMessageId.value)
            assertEquals("未发草稿\n只填入输入框", main.input.value)
            assertEquals(listOf(attachment), main.pendingAttachments.value)
            assertTrue(chats.getMessages(sid).single { it.content == "继续" }.attachments.isEmpty())
            compose.runOnIdle { main.removeAttachment(attachment); drawer = true }
            waitForButton(button)
            compose.onNodeWithContentDescription(button).performScrollTo().performTouchInput { longClick() }
            compose.onNodeWithContentDescription("收起快捷提示词").performClick()
            config.savePrompt(prompt.copy(id = id, title = "新标题", content = "新的续写要求"))
            waitForButton("发送快捷提示词：新标题")
            compose.onNodeWithContentDescription("发送快捷提示词：新标题").performTouchInput { click() }
            assertTrue(reply(server).contains("新的续写要求"))
            val messages = withTimeout(10_000) { chats.observeMessages(sid).first { rows -> rows.count { it.role == ChatRole.ASSISTANT } == 2 } }
            assertEquals(listOf("原消息", "继续", "新的续写要求"), messages.filter { it.role == ChatRole.USER }.map { it.content })
            config.deletePrompt(id)
            assertEquals(null, prefs.pinnedQuickPromptId.first())
            waitForButton("快捷提示词")
            compose.onNodeWithContentDescription("快捷提示词").performClick()
            compose.onNodeWithTag("quick-prompt-panel").assertExists()
        } finally {
            server.close()
            compose.runOnIdle { owner.viewModelStore.clear() }
            file.delete()
            config.deletePrompt(id)
            config.deletePrompt(other)
            if (sid != 0L) chats.deleteSession(sid)
            if (bookId != 0L) container.bookRepository.deleteBook(bookId)
            if (providerId != 0L) config.deleteProvider(providerId)
        }
    }

    private fun reply(server: ServerSocket): String = server.accept().use { socket ->
        socket.soTimeout = 10_000
        val source = socket.source().buffer()
        val headers = generateSequence { source.readUtf8LineStrict() }.takeWhile { it.isNotEmpty() }
        val length = headers.toList().single { it.startsWith("Content-Length:", true) }.substringAfter(':').trim().toLong()
        val request = source.readUtf8(length)
        val response = "data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"ok\"}}]}\n\ndata: [DONE]\n\n"
        socket.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\n" +
            "Content-Length: ${response.length}\r\nConnection: close\r\n\r\n$response").toByteArray())
        request
    }
}
