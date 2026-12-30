package com.lianwenqi.app.ai

import com.lianwenqi.app.data.entity.ApiType
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.Provider
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * 对话消息（发送给模型的统一结构）。
 *
 * [cacheBreakpoint] 只对 Anthropic 生效：标记「稳定前缀的最后一块」，
 * 由请求组装处显式指定，避免把缓存断点打在每轮都会变化的尾部内容上。
 * OpenAI / MiniMax 等被动前缀缓存接口会忽略该标记。
 */
data class ChatTurn(
    val role: ChatRole,
    val content: String,
    val cacheBreakpoint: Boolean = false,
    /**
     * 随本轮消息一起发送的图片（data URL，如 data:image/jpeg;base64,...）。
     * 仅 OpenAI 兼容的 chat/completions 接口支持；其他接口遇到图片时降级为纯文本。
     */
    val images: List<String> = emptyList()
)

/** 工具定义：[parametersJson] 为 JSON Schema 原文，直接透传给供应商 */
data class AiToolSpec(
    val name: String,
    val description: String,
    val parametersJson: String
)

/** 模型发起的一次工具调用；[arguments] 为工具参数的原始 JSON 字符串 */
data class AiToolCall(val id: String, val name: String, val arguments: String)

data class AiRequest(
    val turns: List<ChatTurn>,
    val model: String,
    val temperature: Float,
    val maxTokens: Int,
    val systemPrompt: String = "",
    /** 本轮提供给模型的工具定义；为空表示普通对话（不带 tools） */
    val tools: List<AiToolSpec> = emptyList(),
    /** 本轮是否请求模型内置的联网搜索（仅对标记支持搜索的模型生效） */
    val webSearch: Boolean = false,
    /** 强制关闭 SSE，等待完整响应后再落库。 */
    val nonStreaming: Boolean = false,
    /** 检测到输出上限时允许有限续写。 */
    val antiTruncation: Boolean = false,
    /** 已合并模型预设与人格的请求快照，发送时原样使用，避免再次注入。 */
    val systemPromptResolved: Boolean = false,
    /** 按本次实际任务传入；未知用途默认内部任务，不继承界面状态。 */
    val personaPurpose: PersonaPurpose = PersonaPurpose.INTERNAL,
    /** 与 systemPrompt 同时冻结，不包含人格正文。 */
    val personaRoute: PersonaRouteInfo = PersonaRouteInfo()
)

/** 由猫爪菜单控制的全局生成策略；请求时从 Prefs 读取最新值。 */
data class AiGenerationOptions(
    val nonStreaming: Boolean = false,
    val antiTruncation: Boolean = false
)

/** 数据库 / 展示层表示「供应商未提供输入 Token」的哨兵；与 cachedTokens 的 -1 语义一致 */
const val PROMPT_TOKENS_UNKNOWN = -1

data class AiResult(
    val success: Boolean,
    val content: String = "",
    /** 失败原因（按类型区分）；成功时为 null */
    val error: AiError? = null,
    /** 正文是否因输出上限或中途断流而不完整；成功结果也可能为 true。 */
    val truncated: Boolean = false,
    /** 失败时保留已收到的正文，供抗截断模式续写；默认空。 */
    val partialContent: String = "",
    /** 深度思考内容（reasoning_content / responses 的 reasoning 项），为空表示模型没有思考过程 */
    val reasoning: String = "",
    /** 本次消耗的输入 token（usage.prompt_tokens） */
    val promptTokens: Int = 0,
    /** 本次消耗的输出 token（usage.completion_tokens） */
    val completionTokens: Int = 0,
    /** 本次请求的缓存统计（区分「未提供」「明确 0」「正数命中」三态） */
    val cacheUsage: CacheUsage = CacheUsage(),
    /** 模型本轮发起的工具调用（参数已按流式分片累积完整） */
    val toolCalls: List<AiToolCall> = emptyList(),
    /** 本次带 tools 的请求被供应商拒绝后，已自动重试一次无 tools 请求（用于提示用户手动手动导入） */
    val toolsUnsupported: Boolean = false,
    /** 正文里出现了工具调用语法，但没能还原成可用的工具调用（用于明确提示而不是静默失败） */
    val leakedToolSyntax: Boolean = false
) {
    /** 本次输入中命中缓存的 token 数；null 表示服务端未提供（不等于未命中） */
    val cachedTokens: Int? get() = cacheUsage.cachedTokens

    /** 服务端是否返回了 usage 对象 */
    val usageReported: Boolean get() = cacheUsage.usageReported

    /** 服务端是否明确提供了命中率分母（prompt / input token） */
    val promptTokensReported: Boolean get() = cacheUsage.promptTokens != null

    /**
     * 落库用的输入 Token：只有供应商明确提供时才写真实值，
     * 否则写 [PROMPT_TOKENS_UNKNOWN]，不能把本地估算值伪装成 usage。
     */
    val storedPromptTokens: Int get() = cacheUsage.promptTokens ?: PROMPT_TOKENS_UNKNOWN

    /** 实际解析成功的缓存字段路径；null 表示没有可识别的缓存字段 */
    val cacheField: String? get() = cacheUsage.cacheField

    /** Anthropic 缓存创建量（与命中量严格分开） */
    val cacheCreationTokens: Int? get() = cacheUsage.cacheCreationTokens

    companion object {
        fun ok(
            text: String,
            reasoning: String = "",
            promptTokens: Int = 0,
            completionTokens: Int = 0,
            cacheUsage: CacheUsage = CacheUsage(),
            toolCalls: List<AiToolCall> = emptyList(),
            leakedToolSyntax: Boolean = false,
            truncated: Boolean = false
        ) = AiResult(
            true, text,
            truncated = truncated,
            reasoning = reasoning,
            promptTokens = promptTokens,
            completionTokens = completionTokens,
            cacheUsage = cacheUsage,
            toolCalls = toolCalls,
            leakedToolSyntax = leakedToolSyntax
        )

        fun fail(error: AiError) = AiResult(false, error = error)

        /**
         * 内容级失败（如「模型返回为空」「回复被截断」）：不属于网络/鉴权/超时等传输问题，
         * 归入 [AiError.Unknown]，同时把原始提示文本保留在 userMessage 中。
         */
        fun fail(message: String) =
            AiResult(false, error = AiError.Unknown(IllegalStateException(message)))

        fun failPartial(
            error: AiError,
            partialContent: String = "",
            reasoning: String = "",
            truncated: Boolean = false
        ) = AiResult(
            success = false,
            error = error,
            partialContent = partialContent,
            reasoning = reasoning,
            truncated = truncated
        )
    }
}

// ---------- OpenAI 兼容协议 DTO ----------

@Serializable
data class ChatCompletionRequest(
    val model: String,
    val messages: List<OutboundMessageDto>,
    val temperature: Float? = null,
    @SerialName("max_tokens") val maxTokens: Int? = null,
    val stream: Boolean = false,
    @SerialName("stream_options") val streamOptions: StreamOptions? = null,
    /** OpenAI 推理系（o1/o3/o4/gpt-5 等）的思考强度：low / medium / high */
    @SerialName("reasoning_effort") val reasoningEffort: String? = null,
    /** 开关型思考（智谱 GLM、豆包 seed 等）：thinking.type = enabled / disabled */
    val thinking: ThinkingParam? = null,
    /** 通义千问系的思考开关与思考预算 */
    @SerialName("chat_template_kwargs") val chatTemplateKwargs: ChatTemplateKwargs? = null,
    /** 可用工具列表（OpenAI 兼容格式）；为空时不发送该字段。内置联网搜索也合并进该数组 */
    val tools: List<JsonElement>? = null
)

/** chat/completions 的工具定义：{type:"function", function:{name,description,parameters}} */
@Serializable
data class ChatCompletionTool(
    @EncodeDefault val type: String = "function",
    val function: ChatFunctionDef
)

@Serializable
data class ChatFunctionDef(
    val name: String,
    val description: String,
    val parameters: JsonObject
)

/** 响应里的工具调用（流式分片与完整响应共用；流式时 index 标识第几个调用） */
@Serializable
data class ToolCallDto(
    val index: Int? = null,
    val id: String? = null,
    val function: ToolCallFunctionDto? = null
)

@Serializable
data class ToolCallFunctionDto(
    val name: String? = null,
    val arguments: String? = null
)

/** OpenAI 兼容接口的 thinking 开关（{"type":"enabled"|"disabled"}） */
@Serializable
data class ThinkingParam(val type: String)

/** 通义千问的思考开关（chat_template_kwargs） */
@Serializable
data class ChatTemplateKwargs(
    @SerialName("enable_thinking") val enableThinking: Boolean,
    @SerialName("thinking_budget") val thinkingBudget: Int? = null
)

/** Responses API 的思考强度（reasoning.effort） */
@Serializable
data class ResponsesReasoningParam(val effort: String? = null)

/** Anthropic 扩展思考（thinking.type + budget_tokens） */
@Serializable
data class AnthropicThinking(
    val type: String,
    @SerialName("budget_tokens") val budgetTokens: Int? = null
)

/** 流式请求时要求服务端在最后一个分片中返回 usage（必须真正发送，故强制编码默认值） */
@Serializable
data class StreamOptions(@EncodeDefault @SerialName("include_usage") val includeUsage: Boolean = true)

@Serializable
data class Usage(
    /** 字段缺失为 null，与「明确为 0」区分；命中率分母缺失时不得补 0 */
    @SerialName("prompt_tokens") val promptTokens: Int? = null,
    @SerialName("completion_tokens") val completionTokens: Int? = null,
    @SerialName("total_tokens") val totalTokens: Int? = null,
    /** 其中命中缓存的前缀 token 数（标准 OpenAI 字段） */
    @SerialName("prompt_tokens_details") val promptTokensDetails: PromptTokensDetails? = null,
    /** 部分中转站在 chat/completions 里复用 Responses 结构 */
    @SerialName("input_tokens_details") val inputTokensDetails: PromptTokensDetails? = null,
    /** DeepSeek 等供应商的顶层缓存命中字段（与 cached_tokens 同义） */
    @SerialName("prompt_cache_hit_tokens") val promptCacheHitTokens: Int? = null,
    /** 少量中转站直接放在 usage 下的缓存命中字段 */
    @SerialName("cached_tokens") val cachedTokens: Int? = null
)

/**
 * 命中缓存的 token 数。
 * 字段缺失时必须是 null（而不是 0），否则无法区分「未提供」与「明确未命中」。
 */
@Serializable
data class PromptTokensDetails(@SerialName("cached_tokens") val cachedTokens: Int? = null)

@Serializable
data class ChatMessageDto(
    val role: String,
    /** 部分供应商在只返回 tool_calls 或仅输出思考内容时会返回 null，不能按必填字符串解析 */
    val content: String? = null,
    @SerialName("reasoning_content") val reasoningContent: String? = null,
    /** 模型发起的工具调用（仅解析响应时出现） */
    @SerialName("tool_calls") val toolCalls: List<ToolCallDto>? = null,
    /** Response-only refusal signal; absent from ordinary requests. */
    val refusal: String? = null
)

/**
 * 请求侧消息 DTO：content 既可以是纯文本，也可以是 OpenAI 多模态数组
 * （[{"type":"text",...},{"type":"image_url",...}]）。
 *
 * 与响应解析用的 [ChatCompletionResponse.Message] 分开，避免把图片结构带进解析分支；
 * 无图片时 content 仍是 JsonPrimitive，序列化结果与原来的字符串完全一致。
 */
@Serializable
data class OutboundMessageDto(
    val role: String,
    val content: JsonElement,
    @SerialName("reasoning_content") val reasoningContent: String? = null,
    @SerialName("tool_calls") val toolCalls: List<ToolCallDto>? = null
) {
    companion object {
        /** 纯文本消息：默认没有图片时的构造入口 */
        fun text(role: String, content: String): OutboundMessageDto =
            OutboundMessageDto(role, JsonPrimitive(content))

        /** 按 [ChatTurn] 构造：有图片时转成 OpenAI 多模态 content 数组 */
        fun of(role: String, content: String, images: List<String>): OutboundMessageDto {
            if (images.isEmpty()) return OutboundMessageDto(role, JsonPrimitive(content))
            val parts = buildJsonArray {
                if (content.isNotBlank()) {
                    add(buildJsonObject {
                        put("type", "text")
                        put("text", content)
                    })
                }
                images.forEach { dataUrl ->
                    add(buildJsonObject {
                        put("type", "image_url")
                        putJsonObject("image_url") { put("url", dataUrl) }
                    })
                }
            }
            return OutboundMessageDto(role, parts)
        }
    }
}

/** 反代可能在 SSE 里返回整条 message，也可能在普通 JSON 里返回 delta。两者共用回复结构。 */
@Serializable
data class ChatCompletionResponse(
    val choices: List<Choice> = emptyList(),
    val usage: Usage? = null,
    val error: ApiError? = null
) {
    @Serializable
    data class Choice(
        val message: Message? = null,
        val delta: Message? = null,
        val text: String? = null,
        @SerialName("finish_reason") val finishReason: String? = null
    )

    /** 回复不依赖 role。只取文本块，思考、拒绝和工具参数不能混入正文。 */
    @Serializable
    data class Message(
        @SerialName("content") private val rawContent: JsonElement? = null,
        @SerialName("reasoning_content") val reasoningContent: String? = null,
        @SerialName("tool_calls") val toolCalls: List<ToolCallDto>? = null,
        val refusal: String? = null
    ) {
        private fun JsonElement?.textValue() = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

        val content: String? get() = when (rawContent) {
            is JsonArray -> rawContent.joinToString("") { part ->
                if (part is JsonObject && part["type"].textValue() in listOf("text", "output_text")) {
                    part["text"].textValue().orEmpty()
                } else part.textValue().orEmpty()
            }
            else -> rawContent.textValue()
        }

        val refused: Boolean get() = !refusal.isNullOrBlank() || (rawContent as? JsonArray)?.any {
            it is JsonObject && it["type"].textValue() == "refusal"
        } == true
    }
}

typealias ChatCompletionChunk = ChatCompletionResponse

@Serializable
data class ApiError(val message: String? = null, val type: String? = null, val code: String? = null)

/** Responses API（OpenAI /v1/responses） */
@Serializable
data class ResponsesRequest(
    val model: String,
    val input: List<ChatMessageDto>,
    val temperature: Float? = null,
    @SerialName("max_output_tokens") val maxOutputTokens: Int? = null,
    val instructions: String? = null,
    val stream: Boolean = false,
    /**
     * GPT 的缓存路由键：带上同一个名字，服务端会把请求尽量分派到存有你前缀缓存的那台机器，
     * 从而提高缓存命中率（名字相同的请求每分钟不要超过 15 次）。
     */
    @SerialName("prompt_cache_key") val promptCacheKey: String? = null,
    /** 思考强度（GPT/o 系在 responses 接口下用 reasoning.effort） */
    val reasoning: ResponsesReasoningParam? = null,
    /** 可用工具列表（Responses 格式：{type:"function", name, description, parameters}） */
    val tools: List<ResponsesTool>? = null
)

/** responses 接口的工具定义（与 chat completions 不同，function 字段是平铺的） */
@Serializable
data class ResponsesTool(
    @EncodeDefault val type: String = "function",
    val name: String,
    val description: String,
    val parameters: JsonObject
)

@Serializable
data class ResponsesResponse(
    @SerialName("output_text") val outputText: String? = null,
    val output: List<OutputItem> = emptyList(),
    val usage: ResponsesUsage? = null,
    val error: ApiError? = null,
    val status: String? = null,
    @SerialName("incomplete_details") val incompleteDetails: IncompleteDetails? = null
) {
    @Serializable
    data class IncompleteDetails(val reason: String? = null)

    @Serializable
    data class OutputItem(
        val type: String = "",
        val role: String = "",
        val content: List<ContentPart> = emptyList(),
        /** function_call 项：调用 id / 名称 / 参数 JSON */
        val id: String? = null,
        @SerialName("call_id") val callId: String? = null,
        val name: String? = null,
        val arguments: String? = null
    )
    @Serializable
    data class ContentPart(val type: String = "", val text: String? = null, val refusal: String? = null)
}

@Serializable
data class ResponsesUsage(
    /** 字段缺失为 null，与「明确为 0」区分；命中率分母缺失时不得补 0 */
    @SerialName("input_tokens") val inputTokens: Int? = null,
    @SerialName("output_tokens") val outputTokens: Int? = null,
    @SerialName("total_tokens") val totalTokens: Int? = null,
    @SerialName("input_tokens_details") val inputTokensDetails: PromptTokensDetails? = null,
    /** 兼容部分中转站直接复用 chat/completions usage 结构 */
    @SerialName("prompt_tokens_details") val promptTokensDetails: PromptTokensDetails? = null,
    @SerialName("cached_tokens") val cachedTokens: Int? = null
)

/** Responses API 流式事件（SSE data: 行） */
@Serializable
data class ResponsesStreamEvent(
    val type: String = "",
    val delta: String? = null,
    val response: ResponsesResponse? = null,
    val error: ApiError? = null,
    /** output_item.added 事件里新出现的项（function_call 时带 id/call_id/name/arguments） */
    val item: ResponsesResponse.OutputItem? = null,
    /** function_call_arguments.delta/done 事件对应的项 id */
    @SerialName("item_id") val itemId: String? = null,
    @SerialName("output_index") val outputIndex: Int? = null,
    /** function_call_arguments.done 事件给的完整参数 */
    val arguments: String? = null,
    val part: ResponsesResponse.ContentPart? = null
)

@Serializable
data class ModelListResponse(
    val data: List<ModelItem> = emptyList(),
    val error: ApiError? = null
) {
    @Serializable
    data class ModelItem(
        val id: String = "",
        /** OpenRouter 等：模型最大上下文 token */
        @SerialName("context_length") val contextLength: Int? = null,
        /** 部分中转站：上下文窗口 */
        @SerialName("context_window") val contextWindow: Int? = null,
        /** vLLM 等：最大模型长度 */
        @SerialName("max_model_len") val maxModelLen: Int? = null,
        /** 部分供应商：最大上下文长度 / 最大输入 token */
        @SerialName("max_context_length") val maxContextLength: Int? = null,
        @SerialName("max_input_tokens") val maxInputTokens: Int? = null,
        /** OpenRouter：供应商侧上下文长度 */
        @SerialName("top_provider") val topProvider: TopProvider? = null
    ) {
        @Serializable
        data class TopProvider(
            @SerialName("context_length") val contextLength: Int? = null
        )

        /** 按常见字段优先级解析上下文窗口；都没有时返回 0（未知） */
        fun resolvedContextWindow(): Int {
            val candidates = listOf(
                contextLength,
                contextWindow,
                maxContextLength,
                maxInputTokens,
                maxModelLen,
                topProvider?.contextLength
            )
            return candidates.firstOrNull { it != null && it > 0 } ?: 0
        }
    }
}

/** 供应商模型列表中的一项：模型标识 + 可选的上下文窗口 */
data class RemoteModelInfo(
    val id: String,
    /** Token 数；0 表示供应商未提供 */
    val contextWindow: Int = 0
)

/** 供应商 + 密钥 + 模型的可发送配置 */
data class ModelEndpoint(
    val provider: Provider,
    /** 本次请求使用的 API Key（来自模型所属的 ProviderKey） */
    val apiKey: String = "",
    /** 非空表示该模型当前不可用（密钥缺失 / 禁用 / 未填写），请求前直接返回此提示 */
    val blockedReason: String? = null,
    val modelName: String,
    val apiType: ApiType = provider.apiType,
    val temperature: Float = 0.8f,
    /** <= 0 表示不限输出（请求时不发送 max_tokens / max_output_tokens） */
    val maxTokens: Int = 2048,
    /** 携带的历史消息条数上限 */
    val maxContext: Int = 20,
    /** 模型真实 Token 上下文窗口；0 表示未知（不能拿 [maxContext] 顶替） */
    val contextWindow: Int = 0,
    val systemPrompt: String = "",
    /** 是否开启思考/推理模式（默认开启） */
    val reasoningEnabled: Boolean = true,
    /** 思考强度档位存储值：low / medium / high / max（默认最高强度） */
    val reasoningLevel: String = ReasoningLevel.DEFAULT.storage,
    /** 开启后向系统提示追加要求：思考过程使用英文，最终输出正文仍使用中文 */
    val forceEnglishThinking: Boolean = false,
    /** Agent 本次请求是否附带内置联网搜索工具 */
    val requestWebSearch: Boolean = false,
    val personaRoute: PersonaRouteInfo = PersonaRouteInfo()
)

// ---------- Anthropic Messages 协议 DTO（/v1/messages） ----------

/** 缓存断点标记：标记到哪一块，服务端就把「从开头到该块」的前缀缓存下来 */
@Serializable
data class AnthropicCacheControl(@EncodeDefault val type: String = "ephemeral")

@Serializable
data class AnthropicBlock(
    /** type 为协议必填字段，强制编码（json 配置了 encodeDefaults=false） */
    @EncodeDefault val type: String = "text",
    val text: String? = null,
    /** thinking 块的正文（仅解析响应时出现） */
    val thinking: String? = null,
    @SerialName("cache_control") val cacheControl: AnthropicCacheControl? = null,
    /** tool_use 块：调用 id / 工具名 / 参数对象（仅解析响应时出现） */
    val id: String? = null,
    val name: String? = null,
    val input: JsonObject? = null
)

/** anthropic 的工具定义：{name, description, input_schema} */
@Serializable
data class AnthropicTool(
    val name: String,
    val description: String,
    @SerialName("input_schema") val inputSchema: JsonObject
)

@Serializable
data class AnthropicMessage(val role: String, val content: List<AnthropicBlock>)

@Serializable
data class AnthropicRequest(
    val model: String,
    /** Anthropic 要求必填 */
    @SerialName("max_tokens") val maxTokens: Int,
    /** 系统提示词（预设提示词 + 大纲/资料），断点打在最后一块上即「缓存点1」 */
    val system: List<AnthropicBlock>? = null,
    val messages: List<AnthropicMessage>,
    val temperature: Float? = null,
    val stream: Boolean = false,
    /** 扩展思考：thinking.type = enabled + budget_tokens */
    val thinking: AnthropicThinking? = null,
    /** 可用工具列表 */
    val tools: List<AnthropicTool>? = null
)

@Serializable
data class AnthropicUsage(
    /** 未命中缓存的输入 token（字段缺失为 null，不能默认成 0） */
    @SerialName("input_tokens") val inputTokens: Int? = null,
    @SerialName("output_tokens") val outputTokens: Int? = null,
    /** 本次从缓存读取（命中）的 token 数，即缓存命中率分子 */
    @SerialName("cache_read_input_tokens") val cacheReadInputTokens: Int? = null,
    /** 本次写入缓存的 token 数（首次会以 1.25 倍计价），绝不并入命中量 */
    @SerialName("cache_creation_input_tokens") val cacheCreationInputTokens: Int? = null
)

@Serializable
data class AnthropicResponse(
    val content: List<AnthropicBlock> = emptyList(),
    @SerialName("stop_reason") val stopReason: String? = null,
    val usage: AnthropicUsage? = null,
    val error: ApiError? = null
)

/** Anthropic 流式事件（SSE data: 行，事件类型在 JSON 的 type 字段里） */
@Serializable
data class AnthropicStreamEvent(
    val type: String = "",
    val delta: AnthropicDelta? = null,
    val message: AnthropicResponse? = null,
    val usage: AnthropicUsage? = null,
    val error: ApiError? = null,
    /** 内容块索引（tool_use 分片累积用） */
    val index: Int? = null,
    /** content_block_start 事件里的新块（type=tool_use 时带 id/name） */
    @SerialName("content_block") val contentBlock: AnthropicBlock? = null
)

@Serializable
data class AnthropicDelta(
    val type: String = "",
    val text: String? = null,
    val thinking: String? = null,
    /** message_delta 里携带的结束原因，max_tokens 表示被输出上限截断 */
    @SerialName("stop_reason") val stopReason: String? = null,
    /** input_json_delta 事件里的工具参数分片 */
    @SerialName("partial_json") val partialJson: String? = null
)

/**
 * 流式工具调用分片累积器：把各协议按索引/项 id 到达的 id、名称、参数分片拼成完整调用。
 * 参数只在流结束后再解析 JSON；工具参数绝不能混进正文或思考内容。
 */
class ToolCallAccumulator {
    private class Buffer(var id: String = "", var name: String = "", val args: StringBuilder = StringBuilder())

    private val chat = LinkedHashMap<Int, Buffer>()
    private val responses = LinkedHashMap<String, Buffer>()
    private val anthropic = LinkedHashMap<Int, Buffer>()
    private var anonymousIndex = 0

    /** chat/completions 的 delta.tool_calls 分片 */
    fun chatDelta(index: Int?, id: String?, name: String?, arguments: String?) {
        val i = index ?: (chat.keys.maxOrNull()?.plus(1) ?: 0)
        val b = chat.getOrPut(i) { Buffer() }
        if (!id.isNullOrBlank()) b.id = id
        if (!name.isNullOrBlank()) b.name = name
        if (!arguments.isNullOrEmpty()) b.args.append(arguments)
    }

    /** responses 的 response.output_item.added */
    fun responsesAdded(itemId: String?, callId: String?, name: String?, arguments: String?) {
        val key = itemId ?: callId ?: "item-${responses.size}"
        val b = responses.getOrPut(key) { Buffer() }
        if (!callId.isNullOrBlank()) b.id = callId
        if (!name.isNullOrBlank()) b.name = name
        if (!arguments.isNullOrEmpty()) b.args.append(arguments)
    }

    /** responses 的 response.function_call_arguments.delta */
    fun responsesDelta(itemId: String?, delta: String?) {
        if (delta.isNullOrEmpty()) return
        val key = itemId ?: responses.keys.lastOrNull() ?: return
        responses.getOrPut(key) { Buffer() }.args.append(delta)
    }

    /** anthropic 的 content_block_start（type=tool_use） */
    fun anthropicStart(index: Int?, id: String?, name: String?) {
        val i = index ?: anonymousIndex++
        val b = anthropic.getOrPut(i) { Buffer() }
        if (!id.isNullOrBlank()) b.id = id
        if (!name.isNullOrBlank()) b.name = name
    }

    /** anthropic 的 input_json_delta（partial_json 分片） */
    fun anthropicDelta(index: Int?, partialJson: String?) {
        if (partialJson.isNullOrEmpty()) return
        val i = index ?: anthropic.keys.lastOrNull() ?: return
        anthropic.getOrPut(i) { Buffer() }.args.append(partialJson)
    }

    fun build(): List<AiToolCall> =
        (chat.values + responses.values + anthropic.values)
            .filter { it.name.isNotBlank() }
            .mapIndexed { i, b ->
                AiToolCall(
                    id = b.id.ifBlank { "call_$i" },
                    name = b.name,
                    arguments = b.args.toString().ifBlank { "{}" }
                )
            }
}
