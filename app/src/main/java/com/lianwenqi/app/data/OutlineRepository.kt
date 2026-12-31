package com.lianwenqi.app.data

import androidx.room.withTransaction
import com.lianwenqi.app.data.entity.OutlineItem
import kotlinx.coroutines.flow.Flow

/** 大纲领域：大纲条目（人设 / 世界观等分类标签下的内容） */
class OutlineRepository(private val db: AppDatabase) {
    private val outlineDao = db.outlineDao()

    fun observeOutline(bookId: Long): Flow<List<OutlineItem>> = outlineDao.observeByBook(bookId)

    suspend fun getOutline(bookId: Long): List<OutlineItem> = outlineDao.getByBook(bookId)

    /** F6：按范围快照读取真实条目；空列表直接返回，避免无意义的 IN () 查询 */
    suspend fun getByIds(ids: List<Long>): List<OutlineItem> {
        val distinct = ids.filter { it > 0 }.distinct()
        // 部分受支持的 Android SQLite 版本仍限制每次查询最多 999 个绑定参数。
        return distinct.chunked(900).flatMap { outlineDao.getByIds(it) }
    }

    suspend fun getById(id: Long): OutlineItem? = outlineDao.getById(id)

    suspend fun saveOutline(item: OutlineItem) {
        if (item.id == 0L) {
            outlineDao.insert(item)
        } else {
            updateOutline(item)
        }
    }

    suspend fun deleteOutline(id: Long) = outlineDao.deleteById(id)

    /** 多选删除在一个事务中完成，并校验条目归属，避免部分成功或跨书籍误删。 */
    suspend fun deleteOutlines(bookId: Long, ids: List<Long>) = db.withTransaction {
        val items = getByIds(ids)
        require(items.all { it.bookId == bookId }) { "所选大纲不属于当前书籍，请重新选择" }
        items.forEach { outlineDao.deleteById(it.id) }
    }

    /** 重新读取最新条目，只修改分类，保留选中后发生的正文与状态变化。 */
    suspend fun moveOutlines(bookId: Long, ids: List<Long>, category: String) = db.withTransaction {
        require(category.isNotBlank()) { "请选择目标分类" }
        val items = getByIds(ids)
        require(items.all { it.bookId == bookId }) { "所选大纲不属于当前书籍，请重新选择" }
        val now = System.currentTimeMillis()
        items.filter { it.category != category }.forEach { item ->
            outlineDao.update(item.copy(category = category, updatedAt = now))
        }
    }

    /** 删除某个分类标签下的全部条目 */
    suspend fun deleteOutlineByCategory(bookId: Long, category: String) =
        outlineDao.deleteByCategory(bookId, category)

    /** 重命名某个分类标签，并同步迁移该标签下的全部条目 */
    suspend fun renameOutlineCategory(bookId: Long, from: String, to: String) =
        outlineDao.renameCategory(bookId, from, to)

    /**
     * F6：一次确认中的大纲写入统一在一个事务里完成。
     * 任何异常都会整体回滚，不会留下「半条写入」。
     */
    suspend fun <T> inTransaction(block: suspend OutlineRepository.() -> T): T =
        db.withTransaction { block() }

    /** 走现有创建流程：数据库自增 id，绝不预先伪造 [OutlineItem.id] */
    suspend fun insertOutline(item: OutlineItem): Long = outlineDao.insert(item)

    suspend fun updateOutline(item: OutlineItem) = db.withTransaction {
        // An editor may still hold an old active row after a merge. Only the recovery path may unarchive it.
        if (item.archivedTo == null && outlineDao.getById(item.id)?.bookId == item.bookId) {
            outlineDao.update(item.copy(updatedAt = System.currentTimeMillis()))
        }
    }

    /** 设置条目是否参与卷梗概后的大纲更新 */
    suspend fun setOutlineUpdatable(id: Long, updatable: Boolean) =
        outlineDao.setUpdatable(id, updatable)

    /** 设置条目是否常驻化 */
    suspend fun setOutlinePinned(id: Long, pinned: Boolean) =
        outlineDao.setPinned(id, pinned)

    /** 整类批量切换「可更新」 */
    suspend fun setCategoryUpdatable(bookId: Long, category: String, updatable: Boolean) =
        outlineDao.setUpdatableByCategory(bookId, category, updatable)

    /** 整类批量切换「常驻化」 */
    suspend fun setCategoryPinned(bookId: Long, category: String, pinned: Boolean) =
        outlineDao.setPinnedByCategory(bookId, category, pinned)

    suspend fun deleteOutlineById(id: Long) = outlineDao.deleteById(id)

    /**
     * F6：在一个事务里执行一次确认的全部写入。
     *
     * 先重新读取目标并按 expectedUpdatedAt / 内容指纹做条件校验，
     * 冲突项只返回冲突结果、不覆盖；ADD 走数据库自增，
     * 不整表替换、不根据标题批量覆盖同名条目。
     */
    suspend fun applyOutlineWrites(
        bookId: Long,
        commands: List<OutlineWriteCommand>
    ): List<OutlineWriteOutcome> = db.withTransaction {
        if (commands.isEmpty()) return@withTransaction emptyList()
        val targetIds = commands.mapNotNull { it.targetOutlineItemId }.distinct()
        val current = getByIds(targetIds).associateBy { it.id }
        val nextSortOrder = if (commands.any { it.operation == "ADD" }) {
            (outlineDao.getByBook(bookId).maxOfOrNull { it.sortOrder } ?: -1) + 1
        } else 0
        val now = System.currentTimeMillis()
        val plans = OutlineWritePlanner.plan(bookId, commands, current, nextSortOrder, now)
        plans.map { plan ->
            try {
                when (plan) {
                    is OutlineWritePlanner.Plan.Unchanged -> OutlineWriteOutcome.Unchanged(plan.suggestionId)

                    is OutlineWritePlanner.Plan.Add -> {
                        val id = outlineDao.insert(plan.item)
                        OutlineWriteOutcome.Applied(
                            plan.suggestionId,
                            "ADD",
                            id,
                            plan.item.content
                        )
                    }

                    is OutlineWritePlanner.Plan.Update -> {
                        outlineDao.update(plan.next)
                        OutlineWriteOutcome.Applied(
                            plan.suggestionId,
                            "UPDATE",
                            plan.next.id,
                            plan.next.content
                        )
                    }

                    is OutlineWritePlanner.Plan.Delete -> {
                        outlineDao.deleteById(plan.current.id)
                        OutlineWriteOutcome.Applied(
                            plan.suggestionId,
                            "DELETE",
                            plan.current.id,
                            ""
                        )
                    }

                    is OutlineWritePlanner.Plan.Conflict -> OutlineWriteOutcome.Conflict(
                        plan.suggestionId,
                        plan.message,
                        plan.currentContent
                    )

                    is OutlineWritePlanner.Plan.Invalid -> OutlineWriteOutcome.Invalid(
                        plan.suggestionId,
                        plan.message
                    )
                }
            } catch (t: Throwable) {
                OutlineWriteOutcome.Failed(
                    plan.suggestionId,
                    t.message ?: "写入大纲失败"
                )
            }
        }
    }
}
