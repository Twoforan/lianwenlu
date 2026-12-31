package com.lianwenqi.app.agent.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.agent.novel.AgentNovelTarget
import com.lianwenqi.app.appContainer
import com.lianwenqi.app.data.ChatAttachment
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real upload/send -> offer coverage, intended for the isolated com.lianwenqi.app.noveltest APK.
 * Each test opens its own unbound, model-less Room session. No valid extraction is started,
 * and ordinary sends cannot reach planning/execution without a model or a bound book.
 */
@RunWith(AndroidJUnit4::class)
class AgentNovelExtractionOfferTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val container get() = context.appContainer

    private data class PreferencesSnapshot(
        val lastSessionId: Long,
        val taskModelId: Long,
        val activeModelId: Long
    )

    private var originalPreferences: PreferencesSnapshot? = null
    private var testSessionId = 0L
    private var store: ViewModelStore? = null
    private var viewModelJob: Job? = null
    private lateinit var viewModel: AgentChatViewModel
    private val operations = mutableListOf<Job>()
    private val sourceFiles = mutableListOf<File>()
    private val importedFiles = mutableSetOf<File>()

    @Before
    fun openTemporaryUnboundSessionWithoutModel() = runBlocking {
        originalPreferences = PreferencesSnapshot(
            lastSessionId = container.prefs.agentLastSessionId.first(),
            taskModelId = container.prefs.agentTaskModelId.first(),
            activeModelId = container.prefs.activeModelId.first()
        )
        // Prevent init from restoring any existing task, and disable both model fallbacks.
        container.prefs.setAgentLastSessionId(0L)
        container.prefs.setAgentTaskModelId(0L)
        container.prefs.setActiveModelId(0L)
        testSessionId = container.agentSessionRepository.createSession(
            bookId = null,
            modelId = null,
            title = "拆书入口测试-${UUID.randomUUID()}"
        )
        onMain {
            val viewModelStore = ViewModelStore().also { store = it }
            viewModel = ViewModelProvider(viewModelStore, object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    AgentChatViewModel(container) as T
            })[AgentChatViewModel::class.java]
            viewModelJob = viewModel.viewModelScope.coroutineContext[Job]
        }
        val openJob = onMain { viewModel.openSession(testSessionId) }.also { operations += it }
        withTimeout(WAIT_MS) {
            openJob.join()
            viewModel.currentSessionId.first { it == testSessionId }
            viewModel.currentSession.first { it?.id == testSessionId }
        }
        val session = requireNotNull(container.agentSessionRepository.getSession(testSessionId))
        assertNull(session.bookId)
        assertNull(session.modelId)
        assertEquals(0L, viewModel.currentModelId.first())
        assertNoTaskOrMessageCreated()
    }

    @After
    fun clearViewModelAndRemoveOnlyOwnedDataThenRestorePreferences() = runBlocking {
        try {
            try {
                // Let owned imports publish their cached paths before cancelling the scope.
                withTimeout(WAIT_MS) { operations.forEach { it.join() } }
            } finally {
                onMain { store?.clear() }
                withTimeout(WAIT_MS) { viewModelJob?.join() }
            }
        } finally {
            try {
                if (::viewModel.isInitialized) {
                    onMain {
                        viewModel.pendingAttachments.value.toList().forEach {
                            importedFiles += File(it.path)
                            viewModel.removeAttachment(it)
                        }
                    }
                }
            } finally {
                try {
                    importedFiles.forEach { it.delete() }
                    sourceFiles.forEach { it.delete() }
                } finally {
                    try {
                        if (testSessionId > 0L) {
                            container.agentSessionRepository.deleteSession(testSessionId)
                        }
                    } finally {
                        originalPreferences?.let { original ->
                            try {
                                container.prefs.setActiveModelId(original.activeModelId)
                            } finally {
                                try {
                                    container.prefs.setAgentTaskModelId(original.taskModelId)
                                } finally {
                                    container.prefs.setAgentLastSessionId(original.lastSessionId)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun revisionSwitchFollowsSessionWithoutCarryingOverPermissionsOrStartingTasks() = runBlocking {
        val other = container.agentSessionRepository.createSession(null, null, title = "临时会话-${UUID.randomUUID()}")
        try {
            onMain {
                viewModel.setRevisionMode(true)
                viewModel.toggleOutline(17)
            }
            withTimeout(WAIT_MS) { viewModel.currentSession.first { it?.revisionMode == true } }
            assertEquals(setOf(17L), viewModel.scopeFor(1).readIds)
            withTimeout(WAIT_MS) { onMain { viewModel.openSession(other) }.join() }
            assertFalse(viewModel.revisionMode.value)
            assertNull(viewModel.scopeFor(1).readIds)
            withTimeout(WAIT_MS) { onMain { viewModel.openSession(testSessionId) }.join() }
            assertTrue(viewModel.revisionMode.value)
            assertNoTaskOrMessageCreated()
        } finally { container.agentSessionRepository.deleteSession(other) }
    }

    @Test
    fun revisionModePreservesDraftAndDoesNotOfferLegacyExtraction() = runBlocking {
        onMain { viewModel.setInput("保留未来规划") }
        attachText("正文".repeat(55_000))
        assertTrue(viewModel.novelExtractionOffer.value != null)
        onMain { viewModel.setRevisionMode(true) }
        assertNull(viewModel.novelExtractionOffer.value)
        attachText("原文".repeat(55_000))
        assertNull(viewModel.novelExtractionOffer.value)
        sendAndWait()
        assertEquals("保留未来规划", viewModel.input.value)
        assertEquals(2, viewModel.pendingAttachments.value.size)
        assertNull(viewModel.novelExtractionOffer.value)
        withTimeout(WAIT_MS) { viewModel.currentSession.first { it?.revisionMode == true } }
        onMain { viewModel.toggleOutline(9); viewModel.removeOutline(9) }
        assertTrue(viewModel.scopeFor(1).readIds?.isEmpty() == true)
        onMain { viewModel.readEntireOutline() }
        assertNull(viewModel.scopeFor(1).readIds)
        assertNoTaskOrMessageCreated()
    }

    @Test
    fun pastedTextAbove100kOffersOnlyAfterSendWithoutCreatingTask() = runBlocking {
        val text = "文".repeat(100_001)
        onMain { viewModel.setInput(text) }
        assertNull(viewModel.novelExtractionOffer.value)

        sendAndWait()

        val offer = requireOffer(100_001L)
        assertEquals(text, offer.inputSnapshot)
        assertTrue(offer.attachments.isEmpty())
        assertEquals(text, viewModel.input.value)
        assertTrue(viewModel.pendingAttachments.value.isEmpty())
        assertNull(viewModel.planError.value)
        assertNoTaskOrMessageCreated()
    }

    @Test
    fun pastedTextAtExactly100kDoesNotOffer() = runBlocking {
        val text = "文".repeat(100_000)
        onMain { viewModel.setInput(text) }

        sendAndWait()

        assertNull(viewModel.novelExtractionOffer.value)
        assertEquals(text, viewModel.input.value)
        assertTrue(viewModel.pendingAttachments.value.isEmpty())
        assertTrue(viewModel.planError.value.orEmpty().contains("任务目标过长"))
        assertNoTaskOrMessageCreated()
    }

    @Test
    fun uploadedTextAtExactly100kDoesNotOfferOnUploadOrSend() = runBlocking {
        val attachment = attachText("文".repeat(100_000))
        assertNull(viewModel.novelExtractionOffer.value)

        sendAndWait()

        assertNull(viewModel.novelExtractionOffer.value)
        assertEquals(listOf(attachment), viewModel.pendingAttachments.value)
        assertEquals("请先选择可用的模型", viewModel.planError.value)
        assertNoTaskOrMessageCreated()
    }

    @Test
    fun two60kAttachmentsAutomaticallyOfferAfterSecondUpload() = runBlocking {
        val first = attachText("甲".repeat(60_000))
        assertNull(viewModel.novelExtractionOffer.value)
        assertNoTaskOrMessageCreated()

        val second = attachText("乙".repeat(60_000))

        val offer = requireOffer(120_000L)
        assertEquals("", offer.inputSnapshot)
        assertEquals(listOf(first, second), offer.attachments)
        assertEquals(offer.attachments, viewModel.pendingAttachments.value)
        assertNull(viewModel.planError.value)
        assertNoTaskOrMessageCreated()
    }

    @Test
    fun pastedPlainCharacterCountExcludesAsciiAndUnicodeWhitespace() = runBlocking {
        // Includes CR/LF, tabs, full-width and non-breaking spaces; raw length is > 100k.
        val atBoundary = "字 \t\r\n\u3000\u00a0".repeat(100_000)
        assertTrue(atBoundary.length > 100_000)
        onMain { viewModel.setInput(atBoundary) }
        sendAndWait()
        assertNull(viewModel.novelExtractionOffer.value)
        assertNoTaskOrMessageCreated()

        val aboveBoundary = atBoundary + "终"
        onMain { viewModel.setInput(aboveBoundary) }
        sendAndWait()

        val offer = requireOffer(100_001L)
        assertEquals(aboveBoundary, offer.inputSnapshot)
        assertTrue(offer.attachments.isEmpty())
        assertNoTaskOrMessageCreated()
    }

    @Test
    fun uploadedPlainCharacterCountExcludesWhitespaceAndShortInstructions() = runBlocking {
        val attachment = attachText("字 \t\r\n\u3000\u00a0".repeat(100_000))
        assertNull(viewModel.novelExtractionOffer.value)
        onMain { viewModel.setInput("拆书") }

        sendAndWait()

        val offer = requireOffer(100_000L)
        assertEquals("拆书", offer.inputSnapshot)
        assertEquals(listOf(attachment), offer.attachments)
        assertNoTaskOrMessageCreated()
    }

    @Test
    fun explicitExtractionRequestWithShortAttachmentOffersOnSend() = runBlocking {
        onMain { viewModel.setInput("拆书") }
        val attachment = attachText("短篇正文")
        // Upload considers size only, even when the existing input contains explicit intent.
        assertNull(viewModel.novelExtractionOffer.value)

        sendAndWait()

        val offer = requireOffer(4L)
        assertEquals("拆书", offer.inputSnapshot)
        assertEquals(listOf(attachment), offer.attachments)
        assertEquals("拆书", viewModel.input.value)
        assertNoTaskOrMessageCreated()
    }

    @Test
    fun dismissKeepsInputAndPendingAttachments() = runBlocking {
        val input = "保留输入"
        onMain { viewModel.setInput(input) }
        val attachment = attachText("文".repeat(100_001))
        val offer = requireOffer(100_001L)

        onMain { viewModel.dismissNovelExtraction() }

        assertNull(viewModel.novelExtractionOffer.value)
        assertEquals(input, viewModel.input.value)
        assertEquals(offer.attachments, viewModel.pendingAttachments.value)
        assertEquals(listOf(attachment), viewModel.pendingAttachments.value)
        assertTrue(File(attachment.path).isFile)
        assertNull(viewModel.planError.value)
        assertNoTaskOrMessageCreated()
    }

    @Test
    fun overlongCustomRequirementsRejectStartAndKeepTheOfferInputAndAttachments() = runBlocking {
        val attachment = attachText("文".repeat(100_001))
        val offer = requireOffer(100_001L)
        onMain {
            viewModel.startNovelExtraction(
                setOf(AgentNovelTarget.WORLD),
                "规".repeat(com.lianwenqi.app.agent.novel.AgentNovelExtractionPlans.MAX_CUSTOM_REQUIREMENTS_CHARS + 1)
            )
        }

        assertSame(offer, viewModel.novelExtractionOffer.value)
        assertEquals("", viewModel.input.value)
        assertEquals(listOf(attachment), viewModel.pendingAttachments.value)
        assertTrue(viewModel.planError.value.orEmpty().contains("拆书要求过长"))
        assertNoTaskOrMessageCreated()
    }

    @Test
    fun removingAttachmentRevokesOfferAndKeepsOtherPendingFile() = runBlocking {
        val first = attachText("甲".repeat(60_000))
        val second = attachText("乙".repeat(60_000))
        requireOffer(120_000L)

        onMain { viewModel.removeAttachment(first) }

        assertNull(viewModel.novelExtractionOffer.value)
        assertEquals(listOf(second), viewModel.pendingAttachments.value)
        assertFalse(File(first.path).exists())
        assertTrue(File(second.path).isFile)
        sendAndWait()
        assertNull(viewModel.novelExtractionOffer.value)
        assertEquals("请先选择可用的模型", viewModel.planError.value)
        assertNoTaskOrMessageCreated()
    }

    @Test
    fun changedInputMakesStartRejectStaleSnapshotWithoutStartingTask() = runBlocking {
        onMain { viewModel.setInput("拆书") }
        val attachment = attachText("短篇正文")
        sendAndWait()
        val offer = requireOffer(4L)
        val changedInput = "修改后的输入，先不要处理"

        onMain {
            viewModel.setInput(changedInput)
            // A valid selection and a still-present stale offer exercise the snapshot guard.
            assertSame(offer, viewModel.novelExtractionOffer.value)
            viewModel.startNovelExtraction(setOf(AgentNovelTarget.CONTENT))
        }

        assertNull(viewModel.novelExtractionOffer.value)
        assertEquals("输入或附件已变化，请重新发送以确认拆书范围", viewModel.planError.value)
        assertEquals(changedInput, viewModel.input.value)
        assertEquals(listOf(attachment), viewModel.pendingAttachments.value)
        assertTrue(File(attachment.path).isFile)
        assertFalse(viewModel.sendingTask.value)
        assertFalse(viewModel.planning.value)
        assertNull(viewModel.executingTaskId.value)
        assertNoTaskOrMessageCreated()
    }

    private suspend fun attachText(text: String): ChatAttachment {
        val source = File.createTempFile("agent-novel-offer-", ".txt", context.cacheDir)
            .also { sourceFiles += it }
        source.writeText(text, Charsets.UTF_8)
        val job = onMain { viewModel.attachFile(Uri.fromFile(source), source.name) }
            .also { operations += it }
        withTimeout(WAIT_MS) { job.join() }
        assertFalse("Attachment import was cancelled", job.isCancelled)
        assertNull("Real AttachmentStore import failed", viewModel.planError.value)
        val attachment = viewModel.pendingAttachments.value.single { it.name == source.name }
        importedFiles += File(attachment.path)
        assertEquals("file", attachment.type)
        assertTrue("AttachmentStore must create its own persisted copy", attachment.path != source.absolutePath)
        assertTrue(File(attachment.path).isFile)
        assertEquals(text, File(attachment.path).readText(Charsets.UTF_8))
        return attachment
    }

    private suspend fun sendAndWait() {
        onMain {
            viewModel.clearPlanError()
            viewModel.sendTask()
        }
        // Wait for an observable outcome as well as idle, rather than accepting initial false.
        withTimeout(WAIT_MS) {
            combine(viewModel.sendingTask, viewModel.novelExtractionOffer, viewModel.planError) {
                    sending, offer, error ->
                !sending && (offer != null || error != null)
            }.first { it }
        }
    }

    private fun requireOffer(expectedCharCount: Long): AgentNovelExtractionOffer {
        val offer = requireNotNull(viewModel.novelExtractionOffer.value) { "Expected extraction offer" }
        assertEquals(expectedCharCount, offer.charCount)
        assertEquals(testSessionId, requireNotNull(offer.sessionId))
        return offer
    }

    private suspend fun assertNoTaskOrMessageCreated() {
        assertEquals(testSessionId, requireNotNull(viewModel.currentSessionId.value))
        assertNull(viewModel.currentTaskId.value)
        assertFalse(viewModel.sendingTask.value)
        assertFalse(viewModel.planning.value)
        assertTrue(container.agentTaskRepository.tasksOfSession(testSessionId).isEmpty())
        assertTrue(container.agentSessionRepository.getMessages(testSessionId).isEmpty())
        assertNull(requireNotNull(container.agentSessionRepository.getSession(testSessionId)).lastTaskId)
    }

    private fun <T> onMain(action: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(action) }
        return requireNotNull(result).getOrThrow()
    }

    private companion object {
        const val WAIT_MS = 10_000L
    }
}
