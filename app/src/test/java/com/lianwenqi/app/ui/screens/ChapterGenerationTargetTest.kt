package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.ChatMessage
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.ChatSession
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterGenerationTargetTest {
    private val session = ChatSession(id = 1, bookId = 2)
    private val chapter = Chapter(id = 3, bookId = 2, title = "原章")
    private val user = ChatMessage(id = 4, sessionId = 1, role = ChatRole.USER, content = "生成正文", chapterId = 3)
    private val target = ChapterGenerationTarget(session.id, chapter.bookId, chapter.id, user.id)

    @Test fun acceptsFreshAndExistingRoundsOnlyForTheirOriginalChapter() {
        assertTrue(target.copy(userId = 0).matches(session, chapter, null))
        assertTrue(target.matches(session, chapter, user))
        assertTrue(target.matches(session.copy(chapterId = chapter.id), chapter, user))
        assertFalse(target.matches(session.copy(chapterId = 8), chapter, user))
    }

    @Test fun cannotUseTheCurrentEditorAsFallbackForAnOldOrMissingChapter() {
        val other = chapter.copy(id = 5)
        assertFalse(target.copy(chapterId = other.id).matches(session, other, user))
        assertFalse(target.matches(session, null, user))
        assertFalse(target.matches(session, other, user))
        assertFalse(target.matches(session, chapter, user.copy(chapterId = 0)))
        assertFalse(target.matches(session, chapter, null))
    }

    @Test fun rejectsReboundUnboundOrRemovedSessionsAndMovedChapters() {
        assertFalse(target.matches(session.copy(bookId = 7), chapter, user))
        assertFalse(target.matches(session.copy(bookId = null), chapter, user))
        assertFalse(target.matches(null, chapter, user))
        assertFalse(target.matches(session.copy(id = 7), chapter, user))
        assertFalse(target.matches(session, chapter.copy(bookId = 7), user))
        assertFalse(target.matches(session.copy(bookId = 7), chapter.copy(bookId = 7), user))
    }

    @Test fun rejectsWrongPromptOrAssistantMessages() {
        assertFalse(target.matches(session, chapter, user.copy(id = 9)))
        assertFalse(target.matches(session, chapter, user.copy(sessionId = 9)))
        assertFalse(target.matches(session, chapter, user.copy(role = ChatRole.ASSISTANT)))
        assertFalse(target.copy(userId = 0).matches(session, chapter, user))
    }
}
