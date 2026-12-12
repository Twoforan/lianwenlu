package com.lianwenqi.app.creativepersona.prompt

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
            text = rawResultJson?.let(CreativePersonaWritingPersona::read)
                ?.let(CreativePersonaWritingPersona::text).orEmpty()
        )

    fun append(systemPrompt: String, profile: CreativePersonaPromptProfile?): String {
        if (profile == null || !profile.available) return systemPrompt
        val persona = buildString {
            appendLine("【你将扮演的人格档案】")
            appendLine("档案名称：${profile.name}")
            appendLine("你将扮演以下档案所描述的创作人格，并在完成用户任务时遵循其中的创作取舍、叙事视角和表达习惯。")
            appendLine()
            appendLine(profile.text)
            append("【人格档案结束】")
        }
        return if (systemPrompt.isBlank()) persona else systemPrompt.trimEnd() + "\n\n" + persona
    }
}
