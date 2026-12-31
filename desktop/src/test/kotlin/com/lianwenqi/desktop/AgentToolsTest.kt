package com.lianwenqi.desktop

import com.lianwenqi.sync.*
import com.sun.net.httpserver.HttpServer
import java.awt.Container
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.swing.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AgentToolsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun allToolsHaveApiDefinitionsAndAreExecutable() {
        val volume = DraftVolume(title = "第一卷")
        val chapter = DraftChapter(title = "旧章", content = "正文片段", summary = "梗概", volumeId = volume.id)
        val outline = DraftOutline(title = "旧设定")
        var book = BookDraft(title = "书", volumes = listOf(volume), chapters = listOf(chapter), outlines = listOf(outline))
        var settings = AssistantBookData(rules = mapOf("rule" to "旧规则"))
        val engine = AgentExecution(book, ShelfMeta(volumeSummaries = mapOf(volume.id to "卷一")), settings,
            { _, _, _ -> "记忆命中" }, { body, _, _ -> if (body) "正文草稿" else "梗概草稿" },
            { old, _, _, change ->
                assertEquals(book, old)
                book = change.book
                change.meta
            }, { _, _, next -> settings = next; true })
        val tested = mutableSetOf<String>()
        fun call(name: String, vararg args: Pair<String, Any>): String {
            tested.add(name)
            val obj = buildJsonObject {
                for ((key, value) in args) put(key, value as? JsonElement ?: JsonPrimitive(value.toString()))
            }
            return engine.execute(ChatCall(name, obj.toString()))
        }
        val c = "chapterId" to chapter.id
        val v = "volumeId" to volume.id
        val o = "outlineId" to outline.id
        val r = "ruleId" to "rule"
        val title = "title" to "新章"
        assertTrue(call("get_book_info").contains(volume.id))
        assertTrue(call("list_chapters", v).contains(chapter.id))
        assertTrue(call("get_chapter_content", c).contains(chapter.content))
        assertTrue(call("get_chapter_synopsis", "chapterIds" to JsonArray(listOf(JsonPrimitive(chapter.id)))).contains("梗概"))
        assertTrue(call("get_volume_synopsis", v).contains("卷一"))
        assertTrue(call("get_outline").contains(outline.id))
        assertTrue(call("search_chapters", "keyword" to "片段").contains(chapter.id))
        assertTrue(call("retrieve_memory", "query" to "过去").contains("记忆命中"))
        assertTrue(call("list_preference_rules").contains("旧规则"))
        call("create_preference_rule", "content" to "新规则")
        assertTrue(settings.rules.keys.single { it != "rule" } in settings.disabledRules)
        call("update_preference_rule", r, "content" to "调整后")
        assertEquals("调整后", settings.rules["rule"])
        call("set_preference_rule_enabled", r, "enabled" to JsonPrimitive(false))
        assertTrue("rule" in settings.disabledRules)
        call("delete_preference_rule", r)
        assertFalse("rule" in settings.rules)
        call("generate_chapter_content", c)
        call("generate_chapter_synopsis", c)
        call("preview_chapter_content", title, "text" to "正文")
        call("preview_synopsis", title, "text" to "梗概")
        call("preview_outline", "itemsJson" to """[{"title":"海","content":"蓝色"}]""")
        call("update_chapter_content", c, "content" to "修改正文")
        call("update_chapter_synopsis", c, "synopsis" to "修改梗概")
        assertEquals(7, engine.previews.size)
        assertEquals(chapter, book.chapters.single())
        assertEquals(mapOf(0 to chapter), engine.generatedBodyRows(book, engine.previews))
        val edited = chapter.copy(content = "生成期间修改的正文", title = "改名后")
        assertEquals(mapOf(0 to edited), engine.generatedBodyRows(book.copy(chapters = listOf(edited)), engine.previews))
        assertTrue(engine.generatedBodyRows(book.copy(id = newId()), engine.previews).isEmpty())
        assertTrue(engine.generatedBodyRows(book.copy(chapters = listOf(chapter.copy(id = newId()))), engine.previews).isEmpty())
        assertTrue(engine.generatedBodyRows(book.copy(chapters = emptyList()), engine.previews).isEmpty())
        assertTrue(automaticRows(AgentWritePolicy.AUTO_ALLOW_NORMAL, book, engine.previews).isEmpty())
        assertTrue(runCatching { call("delete_chapter", "chapterId" to newId()) }.isFailure)
        call("create_volume", "title" to "第二卷")
        call("create_chapter", title, v)
        assertEquals(2, book.chapters.size)
        call("create_outline_category", "category" to "事件")
        call("create_outline_node", "category" to "人设", "title" to "人", "fields" to "身份：掌柜")
        call("update_outline_node", o, "title" to "新设定", "content" to "内容")
        call("move_outline_node", o, "category" to "事件")
        assertEquals("事件", book.outlines.single { it.id == outline.id }.category)
        assertTrue(runCatching { call("delete_outline_category", "category" to "事件") }.isFailure)
        call("delete_outline_node", o)
        call("delete_outline_category", "category" to "事件", "reason" to "已清空")
        call("delete_chapter", c)
        assertTrue(runCatching { book.withProposals(engine.previews.take(1)) }.isFailure)
        call("delete_volume", v)
        assertTrue(book.chapters.isEmpty())
        assertEquals(30, tested.size)
        assertEquals(agentSpecs.keys, tested)
        assertEquals(tested, agentToolOptions(false, AgentWritePolicy.ASK_EVERY_TIME).map { it.id }.toSet())
        for (name in tested) {
            assertEquals(name, chatTool(Api.Chat, name).getValue("function").jsonObject.str("name"))
            assertEquals(name, chatTool(Api.Responses, name).str("name"))
            assertTrue("input_schema" in chatTool(Api.Anthropic, name))
        }
    }

    @Test fun oversizedGenerationRemainsAvailableForPreviewOnly() {
        val chapter = DraftChapter(title = "第一章", content = "手改正文")
        val book = BookDraft(title = "书", chapters = listOf(chapter))
        val text = "字".repeat(EDITOR_LIMIT + 1)
        val engine = AgentExecution(book, ShelfMeta(), AssistantBookData(), { _, _, _ -> "" },
            { _, _, _ -> text }, { _, _, _, _ -> error("不允许直接写入") }, { _, _, _ -> false })
        val args = buildJsonObject { put("chapterId", chapter.id) }
        engine.execute(ChatCall("generate_chapter_content", args.toString()))
        assertEquals(text, engine.previews.single().text)
        assertTrue(engine.generatedBodyRows(book, engine.previews).isEmpty())
    }

    private fun Container.button(name: String): JButton? {
        for (component in components) {
            if (component is JButton && component.name == name) return component
            if (component is Container) component.button(name)?.let { return it }
        }
        return null
    }

    private fun sendAgentTask(library: Library, prompt: String): AssistantPanel {
        lateinit var panel: AssistantPanel
        SwingUtilities.invokeAndWait {
            setupUi()
            panel = AssistantPanel(null, SessionModel(library.root).apply { streaming = false }, library.shelfData, library = library)
            panel.button("chat.mode")!!.doClick(0)
            panel.presetPrompt(prompt)
            panel.button("assistant.send")!!.doClick(0)
        }
        return panel
    }

    private fun awaitReply(panel: AssistantPanel) {
        for (i in 0..200) {
            var done = false
            SwingUtilities.invokeAndWait { done = panel.button("assistant.send")!!.text == "发送" }
            if (done) return
            Thread.sleep(30)
        }
        fail("等待助手回复超时")
    }

    @Test fun agentExecutesMoreThanTwelveCallsAndKeepsToolsForTheNextRound() {
        val root = temp.newFolder().toPath()
        val chapters = (1..14).map { DraftChapter(title = "第${it}章", content = "正文片段[$it]", order = it) }
        val book = BookDraft(title = "小说", chapters = chapters)
        val requests = CopyOnWriteArrayList<JsonObject>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { call ->
            requests += Json.parseToJsonElement(call.requestBody.bufferedReader().use { it.readText() }).jsonObject
            val batch = when (requests.size) {
                1 -> chapters.take(13)
                2 -> chapters.takeLast(1)
                else -> emptyList()
            }
            val calls = batch.joinToString(",") { chapter ->
                val args = buildJsonObject { put("chapterId", chapter.id) }
                """{"function":{"name":"get_chapter_content","arguments":${JsonPrimitive(args.toString())}}}"""
            }
            val message = if (batch.isEmpty()) """{"content":"全部读取完成"}""" else """{"tool_calls":[$calls]}"""
            val bytes = """{"choices":[{"message":$message}]}""".toByteArray()
            call.sendResponseHeaders(200, bytes.size.toLong())
            call.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            Library.open(root).use { library ->
                library.save(book)
                val task = AssistantModelProfile(label = "规划", model = "planner", base = "http://127.0.0.1:${server.address.port}/v1")
                AssistantModelProfiles(root).save(task)
                val store = AssistantStore(root, null, true)
                store.save(AssistantBookData(sessions = listOf(AssistantSession(referenceId = book.id)), taskModelId = task.id))
                awaitReply(sendAgentTask(library, "逐章检查正文"))
                assertEquals(3, requests.size)
                assertTrue("get_chapter_content" in requests[1].getValue("tools").toString())
                val results = requests.last().getValue("messages").toString()
                chapters.forEach { assertTrue(it.title, it.content in results) }
                val turn = store.load().sessions.single().turns.single()
                assertEquals(14, turn.record.calls.size)
                assertEquals("全部读取完成", turn.reply)
            }
        } finally { server.stop(0) }
    }

    @Test fun distinctModelsRespectAgentSelectionsAndPreserveDrafts() = generateBody(false)

    @Test fun autoWriteSavesOnlyTheGeneratedBodyAndRecordsItInTaskHistory() = generateBody(true)

    @Test fun changesDuringAgentGenerationKeepNewTitleAndSummaryWhenOverwriting() =
        generateBody(true, editDuringGeneration = true)

    @Test fun agentReadsLatestEmptyBodyBeforeDecidingWhetherToAsk() =
        generateBody(true, editDuringGeneration = true, overwrite = false)

    private fun generateBody(autoWrite: Boolean, editDuringGeneration: Boolean = false, overwrite: Boolean = true) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val root = temp.newFolder().toPath()
        val requests = CopyOnWriteArrayList<JsonObject>()
        val chapter = DraftChapter(title = "一", summary = "第一章梗概", content = "仅登记的旧稿")
        val book = BookDraft(title = "小说", chapters = listOf(chapter))
        val latest = if (editDuringGeneration) chapter.copy(title = "第一章新标题", summary = "新梗概",
            content = if (overwrite) "修改过的原文" else "") else chapter
        val started = CountDownLatch(1)
        val resume = CountDownLatch(if (editDuringGeneration) 1 else 0)
        server.createContext("/v1/chat/completions") { call ->
            requests += Json.parseToJsonElement(call.requestBody.bufferedReader().use { it.readText() }).jsonObject
            val message = when (requests.size) {
                1 -> """{"tool_calls":[{"function":{"name":"generate_chapter_content","arguments":${JsonPrimitive("""{"chapterId":"${chapter.id}"}""")}}}]}"""
                2 -> {
                    started.countDown()
                    resume.await(10, TimeUnit.SECONDS)
                    """{"content":"测试正文草稿"}"""
                }
                else -> """{"content":"草稿待确认"}"""
            }
            val bytes = """{"choices":[{"message":$message}]}""".toByteArray()
            call.sendResponseHeaders(200, bytes.size.toLong())
            call.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            Library.open(root).use { library ->
                library.save(book)
                if (autoWrite) library.shelfData.update { it.copy(bodyWriteSettings = BodyWriteSettings(true, overwrite)) }
                val task = AssistantModelProfile(label = "规划", model = "planner", base = "http://127.0.0.1:${server.address.port}/v1")
                val body = task.copy(id = newId(), label = "写作", model = "writer")
                val profiles = AssistantModelProfiles(root)
                profiles.save(task); profiles.save(body)
                val history = AssistantSession(turns = listOf(AssistantTurn(prompt = "旧会话资料")))
                val session = AssistantSession(referenceId = book.id,
                    reference = AssistantContext(contents = setOf(chapter.id), summaries = setOf(chapter.id)),
                    prefix = AssistantPrefix(materials = mapOf("c/${chapter.id}" to chapter.content, "o/old" to "已移除的资料")),
                    historyIds = setOf(history.id), referenceOnly = setOf("c/${chapter.id}"))
                val store = AssistantStore(root, null, true)
                store.save(AssistantBookData(sessions = listOf(session, history), taskModelId = task.id, contentModelId = body.id,
                    rules = mapOf("a" to "第一人称", "b" to "无效规则"), disabledRules = setOf("b")))
                val panel = sendAgentTask(library, "写第一章")
                if (editDuringGeneration) {
                    assertTrue(started.await(10, TimeUnit.SECONDS))
                    library.save(book.copy(chapters = listOf(latest)), book)
                    resume.countDown()
                }
                awaitReply(panel)
                assertEquals(listOf("planner", "writer", "planner"), requests.map { it.str("model") })
                assertEquals(30, requests.first().getValue("tools").jsonArray.size)
                requests.forEach {
                    val content = it.getValue("messages").toString()
                    for (expected in listOf("第一章梗概", "旧会话资料", "第一人称")) assertTrue(expected, expected in content)
                    for (excluded in listOf("无效规则", chapter.content, "已移除的资料")) assertFalse(excluded, excluded in content)
                }
                val turn = store.load().sessions.first().turns.single()
                assertEquals("测试正文草稿", turn.record.previews.single().text)
                assertEquals(if (autoWrite) setOf(0) else emptySet<Int>(), turn.record.written)
                assertEquals(if (autoWrite) latest.copy(content = "测试正文草稿") else latest,
                    library.shelf().single().chapters.single())
                SwingUtilities.invokeAndWait {
                    val toggle = panel.button("agent.collapse")!!
                    toggle.doClick(0)
                    assertEquals("全部展开对话", toggle.text)
                    assertFalse(turn.id in store.load().expandedGroups)
                    toggle.doClick(0)
                    assertTrue(turn.id in store.load().expandedGroups)
                }
            }
        } finally { resume.countDown(); server.stop(0) }
    }
}
