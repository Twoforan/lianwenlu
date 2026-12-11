package com.lianwenqi.app.agent.rules

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AgentPreferenceRuleDao {
    @Query("SELECT * FROM agent_preference_rule ORDER BY id ASC")
    fun observeAll(): Flow<List<AgentPreferenceRule>>

    @Query("SELECT * FROM agent_preference_rule ORDER BY id ASC")
    suspend fun all(): List<AgentPreferenceRule>

    @Query("SELECT * FROM agent_preference_rule WHERE enabled = 1 ORDER BY id ASC")
    suspend fun enabled(): List<AgentPreferenceRule>

    @Query("SELECT * FROM agent_preference_rule WHERE id = :id")
    suspend fun get(id: Long): AgentPreferenceRule?

    @Query("SELECT * FROM agent_preference_rule WHERE id IN (:ids) ORDER BY id ASC")
    suspend fun getByIds(ids: List<Long>): List<AgentPreferenceRule>

    @Query("SELECT COUNT(*) FROM agent_preference_rule")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM agent_preference_rule WHERE content = :content")
    suspend fun countByContent(content: String): Int

    @Insert
    suspend fun insert(rule: AgentPreferenceRule): Long

    @Query("UPDATE agent_preference_rule SET name = :name, content = :content, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateContent(id: Long, name: String, content: String, updatedAt: Long): Int

    @Query("UPDATE agent_preference_rule SET enabled = :enabled, updatedAt = :updatedAt WHERE id IN (:ids)")
    suspend fun setEnabled(ids: List<Long>, enabled: Boolean, updatedAt: Long): Int

    @Query("DELETE FROM agent_preference_rule WHERE id IN (:ids)")
    suspend fun delete(ids: List<Long>): Int
}
