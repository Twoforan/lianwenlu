package com.lianwenqi.app.data

import androidx.room.withTransaction
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.outlineCategoryLabel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** 以条目 id 建立关联，同名、改名和换分类都不能把两个人物串起来。 */
internal data class OutlineEdit(
    val source: OutlineItem,
    val kind: Kind,
    val label: String,
    val before: String?,
    val after: String,
    val field: String? = null
) {
    enum class Kind { ADD, TEXT, FIELD, CATEGORY, TAG, PIN, UPDATE }
}

private fun OutlineItem.structured(): List<Pair<String, String>>? {
    if (!isStructuredOutlineContent(content)) return null
    val fields = decodeOutlineFields(content)
    // 老格式和重复字段作为完整正文处理，避免按字段名合并时吞掉同名字段。
    return fields.takeIf { it.firstOrNull()?.first == OUTLINE_HEAD_LABEL && it.distinctBy { f -> f.first }.size == it.size }
}

internal fun outlineEdits(target: OutlineSnapshot, source: OutlineSnapshot): List<OutlineEdit> = buildList {
    val byId = target.items.associateBy { it.id }
    source.items.forEach { item ->
        val old = byId[item.id]
        if (old == null) {
            add(OutlineEdit(item, OutlineEdit.Kind.ADD, "新增条目", null, item.readableText()))
            return@forEach
        }
        fun changed(kind: OutlineEdit.Kind, label: String, a: String?, b: String) {
            if (a != b) add(OutlineEdit(item, kind, label, a, b))
        }
        if (old.category != item.category) {
            add(OutlineEdit(item, OutlineEdit.Kind.CATEGORY, "分类", outlineCategoryLabel(old.category), outlineCategoryLabel(item.category)))
        }
        changed(OutlineEdit.Kind.TAG, "标签", old.tag, item.tag)
        fun flag(value: Boolean) = if (value) "开启" else "关闭"
        changed(OutlineEdit.Kind.PIN, "常驻化", flag(old.pinned), flag(item.pinned))
        changed(OutlineEdit.Kind.UPDATE, "可更新", flag(old.updatable), flag(item.updatable))
        if (old.content == item.content && old.title == item.title) return@forEach
        val before = old.structured()?.toMap()
        val after = item.structured()
        if (before == null || after == null) {
            add(OutlineEdit(item, OutlineEdit.Kind.TEXT, "标题与内容", old.readableText(), item.readableText()))
        } else {
            after.forEach { (name, value) ->
                if (before[name] != value) add(OutlineEdit(item, OutlineEdit.Kind.FIELD, name, before[name], value, name))
            }
        }
    }
}

internal fun OutlineItem.readableText(): String = outlineFieldsForDisplay(title, content)
    .joinToString("\n") { (field, value) -> if (field == OUTLINE_HEAD_LABEL) value else "$field　$value" }

/** 只接受显式勾选的修改。没有勾选的字段、目标独有条目和分类均保留。 */
internal fun mergeOutlineEdits(target: OutlineSnapshot, source: OutlineSnapshot, selected: List<OutlineEdit>): OutlineSnapshot {
    require(selected.isNotEmpty()) { "请选择要补入的内容" }
    val items = target.items.associateByTo(linkedMapOf()) { it.id }
    var nextOrder = (target.items.maxOfOrNull { it.sortOrder } ?: -1) + 1
    selected.groupBy { it.source.id }.forEach { (id, edits) ->
        val from = edits.first().source
        if (edits.any { it.kind == OutlineEdit.Kind.ADD }) {
            require(id !in items)
            items[id] = from.copy(sortOrder = nextOrder++)
        } else {
            var item = items.getValue(id)
            val changes = edits.filter { it.kind == OutlineEdit.Kind.FIELD }
            if (changes.isNotEmpty()) {
                val fields = requireNotNull(item.structured()).toMap(linkedMapOf())
                changes.forEach { fields[requireNotNull(it.field)] = it.after }
                item = item.copy(
                    content = encodeOutlineFields(fields.toList()),
                    title = if (changes.any { it.field == OUTLINE_HEAD_LABEL }) from.title else item.title
                )
            }
            edits.forEach { edit ->
                item = when (edit.kind) {
                    OutlineEdit.Kind.TEXT -> item.copy(title = from.title, content = from.content)
                    OutlineEdit.Kind.CATEGORY -> item.copy(category = from.category)
                    OutlineEdit.Kind.TAG -> item.copy(tag = from.tag)
                    OutlineEdit.Kind.PIN -> item.copy(pinned = from.pinned)
                    OutlineEdit.Kind.UPDATE -> item.copy(updatable = from.updatable)
                    else -> item
                }
            }
            items[id] = item
        }
    }
    val added = items.values.map { it.category }.distinct().filterNot { it in target.categories }
    return target.copy(
        items = items.values.toList(), categories = target.categories + added,
        fields = target.fields + source.fields.filterKeys { it in added },
        pinned = target.pinned + source.pinned.filter { it in added }
    )
}

internal class OutlineVersionEdits(private val db: AppDatabase, private val prefs: Prefs) {
    private val versions = OutlineVersionRepository(db, prefs)

    /** 复核预览，避免在等待用户确认的期间用旧视图覆盖后台写入。 */
    suspend fun restoreCurrent(bookId: Long, versionId: Long, expected: OutlineSnapshot) = withContext(NonCancellable) {
        val dao = db.outlineDao()
        var prefsChanged = false
        try {
            db.withTransaction {
                val target = versions.load(bookId, versionId)
                val current = versions.snapshot(bookId)
                check(current.sameOutline(expected)) { "当前大纲已变动，请重新对比后再恢复" }
                val now = System.currentTimeMillis()
                // 保留原条目 id，避免已选大纲和其他版本失去关联。跨书冲突让事务回滚。
                require(target.items.all { it.bookId == bookId && it.id > 0 }) { "版本条目归属异常" }
                dao.deleteActive(bookId)
                val archived = dao.archived(bookId).associateBy { it.id }
                target.items.forEach {
                    val restored = it.copy(updatedAt = now, archivedTo = null)
                    if (it.id in archived) dao.update(restored) else dao.insert(restored)
                }
                dao.detachArchived(bookId)
                prefs.replaceOutlinePrefs(bookId, target)
                prefsChanged = true
            }
        } catch (error: Throwable) {
            if (prefsChanged) prefs.replaceOutlinePrefs(bookId, expected)
            throw error
        }
    }
}
