package com.lianwenqi.desktop

import com.sun.net.httpserver.HttpServer
import java.awt.Container
import java.awt.Dimension
import java.awt.image.BufferedImage
import java.net.InetSocketAddress
import java.net.http.HttpClient
import java.net.http.HttpResponse
import java.nio.file.Files
import javax.swing.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiSettingsTest {
    @get:Rule val temp = TemporaryFolder()
    private val vendor = Vendor("深度求索 DeepSeek", "https://api.deepseek.com/v1")
    private val slot = ModelAccount(vendor.id, "写作专用", Api.Chat)
    private val sample = AssistantModelProfile(provider = vendor.title, base = vendor.base, model = "deepseek-v4-pro",
        label = "长篇创作", accountId = slot.id, maxTokens = 0, thinking = Thinking(), webSearch = true, contextWindow = 128000)

    @Test fun legacyMigrationKeepsSeparateCredentialsAndBoundBooks() {
        val root = temp.newFolder().toPath()
        val original = """{"version":1,"profiles":[{"id":"${sample.id}","provider":"旧供应商","base":"${vendor.base}","model":"shared","label":"写作"}]}"""
        Files.writeString(root.resolve("model-profiles.json"), original)
        Library.open(root).use { library ->
            val settings = AiSettings(AssistantModelProfiles(root), SessionModel(root), library.shelfData)
            val old = settings.catalog.profiles.single()
            val source = settings.catalog.vendors.single()
            val first = settings.catalog.accounts.single()
            val second = ModelAccount(source.id, "备用", Api.Chat)
            val alt = sample.copy(id = java.util.UUID.randomUUID().toString(), provider = source.title, model = old.model, accountId = second.id)
            settings.saveAccount(source, first, "first", false)
            assertThrows(IllegalArgumentException::class.java) { settings.saveAccount(source, second, "first", false) }
            settings.saveAccount(source, second, "second", false)
            settings.saveModels(listOf(alt))
            settings.config.setDefault(alt)
            val book = newBook("测试")
            library.save(book)
            library.shelfData.update { it.copy(books = mapOf(book.id to it.books.getValue(book.id).copy(model = old.bindingName))) }
            assertEquals("first", resolveAssistantModel(root, old.bindingName, settings.config).key)
            val reopened = SessionModel(root)
            assertEquals(0, reopened.maxTokens)
            assertEquals("second", resolveAssistantModel(root, "", reopened).key)
            settings.saveVendor(source.copy(title = "改名"), null, "", false)
            assertEquals("改名 · 写作", library.shelfData.meta(book.id).model)
            assertEquals("first", resolveAssistantModel(root, old.bindingName, settings.config).key)
            settings.delete(settings.catalog.vendors.single(), first)
            assertEquals("", library.shelfData.meta(book.id).model)
            settings.update(settings.catalog.copy(accounts = listOf(second.copy(enabled = false))))
            assertThrows(IllegalArgumentException::class.java) { resolveAssistantModel(root, "", settings.config) }
            settings.delete(settings.catalog.vendors.single(), null)
            assertTrue(settings.catalog.profiles.isEmpty())
            assertEquals("", SessionModel(root).name)
        }
    }

    @Test fun protectedCredentialsAreBoundToEndpointAndAccount() {
        org.junit.Assume.assumeTrue(System.getProperty("os.name").startsWith("Windows"))
        val root = temp.newFolder().toPath()
        val encrypted = root.protect(slot, vendor.base, "local-test-token")
        val saved = slot.copy(protectedValue = encrypted)
        assertFalse(encrypted.contains("local-test-token"))
        assertEquals("local-test-token", root.credential(saved, vendor.base))
        assertEquals("", root.credential(saved, "https://other.example"))
        assertEquals("", root.credential(saved.copy(id = "other"), vendor.base))
    }

    @Test fun modelListingAndChatUseIndependentEndpointsAndActualParameters() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val source = vendor.copy(base = "http://127.0.0.1:${server.address.port}/v1")
        val bodies = java.util.concurrent.LinkedBlockingQueue<String>()
        server.createContext("/v1/") { exchange ->
            val response = if (exchange.requestHeaders.getFirst("Authorization") != "Bearer test") "{}"
            else when (exchange.requestURI.path) {
                "/v1/models" -> """{"data":[{"id":"shared","top_provider":{"context_length":32768}},{"id":"shared"},{"id":"a","max_model_len":8192}]}"""
                "/v1/chat/completions" -> {
                    bodies.add(exchange.requestBody.reader().readText())
                    """{"choices":[{"message":{"content":"OK"}}]}"""
                }
                else -> "{}"
            }
            exchange.sendResponseHeaders(200, response.length.toLong())
            exchange.responseBody.use { it.write(response.toByteArray()) }
        }
        server.start()
        try {
            val client = ModelService(source, slot, "test")
            val models = client.fetch()
            assertEquals(listOf(RemoteModel("a", 8192), RemoteModel("shared", 32768)), models)
            assertEquals("OK", client.test(sample.copy(base = source.base)))
            assertTrue(bodies.remove().contains("64"))
            val request = Api.Chat.requestMessages(source.base, sample.model, "test", listOf("user" to "hello"),
                maxTokens = 0, reasoning = Thinking())
            HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding())
            val body = Json.parseToJsonElement(bodies.remove()).jsonObject
            assertFalse("max_tokens" in body)
            assertEquals("max", body.getValue("reasoning_effort").jsonPrimitive.content)
            val profiles = listOf(sample.copy(model = "shared", contextWindow = 0),
                sample.copy(model = "a"), sample.copy(model = "a", contextWindow = 0, accountId = "other"))
            assertEquals(listOf(32768, 128000, 0), ProfileCatalog(profiles = profiles).withWindows(slot, models).profiles.map { it.contextWindow })
        } finally { server.stop(0) }
    }

    @Test fun openCodeGoRoutesTurnsByConversationAndIsolatesTestRequests() {
        val base = "https://opencode.ai/inference/go/openai/v1"
        fun headers(conversation: String? = null, stream: Boolean = false, text: String = "第一轮") =
            Api.Chat.requestMessages(base, "model", "test", listOf("user" to text), streaming = stream,
                conversationKey = conversation).headers()
        val key = "desktop:chat:private-id"
        val first = headers(key, stream = true)
        val session = first.firstValue("x-opencode-session").orElseThrow()
        assertTrue(session.isNotBlank())
        assertFalse(session.contains("private-id"))
        assertEquals("Lianwenlu/${DesktopUpdates.current} (Desktop)", first.firstValue("User-Agent").orElseThrow())
        assertEquals("Bearer test", first.firstValue("Authorization").orElseThrow())
        assertEquals(listOf(session), headers(key, text = "请继续").allValues("x-opencode-session"))
        assertNotEquals(session, headers("desktop:agent:private-id").firstValue("x-opencode-session").orElseThrow())
        assertNotEquals(headers().firstValue("x-opencode-session").orElseThrow(),
            headers().firstValue("x-opencode-session").orElseThrow())
    }

    @Test fun openCodeGoHeadersStayOffOtherEndpoints() {
        listOf("https://opencode.ai.example/inference/go/openai/v1", "https://opencode.ai/zen/v1",
            "http://127.0.0.1/inference/go/openai/v1").forEach { base ->
            val headers = Api.Chat.requestMessages(base, "model", "test", listOf("user" to "hello"),
                conversationKey = "desktop:chat:1").headers()
            assertFalse(headers.firstValue("x-opencode-session").isPresent)
            assertFalse(headers.firstValue("User-Agent").isPresent)
        }
    }

    @Test fun compressionUsesItsOwnProfileAndDoesNotFallBackAfterRemoval() {
        val root = temp.newFolder().toPath()
        Library.open(root).use { library ->
            val settings = AiSettings(AssistantModelProfiles(root), SessionModel(root), library.shelfData)
            settings.saveVendor(vendor, slot, "local-test-token", false)
            val other = sample.copy(id = java.util.UUID.randomUUID().toString(), label = "压缩", model = "summary",
                contextWindow = 0, unlimitedContext = true)
            settings.saveModels(listOf(sample, other))
            settings.config.setDefault(sample)
            val refreshed = settings.catalog.withWindows(slot, listOf(RemoteModel(other.model, 32768)))
            settings.update(refreshed)
            val runtime = resolveAssistantModel(root, sample.bindingName, settings.config, other.id)
            assertEquals(other.model, runtime.model)
            assertEquals(0, runtime.contextWindow)
            assertEquals(sample.model, resolveAssistantModel(root, "", settings.config).model)
            settings.update(refreshed.copy(profiles = listOf(sample)))
            assertThrows(IllegalArgumentException::class.java) {
                resolveAssistantModel(root, "", settings.config, other.id)
            }
        }
    }

    @Test fun sharedThinkingRulesRespectProtocolsAndDisabledModes() {
        fun fields(api: Api, model: String, enabled: Boolean = true) = buildJsonObject {
            Thinking(enabled).write(this, api, model)
        }
        assertEquals("high", fields(Api.Responses, "o3")["reasoning"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
        assertEquals("none", fields(Api.Chat, "deepseek-v4-pro", false)["reasoning_effort"]!!.jsonPrimitive.content)
        assertEquals(16384, fields(Api.Anthropic, "claude-sonnet-4")["thinking"]!!.jsonObject["budget_tokens"]!!.jsonPrimitive.int)
        assertEquals(false, fields(Api.Chat, "qwen3", false)["chat_template_kwargs"]!!.jsonObject["enable_thinking"]!!.jsonPrimitive.boolean)
        assertTrue(fields(Api.Chat, "unknown").isEmpty())
    }

    @Test fun changedEndpointDropsCredentialsAndPreservesManualCapacity() {
        val root = temp.newFolder().toPath()
        Library.open(root).use { library ->
            val settings = AiSettings(AssistantModelProfiles(root), SessionModel(root), library.shelfData)
            settings.saveVendor(vendor, slot, "local-test-token", false)
            settings.saveModels(listOf(sample))
            settings.config.setDefault(sample)
            settings.saveVendor(vendor.copy(base = "https://other.example/v1"), null, "", false)
            val runtime = resolveAssistantModel(root, "", settings.config)
            assertEquals("", runtime.key)
            assertEquals("https://other.example/v1", runtime.base)
            assertEquals(128000, runtime.contextWindow)
            assertThrows(IllegalArgumentException::class.java) { checkCredential(runtime.base, runtime.key) }
        }
    }

    @Test fun personaScopeAndCapacityAreCheckedBeforeSending() {
        val persona = AiTemplate(TemplateType.PERSONA, "作者", "冷静克制", scopes = setOf("正文"))
        val runtime = AssistantRuntimeModel(Api.Chat, vendor.base, "m", "", 0.8, 256, persona = persona)
        val messages = listOf("user" to "续写")
        assertEquals(messages, runtime.withPersona(messages, "聊天"))
        assertTrue(runtime.withPersona(messages, "正文").first().second.contains(persona.content))
        assertThrows(IllegalArgumentException::class.java) { runtime.copy(contextWindow = 400).withPersona(messages, "正文") }
    }

    @Test fun desktopSettingsSupportSmallAndLargeWindowsInBothThemes() {
        val root = temp.newFolder().toPath()
        Library.open(root).use { library ->
            val settings = AiSettings(AssistantModelProfiles(root), SessionModel(root), library.shelfData)
            settings.saveVendor(vendor, slot, "local-test-token", false)
            settings.saveModels(listOf(sample, sample.copy(id = java.util.UUID.randomUUID().toString(),
                label = "日常对话", model = "deepseek-v4-flash")))
            settings.config.setDefault(sample)
            settings.update(settings.catalog.copy(templates = listOf(AiTemplate(TemplateType.QUICK, "场景描写", "用感官细节描写场景。"))))
            SwingUtilities.invokeAndWait {
                try {
                    for (night in listOf(false, true)) {
                        setupUi(night)
                        var page = aiPage(library, settings.config, HomePage.MODELS)
                        page.addNotify()
                        fun children(root: Container): List<Container> = root.components.filterIsInstance<Container>().flatMap { listOf(it) + children(it) }
                        fun button(text: String) = children(page).filterIsInstance<JButton>().first { it.text == text }
                        for (width in listOf(706, 1020)) {
                            page.size = Dimension(width, if (width == 706) 565 else 700)
                            fun layout(root: Container) { root.doLayout(); root.components.filterIsInstance<Container>().forEach { layout(it) } }
                            repeat(3) { layout(page) }
                            val models = children(page).filterIsInstance<JList<*>>().single { it.name == "profiles.list" }
                            assertEquals(models.parent.width, models.width)
                            val image = BufferedImage(width, page.height, BufferedImage.TYPE_INT_RGB)
                            val g = image.createGraphics()
                            try { page.printAll(g) } finally { g.dispose() }
                            javax.imageio.ImageIO.write(image, "png", java.io.File("build/ai-$width-$night.png"))
                            for (text in listOf("添加模型", "添加供应商", "测试读取", "设为默认", "批量添加")) {
                                val btn = button(text)
                                assertTrue(text, btn.width >= 70 && btn.height >= 30 && btn.parent.bounds.width >= btn.x + btn.width)
                            }
                        }
                        page.removeNotify()
                        page = aiPage(library, settings.config, HomePage.PROMPTS)
                        assertTrue(children(page).filterIsInstance<JTextArea>().any { it.text == "用感官细节描写场景。" })
                        page = homeSettings(library, null, settings.config, {}, {}, {}, {}, {})
                        assertNotNull(button("选择背景图"))
                        assertFalse(children(page).filterIsInstance<JButton>().any { it.text in listOf("通用", "模型与供应商", "提示词库") })
                    }
                } finally { setupUi() }
            }
        }
    }
}
