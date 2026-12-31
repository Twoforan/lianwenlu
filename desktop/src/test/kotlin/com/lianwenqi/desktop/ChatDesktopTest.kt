package com.lianwenqi.desktop

import com.lianwenqi.sync.*
import com.sun.net.httpserver.HttpServer
import java.awt.Component
import java.awt.Container
import java.awt.Dimension
import java.awt.image.BufferedImage
import java.net.InetSocketAddress
import java.net.http.HttpClient
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import javax.swing.*
import javax.swing.text.JTextComponent
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChatDesktopTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun toolCallsAcrossPacketsAndBothProtocols() {
        val parser = AssistantStreamParser(Api.Chat)
        parser.event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"name":"import_chapters","arguments":"{\"chapters\":"}}]}}]}""")
        val result = parser.event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"[]}"}}]},"finish_reason":"tool_calls"}]}""")
        assertEquals(listOf(ChatCall(CHAPTERS, """{"chapters":[]}""")), result.calls)
        val responses = AssistantStreamParser(Api.Responses)
        responses.event("""{"type":"response.output_item.added","output_index":2,"item":{"type":"function_call","name":"import_outline"}}""")
        responses.event("""{"type":"response.function_call_arguments.delta","output_index":2,"delta":"{}"}""")
        assertEquals(listOf(ChatCall(OUTLINES, "{}")), responses.result().calls)
        assertTrue(chatTool(Api.Chat, OUTLINES).containsKey("function"))
        assertEquals(CHAPTERS, chatTool(Api.Responses, CHAPTERS).str("name"))
    }

    @Test fun anthropicMessagesCarryImagesAndToolCalls() {
        val messages = listOf("system" to "规则", "user" to "问题")
        val request = Api.Anthropic.requestMessages("https://example.org/v1", "model", "test-key", messages,
            tools = setOf(CHAPTERS), images = listOf("data:image/png;base64,eA=="))
        assertEquals("/v1/messages", request.uri().path)
        assertTrue(request.headers().firstValue("Authorization").isEmpty)
        assertTrue(chatTool(Api.Anthropic, CHAPTERS).containsKey("input_schema"))
        val parser = AssistantStreamParser(Api.Anthropic)
        parser.event("""{"type":"content_block_delta","delta":{"type":"text_delta","text":"完成"}}""")
        parser.event("""{"type":"content_block_start","index":1,"content_block":{"type":"tool_use","name":"import_chapters"}}""")
        parser.event("""{"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"{}"}}""")
        val answer = parser.event("""{"type":"message_stop"}""")
        assertTrue(parser.complete)
        assertEquals("完成", answer.content)
        assertEquals(listOf(ChatCall(CHAPTERS, "{}")), answer.calls)
    }

    @Test fun importedSummariesKeepOriginalBodyAndOutlineIds() {
        val v = DraftVolume(title = "雾")
        val ch = DraftChapter(title = "序章", volumeId = v.id, content = "不可丢失")
        val original = BookDraft(title = "书", volumes = listOf(v), chapters = listOf(ch))
        val rows = inlineCalls("""<<<AI_CHAPTER_JSON_V1>>>{"chapters":[{"chapterName":"序章","volume":"雾","summary":"重逢"}]}<<<END_AI_CHAPTER_JSON_V1>>>
            <function=import_outline>{"blocks":[{"name":"青","type":"人设","fields":[{"key":"职业","value":"画师"}]}]}</function>""")
            .flatMap { it.proposals() }
        assertEquals(2, rows.size)
        val saved = original.withProposals(rows)
        assertEquals(ch.copy(summary = "重逢"), saved.chapters.single())
        assertEquals("CHARACTER", saved.outlines.single().category)
        assertEquals(saved, saved.withProposals(rows))
        assertTrue(ChatCall(CHAPTERS, "{").proposals().isEmpty())
    }

    @Test fun attachmentsUseBoundedTextAndOpaqueCacheIds() {
        val root = temp.newFolder().toPath()
        val file = Files.writeString(root.resolve("素材.txt"), "a".repeat(300000))
        val item = cacheAttachment(root, file)
        assertTrue(prepareMaterials(HttpClient.newHttpClient(), root, listOf(item)).text.length in 204800..204850)
        assertTrue(runCatching { item.copy(id = "../secret").bytes(root, 12) }.isFailure)
        assertTrue(runCatching { chatLink("file:///secret") }.isFailure)
    }

    @Test fun novelTaskRestoresSourceAndNeverOverwritesNames() {
        val root = temp.newFolder().toPath()
        val book = BookDraft(title = "测试", chapters = listOf(DraftChapter(title = "第一章 归来", content = "原有")))
        val source = "第一章 归来\n雨停了。\n第二章 旧梦\n风又起。"
        val task = createExtraction(root, book, source, "提取", "", emptyList(), true)
        val session = AssistantSession(extraction = task)
        AssistantStore(root, null, true).save(AssistantBookData(sessions = listOf(session)))
        val restored = AssistantStore(root, null, true).load().sessions.single().extraction!!
        val rows = restored.rows(restored.readSource(root), book)
        assertEquals(listOf("第一章 归来（1）", "第二章 旧梦"), rows.map { it.title })
        assertEquals("原有", book.withProposals(rows).chapters.first().content)
        assertEquals(source, extractionBatches(source, 9).joinToString(""))
        Files.writeString(cachePath(root, task.source.id), "changed")
        assertTrue(runCatching { restored.readSource(root) }.isFailure)
    }

    @Test fun interruptedRetryKeepsSelectedAnswerAndReasoningDraft() {
        val root = temp.newFolder().toPath()
        val turn = AssistantTurn(prompt = "提问", variants = listOf("已完成的版本"))
        val item = AssistantSession(turns = listOf(turn))
        AssistantStore(root, null).save(AssistantBookData(sessions = listOf(item), expandedGroups = setOf(turn.id)))
        val requests = java.util.concurrent.atomic.AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { call ->
            requests.incrementAndGet()
            call.requestBody.use { it.readAllBytes() }
            val bytes = ("data: " + """{"choices":[{"delta":{"content":"新片段","reasoning_content":"思考中"}}]}""" + "\n\n").toByteArray()
            call.sendResponseHeaders(200, bytes.size.toLong())
            call.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            Library.open(root).use { library ->
                val model = SessionModel(root).apply {
                    name = "本地"; base = "http://127.0.0.1:" + server.address.port + "/v1"
                }
                lateinit var panel: AssistantPanel
                SwingUtilities.invokeAndWait {
                    setupUi()
                    panel = AssistantPanel(null, model, library.shelfData, library = library)
                    panel.all().filterIsInstance<JButton>().single { it.name == "assistant.refresh." + turn.id }.doClick(0)
                }
                var done = false
                for (i in 0..200) {
                    SwingUtilities.invokeAndWait { done = panel.all().filterIsInstance<JButton>().any { it.text == "发送" } }
                    if (done) break
                    Thread.sleep(30)
                }
                assertTrue(done)
                assertEquals(1, requests.get())
                val result = AssistantStore(root, null).load().sessions.single().turns.single()
                assertEquals("已完成的版本", result.reply)
                assertEquals(ReplyDraft("新片段", "思考中"), result.draft)
            }
        } finally { server.stop(0) }
    }

    private fun Container.all(): Sequence<Component> = sequence {
        for (child in components) { yield(child); if (child is Container) yieldAll(child.all()) }
    }

    @Test fun desktopSheetsCenterAndMatchChatAndAgentToolModes() {
        org.junit.Assume.assumeFalse(java.awt.GraphicsEnvironment.isHeadless())
        val root = temp.newFolder().toPath()
        Library.open(root).use { library ->
            val book = newBook("测试")
            library.save(book)
            AssistantStore(root, null).save(AssistantBookData(sessions = listOf(AssistantSession(referenceId = book.id))))
            val previous = AssistantSession(title = "第二次会话", turns = listOf(AssistantTurn(prompt = "人物关系")))
            val active = AssistantSession(title = "第一章的冲突", referenceId = book.id,
                reference = AssistantContext(contents = book.chapters.map { it.id }.toSet()))
            AssistantStore(root, null, true).save(AssistantBookData(sessions = listOf(active, previous)))
            SwingUtilities.invokeAndWait {
                setupUi()
                val panel = AssistantPanel(null, SessionModel(root), library.shelfData, library = library)
                val frame = JFrame().apply {
                    isUndecorated = true
                    contentPane = panel
                    setBounds(-3000, -2000, 1120, 760)
                    isVisible = true
                }
                fun Container.button(label: String) = all().filterIsInstance<JButton>().first { it.text == label }
                fun checkSheet(label: String, inspect: (JDialog) -> Unit = {}) {
                    var failure: Throwable? = null
                    var seen = false
                    SwingUtilities.invokeLater {
                        val dialog = frame.ownedWindows.filterIsInstance<JDialog>().firstOrNull { it.isShowing }
                            ?: return@invokeLater
                        try {
                            val overlay = dialog.contentPane as StudioOverlay
                            val card = overlay.getComponent(0)
                            assertEquals(frame.width, overlay.width)
                            assertTrue(kotlin.math.abs(card.x * 2 + card.width - frame.width) <= 1)
                            assertTrue(kotlin.math.abs(card.y * 2 + card.height - frame.height) <= 1)
                            val image = BufferedImage(card.width, card.height, BufferedImage.TYPE_INT_ARGB)
                            val graphics = image.createGraphics()
                            card.printAll(graphics)
                            graphics.dispose()
                            val suffix = if (frame.height < 600) "-short" else ""
                            javax.imageio.ImageIO.write(image, "png", java.io.File("build/sheet-${dialog.title}$suffix.png"))
                            inspect(dialog)
                            seen = true
                        } catch (t: Throwable) { failure = t } finally { dialog.dispose() }
                    }
                    panel.button(label).doClick(0)
                    failure?.let { throw it }
                    assertTrue(label, seen)
                }
                try {
                    checkSheet("文件清单") { it.button("查看TXT").doClick(0) }
                    checkSheet("链接")
                    checkSheet("快捷")
                    val tools = panel.button("AI 工具") as StudioButton
                    fun JDialog.options() = all().filterIsInstance<JToggleButton>().filter {
                        it.name?.startsWith("chat.tool.") == true
                    }.toList()
                    checkSheet("AI 工具") { dialog ->
                        assertEquals("AI 工具", dialog.title)
                        assertFalse(dialog.all().filterIsInstance<JScrollPane>().single().verticalScrollBar.isVisible)
                        val options = dialog.options()
                        assertEquals(listOf("chat.tool.$OUTLINES", "chat.tool.$CHAPTERS"), options.map { it.name })
                        assertTrue(options.all { !it.isSelected && it.isEnabled })
                        for (row in options) row.doClick(0)
                        assertTrue(dialog.isShowing)
                        assertEquals(setOf(OUTLINES, CHAPTERS), library.shelfData.state.chatTools)
                        assertEquals(2, tools.badgeCount)
                        assertTrue(dialog.all().filterIsInstance<StudioTextBlock>().any { "已选择 2 / 2" in it.value })
                        dialog.button("完成").doClick(0)
                        assertFalse(dialog.isShowing)
                    }
                    checkSheet("AI 工具") { dialog ->
                        assertTrue(dialog.options().all { it.isSelected })
                        dialog.options().first().doClick(0)
                        assertEquals(1, tools.badgeCount)
                    }
                    val tabs = panel.all().filterIsInstance<StudioTabs>().first()
                    tabs.actionMap.get("prev").actionPerformed(java.awt.event.ActionEvent(tabs, 0, "prev"))
                    checkSheet("记忆检索设置")
                    tabs.actionMap.get("next").actionPerformed(java.awt.event.ActionEvent(tabs, 0, "next"))
                    panel.button("AI 聊天").doClick(0)
                    checkSheet("自动化设置") { dialog ->
                        val selectors = dialog.all().filterIsInstance<JComboBox<*>>().toList()
                        assertEquals(listOf("任务模型", "生成正文模型"), selectors.map { it.name })
                        dialog.button("添加规则").doClick(0)
                        dialog.all().filterIsInstance<JTextArea>().last().text = "不写旁白"
                        dialog.all().filterIsInstance<JCheckBox>().single().isSelected = true
                        dialog.button("保存").doClick(0)
                    }
                    assertEquals("不写旁白", AssistantStore(root, null, true).load().rules.values.single())
                    checkSheet("已选资料") { dialog ->
                        val modes = dialog.all().filterIsInstance<JComboBox<*>>().toList()
                        modes.first { it.name == "h/${previous.id}" }.selectedIndex = 1
                        dialog.button("保存").doClick(0)
                    }
                    val updated = AssistantStore(root, null, true).load().sessions.first()
                    assertTrue(previous.id in updated.historyIds)
                    assertTrue("h/${previous.id}" in updated.referenceOnly)
                    val selected = panel.all().filterIsInstance<StudioButton>().first { it.name == "chat.session.${active.id}" }
                    assertEquals(StudioButtonKind.QUIET, selected.kind)
                    selected.doClick(0)
                    frame.validate()
                    val view = BufferedImage(panel.width, panel.height, BufferedImage.TYPE_INT_RGB)
                    view.createGraphics().apply { panel.printAll(this); dispose() }
                    javax.imageio.ImageIO.write(view, "png", java.io.File("build/agent-workspace.png"))
                    checkSheet("权限设置") {
                        it.button("中权限    一般写入批量确认").doClick(0)
                        it.button("保存").doClick(0)
                    }
                    assertEquals(AgentWritePolicy.BATCH_CONFIRM, AssistantStore(root, null, true).load().writePolicy)
                    assertEquals(30, tools.badgeCount)
                    checkSheet("AI 工具") { dialog ->
                        assertEquals("Agent 工具", dialog.title)
                        val options = dialog.options()
                        assertEquals(30, options.size)
                        val search = dialog.all().filterIsInstance<JTextField>().single { it.name == "agent.tool.search" }
                        search.text = "生成章节正文"
                        assertEquals("chat.tool.generate_chapter_content", options.single { it.isVisible }.name)
                        search.text = ""
                        options.forEach { it.doClick(0) }
                        assertTrue(options.all { it.isSelected && !it.isEnabled })
                        dialog.button("关闭").doClick(0)
                        assertFalse(dialog.isShowing)
                    }
                    (panel.all().first { it.name == "chat.more" } as JButton).doClick(0)
                    val manager = MenuSelectionManager.defaultManager()
                    val menu = manager.selectedPath.filterIsInstance<JPopupMenu>().single()
                    assertTrue(menu.components.filterIsInstance<JMenuItem>().any { it.text == "任务列表" })
                    for (item in menu.components.filterIsInstance<JMenuItem>().asReversed()) {
                        item.dispatchEvent(java.awt.event.MouseEvent(item, java.awt.event.MouseEvent.MOUSE_ENTERED,
                            System.currentTimeMillis(), 0, 8, 8, 0, false))
                        assertTrue(item.text, menu.isVisible && manager.selectedPath.contains(menu))
                    }
                    manager.clearSelectedPath()
                    panel.button("自动化").doClick(0)
                    assertEquals(1, tools.badgeCount)
                    frame.setSize(720, 420)
                    frame.validate()
                    checkSheet("AI 工具") { dialog ->
                        val scroll = dialog.all().filterIsInstance<JScrollPane>().single()
                        assertTrue(scroll.verticalScrollBar.isVisible)
                        val done = dialog.button("完成")
                        val position = SwingUtilities.convertPoint(done, 0, done.height, dialog.contentPane)
                        assertTrue(position.y in 1..frame.height)
                        done.doClick(0)
                    }
                } finally {
                    MenuSelectionManager.defaultManager().clearSelectedPath()
                    frame.dispose()
                }
            }
        }
        Library.open(root).use { assertEquals(setOf(CHAPTERS), it.shelfData.state.chatTools) }
    }

    @Test fun streamingAgentRetriesWithoutUsageOptionKeepingAllToolsAfterExplicitRejection() {
        val root = temp.newFolder().toPath()
        val requests = CopyOnWriteArrayList<JsonObject>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { call ->
            requests += Json.parseToJsonElement(call.requestBody.bufferedReader().use { it.readText() }).jsonObject
            val reject = requests.size == 1
            val response = if (reject) """{"error":{"param":"stream_options.include_usage","message":"Unsupported"}}"""
            else listOf(
                """data: {"choices":[{"delta":{"content":"完成"},"finish_reason":"stop"}]}""",
                """data: {"choices":[],"usage":{"prompt_tokens":100,"prompt_tokens_details":{"cached_tokens":60}}}""",
                "data: [DONE]"
            ).joinToString("\n\n", postfix = "\n\n")
            val bytes = response.toByteArray()
            call.sendResponseHeaders(if (reject) 422 else 200, bytes.size.toLong())
            call.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            Library.open(root).use { library ->
                val book = newBook("测试")
                library.save(book)
                val store = AssistantStore(root, null, true)
                store.save(AssistantBookData(sessions = listOf(AssistantSession(referenceId = book.id))))
                val config = SessionModel(root).apply {
                    name = "本地测试"; base = "http://127.0.0.1:${server.address.port}/v1"; streaming = true
                }
                lateinit var panel: AssistantPanel
                fun button(name: String) = panel.all().filterIsInstance<JButton>().first { it.name == name }
                SwingUtilities.invokeAndWait {
                    setupUi()
                    panel = AssistantPanel(null, config, library.shelfData, library = library)
                    button("chat.mode").doClick(0)
                    panel.presetPrompt("检查章节")
                    button("assistant.send").doClick(0)
                }
                var done = false
                for (i in 0..200) {
                    SwingUtilities.invokeAndWait { done = button("assistant.send").text == "发送" }
                    if (done) break
                    Thread.sleep(30)
                }
                assertTrue(done)
                assertEquals(2, requests.size)
                assertTrue(requests.first().getValue("stream_options").jsonObject.getValue("include_usage").jsonPrimitive.boolean)
                assertTrue(requests.first().getValue("tools").jsonArray.isNotEmpty())
                assertEquals(requests.first() - "stream_options", requests.last())
                val turn = store.load().sessions.single().turns.single()
                assertEquals("完成", turn.reply)
                assertEquals("缓存读取 60 / 100 · 命中率 60%", cacheRateText(turn))
            }
        } finally { server.stop(0) }
    }

    @Test fun automationOnlySavesFreshGeneralWritesAndRetainsPendingRows() {
        val root = temp.newFolder().toPath()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { call ->
            call.requestBody.use { it.readAllBytes() }
            val proposal = """{"chapters":[{"chapterName":"旧章","summary":"覆盖"},{"chapterName":"新章","summary":"新梗概"}]}"""
            val content = kotlinx.serialization.json.JsonPrimitive(proposal)
            val bytes = """{"choices":[{"message":{"content":$content}}]}""".toByteArray()
            call.sendResponseHeaders(200, bytes.size.toLong())
            call.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            Library.open(root).use { library ->
                val book = BookDraft(title = "任务书", chapters = listOf(DraftChapter(title = "旧章", summary = "原梗概")))
                library.save(book)
                val session = AssistantSession(referenceId = book.id)
                AssistantStore(root, null, true).save(AssistantBookData(sessions = listOf(session),
                    writePolicy = AgentWritePolicy.AUTO_ALLOW_NORMAL))
                val config = SessionModel(root).apply {
                    name = "本地测试"; base = "http://127.0.0.1:" + server.address.port + "/v1"; streaming = false
                }
                lateinit var panel: AssistantPanel
                fun button(name: String) = panel.all().filterIsInstance<JButton>().first { it.name == name }
                SwingUtilities.invokeAndWait {
                    setupUi()
                    panel = AssistantPanel(null, config, library.shelfData, library = library)
                    button("chat.mode").doClick(0)
                    panel.presetPrompt("整理章节梗概")
                    button("assistant.send").doClick(0)
                }
                var done = false
                for (i in 0..200) {
                    SwingUtilities.invokeAndWait { done = button("assistant.send").text == "发送" }
                    if (done) break
                    Thread.sleep(30)
                }
                assertTrue(done)
                val record = AssistantStore(root, null, true).load().sessions.single().turns.single().record
                assertEquals(book.id, record.targetBook)
                assertEquals(setOf(1), record.written)
                assertEquals("旧章", record.proposalRows().first().title)
                assertEquals(listOf("原梗概", "新梗概"), library.shelf().single().chapters.map { it.summary })
            }
        } finally { server.stop(0) }
    }

    @Test fun homeChatSendsReferencesAndPersistsUnboundHistoryAndMode() {
        val root = temp.newFolder().toPath()
        val chapter = DraftChapter(title = "旧站", summary = "错过末班车", content = "不应提交")
        val book = BookDraft(title = "北城", chapters = listOf(chapter))
        val requests = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { call ->
            requests += call.requestBody.bufferedReader().use { it.readText() }
            val bytes = """{"choices":[{"message":{"content":"下一站，渡口。"}}]}""".toByteArray()
            call.sendResponseHeaders(200, bytes.size.toLong())
            call.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            Library.open(root).use { library ->
                library.save(book)
                val item = AssistantSession(referenceId = book.id, reference = AssistantContext(summaries = setOf(chapter.id)))
                library.shelfData.update { it.copy(chatTools = setOf(CHAPTERS)) }
                AssistantStore(root, null).save(AssistantBookData(sessions = listOf(item)))
                val config = SessionModel(root).apply {
                    name = "本地测试"; base = "http://127.0.0.1:" + server.address.port + "/v1"; streaming = false
                }
                lateinit var panel: AssistantPanel
                fun button(name: String) = panel.all().filterIsInstance<JButton>().first { it.name == name }
                fun layout(width: Int) {
                    panel.size = Dimension(width, 760)
                    repeat(4) { panel.doLayout(); panel.all().filterIsInstance<Container>().forEach { it.doLayout() } }
                    assertTrue(button("assistant.send").width > 0)
                    val quick = button("chat.quick")
                    val input = panel.all().first { it.name == "assistant.prompt" }
                    assertTrue(SwingUtilities.convertPoint(quick, 0, quick.height, panel).y <=
                        SwingUtilities.convertPoint(input, 0, 0, panel).y)
                    assertTrue(panel.all().none { it.name == "assistant.body" })
                    val image = BufferedImage(width, 760, BufferedImage.TYPE_INT_RGB)
                    val g = image.createGraphics()
                    panel.paint(g); g.dispose()
                    javax.imageio.ImageIO.write(image, "png", java.io.File("build/chat-preview-$width.png"))
                }
                SwingUtilities.invokeAndWait {
                    setupUi()
                    panel = AssistantPanel(null, config, library.shelfData, library = library)
                    layout(1100)
                    layout(720)
                }
                for (message in listOf("继续", "换个角度")) {
                    SwingUtilities.invokeAndWait {
                        panel.all().filterIsInstance<JTextComponent>().single { it.name == "assistant.prompt" }.text = message
                        button("assistant.send").doClick(0)
                    }
                    var done = false
                    for (i in 0..200) {
                        SwingUtilities.invokeAndWait { done = button("assistant.send").text == "发送" }
                        if (done) break
                        Thread.sleep(30)
                    }
                    assertTrue(done)
                }
                assertEquals(2, requests.size)
                assertTrue(requests.all { CHAPTERS in it && OUTLINES !in it && BODY !in it })
                assertTrue(requests.all { "错过末班车" in it && "不应提交" !in it })
                assertTrue("下一站，渡口" in requests.last())
                val saved = AssistantStore(root, null).load().sessions.single()
                assertEquals(2, saved.turns.size)
                assertTrue(saved.turns.all { it.chapterId == null && it.reply == "下一站，渡口。" })
                assertFalse(Files.exists(root.resolve("assistant").resolve(book.id + ".json")))
                SwingUtilities.invokeAndWait {
                    layout(1120)
                    assertFalse(button("chat.permissions").isVisible)
                    button("chat.mode").doClick(0)
                    assertTrue(button("chat.permissions").isVisible)
                    assertTrue(button("chat.permissions").toolTipText.contains("每次操作都询问"))
                    layout(720)
                    assertFalse(panel.all().any { it.name == "chat.session." + saved.id })
                    button("chat.mode").doClick(0)
                    assertFalse(button("chat.permissions").isVisible)
                    assertTrue(panel.all().any { it.name == "chat.session." + saved.id })
                }
            }
        } finally { server.stop(0) }
    }
}
