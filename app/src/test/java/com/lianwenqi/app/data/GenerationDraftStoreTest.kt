package com.lianwenqi.app.data

import java.io.File
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GenerationDraftStoreTest {
    @get:Rule val directory = TemporaryFolder()
    private fun file() = File(directory.root, "drafts.json")
    private fun draft(id: String = "draft", content: String = "已生成的正文") =
        GenerationDraft(id, sessionId = 1L, userMessageId = 2L, content = content, reasoning = "思考内容")

    @Test fun newProcessRecoversContentAndReasoningButCurrentProcessRemainsGenerating() = runTest {
        val first = GenerationDraftStore(file(), "process-a")
        first.upsert(draft())
        assertTrue(first.recoverGenerating().isEmpty())
        assertEquals(GenerationDraft.STATUS_GENERATING, first.all().single().status)
        val restarted = GenerationDraftStore(file(), "process-b")
        val recovered = restarted.recoverGenerating().single()
        assertEquals("已生成的正文", recovered.content)
        assertEquals("思考内容", recovered.reasoning)
        assertEquals(GenerationDraft.STATUS_INTERRUPTED, recovered.status)
        assertEquals(recovered, restarted.recoverGenerating().single())
    }

    @Test fun interruptedReplacementRestoresBackupInsteadOfLosingAllDrafts() = runTest {
        val path = file()
        val store = GenerationDraftStore(path, "a")
        store.upsert(draft())
        assertTrue(path.renameTo(File(directory.root, "drafts.json.bak")))
        path.writeText("unfinished replacement")
        val recovered = GenerationDraftStore(path, "b").recoverGenerating().single()
        assertEquals("已生成的正文", recovered.content)
        assertFalse(File(directory.root, "drafts.json.bak").exists())
    }

    @Test fun corruptFileIsPreservedAndCannotBeSilentlyOverwritten() = runTest {
        val path = file()
        path.writeText("corrupt content")
        val store = GenerationDraftStore(path, "a")
        try {
            store.upsert(draft())
            fail("corrupt file must not be treated as an empty store")
        } catch (_: IOException) {
            assertEquals("corrupt content", path.readText())
        }
    }

    @Test fun consumingTwiceRestoresOnlyOnceAndLeavesOtherSessionsUntouched() = runTest {
        val store = GenerationDraftStore(file(), "a")
        store.upsert(draft().copy(status = GenerationDraft.STATUS_STOPPED))
        store.upsert(draft("other").copy(sessionId = 3L))
        var count = 0
        val one = async { store.consume("draft") { count++ } }
        val two = async { store.consume("draft") { count++ } }
        one.await(); two.await()
        assertEquals(1, count)
        assertEquals("other", store.all().single().id)
        assertEquals(store.all(), store.drafts.value)
    }

    @Test fun failedRestoreRetainsOriginalDraft() = runTest {
        val store = GenerationDraftStore(file(), "a")
        store.upsert(draft().copy(status = GenerationDraft.STATUS_INTERRUPTED))
        try {
            store.consume("draft") { throw IOException("database unavailable") }
            fail("restore must fail")
        } catch (_: IOException) {
            assertEquals("已生成的正文", store.all().single().content)
        }
    }
}
