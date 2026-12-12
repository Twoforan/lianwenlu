package com.lianwenqi.app.data

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import com.lianwenqi.app.ai.PersonaPurpose

/** 全局共享的创作人格范围；关闭总开关不会清除四项选择。null 表示不设编译目标。 */
data class PersonaPreferences(
    val enabled: Boolean = true,
    val summary: Boolean = true,
    val body: Boolean = true,
    val agentChat: Boolean = false,
    val chat: Boolean = true,
    val compileTargetChars: Int? = DEFAULT_COMPILE_TARGET_CHARS,
    val initialized: Boolean = false,
    val reviewRequired: Boolean = false,
    val sceneModelId: Long = 0L,
    val workModelId: Long = 0L
) {
    fun allows(purpose: PersonaPurpose): Boolean = enabled && when (purpose) {
        PersonaPurpose.SUMMARY -> summary
        PersonaPurpose.BODY -> body
        PersonaPurpose.AGENT_CHAT -> agentChat
        PersonaPurpose.CHAT -> chat
        PersonaPurpose.INTERNAL -> false
    }

    companion object {
        const val DEFAULT_COMPILE_TARGET_CHARS = 2250
        const val MAX_COMPILE_TARGET_CHARS = 99_999
    }
}

/** 与 Android Context 无关的 DataStore 编解码，便于验证升级、重启和原子更新。 */
internal object PersonaPreferenceStorage {
    val sceneModelId = longPreferencesKey("persona_scene_model_id")
    val workModelId = longPreferencesKey("persona_work_model_id")
    val enabled = booleanPreferencesKey("persona_enabled")
    val summary = booleanPreferencesKey("persona_summary")
    val body = booleanPreferencesKey("persona_body")
    val agentChat = booleanPreferencesKey("persona_agent_chat")
    val chat = booleanPreferencesKey("persona_chat")
    val compileTargetChars = intPreferencesKey("persona_compile_target_chars")
    val initialized = booleanPreferencesKey("persona_initialized")
    val reviewRequired = booleanPreferencesKey("persona_review_required")

    fun read(values: Preferences): PersonaPreferences = PersonaPreferences(
        sceneModelId = values[sceneModelId] ?: 0L,
        workModelId = values[workModelId] ?: 0L,
        enabled = values[enabled] ?: true,
        summary = values[summary] ?: true,
        body = values[body] ?: true,
        agentChat = values[agentChat] ?: false,
        chat = values[chat] ?: true,
        compileTargetChars = (values[compileTargetChars] ?: PersonaPreferences.DEFAULT_COMPILE_TARGET_CHARS)
            .takeIf { it > 0 }?.coerceAtMost(PersonaPreferences.MAX_COMPILE_TARGET_CHARS),
        initialized = values[initialized] ?: false,
        reviewRequired = values[reviewRequired] ?: false
    )

    fun initialize(values: MutablePreferences, existingUser: Boolean) {
        if (values[initialized] == true) return
        // 旧实际生效路径为普通聊天、梗概、正文；Agent 原来清空模型系统词。
        if (values[enabled] == null) values[enabled] = true
        if (values[summary] == null) values[summary] = true
        if (values[body] == null) values[body] = true
        if (values[agentChat] == null) values[agentChat] = false
        if (values[chat] == null) values[chat] = true
        if (values[compileTargetChars] == null) {
            values[compileTargetChars] = PersonaPreferences.DEFAULT_COMPILE_TARGET_CHARS
        }
        if (values[reviewRequired] == null) values[reviewRequired] = existingUser
        values[initialized] = true
    }

    fun scopeKey(purpose: PersonaPurpose): Preferences.Key<Boolean>? = when (purpose) {
        PersonaPurpose.SUMMARY -> summary
        PersonaPurpose.BODY -> body
        PersonaPurpose.AGENT_CHAT -> agentChat
        PersonaPurpose.CHAT -> chat
        PersonaPurpose.INTERNAL -> null
    }
}
