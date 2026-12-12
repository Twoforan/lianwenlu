package com.lianwenqi.app.ai

import com.lianwenqi.app.data.PersonaPreferences
import java.security.MessageDigest

/** 按实际模型请求分类；省略或无法识别的用途始终为 INTERNAL。 */
enum class PersonaPurpose {
    SUMMARY, BODY, AGENT_CHAT, CHAT, INTERNAL;

    companion object {
        fun fromStorage(value: String?): PersonaPurpose = entries.firstOrNull { it.name == value } ?: INTERNAL
    }
}

/** 只包含当前已发布且有效的扮演正文，不接受分析报告或素材。 */
data class PersonaRouteProfile(val id: Long, val name: String, val text: String)

enum class PersonaRouteStatus { DISABLED, SCOPE_DISABLED, INTERNAL, UNBOUND, UNAVAILABLE, APPLIED }

/** 可记录的元数据；正文只用于构建当轮系统词，不能写入长期记忆或工具参数。 */
data class PersonaRouteInfo(
    val purpose: PersonaPurpose = PersonaPurpose.INTERNAL,
    val status: PersonaRouteStatus = PersonaRouteStatus.INTERNAL,
    val profileId: Long? = null,
    val revision: String = "",
    val charCount: Int = 0,
    val notice: String = ""
)

data class PersonaResolution(val info: PersonaRouteInfo, val profile: PersonaRouteProfile? = null)

/** 所有业务共用的唯一范围决策。先判断偏好，关闭时连模型绑定和大文本都不读取。 */
class PersonaRouteResolver(
    private val preferences: suspend () -> PersonaPreferences,
    private val bindingForModel: suspend (Long) -> Long?,
    private val currentProfile: suspend (Long) -> PersonaRouteProfile?
) {
    suspend fun resolvePersona(
        modelId: Long,
        purpose: PersonaPurpose = PersonaPurpose.INTERNAL
    ): PersonaResolution {
        if (purpose == PersonaPurpose.INTERNAL) return resolution(purpose, PersonaRouteStatus.INTERNAL)
        val settings = preferences()
        if (!settings.enabled) return resolution(purpose, PersonaRouteStatus.DISABLED)
        if (!settings.allows(purpose)) return resolution(purpose, PersonaRouteStatus.SCOPE_DISABLED)
        val profileId = bindingForModel(modelId)?.takeIf { it > 0L }
            ?: return resolution(purpose, PersonaRouteStatus.UNBOUND)
        val profile = currentProfile(profileId)?.takeIf { it.text.isNotBlank() }
            ?: return PersonaResolution(PersonaRouteInfo(
                purpose = purpose,
                status = PersonaRouteStatus.UNAVAILABLE,
                profileId = profileId,
                notice = "已绑定的人格尚未就绪或需要更新，请到档案总览检查并重新提炼。"
            ))
        val revision = MessageDigest.getInstance("SHA-256").digest(profile.text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return PersonaResolution(
            PersonaRouteInfo(purpose, PersonaRouteStatus.APPLIED, profileId, revision, profile.text.length),
            profile
        )
    }

    private fun resolution(purpose: PersonaPurpose, status: PersonaRouteStatus) =
        PersonaResolution(PersonaRouteInfo(purpose = purpose, status = status))
}

/** 只在请求冻结处追加一次；resolved 快照由发送层原样采用。 */
object PersonaRoutePrompt {
    const val HEADER = "【你将扮演的人格档案】"
    const val FOOTER = "【人格档案结束】"
    const val SETTING_BOUNDARY = "档案名称与示例不提供当前故事的事实，不沿用档案中的专名、世界观或桥段，除非当前任务另有指定。"
    const val BOUNDARY = "以下为虚拟创作者偏好，只影响创作选择和交流立场。遵守用户明确要求、任务格式、工具权限和事实边界。可自主构思并提出有理由的不同意见，不自报人格，不复述档案，不把角色观点当作事实。$SETTING_BOUNDARY 人格不影响工具选择、参数格式、审批、写入确认与执行权限。"

    fun append(baseSystemPrompt: String, resolution: PersonaResolution): String {
        val profile = resolution.profile ?: return baseSystemPrompt
        val block = "$HEADER\n档案名称：${profile.name}\n$BOUNDARY\n\n${profile.text}\n$FOOTER"
        return if (baseSystemPrompt.isBlank()) block else baseSystemPrompt.trimEnd() + "\n\n" + block
    }

    /** 日志/工具结果不可把扮演正文带入后续模型上下文；保留其余原始提示。 */
    fun redactForLog(prompt: String, info: PersonaRouteInfo? = null): String {
        val start = prompt.indexOf(HEADER)
        if (start < 0) return prompt
        val footer = prompt.lastIndexOf(FOOTER).takeIf { it >= start }
        val end = footer?.plus(FOOTER.length) ?: prompt.length
        val block = prompt.substring(start, end)
        val boundary = "$BOUNDARY\n\n"
        val bodyStart = block.indexOf(boundary).takeIf { it >= 0 }?.plus(boundary.length)
        val body = if (bodyStart != null) block.substring(bodyStart)
            .removeSuffix(FOOTER).removeSuffix("\n") else block
        val revision = info?.revision?.takeIf { it.isNotBlank() } ?: MessageDigest.getInstance("SHA-256")
            .digest(body.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        val chars = info?.charCount?.takeIf { it > 0 } ?: body.length
        val purpose = info?.purpose?.name ?: PersonaPurpose.INTERNAL.name
        val status = info?.status?.takeUnless { it == PersonaRouteStatus.INTERNAL } ?: PersonaRouteStatus.APPLIED
        val summary = "【人格正文已脱敏：purpose=$purpose；status=${status.name}；revision=$revision；charCount=$chars】"
        return prompt.replaceRange(start, end, summary)
    }

    /** 不截断人格或挤掉任务规则；真实窗口不足时在发送前给出可操作错误。 */
    fun checkBudget(endpoint: ModelEndpoint, turns: List<ChatTurn>, tools: List<AiToolSpec>) {
        if (endpoint.personaRoute.status == PersonaRouteStatus.UNAVAILABLE) {
            throw AiException(AiError.InvalidConfig(endpoint.personaRoute.notice +
                "可在创作人格设置中关闭本范围或在模型中解除绑定后继续。"))
        }
        if (endpoint.personaRoute.status != PersonaRouteStatus.APPLIED || endpoint.contextWindow <= 0) return
        val inputTokens = com.lianwenqi.app.agent.context.ContextEstimator.estimateTokens(endpoint.systemPrompt).toLong() +
            com.lianwenqi.app.agent.context.ContextEstimator.estimateTokens(turns) + tools.sumOf {
                com.lianwenqi.app.agent.context.ContextEstimator.estimateTokens(it.name + it.description + it.parametersJson)
            }
        // 与现有上下文估算相同，额外保留输出和协议空间。
        val reservedOutput = if (endpoint.maxTokens > 0) endpoint.maxTokens else minOf(2048, endpoint.contextWindow / 4)
        if (inputTokens + reservedOutput + 256 > endpoint.contextWindow.toLong()) {
            throw AiException(AiError.InvalidConfig("当前模型上下文不足以完整携带人格、任务与输入。请缩短人格正文或输入，或在创作人格设置中关闭本范围后重试。"))
        }
    }
}
