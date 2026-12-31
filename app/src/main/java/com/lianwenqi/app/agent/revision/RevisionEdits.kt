package com.lianwenqi.app.agent.revision

import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.agent.data.entity.AgentWritePermissionPolicy
import kotlinx.serialization.Serializable

@Serializable
internal data class Proposal(
    val ops: List<Change>, val before: List<OutlineItem>, val result: OutlineItem,
    val risk: Boolean, val anchor: Long? = null, val warning: String = ""
) {
    val archived get() = before.filter { it.id != result.id || result.archivedTo != null }
    val evidence get() = ops.flatMap { it.evidence }.distinct()
    val label get() = ops.joinToString("、") { when (it.op) {
        "ADD" -> "新增"; "UPDATE" -> "修改"; "MERGE" -> "合并"; "MOVE" -> "移动"
        "REORDER" -> "排序"; "RENAME" -> "改名"; else -> "移入回收站（可恢复）"
    } }
}

@Serializable
internal data class Review(
    val proposals: List<Proposal>, val conflicts: List<Dispute>, val revision: Int = 1,
    val applied: Set<Int> = emptySet(), val rejected: Set<Int> = emptySet(), val receipts: List<String> = emptyList(),
    val discarded: Boolean = false, val commits: List<String> = emptyList(),
    val decisions: List<String> = emptyList()
) {
    val pending get() = proposals.indices.filterNot { it in applied || it in rejected || discarded }
    val status get() = when {
        discarded -> "已放弃剩余草案"
        pending.isEmpty() && conflicts.isEmpty() && applied.isEmpty() && rejected.isEmpty() && decisions.isEmpty() -> "已核对，无需更新"
        pending.isEmpty() && conflicts.isEmpty() -> "审核完成"
        applied.isNotEmpty() -> "部分已写入"
        else -> "待审核，尚未写入"
    }
}

@Serializable
internal data class Selection(val revision: Int, val selected: Set<Int>, val explicit: Set<Int>)
internal data class Approval(val review: Review, val selected: Set<Int>, val explicit: Set<Int>)
internal data class WriteSet(val before: List<OutlineItem>, val after: List<OutlineItem>, val adds: List<OutlineItem>)

internal object RevisionEdits {
    private val protected = Regex("备注|规划|未来|伏笔|计划|作者|待定")

    // 范围外和回收站的旧字段可能无法无损解码；仍保留标题用于排重，不暴露其内容。
    private fun namesOf(item: OutlineItem): Set<String> {
        val aliases = try { item.aliases() } catch (_: IllegalArgumentException) { emptyList() }
        return (aliases + item.title).mapTo(mutableSetOf(), ::normalized).filterTo(mutableSetOf()) { it.isNotEmpty() }
    }

    fun review(input: RevisionInput, responses: List<RevisionResponse>, all: List<OutlineItem>, mergeSources: Boolean = true): Review {
        val rows = input.items.associateBy { it.id }
        val changes = responses.flatMap { it.changes }
        val conflicts = responses.flatMap { it.conflicts }.toMutableList()
        val grouped = changes.groupBy { it.targetId }
        val targets = grouped.keys.filterNotNull().toSet()
        val sources = changes.flatMap { it.sourceIds }
        require(sources.distinct().size == sources.size && sources.none(targets::contains)) { "合并源重复、成环或被再次操作" }
        val anchors = changes.mapNotNull { it.afterId }
        val moves = changes.filter { it.op in listOf("MOVE", "REORDER", "ARCHIVE", "DELETE") }.map { it.targetId }.toSet()
        require(anchors.none { it in moves || it in sources }) { "排序锚点存在循环或将失效" }
        val disputed = conflicts.flatMap { it.candidateIds }.toSet()
        val names = all.flatMapTo(mutableSetOf(), ::namesOf)
        val proposals = mutableListOf<Proposal>()
        for (c in grouped[null].orEmpty()) {
            val name = requireNotNull(c.title).trim()
            if (normalized(name).isBlank() || !names.add(normalized(name))) {
                conflicts += Dispute(emptyList(), "“$name”与本书或本批条目重名，请核对范围和身份", c.evidence)
                continue
            }
            val content = encodeOutlineFields(listOf(OUTLINE_HEAD_LABEL to name) + c.fields.map { it.name to it.value })
            proposals += Proposal(listOf(c), emptyList(), OutlineItem(bookId = input.scope.bookId,
                category = requireNotNull(c.category), title = name, content = content, updatedAt = 0),
                c.fields.any { protected.containsMatchIn(it.name) })
        }
        for ((id, ops) in grouped) {
            if (id == null) continue
            val old = rows.getValue(id)
            val before = listOf(old) + ops.flatMap { it.sourceIds }.map(rows::getValue)
            if (before.any { it.id in disputed }) {
                conflicts += Dispute(before.map { it.id }, "涉及未解决争议，已保留原条目", ops.flatMap { it.evidence }); continue
            }
            val deleting = ops.any { it.op == "ARCHIVE" || it.op == "DELETE" }
            require(!deleting || ops.size == 1) { "条目 #$id 同时移除与修改" }
            val keys = ops.flatMap { it.set.map(Patch::fieldId) + it.removeFieldIds }
            require(keys.distinct() == keys && ops.count { it.title != null } <= 1 &&
                ops.count { it.op in setOf("MOVE", "REORDER") } <= 1 && ops.count { it.op == "MERGE" } <= 1) { "条目 #$id 存在互斥修改" }
            val move = ops.firstOrNull { it.op == "MOVE" || it.op == "REORDER" }
            val title = ops.firstNotNullOfOrNull { it.title }?.trim() ?: old.title
            val patch = ops.flatMap { it.set }.associate { it.fieldId to it.value }
            val removed = ops.flatMap { it.removeFieldIds }.toSet()
            val fields = old.revisionFields().mapIndexedNotNull { index, pair ->
                val key = "f$index"
                when {
                    key in removed -> null
                    pair.first == OUTLINE_HEAD_LABEL && title != old.title -> pair.first to title
                    else -> pair.first to (patch[key] ?: pair.second)
                }
            }.toMutableList()
            ops.flatMap { it.addFields }.forEach { f -> if (f.name to f.value !in fields) fields += f.name to f.value }
            if (title != old.title && fields.none { it.first == OUTLINE_HEAD_LABEL }) fields.add(0, OUTLINE_HEAD_LABEL to title)
            val aliases = ops.flatMap { it.aliases } + listOfNotNull(old.title.takeIf { it != title })
            aliases.distinct().filterNot { it in old.aliases() || it == title }.forEach { fields += "别名" to it }
            val content = if (fields == old.revisionFields()) old.content else encodeOutlineFields(fields)
            val result = old.copy(title = title, content = content, category = move?.toCategory ?: old.category,
                archivedTo = if (deleting) 0L else null)
            if (result == old && before.size == 1 && move?.afterId == null) continue
            val risky = deleting || move != null || keys.isNotEmpty() || old.pinned || old.category in input.pinned || title != old.title ||
                before.size > 1 || ops.any { c -> c.addFields.any { protected.containsMatchIn(it.name) } } ||
                protected.containsMatchIn(old.title)
            val proposal = Proposal(ops, before, result, risky, move?.afterId)
            proposals += if (before.size == 1 || !mergeSources) proposal else merge(proposal, old.id)
        }
        return Review(proposals, conflicts)
    }

    /** A dispute has no executable defaults. Only a user's local edit can create a new high-risk group. */
    fun resolve(input: RevisionInput, review: Review, index: Int, edited: OutlineItem?): Review {
        require(!review.discarded)
        val conflict = review.conflicts[index]
        val remaining = review.conflicts.filterIndexed { i, _ -> i != index }
        val next = review.copy(revision = review.revision + 1, conflicts = remaining)
        if (edited == null) return next.copy(decisions = next.decisions + "保留原文：" + conflict.reason)
        require(edited.bookId == input.scope.bookId && edited.title.isNotBlank() && edited.title.length <= 200)
        require(edited.content.length <= 300000 && edited.archivedTo == null)
        require(conflict.evidence.isNotEmpty()) { "缺少可用证据" }
        val old = if (edited.id == 0L) null else input.items.first { it.id == edited.id }
        val fields = edited.revisionFields().toMutableList()
        require(fields.firstOrNull() == (OUTLINE_HEAD_LABEL to edited.title) && fields.drop(1).none { it.first == OUTLINE_HEAD_LABEL })
        val reason = "人工处理争议：" + conflict.reason
        val proposal = if (old == null) {
            require(edited.category in input.additions && fields.drop(1).any { it.second.isNotBlank() }) { "请选择允许新增的分类并填写内容" }
            val add = Change("ADD", category = edited.category, title = edited.title, reason = reason, evidence = conflict.evidence)
            val row = OutlineItem(bookId = input.scope.bookId, category = edited.category, title = edited.title,
                content = edited.content, updatedAt = 0)
            Proposal(listOf(add), emptyList(), row, risk = true)
        } else {
            require(old.id in conflict.candidateIds && input.editable(old)) { "该条目不在允许修改的范围" }
            require(remaining.none { old.id in it.candidateIds }) { "此条目还涉及其他争议，请先核对" }
            require(review.proposals.withIndex().none { (i, p) -> i !in review.rejected && p.before.any { it.id == old.id } }) { "此条目已有建议" }
            if (edited.title != old.title && ("别名" to old.title) !in fields) fields += "别名" to old.title
            require(old.revisionFields() != fields || edited.title != old.title) { "未修改内容，请直接选择保留原文" }
            val update = Change("UPDATE", old.id, reason = reason, evidence = conflict.evidence)
            Proposal(listOf(update), listOf(old), old.copy(title = edited.title, content = encodeOutlineFields(fields)), risk = true)
        }
        return next.copy(proposals = next.proposals + proposal, decisions = next.decisions + "人工建议：" + edited.title)
    }

    /** Changing the primary keeps all source-specific fields, including contradictory values for explicit review. */
    fun merge(base: Proposal, primary: Long): Proposal {
        val target = base.before.first { it.id == primary }
        val rows = base.before.map { if (it.id == base.result.id) base.result else it }
        val main = rows.first { it.id == primary }
        val fields = main.revisionFields().toMutableList()
        val warnings = mutableSetOf<String>()
        for (other in rows.filterNot { it.id == primary }) {
            if (other.title != main.title && "别名" to other.title !in fields) fields += "别名" to other.title
            for (pair in other.revisionFields()) {
                if (pair.first == OUTLINE_HEAD_LABEL || pair in fields) continue
                if (fields.any { it.first == pair.first }) warnings += pair.first
                fields += pair
            }
        }
        return base.copy(result = target.copy(content = encodeOutlineFields(fields), title = main.title,
            category = if (base.ops.any { it.toCategory != null }) base.result.category else target.category),
            warning = if (warnings.isEmpty()) "" else "以下字段存在不同值，已并列保留，请核对：${warnings.joinToString()}")
    }

    fun simulate(input: RevisionInput, approval: Approval, current: List<OutlineItem>, archived: List<OutlineItem>): WriteSet {
        val review = approval.review
        require(approval.selected.isNotEmpty() && review.pending.containsAll(approval.selected)) { "清单已变化，请重新选择" }
        val proposals = approval.selected.sorted().map { i ->
            val p = review.proposals[i]
            require(i in approval.explicit || (!p.risk && input.policy in setOf(AgentWritePermissionPolicy.BATCH_CONFIRM,
                AgentWritePermissionPolicy.AUTO_ALLOW_NORMAL))) { "需逐项确认：${p.result.title}" }
            p
        }
        val originals = input.items.associateBy { it.id }
        val live = current.associateBy { it.id }
        val changed = mutableMapOf<Long, OutlineItem>()
        val archiveIds = proposals.flatMap { it.archived }.mapTo(mutableSetOf()) { it.id }
        require(archived.none { it.archivedTo in archiveIds }) { "存在关联的历史归档，请先恢复或撤销原合并" }
        val additions = mutableListOf<OutlineItem>()
        val names = (current + archived).flatMapTo(mutableSetOf(), ::namesOf)
        for (p in proposals) {
            val item = p.result
            require(item.bookId == input.scope.bookId && item.title.isNotBlank() && item.title.length <= 200 &&
                item.content.toByteArray().size <= 1_000_000) { "标题为空或条目过大" }
            p.before.forEach { old ->
                require(old == originals[old.id] && live[old.id] == old && input.editable(old)) { "“${old.title}”已变化或不在授权范围，请重新分析" }
            }
            p.evidence.filter { it.startsWith("o") }.forEach { key ->
                val id = key.drop(1).toLong(); require(live[id] == originals[id]) { "证据 $key 已变化" }
            }
            val priorNames = p.before.flatMapTo(mutableSetOf(), ::namesOf)
            val newNames = namesOf(item) - priorNames
            require(newNames.none { it in names }) { "“${item.title}”的名称或别名重复，请核对身份与范围" }
            names += newNames
            if (p.before.isEmpty()) {
                require(item.id == 0L && item.category in input.additions && normalized(item.title).isNotEmpty()) { "不允许新增：${item.title}" }
                additions += item
            } else {
                val old = p.before.first { it.id == item.id }
                require(old.category == item.category || item.category in input.destinations)
                if (normalized(old.title) != normalized(item.title)) {
                    require(normalized(item.title).isNotBlank()) { "请填写有效标题" }
                }
                require(changed.put(item.id, item) == null)
                p.before.filterNot { it.id == item.id }.forEach { require(changed.put(it.id, it.copy(archivedTo = item.id)) == null) }
            }
        }
        val moving = proposals.filter { p -> p.anchor != null || p.before.any { it.id == p.result.id && it.category != p.result.category } }
        val ordered = current.filterNot { it.id in archiveIds || moving.any { p -> p.result.id == it.id } }.toMutableList()
        for (p in moving.asReversed()) {
            val pos = p.anchor?.let { id ->
                require(live[id] == originals[id] && live[id]?.category == p.result.category) { "排序锚点 #$id 已变化" }
                val index = ordered.indexOfFirst { it.id == id }; require(index >= 0) { "排序锚点失效" }; index + 1
            } ?: (ordered.indexOfLast { it.category == p.result.category } + 1).takeIf { it > 0 } ?: ordered.size
            ordered.add(pos, p.result)
        }
        if (moving.isNotEmpty()) {
            val destinations = moving.map { it.result.category }.toSet()
            ordered.filter { it.category in destinations }.groupBy { it.category }.values.forEach { group ->
                val slots = group.map { it.sortOrder }.sorted()
                var previous = Long.MIN_VALUE
                group.forEachIndexed { i, item ->
                    val next = maxOf(previous + 1, slots[i].toLong()); previous = next
                    if (next != item.sortOrder.toLong()) {
                        val old = originals[item.id]
                        require(next <= Int.MAX_VALUE && old != null && old == live[item.id] && input.editable(old)) { "排序涉及未授权或已变化的大纲，请调整范围" }
                        changed[item.id] = (changed[item.id] ?: item).copy(sortOrder = next.toInt())
                    }
                }
            }
        }
        val after = changed.values.filter { it != live[it.id] }
        require(after.isNotEmpty() || additions.isNotEmpty()) { "没有实际变更" }
        val start = ordered.maxOfOrNull { changed[it.id]?.sortOrder ?: it.sortOrder }?.toLong() ?: -1L
        require(start + additions.size <= Int.MAX_VALUE)
        return WriteSet(after.map { live.getValue(it.id) }, after, additions.mapIndexed { i, row -> row.copy(sortOrder = (start + i + 1).toInt()) })
    }
}
