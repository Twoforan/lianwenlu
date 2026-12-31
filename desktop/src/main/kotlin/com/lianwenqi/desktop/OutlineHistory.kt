package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftOutline
import com.lianwenqi.sync.newId
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.Serializable

/** Versions contain only outlines. IDs delimit the optional copy of current text and summaries. */
@Serializable
internal data class OutlineSnapshot(
    val items: List<DraftOutline>,
    val templates: Map<String, OutlineTemplate>,
    val categories: List<String>
) {
    fun hasContent() = items.any { item ->
        item.title.trim() !in setOf("", "显示标签", "...", "…") || EditorOutlineFields(item).fields.any { it.second.isNotBlank() }
    }

    fun applyTo(meta: ShelfMeta) = meta.copy(outlineTemplates = templates, outlineCategoryOrder = categories,
        pendingOutlineRestore = this)
}

internal fun BookDraft.outlineSnapshot(meta: ShelfMeta) =
    OutlineSnapshot(outlines, meta.outlineTemplates, meta.outlineCategoryOrder)

internal data class OutlineSource(val snapshot: OutlineSnapshot, val original: Boolean = false, val version: OutlineVersion? = null) {
    val current get() = !original && version == null
    override fun toString(): String = when {
        original -> "原始大纲"
        version == null -> "当前大纲"
        else -> {
            val at = Instant.ofEpochMilli(version.savedAt).atZone(ZoneId.systemDefault())
            val time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").format(at)
            val type = when {
                version.revisionBackup -> "计划模式"
                version.volumeId == null -> "手动保存"
                else -> "卷压缩"
            }
            "$type · ${version.title.take(30)} · $time"
        }
    }
}

internal fun BookDraft.outlineSources(meta: ShelfMeta): List<OutlineSource> = buildList {
    add(OutlineSource(outlineSnapshot(meta)))
    meta.outlineHistory.original?.let { add(OutlineSource(it, original = true)) }
    meta.outlineHistory.versions.asReversed().forEach { add(OutlineSource(it.snapshot, version = it)) }
}

@Serializable
internal data class OutlineVersion(
    val title: String,
    val snapshot: OutlineSnapshot,
    val volumeId: String? = null,
    val volumeIds: List<String> = emptyList(),
    val chapterIds: List<String> = emptyList(),
    val id: String = newId(),
    val savedAt: Long = System.currentTimeMillis(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER) val revisionBackup: Boolean = false
) {
    fun copyRange(book: BookDraft): BookDraft {
        if (volumeId == null) return book
        val byVolume = book.volumes.associateBy { it.id }
        val byChapter = book.chapters.associateBy { it.id }
        val allowed = volumeIds.toSet()
        require(volumeIds.lastOrNull() == volumeId && volumeIds.all { it in byVolume } &&
            chapterIds.all { byChapter[it]?.volumeId in allowed }) {
            "该版本的卷或章节已删除或移出范围，请仅复制大纲，或选择其他版本。"
        }
        return book.copy(volumes = volumeIds.mapIndexed { order, id -> byVolume.getValue(id).copy(order = order) },
            chapters = chapterIds.mapIndexed { order, id -> byChapter.getValue(id).copy(order = order) })
    }
}

@Serializable
internal data class OutlineHistory(
    val original: OutlineSnapshot? = null,
    val versions: List<OutlineVersion> = emptyList(),
    val awaitingFirstBody: Boolean = false
) {
    fun saveManual(snapshot: OutlineSnapshot, name: String): OutlineHistory {
        val title = name.trim()
        require(title.length in 1..80) { "请填写 1 至 80 个字符的版本名称。" }
        require(snapshot.hasContent()) { "当前大纲为空。" }
        if (snapshot == (versions.lastOrNull()?.snapshot ?: original)) return this
        return copy(versions = versions + OutlineVersion(title, snapshot))
    }

    fun afterCompression(before: BookDraft, after: BookDraft, meta: ShelfMeta, volumeId: String): OutlineHistory {
        if (before.outlines == after.outlines) return this
        val index = after.volumes.indexOfFirst { it.id == volumeId }
        require(index >= 0) { "分卷已不存在，请重新选择。" }
        val volumes = after.volumes.take(index + 1).map { it.id }
        val included = volumes.toSet()
        val chapters = after.chapters.filter { it.volumeId in included }.map { it.id }
        return copy(versions = versions + OutlineVersion(after.volumes[index].title, after.outlineSnapshot(meta),
            volumeId, volumes, chapters))
    }

    fun delete(id: String): OutlineHistory {
        require(versions.count { it.id == id } == 1) { "历史版本已变化，请重新打开。" }
        return copy(versions = versions.filterNot { it.id == id })
    }

    /** Assign the same fresh ID to an item across every snapshot of a restored backup. */
    fun remap(ids: MutableMap<String, String>): OutlineHistory {
        fun mapped(id: String) = ids.getOrPut(id) { newId() }
        fun OutlineSnapshot.rekey() = copy(items = items.map { it.copy(id = mapped(it.id)) })
        return OutlineHistory(original?.rekey(), versions.map { version ->
            version.copy(id = newId(), snapshot = version.snapshot.rekey(), volumeId = version.volumeId?.let(::mapped),
                volumeIds = version.volumeIds.map(::mapped), chapterIds = version.chapterIds.map(::mapped))
        }, awaitingFirstBody)
    }
}

/** Import new items whole. Match the nth occurrence of a field by name for an existing item. */
internal data class OutlineAddition(
    val item: DraftOutline, val kind: Kind, val label: String, val before: String?, val after: String,
    val field: Int? = null, val target: Int? = null
) {
    enum class Kind { NEW, TITLE, FIELD, CATEGORY, TAG, PIN, UPDATE }
}

internal fun OutlineSnapshot.additionsFrom(source: OutlineSnapshot): List<OutlineAddition> = buildList {
    val existing = items.associateBy { it.id }
    for (item in source.items) {
        val previous = existing[item.id]
        if (previous == null) {
            add(OutlineAddition(item, OutlineAddition.Kind.NEW, "新增条目", null, item.preview()))
            continue
        }
        if (previous == item) continue
        val from = EditorOutlineFields(item)
        val old = EditorOutlineFields(previous)
        fun compare(kind: OutlineAddition.Kind, label: String, a: String, b: String) {
            if (a != b) add(OutlineAddition(item, kind, label, a, b))
        }
        fun flag(enabled: Boolean) = if (enabled) "开启" else "关闭"
        compare(OutlineAddition.Kind.TITLE, "标题", old.title, from.title)
        compare(OutlineAddition.Kind.CATEGORY, "分类", outlineCategory(previous.category), outlineCategory(item.category))
        compare(OutlineAddition.Kind.TAG, "标签", previous.tag, item.tag)
        compare(OutlineAddition.Kind.PIN, "常驻", flag(previous.pinned), flag(item.pinned))
        compare(OutlineAddition.Kind.UPDATE, "可更新", flag(previous.updatable), flag(item.updatable))
        val original = old.fields
        val indices = original.indices.groupBy { original[it].first }.mapValues { ArrayDeque(it.value) }
        from.fields.forEachIndexed { index, (name, text) ->
            val target = indices[name]?.removeFirstOrNull()
            if (text.isNotBlank() && (target == null || original[target].second != text)) {
                add(OutlineAddition(item, OutlineAddition.Kind.FIELD, name, target?.let { original[it].second }, text, index, target))
            }
        }
    }
}

internal fun OutlineSnapshot.merge(selected: List<OutlineAddition>, source: OutlineSnapshot): OutlineSnapshot {
    val choices = selected.groupBy { it.item.id }
    val updated = items.map { item ->
        val additions = choices[item.id] ?: return@map item
        val from = additions.first().item
        val fields = EditorOutlineFields(from)
        val kinds = additions.map { it.kind }.toSet()
        val original = EditorOutlineFields(item)
        val rows = original.fields.toMutableList()
        for (addition in additions) {
            val field = fields.fields[addition.field ?: continue]
            if (addition.target == null) rows.add(field) else rows[addition.target] = field
        }
        val origins = rows.indices.map { it.takeIf { index -> index in original.fields.indices } }
        val rename = OutlineAddition.Kind.TITLE in kinds
        item.copy(content = original.encode(if (rename) fields.title else original.title, rows, origins),
            title = if (rename) from.title else item.title,
            tag = if (OutlineAddition.Kind.TAG in kinds) from.tag else item.tag,
            category = if (OutlineAddition.Kind.CATEGORY in kinds) from.category else item.category,
            pinned = if (OutlineAddition.Kind.PIN in kinds) from.pinned else item.pinned,
            updatable = if (OutlineAddition.Kind.UPDATE in kinds) from.updatable else item.updatable)
    }
    val added = selected.filter { it.kind == OutlineAddition.Kind.NEW }.map { it.item }
    val merged = if (added.isEmpty()) updated else (updated + added).mapIndexed { index, item -> item.copy(order = index) }
    val extra = merged.map { it.category }.distinct().filterNot { it in categories || it in templates }
    return copy(items = merged, categories = categories + extra, templates = templates + source.templates.filterKeys { it in extra })
}
