package com.lianwenqi.app.agent.revision

import androidx.room.withTransaction
import com.lianwenqi.app.agent.data.AgentTaskRepository
import com.lianwenqi.app.agent.data.entity.*
import com.lianwenqi.app.agent.rules.AgentPreferenceRuleRepository
import com.lianwenqi.app.ai.*
import com.lianwenqi.app.data.*
import com.lianwenqi.app.data.entity.OutlineItem
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest

internal fun digest(text: String) = MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray())
    .joinToString("") { "%02x".format(it) }

@Serializable
internal data class Commit(
    val key: String, val versionId: Long, val before: List<OutlineItem>, val after: List<OutlineItem>,
    val receipt: String, val timestamp: Long, val undoOf: String? = null
)

internal data class RevisionPage(val input: RevisionInput, val review: Review, val undone: Set<String>, val selection: Selection?)

/** Task authorization lives in Room, not in the user prompt, plan JSON, or current session switch. */
class RevisionService(
    internal val db: AppDatabase, private val prefs: Prefs, private val files: AttachmentStore,
    internal val client: AiClient, private val endpointFor: suspend (Long) -> ModelEndpoint?
) {
    internal val dao = db.revisionDao()
    internal val tasks = AgentTaskRepository(db)
    private val rules = AgentPreferenceRuleRepository(db)
    private val versions = OutlineVersionRepository(db, prefs)
    private val outlines = db.outlineDao()

    internal fun progress(id: Long) = dao.progress(id).map { it?.let { Json.decodeFromString<Progress>(it.decodeToString()) } }
    internal suspend fun input(id: Long) = requireNotNull(dao.read<RevisionInput>(id, "input")) { "大纲任务快照缺失，已停止" }
        .also { require(it.version == 1) { "暂不支持此版本的大纲任务" } }

    private suspend fun endpoint(model: Long) = requireNotNull(endpointFor(model)) { "请先选择可用模型" }.also {
        require(it.blockedReason == null && it.apiKey.isNotBlank() && it.provider.baseUrl.isNotBlank()) { it.blockedReason ?: "请检查模型配置" }
    }
    private fun route(endpoint: ModelEndpoint) = digest(listOf(endpoint.provider.id, endpoint.provider.baseUrl,
        endpoint.apiType, endpoint.modelName, endpoint.contextWindow, endpoint.maxTokens, endpoint.temperature,
        endpoint.reasoningEnabled, endpoint.reasoningLevel).joinToString("\n"))
    private suspend fun contentRules() = rules.enabled().map { "${it.id}:${it.updatedAt}:${it.name}\n${it.content}" }

    private suspend fun loadSources(scope: RevisionScope, attachments: List<ChatAttachment>): List<RevisionSource> {
        val unique = linkedMapOf<String, RevisionSource>()
        fun add(key: String, label: String, text: String) {
            require(text.isNotBlank()) { "选中资料为空：$label" }
            val hash = digest(text)
            val duplicate = unique[hash]
            val stamp = SourceStamp(key, label, text.length, hash)
            unique[hash] = if (duplicate == null) RevisionSource(stamp, text) else duplicate.copy(stamp = duplicate.stamp.copy(
                key = duplicate.stamp.key + ";" + key, label = duplicate.stamp.label + " / " + label))
        }
        attachments.forEachIndexed { index, file ->
            require(file.type == "file") { "计划模式只支持纯文本文件、章节和梗概，请移除图片或网页" }
            add("file:$index", file.name, files.fullTextContent(file.path))
        }
        val ids = scope.chapters + scope.summaries
        if (ids.isNotEmpty()) {
            val volumes = db.volumeDao().getByBook(scope.bookId).associate { it.id to it.sortOrder }
            val chapters = ids.chunked(800).flatMap { dao.revisionChapters(scope.bookId, it) }
                .sortedWith(compareBy({ volumes[it.volumeId] ?: -1 }, { it.sortOrder }, { it.id }))
            require(chapters.size == ids.size) { "所选章节已失效，请重新选择" }
            chapters.forEach { ch ->
                val key = "${ch.id}:${ch.volumeId}:${ch.sortOrder}:${volumes[ch.volumeId]}"
                if (ch.id in scope.chapters) add("cc:$key", "正文：${ch.title}", ch.content)
                if (ch.id in scope.summaries) add("cs:$key", "参考梗概：${ch.title}", ch.summary)
            }
        }
        if (scope.volumes.isNotEmpty()) {
            val summaries = db.volumeSummaryDao().activeListByBook(scope.bookId).filter { it.id in scope.volumes }
            require(summaries.size == scope.volumes.size) { "所选卷梗概已失效" }
            summaries.forEach { add("vs:${it.id}", "参考卷梗概 #${it.volumeId}", it.effectiveContent) }
        }
        return unique.values.toList()
    }

    internal suspend fun prepare(scope: RevisionScope, goal: String, modelId: Long, attachments: List<ChatAttachment>): RevisionInput = withContext(Dispatchers.IO) {
        val endpoint = endpoint(modelId)
        val book = requireNotNull(db.bookDao().getById(scope.bookId)) { "请先绑定书籍" }
        val snapshot = prefs.readOutlineSnapshot(book.id, outlines.getByBook(book.id))
        val items = snapshot.items.filter { scope.readIds == null || it.id in scope.readIds }
        require(scope.readIds == null || items.size == scope.readIds.size) { "已选大纲已失效，请重新核对范围" }
        // 不可无损映射的旧字段应在发送前提示，作者可手动排除该条。
        items.forEach { it.revisionFields() }
        val sources = loadSources(scope, attachments)
        require(sources.isNotEmpty() || items.isNotEmpty()) { "请添加原文或选择可读的大纲" }
        require(!Regex("(新卷|本卷|这一卷|最新一卷|新增正文|新章节)").containsMatchIn(goal) || attachments.isNotEmpty() || scope.chapters.isNotEmpty()) { "请先添加新卷正文" }
        require(!Regex("^(请|帮我|给我|帮忙|请你|为我)*(续写|写一章|写正文|扩写|翻译|润色正文|写诗|搜索|联网|删除章节|写小说|你好)").containsMatchIn(goal) ||
            Regex("大纲|人设|世界观|纲目").containsMatchIn(goal)) { "计划模式用于整理大纲，关闭后可使用自动模式" }
        RevisionInput(scope, goal, contentRules(), items, snapshot.categories, snapshot.fields, snapshot.pinned,
            sources.map { it.stamp }, modelId, endpoint.modelName, route(endpoint), endpoint.contextWindow,
            endpoint.maxTokens, prefs.agentWritePolicy.first(), book.title)
    }

    internal suspend fun create(sessionId: Long, input: RevisionInput, attachments: String,
                                parent: AgentTask? = null, branch: String = ""): Long = db.withTransaction {
        require(db.agentDao().getSession(sessionId)?.bookId == input.scope.bookId) { "书籍绑定已变化" }
        val id = if (parent == null) tasks.createTaskWithUserMessage(sessionId, input.goal, modelId = input.modelId,
            attachmentsJson = attachments, outlineRevision = true).first else {
            require(parent.sessionId == sessionId && parent.taskKind == AgentTaskKind.OUTLINE_REVISION)
            tasks.createBranchTask(parent.id, input.goal, branch, attachmentsJson = attachments, modelId = input.modelId).first
        }
        dao.save(id, "input", input)
        dao.save(id, "progress", Progress(label = "正在核对全文与预算"))
        id
    }

    internal suspend fun sources(id: Long, input: RevisionInput): List<RevisionSource> {
        val message = requireNotNull(tasks.lastUserMessage(id)) { "原任务资料已移除" }
        val sources = loadSources(input.scope, files.decode(message.attachments))
        require(sources.map { it.stamp } == input.sources) { "原文、顺序或梗概已变化，请重新分析" }
        return sources
    }
    private fun checkSettings(input: RevisionInput, snapshot: OutlineSnapshot) {
        require(snapshot.categories == input.categories && snapshot.fields == input.templates && snapshot.pinned == input.pinned) {
            "分类、常驻或模板已变化，请重新分析"
        }
    }

    internal suspend fun checkAnalysisScope(input: RevisionInput) {
        val book = input.scope.bookId
        val snapshot = prefs.readOutlineSnapshot(book, outlines.getByBook(book))
        checkSettings(input, snapshot)
        val selected = input.scope.readIds
        val visible = if (selected == null) snapshot.items else snapshot.items.filter { it.id in selected }
        require(visible == input.items) { "授权大纲已变化或被归档，请重新分析" }
    }

    internal suspend fun validate(id: Long, input: RevisionInput): ModelEndpoint {
        val task = requireNotNull(tasks.getTask(id))
        require(task.taskKind == AgentTaskKind.OUTLINE_REVISION && task.modelId == input.modelId &&
            db.agentDao().getSession(task.sessionId)?.bookId == input.scope.bookId) { "会话或书籍已变化" }
        require(input.rules == contentRules() && input.policy == prefs.agentWritePolicy.first()) { "规则或写入权限已变化，请重新分析" }
        val ep = endpoint(input.modelId)
        require(route(ep) == input.route) { "模型设置已变化，请重新分析" }
        return ep
    }

    internal suspend fun page(id: Long): RevisionPage = db.withTransaction {
        val input = input(id)
        val review = requireNotNull(dao.read<Review>(id, "review")) { "分析尚未完成" }
        val selection = dao.read<Selection>(id, "selection")?.takeIf { it.revision == review.revision &&
            review.pending.containsAll(it.selected) && it.selected.containsAll(it.explicit) }
        RevisionPage(input, review, dao.keys(input.scope.bookId).filter { it.startsWith("undo:") }
            .map { it.removePrefix("undo:") }.toSet(), selection)
    }

    internal suspend fun rememberSelection(id: Long, selection: Selection) = db.withTransaction {
        val old = dao.read<Selection>(id, "selection")
        if (old == null || old.revision <= selection.revision && old != selection) dao.save(id, "selection", selection)
    }

    internal suspend fun preview(input: RevisionInput, approval: Approval) = db.withTransaction {
        val book = input.scope.bookId
        RevisionEdits.simulate(input, approval, outlines.getByBook(book), outlines.archived(book))
    }

    internal suspend fun resolve(id: Long, original: Review, index: Int, edited: OutlineItem?) = db.withTransaction {
        require(dao.read<Review>(id, "review") == original) { "清单已变化，请重新打开" }
        saveReview(id, RevisionEdits.resolve(input(id), original, index, edited))
    }

    internal suspend fun edit(id: Long, original: Review, index: Int?, updated: OutlineItem? = null, primary: Long? = null) = db.withTransaction {
        val saved = dao.read<Review>(id, "review")
        require(saved == original) { "清单已变化，请重新打开" }
        val next = when {
            index == null -> original.copy(discarded = true)
            index !in original.pending -> error("该组已经处理")
            updated == null && primary == null -> original.copy(rejected = original.rejected + index)
            else -> {
                val proposals = original.proposals.toMutableList()
                val p = proposals[index]
                proposals[index] = if (primary != null) {
                    require(p.before.size > 1)
                    val fresh = RevisionEdits.review(input(id), listOf(RevisionResponse(1, p.ops, emptyList())), p.before, mergeSources = false).proposals.single()
                    RevisionEdits.merge(fresh, primary)
                } else {
                    requireNotNull(updated)
                    require(updated.title.isNotBlank() && updated.title.length <= 200 && updated.content.length <= 300000)
                    val old = p.result
                    val fields = updated.revisionFields().toMutableList()
                    require(fields.all { it.first.isNotBlank() })
                    if (fields.firstOrNull()?.first != OUTLINE_HEAD_LABEL) fields.add(0, OUTLINE_HEAD_LABEL to updated.title)
                    else fields[0] = OUTLINE_HEAD_LABEL to updated.title
                    val originalTitle = p.before.firstOrNull { it.id == old.id }?.title
                    if (originalTitle != null && updated.title != originalTitle && ("别名" to originalTitle) !in fields) {
                        fields += "别名" to originalTitle
                    }
                    p.copy(result = old.copy(title = updated.title, content = encodeOutlineFields(fields)), risk = true)
                }
                original.copy(proposals = proposals)
            }
        }.copy(revision = original.revision + 1)
        saveReview(id, next)
    }

    private suspend fun saveReview(id: Long, review: Review) {
        dao.save(id, "review", review)
        val progress = requireNotNull(dao.read<Progress>(id, "progress"))
        val label = when {
            review.discarded -> review.status
            review.applied.isNotEmpty() -> "已写入 ${review.applied.size} 组，待审 ${review.pending.size} 组"
            else -> review.status
        }
        dao.save(id, "progress", progress.copy(label = label))
    }

    private suspend fun saveCommit(book: Long, commit: Commit) {
        val bytes = revisionStorageJson.encodeToString(commit).encodeToByteArray()
        for (i in bytes.indices step PART_SIZE) dao.insertJournal(RevisionJournal(book, commit.key, i / PART_SIZE,
            bytes.copyOfRange(i, minOf(bytes.size, i + PART_SIZE))))
    }
    private suspend fun commit(book: Long, key: String): Commit? {
        val rows = dao.journal(book, key)
        if (rows.isEmpty()) return null
        check(rows.indices.all { it == rows[it].part })
        return Json.decodeFromString<Commit>(joinParts(rows.map { it.payload }))
    }
    private suspend fun backup(book: Long, snapshot: OutlineSnapshot, name: String) = versions.restore(
        OutlineVersionInfo(bookId = book, isOriginal = false, volumeId = null, name = name,
            createdAt = System.currentTimeMillis(), itemCount = snapshot.items.size), snapshot)

    internal suspend fun apply(id: Long, approval: Approval, expected: WriteSet? = null): String = withContext(Dispatchers.IO) {
        val input = input(id); val book = input.scope.bookId
        val key = "$id:${approval.review.revision}:${digest(approval.selected.sorted().joinToString())}"
        db.withTransaction {
            commit(book, key)?.let { return@withTransaction it.receipt }
            require(tasks.getTask(id)?.status == AgentTaskStatus.COMPLETED) { "任务尚未完成或已取消" }
            val review = approval.review
            require(dao.read<Review>(id, "review") == review) { "清单已变，请重新审核" }
            validate(id, input); sources(id, input)
            val snapshot = versions.snapshot(book)
            checkSettings(input, snapshot)
            val plan = RevisionEdits.simulate(input, approval, snapshot.items, outlines.archived(book))
            require(expected == null || expected == plan) { "受影响条目或顺序已变化，请重新核对清单" }
            val version = backup(book, snapshot, "计划模式 · 写入前")
            val now = System.currentTimeMillis()
            val after = plan.after.map { it.copy(updatedAt = now).also { row -> outlines.update(row) } } +
                plan.adds.map { val row = it.copy(updatedAt = now); row.copy(id = outlines.insert(row)) }
            val archived = after.count { it.archivedTo != null }
            val receipt = "已新增 ${plan.adds.size} 条，更新 ${plan.after.size - archived} 条，归档 $archived 条 · 写前版本 #$version"
            saveCommit(book, Commit(key, version, plan.before, after, receipt, now))
            saveReview(id, review.copy(applied = review.applied + approval.selected, revision = review.revision + 1,
                receipts = review.receipts + receipt, commits = review.commits + key))
            receipt
        }
    }

    internal suspend fun undo(book: Long, key: String): String = db.withTransaction {
        val inverse = "undo:$key"
        commit(book, inverse)?.let { return@withTransaction it.receipt }
        val entry = requireNotNull(commit(book, key)) { "未找到本书的写入记录" }
        require(entry.undoOf == null)
        val snapshot = versions.snapshot(book)
        val archived = outlines.archived(book)
        val current = (snapshot.items + archived).associateBy { it.id }
        val old = entry.before.associateBy { it.id }
        val ids = entry.after.map { it.id }.toSet()
        require(archived.none { it.archivedTo in ids && it.id !in ids }) { "已有后续合并依赖本次修改，不能撤销" }
        entry.after.forEach { require(current[it.id] == it) { "“${it.title}”已被再次修改，请人工核对" } }
        val version = backup(book, snapshot, "计划模式 · 撤销前")
        val restored = entry.after.map { row ->
            // An inserted item is soft-deleted as well. Its sync identity must survive undo.
            (old[row.id] ?: row.copy(archivedTo = 0L)).also { outlines.update(it) }
        }
        val receipt = "已撤销本次更新，共 ${restored.size} 条"
        saveCommit(book, Commit(inverse, version, entry.after, restored, receipt, System.currentTimeMillis(), key))
        key.substringBefore(':').toLongOrNull()?.let { id ->
            dao.read<Progress>(id, "progress")?.let { dao.save(id, "progress", it.copy(label = "已撤销该批次")) }
        }
        receipt
    }

    internal suspend fun history(book: Long) = db.withTransaction {
        val keys = dao.keys(book).toSet()
        keys.filterNot { it.startsWith("undo:") || "undo:$it" in keys }.mapNotNull { key -> commit(book, key)?.let { key to it.receipt } }
    }
    internal suspend fun archived(book: Long) = outlines.archived(book)
    internal suspend fun restore(row: OutlineItem) = db.withTransaction {
        require(row in outlines.archived(row.bookId)) { "归档已变化" }
        backup(row.bookId, versions.snapshot(row.bookId), "计划模式 · 还原前")
        outlines.update(row.copy(archivedTo = null, updatedAt = System.currentTimeMillis()))
    }
}
