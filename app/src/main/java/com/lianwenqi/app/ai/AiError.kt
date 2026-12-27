package com.lianwenqi.app.ai

import java.io.EOFException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.ProtocolException
import java.net.SocketException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

enum class ResponseStopKind { CONTENT_FILTER, REFUSAL, INCOMPLETE }

/**
 * AI 请求错误的分类。
 *
 * 原先所有失败都被压成一句字符串（如「读取模型失败：xxx」），上层无法区分性质。
 * 现在按「HTTP 状态码 / 异常类型」归到不同子类：上层可直接展示 [userMessage]，
 * 也可以按具体子类做差异化处理（例如 Unauthorized 引导去设置页重新填 Key）。
 */
sealed class AiError(val userMessage: String) {
    /** 鉴权失败。仅凭生成接口的 403 不能判定密钥失效。 */
    class Unauthorized : AiError("API Key 无效或已过期")

    /** IOException 等网络层失败 */
    class Network(val cause: Throwable) : AiError(networkMessageOf(cause))

    /** SocketTimeoutException：连接 / 读取超时 */
    class Timeout(message: String = "请求超时") : AiError(message)

    /**
     * 非 2xx 的 HTTP 响应（401 已单独归为 Unauthorized）。
     *
     * 404 最常见的原因是「请求地址不存在」：baseUrl 少了 /v1，或接口类型（chat completions /
     * responses / anthropic messages）与中转站实际支持的不一致。这里把服务端返回的具体
     * message 一并带出来，避免用户只看到一句「服务器返回错误：404」无法定位。
     */
    class Server(val code: Int, val body: String?) : AiError(
        buildString {
            if (code == 403) {
                append("请求被拒绝（HTTP 403），请检查模型访问权限及供应商或中转服务的请求限制")
                return@buildString
            }
            if (code == 404) {
                append("服务器返回 404（请求地址不存在）")
            } else {
                append("服务器返回错误：$code")
            }
            errorDetailOf(body)?.let { append("：").append(it) }
            if (code == 404) {
                append("。请检查：baseUrl 是否需要以 /v1 结尾、接口类型是否与中转站一致")
            }
        }
    )

    /** kotlinx.serialization 反序列化失败 */
    class Parse(val cause: Throwable, message: String = "响应格式异常") : AiError(message)

    /** 本地配置不合法：apiKey / baseUrl 缺失，或 apiKey 含非法字符（如中文、控制字符） */
    class InvalidConfig(message: String) : AiError(message)

    /** 本地向量化工具相关：模型未下载 / 加载失败 / 本地推理失败 */
    class LocalEngine(message: String) : AiError(message)

    /** 供应商明确报告生成触及输出 token 上限；与网络断流等 partial failure 区分。 */
    class OutputLimit : AiError("回复被截断：已达到模型最大输出 token")

    /** Explicit provider stop; never infer a safety verdict from generated text. */
    class ResponseStopped(val kind: ResponseStopKind) : AiError(when (kind) {
        ResponseStopKind.CONTENT_FILTER -> "供应商因内容过滤终止了本次响应"
        ResponseStopKind.REFUSAL -> "供应商拒绝了本次请求"
        ResponseStopKind.INCOMPLETE -> "供应商响应未完成，未明确报告输出长度上限"
    })

    /** 其他未归类错误 */
    class Unknown(val cause: Throwable) : AiError("未知错误：${cause.message}")

    companion object {
        /** 按异常类型映射错误：超时 / 解析（JSON）/ 网络 / 配置非法 / 未知。AiClient 与上层兜底共用同一口径 */
        fun fromThrowable(e: Throwable): AiError = when (e) {
            is java.net.SocketTimeoutException -> Timeout()
            is kotlinx.serialization.SerializationException -> Parse(e)
            is java.io.IOException -> Network(e)
            is SecurityException -> Network(e)
            // OkHttp 对非法 header（中文 apiKey）/ 非法 url 会抛 IllegalArgumentException
            is IllegalArgumentException -> InvalidConfig(e.message ?: "请求配置不合法")
            else -> Unknown(e)
        }
    }
}

/** 只展示固定的分类提示，不回显异常中的地址、查询参数或密钥。 */
private fun networkMessageOf(cause: Throwable): String {
    val errors = generateSequence(cause) { it.cause }.take(8).toList()
    fun messageContains(value: String) = errors.any { it.message.orEmpty().contains(value, ignoreCase = true) }
    val cleartextBlocked = errors.any { error ->
        val message = error.message.orEmpty()
        message.contains("CLEARTEXT", ignoreCase = true) &&
            (message.contains("not permitted", ignoreCase = true) ||
                message.contains("not enabled", ignoreCase = true))
    }
    return when {
        cleartextBlocked ->
            "HTTP 明文连接被安全策略阻止：本机反代请使用 127.0.0.1、localhost 或 [::1]，其他地址请使用 HTTPS"
        errors.any { it is SecurityException } || messageContains("EACCES") || messageContains("EPERM") ||
            messageContains("Permission denied") || messageContains("Operation not permitted") ->
            "网络连接失败（连接被系统拒绝）：请检查炼文炉的联网权限、VPN 或系统代理设置"
        errors.any { it is UnknownHostException } ->
            "网络连接失败（地址解析失败）：无法解析服务器或代理地址，请检查接口域名、DNS 和代理设置"
        errors.any { it is NoRouteToHostException } ->
            "网络连接失败（目标不可达）：请检查当前网络、VPN 和代理设置"
        errors.any { it is ConnectException } ->
            "网络连接失败（无法建立连接）：请确认反代服务正在运行，接口地址、端口和代理设置正确"
        errors.any { it is SSLException || it is javax.net.ssl.SSLPeerUnverifiedException } ->
            "网络连接失败（HTTPS 握手或证书校验失败）：请核对地址协议与服务证书"
        errors.any { it is ProtocolException } ->
            "网络连接失败（HTTP 响应格式异常）：请检查反代是否提供 HTTP API，以及地址协议是否正确"
        errors.any { it is EOFException } || messageContains("unexpected end of stream") ->
            "网络连接失败（响应提前结束）：反代在完整返回前关闭了连接，请检查反代运行状态"
        errors.any { it is SocketException } ->
            "网络连接失败（连接中断）：请检查反代运行状态、联网权限及 VPN 或代理设置"
        else -> "网络连接失败"
    }
}

/**
 * 从服务端错误响应里提取一句可读的 message。
 * 兼容 {"error":{"message":"..."}} / {"message":"..."}；纯文本直传；
 * HTML 错误页（如网关 404 页）不展示，避免把整段标签塞进提示。
 */
private fun errorDetailOf(body: String?): String? {
    val text = body?.trim().orEmpty()
    if (text.isEmpty()) return null
    val obj = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()
    val message = ((obj?.get("error") as? JsonObject)?.get("message") as? JsonPrimitive)?.contentOrNull
        ?: (obj?.get("message") as? JsonPrimitive)?.contentOrNull
    val detail = message ?: text.takeUnless { it.startsWith("<") }
    return detail
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
        ?.take(160)
        ?.takeIf { it.isNotBlank() }
}

/**
 * 携带 [AiError] 的异常。
 * 用于「返回 Kotlin [Result] 的接口」传递错误类型（如 AiClient.listModels / fetchRemoteModels），
 * 上层 catch 后可通过 `error.userMessage` 展示，或按 `error` 子类分支。
 */
class AiException(val error: AiError) : Exception(error.userMessage)
