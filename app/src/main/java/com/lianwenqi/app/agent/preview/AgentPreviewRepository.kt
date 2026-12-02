package com.lianwenqi.app.agent.preview

import androidx.room.withTransaction
import com.lianwenqi.app.agent.data.entity.AgentMessage
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentMessageRole
import com.lianwenqi.app.agent.tool.AgentExecutionContext
import com.lianwenqi.app.agent.tool.AgentGeneratedContentWriteResult
import com.lianwenqi.app.agent.data.entity.AgentTaskStatus
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.entity.Chapter

/** 已校验的现有阅读页导航参数，不承载临时正文。 */
data class AgentPreviewReaderTarget(val bookId: Long, val chapterId: Long)

/**
 * 任务预览的创建、编辑与导航校验；普通预览操作仅写 agent_message。
 * 生成正文的专用入口将完整正文与预览在同一事务中保存。
 * UI 从现有 observeMessages 流读取 CONTENT_PREVIEW，按 taskId 关联 AI 回复。
 */
class AgentPreviewRepository(private val db: AppDatabase) {
    private val messages = db.agentDao()
    private val tasks = db.agentTaskDao()

    /** 仅由正文生成成功回调调用；比较正文快照，避免覆盖生成期间作者的新编辑。 */
    suspend fun saveGeneratedContent(
        execution: AgentExecutionContext,
        snapshot: Chapter,
        text: String
    ): AgentGeneratedContentWriteResult = db.withTransaction {
        val session = messages.getSession(execution.sessionId)
        val task = tasks.getTask(execution.taskId)
        val current = db.chapterDao().getById(snapshot.id)
        when {
            session?.bookId != snapshot.bookId || execution.bookId != snapshot.bookId ||
                task == null || task.sessionId != execution.sessionId -> AgentGeneratedContentWriteResult(
                written = false, errorMessage = "生成所属会话或书籍已变更，正文未写入"
            )
            task.status != AgentTaskStatus.RUNNING || task.cancelRequested || task.pauseRequested ||
                (execution.nodeId != null && task.currentNodeId != execution.nodeId) ->
                AgentGeneratedContentWriteResult(
                    written = false, errorMessage = "任务已停止或执行状态已变更，正文未写入"
                )
            current == null || current.bookId != snapshot.bookId || db.bookDao().getById(snapshot.bookId) == null ->
                AgentGeneratedContentWriteResult(
                    written = false, errorMessage = "生成对应的书籍或章节已不存在，正文未写入"
                )
            current.content != snapshot.content -> AgentGeneratedContentWriteResult(
                written = false, conflict = true,
                errorMessage = "生成期间本章正文已修改，已保留当前正文，本次结果未覆盖"
            )
            else -> {
                val preview = AgentContentPreview(
                    type = AgentContentPreviewType.CONTENT,
                    title = current.title.take(AgentContentPreviewCodec.MAX_TITLE_CHARS),
                    text = text,
                    chapterId = snapshot.id
                )
                // 若预览校验或创建失败，外层事务同时回滚正文写入。
                AgentContentPreviewCodec.validate(preview)
                db.chapterDao().updateContent(snapshot.id, text, System.currentTimeMillis())
                val messageId = create(execution, preview)
                AgentGeneratedContentWriteResult(written = true, previewMessageId = messageId)
            }
        }
    }

    /** 同一任务、同类型且同内容的重试复用消息 ID，不覆盖用户已经编辑的草稿。 */
    suspend fun create(context: AgentExecutionContext, preview: AgentContentPreview): Long {
        require(context.sessionId > 0 && context.taskId > 0) { "预览必须关联有效会话和任务" }
        val encoded = AgentContentPreviewCodec.encode(preview)
        return db.withTransaction {
            requireNotNull(messages.getSession(context.sessionId)) { "预览所属会话不存在" }
            val task = requireNotNull(tasks.getTask(context.taskId)) { "预览所属任务不存在" }
            require(task.sessionId == context.sessionId) { "任务不属于当前会话" }
            // 比较完整的规范序列化 JSON，包含 type / title / chapterId / 所有内容。
            // 与 sequence 分配同处 Room 事务，恢复 / 并发重试不会插入重复消息。
            messages.findContentPreview(context.sessionId, context.taskId, encoded)?.let {
                return@withTransaction it
            }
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
            id
        }
    }

    /**
     * 预览只导航到已经持久化的本章；点击入口绝不将历史草稿写回正文。
     * chapterId 仅是来源提示，必须同时核对会话、任务、书籍和正文快照。
     */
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
        val chapterId = requireNotNull(preview.chapterId) { "这份历史草稿未关联章节，请先将正文保存到书籍后再预览。" }
        val bookId = requireNotNull(session.bookId) { "当前会话未绑定书籍，无法打开本章阅读。" }
        requireNotNull(db.bookDao().getById(bookId)) { "预览所属书籍已不存在" }
        val chapter = requireNotNull(db.chapterDao().getById(chapterId)) { "预览对应的章节已不存在" }
        require(chapter.bookId == bookId) { "预览对应章节不属于当前书籍" }
        require(chapter.content.isNotBlank() && chapter.content.trim() == preview.text.trim()) {
            "这份正文草稿尚未写入当前章节，或章节正文已更新。请先确认本章已保存的正文后再预览。"
        }
        AgentPreviewReaderTarget(bookId, chapterId)
    }

    /** 编辑仅替换这一条预览消息的 JSON；不改类型，不写入书籍。 */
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
            messages.updateMessageContent(messageId, encoded)
            messages.touchSession(sessionId, System.currentTimeMillis(), session.lastMessageAt)
        }
    }
}
