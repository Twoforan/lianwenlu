package com.lianwenqi.app.agent.write

import org.junit.Assert.*
import org.junit.Test

class AgentCreatedChapterSnapshotTest {
    private val meta = AgentChapterSnapshot(11, 22, "导入章节", "初始梗概", contentLength = 5)

    @Test fun initialBodyIsIncludedExactlyInUndoSnapshot() {
        val body = "  原文\r\n😀\t\n"
        val after = createdChapterAfterSnapshot(meta, body)
        assertEquals(body, after.content)
        assertEquals(body.length, after.contentLength)
        assertTrue(after.contentIncluded)
        assertTrue(createdChapterMatchesSnapshot(after, meta, body))
        assertFalse(createdChapterMatchesSnapshot(after, meta, body.replace("原文", "改文")))
    }

    @Test fun laterTitleSynopsisOrBookChangesBlockUndo() {
        val body = "原文"
        val after = createdChapterAfterSnapshot(meta, body)
        assertFalse(createdChapterMatchesSnapshot(after, meta.copy(title = "作者改标题"), body))
        assertFalse(createdChapterMatchesSnapshot(after, meta.copy(summary = "作者改梗概"), body))
        assertFalse(createdChapterMatchesSnapshot(after, meta.copy(bookId = 23), body))
    }

    @Test fun oldEmptyChapterSnapshotsAreCompatibleButNeverDeleteEditedWhitespace() {
        val legacy = meta.copy(contentLength = 0, contentIncluded = false)
        assertTrue(createdChapterMatchesSnapshot(legacy, meta, ""))
        assertFalse(createdChapterMatchesSnapshot(legacy, meta, " "))
    }
}
