package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.sun.net.httpserver.HttpServer
import java.awt.Container
import java.awt.GraphicsEnvironment
import java.net.InetSocketAddress
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import javax.swing.JButton
import javax.swing.JDialog
import javax.swing.SwingUtilities
import org.junit.Assert.*
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EditorLifecycleTest {
    @get:Rule val temp = TemporaryFolder()
    private val first = DraftChapter(title = "第一章", summary = "开篇")
    private val second = DraftChapter(title = "第二章", order = 1)
    private val book = BookDraft(title = "书稿", chapters = listOf(first, second))
    private val settings = BodyWriteSettings(enabled = true, overwrite = false)
    private val target = AssistantTarget(book.id, first.id, first.content, first.summary)

    private fun <T> ui(action: () -> T): T = FutureTask(Callable { action() })
        .also { SwingUtilities.invokeLater(it) }.get(15, TimeUnit.SECONDS)

    private fun Container.buttons(): Sequence<JButton> = sequence {
        for (child in components) {
            if (child is JButton) yield(child)
            if (child is Container) yieldAll(child.buttons())
        }
    }

    // Keep the production window's fields and navigation methods private.
    private fun MainWindow.readField(name: String) = javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this)
    private fun MainWindow.call(name: String, vararg args: Any) = javaClass.declaredMethods
        .single { it.name == name && it.parameterCount == args.size }.apply { isAccessible = true }.invoke(this, *args)
    private val MainWindow.editorPanel get() = readField("editor") as EditorPanel
    private val MainWindow.assistantPanel get() = readField("assistant") as AssistantPanel

    @Test fun pausedOrDisposedEditorDoesNotAcceptLateReplies() = SwingUtilities.invokeAndWait {
        setupUi()
        val changes = mutableListOf<BookDraft>()
        val editor = EditorPanel { changes += it }
        editor.open(book)
        editor.pauseEditor()
        assertNull(editor.writeGeneratedBody(target, "迟到的新稿", settings) { error("不应询问") })
        editor.open(book)
        editor.appendToChapter("刚写的内容")
        editor.disposeEditor()
        assertNull(editor.writeGeneratedBody(target, "迟到的新稿", settings.copy(overwrite = true)) { error("不应询问") })
        assertEquals("刚写的内容", changes.single().chapters.first().content.trim())
    }

    @Test fun returningFromPreviewNavigatesWithinTheLatestDraft() = SwingUtilities.invokeAndWait {
        setupUi()
        val editor = EditorPanel {}.apply { open(book) }
        try {
            val preview = BookPreview(book, {}, first.id, editor::selectChapter)
            assertNotNull(editor.writeGeneratedBody(target, "模拟生成稿", settings) { error("不应询问") })
            preview.buttons().first { it.text == "下一章" }.doClick(0)
            preview.buttons().first { it.text == "进入详情" }.doClick(0)
            assertEquals(second.id, editor.activeChapter()?.id)
            editor.appendToChapter("手写稿")
            assertEquals(listOf("模拟生成稿", "手写稿"), editor.currentBook()!!.chapters.map { it.content.trim() })
        } finally { editor.disposeEditor() }
    }

    private fun withWindow(scenario: (MainWindow, Library) -> Unit): BookDraft {
        assumeFalse(GraphicsEnvironment.isHeadless())
        val root = temp.newFolder().toPath()
        Library.open(root).use { library ->
            library.save(book)
            library.shelfData.update { it.copy(bodyWriteSettings = settings) }
            val window = ui { setupUi(); MainWindow(library).apply { setLocation(-4000, -3000) } }
            try { scenario(window, library) } finally {
                ui {
                    window.ownedWindows.forEach { it.dispose() }
                    window.call("exitApplication")
                    setupUi()
                }
            }
        }
        return Library.open(root).use { it.shelf().single() }
    }

    private fun delayedReply(scenario: (MainWindow, Library, CountDownLatch) -> Unit) = withWindow { window, library ->
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { call ->
            try {
                call.requestBody.use { it.readBytes() }
                started.countDown()
                check(release.await(25, TimeUnit.SECONDS))
                val response = """{"choices":[{"message":{"content":"模拟生成稿"},"finish_reason":"stop"}]}""".toByteArray()
                call.sendResponseHeaders(200, response.size.toLong())
                call.responseBody.use { it.write(response) }
            } finally { call.close(); finished.countDown() }
        }
        server.start()
        try {
            ui {
                (window.readField("config") as SessionModel).apply {
                    name = "本地模拟"
                    base = "http://127.0.0.1:${server.address.port}/v1"
                    streaming = false
                    antiTruncation = false
                }
                window.call("openBook", book, first.id)
                window.call("toggleAssistant")
                window.assistantPanel.buttons().first { it.name == "assistant.body" }.doClick(0)
            }
            assertTrue("未收到模拟请求", started.await(10, TimeUnit.SECONDS))
            scenario(window, library, release)
            assertTrue("模拟请求未结束", finished.await(10, TimeUnit.SECONDS))
        } finally { release.countDown(); server.stop(0) }
    }

    @Test fun switchingThemeCancelsOldGenerationBeforeSavingNewEdits() {
        val saved = delayedReply { window, library, release ->
            ui {
                val old = window.assistantPanel
                old.openFullScreen()
                assertTrue(old.hasActiveRequest)
                old.buttons().first { it.toolTipText == "切换明暗模式" }.doClick(0)
                assertNotSame(old, window.assistantPanel)
                assertFalse(old.hasActiveRequest)
                assertTrue(AssistantStore(library.root, book.id).load().sessions.single().turns.single().interrupted)
                window.assistantPanel.buttons().first { it.text == "返回编辑器" }.doClick(0)
                window.editorPanel.appendToChapter("新手写稿")
                assertEquals(true, window.call("flush"))
            }
            release.countDown()
        }
        assertEquals("新手写稿", saved.chapters.first().content.trim())
    }

    @Test fun enteringDetailsAfterGenerationDuringModalPreviewPreservesBothChaptersOnDisk() {
        val saved = delayedReply { window, library, release ->
            SwingUtilities.invokeLater { window.editorPanel.previewChapter() }
            val preview = ui { window.ownedWindows.filterIsInstance<JDialog>().single { it.isShowing && it.title == "章节预览" } }
            release.countDown()
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (ui { window.assistantPanel.hasActiveRequest } && System.nanoTime() < deadline) Thread.sleep(20)
            ui {
                assertFalse(window.assistantPanel.hasActiveRequest)
                assertEquals("模拟生成稿", library.shelf().single().chapters.first().content.trim())
                preview.buttons().first { it.text == "下一章" }.doClick(0)
                preview.buttons().first { it.text == "进入详情" }.doClick(0)
                assertEquals(second.id, window.editorPanel.activeChapter()?.id)
                window.editorPanel.appendToChapter("手写稿")
                assertEquals(true, window.call("flush"))
            }
        }
        assertEquals(listOf("模拟生成稿", "手写稿"), saved.chapters.map { it.content.trim() })
    }

    @Test fun shelfPreviewUsesTheSyncedRevisionWhenOpeningTheEditor() {
        val saved = withWindow { window, library ->
            ui {
                window.call("preview", book)
                library.save(book.copy(chapters = listOf(first.copy(content = "同步稿"), second)), book, sync = true)
                window.buttons().first { it.text == "进入详情" }.doClick(0)
                window.editorPanel.appendToChapter("续写")
                assertEquals(true, window.call("flush"))
            }
        }
        assertEquals("同步稿续写", saved.chapters.first().content.trim())
    }
}
