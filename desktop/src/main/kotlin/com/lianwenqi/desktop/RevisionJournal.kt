package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftOutline
import com.lianwenqi.sync.newId
import java.security.MessageDigest
import java.util.HexFormat
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Two files constitute a desktop book. An atomic draft move is the commit point for journal writes. */
@Serializable
internal data class PendingRevision(
    val bookId: String, val previous: ShelfMeta, val before: String, val after: String
) {
    fun recover(stored: ShelfState, books: Map<String, BookDraft>): ShelfState {
        // A missing manuscript may have been moved to backups during a later shelf deletion.
        val resolved = when (books[bookId]?.outlineDigest()) {
            null -> stored.books
            after -> stored.books
            before -> stored.books + (bookId to previous)
            else -> error("无法匹配中断写入的大纲，请核对书库。")
        }
        return stored.copy(books = resolved, pendingRevision = null)
    }
}

internal fun BookDraft.outlineDigest(): String = HexFormat.of().formatHex(
    MessageDigest.getInstance("SHA-256").digest(Json.encodeToString(outlines).toByteArray())
)

/** Only affected records are compared during undo, including the destination of each merge. */
@Serializable
internal data class RevisionCommit(
    val taskId: String, val revision: Int, val selected: Set<Int>, val title: String,
    val before: List<DraftOutline>, val after: List<DraftOutline>, val archivedTo: Map<String, String?>,
    val id: String = newId(), val savedAt: Long = System.currentTimeMillis(), val undone: Boolean = false
)

/** Archived rows keep their original sync UUID, outside the active, LAN-visible BookDraft. */
@Serializable
internal data class RevisionJournal(
    val archived: List<DraftOutline> = emptyList(), val archivedTo: Map<String, String?> = emptyMap(),
    val batches: List<RevisionCommit> = emptyList()
) {
    fun find(taskId: String, revision: Int) = batches.singleOrNull { it.taskId == taskId && it.revision == revision }

    fun checkArchives(book: BookDraft) {
        if (archived.isEmpty() && archivedTo.isEmpty()) return
        val active = book.outlines.mapTo(hashSetOf()) { it.id }
        require(archived.size == archivedTo.size && archived.all { it.id in archivedTo && it.id !in active } &&
            archivedTo.values.all { it == null || it in active }) { "归档与有效大纲的标识或合并关系异常。" }
        // Validate archived records independently of the size of the active manuscript.
        archived.chunked(20_000).forEach { rows ->
            BookDraft(id = book.id, title = book.title, outlines = rows).validated()
        }
        require(archived.map { it.id }.toSet().size == archived.size &&
            book.chapters.none { it.id in archivedTo } && book.volumes.none { it.id in archivedTo }) { "归档标识重复。" }
    }

    fun withoutApprovals() = copy(batches = emptyList())

    // A copy gets a new identity and its own recycle bin. No authorization or undo key crosses books.
    fun remapArchives(ids: MutableMap<String, String>): RevisionJournal {
        val rows = archived.map { it.copy(id = ids.getOrPut(it.id) { newId() }) }
        return RevisionJournal(rows, archivedTo.entries.associate { (id, main) ->
            ids.getValue(id) to main?.let { ids.getValue(it) }
        })
    }

    fun afterEditorChange(book: BookDraft, history: OutlineHistory, restore: OutlineSnapshot?): RevisionJournal {
        if (archived.isEmpty()) return this
        val active = book.outlines.mapTo(hashSetOf()) { it.id }
        val recovered = archivedTo.keys.intersect(active)
        if (recovered.isNotEmpty()) {
            // A user restoring a historical version may deliberately make an archived UUID active.
            check(restore != null && (history.original == restore || history.versions.any { it.snapshot == restore }) &&
                book.copy(outlines = restore.items).canonical().outlines == book.outlines) {
                "大纲含已归档的标识，请先从回收站还原。"
            }
        }
        return copy(archived = archived.filterNot { it.id in recovered },
            archivedTo = (archivedTo - recovered).mapValues { (_, main) -> main?.takeIf { it in active } })
    }
}

internal fun Library.commitRevision(
    expected: BookDraft, next: BookDraft, taskId: String, revision: Int, archivedTo: Map<String, String?>,
    title: String, selected: Set<Int> = emptySet()
): String = synchronized(this) {
    requireOpen()
    require(taskId.isNotBlank() && revision > 0)
    val journal = shelfData.meta(expected.id).revisionJournal
    journal.find(taskId, revision)?.let {
        require(it.selected == selected) { "该清单已提交，请重新打开。" }
        return@synchronized it.id
    }
    val before = expected.outlines.associateBy { it.id }
    val after = next.outlines.associateBy { it.id }
    val mains = archivedTo.values.filterNotNull().toSet()
    require(archivedTo.keys == before.keys - after.keys && mains.all { it in before && it in after }) {
        "归档范围或合并主项已变化，请重新核对。"
    }
    require(journal.archivedTo.values.none { it in archivedTo }) { "存在关联的历史归档，请先还原或撤销原合并。" }
    val batch = RevisionCommit(taskId, revision, selected.toSet(), title,
        expected.outlines.filter { it != after[it.id] || it.id in mains },
        next.outlines.filter { it != before[it.id] || it.id in mains }, archivedTo.toMap())
    val updated = journal.copy(archived = journal.archived + archivedTo.keys.map(before::getValue),
        archivedTo = journal.archivedTo + archivedTo, batches = journal.batches + batch)
    saveRevision(expected, next, updated, "写入前")
    batch.id
}

private fun Library.revisionBook(bookId: String) = requireNotNull(shelf().find { it.id == bookId }) { "书籍已不存在。" }

internal fun Library.undoRevision(bookId: String, batchId: String) = synchronized(this) {
    requireOpen()
    val book = revisionBook(bookId)
    val journal = shelfData.meta(bookId).revisionJournal
    val batch = requireNotNull(journal.batches.singleOrNull { it.id == batchId }) { "没有找到这次写入。" }
    if (batch.undone) return@synchronized
    val current = book.outlines.associateBy { it.id }
    val archived = journal.archived.associateBy { it.id }
    val before = batch.before.associateBy { it.id }
    val touched = batch.after.mapTo(hashSetOf()) { it.id }
    // An entry can be restored, then archived identically by another batch. Matching values alone
    // must not permit the older undo to take ownership of this newer operation.
    val affected = touched + batch.archivedTo.keys
    require(journal.batches.asSequence().dropWhile { it.id != batchId }.drop(1).none { later ->
        !later.undone && (later.before.any { it.id in affected } || later.after.any { it.id in affected })
    }) { "该批条目有后续更新，请先核对最近的写入记录。" }
    // Older merges can still point to a main item whose fields we are restoring. Only removing
    // a main would orphan those links; newer merges are covered by the later-batch check above.
    val added = batch.after.filterNot { it.id in before }
    val retiring = added.mapTo(hashSetOf()) { it.id }
    require(journal.archivedTo.values.none { it in retiring }) {
        "有其他合并依赖本次更新，请先还原关联条目。"
    }
    for (row in batch.after) require(current[row.id] == row) { "“${row.title}”已被再次修改，请人工核对。" }
    for ((id, main) in batch.archivedTo) {
        require(archived[id] == before.getValue(id) && journal.archivedTo[id] == main) { "归档已变化，请人工核对。" }
    }
    // Undoing an addition also keeps its ID, so a peer cannot silently reintroduce it.
    val next = book.copy(outlines = book.outlines.filterNot { it.id in touched } + batch.before)
    val updated = journal.copy(archived = journal.archived.filterNot { it.id in batch.archivedTo } + added,
        archivedTo = (journal.archivedTo - batch.archivedTo.keys) + added.associate { it.id to null },
        batches = journal.batches.map { if (it.id == batch.id) it.copy(undone = true) else it })
    saveRevision(book, next, updated, "撤销前")
}

internal fun Library.restoreRevision(bookId: String, outlineId: String) = synchronized(this) {
    val book = revisionBook(bookId)
    val journal = shelfData.meta(bookId).revisionJournal
    val row = requireNotNull(journal.archived.singleOrNull { it.id == outlineId }) { "归档已变化，请重新打开。" }
    val updated = journal.copy(archived = journal.archived - row, archivedTo = journal.archivedTo - row.id)
    saveRevision(book, book.copy(outlines = book.outlines + row), updated, "还原前")
}
