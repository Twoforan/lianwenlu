package com.lianwenqi.desktop

import com.lianwenqi.app.ai.mergeUsage
import java.io.InputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.serialization.json.*

internal data class AssistantAnswer(val content: String, val reasoning: String = "", val truncated: Boolean = false, val usage: String = "",
                                    val calls: List<ChatCall> = emptyList())

/** SSE events are joined before JSON decoding, preserving UTF-8 characters across packets. */
internal class AssistantStreamParser(private val api: Api) {
    private val content = StringBuilder()
    private val reasoning = StringBuilder()
    private var truncated = false
    private val tools = ChatCallParser()
    var complete = false
        private set
    private var usage: JsonObject? = null
    private var usageText = ""
    private fun acceptUsage(update: JsonElement?) {
        if (update !is JsonObject) return
        val merged = usage?.let { mergeUsage(it, update) } ?: update
        usage = merged
        usageText = merged.toString()
    }

    fun event(data: String): AssistantAnswer {
        if (data == "[DONE]") { complete = true; return result() }
        val value = Json.parseToJsonElement(data).jsonObject
        tools.accept(value)
        require("error" !in value || value["error"] is JsonNull) { "生成中断，接口返回错误。" }
        acceptUsage(value["usage"])
        if (value.str("type") in setOf("response.completed", "response.incomplete")) complete = true
        if (api == Api.Anthropic) {
            val delta = value["delta"] as? JsonObject
            when (value.str("type")) {
                "content_block_delta" -> {
                    content.append(delta?.str("text").orEmpty())
                    reasoning.append(delta?.str("thinking").orEmpty())
                }
                "message_delta" -> if (delta?.str("stop_reason") == "max_tokens") truncated = true
                "message_stop" -> complete = true
            }
            acceptUsage((value["message"] as? JsonObject)?.get("usage"))
            return result()
        }
        acceptUsage((value["response"] as? JsonObject)?.get("usage"))
        if (api == Api.Chat) {
            val choice = (value["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
            if (!choice?.str("finish_reason").isNullOrBlank()) complete = true
            val delta = choice?.get("delta") as? JsonObject
            content.append(delta?.get("content")?.jsonPrimitive?.contentOrNull.orEmpty())
            reasoning.append(delta?.get("reasoning_content")?.jsonPrimitive?.contentOrNull.orEmpty())
            if (choice?.get("finish_reason")?.jsonPrimitive?.contentOrNull == "length") truncated = true
        } else {
            when (value["type"]?.jsonPrimitive?.contentOrNull) {
                "response.output_text.delta" -> content.append(value["delta"]?.jsonPrimitive?.contentOrNull.orEmpty())
                "response.reasoning_summary_text.delta", "response.reasoning_text.delta" ->
                    reasoning.append(value["delta"]?.jsonPrimitive?.contentOrNull.orEmpty())
                "response.incomplete" -> truncated = true
                "error", "response.failed" -> throw IllegalArgumentException("接口返回生成错误。")
            }
        }
        return result()
    }
    fun result() = AssistantAnswer(content.toString(), reasoning.toString(), truncated, usageText, tools.calls())
}

internal class AssistantJob {
    @Volatile var cancelled = false
    @Volatile var timedOut = false
    @Volatile var input: InputStream? = null
    fun check() {
        if (timedOut) throw IllegalArgumentException("请求超过三分钟，已保留收到的草稿。")
        if (cancelled || Thread.currentThread().isInterrupted) throw CancellationException()
    }
    fun cancel() { cancelled = true; runCatching { input?.close() } }
}

private val assistantDeadline = Executors.newSingleThreadScheduledExecutor { runnable ->
    Thread(runnable, "lianwenlu-request-timeout").apply { isDaemon = true }
}
internal fun <T> withAssistantDeadline(job: AssistantJob, minutes: Long = 3, action: () -> T): T {
    val finished = AtomicBoolean(false)
    val thread = Thread.currentThread()
    val deadline = assistantDeadline.schedule({
        if (finished.compareAndSet(false, true)) {
            job.timedOut = true; runCatching { job.input?.close() }; thread.interrupt()
        }
    }, minutes, TimeUnit.MINUTES)
    return try { action().also { job.check() } } catch (failure: Exception) {
        if (job.timedOut) throw IllegalArgumentException("请求超过三分钟，已保留收到的草稿。", failure)
        throw failure
    } finally { finished.set(true); deadline.cancel(false) }
}

internal class ChatRejected(code: Int, val rejectsStreamUsage: Boolean) : IllegalArgumentException("HTTP $code，接口不接受请求参数。")

private val streamUsageField = Regex("""(?<![a-z0-9_])(stream_options|include_usage)(?![a-z0-9_])""", RegexOption.IGNORE_CASE)

private fun InputStream.rejectsStreamUsage(): Boolean {
    // 仅检查有界的错误说明，不记录或展示反代返回的请求内容。
    val text = readNBytes(16 * 1024).toString(Charsets.UTF_8)
    val body = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()
        ?: return streamUsageField.containsMatchIn(text)
    val error = body["error"] as? JsonObject ?: body
    val field = error.str("param")
    if (field.isNotBlank()) return streamUsageField.containsMatchIn(field)
    if (listOf("message", "error", "detail").any { streamUsageField.containsMatchIn(error.str(it)) }) return true
    // 验证错误有时原样附带整个 input，只匹配被拒的字段路径。
    return (error["detail"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().any {
        streamUsageField.containsMatchIn(it["loc"].toString())
    }
}

internal fun runAssistantRequest(client: HttpClient, api: Api, request: HttpRequest, job: AssistantJob,
                                streaming: Boolean, progress: (AssistantAnswer) -> Unit): AssistantAnswer = withAssistantDeadline(job) {
    job.check()
    val response = client.send(request, HttpResponse.BodyHandlers.ofInputStream())
    response.body().use { input ->
        job.input = input
        job.check()
        if (response.statusCode() in setOf(400, 415, 422)) {
            throw ChatRejected(response.statusCode(), api == Api.Chat && streaming && input.rejectsStreamUsage())
        }
        require(response.statusCode() in 200..299) { "HTTP ${response.statusCode()}，请检查模型、接口和额度。" }
        if (!streaming) {
            val text = input.readNBytes(4 * 1024 * 1024).toString(Charsets.UTF_8)
            job.check()
            val json = Json.parseToJsonElement(text).jsonObject
            val truncated = if (api == Api.Chat) json["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("finish_reason")?.jsonPrimitive?.contentOrNull == "length" else
                json.str("status") == "incomplete" || json.str("stop_reason") == "max_tokens"
            val reasoning = if (api == Api.Chat) json["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("message")?.jsonObject
                ?.get("reasoning_content")?.jsonPrimitive?.contentOrNull.orEmpty() else
                (json["content"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().joinToString("") { it.str("thinking") }
            val calls = ChatCallParser().apply { accept(json) }.calls()
            val content = if (calls.isEmpty()) api.extract(text) else runCatching { api.extract(text) }.getOrDefault("")
            AssistantAnswer(content, reasoning, truncated, json["usage"]?.toString().orEmpty(), calls)
        } else {
            val parser = AssistantStreamParser(api)
            val data = mutableListOf<String>()
            var received = 0
            input.bufferedReader(Charsets.UTF_8).use { reader ->
                while (true) {
                    job.check()
                    val line = reader.readLine() ?: break
                    received += line.length
                    require(received <= 4 * 1024 * 1024) { "回复超过 4 MB，请缩小生成范围。" }
                    if (line.startsWith("data:")) data += line.removePrefix("data:").trimStart()
                    if (line.isEmpty() && data.isNotEmpty()) {
                        val event = data.joinToString("\n")
                        data.clear()
                        val answer = parser.event(event)
                        if (event == "[DONE]") break
                        progress(answer)
                    }
                }
                if (data.isNotEmpty()) progress(parser.event(data.joinToString("\n")))
            }
            require(parser.complete) { "连接提前结束，已保留收到的内容。" }
            parser.result().also { require(it.content.isNotBlank() || it.calls.isNotEmpty()) { "接口没有返回正文。" } }
        }
    }.also { job.input = null }
}

internal fun embeddingRequest(base: String, model: String, key: String, texts: List<String>): HttpRequest {
    require(model.isNotBlank() && texts.isNotEmpty()) { "请先配置向量模型。" }
    val validated = Api.Chat.url(base)
    val prefix = validated.toString().removeSuffix("/chat/completions")
    return HttpRequest.newBuilder(URI.create("$prefix/embeddings")).timeout(Duration.ofMinutes(3))
        .header("Content-Type", "application/json")
        .apply { if (key.isNotBlank()) header("Authorization", "Bearer ${key.trim()}") }
        .POST(HttpRequest.BodyPublishers.ofString(buildJsonObject {
            put("model", model.trim()); put("input", JsonArray(texts.map(::JsonPrimitive)))
        }.toString())).build()
}

internal fun runEmbeddings(client: HttpClient, request: HttpRequest, job: AssistantJob): List<List<Double>> = withAssistantDeadline(job) {
    job.check()
    val response = client.send(request, HttpResponse.BodyHandlers.ofInputStream())
    response.body().use { input ->
        job.input = input
        job.check()
        require(response.statusCode() in 200..299) { "向量接口 HTTP ${response.statusCode()}。" }
        val json = Json.parseToJsonElement(input.readNBytes(16 * 1024 * 1024).toString(Charsets.UTF_8)).jsonObject
        job.check()
        json.getValue("data").jsonArray.map { it.jsonObject }.sortedBy { it.getValue("index").jsonPrimitive.int }
            .map { row -> row.getValue("embedding").jsonArray.map { it.jsonPrimitive.double.also { n -> require(n.isFinite()) } } }
            .also { vectors -> require(vectors.isNotEmpty() && vectors.all { it.isNotEmpty() && it.size == vectors.first().size }) }
    }
}
