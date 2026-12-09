package com.lianwenqi.app.data

import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class GenerationDraftWriterTest {
    @get:Rule val directory = TemporaryFolder()
    private fun store() = GenerationDraftStore(File(directory.root, "drafts.json"), "process")
    private fun draft(id: String) = GenerationDraft(id, sessionId = 1L)

    @Test fun stopFlushesLatestSnapshotAndLateCallbacksCannotAffectNextRequest() = runTest {
        val store = store()
        val old = GenerationDraftWriter(store, backgroundScope, draft("old"))
        old.record("旧正文最后一段", "旧思考")
        val stopped = old.finish(GenerationDraft.STATUS_STOPPED, "用户停止")
        val next = GenerationDraftWriter(store, backgroundScope, draft("next"))
        next.record("新正文", "新思考")
        old.record("迟到的旧回调", "迟到的思考")
        stopped.await()
        next.finish(GenerationDraft.STATUS_INTERRUPTED, "断网").await()
        val rows = store.all().associateBy { it.id }
        assertEquals("旧正文最后一段", rows.getValue("old").content)
        assertEquals(GenerationDraft.STATUS_STOPPED, rows.getValue("old").status)
        assertEquals("新正文", rows.getValue("next").content)
        assertEquals("新思考", rows.getValue("next").reasoning)
    }

    @Test fun successfulCommitRemovesCheckpointAndCannotBeResurrectedByPendingWrites() = runTest {
        val store = store()
        val writer = GenerationDraftWriter(store, backgroundScope, draft("done"))
        writer.record("完整正文", "完整思考")
        writer.finish().await()
        writer.record("迟到片段", "")
        advanceTimeBy(1_000)
        runCurrent()
        assertTrue(store.all().isEmpty())
        assertTrue(store.recoverGenerating().isEmpty())
    }

    @Test fun finishIsIdempotentAndReasoningOnlyDraftIsRetained() = runTest {
        val store = store()
        val writer = GenerationDraftWriter(store, backgroundScope, draft("reasoning"))
        writer.record("", "只有思考")
        val first = writer.finish(GenerationDraft.STATUS_INTERRUPTED, "断网")
        assertSame(first, writer.finish())
        first.await()
        assertEquals("只有思考", store.all().single().reasoning)
        val empty = GenerationDraftWriter(store, backgroundScope, draft("empty"))
        empty.finish(GenerationDraft.STATUS_STOPPED).await()
        assertEquals(1, store.all().size)
    }
}
