package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.sun.net.httpserver.HttpServer
import java.awt.Container
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.JButton
import javax.swing.JToggleButton
import javax.swing.SwingUtilities
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BodyWriteSettingsTest {
    @get:Rule val temp = TemporaryFolder()

    private fun Container.buttons(): Sequence<JButton> = sequence {
        for (child in components) {
            if (child is JButton) yield(child)
            if (child is Container) yieldAll(child.buttons())
        }
    }

    @Test fun optionsDefaultOffAndPersistIndependentlyOfToolSelection() {
        assertEquals(BodyWriteSettings(false, false), Json.decodeFromString<ShelfState>("{}").bodyWriteSettings)
        val root = temp.newFolder().toPath()
        Library.open(root).use { library ->
            SwingUtilities.invokeAndWait {
                setupUi()
                val data = library.shelfData
                data.update { it.copy(chatTools = setOf(CHAPTERS)) }
                val section = bodyWriteSettingsSection(data, studioColors())
                val (write, overwrite) = section.components.filterIsInstance<JToggleButton>()
                assertFalse(write.isSelected)
                assertFalse(overwrite.isVisible)
                write.doClick(0)
                assertTrue(overwrite.isVisible)
                assertFalse(overwrite.isSelected)
                overwrite.doClick(0)
                write.doClick(0)
                assertFalse(overwrite.isVisible)
                assertFalse(data.state.bodyWriteSettings.canWriteDirectly(""))
                write.doClick(0)
                assertTrue(overwrite.isSelected)
            }
        }
        Library.open(root).use { library ->
            assertEquals(BodyWriteSettings(true, true), library.shelfData.state.bodyWriteSettings)
            assertEquals(setOf(CHAPTERS), library.shelfData.state.chatTools)
        }
    }

    @Test fun confirmUsesTheLatestManuscriptAndWritingToAnotherChapterKeepsCurrentEdits() = SwingUtilities.invokeAndWait {
        setupUi()
        val chapter = DraftChapter(title = "第一章", summary = "梗概")
        val next = DraftChapter(title = "第二章", order = 1)
        val book = BookDraft(title = "新书", chapters = listOf(chapter, next))
        val target = AssistantTarget(book.id, chapter.id, chapter.content, chapter.summary)
        val ask = BodyWriteSettings(true, false)
        val direct = BodyWriteSettings(true, true)
        val editor = EditorPanel {}.apply { open(book) }
        try {
            editor.appendToChapter("手动修改")
            assertNull(editor.writeGeneratedBody(target, "生成", ask) { assertEquals("手动修改", it.content); false })
            assertEquals("手动修改", editor.activeChapter()?.content)
            assertNull(editor.writeGeneratedBody(target, "  ", direct) { error("不应询问") })
            assertNull(editor.writeGeneratedBody(target, "生成", BodyWriteSettings(false, true)) { error("不应询问") })
            editor.writeGeneratedBody(target, "生成", ask) { it.id == chapter.id }
            assertEquals("生成", editor.activeChapter()?.content?.trim())
            editor.buttons().first { it.text == "撤销" }.doClick(0)
            assertEquals("手动修改", editor.activeChapter()?.content)
            editor.navigateChapter(1)
            editor.appendToChapter("第二章未保存内容")
            editor.writeGeneratedBody(target, "替换整章", direct) { error("不应询问") }
            assertEquals("第二章未保存内容", editor.activeChapter()?.content)
            val first = editor.currentBook()!!.chapters.first()
            assertEquals("替换整章", first.content.trim())
            assertEquals(chapter.summary, first.summary)
            editor.buttons().first { it.text == "撤销" }.doClick(0)
            assertEquals(next, editor.activeChapter())
            assertNull(editor.writeGeneratedBody(target.copy(bookId = "other"), "越界", direct) { error("不应询问") })
        } finally { editor.disposeEditor() }
    }

    @Test fun onlyCompleteBodyGenerationsAndRegenerationsWriteAndKeepChatVariants() {
        val root = temp.newFolder().toPath()
        val chapter = DraftChapter(title = "第一章", summary = "原梗概")
        val book = BookDraft(title = "书", chapters = listOf(chapter))
        val count = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { call ->
            call.requestBody.use { it.readBytes() }
            val index = count.incrementAndGet()
            val finish = if (index == 5) "length" else "stop"
            val bytes = """{"choices":[{"message":{"content":"回答$index"},"finish_reason":"$finish"}]}""".toByteArray()
            call.sendResponseHeaders(200, bytes.size.toLong())
            call.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            Library.open(root).use { library ->
                library.save(book)
                library.shelfData.update { it.copy(bodyWriteSettings = BodyWriteSettings(true, false)) }
                val model = SessionModel(root).apply {
                    name = "本机模拟"; base = "http://127.0.0.1:${server.address.port}/v1"; streaming = false; antiTruncation = false
                }
                lateinit var editor: EditorPanel
                lateinit var panel: AssistantPanel
                SwingUtilities.invokeAndWait {
                    setupUi()
                    editor = EditorPanel {}.apply {
                        libraryRoot = root
                        open(book)
                        saveAfterWrite = { library.save(currentBook()!!); true }
                    }
                    panel = AssistantPanel(editor, model, library.shelfData)
                }
                fun send(name: String) {
                    SwingUtilities.invokeAndWait {
                        if (name == "send") panel.presetPrompt("讨论一下")
                        panel.buttons().first { it.name == "assistant.$name" }.doClick(0)
                    }
                    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                    var done = false
                    while (!done && System.nanoTime() < deadline) {
                        SwingUtilities.invokeAndWait { done = !panel.hasActiveRequest }
                        if (!done) Thread.sleep(20)
                    }
                    assertTrue(name, done)
                }
                try {
                    send("body")
                    assertEquals("回答1", library.shelf().single().chapters.single().content.trim())
                    library.shelfData.update { it.copy(bodyWriteSettings = BodyWriteSettings(true, true)) }
                    val first = AssistantStore(root, book.id).load().sessions.single().turns.single()
                    send("refresh.${first.id}")
                    send("send")
                    send("summary")
                    send("body")
                    val saved = library.shelf().single().chapters.single()
                    assertEquals("回答2", saved.content.trim())
                    assertEquals(chapter.summary, saved.summary)
                    val turns = AssistantStore(root, book.id).load().sessions.single().turns
                    assertEquals(listOf("回答1", "回答2"), turns.first().variants)
                    assertEquals(saved.content, turns.first().sourceContent)
                    assertEquals(listOf("正文", "聊天", "梗概", "正文"), turns.map { it.mode })
                    assertTrue(turns.last().interrupted)
                } finally { SwingUtilities.invokeAndWait { panel.cancel(); editor.disposeEditor() } }
            }
        } finally { server.stop(0) }
    }
}
