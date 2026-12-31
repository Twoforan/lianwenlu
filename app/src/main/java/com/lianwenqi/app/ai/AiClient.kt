package com.lianwenqi.app.ai

import android.util.Log
import com.lianwenqi.app.background.AiRequestGuard
import com.lianwenqi.app.background.withRequest
import com.lianwenqi.app.data.entity.ApiType
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.util.extractLeakedToolCalls
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSource
import java.io.IOException
import java.net.ProxySelector
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** OpenAI 兼容的 AI 客户端：支持 chat completions 与 responses 两种接口 */
class AiClient(
    private val client: OkHttpClient = defaultClient(),
    private val requestGuard: AiRequestGuard = AiRequestGuard.Noop,
    private val optionsProvider: suspend () -> AiGenerationOptions = { AiGenerationOptions() }
) {
    // 与常规客户端共用连接池等配置，仅非流式选项开启的请求使用。
    // 完整回复可能在长时间思考后才返回，等待结果不设读超时或整次调用时限。
    private val nonStreamingClient by lazy {
        client.newBuilder()
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }

    // A plan batch consumes one durable send permit. Even a 503 Retry-After: 0 must not replay it.
    private class SingleSend {
        val used = java.util.concurrent.atomic.AtomicBoolean(false)
    }
    private val singleSendClient by lazy {
        client.newBuilder().retryOnConnectionFailure(false)
            .readTimeout(15, TimeUnit.MINUTES)
            .callTimeout(client.callTimeoutMillis.takeIf { it > 0 }?.toLong() ?: TimeUnit.MINUTES.toMillis(20), TimeUnit.MILLISECONDS)
            .followRedirects(false).followSslRedirects(false)
            .addNetworkInterceptor { chain ->
                val request = chain.request()
                if (request.tag(SingleSend::class.java)?.used?.compareAndSet(false, true) != true) {
                    throw IOException("计划请求禁止重复发送")
                }
                chain.proceed(request)
            }.build()
    }

    /** Fixed, non-streaming, no tools/search, no fallback or auto-continuation. */
    internal suspend fun revisionOnce(endpoint: ModelEndpoint, turns: List<ChatTurn>): AiResult = requestGuard.withRequest {
        withContext(Dispatchers.IO) {
            require(endpoint.blockedReason == null && endpoint.apiKey.isNotBlank() && endpoint.provider.baseUrl.isNotBlank())
            // 不能让扩展思考把本批的输出上限重新抬高；仅在本请求预算不足时关闭。
            val fitsThinking = endpoint.apiType != ApiType.ANTHROPIC_MESSAGES ||
                reasoningFields(endpoint, endpoint.apiType).requiredMaxTokens <= endpoint.maxTokens
            val target = endpoint.copy(systemPrompt = "", forceEnglishThinking = false, requestWebSearch = false,
                reasoningEnabled = endpoint.reasoningEnabled && fitsThinking)
            val template = generationTemplate(target, currentCoroutineContext()[AiConversation]).newBuilder()
                .tag(SingleSend::class.java, SingleSend()).build()
            try {
                when (target.apiType) {
                    ApiType.CHAT_COMPLETIONS -> chatCompletions(template, target, turns, emptyList(), false, true, false, null)
                    ApiType.RESPONSES -> responses(template, target, turns, emptyList(), true)
                    ApiType.ANTHROPIC_MESSAGES -> anthropicMessages(template, target, turns, emptyList(), true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AiResult.fail(AiError.fromThrowable(e))
            }
        }
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    private fun endpoint(baseUrl: String, apiType: ApiType): String {
        val base = baseUrl.trim().trimEnd('/')
        return when (apiType) {
            ApiType.CHAT_COMPLETIONS ->
                if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
            ApiType.RESPONSES ->
                if (base.endsWith("/responses")) base else "$base/responses"
            ApiType.ANTHROPIC_MESSAGES ->
                if (base.endsWith("/messages")) base else "$base/messages"
        }
    }

    /** 每次 chat 只组装一次地址和请求头，流式回退、工具重试和抗截断续写只替换正文。 */
    private fun generationTemplate(endpoint: ModelEndpoint, conversation: AiConversation?): Request {
        val url = endpoint(endpoint.provider.baseUrl, endpoint.apiType).toHttpUrl()
        return Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${endpoint.apiKey}")
            .header("Content-Type", "application/json")
            .apply {
                if (endpoint.apiType == ApiType.ANTHROPIC_MESSAGES) {
                    header("x-api-key", endpoint.apiKey)
                    header("anthropic-version", ANTHROPIC_VERSION)
                }
                if (OpenCodeGo.isGenerationEndpoint(url.toUri())) {
                    header("User-Agent", "LianWenLu-Android")
                    header(OpenCodeGo.SESSION_HEADER, OpenCodeGo.sessionId(conversation?.conversationKey))
                }
            }
            .build()
    }

    private fun Request.withJsonBody(bodyText: String): Request =
        newBuilder().post(bodyText.toRequestBody(JSON_MEDIA)).build()

    /** OkHttp 重定向时会保留自定义头，Go 会话标识只能发送给选定的生成接口。 */
    private fun OkHttpClient.generationCall(request: Request) =
        if (request.header(OpenCodeGo.SESSION_HEADER) != null && followRedirects) {
            newBuilder().followRedirects(false).build().newCall(request)
        } else newCall(request)

    /** 403 也可能来自模型权限或网关策略，不据此判定密钥过期，也不回显拦截页。 */
    private fun errorForStatus(code: Int, body: String?): AiError = when (code) {
        401 -> AiError.Unauthorized()
        403 -> AiError.Server(code, null)
        else -> AiError.Server(code, body)
    }

    /**
     * 读取供应商可用模型列表。
     * 失败时返回 [Result.failure]（异常为 [AiException]，内含可区分类型的 [AiError]），
     * 不再把不同性质的错误压成一句「读取模型失败：xxx」。
     *
     * 注意：未填 apiKey / apiKey 含非法字符（如中文）/ baseUrl 非法 都在此处提前拦截或兜底为
     * [AiError.InvalidConfig]，绝不能抛出异常 —— 一旦异常逃出协程会直接把 App 打崩
     * （OkHttp 对含中文的 header 会抛 IllegalArgumentException）。
     */
    suspend fun listModels(baseUrl: String, apiKey: String): Result<List<String>> =
        listModelInfos(baseUrl, apiKey).map { infos -> infos.map { it.id } }

    /**
     * 读取供应商模型列表，并解析供应商暴露的上下文窗口。
     *
     * 不同供应商字段名不一致（context_length / context_window / max_model_len 等），
     * 解析不到时 [RemoteModelInfo.contextWindow] 为 0，调用方不得用 0 覆盖已有配置。
     */
    suspend fun listModelInfos(baseUrl: String, apiKey: String): Result<List<RemoteModelInfo>> {
        if (apiKey.isBlank()) {
            return Result.failure(AiException(AiError.InvalidConfig("未填写 apikey")))
        }
        val bad = apiKey.firstOrNull { it.code >= 0x7f || it.code <= 0x1f }
        if (bad != null) {
            return Result.failure(AiException(AiError.InvalidConfig("apikey 含非法字符（不支持中文或控制字符），请重新填写")))
        }
        val trimmedBase = baseUrl.trim()
        if (trimmedBase.isBlank()) {
            return Result.failure(AiException(AiError.InvalidConfig("未填写 baseUrl")))
        }
        if (!trimmedBase.startsWith("http://") && !trimmedBase.startsWith("https://")) {
            return Result.failure(AiException(AiError.InvalidConfig("baseUrl 格式不正确（需以 http:// 或 https:// 开头）")))
        }
        return withContext(Dispatchers.IO) {
            val base = trimmedBase.trimEnd('/')
            val url = if (base.endsWith("/models")) base else "$base/models"
            try {
                // 构造请求也放进 try：非法 url / 非法 header 都只会变成 Result.failure，不会崩 App
                val request = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $apiKey")
                    .get()
                    .build()
                client.newCall(request).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(AiException(errorForStatus(resp.code, body.take(200))))
                    }
                    Result.success(
                        json.decodeFromString<ModelListResponse>(body).data.map {
                            RemoteModelInfo(it.id, it.resolvedContextWindow())
                        }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Result.failure(AiException(AiError.fromThrowable(e)))
            }
        }
    }

    /**
     * 当前配置下实际请求的对话地址。
     * 设置页「测试对话」会把它展示出来，便于直接核对 baseUrl 是否少了 /v1、接口类型是否选错。
     */
    fun chatUrl(baseUrl: String, apiType: ApiType): String = endpoint(baseUrl, apiType)

    /**
     * 真实对话连通性测试：发送一次最小的非流式请求，
     * 同时验证 baseUrl + apiKey + 接口类型 + 模型名 四项是否都可用。
     *
     * 与「测试读取模型」不同：`/models` 能通并不代表 `/chat/completions` 能通，
     * 中转站经常只实现其中一部分，所以必须真正发一次对话请求才能确认。
     */
    suspend fun testChat(endpoint: ModelEndpoint, timeoutMs: Long = 45_000L): AiResult = withTimeoutOrNull(timeoutMs) {
        // 探测只发一次，不随长文偏好无限等待或自动续写。外部取消仍向上传递。
        val result = chat(
            endpoint = endpoint.copy(
                temperature = 0.3f,
                // 0 表示不发送 max_tokens，避免测试被输出上限截断
                maxTokens = 0,
                reasoningEnabled = false
            ),
            turns = listOf(ChatTurn(ChatRole.USER, "连通性测试：请只回复 OK")),
            antiTruncationOverride = false,
            nonStreamingOverride = false
        )
        if (result.success && result.content.isBlank()) {
            invalidChatReply("会话响应中没有正文，请检查模型和接口类型")
        } else result
    } ?: AiResult.fail(AiError.Timeout("会话测试超时，请查看反代或供应商的调用记录，确认是否已计费"))

    /**
     * 发送对话请求。
     * [onDelta] 非空时使用流式（SSE）请求，边收边回调 (正文增量, 思考增量)，用于「实时显示生成」；
     * 为空时一次性返回整段结果。
     * [tools] 非空时随请求携带工具定义；供应商拒绝该字段（400）时自动重试一次不带 tools 的请求，
     * 并在结果上标记 [AiResult.toolsUnsupported]，由上层提示改用手动导入。
     * 流式请求失败且判定为供应商不支持 SSE 时，自动回退一次非流式请求。
     */
    suspend fun chat(
        endpoint: ModelEndpoint,
        turns: List<ChatTurn>,
        tools: List<AiToolSpec> = emptyList(),
        onDelta: ((String, String) -> Unit)? = null,
        /** 本轮是否请求模型内置的联网搜索（仅 chat/completions 支持，随 tools 一起发送） */
        webSearch: Boolean = false,
        /** 结构化短请求可显式关闭全局抗截断续写；null 表示沿用设置。 */
        antiTruncationOverride: Boolean? = null,
        /** 结构化请求可显式选择非流式；null 表示沿用设置。 */
        nonStreamingOverride: Boolean? = null
    ): AiResult = requestGuard.withRequest {
        withContext(Dispatchers.IO) {
            endpoint.blockedReason?.let { return@withContext AiResult.fail(it) }
            val apiKey = endpoint.apiKey
            if (endpoint.provider.baseUrl.isBlank()) return@withContext AiResult.fail("未配置 baseUrl")
            if (apiKey.isBlank()) return@withContext AiResult.fail("该模型所属密钥未填写 API Key，请到设置中补填")

            val configuredOptions = optionsProvider()
            val options = configuredOptions.copy(
                antiTruncation = antiTruncationOverride ?: configuredOptions.antiTruncation,
                nonStreaming = nonStreamingOverride ?: configuredOptions.nonStreaming
            )
            // 开启非流式时不回调增量，并允许等待完整结果；本轮选项固定，不影响并发请求。
            val effectiveOnDelta = onDelta?.takeUnless { options.nonStreaming }
            val wantsStream = effectiveOnDelta != null
            var sseDisabled = false
            val conversation = currentCoroutineContext()[AiConversation]
            // 在 runOnce 的错误处理范围内解析 URL 和校验请求头。
            val template by lazy(LazyThreadSafetyMode.NONE) { generationTemplate(endpoint, conversation) }

            suspend fun runOnce(
                requestTurns: List<ChatTurn>,
                withTools: Boolean,
                stream: Boolean,
                emitDeltas: Boolean
            ): AiResult = runCatching {
                val activeTools = if (withTools) tools else emptyList()
                val search = webSearch && withTools && endpoint.apiType == ApiType.CHAT_COMPLETIONS
                val delta = if (emitDeltas) effectiveOnDelta else null
                when (endpoint.apiType) {
                    ApiType.CHAT_COMPLETIONS -> chatCompletions(
                        template, endpoint, requestTurns, activeTools, search, options.nonStreaming, stream, delta
                    )
                    ApiType.RESPONSES ->
                        if (stream) streamResponses(template, endpoint, stripImages(requestTurns), activeTools, delta ?: { _, _ -> })
                        else responses(template, endpoint, stripImages(requestTurns), activeTools, options.nonStreaming)
                    ApiType.ANTHROPIC_MESSAGES ->
                        if (stream) streamAnthropic(template, endpoint, stripImages(requestTurns), activeTools, delta ?: { _, _ -> })
                        else anthropicMessages(template, endpoint, stripImages(requestTurns), activeTools, options.nonStreaming)
                }
            }.getOrElse {
                // 用户主动「停止响应」时协程被取消，需要原样抛出，不能当成请求失败
                if (it is CancellationException) throw it
                AiResult.fail(AiError.fromThrowable(it))
            }

            // 不支持 SSE 的供应商：本会话内自动回退一次非流式请求，避免用户反复失败
            suspend fun attempt(
                requestTurns: List<ChatTurn>,
                withTools: Boolean,
                emitDeltas: Boolean = true
            ): AiResult {
                if (wantsStream && !sseDisabled) {
                    val streamed = runOnce(requestTurns, withTools, stream = true, emitDeltas = emitDeltas)
                    if (!sseUnsupported(streamed, endpoint.apiType)) return streamed
                    sseDisabled = true
                }
                return runOnce(requestTurns, withTools, stream = false, emitDeltas = emitDeltas)
            }

            suspend fun continueIfNeeded(initial: AiResult, withTools: Boolean): AiResult {
                if (!options.antiTruncation || withTools || !initial.truncated) return initial
                var combined = initial.copy(
                    content = initial.content.ifBlank { initial.partialContent },
                    partialContent = ""
                )
                var continuationTurns = turns + listOf(
                    ChatTurn(ChatRole.ASSISTANT, combined.content),
                    ChatTurn(ChatRole.USER, "请从上次中断处继续，直接输出剩余内容，不要重复已经输出的部分。")
                )
                repeat(MAX_AUTO_CONTINUATIONS) {
                    if (!combined.truncated) return combined
                    // Continuation output is withheld until its overlap with existing text is known,
                    // so the live stream and the stored final response remain identical.
                    val next = attempt(continuationTurns, withTools = false, emitDeltas = false)
                    // Explicit stops cannot be treated as another length-limited continuation,
                    // nor can earlier text/tools mask a later provider refusal or filter verdict.
                    if (next.error is AiError.ResponseStopped) return next
                    val nextText = next.content.ifBlank { next.partialContent }
                    val failedWithoutText = nextText.isBlank() && !next.success
                    val addition = continuationAddition(combined.content, nextText)
                    if (addition.isNotEmpty() || next.reasoning.isNotBlank()) {
                        effectiveOnDelta?.invoke(addition, next.reasoning)
                    }
                    combined = combined.copy(
                        success = next.success,
                        content = combined.content + addition,
                        reasoning = listOf(combined.reasoning, next.reasoning)
                            .filter { it.isNotBlank() }.joinToString("\\n"),
                        promptTokens = combined.promptTokens + next.promptTokens,
                        completionTokens = combined.completionTokens + next.completionTokens,
                        cacheUsage = if (failedWithoutText) combined.cacheUsage else next.cacheUsage,
                        error = next.error,
                        truncated = next.truncated || failedWithoutText,
                        partialContent = ""
                    )
                    // 正文为空的失败续写也可能已收到思考；先合并和回调，再保留原有停止语义。
                    if (failedWithoutText) return combined
                    continuationTurns = turns + listOf(
                        ChatTurn(ChatRole.ASSISTANT, combined.content),
                        ChatTurn(ChatRole.USER, "请继续输出尚未完成的内容，不要重复前文。")
                    )
                }
                return combined
            }

            val hasTools = tools.isNotEmpty() || webSearch
            var first = continueIfNeeded(attempt(turns, hasTools), hasTools)
            val rejectedTools = hasTools && (first.error as? AiError.Server)?.code == 400
            if (rejectedTools) {
                val retry = continueIfNeeded(attempt(turns, withTools = false), withTools = false)
                if (retry.success) retry.copy(toolsUnsupported = true) else retry
            } else first
        }
    }

    /**
     * 判断流式请求失败是否因为供应商不支持 SSE。
     *
     * Chat Completions 在同一次响应里兼容普通 JSON，断流不再作为重发依据。
     * 另外两个协议仍沿用原有的 EOF 回退。
     */
    private fun sseUnsupported(result: AiResult, apiType: ApiType): Boolean {
        if (result.success || result.partialContent.isNotEmpty()) return false
        return when (val error = result.error) {
            is AiError.Server -> {
                val body = error.body.orEmpty().lowercase()
                body.contains("stream") && listOf(
                    "not support", "unsupported", "unknown", "unrecognized", "invalid"
                ).any { body.contains(it) }
            }

            is AiError.Network -> apiType != ApiType.CHAT_COMPLETIONS && error.cause.message.orEmpty().contains("响应中断")
            else -> false
        }
    }

    /**
     * 非流式读取覆盖响应头和完整正文，取消监听保留到读取结束。
     * 返回的 Response 仅用于读取状态码、响应头等元信息，body 已读取并关闭。
     */
    private suspend fun executeText(request: Request, waitWithoutTimeout: Boolean): Pair<Response, String> =
        executeWithBody(request, waitWithoutTimeout) { resp -> resp to resp.body?.string().orEmpty() }

    /** 在 IO 线程读取整个响应或事件流。取消时关闭在途调用，包括等待响应头或下一行的阶段。 */
    private suspend fun <T> executeWithBody(
        request: Request, waitWithoutTimeout: Boolean, read: (Response) -> T
    ): T = suspendCancellableCoroutine { cont ->
        val transport = if (request.tag(SingleSend::class.java) != null) singleSendClient
            else if (waitWithoutTimeout) nonStreamingClient else client
        val call = transport.generationCall(request)
        cont.invokeOnCancellation { call.cancel() }
        try {
            val result = call.execute().use(read)
            cont.resume(result)
        } catch (e: Throwable) {
            cont.resumeWithException(e)
        }
    }

    /** 把阻塞式的 OkHttp 调用包装成可取消的挂起函数：协程取消时同步取消在途请求 */
    private suspend fun execute(request: Request): Response =
        suspendCancellableCoroutine { cont ->
            val call = client.generationCall(request)
            cont.invokeOnCancellation { call.cancel() }
            try {
                cont.resume(call.execute())
            } catch (e: Throwable) {
                cont.resumeWithException(e)
            }
        }

    /**
     * 读取 SSE 的一行。读取本身是阻塞调用，若在等待数据期间协程被取消（「停止响应」），
     * 需要主动关闭数据源以立刻中断阻塞读取；否则协程会一直卡在读取上，
     * 表现就是停止响应后界面长时间停在「正在生成」。
     */
    private suspend fun readLineOrNull(source: BufferedSource): String? =
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { runCatching { source.close() } }
            try {
                cont.resume(source.readUtf8Line())
            } catch (e: Throwable) {
                cont.resumeWithException(e)
            }
        }

    /**
     * 流式请求的空闲看门狗。
     *
     * 供应商（如 DeepSeek）在排队或长时间思考时会持续发送 SSE 注释行 / 空行做心跳保活，
     * 这些心跳会不断重置 OkHttp 的单次读超时，使服务端明明已经停滞、连接却永远不超时，
     * 界面就会一直停在「正在生成中」，只能手动点停止。
     * 这里单独以「最后一次收到有效增量」为基准做兜底超时，任意心跳都不能续命。
     */
    private class StreamIdleGuard(private val timeoutMs: Long) {
        private var lastActivity = System.nanoTime()

        /** 收到有效增量（正文 / 思考 / 工具参数 / 结束标志 / usage）时调用 */
        fun touch() {
            lastActivity = System.nanoTime()
        }

        fun expired(): Boolean =
            (System.nanoTime() - lastActivity) / 1_000_000 > timeoutMs
    }

    /**
     * 实际发送的系统提示：开启「思考过程强制使用英文」时在末尾追加语言要求。
     * 只约束模型内部的思考 / 推理语言，正文输出仍按原提示词（中文）生成。
     */
    private fun systemPromptOf(endpoint: ModelEndpoint): String {
        if (!endpoint.forceEnglishThinking) return endpoint.systemPrompt
        return if (endpoint.systemPrompt.isBlank()) ENGLISH_THINKING_HINT
        else endpoint.systemPrompt.trimEnd() + "\n\n" + ENGLISH_THINKING_HINT
    }

    private fun buildMessages(endpoint: ModelEndpoint, turns: List<ChatTurn>): List<OutboundMessageDto> =
        mergeAdjacentSystemTurns(buildList {
            val system = systemPromptOf(endpoint)
            if (system.isNotBlank()) add(OutboundMessageDto.text("system", system))
            turns.forEach {
                add(OutboundMessageDto.of(it.role.name.lowercase(), it.content, it.images))
            }
        })

    /**
     * chat/completions 的相邻 system 消息合并为一条。
     *
     * 目的：MiniMax 等供应商的被动缓存顺序是「System Prompt → 工具列表 → 用户消息」，
     * 把模型预设提示 + 文风 / 自定义前缀 / 参考资料合并进同一条 system 消息，
     * 可避免它们被拆到 system 段之外；同时减少连续 system 消息触发的网关校验差异。
     * 只合并纯文本 system，保持原文顺序，用空行分隔，不改变任何指令内容。
     */
    private fun mergeAdjacentSystemTurns(messages: List<OutboundMessageDto>): List<OutboundMessageDto> {
        val merged = ArrayList<OutboundMessageDto>(messages.size)
        messages.forEach { msg ->
            val last = merged.lastOrNull()
            val lastText = last?.content as? JsonPrimitive
            val currentText = msg.content as? JsonPrimitive
            if (last != null && lastText != null && currentText != null &&
                last.role == "system" && msg.role == "system" &&
                lastText.isString && currentText.isString &&
                last.reasoningContent == null && last.toolCalls == null &&
                msg.reasoningContent == null && msg.toolCalls == null
            ) {
                merged[merged.lastIndex] = last.copy(
                    content = JsonPrimitive(lastText.content + "\n\n" + currentText.content)
                )
            } else {
                merged += msg
            }
        }
        return merged
    }

    /** responses 的 input 同样合并相邻 system 消息（纯文本，顺序不变） */
    private fun mergeAdjacentSystemInputs(messages: List<ChatMessageDto>): List<ChatMessageDto> {
        val merged = ArrayList<ChatMessageDto>(messages.size)
        messages.forEach { msg ->
            val last = merged.lastOrNull()
            if (last != null &&
                last.role == "system" && msg.role == "system" &&
                last.reasoningContent == null && last.toolCalls == null &&
                msg.reasoningContent == null && msg.toolCalls == null
            ) {
                merged[merged.lastIndex] = last.copy(
                    content = last.content.orEmpty() + "\n\n" + msg.content.orEmpty()
                )
            } else {
                merged += msg
            }
        }
        return merged
    }

    /**
     * 不支持多模态的接口（Responses / Anthropic）遇到图片时降级：
     * 去掉图片数据并在正文后补一行说明，避免静默丢内容让用户以为图片已生效。
     */
    private fun stripImages(turns: List<ChatTurn>): List<ChatTurn> =
        turns.map {
            if (it.images.isEmpty()) {
                it
            } else {
                it.copy(
                    content = it.content + "\n[图片已省略：当前接口不支持]",
                    images = emptyList()
                )
            }
        }

    /**
     * 按「标准化 → 查表映射 → 夹取」得到该模型在当前接口下真正要注入的思考参数。
     * 关闭思考或模型不支持时返回空（不发送任何思考参数，保持与旧版本一致的行为）。
     */
    private fun reasoningFields(endpoint: ModelEndpoint, apiType: ApiType): ReasoningFields {
        val plan = reasoningPlan(endpoint.modelName, endpoint.reasoningLevel)
        val on = endpoint.reasoningEnabled
        return when (plan.style) {
            // OpenAI 推理系：只有开启时才发 reasoning_effort（o 系无法真正关闭思考，故关闭时不发）
            ReasoningStyle.OPENAI_EFFORT -> when {
                !on -> ReasoningFields()
                apiType == ApiType.CHAT_COMPLETIONS ->
                    ReasoningFields(effort = ReasoningLevel.effortValue(plan.level))
                apiType == ApiType.RESPONSES ->
                    ReasoningFields(reasoning = ResponsesReasoningParam(ReasoningLevel.effortValue(plan.level)))
                else -> ReasoningFields()
            }
            // DeepSeek V4 系：reasoning_effort 一个参数同时控制开关与强度，关闭时发 none
            ReasoningStyle.DEEPSEEK -> if (apiType == ApiType.CHAT_COMPLETIONS) {
                ReasoningFields(
                    effort = if (on) ReasoningLevel.deepseekEffortValue(plan.level) else "none"
                )
            } else ReasoningFields()
            // Anthropic 扩展思考：仅 anthropic 接口生效；关闭时不发（Claude 默认不思考）
            ReasoningStyle.ANTHROPIC -> if (on && apiType == ApiType.ANTHROPIC_MESSAGES) {
                val budget = ReasoningLevel.budgetTokens(plan.level)
                ReasoningFields(
                    anthropicThinking = AnthropicThinking("enabled", budget),
                    requiredMaxTokens = budget + REASONING_MAX_TOKENS_GAP
                )
            } else ReasoningFields()
            // 通义千问：用 chat_template_kwargs 显式开关（关闭也要发 false，否则默认开启）
            ReasoningStyle.QWEN -> if (apiType == ApiType.CHAT_COMPLETIONS) {
                ReasoningFields(
                    kwargs = ChatTemplateKwargs(
                        enableThinking = on,
                        thinkingBudget = if (on) ReasoningLevel.budgetTokens(plan.level) else null
                    )
                )
            } else ReasoningFields()
            // 开关型 thinking：显式发 enabled / disabled
            ReasoningStyle.TOGGLE -> if (apiType == ApiType.CHAT_COMPLETIONS) {
                ReasoningFields(thinking = ThinkingParam(if (on) "enabled" else "disabled"))
            } else ReasoningFields()
            ReasoningStyle.UNSUPPORTED -> ReasoningFields()
        }
    }

    /** 工具 Schema 原文 → JsonObject；非法时退回一个空的 object schema，避免整个请求失败 */
    private fun schemaOf(spec: AiToolSpec): JsonObject =
        runCatching { json.parseToJsonElement(spec.parametersJson) as? JsonObject }.getOrNull()
            ?: buildJsonObject { put("type", "object"); put("properties", buildJsonObject { }) }

    private fun completionsTools(tools: List<AiToolSpec>, webSearch: Boolean = false): List<JsonElement>? {
        val list = buildList {
            tools.forEach {
                add(
                    json.encodeToJsonElement(
                        ChatCompletionTool.serializer(),
                        ChatCompletionTool(function = ChatFunctionDef(it.name, it.description, schemaOf(it)))
                    )
                )
            }
            // 模型内置联网搜索：与函数工具同属 tools 数组，模型拒绝时随 400 重试一并去掉
            if (webSearch) add(buildJsonObject { put("type", "web_search") })
        }
        return list.takeIf { it.isNotEmpty() }
    }

    private fun responsesTools(tools: List<AiToolSpec>): List<ResponsesTool>? =
        tools.takeIf { it.isNotEmpty() }?.map { ResponsesTool(name = it.name, description = it.description, parameters = schemaOf(it)) }

    private fun anthropicTools(tools: List<AiToolSpec>): List<AnthropicTool>? =
        tools.takeIf { it.isNotEmpty() }?.map { AnthropicTool(name = it.name, description = it.description, inputSchema = schemaOf(it)) }

    /** 完整响应里的工具调用（chat/completions） */
    private fun toolCallsOf(message: ChatCompletionResponse.Message?): List<AiToolCall> =
        message?.toolCalls.orEmpty().mapNotNull { call ->
            val name = call.function?.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            AiToolCall(
                id = call.id.orEmpty(),
                name = name,
                arguments = call.function?.arguments?.takeIf { it.isNotBlank() } ?: "{}"
            )
        }

    /** 完整响应里的工具调用（responses） */
    private fun toolCallsOf(parsed: ResponsesResponse): List<AiToolCall> =
        parsed.output.filter { it.type == "function_call" }.mapNotNull { item ->
            val name = item.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            AiToolCall(
                id = item.callId.orEmpty().ifBlank { item.id.orEmpty() },
                name = name,
                arguments = item.arguments?.takeIf { it.isNotBlank() } ?: "{}"
            )
        }

    /**
     * 部分供应商（含部分 DeepSeek 兼容实现）会把工具调用写进正文而不是 `tool_calls`。
     * 这里在正文里还原，并把泄漏片段从正文剔除；顺带标记「检测到语法但没能还原」供上层提示。
     */
    private fun recoverLeakedToolCalls(
        content: String?,
        calls: List<AiToolCall>,
        tools: List<AiToolSpec>
    ): Triple<String, List<AiToolCall>, Boolean> {
        val text = content.orEmpty()
        if (tools.isEmpty() || calls.isNotEmpty() || text.isBlank()) return Triple(text, calls, false)
        val leak = extractLeakedToolCalls(text, tools.map { it.name }.toSet())
        return Triple(leak.cleanedContent, leak.calls, leak.syntaxDetected)
    }

    private fun explicitStopKind(reason: String?): ResponseStopKind? = when (reason?.trim()?.lowercase()) {
        "content_filter", "safety" -> ResponseStopKind.CONTENT_FILTER
        "refusal" -> ResponseStopKind.REFUSAL
        else -> null
    }

    private fun refuses(part: ResponsesResponse.ContentPart): Boolean =
        part.type == "refusal" || !part.refusal.isNullOrBlank()

    private fun refuses(item: ResponsesResponse.OutputItem): Boolean =
        item.type == "refusal" || item.content.any(::refuses)

    private fun responsesStopKind(response: ResponsesResponse): ResponseStopKind? {
        explicitStopKind(response.incompleteDetails?.reason)?.let { return it }
        if (response.output.any(::refuses)) return ResponseStopKind.REFUSAL
        return if (response.status in setOf("incomplete", "failed", "cancelled") &&
            !(response.status == "incomplete" && response.incompleteDetails?.reason == "max_output_tokens"))
            ResponseStopKind.INCOMPLETE else null
    }

    private fun stoppedResponse(kind: ResponseStopKind, content: String = "", reasoning: String = ""): AiResult =
        if (kind == ResponseStopKind.INCOMPLETE) AiResult.failPartial(
            AiError.ResponseStopped(kind), partialContent = content, reasoning = reasoning
        ) else AiResult.fail(AiError.ResponseStopped(kind))

    private suspend fun chatCompletions(
        template: Request,
        endpoint: ModelEndpoint,
        turns: List<ChatTurn>,
        tools: List<AiToolSpec>,
        webSearch: Boolean,
        waitWithoutTimeout: Boolean,
        stream: Boolean,
        onDelta: ((String, String) -> Unit)?
    ): AiResult {
        val rf = reasoningFields(endpoint, ApiType.CHAT_COMPLETIONS)
        val payload = ChatCompletionRequest(
            model = endpoint.modelName,
            messages = buildMessages(endpoint, turns),
            temperature = endpoint.temperature,
            maxTokens = endpoint.maxTokens.takeIf { it > 0 },
            stream = stream,
            streamOptions = if (stream) StreamOptions(true) else null,
            reasoningEffort = rf.effort,
            thinking = rf.thinking,
            chatTemplateKwargs = rf.kwargs,
            tools = completionsTools(tools, webSearch)
        )
        val bodyText = json.encodeToString(ChatCompletionRequest.serializer(), payload)
        val startedNs = System.nanoTime()
        val context = currentCoroutineContext()
        return executeWithBody(template.withJsonBody(bodyText), waitWithoutTimeout) { resp ->
            if (!resp.isSuccessful) {
                return@executeWithBody AiResult.fail(errorForStatus(resp.code, resp.body?.string().orEmpty().take(300)))
            }
            val source = resp.body?.source() ?: return@executeWithBody invalidChatReply("接口没有返回响应内容")
            val result = readChatReply(source, context, turns, tools, waitWithoutTimeout, onDelta.takeIf { stream }, template.tag(SingleSend::class.java) != null)
            logCacheDiagnostics(
                endpoint, streaming = stream, result = result, resp = resp, turns = turns,
                fullRequestBody = bodyText, toolsText = toolsText(payload.tools),
                toolCount = payload.tools?.size ?: 0, latencyMs = elapsedMs(startedNs)
            )
            result
        }
    }

    /** 只返回固定诊断，避免把解析异常中附带的原始响应展示给用户。 */
    private fun invalidChatReply(hint: String, partial: String = "", reasoning: String = ""): AiResult =
        AiResult.failPartial(AiError.Parse(SerializationException(hint), hint), partial, reasoning)

    /** 增量原样拼接。反代补发整条 message 时，只发出尚未显示的后缀。 */
    private fun StringBuilder.appendReply(delta: String?, message: String?, text: String? = null): String {
        if (message.isNullOrEmpty()) {
            val addition = delta?.takeIf { it.isNotEmpty() } ?: text.orEmpty()
            append(addition)
            return addition
        }
        val start = length
        if (!delta.isNullOrEmpty()) append(delta)
        if (message.startsWith(this)) append(message, length, message.length)
        return substring(start)
    }

    /**
     * 有些反代忽略 stream 或标错 Content-Type。按实际收到的第一条数据识别格式，
     * 普通 JSON 只解析一次，SSE 读到 [DONE] 即结束，不等待连接关闭，也不为切换格式重发。
     */
    private fun readChatReply(
        source: BufferedSource,
        context: CoroutineContext,
        turns: List<ChatTurn>,
        tools: List<AiToolSpec>,
        waitWithoutTimeout: Boolean,
        onDelta: ((String, String) -> Unit)?,
        strictEnd: Boolean
    ): AiResult {
        val content = StringBuilder()
        val reasoning = StringBuilder()
        val toolAcc = ToolCallAccumulator()
        var messageCalls = emptyList<AiToolCall>()
        val usageAcc = StreamUsageAccumulator()
        val idleGuard = if (waitWithoutTimeout) null else StreamIdleGuard(STREAM_IDLE_TIMEOUT_MS)
        var sawEvent = false
        var explicitStop = false
        var terminated = false
        var truncated = false
        while (true) {
            context.ensureActive()
            if (idleGuard?.expired() == true) return AiResult.failPartial(
                AiError.Unknown(IllegalStateException(STREAM_IDLE_HINT)),
                partialContent = content.toString(), reasoning = reasoning.toString(), truncated = true
            )
            val data: String
            try {
                val line = source.readUtf8Line()?.trimStart()?.removePrefix("\uFEFF")?.trimStart() ?: break
                when {
                    line.isEmpty() || line.startsWith(':') || line.startsWith("event:") ||
                        line.startsWith("id:") || line.startsWith("retry:") -> continue
                    line.startsWith("data:") -> {
                        data = line.substring(5).trim()
                        if (data.isEmpty() || data == "ping" || data == "[PING]") continue
                        if (data == "[DONE]") {
                            terminated = true
                            break
                        }
                        sawEvent = true
                    }
                    !sawEvent && line.startsWith('{') -> data = line + "\n" + source.readUtf8()
                    line.startsWith('<') -> return invalidChatReply("接口返回了网页，请检查反代的 API 地址",
                        content.toString(), reasoning.toString())
                    else -> return invalidChatReply("响应格式异常，请检查反代是否支持 Chat Completions",
                        content.toString(), reasoning.toString())
                }
            } catch (error: IOException) {
                context.ensureActive()
                return AiResult.failPartial(
                    AiError.fromThrowable(error), partialContent = content.toString(),
                    reasoning = reasoning.toString(), truncated = sawEvent
                )
            }
            val chunk = try {
                json.decodeFromString<ChatCompletionResponse>(data)
            } catch (_: SerializationException) {
                val hint = if (sawEvent) "无法解析会话流中的数据，请检查反代返回的 SSE 格式"
                    else "会话响应格式异常，请检查反代返回的 Chat Completions JSON"
                return invalidChatReply(hint, content.toString(), reasoning.toString())
            }
            chunk.error?.let {
                return AiResult.fail(it.message ?: "会话接口返回错误").copy(
                    partialContent = content.toString(), reasoning = reasoning.toString()
                )
            }
            usageAcc.onChatChunk(chunk)
            val choice = chunk.choices.firstOrNull()
            val stopped = explicitStopKind(choice?.finishReason) ?: ResponseStopKind.REFUSAL.takeIf {
                choice?.message?.refused == true || choice?.delta?.refused == true
            }
            if (stopped != null) return stoppedResponse(stopped)
            if (choice?.finishReason == "stop") explicitStop = true
            if (!choice?.finishReason.isNullOrBlank()) terminated = true
            if (choice?.finishReason == "length" || (strictEnd && !choice?.finishReason.isNullOrBlank() && choice?.finishReason != "stop")) truncated = true
            val delta = choice?.delta
            val message = choice?.message
            val dc = content.appendReply(delta?.content, message?.content, choice?.text)
            val dr = reasoning.appendReply(delta?.reasoningContent, message?.reasoningContent)
            if (dc.isNotEmpty()) onDelta?.invoke(dc, "")
            if (dr.isNotEmpty()) onDelta?.invoke("", dr)
            delta?.toolCalls?.forEach { call ->
                toolAcc.chatDelta(call.index, call.id, call.function?.name, call.function?.arguments)
            }
            val calls = if (message == null) emptyList() else toolCallsOf(message)
            if (calls.isNotEmpty()) messageCalls = calls
            if (!sawEvent) {
                terminated = true
                break
            }
            if (dc.isNotEmpty() || dr.isNotEmpty() || !delta?.toolCalls.isNullOrEmpty() ||
                calls.isNotEmpty() || chunk.usage != null || choice?.finishReason != null) idleGuard?.touch()
        }
        if (!terminated) {
            if (!sawEvent) return invalidChatReply("会话接口没有返回数据，请检查反代的调用记录")
            return AiResult.failPartial(
                AiError.Network(IOException("响应中断：连接在完整结束前被关闭")),
                partialContent = content.toString(), reasoning = reasoning.toString(), truncated = true
            )
        }
        val (finalText, finalCalls, leaked) = recoverLeakedToolCalls(
            content.toString(), messageCalls.ifEmpty { toolAcc.build() }, tools
        )
        if (finalText.isBlank() && finalCalls.isEmpty()) {
            if (truncated) return AiResult.failPartial(
                AiError.OutputLimit(), reasoning = reasoning.toString(), truncated = true
            )
            val hint = if (reasoning.isNotBlank()) "模型只返回了思考内容，没有回复正文"
                else "会话响应中没有正文，请检查模型和接口类型"
            return invalidChatReply(hint, reasoning = reasoning.toString())
        }
        val usage = CacheUsageParser.fromChatCompletion(usageAcc.chatUsage)
        return AiResult.ok(
            finalText, reasoning.toString(),
            usage.promptTokens ?: estimateTokens(turns.joinToString("") { it.content }),
            usage.completionTokens ?: estimateTokens(finalText + reasoning),
            usage, finalCalls,
            leakedToolSyntax = leaked, truncated = truncated || (strictEnd && !explicitStop)
        )
    }

    private suspend fun responses(
        template: Request,
        endpoint: ModelEndpoint,
        turns: List<ChatTurn>,
        tools: List<AiToolSpec>,
        waitWithoutTimeout: Boolean
    ): AiResult {
        val payload = ResponsesRequest(
            model = endpoint.modelName,
            input = mergeAdjacentSystemInputs(turns.map { ChatMessageDto(it.role.name.lowercase(), it.content) }),
            temperature = endpoint.temperature,
            maxOutputTokens = endpoint.maxTokens.takeIf { it > 0 },
            instructions = systemPromptOf(endpoint).ifBlank { null },
            promptCacheKey = cacheKey(endpoint),
            reasoning = reasoningFields(endpoint, ApiType.RESPONSES).reasoning,
            tools = responsesTools(tools)
        )
        val bodyText = json.encodeToString(ResponsesRequest.serializer(), payload)
        val request = template.withJsonBody(bodyText)
        val startedNs = System.nanoTime()
        executeText(request, waitWithoutTimeout).let { (resp, text) ->
            if (!resp.isSuccessful) return AiResult.fail(errorForStatus(resp.code, text.take(300)))
            val parsed = json.decodeFromString<ResponsesResponse>(text)
            parsed.error?.message?.let { return AiResult.fail(it) }
            val reasoning = extractResponsesReasoning(parsed)
            val (content, calls, leaked) = recoverLeakedToolCalls(
                extractResponsesText(parsed),
                toolCallsOf(parsed),
                tools
            )
            val stopped = responsesStopKind(parsed)
            if (stopped != null) return stoppedResponse(stopped, content, reasoning)
            val outputLimited = (parsed.status == "incomplete" && parsed.incompleteDetails?.reason == "max_output_tokens") ||
                (template.tag(SingleSend::class.java) != null && parsed.status != "completed")
            val usage = CacheUsageParser.fromResponses(parsed.usage)
            val result = if (content.isBlank() && calls.isEmpty()) {
                if (outputLimited) AiResult.failPartial(
                    AiError.OutputLimit(),
                    reasoning = reasoning,
                    truncated = true
                ) else AiResult.fail("模型返回为空")
            } else AiResult.ok(
                content,
                reasoning,
                usage.promptTokens ?: estimateTokens(turns.joinToString("") { it.content }),
                usage.completionTokens ?: estimateTokens(content + reasoning),
                usage,
                calls,
                leakedToolSyntax = leaked,
                truncated = outputLimited
            )
            logCacheDiagnostics(
                endpoint, streaming = false, result = result, resp = resp, turns = turns,
                fullRequestBody = bodyText, toolsText = toolsText(payload.tools),
                toolCount = payload.tools?.size ?: 0, latencyMs = elapsedMs(startedNs)
            )
            return result
        }
    }

    /** 流式 responses：监听 output_text / reasoning 增量事件 */
    private suspend fun streamResponses(
        template: Request,
        endpoint: ModelEndpoint,
        turns: List<ChatTurn>,
        tools: List<AiToolSpec>,
        onDelta: (String, String) -> Unit
    ): AiResult {
        val payload = ResponsesRequest(
            model = endpoint.modelName,
            input = mergeAdjacentSystemInputs(turns.map { ChatMessageDto(it.role.name.lowercase(), it.content) }),
            temperature = endpoint.temperature,
            maxOutputTokens = endpoint.maxTokens.takeIf { it > 0 },
            instructions = systemPromptOf(endpoint).ifBlank { null },
            stream = true,
            promptCacheKey = cacheKey(endpoint),
            reasoning = reasoningFields(endpoint, ApiType.RESPONSES).reasoning,
            tools = responsesTools(tools)
        )
        val bodyText = json.encodeToString(ResponsesRequest.serializer(), payload)
        val request = template.withJsonBody(bodyText)
        val startedNs = System.nanoTime()
        execute(request).use { resp ->
            if (!resp.isSuccessful) {
                return AiResult.fail(errorForStatus(resp.code, resp.body?.string().orEmpty().take(300)))
            }
            val source = resp.body?.source() ?: return AiResult.fail("模型返回为空")
            val content = StringBuilder()
            val reasoning = StringBuilder()
            val toolAcc = ToolCallAccumulator()
            val usageAcc = StreamUsageAccumulator()
            var truncated = false
            var errorMessage: String? = null
            // 结束标志：response.completed（或 [DONE]）。未收到就 EOF，视为中途断流
            var terminated = false
            var streamEnded = false
            val idleGuard = StreamIdleGuard(STREAM_IDLE_TIMEOUT_MS)
            while (true) {
                currentCoroutineContext().ensureActive()
                if (idleGuard.expired()) return AiResult.failPartial(
                    AiError.Unknown(IllegalStateException(STREAM_IDLE_HINT)),
                    partialContent = content.toString(),
                    reasoning = reasoning.toString(),
                    truncated = true
                )
                val line = try {
                    readLineOrNull(source)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    return AiResult.failPartial(
                        AiError.fromThrowable(error),
                        partialContent = content.toString(),
                        reasoning = reasoning.toString(),
                        truncated = true
                    )
                }
                if (line == null) {
                    streamEnded = true
                    break
                }
                if (line.isBlank() || !line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                if (data == "[DONE]") {
                    terminated = true
                    break
                }
                val event = runCatching {
                    json.decodeFromString(ResponsesStreamEvent.serializer(), data)
                }.getOrNull() ?: continue
                idleGuard.touch()
                event.error?.message?.let { errorMessage = it }
                usageAcc.onResponsesEvent(event)
                val responseStop = event.response?.let(::responsesStopKind)
                val stopped = responseStop?.takeUnless { it == ResponseStopKind.INCOMPLETE }
                    ?: ResponseStopKind.REFUSAL.takeIf {
                        event.type == "response.refusal.delta" || event.type == "response.refusal.done" ||
                            event.part?.let(::refuses) == true || event.item?.let(::refuses) == true
                    }
                    ?: responseStop
                    ?: ResponseStopKind.INCOMPLETE.takeIf {
                        event.type in setOf("response.incomplete", "response.failed", "response.cancelled") &&
                            !(event.response?.status == "incomplete" && event.response.incompleteDetails?.reason == "max_output_tokens")
                    }
                if (stopped != null) return stoppedResponse(stopped, content.toString(), reasoning.toString())
                if (event.response?.status == "incomplete" && event.response.incompleteDetails?.reason == "max_output_tokens") {
                    truncated = true
                    terminated = true
                }
                when {
                    event.type == "response.output_text.delta" && !event.delta.isNullOrEmpty() -> {
                        content.append(event.delta)
                        onDelta(event.delta, "")
                    }
                    event.type.contains("reasoning") && event.type.endsWith(".delta") && !event.delta.isNullOrEmpty() -> {
                        reasoning.append(event.delta)
                        onDelta("", event.delta)
                    }
                    event.type == "response.output_item.added" && event.item?.type == "function_call" -> {
                        toolAcc.responsesAdded(event.item.id, event.item.callId, event.item.name, event.item.arguments)
                    }
                    event.type == "response.function_call_arguments.delta" -> {
                        toolAcc.responsesDelta(event.itemId ?: event.item?.id, event.delta)
                    }
                    event.type == "response.completed" -> {
                        terminated = true
                    }
                }
            }
            // 错误帧保持失败与原有续写策略，同时保留该次请求已收到的正文和思考。
            errorMessage?.let {
                return AiResult.fail(it).copy(
                    partialContent = content.toString(),
                    reasoning = reasoning.toString()
                )
            }
            // 中途断流：连接关闭但没收到 response.completed → 保留部分正文，抗截断模式可继续请求
            if (streamEnded && !terminated) {
                return AiResult.failPartial(
                    AiError.Network(IOException("响应中断：连接在完整结束前被关闭")),
                    partialContent = content.toString(),
                    reasoning = reasoning.toString(),
                    truncated = true
                )
            }
            val text = content.toString()
            val (finalText, finalCalls, leaked) = recoverLeakedToolCalls(text, toolAcc.build(), tools)
            if (finalText.isBlank() && finalCalls.isEmpty()) {
                return if (truncated) AiResult.failPartial(
                    AiError.OutputLimit(), reasoning = reasoning.toString(), truncated = true
                ) else AiResult.fail("模型返回为空")
            }
            val usage = CacheUsageParser.fromResponses(usageAcc.responsesUsage)
            val result = AiResult.ok(
                finalText,
                reasoning.toString(),
                usage.promptTokens ?: estimateTokens(turns.joinToString("") { it.content }),
                usage.completionTokens ?: estimateTokens(finalText + reasoning),
                usage,
                finalCalls,
                leakedToolSyntax = leaked,
                truncated = truncated
            )
            logCacheDiagnostics(
                endpoint, streaming = true, result = result, resp = resp, turns = turns,
                fullRequestBody = bodyText, toolsText = toolsText(payload.tools),
                toolCount = payload.tools?.size ?: 0, latencyMs = elapsedMs(startedNs)
            )
            return result
        }
    }

    private fun extractResponsesText(parsed: ResponsesResponse): String? =
        parsed.outputText
            ?: parsed.output.flatMap { it.content }
                .mapNotNull { it.text }
                .joinToString("")
                .ifBlank { null }

    private fun extractResponsesReasoning(parsed: ResponsesResponse): String =
        parsed.output
            .filter { it.type == "reasoning" }
            .flatMap { it.content }
            .mapNotNull { it.text }
            .joinToString("")

    /** GPT/Responses 的缓存路由键：同一模型固定同一个名字，请求尽量回到存有前缀缓存的那台机器 */
    private fun cacheKey(endpoint: ModelEndpoint): String = "lianwenqi-${endpoint.modelName}"

    // ---------- Anthropic Messages（Claude 原生协议，用 cache_control 显式标注缓存断点） ----------

    /**
     * 把统一的 turns 拆成 Anthropic 的 system + messages，并打上两个缓存断点：
     *  - 缓存点1：稳定前缀的断点（[ChatTurn.cacheBreakpoint] 标记的第一块），
     *    没有标记时回落到 system 的最后一块；
     *  - 缓存点2：messages 中「历史对话的最后一条」（最后一条是本次新消息，不参与缓存）。
     * 这样前缀逐字节稳定、只有尾部增长，缓存命中率最高；DEFAULT 的「临时消息」天然落在末尾。
     */
    private fun buildAnthropicRequest(
        endpoint: ModelEndpoint,
        turns: List<ChatTurn>,
        stream: Boolean,
        tools: List<AiToolSpec> = emptyList()
    ): AnthropicRequest {
        val prompt = systemPromptOf(endpoint)
        val systemTurns = turns.filter { it.role == ChatRole.SYSTEM }
        val system = buildList {
            if (prompt.isNotBlank()) {
                add(AnthropicBlock(type = "text", text = prompt))
            }
            systemTurns.forEach {
                add(AnthropicBlock(type = "text", text = it.content))
            }
        }.toMutableList()
        if (system.isNotEmpty()) {
            // 取「第一处」显式断点：稳定前缀（文风/前缀/参考资料）优先；
            // 没有稳定前缀时退回到写作指令本身，避免断点落在章节标题、字数范围等动态块上。
            val offset = if (prompt.isNotBlank()) 1 else 0
            val marked = systemTurns.indexOfFirst { it.cacheBreakpoint }
            val index = if (marked >= 0) offset + marked else system.lastIndex
            system[index] = system[index].copy(cacheControl = AnthropicCacheControl())
        }

        // messages：去掉 SYSTEM 轮 → 去掉空内容 → 合并相邻同角色（Anthropic 要求 user/assistant 交替）
        // → 截掉开头的 assistant（Anthropic 要求首条为 user）
        val msgs = mutableListOf<AnthropicMessage>()
        turns.filter { it.role != ChatRole.SYSTEM && it.content.isNotBlank() }.forEach { turn ->
            val role = turn.role.name.lowercase()
            val last = msgs.lastOrNull()
            if (last != null && last.role == role) {
                val text = last.content.joinToString("\n\n") { it.text.orEmpty() } +
                    "\n\n" + turn.content
                msgs[msgs.lastIndex] = last.copy(
                    content = listOf(AnthropicBlock(type = "text", text = text))
                )
            } else {
                msgs += AnthropicMessage(role, listOf(AnthropicBlock(type = "text", text = turn.content)))
            }
        }
        while (msgs.isNotEmpty() && msgs.first().role != "user") msgs.removeAt(0)
        if (msgs.size >= 2) {
            val i = msgs.size - 2
            val blocks = msgs[i].content.toMutableList()
            if (blocks.isNotEmpty()) {
                blocks[blocks.lastIndex] = blocks.last().copy(cacheControl = AnthropicCacheControl())
            }
            msgs[i] = msgs[i].copy(content = blocks)
        }

        val rf = reasoningFields(endpoint, ApiType.ANTHROPIC_MESSAGES)
        val thinking = rf.anthropicThinking
        val baseMax = endpoint.maxTokens.takeIf { it > 0 } ?: ANTHROPIC_DEFAULT_MAX_TOKENS
        return AnthropicRequest(
            model = endpoint.modelName,
            // Anthropic 的 max_tokens 必填；开启思考时需大于思考预算，否则会被服务端拒绝
            maxTokens = if (thinking != null) maxOf(baseMax, rf.requiredMaxTokens) else baseMax,
            system = system.ifEmpty { null },
            messages = msgs,
            // Anthropic 的 temperature 取值范围是 0~1；开启思考时不允许改温度（省略即用默认 1）
            temperature = if (thinking != null) null else endpoint.temperature.coerceIn(0f, 1f),
            stream = stream,
            thinking = thinking,
            tools = anthropicTools(tools)
        )
    }

    private suspend fun anthropicMessages(
        template: Request,
        endpoint: ModelEndpoint,
        turns: List<ChatTurn>,
        tools: List<AiToolSpec>,
        waitWithoutTimeout: Boolean
    ): AiResult {
        val payload = buildAnthropicRequest(endpoint, turns, stream = false, tools = tools)
        val bodyText = json.encodeToString(AnthropicRequest.serializer(), payload)
        val startedNs = System.nanoTime()
        executeText(template.withJsonBody(bodyText), waitWithoutTimeout).let { (resp, text) ->
            if (!resp.isSuccessful) return AiResult.fail(errorForStatus(resp.code, text.take(300)))
            val parsed = json.decodeFromString<AnthropicResponse>(text)
            parsed.error?.message?.let { return AiResult.fail(it) }
            explicitStopKind(parsed.stopReason)?.let { return stoppedResponse(it) }
            if (parsed.content.any { it.type == "refusal" }) return stoppedResponse(ResponseStopKind.REFUSAL)
            val reasoning = parsed.content.filter { it.type == "thinking" }.mapNotNull { it.thinking }.joinToString("")
            val calls = parsed.content.filter { it.type == "tool_use" }.mapNotNull { block ->
                val name = block.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                AiToolCall(
                    id = block.id.orEmpty(),
                    name = name,
                    arguments = block.input?.toString()?.takeIf { it.isNotBlank() } ?: "{}"
                )
            }
            val rawContent = parsed.content.filter { it.type == "text" }.mapNotNull { it.text }.joinToString("")
            val (content, finalCalls, leaked) = recoverLeakedToolCalls(rawContent, calls, tools)
            if (content.isBlank() && finalCalls.isEmpty()) {
                return if (parsed.stopReason == "max_tokens") AiResult.failPartial(
                    AiError.OutputLimit(),
                    reasoning = reasoning,
                    truncated = true
                ) else AiResult.fail("模型返回为空")
            }
            val usage = CacheUsageParser.fromAnthropic(parsed.usage)
            val result = AiResult.ok(
                content,
                reasoning,
                usage.promptTokens ?: estimateTokens(turns.joinToString("") { it.content }),
                usage.completionTokens ?: estimateTokens(content + reasoning),
                usage,
                finalCalls,
                leakedToolSyntax = leaked,
                truncated = parsed.stopReason == "max_tokens" ||
                    (template.tag(SingleSend::class.java) != null && parsed.stopReason !in listOf("end_turn", "stop_sequence"))
            )
            logCacheDiagnostics(
                endpoint, streaming = false, result = result, resp = resp, turns = turns,
                fullRequestBody = bodyText, toolsText = toolsText(payload.tools),
                toolCount = payload.tools?.size ?: 0, latencyMs = elapsedMs(startedNs)
            )
            return result
        }
    }

    private suspend fun streamAnthropic(
        template: Request,
        endpoint: ModelEndpoint,
        turns: List<ChatTurn>,
        tools: List<AiToolSpec>,
        onDelta: (String, String) -> Unit
    ): AiResult {
        val payload = buildAnthropicRequest(endpoint, turns, stream = true, tools = tools)
        val bodyText = json.encodeToString(AnthropicRequest.serializer(), payload)
        val startedNs = System.nanoTime()
        execute(template.withJsonBody(bodyText)).use { resp ->
            if (!resp.isSuccessful) {
                return AiResult.fail(errorForStatus(resp.code, resp.body?.string().orEmpty().take(300)))
            }
            val source = resp.body?.source() ?: return AiResult.fail("模型返回为空")
            val content = StringBuilder()
            val reasoning = StringBuilder()
            val toolAcc = ToolCallAccumulator()
            val usageAcc = StreamUsageAccumulator()
            var truncated = false
            var errorMessage: String? = null
            // 结束标志：message_stop。未收到就 EOF，视为中途断流
            var terminated = false
            var streamEnded = false
            val idleGuard = StreamIdleGuard(STREAM_IDLE_TIMEOUT_MS)
            while (true) {
                currentCoroutineContext().ensureActive()
                if (idleGuard.expired()) return AiResult.failPartial(
                    AiError.Unknown(IllegalStateException(STREAM_IDLE_HINT)),
                    partialContent = content.toString(),
                    reasoning = reasoning.toString(),
                    truncated = true
                )
                val line = try {
                    readLineOrNull(source)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    return AiResult.failPartial(
                        AiError.fromThrowable(error),
                        partialContent = content.toString(),
                        reasoning = reasoning.toString(),
                        truncated = true
                    )
                }
                if (line == null) {
                    streamEnded = true
                    break
                }
                if (line.isBlank() || !line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                val event = runCatching {
                    json.decodeFromString(AnthropicStreamEvent.serializer(), data)
                }.getOrNull() ?: continue
                idleGuard.touch()
                event.error?.message?.let { errorMessage = it }
                usageAcc.onAnthropicEvent(event)
                val stopped = explicitStopKind(event.delta?.stopReason)
                    ?: explicitStopKind(event.message?.stopReason)
                    ?: ResponseStopKind.REFUSAL.takeIf { event.contentBlock?.type == "refusal" }
                if (stopped != null) return stoppedResponse(stopped)
                when (event.type) {
                    "message_delta" -> {
                        if (event.delta?.stopReason == "max_tokens") truncated = true
                    }
                    "message_stop" -> terminated = true
                    "content_block_start" -> {
                        val block = event.contentBlock
                        if (block?.type == "tool_use") {
                            toolAcc.anthropicStart(event.index, block.id, block.name)
                        }
                    }
                    "content_block_delta" -> {
                        val t = event.delta?.text
                        val k = event.delta?.thinking
                        if (!t.isNullOrEmpty()) {
                            content.append(t)
                            onDelta(t, "")
                        }
                        if (!k.isNullOrEmpty()) {
                            reasoning.append(k)
                            onDelta("", k)
                        }
                        // 工具参数分片：只进累积器，不作为正文展示
                        if (event.delta?.type == "input_json_delta" || !event.delta?.partialJson.isNullOrEmpty()) {
                            toolAcc.anthropicDelta(event.index, event.delta?.partialJson)
                        }
                    }
                }
            }
            // 错误帧保持失败与原有续写策略，同时保留该次请求已收到的正文和思考。
            errorMessage?.let {
                return AiResult.fail(it).copy(
                    partialContent = content.toString(),
                    reasoning = reasoning.toString()
                )
            }
            // 中途断流：连接关闭但没收到 message_stop → 保留部分正文，抗截断模式可继续请求
            if (streamEnded && !terminated) {
                return AiResult.failPartial(
                    AiError.Network(IOException("响应中断：连接在完整结束前被关闭")),
                    partialContent = content.toString(),
                    reasoning = reasoning.toString(),
                    truncated = true
                )
            }
            val text = content.toString()
            val (finalText, finalCalls, leaked) = recoverLeakedToolCalls(text, toolAcc.build(), tools)
            if (finalText.isBlank() && finalCalls.isEmpty()) {
                return if (truncated) AiResult.failPartial(
                    AiError.OutputLimit(),
                    reasoning = reasoning.toString(),
                    truncated = true
                ) else AiResult.fail("模型返回为空")
            }
            val usage = CacheUsageParser.fromAnthropic(usageAcc.anthropicUsage)
            val result = AiResult.ok(
                finalText,
                reasoning.toString(),
                usage.promptTokens ?: estimateTokens(turns.joinToString("") { it.content }),
                usage.completionTokens?.takeIf { it > 0 } ?: estimateTokens(finalText + reasoning),
                usage,
                finalCalls,
                leakedToolSyntax = leaked,
                truncated = truncated
            )
            logCacheDiagnostics(
                endpoint, streaming = true, result = result, resp = resp, turns = turns,
                fullRequestBody = bodyText, toolsText = toolsText(payload.tools),
                toolCount = payload.tools?.size ?: 0, latencyMs = elapsedMs(startedNs)
            )
            return result
        }
    }

    /** 服务端未返回 usage 时，按字符粗略估算 token（中日韩字符约 1 字 1 token，其余约 4 字符 1 token） */
    private fun estimateTokens(text: String): Int {
        if (text.isBlank()) return 0
        var cjk = 0
        var other = 0
        text.forEach { if (it.code > 0x2E80) cjk++ else other++ }
        return (cjk + other / 4).coerceAtLeast(1)
    }

    /**
     * 缓存统计与 Prompt 前缀诊断日志：只记录计数、摘要、角色统计与字段路径，
     * 绝不记录系统提示词、用户消息、小说正文、API Key 或完整请求体。
     *
     * 日志级别为 Debug；可通过 `adb shell setprop log.tag.AiCache DEBUG` 单独打开。
     */
    private fun logCacheDiagnostics(
        endpoint: ModelEndpoint,
        streaming: Boolean,
        result: AiResult,
        resp: Response,
        turns: List<ChatTurn>,
        fullRequestBody: String,
        toolsText: String,
        toolCount: Int,
        latencyMs: Long
    ) {
        if (!result.success) return
        val cache = result.cacheUsage
        val fingerprint = PromptDiagnostics.fingerprint(
            systemPrompt = systemPromptOf(endpoint),
            turns = turns,
            toolsText = toolsText,
            toolCount = toolCount,
            fullRequestBody = fullRequestBody
        )
        val diff = PromptDiagnostics.remember(
            PromptDiagnostics.endpointKey(endpoint, streaming),
            fingerprint
        )
        // 命中率只使用供应商明确提供的分母；分母缺失时标记 incomplete，绝不补 0
        val denominator = cache.promptTokens
        val rate = CacheRateCalculator.of(denominator, cache.cachedTokens)
        val hitRate = when (rate.state) {
            CacheRateState.HIT, CacheRateState.ZERO -> "${rate.percent}%"
            CacheRateState.ANOMALY -> "anomaly"
            CacheRateState.INCOMPLETE -> "incomplete"
            CacheRateState.UNKNOWN -> "unknown"
            CacheRateState.NO_REQUEST -> "none"
        }
        val cacheMode = when (endpoint.apiType) {
            ApiType.ANTHROPIC_MESSAGES -> "anthropic-explicit"
            // Responses 的 prompt_cache_key 只做路由提示，不改变缓存匹配方式
            ApiType.RESPONSES -> "passive-prefix+prompt-cache-key"
            ApiType.CHAT_COMPLETIONS -> "passive-prefix"
        }
        val cacheState = when (rate.state) {
            CacheRateState.UNKNOWN -> "unknown"
            CacheRateState.INCOMPLETE -> "incomplete"
            CacheRateState.ANOMALY -> "anomaly"
            CacheRateState.ZERO -> "zero"
            CacheRateState.HIT -> "hit"
            CacheRateState.NO_REQUEST -> "none"
        }
        Log.d(
            CACHE_LOG_TAG,
            "provider=${endpoint.provider.name} apiType=${endpoint.apiType} model=${endpoint.modelName} " +
                "stream=$streaming cacheMode=$cacheMode " +
                "promptTokens=${result.promptTokens} reportedPromptTokens=${denominator ?: "null"} " +
                "cachedTokens=${cache.cachedTokens ?: "null"} " +
                "cacheHitRate=$hitRate cacheState=$cacheState usageReported=${cache.usageReported} " +
                "cacheField=${cache.cacheField ?: "null"} " +
                "cacheCreationTokens=${cache.cacheCreationTokens ?: "null"} " +
                "cacheConflicts=${cache.cacheConflicts.joinToString(";").ifBlank { "none" }} " +
                "systemChars=${fingerprint.systemChars} historyChars=${fingerprint.historyChars} " +
                "tailChars=${fingerprint.tailChars} roleSummary=${fingerprint.roleSummary} " +
                "toolCount=${fingerprint.toolCount} " +
                "systemHash=${fingerprint.systemHash} toolsHash=${fingerprint.toolsHash} " +
                "conversationPrefixHash=${fingerprint.conversationPrefixHash} " +
                "fullRequestHash=${fingerprint.fullRequestHash} " +
                "firstDifferent=${diff.firstDifferentSegment ?: "none"} " +
                "intervalMs=${diff.intervalMs ?: "null"} latencyMs=$latencyMs " +
                "requestId=${requestIdOf(resp) ?: "null"}"
        )
    }

    private fun requestIdOf(resp: Response): String? =
        resp.header("x-request-id")
            ?: resp.header("request-id")
            ?: resp.header("x-oneapi-request-id")

    /** 工具定义摘要输入：只用于计算 toolsHash，不写日志正文 */
    private fun toolsText(tools: List<*>?): String =
        tools?.joinToString("\u0000") { it.toString() }.orEmpty()

    private fun elapsedMs(startedNs: Long): Long = (System.nanoTime() - startedNs) / 1_000_000

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        /** 缓存统计诊断日志的 tag */
        private const val CACHE_LOG_TAG = "AiCache"

        private const val MAX_AUTO_CONTINUATIONS = 2
        /** 推理模型的思考过程吃满 max_tokens 时，正文会为空，给出可操作的提示 */
        private const val TRUNCATED_HINT = "回复被截断：模型思考过长占满了最大输出 token，请在「设置 → 模型」中调大「最大输出 token」后重试"

        /**
         * 流式请求的「无有效增量」兜底超时：只认正文 / 思考 / 工具参数 / 结束标志，心跳不算。
         * 与 OkHttp 的读超时（180s）对齐，但不受心跳保活影响，避免服务端停滞时永久「正在生成中」。
         */
        private const val STREAM_IDLE_TIMEOUT_MS = 180_000L

        private const val STREAM_IDLE_HINT = "模型长时间没有返回任何内容（超过 3 分钟），已中止本次请求，请稍后重试"

        private const val ANTHROPIC_VERSION = "2023-06-01"

        /** 用户选「不限输出」时，Anthropic 仍要求填 max_tokens，这里给一个足够大的默认值 */
        private const val ANTHROPIC_DEFAULT_MAX_TOKENS = 8192

        /** 开启思考时，Anthropic 的 max_tokens 需比思考预算多出的余量，留给正文输出 */
        private const val REASONING_MAX_TOKENS_GAP = 1024

        /** 「思考过程强制使用英文」追加到系统提示末尾的要求（正文语言不受影响） */
        private const val ENGLISH_THINKING_HINT =
            "Thinking language requirement: if you perform internal reasoning or thinking, do the entire thinking process in English only. " +
                "The final answer/output that is shown to the user must still be written in Chinese (中文)."

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .proxySelector(LoopbackProxySelector(ProxySelector.getDefault()))
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}

/** 一次请求要注入的思考参数（按当前接口类型取用；全为 null 表示不注入任何思考参数） */
private class ReasoningFields(
    /** chat completions 的 reasoning_effort */
    val effort: String? = null,
    /** chat completions 的 thinking 开关（GLM / 豆包等） */
    val thinking: ThinkingParam? = null,
    /** chat completions 的 chat_template_kwargs（千问） */
    val kwargs: ChatTemplateKwargs? = null,
    /** responses 接口的 reasoning.effort */
    val reasoning: ResponsesReasoningParam? = null,
    /** anthropic 接口的 thinking 配置 */
    val anthropicThinking: AnthropicThinking? = null,
    /** 开启 anthropic 思考时，max_tokens 至少要达到的值 */
    val requiredMaxTokens: Int = 0
)
