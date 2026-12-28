package com.lianwenqi.app.ui.screens

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.LianWenQiApplication
import com.lianwenqi.app.ai.FlowState
import com.lianwenqi.app.data.GEN_KIND_SUMMARY
import com.lianwenqi.app.data.GeneratedContentWriteMode
import com.lianwenqi.app.data.PromptLog
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.ProviderKey
import com.lianwenqi.app.util.TextTool
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.Callable
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 只允许隔离测试应用运行；真实 VM/偏好/仓储/客户端访问进程内回环服务，不访问用户反代。 */
@RunWith(AndroidJUnit4::class)
class SummaryTaggingGenerationTest {
    @Test
    fun interruptedSynopsisKeepsRawOutputAndReasoningWithoutWritingChapterOrTags() = runBlocking {
        interruptedGenerationFixture(summaryOnly = true)
    }

    @Test
    fun interruptedContentRegenerationKeepsOldActiveAnswerAndThePartialOutput() = runBlocking {
        interruptedGenerationFixture(summaryOnly = false, regenerate = true)
    }

    @Test
    fun interruptedSynopsisKeepsReasoningWhenNoBodyHasArrived() = runBlocking {
        interruptedGenerationFixture(summaryOnly = true, reasoningOnly = true)
    }

    @Test
    fun stoppingContentSavesAnswerAndReasoningWithoutDraftOrManualRestore() = runBlocking {
        interruptedGenerationFixture(summaryOnly = false, stop = true)
    }

    @Test
    fun interruptedContentRemainsInNextChatRequestWithHistoryPrefixDisabledAndClearsErrors() = runBlocking {
        interruptedGenerationFixture(summaryOnly = false, sendAfterFailure = true)
    }

    @Test
    fun successfulContentSaveDoesNotLeaveAnInterruptedDraft() = runBlocking {
        interruptedGenerationFixture(summaryOnly = false, completeNormally = true,
            writeMode = GeneratedContentWriteMode.MANUAL)
    }

    @Test
    fun successfulRegenerationOverwritesTheChapterAndRetainsBothAnswerVersions() = runBlocking {
        interruptedGenerationFixture(summaryOnly = false, regenerate = true, completeNormally = true)
    }

    @Test
    fun invalidHistoricalRoundsKeepBothChaptersAndPromptsBeforeAValidRegeneration() = runBlocking {
        interruptedGenerationFixture(summaryOnly = false, regenerate = true, completeNormally = true,
            checkHistoricalRounds = true)
    }

    @Test
    fun rebindWhileStreamingKeepsTheAnswerWithoutOverwritingEitherBook() = runBlocking {
        interruptedGenerationFixture(summaryOnly = false, regenerate = true, completeNormally = true,
            rebindWhileStreaming = true)
    }

    @Test
    fun automaticWritingCanBeDeclinedWithoutDiscardingTheAnswer() = runBlocking {
        interruptedGenerationFixture(summaryOnly = false, completeNormally = true,
            writeMode = GeneratedContentWriteMode.ASK_IF_NOT_EMPTY)
    }

    @Test
    fun sendWaitingForStoppedReplyIsDiscardedAfterSessionSwitch() = runBlocking {
        waitingSendFixture(switchSession = true)
    }

    @Test
    fun sendWaitingForStoppedReplyIsDiscardedAfterStop() = runBlocking {
        waitingSendFixture(switchSession = false)
    }

    /** 阻塞保存收尾，稳定覆盖发送尚未注册 generateJob 时的切会话 / 停止窗口。 */
    private suspend fun waitingSendFixture(switchSession: Boolean) {
        val app = ApplicationProvider.getApplicationContext<LianWenQiApplication>()
        check(app.packageName != "com.lianwenqi.app") { "Run this fixture in a dedicated test application" }
        val container = app.container
        val getter = Class.forName("com.lianwenqi.app.data.PrefsKt")
            .getDeclaredMethod("getDataStore", Context::class.java).apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val store = getter.invoke(null, app.applicationContext) as DataStore<Preferences>
        val originalPrefs = store.data.first()
        val viewModels = ViewModelStore()
        val sessions = mutableListOf<Long>()
        val gate = CompletableDeferred<Unit>()
        val stoppedSave = AiChatViewModel::class.java.getDeclaredField("stoppedReplySave")
            .apply { isAccessible = true }
        val generateJob = AiChatViewModel::class.java.getDeclaredField("generateJob")
            .apply { isAccessible = true }
        var vm: AiChatViewModel? = null
        try {
            container.prefs.setMemoryRetrievalEnabled(false)
            container.prefs.setActiveModelId(0L)
            val original = container.chatRepository.createSession("waiting-send-original", null, null)
                .also { sessions += it }
            val replacement = container.chatRepository.createSession("waiting-send-replacement", null, null)
                .also { sessions += it }
            val active = withContext(Dispatchers.Main) {
                val owner = object : ViewModelStoreOwner {
                    override val viewModelStore: ViewModelStore = viewModels
                }
                ViewModelProvider(owner, object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T =
                        AiChatViewModel(container, enableAiTools = false) as T
                })[AiChatViewModel::class.java].also { vm = it }
            }
            val ready = AiChatViewModel::class.java.getDeclaredField("sessionReady")
                .apply { isAccessible = true }.get(active) as Job
            withTimeout(15_000) { ready.join() }
            val send = withContext(Dispatchers.Main) {
                active.openSession(original)
                stoppedSave.set(active, gate)
                active.send(overrideText = "保存期间排队的旧会话消息")
            }
            withContext(Dispatchers.Main) {
                assertFalse(send.isCompleted)
                assertEquals(null, generateJob.get(active))
                if (switchSession) active.openSession(replacement) else active.stopCurrentWork()
                gate.complete(Unit)
            }
            withTimeout(15_000) { send.join() }
            withContext(Dispatchers.Main) {
                assertEquals(if (switchSession) replacement else original, active.sessionId.value)
                assertEquals(null, generateJob.get(active))
                assertFalse(active.sending.value)
                assertTrue(active.errorMessage.value.isNullOrEmpty())
            }
            sessions.forEach { assertTrue(container.chatRepository.getMessages(it).isEmpty()) }
        } finally {
            gate.complete(Unit)
            withContext(Dispatchers.Main) {
                vm?.let { stoppedSave.set(it, null) }
                viewModels.clear()
            }
            sessions.forEach { container.chatRepository.deleteSession(it) }
            store.updateData { originalPrefs }
        }
    }

    /** 真实 VM 接收 SSE 片段后断开响应体；不访问外部模型。 */
    private suspend fun interruptedGenerationFixture(
        summaryOnly: Boolean,
        regenerate: Boolean = false,
        reasoningOnly: Boolean = false,
        stop: Boolean = false,
        completeNormally: Boolean = false,
        sendAfterFailure: Boolean = false,
        checkHistoricalRounds: Boolean = false,
        rebindWhileStreaming: Boolean = false,
        writeMode: GeneratedContentWriteMode = GeneratedContentWriteMode.OVERWRITE
    ) {
        val app = ApplicationProvider.getApplicationContext<LianWenQiApplication>()
        check(app.packageName != "com.lianwenqi.app") { "Run this fixture in a dedicated test application" }
        val container = app.container
        val prefs = container.prefs
        val getter = Class.forName("com.lianwenqi.app.data.PrefsKt")
            .getDeclaredMethod("getDataStore", Context::class.java).apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val store = getter.invoke(null, app.applicationContext) as DataStore<Preferences>
        val original = store.data.first()
        val viewModels = ViewModelStore()
        val closeResponse = CountDownLatch(1)
        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        server.soTimeout = 15_000
        val executor = Executors.newSingleThreadExecutor()
        var providerId = 0L
        var bookId = 0L
        var otherBookId = 0L
        var tagId = 0L
        var fixtureSessionId = 0L
        var replacementSessionId = 0L
        var vm: AiChatViewModel? = null
        val previousUserText = "请接着写雨夜等候，不要改变人物。"
        val followUpText = "请根据刚才的未完成回答继续写。"
        val existingSummary = "此前保存的完整章节梗概。"
        val existingContent = "此前保存的完整章节正文。"
        val thought = "已收到的思考片段。"
        try {
            // 失败和停止用例也显式打开自动覆盖，确保中断稿永远不会触发写入。
            prefs.setAutoWriteGeneratedContent(writeMode != GeneratedContentWriteMode.MANUAL)
            prefs.setAutoOverwriteChapterContent(writeMode != GeneratedContentWriteMode.ASK_IF_NOT_EMPTY)
            prefs.setGenerationNonStreaming(false)
            prefs.setGenerationAntiTruncation(false)
            prefs.setGenStyleEnabled(summaryOnly)
            prefs.setGenSummaryLimitScope(false)
            prefs.setGenSummaryWordRange(0, 6000)
            prefs.setGenContentWordRange(0, 6000)
            prefs.setGenContentWithSummary(false)
            prefs.setMemoryRetrievalEnabled(false)
            prefs.setGenContentTailEnabled(false)
            prefs.setPrefixAdaptiveFilterEnabled(false)
            if (sendAfterFailure) {
                prefs.setPrefixHistorySummary(false)
                prefs.setPrefixHistoryContent(false)
                prefs.setPrefixHistoryMessage(false)
                prefs.setPrefixHistoryAi(false)
                prefs.setPrefixHistoryUser(false)
            }
            providerId = container.configRepository.saveProvider(Provider(
                name = "interrupted-generation-fixture", baseUrl = "http://127.0.0.1:${server.localPort}/v1"
            ))
            val keyId = container.configRepository.saveProviderKey(ProviderKey(
                providerId = providerId, apiKey = "fixture-interruption-only-key"
            ))
            val modelId = container.configRepository.saveModel(AiModel(
                providerId = providerId, providerKeyId = keyId, name = "interruption-fixture", reasoningEnabled = false
            ))
            prefs.setActiveModelId(modelId)
            bookId = container.bookRepository.createBook(
                "interrupted-generation-fixture", "", null, 0, "第%n卷", "第%n章", aiModelId = modelId
            )
            val chapterId = container.bookRepository.getChapters(bookId).first().id
            container.bookRepository.updateChapterSynopsis(chapterId, existingSummary)
            container.bookRepository.updateChapterContent(chapterId, existingContent)
            tagId = container.styleTagRepository.addUserTag("fixture-interruption", "等待")
            val partial = when {
                reasoningOnly -> ""
                sendAfterFailure -> "123"
                summaryOnly -> buildJsonObject {
                    put("synopsis", "他在雨夜等待。故人迟迟不来。灯火渐渐暗下。")
                    putJsonArray("sentences") {
                        add(buildJsonObject {
                            put("text", "他在雨夜等待。故人迟迟不来。灯火渐渐暗下。")
                            putJsonArray("tags") { add(buildJsonObject { put("id", tagId) }) }
                        })
                    }
                }.toString()
                else -> "雨落在灯下，他又等了一会儿。随后他抬起手，"
            }
            val serving = executor.submit(Callable {
                server.accept().use { socket ->
                    socket.soTimeout = 15_000
                    val input = socket.getInputStream().buffered()
                    fun line(): String {
                        val bytes = ArrayList<Byte>()
                        while (true) {
                            val value = input.read()
                            check(value >= 0 && bytes.size < 16_384)
                            if (value == 10) break
                            bytes += value.toByte()
                        }
                        return bytes.toByteArray().toString(Charsets.US_ASCII).trimEnd('\r')
                    }
                    line()
                    val headers = mutableMapOf<String, String>()
                    while (true) {
                        val header = line()
                        if (header.isEmpty()) break
                        headers[header.substringBefore(':').lowercase()] = header.substringAfter(':').trim()
                    }
                    val length = headers.getValue("content-length").toInt()
                    check(length in 1..1_048_576)
                    val body = ByteArray(length)
                    var offset = 0
                    while (offset < length) {
                        val count = input.read(body, offset, length - offset)
                        check(count > 0)
                        offset += count
                    }
                    val request = Json.parseToJsonElement(body.toString(Charsets.UTF_8)) as JsonObject
                    assertEquals("true", request.getValue("stream").jsonPrimitive.content)
                    fun event(text: String = "", reasoning: String = "") = "data: " + buildJsonObject {
                        putJsonArray("choices") {
                            add(buildJsonObject {
                                put("index", 0)
                                putJsonObject("delta") {
                                    if (text.isNotEmpty()) put("content", text)
                                    if (reasoning.isNotEmpty()) put("reasoning_content", reasoning)
                                }
                            })
                        }
                    } + "\n\n"
                    val chunks = buildString {
                        append(event(reasoning = thought))
                        if (partial.isNotEmpty()) {
                            val middle = partial.length / 2
                            append(event(text = partial.take(middle)))
                            append(event(text = partial.drop(middle)))
                        }
                    }.toByteArray(Charsets.UTF_8)
                    val ending = if (completeNormally) "data: [DONE]\n\n".toByteArray(Charsets.UTF_8) else byteArrayOf()
                    // 失败时故意少于 Content-Length，触发已收到片段后的读取异常。
                    val responseLength = chunks.size + ending.size + if (completeNormally) 0 else 256
                    val head = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\n" +
                        "Content-Length: $responseLength\r\nConnection: close\r\n\r\n"
                    socket.getOutputStream().apply {
                        write(head.toByteArray(Charsets.US_ASCII)); write(chunks); flush()
                    }
                    check(closeResponse.await(15, TimeUnit.SECONDS))
                    if (completeNormally) socket.getOutputStream().apply { write(ending); flush() }
                }
                true
            })
            val active = withContext(Dispatchers.Main) {
                val owner = object : ViewModelStoreOwner {
                    override val viewModelStore: ViewModelStore = viewModels
                }
                ViewModelProvider(owner, object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T =
                        AiChatViewModel(container, defaultBookId = bookId, fixedChapterId = chapterId,
                            enableAiTools = false) as T
                })[AiChatViewModel::class.java]
            }
            vm = active
            withTimeout(15_000) { active.activeModelId.first { it == modelId } }
            val sid = withTimeout(15_000) { active.sessionId.first { it != null } }!!
            fixtureSessionId = sid
            val chat = container.chatRepository
            val books = container.bookRepository
            val otherChapterId = if (checkHistoricalRounds || rebindWhileStreaming) {
                otherBookId = books.createBook("另一书", "", null, 0, "第%n卷", "第%n章", aiModelId = modelId)
                books.getChapters(otherBookId).first().id.also {
                    books.updateChapterSynopsis(it, "另一书梗概")
                    books.updateChapterContent(it, "另一书原稿")
                }
            } else 0L
            if (checkHistoricalRounds) {
                val original = books.createChapter(bookId)
                books.updateChapterSynopsis(original, "原章梗概")
                books.updateChapterContent(original, "原章正文")
                val historical = chat.addMessage(sid, ChatRole.USER, "生成正文\n原提示", chapterId = original)
                chat.addMessage(sid, ChatRole.ASSISTANT, "原回答", replyToId = historical, chapterId = original)
                chat.addMessage(sid, ChatRole.USER, "后续对话", chapterId = chapterId)
                val before = chat.getMessages(sid)
                val message = checkNotNull(chat.getMessage(historical))
                suspend fun rejected(viewModel: AiChatViewModel, id: Long, edit: Boolean = false) {
                    withContext(Dispatchers.Main) {
                        viewModel.clearGenerationMessage()
                        if (edit) {
                            viewModel.beginEditUserMessage(message)
                            viewModel.input.value = "修改后提示"
                            viewModel.startGenerateContent { error("不能写入梗概") }
                        } else viewModel.regenerate(id) { error("不能写入梗概") }
                    }
                    withTimeout(10_000) {
                        viewModel.generationMessage.first { it.orEmpty().contains("原章节") }
                        viewModel.generationState.first { it == FlowState.Cancelled }
                    }
                    if (edit) withContext(Dispatchers.Main) {
                        assertEquals(historical, viewModel.editingUserMessageId.value)
                        assertEquals("修改后提示", viewModel.input.value)
                        viewModel.cancelEditUserMessage()
                    }
                    assertEquals(null, viewModel.contentWrites.pending)
                }
                rejected(active, historical)
                rejected(active, historical, edit = true)
                assertEquals(before, chat.getMessages(sid))
                assertEquals("原章正文", books.getChapter(original)!!.content)
                assertEquals(existingContent, books.getChapter(chapterId)!!.content)
                // 导航栏没有固定章节，必须检查历史章节与会话绑定书籍，并拒绝已删除的章节。
                val navigation = withContext(Dispatchers.Main) {
                    val owner = object : ViewModelStoreOwner { override val viewModelStore = viewModels }
                    ViewModelProvider(owner, object : ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : ViewModel> create(modelClass: Class<T>): T =
                            AiChatViewModel(container, enableAiTools = false) as T
                    })["navigation", AiChatViewModel::class.java].also { it.openSession(sid) }
                }
                withTimeout(10_000) { navigation.activeModelId.first { it == modelId } }
                val session = checkNotNull(chat.getSession(sid))
                chat.updateSession(session.copy(bookId = otherBookId))
                rejected(navigation, historical)
                chat.updateSession(session)
                books.deleteChapter(bookId, original)
                rejected(navigation, historical)
                assertEquals(before, chat.getMessages(sid))
                assertEquals("另一书原稿", books.getChapter(otherChapterId)!!.content)
                assertEquals(existingContent, books.getChapter(chapterId)!!.content)
                assertFalse(serving.isDone)
            }
            var oldAnswerId = 0L
            val userId = if (regenerate) {
                val id = container.chatRepository.addMessage(
                    sid, ChatRole.USER, "生成正文\n继续写", chapterId = chapterId
                )
                oldAnswerId = container.chatRepository.addMessage(
                    sid, ChatRole.ASSISTANT, "此前完整的助手回答。", replyToId = id, chapterId = chapterId
                )
                id
            } else 0L
            withContext(Dispatchers.Main) {
                when {
                    regenerate -> active.regenerate(userId) { error("Must not write a synopsis") }
                    summaryOnly -> active.startGenerateSummary()
                    else -> {
                        if (sendAfterFailure) active.input.value = previousUserText
                        active.startGenerateContent { error("Must not write a synopsis") }
                    }
                }
            }
            withTimeout(15_000) { active.streamingReasoning.first { it == thought } }
            if (partial.isNotEmpty()) withTimeout(15_000) { active.streamingContent.first { it == partial } }
            if (rebindWhileStreaming) {
                chat.updateSession(checkNotNull(chat.getSession(sid)).copy(bookId = otherBookId, chapterId = null))
            }
            if (stop) withContext(Dispatchers.Main) { active.stopCurrentWork() }
            closeResponse.countDown()
            val expectedState = when {
                stop -> FlowState.Cancelled
                completeNormally -> FlowState.Done
                else -> FlowState.Failed
            }
            assertEquals(expectedState, withTimeout(15_000) {
                active.generationState.first { it == expectedState }
            })
            withTimeout(15_000) { active.pendingReplyToId.first { it == 0L } }
            assertTrue(serving.get(5, TimeUnit.SECONDS))
            if (stop) {
                // 停止会异步保存回答；不调用 restore，也不依赖草稿恢复入口。
                withTimeout(15_000) {
                    active.messages.first { rows -> rows.any { it.role == ChatRole.ASSISTANT && it.id != oldAnswerId } }
                }
                withTimeout(15_000) {
                    container.generationDraftStore.drafts.first { rows -> rows.none { it.sessionId == sid } }
                }
            }
            val saved = container.chatRepository.getMessages(sid)
                .filter { it.role == ChatRole.ASSISTANT && it.id > oldAnswerId }.single()
            when {
                stop -> {
                    assertTrue(saved.content.startsWith("【生成中断】"))
                    assertTrue(saved.content.endsWith(partial))
                }
                completeNormally -> assertEquals(partial, saved.content)
                else -> {
                    assertTrue(saved.content.startsWith("（生成中断："))
                    if (partial.isNotEmpty()) assertTrue(saved.content.endsWith("\n\n$partial"))
                    assertEquals(0L, saved.replyToId)
                    assertTrue(active.generationMessage.value.orEmpty().contains("已保留未完成内容"))
                }
            }
            assertTrue(container.generationDraftStore.all().none { it.sessionId == sid })
            assertEquals(thought, saved.reasoning)
            assertEquals(chapterId, saved.chapterId)
            if (!stop) assertEquals(if (summaryOnly) GEN_KIND_SUMMARY else "", PromptLog.decode(saved.promptLog)!!.genKind)
            assertEquals("", active.streamingContent.value)
            assertEquals("", active.streamingReasoning.value)
            assertEquals(existingSummary, container.bookRepository.getChapter(chapterId)!!.summary)
            if (rebindWhileStreaming) {
                assertEquals(0L, saved.replyToId)
                assertTrue(active.generationMessage.value.orEmpty().contains("未写入章节"))
                assertEquals("另一书原稿", books.getChapter(otherChapterId)!!.content)
                assertEquals(otherBookId, chat.getSession(sid)!!.bookId)
            }
            val expectedBody = if (completeNormally && !rebindWhileStreaming && writeMode == GeneratedContentWriteMode.OVERWRITE) {
                TextTool.oneKeyFormat(partial, prefs.format.first())
            } else existingContent
            assertEquals(expectedBody, container.bookRepository.getChapter(chapterId)!!.content)
            withContext(Dispatchers.Main) {
                val pending = active.contentWrites.pending
                if (completeNormally && writeMode == GeneratedContentWriteMode.ASK_IF_NOT_EMPTY) {
                    checkNotNull(pending)
                    assertEquals(chapterId, pending.chapterId)
                    active.contentWrites.dismiss(pending)
                }
                assertEquals(null, active.contentWrites.pending)
            }
            assertEquals(expectedBody, container.bookRepository.getChapter(chapterId)!!.content)
            assertTrue(container.styleTagRepository.summaryTags(chapterId).isEmpty())
            if (sendAfterFailure) {
                val nextRequest = executor.submit(Callable {
                    server.accept().use { socket ->
                        socket.soTimeout = 15_000
                        val input = socket.getInputStream().buffered()
                        fun line(): String {
                            val bytes = ArrayList<Byte>()
                            while (true) {
                                val value = input.read()
                                check(value >= 0 && bytes.size < 16_384)
                                if (value == 10) break
                                bytes += value.toByte()
                            }
                            return bytes.toByteArray().toString(Charsets.US_ASCII).trimEnd('\r')
                        }
                        line()
                        val headers = mutableMapOf<String, String>()
                        while (true) {
                            val header = line()
                            if (header.isEmpty()) break
                            headers[header.substringBefore(':').lowercase()] = header.substringAfter(':').trim()
                        }
                        val length = headers.getValue("content-length").toInt()
                        check(length in 1..1_048_576)
                        val body = ByteArray(length)
                        var offset = 0
                        while (offset < length) {
                            val count = input.read(body, offset, length - offset)
                            check(count > 0)
                            offset += count
                        }
                        val request = Json.parseToJsonElement(body.toString(Charsets.UTF_8)).jsonObject
                        val response = "data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"继续后的回答。\"}}]}\n\ndata: [DONE]\n\n"
                            .toByteArray(Charsets.UTF_8)
                        val head = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\n" +
                            "Content-Length: ${response.size}\r\nConnection: close\r\n\r\n"
                        socket.getOutputStream().apply {
                            write(head.toByteArray(Charsets.US_ASCII)); write(response); flush()
                        }
                        request
                    }
                })
                val sent = withContext(Dispatchers.Main) { active.send(overrideText = followUpText) }
                withTimeout(15_000) { active.generationMessage.first { it.isNullOrEmpty() } }
                withTimeout(15_000) { sent.join() }
                val request = nextRequest.get(15, TimeUnit.SECONDS)
                val turns = request.getValue("messages").jsonArray.map { it.jsonObject }
                assertTrue(turns.any {
                    it["role"]?.jsonPrimitive?.content == "assistant" &&
                        it["content"]?.jsonPrimitive?.content.orEmpty().contains("123")
                })
                assertTrue(turns.any {
                    it["role"]?.jsonPrimitive?.content == "user" &&
                        it["content"]?.jsonPrimitive?.content.orEmpty().contains(previousUserText)
                })
                assertTrue(turns.any {
                    it["role"]?.jsonPrimitive?.content == "user" &&
                        it["content"]?.jsonPrimitive?.content.orEmpty().contains(followUpText)
                })
                withTimeout(15_000) { active.sending.first { !it } }
                assertTrue(active.generationMessage.value.isNullOrEmpty())
                withContext(Dispatchers.Main) {
                    active.errorMessage.value = "上一会话残留错误"
                    active.newSession()
                }
                replacementSessionId = withTimeout(15_000) { active.sessionId.first { it != null && it != sid } }!!
                assertTrue(active.errorMessage.value.isNullOrEmpty())
            }
            if (oldAnswerId > 0L) {
                val oldAnswer = container.chatRepository.getMessage(oldAnswerId)!!
                assertEquals(!completeNormally || rebindWhileStreaming, oldAnswer.active)
                assertEquals("此前完整的助手回答。", oldAnswer.content)
            }
        } finally {
            closeResponse.countDown()
            withContext(Dispatchers.Main) { viewModels.clear() }
            server.close()
            executor.shutdownNow()
            listOf(fixtureSessionId, replacementSessionId, vm?.sessionId?.value ?: 0L)
                .filter { it > 0L }.distinct().forEach {
                    container.chatRepository.deleteSession(it)
                    container.generationDraftStore.removeSession(it)
                }
            if (bookId > 0L) container.bookRepository.deleteBook(bookId)
            if (otherBookId > 0L) container.bookRepository.deleteBook(otherBookId)
            if (tagId > 0L) container.styleTagRepository.deleteUserTag(tagId)
            if (providerId > 0L) container.configRepository.deleteProvider(providerId)
            store.updateData { original }
        }
    }

    @Test
    fun productionFlowUsesSeparateTaggingModelAndReusesTagsOnTheNextGeneration() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<LianWenQiApplication>()
        check(app.packageName != "com.lianwenqi.app") { "Run this fixture in a dedicated test application" }
        val container = app.container
        val prefs = container.prefs
        val getter = Class.forName("com.lianwenqi.app.data.PrefsKt")
            .getDeclaredMethod("getDataStore", Context::class.java).apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val store = getter.invoke(null, app.applicationContext) as DataStore<Preferences>
        val original = store.data.first()
        val viewModels = ViewModelStore()
        val providerIds = mutableListOf<Long>()
        val received = CopyOnWriteArrayList<Pair<String, JsonObject>>()
        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        server.soTimeout = 25_000
        val executor = Executors.newSingleThreadExecutor()
        var bookId = 0L
        var tagId = 0L
        var vm: AiChatViewModel? = null
        val summary = "他在雨夜等候。故人迟迟不来。灯火渐渐暗下。"
        try {
            prefs.setGenStyleEnabled(true)
            prefs.setGenerationNonStreaming(true)
            prefs.setGenerationAntiTruncation(false)
            prefs.setGenContentWithSummary(false)
            prefs.setMemoryRetrievalEnabled(false)
            prefs.setGenContentTailEnabled(false)
            prefs.setGenContentWordRange(0, 6000)
            suspend fun model(path: String): Long {
                val provider = container.configRepository.saveProvider(Provider(
                    name = "tag-routing-$path", baseUrl = "http://127.0.0.1:${server.localPort}/$path/v1"
                )).also { providerIds += it }
                val key = container.configRepository.saveProviderKey(ProviderKey(
                    providerId = provider, apiKey = "fixture-$path-only-key"
                ))
                return container.configRepository.saveModel(AiModel(
                    providerId = provider, providerKeyId = key, name = "$path-fixture", reasoningEnabled = false
                ))
            }
            val writingId = model("writing")
            val taggingId = model("tagging")
            prefs.setActiveModelId(writingId)
            prefs.setSummaryTaggingModelId(taggingId)
            bookId = container.bookRepository.createBook(
                "tag-model-routing-fixture", "", null, 0, "第%n卷", "第%n章", aiModelId = writingId
            )
            val chapterId = container.bookRepository.getChapters(bookId).first().id
            container.bookRepository.updateChapterSynopsis(chapterId, summary)
            tagId = container.styleTagRepository.addUserTag("fixture-routing", "等待")
            val serving = executor.submit(Callable {
                repeat(3) {
                    server.accept().use { socket ->
                        socket.soTimeout = 15_000
                        val input = socket.getInputStream().buffered()
                        fun line(): String {
                            val bytes = ArrayList<Byte>()
                            while (true) {
                                val value = input.read()
                                check(value >= 0 && bytes.size < 16_384)
                                if (value == 10) break
                                bytes += value.toByte()
                            }
                            return bytes.toByteArray().toString(Charsets.US_ASCII).trimEnd('\r')
                        }
                        val requestLine = line()
                        val headers = mutableMapOf<String, String>()
                        while (true) {
                            val header = line()
                            if (header.isEmpty()) break
                            headers[header.substringBefore(':').lowercase()] = header.substringAfter(':').trim()
                        }
                        val length = headers.getValue("content-length").toInt()
                        check(length in 1..1_048_576)
                        val bytes = ByteArray(length)
                        var offset = 0
                        while (offset < length) {
                            val count = input.read(bytes, offset, length - offset)
                            check(count > 0)
                            offset += count
                        }
                        val request = Json.parseToJsonElement(bytes.toString(Charsets.UTF_8)) as JsonObject
                        received += requestLine to request
                        val isTagging = requestLine.contains("/tagging/")
                        assertEquals("Bearer fixture-${if (isTagging) "tagging" else "writing"}-only-key", headers["authorization"])
                        val reply = if (isTagging) {
                            """{"sentences":[{"text":"$summary","tags":[{"id":$tagId}]}]}"""
                        } else "雨落在灯下，他又等了一会儿。"
                        val response = buildJsonObject {
                            put("id", "fixture")
                            putJsonArray("choices") {
                                add(buildJsonObject {
                                    put("index", 0)
                                    putJsonObject("message") { put("role", "assistant"); put("content", reply) }
                                    put("finish_reason", "stop")
                                })
                            }
                        }.toString().toByteArray(Charsets.UTF_8)
                        val head = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n" +
                            "Content-Length: ${response.size}\r\nConnection: close\r\n\r\n"
                        socket.getOutputStream().apply {
                            write(head.toByteArray(Charsets.US_ASCII)); write(response); flush()
                        }
                    }
                }
                true
            })
            val active = withContext(Dispatchers.Main) {
                val owner = object : ViewModelStoreOwner {
                    override val viewModelStore: ViewModelStore = viewModels
                }
                ViewModelProvider(owner, object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T =
                        AiChatViewModel(container, defaultBookId = bookId, fixedChapterId = chapterId,
                            enableAiTools = false) as T
                })[AiChatViewModel::class.java]
            }
            vm = active
            withTimeout(15_000) { active.activeModelId.first { it == writingId } }
            withTimeout(15_000) { active.sessionId.first { it != null } }
            repeat(2) {
                withContext(Dispatchers.Main) { active.startGenerateContent { error("Summary generation must remain off") } }
                val state = withTimeout(25_000) {
                    active.generationState.first { it == FlowState.Done || it == FlowState.Failed }
                }
                assertEquals("Generation failed: ${active.generationMessage.value}", FlowState.Done, state)
                assertEquals(writingId, active.activeModelId.value)
                assertEquals(writingId, prefs.activeModelId.first())
            }
            assertTrue(serving.get(5, TimeUnit.SECONDS))
            assertEquals(listOf("tagging-fixture", "writing-fixture", "writing-fixture"),
                received.map { it.second.getValue("model").jsonPrimitive.content })
            assertTrue(received.first().first.contains("/tagging/v1/"))
            assertTrue(received.drop(1).all { it.first.contains("/writing/v1/") })
            assertTrue(container.styleTagRepository.summaryTags(chapterId).any { it.tagId == tagId })
            assertEquals(summary, container.bookRepository.getChapter(chapterId)!!.summary)
            assertFalse(container.bookRepository.getChapter(chapterId)!!.content.isNotBlank())
        } finally {
            withContext(Dispatchers.Main) { viewModels.clear() }
            server.close()
            executor.shutdownNow()
            vm?.sessionId?.value?.let {
                container.chatRepository.deleteSession(it)
                container.generationDraftStore.removeSession(it)
            }
            if (bookId > 0L) container.bookRepository.deleteBook(bookId)
            if (tagId > 0L) container.styleTagRepository.deleteUserTag(tagId)
            providerIds.forEach { container.configRepository.deleteProvider(it) }
            store.updateData { original }
        }
    }
}
