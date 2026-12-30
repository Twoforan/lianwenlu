package com.lianwenqi.app.agent.preview

import androidx.room.withTransaction
import com.lianwenqi.app.agent.data.entity.AgentMessage
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentMessageRole
import com.lianwenqi.app.agent.data.entity.AgentTaskStatus
import com.lianwenqi.app.agent.tool.AgentExecutionContext
import com.lianwenqi.app.ai.aiChapterBody
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.GeneratedContentWriteMode
import com.lianwenqi.app.data.OpenChapterEditor
import com.lianwenqi.app.data.OutlineVersionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.OutlineItem
import java.security.MessageDigest

/** 已校验的阅读页导航参数；正文只从本次草稿消息读取，不承载也不写入临时章节。 */
data class AgentPreviewReaderTarget(
    val bookId: Long,
    val chapterId: Long,
    val sessionId: Long,
    val messageId: Long,
    val preview: AgentContentPreview
)

data class SavedAgentContent(
    val messageId: Long,
    val action: AgentGenerationAction = AgentGenerationAction.PREVIEW
)

/** 草稿预览的创建、编辑、写入与正文阅读导航校验。 */
class AgentPreviewRepository(private val db: AppDatabase) {
    internal var openEditor: (Long, Long) -> OpenChapterEditor? = { _, _ -> null }
    private val messages = db.agentDao()
    private val tasks = db.agentTaskDao()
    private val outlineVersions = OutlineVersionRepository(db)

    /** 手动模式只保存草稿，保留请求时的正文快照。 */
    suspend fun createGeneratedContentPreview(
        execution: AgentExecutionContext,
        snapshot: Chapter,
        text: String
    ): Long = saveGeneratedContent(execution, snapshot, text, GeneratedContentWriteMode.MANUAL).messageId

    /** 仅由专用正文生成工具在成功后调用。判断是否已有正文与写入在同一事务内完成。 */
    suspend fun saveGeneratedContent(
        execution: AgentExecutionContext,
        snapshot: Chapter,
        text: String,
        mode: GeneratedContentWriteMode,
        filterMarkdown: Boolean = true
    ): SavedAgentContent {
        val editing = if (mode == GeneratedContentWriteMode.MANUAL) null else withContext(Dispatchers.Main.immediate) {
            openEditor(snapshot.bookId, snapshot.id)?.content?.invoke()
        }
        val body = if (mode == GeneratedContentWriteMode.MANUAL) null else aiChapterBody(text, filterMarkdown)
        val saved = persistGeneratedContent(execution, snapshot, text, mode, body, editing)
        if (saved.action == AgentGenerationAction.WRITTEN && body != null) {
            withContext(Dispatchers.Main.immediate) {
                val editor = openEditor(snapshot.bookId, snapshot.id) ?: return@withContext
                // 事务提交后同步当前编辑器及其撤销栈，保留提交期间刚输入的新内容。
                val current = editor.content()
                if (current != body && (current == editing || editing == null && !mode.shouldConfirm(current))) {
                    editor.replace(body)
                }
            }
        }
        return saved
    }

    private suspend fun persistGeneratedContent(
        execution: AgentExecutionContext,
        snapshot: Chapter,
        text: String,
        mode: GeneratedContentWriteMode,
        body: String?,
        editing: String?
    ): SavedAgentContent = db.withTransaction {
        val session = messages.getSession(execution.sessionId)
        val task = tasks.getTask(execution.taskId)
        val current = db.chapterDao().getById(snapshot.id)
        require(
            session?.bookId == snapshot.bookId && execution.bookId == snapshot.bookId &&
                task != null && task.sessionId == execution.sessionId
        ) { "生成所属会话或书籍已变更，正文草稿未保存" }
        require(
            task.status == AgentTaskStatus.RUNNING && !task.cancelRequested && !task.pauseRequested &&
                (execution.nodeId == null || task.currentNodeId == execution.nodeId)
        ) { "任务已停止或执行状态已变更，正文草稿未保存" }
        require(current != null && current.bookId == snapshot.bookId && db.bookDao().getById(snapshot.bookId) != null) {
            "生成对应的书籍或章节已不存在，正文草稿未保存"
        }
        val action = when {
            mode == GeneratedContentWriteMode.MANUAL -> AgentGenerationAction.PREVIEW
            mode.shouldConfirm(editing ?: current.content) -> AgentGenerationAction.CONFIRM_OVERWRITE
            else -> AgentGenerationAction.WRITTEN
        }
        val baseline = when (action) {
            AgentGenerationAction.PREVIEW -> snapshot.content
            // 等待确认期间若章节再次变更，仍由 writeContentDraft 检测冲突。
            AgentGenerationAction.CONFIRM_OVERWRITE -> editing ?: current.content
            AgentGenerationAction.WRITTEN -> requireNotNull(body).also {
                require(it.isNotBlank()) { "生成的正文为空，未写入章节" }
            }
        }
        val preview = AgentContentPreview(
            type = AgentContentPreviewType.CONTENT,
            title = safePreviewTitle(current.title),
            text = text,
            chapterId = current.id,
            sourceContentHash = contentHash(baseline),
            generationAction = action
        )
        val messageId = createInTransaction(execution, preview)
        if (action == AgentGenerationAction.WRITTEN && current.content != baseline) {
            db.chapterDao().updateContent(current.id, baseline, System.currentTimeMillis())
            outlineVersions.onBodySaved(current.id, baseline)
        }
        SavedAgentContent(messageId, action)
    }

    /** 普通预览只写 agent_message；绑定章节时记录正文基线，供稍后的确认写入做 CAS。 */
    suspend fun create(context: AgentExecutionContext, preview: AgentContentPreview): Long = db.withTransaction {
        require(preview.generationAction == AgentGenerationAction.PREVIEW) { "普通预览不能指定生成写入结果" }
        val session = requireNotNull(messages.getSession(context.sessionId)) { "预览所属会话不存在" }
        val task = requireNotNull(tasks.getTask(context.taskId)) { "预览所属任务不存在" }
        require(task.sessionId == context.sessionId) { "任务不属于当前会话" }
        val prepared = if (preview.type == AgentContentPreviewType.CONTENT && preview.chapterId != null) {
            val chapter = requireNotNull(db.chapterDao().getById(preview.chapterId)) { "预览对应章节不存在" }
            require(session.bookId != null && chapter.bookId == session.bookId) { "预览章节不属于当前会话绑定的书籍" }
            preview.copy(sourceContentHash = contentHash(chapter.content))
        } else preview
        createInTransaction(context, prepared)
    }

    private suspend fun createInTransaction(context: AgentExecutionContext, preview: AgentContentPreview): Long {
        require(context.sessionId > 0 && context.taskId > 0) { "预览必须关联有效会话和任务" }
        require(preview.type != AgentContentPreviewType.OUTLINE || preview.outlineItems.isNotEmpty()) {
            "大纲预览至少需要一个条目"
        }
        val encoded = AgentContentPreviewCodec.encode(preview)
        requireNotNull(messages.getSession(context.sessionId)) { "预览所属会话不存在" }
        val task = requireNotNull(tasks.getTask(context.taskId)) { "预览所属任务不存在" }
        require(task.sessionId == context.sessionId) { "任务不属于当前会话" }
        messages.findContentPreview(context.sessionId, context.taskId, encoded)?.let { return it }
        val now = System.currentTimeMillis()
        val id = messages.insertMessage(
            AgentMessage(
                sessionId = context.sessionId,
                taskId = context.taskId,
                role = AgentMessageRole.ASSISTANT,
                kind = AgentMessageKind.CONTENT_PREVIEW,
                content = encoded,
                sequence = messages.maxSequence(context.sessionId) + 1,
                createdAt = now
            )
        )
        messages.touchSession(context.sessionId, now, now)
        return id
    }

    /** 取消覆盖只消费这条草稿的确认请求，保留原稿及正文基线，重进会话不再询问。 */
    suspend fun dismissContentOverwrite(sessionId: Long, messageId: Long): Unit = db.withTransaction {
        val message = messages.getMessage(messageId) ?: return@withTransaction
        require(message.sessionId == sessionId && message.role == AgentMessageRole.ASSISTANT &&
            message.kind == AgentMessageKind.CONTENT_PREVIEW) { "正文草稿不属于当前会话" }
        val draft = requireNotNull(AgentContentPreviewCodec.decode(message.content)) { "正文草稿数据已损坏" }
        if (draft.generationAction != AgentGenerationAction.CONFIRM_OVERWRITE) return@withTransaction
        messages.updateMessageContent(
            messageId, AgentContentPreviewCodec.encode(draft.copy(generationAction = AgentGenerationAction.PREVIEW))
        )
    }

    /**
     * 用户手动写入或确认覆盖时，在事务内核对会话、任务、书籍、章节、正文快照，
     * 同时保存编辑后的草稿消息。会话离开当前界面时可用 [stillCurrent] 令事务回滚。
     */
    suspend fun writeContentDraft(
        sessionId: Long,
        messageId: Long,
        edited: AgentContentPreview,
        filterMarkdown: Boolean = true,
        stillCurrent: () -> Boolean = { true }
    ) = db.withTransaction {
        require(stillCurrent()) { "当前会话已切换，正文未写入" }
        val session = requireNotNull(messages.getSession(sessionId)) { "当前会话已关闭，正文未写入" }
        val message = requireNotNull(messages.getMessage(messageId)) { "正文草稿不存在" }
        require(message.sessionId == sessionId && message.role == AgentMessageRole.ASSISTANT &&
            message.kind == AgentMessageKind.CONTENT_PREVIEW) { "正文草稿不属于当前会话" }
        val taskId = requireNotNull(message.taskId) { "正文草稿没有关联任务" }
        val task = requireNotNull(tasks.getTask(taskId)) { "正文草稿所属任务不存在" }
        require(task.sessionId == sessionId) { "正文草稿所属任务不属于当前会话" }
        val original = requireNotNull(AgentContentPreviewCodec.decode(message.content)) { "正文草稿数据已损坏" }
        require(original.type == AgentContentPreviewType.CONTENT && edited.type == original.type) { "只能写入章节正文草稿" }
        require(original.chapterId != null && edited.chapterId == original.chapterId) { "正文草稿未绑定有效章节" }
        val bookId = requireNotNull(session.bookId) { "当前会话未绑定书籍，无法写入本章" }
        requireNotNull(db.bookDao().getById(bookId)) { "目标书籍已不存在，正文未写入" }
        val chapter = requireNotNull(db.chapterDao().getById(original.chapterId)) { "目标章节已不存在，正文未写入" }
        require(chapter.bookId == bookId) { "目标章节不属于当前书籍，正文未写入" }
        // 同一份已成功保存的草稿重复提交时，正文已是目标文本，作为 no-op 幂等成功。
        val body = aiChapterBody(edited.text, filterMarkdown)
        val alreadyApplied = chapter.content == body
        require(original.sourceContentHash != null || alreadyApplied) {
            "这份历史草稿没有可靠的章节快照，无法安全覆盖正文"
        }
        if (!alreadyApplied) {
            require(edited.generationAction == original.generationAction) { "这份正文草稿的覆盖请求已处理" }
            require(edited.sourceContentHash == original.sourceContentHash) { "正文草稿快照已变更，未写入" }
            require(contentHash(chapter.content) == original.sourceContentHash) {
                "生成期间本章正文已修改，已保留当前正文；请重新生成或手动处理冲突"
            }
        }
        val savedPreview = edited.copy(
            sourceContentHash = contentHash(body),
            generationAction = if (original.generationAction == AgentGenerationAction.CONFIRM_OVERWRITE)
                AgentGenerationAction.WRITTEN else original.generationAction
        )
        AgentContentPreviewCodec.validate(savedPreview)
        val now = System.currentTimeMillis()
        if (!alreadyApplied) {
            db.chapterDao().updateContent(chapter.id, body, now)
            outlineVersions.onBodySaved(chapter.id, body)
        }
        require(stillCurrent()) { "当前会话已切换，正文未写入" }
        messages.updateMessageContent(messageId, AgentContentPreviewCodec.encode(savedPreview))
        messages.touchSession(sessionId, now, session.lastMessageAt)
        require(stillCurrent()) { "当前会话已切换，正文未写入" }
    }

    /**
     * 用户点击正文预览的删除后清空本章已保存正文，保留本次草稿。
     * 删除以当前绑定章节为准，不受生成时的旧快照约束；仅重置该草稿的 CAS 基线，供重新写入。
     */
    suspend fun clearChapterContent(
        sessionId: Long,
        messageId: Long,
        stillCurrent: () -> Boolean = { true }
    ) = db.withTransaction {
        require(stillCurrent()) { "当前会话已切换，本章正文未清空" }
        require(sessionId > 0 && messageId > 0) { "会话和预览消息 ID 必须是正整数" }
        val session = requireNotNull(messages.getSession(sessionId)) { "当前会话已关闭，本章正文未清空" }
        val message = requireNotNull(messages.getMessage(messageId)) { "正文预览不存在" }
        require(message.sessionId == sessionId && message.role == AgentMessageRole.ASSISTANT &&
            message.kind == AgentMessageKind.CONTENT_PREVIEW) { "正文预览不属于当前会话" }
        val taskId = requireNotNull(message.taskId) { "正文预览没有关联任务" }
        val task = requireNotNull(tasks.getTask(taskId)) { "正文预览所属任务不存在" }
        require(task.sessionId == sessionId) { "正文预览所属任务不属于当前会话" }
        val preview = requireNotNull(AgentContentPreviewCodec.decode(message.content)) { "正文预览数据已损坏" }
        require(preview.type == AgentContentPreviewType.CONTENT) { "该预览不是章节正文" }
        val chapterId = requireNotNull(preview.chapterId) { "正文预览未关联章节，无法清空本章正文" }
        val bookId = requireNotNull(session.bookId) { "当前会话未绑定书籍，无法清空本章正文" }
        requireNotNull(db.bookDao().getById(bookId)) { "目标书籍已不存在，本章正文未清空" }
        val chapter = requireNotNull(db.chapterDao().getById(chapterId)) { "目标章节已不存在，本章正文未清空" }
        require(chapter.bookId == bookId) { "目标章节不属于当前书籍，本章正文未清空" }
        val emptyContentHash = contentHash("")
        if (chapter.content.isNotEmpty()) db.chapterDao().updateContent(chapterId, "", System.currentTimeMillis())
        require(stillCurrent()) { "当前会话已切换，本章正文未清空" }
        if (preview.sourceContentHash != emptyContentHash) {
            messages.updateMessageContent(
                messageId,
                AgentContentPreviewCodec.encode(preview.copy(sourceContentHash = emptyContentHash))
            )
        }
        require(stillCurrent()) { "当前会话已切换，本章正文未清空" }
    }

    /** 用户确认前后都不让模型用覆盖写入工具抢先改写同任务已生成的正文目标。 */
    suspend fun hasUnwrittenContentPreview(context: AgentExecutionContext, chapterId: Long): Boolean = db.withTransaction {
        if (context.sessionId <= 0 || context.taskId <= 0 || chapterId <= 0) return@withTransaction false
        val session = messages.getSession(context.sessionId) ?: return@withTransaction false
        val task = tasks.getTask(context.taskId) ?: return@withTransaction false
        if (task.sessionId != context.sessionId || session.bookId == null ||
            (context.bookId != null && context.bookId != session.bookId)) return@withTransaction false
        val chapter = db.chapterDao().getById(chapterId) ?: return@withTransaction false
        if (chapter.bookId != session.bookId) return@withTransaction false
        messages.contentPreviewContents(context.sessionId, context.taskId)
            .asSequence()
            .mapNotNull(AgentContentPreviewCodec::decode)
            .any { it.type == AgentContentPreviewType.CONTENT && it.chapterId == chapterId && it.sourceContentHash != null }
    }

    /**
     * 用户在大纲预览中确认后，将保留的条目追加到绑定书籍，并在同一事务保存编辑后的预览。
     * 预览没有现有条目的身份信息，因此不覆盖或删除书籍原有大纲；完全相同的条目跳过，支持重复确认。
     */
    suspend fun writeBookOutline(
        sessionId: Long,
        messageId: Long,
        edited: AgentContentPreview,
        stillCurrent: () -> Boolean = { true }
    ) = db.withTransaction {
        require(stillCurrent()) { "当前会话已切换，书籍大纲未写入" }
        val session = requireNotNull(messages.getSession(sessionId)) { "当前会话已关闭，书籍大纲未写入" }
        val message = requireNotNull(messages.getMessage(messageId)) { "大纲预览不存在" }
        require(message.sessionId == sessionId && message.role == AgentMessageRole.ASSISTANT &&
            message.kind == AgentMessageKind.CONTENT_PREVIEW) { "大纲预览不属于当前会话" }
        val taskId = requireNotNull(message.taskId) { "大纲预览没有关联任务" }
        val task = requireNotNull(tasks.getTask(taskId)) { "大纲预览所属任务不存在" }
        require(task.sessionId == sessionId) { "大纲预览所属任务不属于当前会话" }
        val original = requireNotNull(AgentContentPreviewCodec.decode(message.content)) { "大纲预览数据已损坏" }
        require(original.type == AgentContentPreviewType.OUTLINE && edited.type == original.type) {
            "只能写入大纲预览"
        }
        require(edited.outlineItems.isNotEmpty()) { "没有可写入的大纲条目" }
        val bookId = requireNotNull(session.bookId) { "当前会话未绑定书籍，无法写入大纲" }
        requireNotNull(db.bookDao().getById(bookId)) { "目标书籍已不存在，书籍大纲未写入" }
        val encoded = AgentContentPreviewCodec.encode(edited)
        val outlines = db.outlineDao()
        val existing = outlines.getByBook(bookId)
        val savedItems = existing.mapTo(mutableSetOf()) { item ->
            AgentPreviewOutlineItem(item.category, item.title, item.content, item.pinned, item.updatable)
        }
        var nextSortOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
        val now = System.currentTimeMillis()
        edited.outlineItems.forEach { item ->
            if (savedItems.add(item)) {
                outlines.insert(OutlineItem(
                    bookId = bookId,
                    category = item.category,
                    title = item.title,
                    content = item.content,
                    pinned = item.pinned,
                    updatable = item.updatable,
                    sortOrder = nextSortOrder++,
                    updatedAt = now
                ))
            }
        }
        require(stillCurrent()) { "当前会话已切换，书籍大纲未写入" }
        messages.updateMessageContent(messageId, encoded)
        messages.touchSession(sessionId, now, session.lastMessageAt)
        require(stillCurrent()) { "当前会话已切换，书籍大纲未写入" }
    }

    /** 绑定章节的梗概预览使用书名、卷名与章节名作为弹窗副标题。 */
    suspend fun synopsisChapterLabel(sessionId: Long, messageId: Long): String? =
        chapterLabel(sessionId, messageId, AgentContentPreviewType.SYNOPSIS)

    /** 正文预览同样展示绑定章节的书名、卷名与章名，不依赖草稿标题或正文快照。 */
    suspend fun contentChapterLabel(sessionId: Long, messageId: Long): String? =
        chapterLabel(sessionId, messageId, AgentContentPreviewType.CONTENT)

    private suspend fun chapterLabel(sessionId: Long, messageId: Long, type: String): String? = db.withTransaction {
        if (sessionId <= 0 || messageId <= 0) return@withTransaction null
        val session = messages.getSession(sessionId) ?: return@withTransaction null
        val message = messages.getMessage(messageId) ?: return@withTransaction null
        if (message.sessionId != sessionId || message.kind != AgentMessageKind.CONTENT_PREVIEW ||
            message.role != AgentMessageRole.ASSISTANT) return@withTransaction null
        val preview = AgentContentPreviewCodec.decode(message.content) ?: return@withTransaction null
        if (preview.type != type) return@withTransaction null
        val chapterId = preview.chapterId ?: return@withTransaction null
        val bookId = session.bookId ?: return@withTransaction null
        val chapter = db.chapterDao().getById(chapterId)?.takeIf { it.bookId == bookId }
            ?: return@withTransaction null
        val book = db.bookDao().getById(bookId) ?: return@withTransaction null
        val volumeTitle = chapter.volumeId?.let { db.volumeDao().getById(it) }
            ?.takeIf { it.bookId == bookId }?.title
        buildList {
            add("《${book.title}》")
            volumeTitle?.takeIf { it.isNotBlank() }?.let { add(it) }
            add(chapter.title)
        }.joinToString("·")
    }

    /** 由用户在梗概预览中点删除后，立即清空目标章节梗概，不删除预览草稿或章节正文。 */
    suspend fun clearChapterSynopsis(
        sessionId: Long,
        messageId: Long,
        stillCurrent: () -> Boolean = { true }
    ) = db.withTransaction {
        require(stillCurrent()) { "当前会话已切换，本章梗概未清空" }
        val session = requireNotNull(messages.getSession(sessionId)) { "当前会话已关闭" }
        val message = requireNotNull(messages.getMessage(messageId)) { "梗概预览不存在" }
        require(message.sessionId == sessionId && message.role == AgentMessageRole.ASSISTANT &&
            message.kind == AgentMessageKind.CONTENT_PREVIEW) { "梗概预览不属于当前会话" }
        val taskId = requireNotNull(message.taskId) { "梗概预览没有关联任务" }
        val task = requireNotNull(tasks.getTask(taskId)) { "梗概预览所属任务不存在" }
        require(task.sessionId == sessionId) { "梗概预览所属任务不属于当前会话" }
        val preview = requireNotNull(AgentContentPreviewCodec.decode(message.content)) { "梗概预览数据已损坏" }
        require(preview.type == AgentContentPreviewType.SYNOPSIS) { "该预览不是章节梗概" }
        val chapterId = requireNotNull(preview.chapterId) { "梗概预览未关联章节，无法清空本章梗概" }
        val bookId = requireNotNull(session.bookId) { "当前会话未绑定书籍，无法清空本章梗概" }
        val chapter = requireNotNull(db.chapterDao().getById(chapterId)) { "目标章节已不存在" }
        require(chapter.bookId == bookId) { "目标章节不属于当前书籍" }
        requireNotNull(db.bookDao().getById(bookId)) { "目标书籍已不存在" }
        if (chapter.summary.isNotEmpty()) db.chapterDao().updateSummary(chapterId, "", System.currentTimeMillis())
        require(stillCurrent()) { "当前会话已切换，本章梗概未清空" }
    }

    /** 用户点击「写入梗概」后才更新章节；正文与预览任务数据均原样保留。 */
    suspend fun writeChapterSynopsis(
        sessionId: Long,
        messageId: Long,
        edited: AgentContentPreview,
        stillCurrent: () -> Boolean = { true }
    ) = db.withTransaction {
        require(stillCurrent()) { "当前会话已切换，本章梗概未写入" }
        val session = requireNotNull(messages.getSession(sessionId)) { "当前会话已关闭" }
        val message = requireNotNull(messages.getMessage(messageId)) { "梗概预览不存在" }
        require(message.sessionId == sessionId && message.role == AgentMessageRole.ASSISTANT &&
            message.kind == AgentMessageKind.CONTENT_PREVIEW) { "梗概预览不属于当前会话" }
        val taskId = requireNotNull(message.taskId) { "梗概预览没有关联任务" }
        val task = requireNotNull(tasks.getTask(taskId)) { "梗概预览所属任务不存在" }
        require(task.sessionId == sessionId) { "梗概预览所属任务不属于当前会话" }
        val original = requireNotNull(AgentContentPreviewCodec.decode(message.content)) { "梗概预览数据已损坏" }
        require(original.type == AgentContentPreviewType.SYNOPSIS && edited.type == original.type) {
            "只能写入章节梗概预览"
        }
        require(original.chapterId != null && edited.chapterId == original.chapterId) { "梗概预览未绑定有效章节" }
        val bookId = requireNotNull(session.bookId) { "当前会话未绑定书籍，无法写入本章梗概" }
        requireNotNull(db.bookDao().getById(bookId)) { "目标书籍已不存在" }
        val chapter = requireNotNull(db.chapterDao().getById(original.chapterId)) { "目标章节已不存在" }
        require(chapter.bookId == bookId) { "目标章节不属于当前书籍" }
        val encoded = AgentContentPreviewCodec.encode(edited)
        val now = System.currentTimeMillis()
        db.chapterDao().updateSummary(chapter.id, edited.text, now)
        require(stillCurrent()) { "当前会话已切换，本章梗概未写入" }
        messages.updateMessageContent(messageId, encoded)
        messages.touchSession(sessionId, now, session.lastMessageAt)
        require(stillCurrent()) { "当前会话已切换，本章梗概未写入" }
    }

    /** 草稿预览只读目标章节归属，不要求草稿已落库；阅读页展示的是 preview.text 而非数据库正文。 */
    suspend fun readerTarget(sessionId: Long, messageId: Long): AgentPreviewReaderTarget = db.withTransaction {
        require(sessionId > 0 && messageId > 0) { "会话和预览消息 ID 必须是正整数" }
        val session = requireNotNull(messages.getSession(sessionId)) { "当前会话已关闭" }
        val message = requireNotNull(messages.getMessage(messageId)) { "预览消息不存在" }
        require(message.sessionId == sessionId) { "预览消息不属于当前会话" }
        require(message.kind == AgentMessageKind.CONTENT_PREVIEW && message.role == AgentMessageRole.ASSISTANT) {
            "只能打开正文预览消息"
        }
        val taskId = requireNotNull(message.taskId) { "预览消息没有关联任务" }
        val task = requireNotNull(tasks.getTask(taskId)) { "预览所属任务不存在" }
        require(task.sessionId == sessionId) { "预览所属任务不属于当前会话" }
        val preview = requireNotNull(AgentContentPreviewCodec.decode(message.content)) { "预览数据已损坏" }
        require(preview.type == AgentContentPreviewType.CONTENT) { "该预览不是章节正文" }
        val chapterId = requireNotNull(preview.chapterId) { "这份历史草稿未关联章节，无法打开本章阅读。" }
        val bookId = requireNotNull(session.bookId) { "当前会话未绑定书籍，无法打开本章阅读。" }
        requireNotNull(db.bookDao().getById(bookId)) { "预览所属书籍已不存在" }
        val chapter = requireNotNull(db.chapterDao().getById(chapterId)) { "预览对应的章节已不存在" }
        require(chapter.bookId == bookId) { "预览对应章节不属于当前书籍" }
        AgentPreviewReaderTarget(bookId, chapterId, sessionId, messageId, preview)
    }

    /** 编辑只替换草稿 JSON；目标身份与原始 CAS 基线不可由 UI 改写。 */
    suspend fun update(sessionId: Long, messageId: Long, preview: AgentContentPreview) {
        require(sessionId > 0 && messageId > 0) { "会话和预览消息 ID 必须是正整数" }
        val encoded = AgentContentPreviewCodec.encode(preview)
        db.withTransaction {
            val session = requireNotNull(messages.getSession(sessionId)) { "预览所属会话不存在" }
            val message = requireNotNull(messages.getMessage(messageId)) { "预览消息不存在" }
            require(message.sessionId == sessionId) { "预览消息不属于当前会话" }
            require(message.kind == AgentMessageKind.CONTENT_PREVIEW && message.role == AgentMessageRole.ASSISTANT) {
                "只能通过预览编辑接口修改草稿预览消息"
            }
            val taskId = requireNotNull(message.taskId) { "预览消息没有关联任务" }
            val task = requireNotNull(tasks.getTask(taskId)) { "预览所属任务不存在" }
            require(task.sessionId == sessionId) { "预览所属任务不属于当前会话" }
            val previous = requireNotNull(AgentContentPreviewCodec.decode(message.content)) { "原预览数据已损坏" }
            require(previous.type == preview.type) { "不能更改预览类型" }
            require(previous.generationAction == preview.generationAction) { "不能更改生成写入结果" }
            require(previous.chapterId == preview.chapterId && previous.sourceContentHash == preview.sourceContentHash) {
                "不能更改预览目标章节或正文快照"
            }
            if (preview.type == AgentContentPreviewType.CONTENT && preview.chapterId != null) {
                require(session.bookId == db.chapterDao().getById(preview.chapterId)?.bookId) { "预览章节不属于当前会话书籍" }
            }
            messages.updateMessageContent(messageId, encoded)
            messages.touchSession(sessionId, System.currentTimeMillis(), session.lastMessageAt)
        }
    }

    private fun safePreviewTitle(title: String): String {
        val maxLength = AgentContentPreviewCodec.MAX_TITLE_CHARS
        val end = minOf(title.length, maxLength)
        val safeEnd = if (end < title.length && end > 0 &&
            Character.isHighSurrogate(title[end - 1]) && Character.isLowSurrogate(title[end])
        ) end - 1 else end
        return title.substring(0, safeEnd)
    }

    private fun contentHash(content: String): String = MessageDigest.getInstance("SHA-256")
        .digest(content.toByteArray(Charsets.UTF_8))
        .joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
}
