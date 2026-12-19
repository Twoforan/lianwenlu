package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftVolume
import com.lianwenqi.sync.newId

/** Compare the three collections separately, even if an invalid edit reuses an ID for another kind. */
internal fun BookDraft.removalsTo(next: BookDraft): Set<String> = buildSet {
    fun <T> missing(before: List<T>, after: List<T>, key: (T) -> String) {
        val kept = after.mapTo(hashSetOf(), key)
        for (item in before) if (key(item) !in kept) add(key(item))
    }
    missing(volumes, next.volumes) { it.id }
    missing(chapters, next.chapters) { it.id }
    missing(outlines, next.outlines) { it.id }
}

internal fun BookDraft.removeVolume(id: String): BookDraft {
    require(volumes.any { it.id == id }) { "分卷已不存在。" }
    return copy(volumes = volumes.filterNot { it.id == id }, chapters = chapters.filterNot { it.volumeId == id })
}

internal fun BookDraft.orderVolumes(ids: List<String>): BookDraft {
    val existing = volumes.associateBy { it.id }
    require(ids.size == volumes.size && ids.toSet() == existing.keys) { "分卷已变化，请重新排序。" }
    return copy(volumes = ids.mapIndexed { i, id -> existing.getValue(id).copy(order = i) })
}

/** The list shown to the user is scoped to one volume. Other volumes keep their relative order. */
internal class ChapterBatch(val book: BookDraft, val volumeId: String?) {
    val items = book.chapters.filter { it.volumeId == volumeId }
    private val byId = items.associateBy { it.id }

    fun ordered(ids: List<String>): BookDraft {
        require(ids.size == items.size && ids.toSet() == byId.keys) { "章节已变化，请重新打开批量管理。" }
        if (ids == items.map { it.id }) return book
        val order = ids.iterator()
        return book.copy(chapters = book.chapters.mapIndexed { index, chapter ->
            val row = if (chapter.volumeId == volumeId) byId.getValue(order.next()) else chapter
            row.copy(order = index)
        })
    }

    fun selected(ordered: BookDraft, ids: Set<String>): List<DraftChapter> {
        require(ids.isNotEmpty() && byId.keys.containsAll(ids)) { "请选择本卷章节。" }
        return ordered.chapters.filter { it.id in ids }
    }

    fun move(ordered: BookDraft, ids: Set<String>, destination: String?, newVolume: DraftVolume? = null): BookDraft {
        val moving = selected(ordered, ids)
        val volumes = if (newVolume == null) ordered.volumes else ordered.volumes + newVolume
        require(destination != volumeId && (destination == null || volumes.any { it.id == destination })) { "请选择其他分卷。" }
        val all = ordered.chapters.filterNot { it.id in ids }.toMutableList()
        val last = all.indexOfLast { it.volumeId == destination }
        all.addAll(if (last < 0) all.size else last + 1, moving.map { it.copy(volumeId = destination) })
        return ordered.copy(volumes = volumes, chapters = all.mapIndexed { i, chapter -> chapter.copy(order = i) })
    }

    fun merge(ordered: BookDraft, ids: Set<String>): BookDraft {
        val chosen = selected(ordered, ids)
        require(chosen.size >= 2) { "请至少选择两章。" }
        fun combine(parts: Sequence<String>): String = buildString {
            for (part in parts) {
                if (part.isEmpty()) continue
                if (isNotEmpty()) append("\n\n")
                require(length + part.length <= EDITOR_LIMIT) { "合并后的正文或梗概超过 20 万字符，请减少所选章节。" }
                append(part)
            }
        }
        val first = chosen.first()
        val merged = first.copy(id = newId(),
            content = combine(chosen.asSequence().flatMap { sequenceOf(it.title, it.content) }),
            summary = combine(chosen.asSequence().map { it.summary }))
        return ordered.copy(chapters = ordered.chapters.mapNotNull {
            when (it.id) { first.id -> merged; in ids -> null; else -> it }
        })
    }

    fun renumber(ordered: BookDraft): BookDraft {
        require("%n" in ordered.chapterPrefix || "%N" in ordered.chapterPrefix) { "请先在书籍信息的章节前缀中设置 %n 或 %N。" }
        var number = 0
        return ordered.copy(chapters = ordered.chapters.map {
            if (it.volumeId == volumeId) it.copy(title = numberedTitle(ordered.chapterPrefix, ++number)) else it
        })
    }

    fun export(ordered: BookDraft, ids: Set<String>): BookDraft = ordered.copy(
        title = "${book.title}_所选章节", intro = "", volumes = emptyList(), outlines = emptyList(),
        chapters = selected(ordered, ids).map { it.copy(volumeId = null) }
    )
}
