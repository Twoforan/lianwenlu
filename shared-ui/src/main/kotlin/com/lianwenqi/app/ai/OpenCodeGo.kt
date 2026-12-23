package com.lianwenqi.app.ai

import java.net.URI
import java.util.UUID

/** OpenCode Go 要求生成请求携带稳定的会话标识，模型列表和向量接口无需此标识。 */
internal object OpenCodeGo {
    const val SESSION_HEADER = "x-opencode-session"

    // https://opencode.ai/docs/console/harnesses/#base-urls
    private val generationPaths = setOf(
        "/inference/go/openai/v1/chat/completions",
        "/inference/go/openai/v1/responses",
        "/inference/go/anthropic/v1/messages"
    )

    fun isGenerationEndpoint(uri: URI): Boolean =
        uri.scheme.equals("https", ignoreCase = true) && uri.host.equals("opencode.ai", ignoreCase = true) &&
            (uri.port == -1 || uri.port == 443) && uri.userInfo == null && uri.rawPath in generationPaths

    /** 仅使用本地会话键，不使用提示词、书名或密钥。独立任务每次生成一个新 ID。 */
    fun sessionId(conversationKey: String?): String = when {
        conversationKey.isNullOrBlank() -> UUID.randomUUID()
        else -> UUID.nameUUIDFromBytes("lianwenlu:$conversationKey".toByteArray())
    }.toString()
}
