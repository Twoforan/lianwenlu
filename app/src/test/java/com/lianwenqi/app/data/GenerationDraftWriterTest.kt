package com.lianwenqi.app.data

import java.io.File
import kotlinx.coroutines.CompletableDeferred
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

    @Test fun stoppedReplyIsSavedBeforeCheckpointRemovalAndLateCallbacksCannotResurrectIt() = runTest {
        val store = store()
        val errors = mutableListOf<Throwable>()
        val writer = GenerationDraftWriter(store, backgroundScope, draft("stopped"), onError = { errors += it })
        writer.record("停止前最后一段正文", "停止前最后一段思考")
        val allowSave = CompletableDeferred<Unit>()
        val callbackEntered = CompletableDeferred<GenerationDraft>()
        var savedReply: GenerationDraft? = null
        val finished = writer.finish(
            status = GenerationDraft.STATUS_STOPPED,
            error = "用户停止",
            persistReply = { snapshot ->
                callbackEntered.complete(snapshot)
                allowSave.await()
                savedReply = snapshot
            }
        )
        runCurrent()
        val snapshot = callbackEntered.await()
        assertEquals("停止前最后一段正文", snapshot.content)
        assertEquals("停止前最后一段思考", snapshot.reasoning)
        assertEquals(GenerationDraft.STATUS_STOPPED, snapshot.status)
        assertEquals("用户停止", snapshot.error)
        val checkpoint = store.all().single()
        assertEquals(snapshot.copy(ownerId = checkpoint.ownerId, updatedAt = checkpoint.updatedAt,
            status = GenerationDraft.STATUS_GENERATING), checkpoint)
        assertFalse(checkpoint.recoverable)
        assertNull(savedReply)
        assertFalse(finished.isCompleted)

        writer.record("保存期间迟到的正文", "保存期间迟到的思考")
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(checkpoint, store.all().single())
        allowSave.complete(Unit)
        finished.await()
        assertEquals(snapshot, savedReply)
        assertTrue(store.all().isEmpty())

        writer.record("保存后迟到的正文", "保存后迟到的思考")
        assertSame(finished, writer.finish(GenerationDraft.STATUS_INTERRUPTED, "迟到的失败"))
        advanceTimeBy(1_000)
        runCurrent()
        assertTrue(store.all().isEmpty())
        assertTrue(store.recoverGenerating().isEmpty())
        assertTrue(errors.isEmpty())
    }

    @Test fun stoppedReplySaveFailureRetainsLatestCheckpointAndReportsError() = runTest {
        val store = store()
        val errors = mutableListOf<Throwable>()
        val writer = GenerationDraftWriter(store, backgroundScope, draft("save-failed"), onError = { errors += it })
        val failure = IllegalStateException("回复保存失败")
        writer.record("需要保留的正文", "需要保留的思考")
        var attempts = 0
        val finished = writer.finish(
            status = GenerationDraft.STATUS_STOPPED,
            error = "用户停止",
            persistReply = {
                attempts++
                throw failure
            }
        )
        finished.await()
        assertEquals(1, attempts)
        assertSame(failure, errors.single())
        val checkpoint = store.all().single()
        assertEquals("save-failed", checkpoint.id)
        assertEquals("需要保留的正文", checkpoint.content)
        assertEquals("需要保留的思考", checkpoint.reasoning)
        assertEquals(GenerationDraft.STATUS_STOPPED, checkpoint.status)
        assertEquals("用户停止", checkpoint.error)
        assertTrue(checkpoint.recoverable)

        writer.record("迟到的正文", "迟到的思考")
        assertSame(finished, writer.finish())
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(checkpoint, store.all().single())
        assertEquals(1, attempts)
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
