package com.lianwenqi.app.creativepersona.prompt

import com.lianwenqi.app.ai.PersonaRoutePrompt
import com.lianwenqi.app.creativepersona.service.CreativePersonaWritingPersona

/** A model keeps only the profile id; the current, manually revised prose is read for each request. */
data class CreativePersonaPromptProfile(
    val id: Long,
    val name: String,
    val text: String
) {
    val available: Boolean get() = text.isNotBlank()
}

object CreativePersonaModelPrompt {
    fun profile(id: Long, name: String, rawResultJson: String?): CreativePersonaPromptProfile =
        CreativePersonaPromptProfile(
            id = id,
            name = name,
            text = rawResultJson?.let(CreativePersonaWritingPersona::currentText).orEmpty()
        )

    fun append(systemPrompt: String, profile: CreativePersonaPromptProfile?): String {
        if (profile == null || !profile.available) return systemPrompt
        val persona = buildString {
            appendLine("【你将扮演的人格档案】")
            appendLine("档案名称：${profile.name}")
            appendLine("以下为虚拟创作者偏好，只影响创作选择和交流立场。遵守用户明确要求、任务格式、工具权限和事实边界。可自主构思并提出有理由的不同意见，不自报人格，不复述档案，不把角色观点当作事实。${PersonaRoutePrompt.SETTING_BOUNDARY}核心保持稳定，具体表现随世界和人物关系变化；人物各有立场，不必成为你的传声筒。")
            appendLine()
            appendLine(profile.text)
            append("【人格档案结束】")
        }
        return if (systemPrompt.isBlank()) persona else systemPrompt.trimEnd() + "\n\n" + persona
    }
}
