package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.ai.AiError
import kotlinx.serialization.Serializable

/** V4 separates safe source notes, exploration report, editable claims and the published role. */
const val PERSONA_PROMPT_VERSION = 4

enum class PersonaModelErrorKind {
    RESTRICTED, EMPTY, OUTPUT_LIMIT, NETWORK, RATE_LIMIT, CONFIGURATION, CONTEXT, INCOMPLETE, UNSAFE_OUTPUT, UNKNOWN
}

/** Original protocol classification stays in memory; UI/checkpoints contain only fixed safe messages. */
open class PersonaModelFailure(
    val kind: PersonaModelErrorKind,
    val attempts: Int = 1,
    val originalError: AiError? = null,
    val partialText: String = ""
) : IllegalStateException(when (kind) {
    PersonaModelErrorKind.RESTRICTED -> "供应商拒绝或过滤了本次输入；不会原样重发，可补充非露骨概要"
    PersonaModelErrorKind.EMPTY -> "模型连续返回空正文，已略过并保留其他素材"
    PersonaModelErrorKind.OUTPUT_LIMIT -> "供应商输出仍被截断，未采用不完整正文；安全部分已保留为草稿"
    PersonaModelErrorKind.NETWORK -> "网络连接中断或超时，已达到本次重试上限；成功检查点已保留"
    PersonaModelErrorKind.RATE_LIMIT -> "供应商限流（429），任务已暂停；请稍后手动继续"
    PersonaModelErrorKind.CONFIGURATION -> "模型配置、密钥、权限或余额不可用，请在设置中检查或更换模型"
    PersonaModelErrorKind.CONTEXT -> "模型上下文不足，请检查真实Token窗口或选择更大上下文模型；未截断输入"
    PersonaModelErrorKind.INCOMPLETE -> "供应商响应未完成且未说明长度原因，已保留其他成功素材"
    PersonaModelErrorKind.UNSAFE_OUTPUT -> "返回内容未能保留安全的分析笔记，已略过，可补充非露骨概要"
    PersonaModelErrorKind.UNKNOWN -> "本次生成未取得可用正文，已保留其他成功素材"
}) {
    val pauseImmediately: Boolean get() = kind in setOf(PersonaModelErrorKind.CONFIGURATION, PersonaModelErrorKind.RATE_LIMIT)
    val retryable: Boolean get() = kind in setOf(PersonaModelErrorKind.EMPTY, PersonaModelErrorKind.OUTPUT_LIMIT,
        PersonaModelErrorKind.NETWORK, PersonaModelErrorKind.RATE_LIMIT, PersonaModelErrorKind.CONFIGURATION, PersonaModelErrorKind.UNKNOWN, PersonaModelErrorKind.INCOMPLETE)
}

internal class PersonaContextRejected(attempts: Int = 1, original: AiError? = null) :
    PersonaModelFailure(PersonaModelErrorKind.CONTEXT, attempts, original)

@Serializable
internal data class PersonaNoteOutcome(
    val fingerprint: String,
    val text: String = "",
    val status: String = "FAILED",
    val errorKind: String = "",
    val retryable: Boolean = false,
    val attempts: Int = 0
)

@Serializable
internal data class PersonaScenePart(
    val key: String,
    val startOffset: Int,
    val endOffset: Int,
    val fingerprint: String,
    val status: String,
    val errorKind: String = "",
    val retryable: Boolean = false
)

@Serializable
internal data class PersonaSceneProcessing(
    val policy: String = PersonaAnalysisInputs.POLICY,
    val inputHash: String,
    val mode: PersonaAnalysisInputMode,
    val omittedParagraphs: Int = 0,
    val parts: List<PersonaScenePart> = emptyList(),
    val sourceSpans: List<PersonaInputSpan> = emptyList()
)
