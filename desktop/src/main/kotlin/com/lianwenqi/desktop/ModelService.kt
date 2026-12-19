package com.lianwenqi.desktop

import com.lianwenqi.app.ai.ReasoningLevel
import com.lianwenqi.app.ai.ReasoningStyle
import com.lianwenqi.app.ai.reasoningPlan
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

@Serializable
internal data class Thinking(val enabled: Boolean = true, val level: String = "max") {
    fun write(body: JsonObjectBuilder, api: Api, model: String): Int = with(body) {
        val plan = reasoningPlan(model, level)
        val budget = ReasoningLevel.budgetTokens(plan.level)
        when (plan.style) {
            ReasoningStyle.OPENAI_EFFORT -> if (enabled) {
                val effort = ReasoningLevel.effortValue(plan.level)
                if (api == Api.Chat) put("reasoning_effort", effort)
                if (api == Api.Responses) putJsonObject("reasoning") { put("effort", effort) }
            }
            ReasoningStyle.DEEPSEEK -> if (api == Api.Chat)
                put("reasoning_effort", if (enabled) ReasoningLevel.deepseekEffortValue(plan.level) else "none")
            ReasoningStyle.ANTHROPIC -> if (enabled && api == Api.Anthropic) {
                putJsonObject("thinking") { put("type", "enabled"); put("budget_tokens", budget) }
                return budget
            }
            ReasoningStyle.QWEN -> if (api == Api.Chat) putJsonObject("chat_template_kwargs") {
                put("enable_thinking", enabled)
                if (enabled) put("thinking_budget", budget)
            }
            ReasoningStyle.TOGGLE -> if (api == Api.Chat) putJsonObject("thinking") {
                put("type", if (enabled) "enabled" else "disabled")
            }
            ReasoningStyle.UNSUPPORTED -> Unit
        }
        0
    }
}

internal data class RemoteModel(val id: String, val window: Int = 0) {
    override fun toString() = id + if (window > 0) "    ·    $window tokens" else ""
}

internal fun parseRemoteModels(text: String): List<RemoteModel> {
    val response = Json.parseToJsonElement(text)
    val rows = (response as? JsonArray) ?: (response as? JsonObject)?.get("data") as? JsonArray
        ?: throw IllegalArgumentException("接口未返回可识别的模型列表，请检查地址是否包含版本路径。")
    return rows.filterIsInstance<JsonObject>().mapNotNull { item ->
        val id = (item["id"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val size = listOf(item["context_length"], item["context_window"], item["max_context_length"],
            item["max_input_tokens"], item["max_model_len"], (item["top_provider"] as? JsonObject)?.get("context_length"))
            .firstNotNullOfOrNull { (it as? JsonPrimitive)?.intOrNull?.takeIf { n -> n > 0 } }
        RemoteModel(id, size ?: 0)
    }.distinctBy { it.id }.sortedBy { it.id.lowercase() }
}

internal fun checkCredential(base: String, value: String) {
    require(value.isNotBlank() || Api.Chat.url(base).host in listOf("localhost", "127.0.0.1", "[::1]")) {
        "请在「编辑密钥」中补填 API Key。"
    }
    require(value.all { it.code in 33..126 }) { "API Key 含有空格、换行或非英文字符。" }
}

internal class ModelService(private val vendor: Vendor, private val account: ModelAccount, private val value: String) {
    private val api = account.api
    val endpoint = api.url(vendor.base)
    val listing = URI.create(endpoint.toString().removeSuffix("/" + api.route) + "/models")
    init {
        require(account.enabled) { "请先启用密钥。" }
        checkCredential(vendor.base, value)
    }

    fun fetch(): List<RemoteModel> {
        val request = HttpRequest.newBuilder(listing).timeout(Duration.ofSeconds(30)).apply {
            if (api == Api.Anthropic) {
                header("anthropic-version", "2023-06-01")
                if (value.isNotEmpty()) header("x-api-key", value)
            } else if (value.isNotEmpty()) header("Authorization", "Bearer $value")
        }.build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofInputStream())
        return response.body().use { input ->
            when (val code = response.statusCode()) {
                401, 403 -> error("HTTP $code，密钥无效或没有访问权限。")
                404 -> error("HTTP 404，请检查根地址是否需要 /v1。")
                429 -> error("HTTP 429，请检查额度或稍后再试。")
                !in 200..299 -> error("读取失败，HTTP $code。")
            }
            val bytes = input.readNBytes(8 * 1024 * 1024 + 1)
            require(bytes.size <= 8 * 1024 * 1024) { "读取失败，模型列表过大。" }
            parseRemoteModels(bytes.toString(Charsets.UTF_8))
        }
    }

    fun test(profile: AssistantModelProfile): String {
        require(profile.accountRef == account.id)
        val request = api.requestMessages(vendor.base, profile.model, value, listOf("user" to "请只回复 OK"),
            maxTokens = 64, temperature = 0.0)
        return runAssistantRequest(client, api, request, AssistantJob(), false) {}.content.trim().take(40)
    }

    companion object {
        private val client by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(12)).build() }
    }
}
