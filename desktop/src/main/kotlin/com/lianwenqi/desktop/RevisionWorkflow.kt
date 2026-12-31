package com.lianwenqi.desktop

import com.lianwenqi.app.agent.revision.*
import com.lianwenqi.sync.BookDraft
import java.awt.Component
import java.nio.file.Path

/** Reference-only materials must stay out of old tasks too, even if the original read scope was unrestricted. */
internal fun RevisionBook.checkExclusions(scope: RevisionScope, excluded: Set<String>) {
    fun selected(keys: Set<Long>, prefix: String) = keys.any { "$prefix/${ids[(it - 1).toInt()]}" in excluded }
    require(!selected(scope.chapters, "c") && !selected(scope.summaries, "s") && !selected(scope.volumes, "v") &&
        current.none { (scope.readIds == null || it.id in scope.readIds) && "o/${ids[(it.id - 1).toInt()]}" in excluded }) {
        "原范围含已改为仅登记的资料，请重新选择范围并新建计划。"
    }
}

internal fun RevisionBook.checkedSources(task: DesktopRevision, root: Path, files: List<ChatAttachment>): List<RevisionSource> =
    sources(task.input.scope, root, files).also { rows ->
        require(rows.map { it.stamp } == task.input.sources) { "原文或梗概已变化，请重新分析。" }
    }

internal fun BookDraft.revisionSummary(meta: ShelfMeta, reference: AssistantContext, access: RevisionAccess,
                                       excluded: Set<String>, files: Int): String {
    val selected = reference.without(excluded)
    val unrestricted = !access.narrowed && reference.outlines.isEmpty()
    val visible = outlines.filter { if (unrestricted) "o/${it.id}" !in excluded else it.id in selected.outlines }
    val writable = visible.count { it.id !in access.readOnly && (!access.lightningOnly || it.updatable) &&
        (access.writeCategories == null || it.category in access.writeCategories) }
    val additions = revisionCategories(meta).count { access.addCategories == null || it in access.addCategories }
    val sources = selected.contents.size + selected.summaries.size + selected.volumeSummaries.size + files
    val kind = if (sources == 0) "整理大纲" else "更新大纲"
    return "$kind · 读 ${visible.size} 条，可改 $writable 条，可新增至 $additions 类 · 正文 ${selected.contents.size} 章，" +
        "梗概 ${selected.summaries.size + selected.volumeSummaries.size} 份，附件 $files 份"
}

/** Repair the displayed replies without reopening attachments, consulting a model or replaying a write. */
internal fun AssistantBookData.reconcileRevisions(shelf: ShelfData, bookId: String? = null): AssistantBookData {
    val books = shelf.state.books
    var changed = false
    val updated = sessions.map { session ->
        val turns = session.turns.map turn@{ turn ->
            val task = turn.revision ?: return@turn turn
            if (task.review == null || bookId != null && task.bookId != bookId) return@turn turn
            val journal = books[task.bookId]?.revisionJournal ?: return@turn turn
            val resolved = task.reconcile(turn.id, journal)
            if (resolved === task) return@turn turn
            changed = true
            turn.withRevision(resolved)
        }
        session.copy(turns = turns)
    }
    return if (changed) copy(sessions = updated) else this
}

/** The book journal is authoritative if the application exited before the conversation receipt was saved. */
internal class RevisionReviewSession(
    private val library: Library, private val turn: AssistantTurn,
    private val settings: () -> RevisionSettings, private val excluded: () -> Set<String>,
    private val persist: (DesktopRevision, DesktopRevision) -> Unit
) {
    var task = requireNotNull(turn.revision)
        private set
    private val bookId = task.bookId
    private val meta get() = library.shelfData.meta(bookId)
    private fun latest() = RevisionBook(requireNotNull(library.shelf().find { it.id == bookId }) { "原书已移除。" }, meta, task.ids)
    private fun replace(next: DesktopRevision) {
        persist(task, next)
        task = next
    }

    init {
        val resolved = task.reconcile(turn.id, meta.revisionJournal)
        if (resolved !== task) replace(resolved)
    }

    private fun checkedBook() = latest().also {
        it.validate(task, settings(), analysis = false)
        it.checkExclusions(task.input.scope, excluded())
    }

    fun remember(choice: Selection) {
        require(choice.revision == task.review?.revision) { "清单已变化，请重新打开。" }
        replace(task.copy(selection = choice))
    }

    fun edit(next: Review) {
        require(next.revision == requireNotNull(task.review).revision + 1) { "清单已变化，请重新打开。" }
        replace(task.copy(review = next, selection = null))
    }

    fun commit(approval: Approval, expected: WriteSet): Review = synchronized(library) {
        val book = checkedBook()
        book.checkedSources(task, library.root, turn.attachments)
        val next = book.commit(library, turn.id, task, approval, expected)
        try { replace(next) } catch (e: Exception) {
            throw IllegalStateException("本批已写入书籍，聊天回执保存失败。请重新打开书库核对写入记录。", e)
        }
        requireNotNull(next.review)
    }

    fun undo(id: String) {
        require(id in requireNotNull(task.review).commits && meta.revisionJournal.batches.any { it.id == id && it.taskId == turn.id })
        library.undoRevision(bookId, id)
        try { replace(task.reconcile(turn.id, meta.revisionJournal)) } catch (e: Exception) {
            throw IllegalStateException("本批已撤销，聊天回执保存失败。请重新打开书库核对写入记录。", e)
        }
    }

    fun show(parent: Component) {
        // A missing attachment must not prevent inspecting old receipts or undoing a batch.
        val sources = runCatching { latest().checkedSources(task, library.root, turn.attachments) }
        showRevisionReview(parent, task.input, sources.getOrDefault(emptyList()), requireNotNull(task.review), task.selection,
            remember = ::remember, preview = { approval ->
                sources.getOrThrow()
                checkedBook().preview(task, approval)
            }, save = ::edit, commit = ::commit,
            undone = task.undone, undo = ::undo)
    }
}
