package com.lianwenqi.app.creativepersona.data

/** Lightweight Room projection for model settings and system-prompt assembly. */
data class CreativePersonaPromptSource(
    val id: Long,
    val name: String,
    val analysisId: Long?,
    val hasCurrentPersona: Boolean = false
)
