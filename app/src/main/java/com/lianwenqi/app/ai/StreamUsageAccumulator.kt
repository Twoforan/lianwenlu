package com.lianwenqi.app.ai

/**
 * 流式响应的 usage 累积器。
 *
 * 三类协议的 usage 都是「累计快照」而不是增量：同一字段后到的值只会更大或相同。
 * 因此这里按字段做非空合并，并取较大值：
 * - 最终事件缺少字段时，保留之前已收到的有效值；
 * - 不把多个事件相加，避免重复累计；
 * - 不把增量语义的异常事件当成完整快照覆盖已有数据。
 *
 * 没有收到 usage 时保持 null，绝不根据正文或 prompt 长度推算缓存命中量。
 */
class StreamUsageAccumulator {
    var chatUsage: Usage? = null
        private set
    var responsesUsage: Usage? = null
        private set
    var anthropicUsage: Usage? = null
        private set

    fun onChatChunk(chunk: ChatCompletionChunk) {
        chatUsage = chatUsage.merge(chunk.usage)
    }

    fun onResponsesEvent(event: ResponsesStreamEvent) {
        responsesUsage = responsesUsage.merge(event.response?.usage).merge(event.usage)
    }

    fun onAnthropicEvent(event: AnthropicStreamEvent) {
        anthropicUsage = anthropicUsage.merge(event.message?.usage).merge(event.usage)
    }

    private fun Usage?.merge(update: Usage?): Usage? {
        val next = update?.fields ?: return this
        val previous = this?.fields ?: return update
        return Usage(mergeUsage(previous, next))
    }
}
