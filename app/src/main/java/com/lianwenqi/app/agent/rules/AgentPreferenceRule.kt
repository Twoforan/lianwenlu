package com.lianwenqi.app.agent.rules

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** 全局 Agent 规则偏好；新增默认关闭，由用户明确启用后生效。 */
@Serializable
@Entity(tableName = "agent_preference_rule")
data class AgentPreferenceRule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val content: String,
    val enabled: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

object AgentPreferenceRuleLimits {
    const val MAX_CONTENT_CHARS = 4000
    const val MAX_RULES = 100
}
