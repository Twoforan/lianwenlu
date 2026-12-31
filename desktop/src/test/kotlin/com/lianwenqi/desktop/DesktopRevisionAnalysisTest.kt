package com.lianwenqi.desktop

import com.lianwenqi.app.agent.revision.*
import com.lianwenqi.app.data.entity.OutlineItem
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.http.HttpTimeoutException
import java.time.Duration
import java.util.concurrent.CancellationException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class DesktopRevisionAnalysisTest {
    private val empty = """{"version":1,"changes":[],"conflicts":[]}"""
    private val noFacts = """{"version":1,"facts":[]}"""
    private fun chat(content: String, stop: String = "stop") = 200 to
        """{"choices":[{"finish_reason":"$stop","message":{"content":${JsonPrimitive(content)}}}],"usage":{"prompt_tokens":55,"completion_tokens":12,"prompt_tokens_details":{"cached_tokens":20}}}"""

    private fun source(text: String) = RevisionSource(SourceStamp("s1", "正文", text.length, revisionDigest(text)), text)
    private fun row(id: Int, content: String = "出场$id") = OutlineItem(id = id.toLong(), bookId = 1,
        category = "CHARACTER", title = "人物$id", content = content, sortOrder = id)
    private fun input(sources: List<RevisionSource>, window: Int = 0, rows: List<OutlineItem> = listOf(row(1))) =
        RevisionInput(RevisionScope(1), "整理大纲", listOf("优先核对身份"), rows, listOf("CHARACTER"), emptyMap(), emptySet(),
            sources.map { it.stamp }, 1, "test-model", "local", window, 16000, "ASK_EVERY_TIME", "测试书")
    private val requests = CopyOnWriteArrayList<JsonObject>()
    private var progress = RevisionProgress()
    private fun JsonObject.user() = getValue("messages").jsonArray.last().jsonObject.str("content")

    private fun mock(reply: (Int, JsonObject) -> Pair<Int, String>, test: (AssistantRuntimeModel) -> Unit) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/") { exchange ->
            exchange.use {
                val body = Json.parseToJsonElement(it.requestBody.readBytes().decodeToString()).jsonObject
                requests += body
                val (code, text) = reply(requests.size, body)
                if (code == 0) return@use // Simulate lost transport after the POST arrived.
                if (code == 307) it.responseHeaders.add("Location", "/v1/replayed")
                val bytes = text.encodeToByteArray()
                it.sendResponseHeaders(code, bytes.size.toLong())
                it.responseBody.write(bytes)
            }
        }
        server.start()
        try {
            test(AssistantRuntimeModel(Api.Chat, "http://127.0.0.1:${server.address.port}/v1", "test-model", "", 0.7, 16000,
                webSearch = true, preset = "不应注入的提示词", persona = AiTemplate(TemplateType.PERSONA, "写手", "不应注入的人格")))
        } finally { server.stop(0) }
    }

    private fun run(model: AssistantRuntimeModel, sources: List<RevisionSource>, snapshot: RevisionInput = input(sources),
                    job: AssistantJob = AssistantJob()) = analyzeRevision(snapshot, sources, snapshot.items, model, job, progress) {
        progress = Json.decodeFromString<RevisionProgress>(Json.encodeToString(it))
    }

    @Test fun assembledBudgetHasExactHalfWindowBoundary() {
        listOf(0 to 500000L, -1 to 500000L, 128000 to 64000L, 1000001 to 500000L, 2000000 to 1000000L).forEach { (window, half) ->
            assertTrue(RevisionPlanner.fits(half, window))
            assertFalse(RevisionPlanner.fits(half + 1, window))
        }
        val sources = listOf(source("甲".repeat(4000)))
        val full = input(sources, 10000, listOf(row(1, "乙".repeat(1800))))
        assertTrue(RevisionPlanner(full).plan(sources).extract.isNotEmpty())
        assertTrue(RevisionPlanner(full.copy(items = emptyList())).plan(sources).extract.isEmpty())
    }

    @Test fun localEstimateMatchesRealCallsAndMarksUnknownIntegrationCosts() {
        val sources = listOf(source("甲".repeat(7200)))
        val direct = input(sources)
        val estimate = direct.estimateRequests(sources)
        assertTrue("整包直发 · 预计 1 次请求" in estimate && "窗口 1000000 Token" in estimate)
        assertTrue("读 1 条大纲，可改 1 条" in estimate && "7200 字符" in estimate)
        assertFalse("甲甲" in estimate || "人物1" in estimate)
        val split = input(sources, 10000)
        val report = split.estimateRequests(sources)
        assertTrue("提取事实 2 批 · 统一整合 1 次 · 预计 3 次请求" in report)
        assertTrue("暂不含待提取的事实" in report && "每次输入预算 5000 Token" in report)
        assertTrue(requests.isEmpty())
        mock({ n, _ -> chat(if (n == 2 || n == 3) noFacts else empty) }) { model ->
            run(model, sources, direct)
            assertEquals(1, requests.size)
            assertTrue("预计输入 ${progress.estimate} Token" in estimate)
            progress = RevisionProgress()
            run(model, sources, split)
            assertEquals(4, requests.size)
            assertTrue("预计输入 ${progress.estimate} Token" in report)
        }
    }

    @Test fun fullTextAndAllRowsOnceWithoutToolsHistoryOrPersona() {
        val sources = listOf(source("首段" + "甲".repeat(150000) + "中段" + "乙".repeat(150000) + "尾段"))
        val rows = (1..500).map { if (it == 51) row(it, "丙".repeat(750) + "完整字段") else row(it) }
        val snapshot = input(sources, rows = rows)
        val changed = (1L..100L).map { Change("RENAME", targetId = it, title = "新人物$it", reason = "身份揭露", evidence = listOf("o$it")) }
        val response = chat(Json.encodeToString(RevisionResponse(1, changed, emptyList())))
        mock({ _, _ -> response }) { model ->
            val review = run(model, sources, snapshot)
            assertEquals(100, review.proposals.size)
            assertEquals(1, progress.attempts)
            assertEquals(55L, progress.prompt)
            assertEquals(12L, progress.output)
            assertEquals(20L, progress.cached)
            assertTrue(progress.estimate in 300000L..500000L)
            // A crash after receiving the last batch may reconstruct the review without a new POST.
            assertEquals(review, run(model, sources, snapshot))
            val body = requests.single()
            assertEquals("false", body.str("stream"))
            assertEquals("16000", body.str("max_tokens"))
            assertTrue("tools" !in body && "stream_options" !in body)
            assertFalse("不应注入" in body.toString())
            assertTrue("优先核对身份" in body.toString())
            assertTrue(sources.single().text in body.user())
            assertTrue("完整字段" in body.user() && "人物500" in body.user())
        }
    }

    @Test fun manualRetryOnlyReplaysFailedBatchAndIntegrationUsesOnlyFacts() {
        val sources = listOf(source("剑客出现" + "甲".repeat(7200) + "剑客就是林玄"))
        val snapshot = input(sources, 10000)
        mock({ n, body -> when (n) {
            1, 3 -> {
                val key = body.user().lineSequence().first { it.startsWith("s1.p") }.substringBefore(' ')
                val fact = Fact("人物1", if (n == 1) "相遇" else "身份揭露", listOf(key))
                chat(Json.encodeToString(Facts(1, listOf(fact))))
            }
            2 -> 503 to ""
            else -> chat(empty)
        } }) { model ->
            repeat(2) { assertThrows(RevisionPending::class.java) { run(model, sources, snapshot) } }
            assertEquals(2, requests.size)
            assertEquals(1, progress.completed.size)
            assertTrue(progress.needsConsent)
            progress = progress.allowRetry()
            run(model, sources, snapshot)
            assertEquals(4, requests.size)
            assertEquals(4, progress.attempts)
            assertEquals(3, progress.expected)
            assertEquals("提取事实 2 批 · 统一整合 1 次", progress.route)
            assertEquals(requests[1], requests[2])
            val text = requests.take(2).flatMap { it.user().lines() }.filter { it.startsWith("s1.p") }
                .joinToString("") { Json.decodeFromString<String>(it.substringAfter(' ')) }
            assertEquals(sources.single().text, text)
            val integration = requests.last().user()
            assertTrue("相遇" in integration && "身份揭露" in integration && "人物1" in integration)
            assertFalse('甲' in integration)
            assertNull(progress.prompt)
            assertNull(progress.cached)
        }
    }

    @Test fun extraRequestsRequireConsentAndDoNotResendSources() {
        val sources = listOf(source("甲".repeat(7200)))
        val snapshot = input(sources, 10000)
        mock({ n, body -> if (n <= 2) {
            val key = body.user().lineSequence().first { it.startsWith("s1.p") }.substringBefore(' ')
            chat(Json.encodeToString(Facts(1, listOf(Fact("人物$n", "乙".repeat(2800), listOf(key))))))
        } else chat(empty) }) { model ->
            repeat(2) { assertThrows(RevisionPending::class.java) { run(model, sources, snapshot) } }
            assertEquals(2, requests.size)
            assertTrue(progress.needsConsent && progress.extra == 1 && "追加" in progress.label)
            progress = progress.allowRetry()
            run(model, sources, snapshot)
            assertEquals(4, progress.expected)
            assertEquals(4, requests.size)
            assertTrue(requests.drop(2).none { '甲' in it.user() })
        }
    }

    @Test fun onlyExplicitContextRefusalPermitsOneSmallerPlan() {
        val sources = listOf(source("甲".repeat(6500)))
        mock({ n, _ -> when (n) {
            1 -> 400 to "maximum context length is 6,000 tokens"
            in 2..4 -> chat(noFacts)
            else -> chat(empty)
        } }) { model ->
            run(model, sources)
            assertEquals(6000, progress.smaller)
            assertEquals(5, requests.size)
            assertEquals(5, progress.attempts)
            assertEquals(6500, requests.first().user().count { it == '甲' })
            assertEquals(6500, requests.drop(1).sumOf { r -> r.user().count { it == '甲' } })
            assertTrue(requests.drop(1).all { r -> r.user().count { it == '甲' } < 3000 })
        }
    }

    @Test fun rejectRedirectDisconnectMissingStopTruncationToolsBadJsonAndUnknownEvidence() {
        val tool = """{"choices":[{"finish_reason":"stop","message":{"content":${JsonPrimitive(empty)},"tool_calls":[{}]}}]}"""
        val invalid = """{"version":1,"changes":[{"op":"ARCHIVE","targetId":1,"reason":"无依据","evidence":["o2"]}],"conflicts":[]}"""
        val echoed = """{"error":{"message":"bad parameter"},"input":"maximum context length is 200 tokens"}"""
        val replies = listOf(307 to "", 0 to "", 400 to "stream_options not supported", 400 to echoed, 429 to "", 503 to "",
            chat(empty, ""), chat(empty, "length"), 200 to tool, chat(empty.dropLast(1)), chat(invalid))
        mock({ n, _ -> replies[n - 1] }) { model ->
            replies.indices.forEach { i ->
                progress = RevisionProgress()
                repeat(2) { assertThrows(RevisionPending::class.java) { run(model, emptyList()) } }
                assertEquals(i + 1, requests.size)
                assertEquals(1, progress.attempts)
                assertTrue(progress.needsConsent && progress.completed.isEmpty())
            }
        }
    }

    @Test fun timedOutPostIsNeverReplayed() {
        val release = CountDownLatch(1)
        mock({ _, _ -> release.await(5, TimeUnit.SECONDS); 0 to "" }) { model ->
            val request = model.api.request(model.base, model.model, model.key, "核对")
            try {
                assertThrows(HttpTimeoutException::class.java) {
                    sendRevisionOnce(request, AssistantJob(), Duration.ofMillis(750))
                }
                assertEquals(1, requests.size)
            } finally { release.countDown() }
        }
    }

    @Test fun responsesAndAnthropicRespectEndMarkersAndTokenLimits() {
        val response = """{"status":"completed","output_text":${JsonPrimitive(empty)},"usage":{"input_tokens":12,"output_tokens":6}}"""
        val anthropic = """{"stop_reason":"end_turn","content":[{"type":"text","text":${JsonPrimitive(empty)}}],"usage":{"input_tokens":12,"cache_read_input_tokens":5,"output_tokens":6}}"""
        val replies = listOf(response.replace("completed", "incomplete"), response, anthropic.replace("end_turn", "max_tokens"), anthropic)
        mock({ n, _ -> 200 to replies[n - 1] }) { model ->
            for (api in listOf(Api.Responses, Api.Anthropic)) {
                progress = RevisionProgress()
                val snapshot = input(emptyList()).copy(output = 512)
                val runtime = model.copy(api = api, model = "claude-4", maxTokens = 512, thinking = Thinking())
                assertThrows(RevisionPending::class.java) { run(runtime, emptyList(), snapshot) }
                progress = progress.allowRetry()
                assertTrue(run(runtime, emptyList(), snapshot).proposals.isEmpty())
                assertEquals(2, progress.attempts)
                assertEquals(if (api == Api.Responses) 24L else 34L, progress.prompt)
                assertEquals(12L, progress.output)
                val request = requests.last()
                assertEquals("512", request.str(if (api == Api.Responses) "max_output_tokens" else "max_tokens"))
                assertTrue("thinking" !in request)
            }
        }
    }

    @Test fun invalidSourcesAndFailedCheckpointsNeverSendAndCancelledResultStaysUnconfirmed() {
        val job = AssistantJob()
        val sources = listOf(source("原文"))
        val snapshot = input(sources)
        mock({ _, _ -> job.cancel(); chat(empty) }) { model ->
            assertThrows(IllegalArgumentException::class.java) { run(model, listOf(sources.single().copy(text = "篡改")), snapshot) }
            assertThrows(IllegalStateException::class.java) {
                analyzeRevision(snapshot, sources, snapshot.items, model, job, progress) { if (it.inflight.isNotEmpty()) error("磁盘写入失败") }
            }
            assertTrue(requests.isEmpty())
            assertThrows(CancellationException::class.java) { run(model, sources, snapshot, job) }
            assertTrue(progress.needsConsent && progress.completed.isEmpty())
            assertThrows(RevisionPending::class.java) { run(model, sources, snapshot) }
            assertEquals(1, requests.size)
        }
    }
}
