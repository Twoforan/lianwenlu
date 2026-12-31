package com.lianwenqi.desktop

import com.lianwenqi.app.agent.revision.*
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftOutline
import com.lianwenqi.sync.newId
import com.lianwenqi.sync.requireId
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal const val REVISION_MODE = "计划模式"
internal const val REVISION_DEFAULT = "整理大纲，有新资料时增量更新，保留备注和未来规划"
internal const val REVISION_GOAL_LIMIT = 20_000
private const val TEXT_LIMIT = 32 * 1024 * 1024

internal fun revisionDigest(text: String): String = HexFormat.of().formatHex(
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray()))

internal fun cacheRevisionText(root: Path, text: String): ChatAttachment {
    val bytes = text.encodeToByteArray(throwOnInvalidSequence = true)
    require(text.isNotBlank() && '\u0000' !in text && bytes.size <= TEXT_LIMIT) { "请提供非空的纯文本原文，单份不超过 32 MiB。" }
    val item = ChatAttachment("粘贴的小说原文.txt", newId())
    atomicWrite(cachePath(root, item.id), bytes)
    return item
}

internal fun ChatAttachment.revisionText(root: Path): String {
    require(url.isEmpty() && mime.isEmpty()) { "计划模式只接受纯文本、章节和梗概，请移除图片或链接。" }
    val bytes = bytes(root, TEXT_LIMIT + 1)
    require(bytes.size <= TEXT_LIMIT) { "附件 $name 超过 32 MiB，请缩小范围。" }
    val bom = bytes.size >= 2 && ((bytes[0].toInt() == -1 && bytes[1].toInt() == -2) ||
        (bytes[0].toInt() == -2 && bytes[1].toInt() == -1))
    val decoder = (if (bom) Charsets.UTF_16 else Charsets.UTF_8).newDecoder()
    return try {
        decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF").also {
            require('\u0000' !in it) { "附件 $name 不是纯文本。" }
        }
    } catch (_: java.nio.charset.CharacterCodingException) {
        error("附件 $name 编码无效，请使用 UTF-8 或带 BOM 的 UTF-16。")
    }
}

/** Empty explicit selections stay empty. Only an unrestricted read follows new outline entries. */
@Serializable
internal data class RevisionAccess(
    val narrowed: Boolean = false, val writeCategories: Set<String>? = null,
    val addCategories: Set<String>? = null, val lightningOnly: Boolean = false, val readOnly: Set<String> = emptySet()
)

@Serializable
internal data class DesktopRevision(
    val ids: List<String>, val input: RevisionInput, val progress: RevisionProgress = RevisionProgress(),
    val review: Review? = null, val selection: Selection? = null, val undone: Set<String> = emptySet()
) {
    val bookId get() = requireNotNull(ids.getOrNull((input.scope.bookId - 1).toInt())) { "计划书籍标识已失效。" }
    val actionTitle get() = when {
        review != null -> "大纲变更清单"
        progress.inflight.isNotEmpty() -> "确认重试"
        progress.needsConsent -> "核对追加请求"
        else -> "继续分析"
    }
    val status get() = review?.statusAfterUndo(undone) ?: progress.label
    val summary get() = buildString {
        appendLine("《${input.bookTitle}》· ${input.sources.size} 份资料 ${input.sources.sumOf { it.chars.toLong() }} 字符 · ${input.items.size} 条大纲")
        if (review == null) appendLine(progress.label) else {
            appendLine("${progress.route} · $status · 待审 ${review.pending.size} 组，争议 ${review.conflicts.size} 项")
            review.receipts.lastOrNull()?.let {
                appendLine(if (review.commits.lastOrNull() in undone) "最近一批已撤销，原建议不会再写入。" else it)
            }
        }
        append(progress.usage)
    }

    /** Recover if the app closed after the atomic book change but before saving the chat receipt. */
    fun reconcile(taskId: String, journal: RevisionJournal): DesktopRevision {
        val old = review ?: return this
        val batch = journal.find(taskId, old.revision)
        val resolved = if (batch == null) old else {
            require(batch.selected.isNotEmpty() && old.pending.containsAll(batch.selected)) { "写入记录与清单不符，请核对本书历史。" }
            old.copy(revision = old.revision + 1, applied = old.applied + batch.selected,
                receipts = old.receipts + batch.title, commits = old.commits + batch.id)
        }
        // Undo does not make the original approvals reusable. Keep the immutable receipt for the audit trail.
        val reversed = journal.batches.filter { it.taskId == taskId && it.undone && it.id in resolved.commits }.mapTo(mutableSetOf()) { it.id }
        if (resolved === old && reversed == undone) return this
        return copy(review = resolved, selection = if (batch == null) selection else null, undone = reversed)
    }
}

internal fun Review.statusAfterUndo(undone: Set<String>): String {
    val count = commits.count { it in undone }
    return when {
        count == 0 -> status
        count == commits.size -> "已撤销全部 $count 批写入" + if (discarded) "，已放弃剩余草案" else ""
        else -> "$status，已撤销 $count/${commits.size} 批"
    }
}

internal fun AssistantTurn.withRevision(task: DesktopRevision): AssistantTurn {
    val log = "模型 ${task.input.modelName}\n计划模式 · ${task.status}\n${task.summary}"
    return copy(revision = task, variants = listOf(task.summary), log = log,
        request = task.input.sources.joinToString("\n") { "${it.label} · ${it.chars} 字符" })
}

internal fun BookDraft.revisionCategories(meta: ShelfMeta) =
    (meta.outlineCategoryOrder + categories(meta)).distinct()

/** The numeric identifiers sent to the model are local to this task, mapped back by UUID, never by title or position. */
internal class RevisionBook(val book: BookDraft, val meta: ShelfMeta, prior: List<String> = emptyList()) {
    private val journal = meta.revisionJournal
    val ids = buildSet {
        prior.forEach { require(add(requireId(it))) { "大纲任务标识重复。" } }
        book.outlines.mapTo(this) { it.id }
        add(book.id)
        book.chapters.mapTo(this) { it.id }
        book.volumes.mapTo(this) { it.id }
        journal.archived.mapTo(this) { it.id }
    }.toList()
    private val keys = ids.withIndex().associate { it.value to it.index + 1L }
    private fun index(id: String) = requireNotNull(keys[id]) { "所选条目已失效，请重新选择范围。" }
    private fun uuid(id: Long): String {
        require(id in 1..ids.size.toLong()) { "大纲任务标识已失效。" }
        return ids[id.toInt() - 1]
    }
    private fun Set<String>.indices() = mapTo(linkedSetOf(), ::index)
    private val bookKey = index(book.id)
    private val categories = book.revisionCategories(meta)
    private val templates = categories.associateWith { meta.outlineTemplates[it]?.fields ?: defaultOutlineNames(it) }
    private val pinned = meta.outlineTemplates.filterValues { it.pinned }.keys
    private fun item(row: DraftOutline, target: Long? = null) = OutlineItem(index(row.id), bookKey, row.category,
        row.tag, row.title, row.content, row.order, updatable = row.updatable, pinned = row.pinned, archivedTo = target)
    val current = book.outlines.map { item(it) }
    val archived = journal.archived.map { item(it, journal.archivedTo.getValue(it.id)?.let(::index) ?: 0L) }

    fun scope(access: RevisionAccess, reference: AssistantContext, excluded: Set<String>): RevisionScope {
        val selected = reference.without(excluded)
        val read = when {
            access.narrowed || reference.outlines.isNotEmpty() -> selected.outlines.indices()
            excluded.any { it.startsWith("o/") } -> book.outlines.filterNot { "o/${it.id}" in excluded }.mapTo(linkedSetOf()) { index(it.id) }
            else -> null
        }
        return RevisionScope(bookKey, selected.contents.indices(), selected.summaries.indices(), selected.volumeSummaries.indices(),
            read, access.writeCategories, access.addCategories, access.lightningOnly,
            access.readOnly.filterTo(mutableSetOf()) { it in keys }.indices())
    }

    fun sources(scope: RevisionScope, root: Path, files: List<ChatAttachment>): List<RevisionSource> {
        require(scope.bookId == bookKey) { "请切回原任务书籍。" }
        val unique = linkedMapOf<String, RevisionSource>()
        fun add(key: String, label: String, text: String) {
            require(text.isNotBlank()) { "所选资料为空，请重新选择。$label" }
            val digest = revisionDigest(text)
            val previous = unique[digest]?.stamp
            val stamp = SourceStamp(previous?.let { "${it.key};$key" } ?: key,
                previous?.let { "${it.label} / $label" } ?: label, text.length, digest)
            unique[digest] = RevisionSource(stamp, text)
        }
        files.forEach { add("file:${it.id}", it.name, it.revisionText(root)) }
        val volumes = book.volumes.associate { it.id to it.order }
        val selected = scope.chapters + scope.summaries
        val chapters = book.chapters.filter { index(it.id) in selected }.sortedWith(
            compareBy({ volumes[it.volumeId] ?: -1 }, { it.order }, { it.id }))
        require(chapters.size == selected.size) { "所选章节已失效，请重新选择。" }
        chapters.forEach { row ->
            val key = "${row.id}:${row.volumeId}:${row.order}:${volumes[row.volumeId]}"
            if (index(row.id) in scope.chapters) add("cc:$key", "正文 · ${row.title}", row.content)
            if (index(row.id) in scope.summaries) add("cs:$key", "参考梗概 · ${row.title}", row.summary)
        }
        val summaries = book.volumes.filter { index(it.id) in scope.volumes }
        require(summaries.size == scope.volumes.size) { "所选卷梗概已失效，请重新选择。" }
        summaries.forEach { add("vs:${it.id}:${it.order}", "参考卷梗概 · ${it.title}", meta.volumeSummaries[it.id].orEmpty()) }
        return unique.values.toList()
    }

    private fun visible(scope: RevisionScope) = current.filter { scope.readIds == null || it.id in scope.readIds }

    fun prepare(scope: RevisionScope, goal: String, sources: List<RevisionSource>, settings: RevisionSettings): DesktopRevision {
        require(goal.length <= REVISION_GOAL_LIMIT) { "请将长文本添加为原文。" }
        val rows = visible(scope)
        require(scope.bookId == bookKey && (scope.readIds == null || rows.size == scope.readIds.size)) { "所选大纲已失效，请重新核对范围。" }
        require(sources.isNotEmpty() || rows.isNotEmpty()) { "请添加原文或选择可读的大纲。" }
        require(!Regex("新卷|本卷|这一卷|最新一卷|新增正文|新章节").containsMatchIn(goal) ||
            sources.any { it.stamp.key.startsWith("file:") } || scope.chapters.isNotEmpty()) { "请先添加新卷正文。" }
        require(!Regex("^(请|帮我|给我|帮忙|请你|为我)*(续写|写一章|写正文|扩写|翻译|润色正文|写诗|搜索|联网|删除章节|写小说|你好)").containsMatchIn(goal) ||
            Regex("大纲|人设|世界观|纲目").containsMatchIn(goal)) { "计划模式用于整理大纲，关闭后可使用自动模式。" }
        rows.forEach { it.revisionFields() }
        val model = settings.model
        val input = RevisionInput(scope, goal, settings.rules, rows, categories, templates, pinned, sources.map { it.stamp },
            settings.modelId, model.model, settings.route, model.contextWindow, model.maxTokens, settings.policy.name, book.title)
        return DesktopRevision(ids, input)
    }

    fun validate(task: DesktopRevision, settings: RevisionSettings, analysis: Boolean) {
        val input = task.input
        require(input.version == 1 && task.bookId == book.id && input.scope.bookId == bookKey && task.ids == ids.take(task.ids.size)) {
            "书籍或任务版本已变化，请重新分析。"
        }
        require(input.rules == settings.rules && input.policy == settings.policy.name && input.route == settings.route &&
            input.modelId == settings.modelId) { "模型、规则或写入权限已变化，请重新分析。" }
        require(input.categories == categories && input.templates == templates && input.pinned == pinned) {
            "分类、常驻或模板已变化，请重新分析。"
        }
        if (analysis) require(input.items == visible(input.scope)) { "授权大纲已变化，请重新分析。" }
    }

    fun preview(task: DesktopRevision, approval: Approval): WriteSet {
        require(task.review == approval.review && task.bookId == book.id) { "清单或书籍已变化，请重新打开。" }
        return RevisionEdits.simulate(task.input, approval, current, archived)
    }

    fun commit(library: Library, taskId: String, task: DesktopRevision, approval: Approval, expected: WriteSet): DesktopRevision {
        val plan = preview(task, approval)
        require(plan == expected) { "受影响条目或顺序已变化，请重新核对清单。" }
        fun OutlineItem.draft() = DraftOutline(if (id == 0L) newId() else uuid(id), category, tag, title, content, sortOrder, updatable, pinned)
        val changes = plan.after.associateBy { uuid(it.id) }
        val archivedTo = plan.after.filter { it.archivedTo != null }.associate { row ->
            uuid(row.id) to row.archivedTo?.takeIf { it > 0 }?.let(::uuid)
        }
        val next = book.copy(outlines = book.outlines.filterNot { it.id in archivedTo }.map { changes[it.id]?.draft() ?: it } +
            plan.adds.map { it.draft() }).validated().canonical()
        val receipt = "已新增 ${plan.adds.size} 条，更新 ${changes.size - archivedTo.size} 条，归档 ${archivedTo.size} 条 · 已保存写前版本"
        library.commitRevision(book, next, taskId, approval.review.revision, archivedTo, receipt, approval.selected)
        return task.reconcile(taskId, library.shelfData.meta(book.id).revisionJournal)
    }
}

/** Bind the route and active rules without persisting credentials, persona or the model preset. */
internal class RevisionSettings(val model: AssistantRuntimeModel, data: AssistantBookData, binding: String) {
    val policy = data.writePolicy
    val rules = data.rules.filterKeys { it !in data.disabledRules }.map { (id, text) ->
        listOf(data.ruleNames[id].orEmpty(), text).filter(String::isNotBlank).joinToString("\n")
    }
    val route = revisionDigest(Json.encodeToString(listOf(binding, data.taskModelId, model.api.name, model.base,
        model.model, model.contextWindow.toString(), model.maxTokens.toString(), model.temperature.toString(), model.thinking.toString())))
    val modelId = route.take(13).toLong(16)
    init {
        require(model.model.isNotBlank()) { "请先选择任务模型。" }
        checkCredential(model.base, model.key)
        model.api.url(model.base)
    }
}
