package com.lianwenqi.app.agent.preview

import androidx.room.withTransaction
import com.lianwenqi.app.agent.data.entity.AgentMessage
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentMessageRole
import com.lianwenqi.app.agent.tool.AgentExecutionContext
import com.lianwenqi.app.data.AppDatabase

/**
 * 独立的任务草稿预览，仅写 agent_message；不访问章节 / 大纲的业务写入接口。
 * UI 从现有 observeMessages 流读取 CONTENT_PREVIEW，按 taskId 关联 AI 回复。
 */
class AgentPreviewRepository(private val db: AppDatabase) {
    private val messages = db.agentDao()
    private val tasks = db.agentTaskDao()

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
