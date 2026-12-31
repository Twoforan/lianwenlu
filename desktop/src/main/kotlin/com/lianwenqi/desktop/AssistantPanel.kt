package com.lianwenqi.desktop

import com.lianwenqi.app.ai.OpenCodeGo
import com.lianwenqi.app.ai.ReasoningLevel
import com.lianwenqi.app.ai.reasoningPlan
import com.lianwenqi.desktop.EditorUi.accent
import com.lianwenqi.desktop.EditorUi.area
import com.lianwenqi.desktop.EditorUi.ink
import com.lianwenqi.desktop.EditorUi.input
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.line
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.desktop.EditorUi.scroll
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GridLayout
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.awt.Component
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.InputStream
import java.util.concurrent.Executors
import java.util.concurrent.Future
import javax.swing.JButton
import javax.swing.JList
import javax.swing.DefaultListModel
import javax.swing.JTabbedPane
import javax.swing.JLabel
import javax.swing.JSpinner
import javax.swing.SpinnerNumberModel
import javax.swing.JScrollPane
import javax.swing.ListSelectionModel
import javax.swing.BoxLayout
import javax.swing.DefaultListCellRenderer
import javax.swing.JSplitPane
import java.util.concurrent.CompletableFuture
import javax.swing.BorderFactory
import javax.swing.JCheckBox
import javax.swing.JComboBox
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JPasswordField
import javax.swing.SwingUtilities
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.encodeToString
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.LinkOption.NOFOLLOW_LINKS

internal enum class Api(val route: String) {
    Chat("chat/completions"), Responses("responses"), Anthropic("messages");

    fun url(base: String): URI {
        val prefix = base.trim().trimEnd('/')
        val uri = try { URI.create(if (prefix.endsWith("/$route")) prefix else "$prefix/$route") }
            catch (_: IllegalArgumentException) { throw IllegalArgumentException("请检查接口地址。") }
        require(uri.host != null && uri.userInfo == null && uri.query == null && uri.fragment == null &&
            (uri.scheme == "https" || (uri.scheme == "http" && uri.host in listOf("localhost", "127.0.0.1", "[::1]")))) {
            "请填写 HTTPS 接口地址，本机模型可使用 localhost 或 127.0.0.1 的 HTTP 地址。"
        }
        return uri
    }

    fun request(base: String, model: String, key: String, prompt: String): HttpRequest =
        requestMessages(base, model, key, listOf("user" to prompt))

    fun requestMessages(base: String, model: String, key: String, messages: List<Pair<String, String>>,
                        streaming: Boolean = false, temperature: Double = 0.8, maxTokens: Int = 4096,
                        tools: Set<String> = emptySet(), images: List<String> = emptyList(), imageIndex: Int = messages.lastIndex,
                        reasoning: Thinking? = null, conversationKey: String? = null,
                        includeStreamUsage: Boolean = true, strictOutputLimit: Boolean = false): HttpRequest {
        val prompt = messages.lastOrNull()?.second.orEmpty()
        require(model.isNotBlank() && prompt.isNotBlank()) { "请填写模型名称和写作要求。" }
        val payload = buildJsonObject {
            put("model", model.trim())
            put("stream", streaming)
            if (this@Api == Chat && streaming && includeStreamUsage) {
                put("stream_options", buildJsonObject { put("include_usage", true) })
            }
            // A revision batch must stay inside its remaining window even with extended thinking.
            val budget = reasoning?.takeUnless {
                strictOutputLimit && this@Api == Anthropic &&
                    ReasoningLevel.budgetTokens(reasoningPlan(model, it.level).level) + 1024 > maxTokens
            }?.write(this, this@Api, model) ?: 0
            if (budget == 0) put("temperature", if (this@Api == Anthropic) temperature.coerceAtMost(1.0) else temperature)
            if (this@Api == Anthropic) put("max_tokens", if (strictOutputLimit) maxTokens else maxOf(maxTokens.takeIf { it > 0 } ?: 8192, budget + 1024))
            else if (maxTokens > 0) put(if (this@Api == Responses) "max_output_tokens" else "max_tokens", maxTokens)
            if (tools.isNotEmpty()) put("tools", JsonArray(tools.map { chatTool(this@Api, it) }))
            if (this@Api == Anthropic) {
                val system = messages.filter { it.first == "system" }.joinToString("\n\n") { it.second }
                if (system.isNotBlank()) put("system", system)
            }
            if (this@Api == Responses && messages.size == 1 && images.isEmpty()) put("input", prompt)
            else put(if (this@Api != Responses) "messages" else "input", buildJsonArray {
                messages.forEachIndexed { index, (role, text) ->
                    if (this@Api == Anthropic && role == "system") return@forEachIndexed
                    add(buildJsonObject {
                    put("role", role)
                    if (index != imageIndex || images.isEmpty()) put("content", text)
                    else put("content", buildJsonArray {
                        add(buildJsonObject { put("type", if (this@Api != Responses) "text" else "input_text"); put("text", text) })
                        images.forEach { url -> add(buildJsonObject {
                            if (this@Api == Chat) {
                                put("type", "image_url"); put("image_url", buildJsonObject { put("url", url) })
                            } else if (this@Api == Anthropic) {
                                put("type", "image")
                                put("source", buildJsonObject {
                                    put("type", "base64")
                                    put("media_type", url.substringAfter("data:").substringBefore(';'))
                                    put("data", url.substringAfter(','))
                                })
                            } else { put("type", "input_image"); put("image_url", url) }
                        }) }
                    })
                }) }
            })
        }
        val endpoint = url(base)
        return HttpRequest.newBuilder(endpoint).timeout(Duration.ofMinutes(3))
            .header("Content-Type", "application/json")
            .apply {
                if (OpenCodeGo.isGenerationEndpoint(endpoint)) {
                    header("User-Agent", "Lianwenlu/${DesktopUpdates.current} (Desktop)")
                    header(OpenCodeGo.SESSION_HEADER, OpenCodeGo.sessionId(conversationKey))
                }
                if (this@Api == Anthropic) {
                    header("anthropic-version", "2023-06-01")
                    if (key.isNotBlank()) header("x-api-key", key.trim())
                } else if (key.isNotBlank()) header("Authorization", "Bearer ${key.trim()}")
            }
            .POST(HttpRequest.BodyPublishers.ofString(payload.toString())).build()
    }

    fun extract(raw: String): String = extract(Json.parseToJsonElement(raw) as JsonObject)

    fun extract(response: JsonObject): String {
        fun JsonObject.text(name: String) = (get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content
        val answer = when (this) {
            Chat -> {
                val first = (response["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
                (first?.get("message") as? JsonObject)?.text("content")
            }
            Anthropic -> (response["content"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
                .filter { it.text("type") == "text" }.mapNotNull { it.text("text") }.joinToString("\n")
            Responses -> response.text("output_text") ?: (response["output"] as? JsonArray).orEmpty()
                .filterIsInstance<JsonObject>().flatMap { (it["content"] as? JsonArray).orEmpty() }
                .filterIsInstance<JsonObject>().filter { it.text("type") == "output_text" }
                .mapNotNull { it.text("text") }.joinToString("\n")
        }
        return requireNotNull(answer?.takeIf { it.isNotBlank() }) { "接口没有返回正文。" }
    }
}

/** Shared only for the lifetime of this window. Book settings store a model name, never a key. */
internal class SessionModel(private val preferencesRoot: Path? = null) {
    val storageRoot get() = preferencesRoot
    var base = "https://api.openai.com/v1"
    var profileId = ""
    var name = ""
    var api = Api.Chat
    var key = ""
    var temperature = 0.8
    var maxTokens = 4096
    var streaming = true
    var antiTruncation = true
    var embeddingBase = "https://api.openai.com/v1"
    var embeddingModel = ""
    var embeddingKey = ""
    var automaticSummary = false
    var styleSampleLimit = 3
    var memoryLimit = 6
    var summaryMinWords = 0
    var summaryMaxWords = 500
    var contentMinWords = 0
    var contentMaxWords = 6000
    private var settingsWritable = true
    private var settingsSnapshot: String? = null
    init {
        preferencesRoot?.resolve("model-settings.json")?.let { file ->
            runCatching {
                if (Files.exists(file, NOFOLLOW_LINKS)) {
                    require(Files.isRegularFile(file, NOFOLLOW_LINKS))
                    val text = Files.readString(file)
                    val saved = Json.decodeFromString<AssistantPreferences>(text)
                    profileId = saved.profileId; base = saved.base; name = saved.model; api = Api.valueOf(saved.api)
                    temperature = saved.temperature.coerceIn(0.0, 2.0); maxTokens = saved.maxTokens.coerceAtLeast(0)
                    streaming = saved.streaming; antiTruncation = saved.antiTruncation; automaticSummary = saved.automaticSummary
                    embeddingBase = saved.embeddingBase; embeddingModel = saved.embeddingModel; settingsSnapshot = text
                    styleSampleLimit = saved.styleSampleLimit.coerceIn(0, 20)
                    memoryLimit = saved.memoryLimit.coerceIn(1, 20)
                    summaryMinWords = saved.summaryMinWords.coerceIn(0, 200000); summaryMaxWords = if (saved.summaryMaxWords <= 0) 0 else saved.summaryMaxWords.coerceIn(summaryMinWords, 200000)
                    contentMinWords = saved.contentMinWords.coerceIn(0, 200000); contentMaxWords = if (saved.contentMaxWords <= 0) 0 else saved.contentMaxWords.coerceIn(contentMinWords, 200000)
                }
            }.onFailure { settingsWritable = false }
        }
    }
    fun persist() {
        val file = preferencesRoot?.resolve("model-settings.json") ?: return
        require(settingsWritable) { "模型设置文件读取失败，原文件已保留。" }
        val current = if (Files.notExists(file, NOFOLLOW_LINKS)) null else {
            require(Files.isRegularFile(file, NOFOLLOW_LINKS)); Files.readString(file)
        }
        require(current == settingsSnapshot) { "模型设置已被外部修改，请重新启动后配置。" }
        val text = Json.encodeToString(AssistantPreferences(base, name, api.name, temperature, maxTokens, streaming,
            antiTruncation, automaticSummary, embeddingBase, embeddingModel, styleSampleLimit,
            summaryMinWords, summaryMaxWords, contentMinWords, contentMaxWords, memoryLimit, profileId))
        atomicWrite(file, text.toByteArray(Charsets.UTF_8)); settingsSnapshot = text
    }

    fun configure(parent: java.awt.Component, data: ShelfData): Boolean {
        if (preferencesRoot != null) return try {
            manageModelProfiles(parent, preferencesRoot, this, data)
        } catch (failure: Exception) {
            JOptionPane.showMessageDialog(dialogOwner(parent), failure.message, "配置模型", JOptionPane.ERROR_MESSAGE)
            false
        }
        val address = input("接口根地址", base)
        val model = input("模型名称", name)
        val secret = JPasswordField(key)
        val protocol = JComboBox(arrayOf("Chat Completions", "Responses", "Anthropic Messages")).apply { selectedIndex = api.ordinal }
        val form = JPanel(GridLayout(0, 1, 0, 5)).apply {
            preferredSize = Dimension(405, 325)
            add(label("接口类型")); add(protocol)
            add(label("接口根地址（含版本路径，如 /v1）")); add(address)
            add(label("默认模型名称")); add(model)
            add(label("API Key，本机服务可留空")); add(secret)
            add(label("密钥仅本次运行有效。发出请求可能产生费用。", 12))
        }
        var confirmed = false
        shelfDialog(parent, "配置模型", form, "确定", model) {
            val chosen = Api.entries[protocol.selectedIndex]
            chosen.url(address.text)
            val value = model.text.trim()
            require(value.isNotBlank()) { "请填写默认模型名称。" }
            if (value !in data.state.models) data.update { it.copy(models = it.models + value) }
            name = value
            base = address.text.trim()
            api = chosen
            key = String(secret.password)
            persist()
            confirmed = true
        }
        return confirmed
    }
}
