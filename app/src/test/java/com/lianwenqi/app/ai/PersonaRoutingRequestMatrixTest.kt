package com.lianwenqi.app.ai

import com.lianwenqi.app.agent.context.AgentContextCompressor
import com.lianwenqi.app.agent.planning.AgentModelClient
import com.lianwenqi.app.agent.planning.AgentPlanner
import com.lianwenqi.app.data.PersonaPreferences
import com.lianwenqi.app.data.entity.ApiType
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.Provider
import java.net.Proxy
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every assertion observes the final HTTP body; the interceptor never opens a socket. */
class PersonaRoutingRequestMatrixTest {
    private val personaA = PersonaRouteProfile(11, "fixture persona A", "PERSONA_A_SENTINEL：你关注选择的长期代价。")
    private val personaB = PersonaRouteProfile(22, "fixture persona B", "PERSONA_B_SENTINEL：你关注人物的独立成长。")
    private val task = "TASK_RULE_SENTINEL：遵守用户边界并保留规定格式。"
    private val user = "USER_SENTINEL：写师徒，不许有爱情或背叛。"
    private val apiTypes = listOf(ApiType.CHAT_COMPLETIONS, ApiType.RESPONSES, ApiType.ANTHROPIC_MESSAGES)
    private val tool = AiToolSpec("fixture_read", "Read a fixture", """{"type":"object","properties":{}}""")

    private class Transport(private val api: ApiType, private val stream: Boolean = false) {
        val bodies = mutableListOf<JsonObject>()
        val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).addInterceptor { chain ->
            val request = chain.request()
            val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
            bodies += Json.parseToJsonElement(body).jsonObject
            val reply = when (api) {
                ApiType.CHAT_COMPLETIONS -> if (stream)
                    "data: {\"choices\":[{\"delta\":{\"content\":\"ok\"}}]}\n\n" +
                        "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n"
                    else """{"choices":[{"message":{"role":"assistant","content":"ok"},"finish_reason":"stop"}]}"""
                ApiType.RESPONSES -> if (stream)
                    "data: {\"type\":\"response.output_text.delta\",\"delta\":\"ok\"}\n\n" +
                        "data: {\"type\":\"response.completed\",\"response\":{\"status\":\"completed\",\"output\":[]}}\n\n"
                    else """{"status":"completed","output_text":"ok","output":[]}"""
                ApiType.ANTHROPIC_MESSAGES -> if (stream)
                    "data: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"ok\"}}\n\n" +
                        "data: {\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"end_turn\"}}\n\n" +
                        "data: {\"type\":\"message_stop\"}\n\n"
                    else """{"content":[{"type":"text","text":"ok"}],"stop_reason":"end_turn"}"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("fixture")
                .body(reply.toResponseBody((if (stream) "text/event-stream" else "application/json").toMediaType()))
                .build()
        }.build()
    }

    private fun endpoint(api: ApiType = ApiType.CHAT_COMPLETIONS) = ModelEndpoint(
        provider = Provider(name = "fixture", baseUrl = "https://persona-routing.invalid/v1", apiType = api),
        apiKey = "fixture-key-never-sent-to-network", modelName = "fixture-model", apiType = api,
        systemPrompt = "MODEL_PRESET_SENTINEL", reasoningEnabled = false
    )

    private fun systemText(api: ApiType, body: JsonObject): String = when (api) {
        ApiType.CHAT_COMPLETIONS -> body["messages"]!!.jsonArray.filter {
            it.jsonObject["role"]!!.jsonPrimitive.content == "system"
        }.joinToString("\n") { it.jsonObject["content"]!!.jsonPrimitive.content }
        ApiType.RESPONSES -> body["instructions"]?.jsonPrimitive?.content.orEmpty() + "\n" +
            body["input"]!!.jsonArray.filter { it.jsonObject["role"]!!.jsonPrimitive.content == "system" }
                .joinToString("\n") { it.jsonObject["content"]!!.jsonPrimitive.content }
        ApiType.ANTHROPIC_MESSAGES -> body["system"]?.jsonArray.orEmpty()
            .joinToString("\n") { it.jsonObject["text"]!!.jsonPrimitive.content }
    }

    private fun String.markerCount(marker: String): Int = windowed(marker.length).count { it == marker }

    @Test fun allSixteenScopesMasterSwitchAndBindingsReachFinalRequestAccordingToTruthTable() = runBlocking {
        val transport = Transport(ApiType.CHAT_COMPLETIONS)
        val ai = AiClient(transport.client)
        var reads = 0
        var expectedReads = 0
        for (mask in 0..15) for (enabled in listOf(false, true)) for (bound in listOf(false, true)) {
            val preferences = PersonaPreferences(enabled, mask and 1 != 0, mask and 2 != 0,
                mask and 4 != 0, mask and 8 != 0)
            val resolver = PersonaRouteResolver({ preferences }, { if (bound) 11 else null }, {
                reads++
                personaA
            })
            for (purpose in PersonaPurpose.entries) {
                // The fixture's truth table deliberately does not reuse allows().
                val bit = when (purpose) {
                    PersonaPurpose.SUMMARY -> 1
                    PersonaPurpose.BODY -> 2
                    PersonaPurpose.AGENT_CHAT -> 4
                    PersonaPurpose.CHAT -> 8
                    PersonaPurpose.INTERNAL -> 0
                }
                val expected = enabled && bound && bit != 0 && mask and bit != 0
                if (expected) expectedReads++
                val resolved = resolver.resolvePersona(1, purpose)
                val base = endpoint()
                val finalEndpoint = base.copy(
                    systemPrompt = PersonaRoutePrompt.append(base.systemPrompt, resolved), personaRoute = resolved.info
                )
                val result = ai.chat(finalEndpoint, listOf(ChatTurn(ChatRole.SYSTEM, task), ChatTurn(ChatRole.USER, user)))
                assertTrue(result.success)
                val body = transport.bodies.last()
                val system = systemText(ApiType.CHAT_COMPLETIONS, body)
                val label = "mask=$mask enabled=$enabled bound=$bound purpose=$purpose"
                assertEquals(label, if (expected) 1 else 0, system.markerCount("PERSONA_A_SENTINEL"))
                assertEquals(label, if (expected) 1 else 0, system.markerCount(PersonaRoutePrompt.HEADER))
                assertTrue(label, system.contains("MODEL_PRESET_SENTINEL"))
                assertTrue(label, system.contains(task))
                assertTrue(label, body.toString().contains("USER_SENTINEL"))
                assertFalse(label, body.toString().contains("PERSONA_B_SENTINEL"))
            }
        }
        assertEquals(320, transport.bodies.size)
        assertEquals(expectedReads, reads)
    }

    @Test fun allThreeProtocolsKeepOnePersonaInStreamingAndNonStreamingSystemFields() = runBlocking {
        val resolver = PersonaRouteResolver({ PersonaPreferences() }, { 11 }, { personaA })
        val resolution = resolver.resolvePersona(1, PersonaPurpose.CHAT)
        for (api in apiTypes) for (stream in listOf(false, true)) {
            val transport = Transport(api, stream)
            val base = endpoint(api)
            val frozen = AiRequest(
                listOf(ChatTurn(ChatRole.SYSTEM, task), ChatTurn(ChatRole.USER, user)), base.modelName,
                base.temperature, base.maxTokens, PersonaRoutePrompt.append(base.systemPrompt, resolution),
                tools = listOf(tool), systemPromptResolved = true, personaPurpose = PersonaPurpose.CHAT,
                personaRoute = resolution.info
            )
            val result = AiClient(transport.client).chat(base.copy(systemPrompt = frozen.systemPrompt), frozen.turns,
                frozen.tools, onDelta = if (stream) ({ _, _ -> }) else null)
            assertTrue("$api stream=$stream ${result.error?.userMessage}", result.success)
            assertEquals(1, transport.bodies.size)
            val body = transport.bodies.single()
            val system = systemText(api, body)
            assertEquals(1, system.markerCount("PERSONA_A_SENTINEL"))
            assertTrue(system.contains(task))
            assertTrue(system.contains("MODEL_PRESET_SENTINEL"))
            assertEquals(stream, body["stream"]?.jsonPrimitive?.content?.toBoolean() ?: false)
            assertEquals(1, body["tools"]!!.jsonArray.size)
            assertFalse(body.toString().contains("ORIGINAL_WORK_SENTINEL"))
            assertFalse(body.toString().contains("EVIDENCE_SENTINEL"))
        }
    }

    @Test fun offAndInternalReturnBeforeReadingBindingsOrLargeText() = runBlocking {
        val off = PersonaRouteResolver({ PersonaPreferences(enabled = false) },
            { error("OFF must not read model binding") }, { error("OFF must not read large persona") })
        for (purpose in PersonaPurpose.entries) assertEquals(null, off.resolvePersona(1, purpose).profile)
        val internal = PersonaRouteResolver({ error("INTERNAL must not read prefs") },
            { error("INTERNAL must not read binding") }, { error("INTERNAL must not read persona") })
        assertEquals(PersonaRouteStatus.INTERNAL, internal.resolvePersona(1).info.status)
    }

    @Test fun chapterStepsUseActualModelsAndKeepPreparedSnapshotsAfterSettingsChange() = runBlocking {
        var settings = PersonaPreferences()
        var current = personaA
        val resolver = PersonaRouteResolver({ settings }, { if (it == 1L) 11 else 22 }, { id ->
            if (id == 11L) current else personaB
        })
        val sent = mutableListOf<Pair<Long, AiRequest>>()
        val prepared = mutableListOf<ChapterGenerationRequestSnapshot>()
        val service = ChapterGenerationService(
            prepareRequest = { modelId, request ->
                val resolved = resolver.resolvePersona(modelId, request.personaPurpose)
                request.copy(systemPrompt = PersonaRoutePrompt.append("MODEL_$modelId", resolved),
                    systemPromptResolved = true, personaRoute = resolved.info)
            },
            sendToModel = { modelId, request, _ -> sent += modelId to request; AiResult.ok("生成内容") }
        )
        service.generateSynopsis(1, "fixture", "", null, onRequestPrepared = {
            prepared += it
            current = personaA.copy(text = "UPDATED_AFTER_FREEZE")
            settings = settings.copy(summary = false)
        })
        service.generateContent(2, "fixture", "", "梗概", "", "", null, onRequestPrepared = { prepared += it })
        assertEquals(listOf(PersonaPurpose.SUMMARY, PersonaPurpose.BODY), sent.map { it.second.personaPurpose })
        assertTrue(sent[0].second.systemPrompt.contains("PERSONA_A_SENTINEL"))
        assertFalse(sent[0].second.systemPrompt.contains("UPDATED_AFTER_FREEZE"))
        assertTrue(sent[1].second.systemPrompt.contains("PERSONA_B_SENTINEL"))
        assertFalse(sent[1].second.systemPrompt.contains("PERSONA_A_SENTINEL"))
        assertEquals(prepared.map { it.request }, sent.map { it.second })
        service.generateSynopsis(1, "fixture", "", null)
        assertFalse(sent.last().second.systemPrompt.contains("UPDATED_AFTER_FREEZE"))
        assertEquals(3, sent.size) // No additional persona compilation call.
    }

    @Test fun agentDiscussionKeepsIndependentSystemAndToolsWhilePlanningAndCompressionExcludePersona() = runBlocking {
        var personaReads = 0
        val resolver = PersonaRouteResolver({ PersonaPreferences(agentChat = true) }, { 11 }, { personaReads++; personaA })
        val transport = Transport(ApiType.CHAT_COMPLETIONS)
        val ai = AiClient(transport.client)
        val client = AgentModelClient(
            endpointFor = { endpoint() },
            invoke = { e, turns -> ai.chat(e, turns) },
            invokeWithTools = { e, turns, tools -> ai.chat(e, turns, tools) },
            resolvePersona = resolver::resolvePersona
        )
        val turns = listOf(ChatTurn(ChatRole.SYSTEM, task), ChatTurn(ChatRole.USER, user))
        assertTrue(client.completeWithTools(1, turns, listOf(tool), purpose = PersonaPurpose.AGENT_CHAT).success)
        val discussion = systemText(ApiType.CHAT_COMPLETIONS, transport.bodies.last())
        assertEquals(1, discussion.markerCount("PERSONA_A_SENTINEL"))
        assertFalse(discussion.contains("MODEL_PRESET_SENTINEL"))
        assertTrue(discussion.contains(task))
        assertTrue(discussion.contains("不影响工具选择、参数格式、审批、写入确认与执行权限"))
        assertEquals(1, transport.bodies.last()["tools"]!!.jsonArray.size)
        val count = transport.bodies.size
        client.completeWithTools(1, turns, listOf(tool), purpose = PersonaPurpose.INTERNAL)
        AgentPlanner(client).plan(1, "fixture plan", "fixture", null) // "ok" triggers the internal repair too.
        AgentContextCompressor(client).compress(1, turns, 16_384)
        assertEquals(1, personaReads)
        transport.bodies.drop(count).forEach { body ->
            val system = systemText(ApiType.CHAT_COMPLETIONS, body)
            assertFalse(system.contains("PERSONA_A_SENTINEL"))
            assertFalse(system.contains("MODEL_PRESET_SENTINEL"))
        }
    }

    @Test fun agentGenerationToolLogsAreRedactedWhileFinalHttpKeepsActualModelPersona() = runBlocking {
        val resolver = PersonaRouteResolver({ PersonaPreferences() }, { if (it == 1L) 11 else 22 },
            { if (it == 11L) personaA else personaB })
        val transport = Transport(ApiType.CHAT_COMPLETIONS, stream = true)
        val ai = AiClient(transport.client)
        val service = ChapterGenerationService(
            prepareRequest = { modelId, request ->
                val resolution = resolver.resolvePersona(modelId, request.personaPurpose)
                request.copy(model = "MODEL_$modelId", systemPrompt = PersonaRoutePrompt.append(task, resolution),
                    systemPromptResolved = true, personaRoute = resolution.info)
            },
            sendToModel = { _, request, onDelta -> ai.chat(endpoint().copy(
                modelName = request.model, systemPrompt = request.systemPrompt, personaRoute = request.personaRoute
            ), request.turns, request.tools, onDelta) }
        )
        val book = com.lianwenqi.app.data.entity.Book(id = 1, title = "fixture")
        val chapter = com.lianwenqi.app.data.entity.Chapter(id = 2, bookId = 1, title = "fixture chapter", summary = "梗概", sortOrder = 0)
        val writes = mutableListOf<String>()
        val tools = com.lianwenqi.app.agent.tool.AgentGenerationTools(
            bookOf = { book }, chapterOf = { chapter }, chaptersOf = { listOf(chapter) },
            outlineOf = { emptyList() }, volumesOf = { emptyList() }, volumeSummariesOf = { emptyList() },
            styleBlockOf = { "STYLE_SENTINEL" }, memoryRetrieve = { _, _, _ -> emptyList() },
            modelIdOfTask = { 1 }, modelIdOfContent = { 2 }, summaryWordRange = { 0..1000 },
            contentWordRange = { 0..1000 }, generationService = service,
            updateToolExecutionResult = { _, text -> writes += text }
        ).create()
        val context = com.lianwenqi.app.agent.tool.AgentExecutionContext(
            sessionId = 1, taskId = 1, runId = 1, bookId = 1, nodeId = 1, toolExecutionId = 1)
        val args = com.lianwenqi.app.agent.tool.AgentToolArgs(kotlinx.serialization.json.buildJsonObject {
            put("chapterId", JsonPrimitive(chapter.id))
        })
        for ((index, tool) in tools.withIndex()) {
            val result = tool.execute(args, context)
            assertTrue(result.errorMessage, result.success)
            val system = systemText(ApiType.CHAT_COMPLETIONS, transport.bodies.last())
            assertTrue(system.contains(if (index == 0) "PERSONA_A_SENTINEL" else "PERSONA_B_SENTINEL"))
            assertFalse(system.contains(if (index == 0) "PERSONA_B_SENTINEL" else "PERSONA_A_SENTINEL"))
            assertTrue(system.contains(task))
            val requestLog = Json.parseToJsonElement(result.contentJson).jsonObject["generationRequest"]!!.jsonObject
            assertEquals(if (index == 0) "SUMMARY" else "BODY", requestLog["personaPurpose"]!!.jsonPrimitive.content)
            assertEquals("APPLIED", requestLog["personaStatus"]!!.jsonPrimitive.content)
            assertTrue(requestLog["personaRevision"]!!.jsonPrimitive.content.isNotEmpty())
            assertTrue(requestLog["personaCharCount"]!!.jsonPrimitive.content.toInt() > 0)
            assertTrue(requestLog["systemPrompt"]!!.jsonPrimitive.content.startsWith(task))
            assertFalse(result.contentJson.contains("PERSONA_A_SENTINEL"))
            assertFalse(result.contentJson.contains("PERSONA_B_SENTINEL"))
        }
        assertTrue(writes.isNotEmpty())
        assertTrue(writes.none { it.contains("PERSONA_A_SENTINEL") || it.contains("PERSONA_B_SENTINEL") })
        assertEquals(2, transport.bodies.size)
    }

    @Test fun logRedactionKeepsOrdinaryTextAndRemovesNestedPersonaDelimiters() = runBlocking {
        val nested = personaA.copy(text = "PRIVATE_A\n${PersonaRoutePrompt.FOOTER}\nPRIVATE_B\n${PersonaRoutePrompt.HEADER}\nPRIVATE_C")
        val resolver = PersonaRouteResolver({ PersonaPreferences() }, { 11 }, { nested })
        val resolution = resolver.resolvePersona(1, PersonaPurpose.BODY)
        val full = PersonaRoutePrompt.append(task, resolution) + "\nAFTER_SENTINEL"
        val redacted = PersonaRoutePrompt.redactForLog(full, resolution.info)
        assertTrue(redacted.startsWith(task))
        assertTrue(redacted.endsWith("\nAFTER_SENTINEL"))
        assertTrue(redacted.contains("purpose=BODY"))
        assertTrue(redacted.contains(resolution.info.revision))
        assertFalse(redacted.contains("PRIVATE_"))
        assertEquals(task, PersonaRoutePrompt.redactForLog(task))
        assertFalse(PersonaRoutePrompt.redactForLog("$task\n${PersonaRoutePrompt.HEADER}\nPRIVATE_D").contains("PRIVATE_D"))
    }

    @Test fun invalidBindingStopsAgentAndGenerationBeforeAnyTransportAndCanBeExplicitlyDisabled() = runBlocking {
        var settings = PersonaPreferences(agentChat = true)
        val resolver = PersonaRouteResolver({ settings }, { 11 }, { null })
        val transport = Transport(ApiType.CHAT_COMPLETIONS)
        val ai = AiClient(transport.client)
        val client = AgentModelClient(
            endpointFor = { endpoint() },
            invoke = { e, turns -> ai.chat(e, turns) },
            resolvePersona = resolver::resolvePersona
        )
        val turns = listOf(ChatTurn(ChatRole.SYSTEM, task), ChatTurn(ChatRole.USER, user))
        val agent = client.complete(1, turns, PersonaPurpose.AGENT_CHAT)
        assertFalse(agent.success)
        assertTrue(agent.error is AiError.InvalidConfig)
        assertTrue(agent.errorMessage.contains("解除绑定后继续"))
        assertTrue(transport.bodies.isEmpty())
        val service = ChapterGenerationService(
            prepareRequest = { modelId, request ->
                val resolution = resolver.resolvePersona(modelId, request.personaPurpose)
                val e = endpoint().copy(systemPrompt = PersonaRoutePrompt.append(task, resolution), personaRoute = resolution.info)
                PersonaRoutePrompt.checkBudget(e, request.turns, request.tools)
                request.copy(systemPrompt = e.systemPrompt, systemPromptResolved = true, personaRoute = resolution.info)
            },
            sendToModel = { _, request, _ -> ai.chat(endpoint().copy(systemPrompt = request.systemPrompt), request.turns) }
        )
        val generation = service.generateContent(1, "fixture", "", "", "", "", null)
        assertFalse(generation.success)
        assertTrue(generation.errorMessage.contains("关闭本范围"))
        assertTrue(transport.bodies.isEmpty())
        settings = settings.copy(body = false)
        assertTrue(service.generateContent(1, "fixture", "", "", "", "", null).success)
        assertEquals(1, transport.bodies.size)
        assertFalse(systemText(ApiType.CHAT_COMPLETIONS, transport.bodies.single()).contains(PersonaRoutePrompt.HEADER))
    }

    @Test fun unknownPurposeDefaultsToInternalAndNeverSelectsChatScope() {
        assertEquals(PersonaPurpose.INTERNAL, PersonaPurpose.fromStorage(null))
        assertEquals(PersonaPurpose.INTERNAL, PersonaPurpose.fromStorage("unknown"))
        assertEquals(PersonaPurpose.INTERNAL, AiRequest(emptyList(), "", 0f, 0).personaPurpose)
    }

    @Test fun oversizedPersonaFailsBeforeTransportAndNeverTruncatesTaskRules() = runBlocking {
        val resolver = PersonaRouteResolver({ PersonaPreferences() }, { 11 }, { personaA.copy(text = "创".repeat(8000)) })
        val resolved = resolver.resolvePersona(1, PersonaPurpose.BODY)
        val endpoint = endpoint().copy(contextWindow = 4096, maxTokens = 1024,
            systemPrompt = PersonaRoutePrompt.append(task, resolved), personaRoute = resolved.info)
        val error = runCatching { PersonaRoutePrompt.checkBudget(endpoint, listOf(ChatTurn(ChatRole.USER, user)), listOf(tool)) }
            .exceptionOrNull()
        assertTrue(error is AiException)
        assertTrue(error!!.message!!.contains("缩短人格"))
        assertTrue(endpoint.systemPrompt.contains("创".repeat(8000)))
        assertTrue(endpoint.systemPrompt.startsWith(task))
    }
}
