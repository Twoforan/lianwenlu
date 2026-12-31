package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftOutline
import com.sun.net.httpserver.HttpServer
import java.awt.Component
import java.awt.Container
import java.awt.GraphicsEnvironment
import java.awt.Window
import java.awt.datatransfer.StringSelection
import java.awt.image.BufferedImage
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.swing.AbstractButton
import javax.swing.JDialog
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JList
import javax.swing.JOptionPane
import javax.swing.SwingUtilities
import javax.swing.TransferHandler
import javax.swing.text.JTextComponent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RevisionWorkspaceTest {
    @get:Rule val temp = TemporaryFolder()
    private val root by lazy { temp.newFolder().toPath() }
    private val book = BookDraft(title = "夜渡", chapters = listOf(DraftChapter(title = "第一章", content = "未经选择的章节正文")),
        outlines = listOf(DraftOutline(category = "CHARACTER", title = "江引", content = "渡口的船主")))
    private val session = AssistantSession(referenceId = book.id,
        turns = listOf(AssistantTurn(prompt = "自动模式旧提问", variants = listOf("自动模式旧回答"))))
    private val requests = CopyOnWriteArrayList<JsonObject>()
    private val received = CountDownLatch(1)
    private val release = CountDownLatch(1)
    private lateinit var panel: AssistantPanel

    private fun Container.children(): Sequence<Component> = sequence {
        for (child in components) {
            yield(child)
            if (child is Container) yieldAll(child.children())
        }
    }

    private fun button(name: String) = panel.children().filterIsInstance<AbstractButton>().single { it.name == name }
    private fun visible(name: String) = panel.children().any { component ->
        component.name == name && generateSequence(component) { it.parent }.all { it.isVisible }
    }
    private fun agentData() = AssistantStore(root, null, agent = true).load()

    private fun withWorkspace(rule: String = "核对人物职业", test: (Library) -> Unit) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            exchange.use {
                requests += Json.parseToJsonElement(it.requestBody.readBytes().decodeToString()).jsonObject
                received.countDown()
                if (!release.await(15, TimeUnit.SECONDS)) return@use
                val result = if (requests.size == 1) """{"version":1,"changes":[{"op":"UPDATE","targetId":1,
                    "addFields":[{"name":"职业","value":"船主"}],"reason":"整理身份","evidence":["o1"]}],"conflicts":[]}"""
                else "普通聊天回复"
                val bytes = """{"choices":[{"finish_reason":"stop","message":{"content":${JsonPrimitive(result)}}}]}""".encodeToByteArray()
                it.sendResponseHeaders(200, bytes.size.toLong())
                it.responseBody.write(bytes)
            }
        }
        server.start()
        try {
            Library.open(root).use { library ->
                library.save(book)
                AssistantStore(root, null, agent = true).save(AssistantBookData(sessions = listOf(session),
                    rules = mapOf("r" to rule), writePolicy = AgentWritePolicy.AUTO_ALLOW_NORMAL))
                val model = SessionModel(root).apply {
                    name = "本机测试模型"
                    base = "http://127.0.0.1:${server.address.port}/v1"
                    streaming = false
                }
                SwingUtilities.invokeAndWait {
                    setupUi()
                    panel = AssistantPanel(null, model, library.shelfData, library = library)
                    assertFalse(visible("agent.revision"))
                    button("chat.mode").doClick(0)
                    assertTrue(visible("agent.revision"))
                    button("agent.revision").doClick(0)
                    assertTrue(visible("agent.revision.estimate"))
                    assertTrue(visible("agent.revision.scope"))
                    assertTrue(visible("agent.revision.journal"))
                    assertTrue(agentData().sessions.single().revisionMode)
                    assertTrue(requests.isEmpty())
                }
                try { test(library) } finally { SwingUtilities.invokeAndWait { panel.cancel() } }
            }
        } finally {
            release.countDown()
            server.stop(0)
        }
    }

    private fun awaitIdle() {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12)
        while (System.nanoTime() < deadline) {
            var idle = false
            SwingUtilities.invokeAndWait { idle = !panel.hasActiveRequest }
            if (idle) return
            Thread.sleep(20)
        }
        fail("助手任务未结束")
    }

    @Test fun impossibleBudgetRetainsComposerAndDoesNotCreateAnUnusableTask() = withWorkspace("甲".repeat(501000)) { library ->
        SwingUtilities.invokeAndWait {
            panel.presetPrompt("核对旧大纲")
            button("assistant.send").doClick(0)
        }
        awaitIdle()
        SwingUtilities.invokeAndWait {
            val status = panel.children().single { it.name == "assistant.status" } as JLabel
            assertTrue(status.text, "缩小范围" in status.text)
            assertEquals("核对旧大纲", (panel.children().single { it.name == "assistant.prompt" } as JTextComponent).text)
        }
        assertTrue(requests.isEmpty())
        assertEquals(session.turns, agentData().sessions.single().turns)
        assertEquals(book, library.shelf().single())
    }

    @Test fun automaticModeDoesNotReplayPlanInstructionsAsGeneralToolHistory() = withWorkspace {
        release.countDown()
        SwingUtilities.invokeAndWait {
            panel.presetPrompt("整理大纲，核对计划专属标记")
            button("assistant.send").doClick(0)
        }
        awaitIdle()
        SwingUtilities.invokeAndWait {
            button("agent.revision").doClick(0)
            assertFalse(visible("agent.revision.estimate"))
            panel.presetPrompt("自动模式新提问")
            button("assistant.send").doClick(0)
        }
        awaitIdle()
        assertEquals(2, requests.size)
        val auto = requests.last().toString()
        assertTrue("自动模式旧提问" in auto && "自动模式新提问" in auto)
        assertFalse("计划专属标记" in auto || "待审核，尚未写入" in auto)
        assertTrue("tools" in requests.last())
    }

    private fun awaitDialog(owner: Window, title: String): JDialog {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(12)
        while (System.nanoTime() < end) {
            var dialog: JDialog? = null
            SwingUtilities.invokeAndWait {
                dialog = owner.ownedWindows.filterIsInstance<JDialog>().firstOrNull { it.isShowing && it.title.startsWith(title) }
            }
            dialog?.let { return it }
            Thread.sleep(20)
        }
        error("未打开窗口：$title")
    }

    private fun Component.capture(name: String) {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        image.createGraphics().apply { printAll(this); dispose() }
        javax.imageio.ImageIO.write(image, "png", File("build/revision-$name.png"))
    }

    @Test fun switchingBooksDoesNotSilentlyCarryAPastedNovelToAnotherPlan() = withWorkspace { library ->
        org.junit.Assume.assumeFalse(GraphicsEnvironment.isHeadless())
        val next = newBook("远山")
        library.save(next)
        lateinit var frame: JFrame
        fun chooseNext(decision: String) {
            SwingUtilities.invokeLater { button("chat.book").doClick(0) }
            val picker = awaitDialog(frame, "任务书籍")
            SwingUtilities.invokeAndWait {
                val books = picker.children().filterIsInstance<JList<*>>().single()
                books.selectedIndex = (0 until books.model.size).single { books.model.getElementAt(it).toString().trim() == next.title }
                picker.children().filterIsInstance<JOptionPane>().single().value = "选择"
            }
            val warning = awaitDialog(frame, "切换计划书籍")
            SwingUtilities.invokeAndWait { warning.children().filterIsInstance<JOptionPane>().single().value = decision }
        }
        try {
            SwingUtilities.invokeAndWait {
                frame = JFrame().apply {
                    isUndecorated = true
                    contentPane = panel
                    setBounds(-3000, -2000, 910, 620)
                    isVisible = true
                }
                panel.presetPrompt("整理大纲")
                val prompt = panel.children().single { it.name == "assistant.prompt" } as JTextComponent
                val novel = StringSelection("甲".repeat(REVISION_GOAL_LIMIT + 1))
                assertTrue(prompt.transferHandler.importData(TransferHandler.TransferSupport(prompt, novel)))
                assertEquals("整理大纲", prompt.text)
                frame.validate()
                val bar = button("agent.revision").parent
                for (child in bar.components.filter { it.isVisible }) assertTrue(bar.contains(child.x, child.y + child.height - 1))
            }
            chooseNext("取消")
            SwingUtilities.invokeAndWait {
                assertEquals(book.id, agentData().sessions.single().referenceId)
                assertEquals("整理大纲", (panel.children().single { it.name == "assistant.prompt" } as JTextComponent).text)
                assertTrue((panel.children().single { it.name == "agent.revision.summary" } as JLabel).text.contains("附件 1 份"))
            }
            chooseNext("清空输入并切换")
            SwingUtilities.invokeAndWait {
                assertEquals(next.id, agentData().sessions.single().referenceId)
                assertEquals("", (panel.children().single { it.name == "assistant.prompt" } as JTextComponent).text)
                assertTrue((panel.children().single { it.name == "agent.revision.summary" } as JLabel).text.contains("附件 0 份"))
                assertTrue(requests.isEmpty())
            }
        } finally { SwingUtilities.invokeAndWait { frame.dispose() } }
    }

    @Test fun estimateAnalyzeConfirmAndUndoThroughDesktopDialogsSendOnlyOnePost() = withWorkspace { library ->
        org.junit.Assume.assumeFalse(GraphicsEnvironment.isHeadless())
        release.countDown()
        lateinit var frame: JFrame
        try {
            SwingUtilities.invokeAndWait {
                frame = JFrame().apply {
                    isUndecorated = true
                    contentPane = panel
                    setBounds(-3000, -2000, 1120, 760)
                    isVisible = true
                }
                panel.presetPrompt("整理大纲")
                val mode = button("agent.revision")
                mode.doClick(0)
                frame.validate()
                panel.capture("auto")
                mode.doClick(0)
                frame.validate()
                assertTrue(mode.isSelected && mode.width > 0)
                panel.capture("plan")
                button("agent.revision.scope").let { SwingUtilities.invokeLater { it.doClick(0) } }
            }
            val scope = awaitDialog(frame, "大纲范围")
            SwingUtilities.invokeAndWait {
                scope.contentPane.getComponent(0).capture("scope")
                (scope.children().single { it.name == "revision.scope.save" } as AbstractButton).doClick(0)
            }
            SwingUtilities.invokeAndWait { button("agent.revision.estimate").doClick(0) }
            val estimate = awaitDialog(frame, "预估请求")
            SwingUtilities.invokeAndWait {
                assertTrue(estimate.children().filterIsInstance<JTextComponent>().any { "整包直发 · 预计 1 次请求" in it.text })
                estimate.contentPane.getComponent(0).capture("estimate")
                estimate.dispose()
            }
            assertTrue(requests.isEmpty())
            assertEquals(session.turns, agentData().sessions.single().turns)
            SwingUtilities.invokeAndWait {
                assertEquals("整理大纲", (panel.children().single { it.name == "assistant.prompt" } as JTextComponent).text)
                button("assistant.send").doClick(0)
            }
            awaitIdle()
            val turn = agentData().sessions.single().turns.last()
            assertNotNull(turn.revision?.review)
            SwingUtilities.invokeLater { button("assistant.revision.${turn.id}").doClick(0) }
            val review = awaitDialog(frame, "大纲变更清单")
            SwingUtilities.invokeAndWait {
                review.contentPane.getComponent(0).capture("review")
                val submit = review.children().single { it.name == "revision.commit" } as AbstractButton
                assertTrue(submit.isEnabled)
                SwingUtilities.invokeLater { submit.doClick(0) }
            }
            val confirm = awaitDialog(review, "确认写入")
            assertEquals(book, library.shelf().single())
            SwingUtilities.invokeAndWait { confirm.children().filterIsInstance<JOptionPane>().single().value = "确认" }
            SwingUtilities.invokeAndWait {
                assertTrue("职业" in library.shelf().single().outlines.single().content)
                review.dispose()
            }
            SwingUtilities.invokeLater { button("agent.revision.journal").doClick(0) }
            val journal = awaitDialog(frame, "本书写入记录与回收站")
            SwingUtilities.invokeAndWait {
                journal.contentPane.getComponent(0).capture("journal")
                val undo = journal.children().single { it.name == "revision.journal.apply" } as AbstractButton
                SwingUtilities.invokeLater { undo.doClick(0) }
            }
            val reverse = awaitDialog(journal, "撤销本批")
            SwingUtilities.invokeAndWait { reverse.children().filterIsInstance<JOptionPane>().single().value = JOptionPane.YES_OPTION }
            SwingUtilities.invokeAndWait { journal.dispose() }
            SwingUtilities.invokeAndWait { panel.enterHome() }
            assertEquals(book, library.shelf().single())
            assertTrue("已撤销全部 1 批写入" in agentData().sessions.single().turns.last().reply)
            assertEquals(1, requests.size)
        } finally { SwingUtilities.invokeAndWait { frame.dispose() } }
    }

    @Test fun emptyGoalUsesOutlineProtocolAndKeepsOrdinaryChangesPendingEvenWithAutoWrite() = withWorkspace { library ->
        release.countDown()
        SwingUtilities.invokeAndWait {
            panel.enterHome()
            assertTrue(visible("agent.revision.scope"))
            button("assistant.send").doClick(0)
        }
        awaitIdle()
        val request = requests.single()
        assertFalse("tools" in request)
        assertTrue("渡口的船主" in request.toString() && "核对人物职业" in request.toString())
        assertFalse("未经选择的章节正文" in request.toString() || "自动模式旧回答" in request.toString())
        val turn = agentData().sessions.single().turns.last()
        val task = requireNotNull(turn.revision)
        assertEquals(REVISION_MODE, turn.mode)
        assertEquals(REVISION_DEFAULT, task.input.goal)
        assertEquals(book.id, task.bookId)
        assertEquals(1, task.progress.attempts)
        val review = requireNotNull(task.review)
        assertEquals(listOf(0), review.pending)
        assertFalse(review.proposals.single().risk)
        assertTrue(review.commits.isEmpty())
        assertEquals(book, library.shelf().single())
        assertTrue(library.shelfData.meta(book.id).revisionJournal.batches.isEmpty())
        SwingUtilities.invokeAndWait {
            assertTrue(button("assistant.revision.${turn.id}").isEnabled)
            button("assistant.new").doClick(0)
            assertFalse(visible("agent.revision.scope"))
            assertFalse(agentData().sessions.single { it.id != session.id }.revisionMode)
            button("chat.session.${session.id}").doClick(0)
            assertTrue(visible("agent.revision.scope"))
            assertTrue(visible("assistant.revision.${turn.id}"))
            button("agent.revision").doClick(0)
            assertTrue(visible("assistant.revision.${turn.id}"))
            button("chat.mode").doClick(0)
            assertFalse(visible("agent.revision"))
            assertEquals(1, requests.size)
            panel.presetPrompt("普通聊天提问")
            button("assistant.send").doClick(0)
        }
        awaitIdle()
        assertEquals(2, requests.size)
        assertFalse("渡口的船主" in requests.last().toString())
        val ordinary = AssistantStore(root, null).load().sessions.single().turns.single()
        assertNull(ordinary.revision)
        assertEquals("普通聊天回复", ordinary.reply)
        assertEquals(turn, agentData().sessions.single { it.id == session.id }.turns.last())
    }

    @Test fun stopAndReloadKeepTheUncertainRequestWithoutReplayingIt() = withWorkspace { library ->
        SwingUtilities.invokeAndWait {
            panel.presetPrompt("整理人物大纲")
            button("agent.revision").doClick(0)
            button("agent.revision").doClick(0)
            assertEquals("整理人物大纲", panel.children().filterIsInstance<JTextComponent>().single { it.name == "assistant.prompt" }.text)
            button("assistant.send").doClick(0)
        }
        assertTrue(received.await(12, TimeUnit.SECONDS))
        val sent = agentData().sessions.single().turns.last()
        assertTrue(requireNotNull(sent.revision).progress.inflight.isNotBlank())
        SwingUtilities.invokeAndWait {
            button("assistant.send").doClick(0)
            release.countDown()
            panel.enterHome()
            assertFalse(panel.hasActiveRequest)
            assertTrue(button("assistant.revision.${sent.id}").isEnabled)
        }
        val pending = agentData().sessions.single().turns.last()
        assertEquals(sent.id, pending.id)
        val task = requireNotNull(pending.revision)
        assertNull(task.review)
        assertTrue(task.progress.needsConsent)
        assertEquals(1, requests.size)
        assertEquals(book, library.shelf().single())
    }
}
