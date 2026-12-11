package com.lianwenqi.app.agent.rules

import androidx.room.withTransaction
import com.lianwenqi.app.data.AppDatabase
import kotlinx.coroutines.flow.Flow

/** 规则数量检查、存在性检查和修改共享事务，防止并发写入越界或部分更新。 */
class AgentPreferenceRuleRepository(private val db: AppDatabase) {
    private val dao = db.agentPreferenceRuleDao()

    fun observeAll(): Flow<List<AgentPreferenceRule>> = dao.observeAll()

    suspend fun all(): List<AgentPreferenceRule> = dao.all()

    suspend fun enabled(): List<AgentPreferenceRule> = dao.enabled()

    suspend fun get(id: Long): AgentPreferenceRule? = dao.get(id)

    /** name 未提供时兼容 Agent 自动新增；用户填写的名称必须非空。 */
    suspend fun create(content: String, enabled: Boolean = false, name: String? = null): Long {
        val normalized = validateContent(content)
        val normalizedName = name?.let(::validateName).orEmpty()
        return db.withTransaction {
            require(dao.countByContent(normalized) == 0) { "相同内容的规则已存在，请编辑或启用已有规则" }
            require(dao.count() < AgentPreferenceRuleLimits.MAX_RULES) {
                "规则最多保存 ${AgentPreferenceRuleLimits.MAX_RULES} 条，请先删除不需要的规则"
            }
            val now = System.currentTimeMillis()
            dao.insert(AgentPreferenceRule(
                content = normalized, enabled = enabled, createdAt = now, updatedAt = now, name = normalizedName
            ))
        }
    }

    /** 名称与正文原子保存；未提供名称时保留原名称，始终保留启用状态及创建时间。 */
    suspend fun update(id: Long, content: String, name: String? = null) {
        val normalized = validateContent(content)
        val normalizedName = name?.let(::validateName)
        db.withTransaction {
            val current = requireNotNull(dao.get(id)) { "规则不存在或已被删除（#$id）" }
            require(normalized == current.content || dao.countByContent(normalized) == 0) {
                "相同内容的规则已存在，请编辑或启用已有规则"
            }
            check(dao.updateContent(id, normalizedName ?: current.name, normalized, nextUpdatedAt(current.updatedAt)) == 1) {
                "规则更新失败，请刷新后重试"
            }
        }
    }

    suspend fun setEnabled(ids: List<Long>, enabled: Boolean) {
        if (ids.isEmpty()) return
        db.withTransaction {
            val targets = requireTargets(ids)
            val updatedAt = nextUpdatedAt(targets.maxOf { it.updatedAt })
            check(dao.setEnabled(targets.map { it.id }, enabled, updatedAt) == targets.size) {
                "规则状态保存失败，请刷新后重试"
            }
        }
    }

    suspend fun delete(ids: List<Long>) {
        if (ids.isEmpty()) return
        db.withTransaction {
            val targets = requireTargets(ids)
            check(dao.delete(targets.map { it.id }) == targets.size) {
                "规则删除失败，请刷新后重试"
            }
        }
    }

    private suspend fun requireTargets(ids: List<Long>): List<AgentPreferenceRule> {
        val uniqueIds = ids.distinct()
        val targets = dao.getByIds(uniqueIds)
        val foundIds = targets.mapTo(mutableSetOf()) { it.id }
        val missing = uniqueIds.filterNot { it in foundIds }
        require(missing.isEmpty()) { "规则不存在或已被删除：${missing.joinToString { "#$it" }}" }
        return targets
    }

    private fun validateName(name: String): String {
        val normalized = name.trim()
        require(normalized.isNotBlank()) { "规则名称不能为空" }
        require(name.length <= AgentPreferenceRuleLimits.MAX_NAME_CHARS) {
            "规则名称最多 ${AgentPreferenceRuleLimits.MAX_NAME_CHARS} 字"
        }
        require(normalized.none { it.isISOControl() || it == '\u2028' || it == '\u2029' }) {
            "规则名称不能包含换行或控制字符"
        }
        return normalized
    }

    private fun validateContent(content: String): String {
        require(content.isNotBlank()) { "规则内容不能为空" }
        require(content.length <= AgentPreferenceRuleLimits.MAX_CONTENT_CHARS) {
            "每条规则最多 ${AgentPreferenceRuleLimits.MAX_CONTENT_CHARS} 字"
        }
        return content.trim()
    }

    private fun nextUpdatedAt(previous: Long): Long {
        check(previous < Long.MAX_VALUE) { "规则更新时间超出范围" }
        return maxOf(System.currentTimeMillis(), previous + 1)
    }
}
