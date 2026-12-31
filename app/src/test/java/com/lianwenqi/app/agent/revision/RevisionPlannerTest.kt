package com.lianwenqi.app.agent.revision

import com.lianwenqi.app.agent.data.entity.AgentWritePermissionPolicy
import com.lianwenqi.app.ai.*
import com.lianwenqi.app.data.*
import com.lianwenqi.app.data.entity.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test
import java.net.Proxy
import java.util.Collections

class RevisionPlannerTest {
    private fun input(rows: List<OutlineItem> = emptyList(), sources: List<RevisionSource> = emptyList(), window: Int = 0) =
        RevisionInput(RevisionScope(1), "更新大纲", listOf("保留时间线"), rows, defaultOutlineKeys, emptyMap(), emptySet(),
            sources.map { it.stamp }, 1, "test", "fixture", window, 16000, AgentWritePermissionPolicy.ASK_EVERY_TIME, "小说")
    private fun source(text: String) = RevisionSource(SourceStamp("s1", "原文", text.length, digest(text)), text)
    private fun row(id: Long, title: String = "人物$id", content: String = "正文$id") = OutlineItem(
        id, 1, category = "CHARACTER", title = title, content = content, updatedAt = 5, sortOrder = id.toInt())

    @Test fun wholePromptBudgetUsesIntegerFloorAndOnlyFallsBackOnNonpositiveWindows() {
        for ((window, accepted) in listOf(0 to 500000, -1 to 500000, 128000 to 64000, 1000001 to 500000, 2000000 to 1000000)) {
            assertTrue(RevisionPlanner.fits(accepted.toLong(), window))
            assertFalse(RevisionPlanner.fits(accepted + 1L, window))
        }
        val sources = listOf(source("甲".repeat(4000)))
        val full = input(listOf(row(1, content = "乙".repeat(1800))), sources, 10000)
        assertTrue(RevisionPlanner(full).plan(sources).extract.isNotEmpty())
        assertTrue(RevisionPlanner(full.copy(items = emptyList())).plan(sources).extract.isEmpty())
    }

    @Test fun safeBatchesCoverAllCharactersInOrderAndDeduplicateFacts() {
        val text = "序章\n" + "甲😀".repeat(4200) + "。\n结局\n"
        val sources = listOf(source(text))
        val planner = RevisionPlanner(input(listOf(row(1)), sources, 10000))
        val schedule = planner.plan(sources)
        assertEquals(3, schedule.expected)
        assertEquals(2, schedule.extract.size)
        val parts = schedule.extract.flatMap { call ->
            assertTrue(call.tokens <= 5000); assertTrue(call.ids.isEmpty())
            call.turns.last().content.lines().filter { it.startsWith("s1.p") }.map { Json.decodeFromString<String>(it.substringAfter(' ')) }
        }
        assertEquals(text, parts.joinToString(""))
        assertTrue(parts.none { it.last().isHighSurrogate() })
        val facts = schedule.extract.map { Fact("人物1", "身份揭露", listOf(it.evidence.last())) }
        val call = planner.comparisons(facts).single()
        assertEquals(1, Regex("身份揭露").findAll(call.turns.last().content).count())
        assertTrue(call.evidence.containsAll(facts.flatMap { it.evidence }))
        assertFalse(call.turns.last().content.contains("甲😀"))
    }

    @Test fun protocolRejectsUnknownOperationsDuplicateKeysInvalidIdsAndEvidence() {
        val scope = input(listOf(row(1), row(2)))
        val good = """{"version":1,"changes":[{"op":"RENAME","reason":"身份揭露","targetId":1,"title":"林玄","evidence":["o1"]}],"conflicts":[]}"""
        fun parse(json: String, source: RevisionInput = scope) = RevisionProtocol.changes(json, source, setOf(1L), setOf("o1"))
        assertEquals("林玄", parse(good).changes.single().title)
        listOf(good.replace("\"reason\":\"身份揭露\",", ""), good.replace("身份揭露", " "), good.dropLast(1), good.replace("RENAME", "write_chapter"), good.replace("o1", "o2"),
            good.replace("\"targetId\":1", "\"targetId\":2"), good.replace("\"targetId\":1", "\"targetId\":\"1\""),
            good.replace("\"op\"", "\"op\":\"DELETE\",\"op\""), good.replace("\"version\"", "\"bookId\":2,\"version\""),
            good.replace("\"title\"", "\"sourceIds\":[2],\"title\""), good.replace("\"o1\"", "")).forEach {
            assertTrue(it, runCatching { parse(it) }.isFailure)
        }
        assertTrue(runCatching { parse(good, scope.copy(scope = RevisionScope(1, readOnly = setOf(1)))) }.isFailure)
    }

    @Test fun fieldIdentityMergeSafetyAndPartialReview() {
        val rows = listOf(row(1, "林玄", encodeOutlineFields(listOf(OUTLINE_HEAD_LABEL to "林玄", "修为" to "练气", "修为" to "筑基", "未来规划" to "飞升"))),
            row(2, "黑衣剑客", "独有情报"), row(3, "师尊"))
        val input = input(rows)
        val merge = Change("MERGE", 1, sourceIds = listOf(2), set = listOf(Patch("f2", "结丹")), evidence = listOf("o1", "o2"))
        val rename = Change("RENAME", 3, title = "白衣师尊", evidence = listOf("o3"))
        fun review(vararg changes: Change) = RevisionEdits.review(input, listOf(RevisionResponse(1, changes.toList(), emptyList())), rows)
        val result = review(merge, rename)
        val approval = Approval(result, setOf(0), setOf(0))
        val edits = RevisionEdits.simulate(input, approval, rows, emptyList())
        assertEquals(2, edits.after.size)
        val main = edits.after.first()
        assertEquals(1L, main.id)
        assertEquals(1L, edits.after.last().archivedTo)
        listOf("独有情报", "练气", "结丹", "飞升", "黑衣剑客").forEach { assertTrue(main.content.contains(it)) }
        assertFalse(main.content.contains("筑基"))
        assertTrue(runCatching { RevisionEdits.simulate(input, approval.copy(explicit = emptySet()), rows, emptyList()) }.isFailure)
        assertTrue(runCatching { review(merge, merge.copy(targetId = 2, sourceIds = listOf(1))) }.isFailure)
        assertTrue(runCatching { review(merge, rename.copy(targetId = 2)) }.isFailure)
        assertTrue(review(Change("ADD", category = "WORLD", title = " 林 玄 ", fields = listOf(Field("背景", "出场")), evidence = listOf("o1"))).proposals.isEmpty())
    }

    @Test fun sortAndMoveProtectOtherCategoriesAndManualChanges() {
        val rows = listOf(row(1), row(2), row(3), row(4).copy(category = "WORLD"))
        val input = input(rows)
        val edits = listOf(Change("REORDER", 3, afterId = 1, evidence = listOf("o1")),
            Change("MOVE", 4, toCategory = "CHARACTER", afterId = 2, evidence = listOf("o2")))
        val review = RevisionEdits.review(input, listOf(RevisionResponse(1, edits, emptyList())), rows)
        assertTrue(review.proposals.all { it.risk })
        val approval = Approval(review, setOf(0, 1), setOf(0, 1))
        val plan = RevisionEdits.simulate(input, approval, rows, emptyList())
        val sorted = (rows + plan.after).associateBy { it.id }.values.sortedBy { it.sortOrder }
        assertEquals(listOf(1L, 3L, 2L, 4L), sorted.map { it.id })
        assertTrue(sorted.all { it.category == "CHARACTER" })
        assertTrue(runCatching { RevisionEdits.simulate(input, approval, rows.map { if (it.id == 1L) it.copy(pinned = true) else it }, emptyList()) }.isFailure)
    }

    @Test fun conflictDecisionsAndAllPermissionLevelsStayLocalAndScoped() {
        val rows = listOf(row(1), row(2))
        val input = input(rows)
        val conflict = Dispute(listOf(1, 2), "同名异人", listOf("o1", "o2"))
        val review = Review(emptyList(), listOf(conflict))
        assertTrue(RevisionEdits.resolve(input, review, 0, null).pending.isEmpty())
        val changed = row(1, content = encodeOutlineFields(listOf(OUTLINE_HEAD_LABEL to "人物1", "身份" to "剑客")))
        val resolved = RevisionEdits.resolve(input, review, 0, changed)
        assertTrue(resolved.proposals.single().risk)
        val limited = input.copy(scope = input.scope.copy(readOnly = setOf(1)))
        assertTrue(runCatching { RevisionEdits.resolve(limited, review, 0, changed) }.isFailure)
        val extra = changed.copy(id = 0, title = "小林", content = encodeOutlineFields(listOf(OUTLINE_HEAD_LABEL to "小林", "身份" to "同门")))
        val create = RevisionEdits.resolve(input, review, 0, extra)
        assertEquals("小林", RevisionEdits.simulate(input, Approval(create, setOf(0), setOf(0)), rows, emptyList()).adds.single().title)
        val add = Change("ADD", category = "WORLD", title = "南山", fields = listOf(Field("位置", "南方")), evidence = listOf("o1"))
        val normal = RevisionEdits.review(input, listOf(RevisionResponse(1, listOf(add), emptyList())), rows)
        for (policy in listOf(AgentWritePermissionPolicy.ASK_EVERY_TIME, AgentWritePermissionPolicy.BATCH_CONFIRM,
                AgentWritePermissionPolicy.AUTO_ALLOW_NORMAL)) {
            val mode = input.copy(policy = policy)
            val selection = Approval(normal, setOf(0), emptySet())
            assertEquals(policy != AgentWritePermissionPolicy.ASK_EVERY_TIME,
                runCatching { RevisionEdits.simulate(mode, selection, rows, emptyList()) }.isSuccess)
            assertTrue(runCatching { RevisionEdits.simulate(mode, selection.copy(review = resolved), rows, emptyList()) }.isFailure)
        }
    }

    @Test fun excludedLegacyFieldsAndNewAliasCollisionsAreHandledLocally() {
        val selected = row(1)
        val legacy = row(2, "旧资料", """[{"n":"自定义","v":"正文","other":true}]""")
        assertTrue(runCatching { legacy.revisionFields() }.isFailure)
        val input = input(listOf(selected))
        val rows = listOf(selected, legacy)
        val change = Change("UPDATE", 1, aliases = listOf("少主"), evidence = listOf("o1"))
        val add = Change("ADD", category = "CHARACTER", title = "少主", fields = listOf(Field("身份", "剑客")), evidence = listOf("o1"))
        val review = RevisionEdits.review(input, listOf(RevisionResponse(1, listOf(change, add), emptyList())), rows)
        fun simulate(indices: Set<Int>) = RevisionEdits.simulate(input, Approval(review, indices, indices), rows, emptyList())
        assertEquals(1, simulate(setOf(1)).after.size)
        assertTrue(runCatching { simulate(setOf(0, 1)) }.isFailure)
    }

    @Test fun timedOutRequestHasOnlyOneHttpPost() = runBlocking {
        val server = TinyHttpServer()
        val calls = java.util.concurrent.atomic.AtomicInteger()
        server.on("/v1/chat/completions") {
            calls.incrementAndGet()
            Thread.sleep(1200)
            TinyHttpServer.Response("{}", "application/json")
        }
        server.start()
        try {
            val endpoint = ModelEndpoint(Provider(name = "fake", baseUrl = "http://127.0.0.1:${server.port}/v1"), apiKey = "fake", modelName = "fake")
            val client = AiClient(OkHttpClient.Builder().proxy(Proxy.NO_PROXY).callTimeout(500, java.util.concurrent.TimeUnit.MILLISECONDS).build())
            val result = client.revisionOnce(endpoint, listOf(ChatTurn(ChatRole.USER, "test")))
            assertFalse(result.success)
            assertTrue(result.error is AiError.Network || result.error is AiError.Timeout)
            assertEquals(1, calls.get())
        } finally { server.stop() }
    }

    @Test fun strictTransportRejectsMissingStopsAndKeepsThinkingWithinBudget() = runBlocking {
        val server = TinyHttpServer()
        val bodies = Collections.synchronizedList(mutableListOf<String>())
        server.on("/v1/chat/completions") { body ->
            bodies += body
            val msg = """{"choices":[{"message":{"content":"{}"}}]}"""
            when (bodies.size) {
                1 -> TinyHttpServer.Response(msg, "application/json")
                2 -> TinyHttpServer.Response("data: $msg\n\ndata: [DONE]\n\n", "text/event-stream")
                else -> TinyHttpServer.Response(msg.dropLast(1), "application/json")
            }
        }
        server.on("/v1/messages") { body ->
            bodies += body
            TinyHttpServer.Response("""{"content":[{"type":"text","text":"{}"}],"stop_reason":"end_turn"}""", "application/json")
        }
        server.start()
        try {
            val endpoint = ModelEndpoint(Provider(name = "fake", baseUrl = "http://127.0.0.1:${server.port}/v1"), apiKey = "fake", modelName = "fake")
            val client = AiClient(OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build())
            val turns = listOf(ChatTurn(ChatRole.USER, "test"))
            repeat(2) { assertTrue(client.revisionOnce(endpoint, turns).truncated) }
            assertFalse(client.revisionOnce(endpoint, turns).success)
            val anthropic = endpoint.copy(apiType = ApiType.ANTHROPIC_MESSAGES, modelName = "claude-sonnet-4-5", maxTokens = 256)
            assertTrue(client.revisionOnce(anthropic, turns).success)
            val body = Json.parseToJsonElement(bodies.last()).jsonObject
            assertEquals(256, body.getValue("max_tokens").jsonPrimitive.int)
            assertFalse("thinking" in body)
            assertEquals(4, bodies.size)
        } finally { server.stop() }
    }

    @Test fun actualHttpRequestsCarryFullNovelAndNeverReplayOrContinue() = runBlocking {
        val server = TinyHttpServer()
        val bodies = Collections.synchronizedList(mutableListOf<String>())
        val instructions = (1..100).map { Change("RENAME", it.toLong(), title = "新名$it", reason = "改名", evidence = listOf("o$it")) }
        val response = Json.encodeToString(RevisionResponse(1, instructions, emptyList()))
        fun reply(body: String): TinyHttpServer.Response {
            bodies += body
            val count = bodies.size
            val code = when (count) { 3 -> 400; 4 -> 429; 5 -> 503; 6 -> 307; else -> 200 }
            val reason = if (count == 2) "length" else "stop"
            val json = """{"choices":[{"message":{"role":"assistant","content":${Json.encodeToString(response)}},"finish_reason":"$reason"}]}"""
            return TinyHttpServer.Response(json, "application/json", code, "Retry-After: 0\r\nLocation: /redirect\r\n")
        }
        server.on("/v1/chat/completions", ::reply)
        server.on("/redirect", ::reply)
        server.start()
        try {
            val endpoint = ModelEndpoint(Provider(name = "fake", baseUrl = "http://127.0.0.1:${server.port}/v1"), apiKey = "fake",
                modelName = "fake", systemPrompt = "DO_NOT_INCLUDE", requestWebSearch = true)
            val client = AiClient(OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build()) { AiGenerationOptions(antiTruncation = true) }
            val book = listOf(source("开头" + "甲".repeat(150000) + "中段" + "乙".repeat(150000) + "末尾"))
            val input = input((1..500).map { row(it.toLong(), content = if (it == 51) "丙".repeat(1500) + "长字段末尾" else "正文") }, book)
            val call = RevisionPlanner(input).plan(book).compare.single()
            val result = client.revisionOnce(endpoint, call.turns)
            assertTrue(result.error?.userMessage, result.success)
            assertEquals(100, RevisionProtocol.changes(result.content, input, call.ids, call.evidence).changes.size)
            val body = bodies.single()
            listOf("开头", "中段", "末尾", "长字段末尾", "人物500").forEach { assertTrue(body.contains(it)) }
            assertFalse(body.contains("DO_NOT_INCLUDE")); assertFalse(body.contains("\"tools\""))
            println("full: ${call.tokens} estimated tokens; ${call.ids.size} IDs; ${bodies.size} HTTP POST; 100 changes")
            assertTrue(client.revisionOnce(endpoint, call.turns.take(1)).truncated)
            for (expected in 3..6) {
                assertFalse(client.revisionOnce(endpoint, call.turns.take(1)).success)
                assertEquals(expected, bodies.size)
            }
            println("length, 400, 429, 503 Retry-After:0, 307: 5 POST total")
        } finally { server.stop() }
    }
}
