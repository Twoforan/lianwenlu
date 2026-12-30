package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ChatMessage
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.ChatSession

/** 同一本书的侧栏共用会话。仅新建轮次时 userId 为 0，历史轮次必须能核对原提示词。 */
internal data class ChapterGenerationTarget(
    val sessionId: Long,
    val bookId: Long,
    val chapterId: Long,
    val userId: Long
) {
    fun matches(session: ChatSession?, chapter: Chapter?, user: ChatMessage?): Boolean {
        if (sessionId <= 0 || bookId <= 0 || chapterId <= 0) return false
        if (session?.id != sessionId || session.bookId != bookId) return false
        if (session.chapterId != null && session.chapterId != chapterId) return false
        if (chapter?.id != chapterId || chapter.bookId != bookId) return false
        if (userId == 0L) return user == null
        return userId > 0 && user?.id == userId && user.role == ChatRole.USER &&
            user.sessionId == sessionId && user.chapterId == chapterId
    }

    /** 调用方在同一 Room 事务中完成核验及写入，避免等待模型或确认期间换绑、删章。 */
    suspend fun currentChapter(container: AppContainer): Chapter? {
        val session = container.chatRepository.getSession(sessionId)
        val chapter = container.bookRepository.getChapter(chapterId)
        val user = if (userId > 0) container.chatRepository.getMessage(userId) else null
        return chapter?.takeIf { matches(session, it, user) }
    }
}
