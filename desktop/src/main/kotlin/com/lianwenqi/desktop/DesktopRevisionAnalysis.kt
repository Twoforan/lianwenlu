package com.lianwenqi.desktop

import com.lianwenqi.app.agent.revision.Review
import com.lianwenqi.app.agent.revision.RevisionCall
import com.lianwenqi.app.agent.revision.RevisionEdits
import com.lianwenqi.app.agent.revision.RevisionInput
import com.lianwenqi.app.agent.revision.RevisionPlanner
import com.lianwenqi.app.agent.revision.RevisionProtocol
import com.lianwenqi.app.agent.revision.RevisionSource
import com.lianwenqi.app.agent.revision.Schedule
import com.lianwenqi.app.ai.CacheUsage
import com.lianwenqi.app.ai.CacheUsageParser
import com.lianwenqi.app.ai.Usage
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.sync.newId
import java.io.IOException
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpTimeoutException
import java.nio.ByteBuffer
import java.time.Duration
import java.util.concurrent.Flow
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
internal data class RevisionResultPart(val stage: String, val key: String, val content: String)

private val Schedule.routeLabel: String get() = when {
    extract.isNotEmpty() -> "提取事实 ${extract.size} 批 · 统一整合 ${compare.size} 次"
    compare.singleOrNull()?.stage == RevisionPlanner.DIRECT -> "整包直发"
    else -> "分组整理 ${compare.size} 次"
}

/** Use the same assembled calls as analysis. Integration sizes are provisional until facts exist. */
internal fun RevisionInput.estimateRequests(originals: List<RevisionSource>): String {
    val schedule = RevisionPlanner(this).plan(originals)
    val effective = RevisionPlanner.window(window)
    val provisional = schedule.extract.isNotEmpty()
    val calls = schedule.extract + schedule.compare
    return buildString {
        appendLine("${schedule.routeLabel} · 预计 ${schedule.expected} 次请求")
        appendLine("预计输入 ${calls.sumOf { it.tokens }} Token" + if (provisional) "（暂不含待提取的事实）" else "")
        appendLine("模型：$modelName · 窗口 $effective Token · 每次输入预算 ${effective / 2} Token")
        if (window <= 0) appendLine("未配置窗口，按计划模式默认值估算，不代表供应商实际支持。")
        if (provisional) appendLine("提取完成后会重新估算整合用量。需要追加请求时，会先征得你的同意。")
        appendLine("\n《$bookTitle》 · 读 ${items.size} 条大纲，可改 ${items.count(::editable)} 条")
        appendLine("允许新增：" + additions.joinToString("、", transform = ::outlineCategory).ifEmpty { "无" })
        appendLine("已启用 ${rules.size} 条规则 · 写入前需审核确认")
        if (sources.isEmpty()) appendLine("仅整理已有大纲，不发送新原文。")
        else {
            appendLine("去重后 ${sources.size} 份资料，共 ${sources.sumOf { it.chars.toLong() }} 字符")
            sources.forEachIndexed { i, s -> appendLine("s${i + 1}　${s.label} · ${s.chars} 字符") }
        }
        appendLine("\n分批明细（本地估算）")
        calls.forEachIndexed { i, call ->
            val note = if (provisional && call.stage == RevisionPlanner.COMPARE) "，未含待提取事实" else ""
            appendLine("${i + 1}. ${call.stage} · ${call.tokens} Token$note")
        }
        append("\n仅在本机估算，未向模型发送资料。点击「分析」时将按当时的内容重新核算。")
    }
}

@Serializable
internal data class RevisionProgress(
    val label: String = "正在核对全文与预算", val expected: Int = 0, val attempts: Int = 0, val estimate: Long = 0,
    val inflight: String = "", val smaller: Int = 0, val extra: Int = 0, val approved: Int = 0,
    val completed: List<RevisionResultPart> = emptyList(), val prompt: Long? = 0, val output: Long? = 0,
    val cached: Long? = 0, val elapsed: Long = 0, val conversationKey: String = newId()
) {
    val needsConsent get() = inflight.isNotEmpty() || extra > approved
    val usage get() = "预计 $expected 次 · 已请求 $attempts 次 · 累计预计输入 $estimate Token\n" +
        "输入 ${prompt ?: "未知"} / 输出 ${output ?: "未知"} · 缓存 ${cached ?: "未知"} · ${elapsed / 1000}s"
    val route: String get() {
        val extracted = completed.count { it.stage == RevisionPlanner.EXTRACT }
        val compared = completed.count { it.stage == RevisionPlanner.COMPARE }
        return when {
            extracted > 0 -> "提取事实 $extracted 批 · 统一整合 $compared 次"
            compared > 0 -> "分组整理 $compared 次"
            else -> "整包直发"
        }
    }

    fun allowRetry() = copy(inflight = "", approved = extra, label = "已确认继续")
}

internal class RevisionPending(message: String) : Exception(message)
private class SmallerWindow(val window: Int) : Exception()
private class RevisionFailure(message: String, val window: Int? = null) : Exception(message)

private const val REVISION_MINUTES = 20L
private val revisionClient by lazy {
    HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(12)).followRedirects(HttpClient.Redirect.NEVER)
        .version(HttpClient.Version.HTTP_1_1).build()
}

/** The JDK may re-subscribe to a publisher on transport recovery. Never replay a paid POST. */
private class OneShotBody(private val body: HttpRequest.BodyPublisher) : HttpRequest.BodyPublisher {
    private val used = AtomicBoolean()
    override fun contentLength() = body.contentLength()
    override fun subscribe(subscriber: Flow.Subscriber<in ByteBuffer>) {
        if (used.compareAndSet(false, true)) body.subscribe(subscriber) else {
            subscriber.onSubscribe(object : Flow.Subscription {
                override fun request(n: Long) = Unit
                override fun cancel() = Unit
            })
            subscriber.onError(IOException("计划请求禁止重复发送"))
        }
    }
}

private fun contextWindowHint(error: String): Int? {
    // Some gateways echo the entire request, including the user's novel, alongside validation errors.
    val message = if (error.trimStart().startsWith('{')) {
        val root = runCatching { Json.parseToJsonElement(error).jsonObject }.getOrNull() ?: return null
        val rejection = root["error"] as? JsonObject ?: root
        rejection.str("message").ifBlank { root.str("error") }
    } else error.lineSequence().firstOrNull().orEmpty()
    return Regex("""(?i)maximum context length (?:is|of) ([0-9]+(?:,[0-9]{3})*) tokens\b""").find(message)
        ?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
}

internal fun sendRevisionOnce(request: HttpRequest, job: AssistantJob,
                              timeout: Duration = Duration.ofMinutes(REVISION_MINUTES)): String = withAssistantDeadline(job, REVISION_MINUTES) {
    job.check()
    val once = HttpRequest.newBuilder(request) { _, _ -> true }.timeout(timeout)
        .POST(OneShotBody(request.bodyPublisher().get())).build()
    val response = revisionClient.send(once, HttpResponse.BodyHandlers.ofInputStream())
    try {
        response.body().use { stream ->
            job.input = stream
            job.check()
            val code = response.statusCode()
            if (code !in 200..299) {
                // Accept only an explicit numeric context refusal. Never expose an echoed request in the log.
                val hint = if (code == 400) contextWindowHint(stream.readNBytes(16 * 1024).decodeToString()) else null
                throw RevisionFailure("请求被拒绝（HTTP $code）", hint)
            }
            val limit = 32 * 1024 * 1024
            val bytes = stream.readNBytes(limit + 1)
            if (bytes.size > limit) throw RevisionFailure("模型响应超过 32 MiB，请缩小范围")
            bytes.decodeToString(throwOnInvalidSequence = true)
        }
    } finally { job.input = null }
}

/** A parseable prefix or a mixed text/tool response cannot grant a write. */
private fun Api.revisionContent(root: JsonObject): String {
    fun JsonObject.absent(key: String) = this[key] == null || this[key] is JsonNull
    val complete = root.absent("error") && when (this) {
        Api.Chat -> {
            val choice = root["choices"]?.jsonArray?.singleOrNull()?.jsonObject
            val message = choice?.get("message")?.jsonObject
            choice?.str("finish_reason") == "stop" && message != null && message.absent("function_call") &&
                message.absent("refusal") && (message.absent("tool_calls") || message["tool_calls"]!!.jsonArray.isEmpty())
        }
        Api.Responses -> root.str("status") == "completed" && root.absent("incomplete_details") &&
            root["output"]?.jsonArray.orEmpty().all { item ->
                val row = item.jsonObject
                row.str("type") == "reasoning" || (row.str("type") == "message" &&
                    row.str("status") in setOf("", "completed") &&
                    row["content"]?.jsonArray.orEmpty().all { it.jsonObject.str("type") == "output_text" })
            }
        Api.Anthropic -> root.str("stop_reason") in setOf("end_turn", "stop_sequence") &&
            root["content"]?.jsonArray.orEmpty().all { it.jsonObject.str("type") in setOf("text", "thinking", "redacted_thinking") }
    }
    if (!complete) throw RevisionFailure("模型输出被截断、缺少结束标记或包含未授权调用")
    return extract(root)
}

/** Called off the EDT. checkpoint must synchronously verify the task and persist each send permit. */
internal fun analyzeRevision(
    input: RevisionInput, sources: List<RevisionSource>, all: List<OutlineItem>, model: AssistantRuntimeModel,
    job: AssistantJob, progress: RevisionProgress, checkpoint: (RevisionProgress) -> Unit
): Review {
    job.check()
    var p = progress
    if (p.inflight.isNotEmpty()) throw RevisionPending("上次请求可能已计费，请确认是否重试该批。")
    if (p.needsConsent) throw RevisionPending(p.label)
    require(input.version == 1 && (input.items.isNotEmpty() || sources.isNotEmpty())) { "大纲任务快照无效，请重新分析。" }
    require(sources.all { it.stamp.chars == it.text.length && it.stamp.digest == revisionDigest(it.text) }) {
        "原文已变化，请重新分析。"
    }
    checkCredential(model.base, model.key)
    fun store(next: RevisionProgress) {
        job.check()
        checkpoint(next)
        p = next
    }
    fun <T> request(call: RevisionCall, index: Int, decode: (String) -> T): T {
        job.check()
        val window = RevisionPlanner.window(p.smaller.takeIf { it > 0 } ?: input.window)
        require(RevisionPlanner.fits(call.tokens, window)) { "本批输入超过预算，请重新分析。" }
        val key = revisionDigest(call.turns.joinToString("\u0000") { it.content })
        p.completed.getOrNull(index)?.let {
            require(it.stage == call.stage && it.key == key) { "分批或资料已变化，请重新分析。" }
            return decode(it.content)
        }
        check(index == p.completed.size && !p.needsConsent) { "计划检查点已变化，请重新分析。" }
        val limit = minOf(input.output.takeIf { it > 0 } ?: 16384, window - call.tokens.toInt())
        val request = model.api.requestMessages(model.base, model.model, model.key, call.turns.map { it.role to it.content },
            temperature = model.temperature, maxTokens = limit, reasoning = model.thinking, strictOutputLimit = true,
            conversationKey = p.conversationKey)
        val before = p
        val position = index + if (p.smaller > 0) 2 else 1
        val label = "${call.stage} $position/${p.expected} · 预计 ${call.tokens} Token"
        // Closing while this permit is outstanding leaves usage unknown and requires manual consent.
        store(p.copy(label = label, inflight = key, attempts = p.attempts + 1, estimate = p.estimate + call.tokens,
            prompt = null, output = null, cached = null))
        val started = System.nanoTime()
        var usage = CacheUsage()
        fun total(previous: Long?, n: Int?) = if (previous == null || n == null) null else previous + n
        fun measured() = p.copy(prompt = total(before.prompt, usage.promptTokens), output = total(before.output, usage.completionTokens),
            cached = total(before.cached, usage.cachedTokens), elapsed = p.elapsed + (System.nanoTime() - started) / 1_000_000)
        val content: String
        val value: T
        try {
            val raw = sendRevisionOnce(request, job)
            val root = Json.parseToJsonElement(raw).jsonObject
            val counters = root["usage"]?.let(::Usage)
            usage = when (model.api) {
                Api.Chat -> CacheUsageParser.fromChatCompletion(counters)
                Api.Responses -> CacheUsageParser.fromResponses(counters)
                Api.Anthropic -> CacheUsageParser.fromAnthropic(counters)
            }
            content = model.api.revisionContent(root)
            value = decode(content)
        } catch (e: Exception) {
            if (job.timedOut) throw RevisionPending("模型请求超时，可能已计费，未自动重发。")
            job.check()
            val smaller = (e as? RevisionFailure)?.window?.takeIf {
                call.stage == RevisionPlanner.DIRECT && p.smaller == 0 && it in 1 until window && it < call.tokens
            }
            val failure = when (e) {
                is RevisionFailure -> e.message.orEmpty()
                is HttpTimeoutException -> "模型请求超时，可能已计费"
                is IOException, is InterruptedException -> "网络中断，可能已计费"
                else -> "返回格式、字段、权限或证据校验未通过"
            }
            store(measured().copy(label = failure, smaller = smaller ?: p.smaller, inflight = if (smaller == null) key else ""))
            if (smaller != null) throw SmallerWindow(smaller)
            throw RevisionPending("$failure。未自动重发，重试可能产生费用。")
        }
        store(measured().copy(label = "$label · 已保存", inflight = "", completed = p.completed + RevisionResultPart(call.stage, key, content)))
        return value
    }

    fun process(window: Int): Review {
        val planner = RevisionPlanner(input, window)
        val schedule = planner.plan(sources)
        val expected = schedule.expected + if (p.smaller > 0) 1 else 0
        val reason = if (p.smaller > 0) "窗口拒绝后改用 ${p.smaller} Token · " else ""
        store(p.copy(label = "$reason${schedule.routeLabel} · 预计 $expected 次 · ${input.items.size} 条大纲", expected = expected))
        val facts = schedule.extract.flatMapIndexed { i, call ->
            request(call, i) { RevisionProtocol.facts(it, call.evidence) }
        }
        val compare = if (schedule.extract.isEmpty()) schedule.compare else planner.comparisons(facts)
        val extra = compare.size - schedule.compare.size
        if (extra > p.approved) {
            val tokens = compare.drop(schedule.compare.size).sumOf { it.tokens }
            val prompt = "归并需追加 $extra 次请求，预计额外 $tokens Token，是否继续？"
            store(p.copy(label = prompt, extra = extra))
            throw RevisionPending(prompt)
        }
        if (extra > 0) store(p.copy(expected = expected + extra))
        val responses = compare.mapIndexed { i, call ->
            request(call, schedule.extract.size + i) { RevisionProtocol.changes(it, input, call.ids, call.evidence) }
        }
        require(p.completed.size == schedule.extract.size + compare.size) { "已完成批次与计划不符，请重新分析。" }
        return RevisionEdits.review(input, responses, all)
    }
    val review = try { process(p.smaller.takeIf { it > 0 } ?: input.window) } catch (e: SmallerWindow) { process(e.window) }
    store(p.copy(label = review.status))
    return review
}
