package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.sun.net.httpserver.HttpServer
import java.awt.Component
import java.awt.Container
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.swing.*
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AssistantGenerationTest {
    @get:Rule val temp = TemporaryFolder()
    private fun Container.descendants(): Sequence<Component> = sequence {
        for (c in components) { yield(c); if (c is Container) yieldAll(c.descendants()) }
    }

    @Test fun summaryTagsStyleAndBodyRunInOrderAndNeverWriteToTheNextChapter() {
        val root = temp.newFolder().toPath()
        val a = DraftChapter(title = "甲", summary = "旧梗概", content = "保留的原稿")
        val b = DraftChapter(title = "乙", content = "第二章原文", order = 1)
        val book = BookDraft(title = "测试书", chapters = listOf(a, b))
        val requests = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val ready = CountDownLatch(1)
        val respond = CountDownLatch(1)
        server.createContext("/v1/chat/completions") { call ->
            requests += call.requestBody.bufferedReader().use { it.readText() }
            val reply = when (requests.size) {
                1 -> "旧街忽然停电。"
                2 -> """[{"段":1,"标签":["悬疑"]}]"""
                else -> {
                    ready.countDown()
                    respond.await(10, TimeUnit.SECONDS)
                    "仅作为候选的小说正文。"
                }
            }
            val message = JsonObject(mapOf("content" to JsonPrimitive(reply)))
            val bytes = """{"choices":[{"message":$message,"finish_reason":"stop"}]}""".toByteArray()
            call.sendResponseHeaders(200, bytes.size.toLong())
            call.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            Library.open(root).use { library ->
                library.save(book)
                AssistantStyles(root).save(StyleSampleLibrary(tags = listOf("悬疑"), samples = listOf(
                    StyleSample(profile = "风格", title = "暗夜", text = "紧张样本", tags = listOf("悬疑")),
                    StyleSample(profile = "风格", title = "午后", text = "悠闲样本", tags = listOf("舒缓")))))
                AssistantStore(root, book.id).save(AssistantBookData(policy = AssistantPromptPolicy(analyzeTags = true)))
                val model = SessionModel(root).apply {
                    name = "本机模拟"; base = "http://127.0.0.1:${server.address.port}/v1"; streaming = false; automaticSummary = true
                }
                lateinit var editor: EditorPanel
                lateinit var assistant: AssistantPanel
                fun button(text: String) = assistant.descendants().filterIsInstance<JButton>().first { it.text == text }
                SwingUtilities.invokeAndWait {
                    setupUi()
                    editor = EditorPanel { fail("发送或切章不应写入正文") }.apply { libraryRoot = root; open(book) }
                    assistant = AssistantPanel(editor, model, library.shelfData, binding = { ShelfMeta(style = "风格") })
                    button("正文").doClick(0)
                }
                assertTrue(ready.await(12, TimeUnit.SECONDS))
                SwingUtilities.invokeAndWait { editor.navigateChapter(1) }
                respond.countDown()
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                var done = false
                while (!done && System.nanoTime() < deadline) {
                    SwingUtilities.invokeAndWait { done = assistant.descendants().filterIsInstance<JButton>().any { it.text == "发送" } }
                    if (!done) Thread.sleep(25)
                }
                assertTrue(done)
                assertEquals(3, requests.size)
                assertTrue(requests[1].contains("旧街忽然停电"))
                assertTrue(requests[2].contains("紧张样本"))
                assertFalse(requests[2].contains("悠闲样本"))
                assertFalse(requests.any { it.contains(b.content) })
                SwingUtilities.invokeAndWait {
                    assertEquals(b.id, editor.activeChapter()?.id)
                    assertTrue(assistant.descendants().filterIsInstance<JButton>().none { it.text == "追加到正文" && it.isEnabled })
                    assertEquals(b.content, editor.activeChapter()?.content)
                    editor.disposeEditor()
                }
                val turns = AssistantStore(root, book.id).load().sessions.single().turns
                assertEquals(listOf("梗概", "正文"), turns.map { it.mode })
                assertTrue(turns.all { it.chapterId == a.id && it.request.isNotBlank() })
            }
        } finally {
            respond.countDown()
            server.stop(0)
        }
    }
}
