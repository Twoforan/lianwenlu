package com.lianwenqi.app.agent.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.agent.data.entity.AgentMessage
import com.lianwenqi.app.agent.data.entity.AgentMessageKind
import com.lianwenqi.app.agent.data.entity.AgentMessageRole
import com.lianwenqi.app.appContainer
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Real ViewModel -> DataStore -> production row predicate; no task or model request is started. */
@RunWith(AndroidJUnit4::class)
class AgentMessageCollapseStateTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val container get() = instrumentation.targetContext.appContainer
    private val prefs get() = container.prefs

    private data class CollapseState(
        val allCollapsed: Boolean,
        val expandedIds: Set<Long> = emptySet(),
        val collapsedIds: Set<Long> = emptySet()
    )

    private data class Conversation(
        val sessionId: Long,
        val userId: Long,
        val assistantId: Long,
        val otherId: Long
    ) {
        val messageIds get() = setOf(userId, assistantId, otherId)
    }

    @Test
    fun globalCollapseAllowsIndependentUserAndAssistantExpansionAndRestoresPersistedState() = runBlocking {
        val originalLastSession = prefs.agentLastSessionId.first()
        val ownedSessions = mutableListOf<Long>()
        try {
            // Prevent ViewModel init from restoring or scheduling any existing user task.
            prefs.setAgentLastSessionId(0L)
            val conversation = createConversation(ownedSessions)
            val otherConversation = createConversation(ownedSessions)
            val ordinaryCollapsed = setOf(conversation.assistantId)
            prefs.setAgentMessagesCollapsed(conversation.sessionId, ordinaryCollapsed, true)
            prefs.setAgentAllMessagesCollapsed(otherConversation.sessionId, true)
            prefs.toggleAgentMessageExpandedDuringAllCollapse(otherConversation.sessionId, otherConversation.userId)
            val otherState = readState(otherConversation.sessionId)

            withViewModel(conversation.sessionId) { vm ->
                assertState(vm, conversation, CollapseState(false, collapsedIds = ordinaryCollapsed), ordinaryCollapsed)
                onMain { vm.setAllMessagesCollapsed(true) }
                assertState(vm, conversation, CollapseState(true, collapsedIds = ordinaryCollapsed), conversation.messageIds)

                onMain { vm.toggleMessageCollapsed(conversation.userId) }
                assertState(vm, conversation,
                    CollapseState(true, setOf(conversation.userId), ordinaryCollapsed),
                    setOf(conversation.assistantId, conversation.otherId))

                onMain { vm.toggleMessageCollapsed(conversation.assistantId) }
                assertState(vm, conversation,
                    CollapseState(true, setOf(conversation.userId, conversation.assistantId), ordinaryCollapsed),
                    setOf(conversation.otherId))

                onMain { vm.toggleMessageCollapsed(conversation.userId) }
                assertState(vm, conversation,
                    CollapseState(true, setOf(conversation.assistantId), ordinaryCollapsed),
                    setOf(conversation.userId, conversation.otherId))
                onMain { vm.toggleMessageCollapsed(conversation.assistantId) }
                assertState(vm, conversation, CollapseState(true, collapsedIds = ordinaryCollapsed), conversation.messageIds)

                // Leave an exception persisted before destroying the first ViewModel.
                onMain { vm.toggleMessageCollapsed(conversation.userId) }
                assertState(vm, conversation,
                    CollapseState(true, setOf(conversation.userId), ordinaryCollapsed),
                    setOf(conversation.assistantId, conversation.otherId))
                assertEquals(otherState, readState(otherConversation.sessionId))
            }

            withViewModel(conversation.sessionId) { reopened ->
                assertState(reopened, conversation,
                    CollapseState(true, setOf(conversation.userId), ordinaryCollapsed),
                    setOf(conversation.assistantId, conversation.otherId))

                // Leaving global collapse clears exceptions and restores ordinary per-message preferences.
                onMain { reopened.setAllMessagesCollapsed(false) }
                assertState(reopened, conversation, CollapseState(false, collapsedIds = ordinaryCollapsed), ordinaryCollapsed)
                onMain { reopened.toggleMessageCollapsed(conversation.userId) }
                val bothOrdinaryCollapsed = ordinaryCollapsed + conversation.userId
                assertState(reopened, conversation,
                    CollapseState(false, collapsedIds = bothOrdinaryCollapsed), bothOrdinaryCollapsed)
                onMain { reopened.toggleMessageCollapsed(conversation.userId) }
                assertState(reopened, conversation, CollapseState(false, collapsedIds = ordinaryCollapsed), ordinaryCollapsed)

                onMain { reopened.setAllMessagesCollapsed(true) }
                assertState(reopened, conversation, CollapseState(true, collapsedIds = ordinaryCollapsed), conversation.messageIds)
                onMain { reopened.toggleMessageCollapsed(conversation.assistantId) }
                assertState(reopened, conversation,
                    CollapseState(true, setOf(conversation.assistantId), ordinaryCollapsed),
                    setOf(conversation.userId, conversation.otherId))
                // Applying bulk collapse again must clear exceptions even when the Boolean stays true.
                onMain { reopened.setAllMessagesCollapsed(true) }
                assertState(reopened, conversation, CollapseState(true, collapsedIds = ordinaryCollapsed), conversation.messageIds)

                onMain { reopened.openSession(otherConversation.sessionId) }.join()
                assertState(reopened, otherConversation, otherState,
                    setOf(otherConversation.assistantId, otherConversation.otherId))
                onMain { reopened.openSession(conversation.sessionId) }.join()
                assertState(reopened, conversation, CollapseState(true, collapsedIds = ordinaryCollapsed), conversation.messageIds)
                onMain { reopened.setAllMessagesCollapsed(false) }
                assertState(reopened, conversation, CollapseState(false, collapsedIds = ordinaryCollapsed), ordinaryCollapsed)
            }

            // A third ViewModel must read the cleared exception set, rather than resurrect an old expansion.
            withViewModel(conversation.sessionId) { reopened ->
                assertState(reopened, conversation, CollapseState(false, collapsedIds = ordinaryCollapsed), ordinaryCollapsed)
                onMain { reopened.setAllMessagesCollapsed(true) }
                assertState(reopened, conversation, CollapseState(true, collapsedIds = ordinaryCollapsed), conversation.messageIds)
                assertEquals(otherState, readState(otherConversation.sessionId))
                assertNull(reopened.currentTaskId.value)
                assertFalse(reopened.planning.value)
                assertFalse(reopened.sendingTask.value)
            }
        } finally {
            withContext(NonCancellable) {
                try {
                    ownedSessions.reversed().forEach { sessionId ->
                        try {
                            prefs.setAgentAllMessagesCollapsed(sessionId, false)
                            val ids = container.agentSessionRepository.getMessages(sessionId).map { it.id }
                            prefs.setAgentMessagesCollapsed(sessionId, ids, false)
                        } finally {
                            container.agentSessionRepository.deleteSession(sessionId)
                        }
                    }
                } finally {
                    prefs.setAgentLastSessionId(originalLastSession)
                }
            }
        }
    }

    private suspend fun createConversation(ownedSessions: MutableList<Long>): Conversation {
        val sessionId = container.agentSessionRepository.createSession(
            bookId = null, modelId = null, title = "折叠状态回归-${UUID.randomUUID()}"
        )
        ownedSessions += sessionId
        val dao = container.database.agentDao()
        val userId = dao.insertMessage(AgentMessage(
            sessionId = sessionId, role = AgentMessageRole.USER, kind = AgentMessageKind.USER_INPUT,
            content = "只检查消息收起状态", sequence = 0
        ))
        val assistantId = dao.insertMessage(AgentMessage(
            sessionId = sessionId, role = AgentMessageRole.ASSISTANT, kind = AgentMessageKind.FINAL_ANSWER,
            content = "这是一条已保存的测试回复", sequence = 1
        ))
        val otherId = dao.insertMessage(AgentMessage(
            sessionId = sessionId, role = AgentMessageRole.USER, kind = AgentMessageKind.USER_INPUT,
            content = "这条消息应保持独立", sequence = 2
        ))
        return Conversation(sessionId, userId, assistantId, otherId)
    }

    private suspend fun withViewModel(sessionId: Long, block: suspend (AgentChatViewModel) -> Unit) = coroutineScope {
        val store = ViewModelStore()
        var observer: Job? = null
        var viewModelJob: Job? = null
        try {
            val vm = onMain {
                ViewModelProvider(store, object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T = AgentChatViewModel(container) as T
                })[AgentChatViewModel::class.java]
            }
            viewModelJob = vm.viewModelScope.coroutineContext[Job]
            // Keep WhileSubscribed flows active between assertions, as collectAsState does in AgentChatScreen.
            observer = launch(Dispatchers.Main.immediate) {
                combine(vm.allMessagesCollapsed, vm.expandedDuringAllCollapseMessageIds, vm.collapsedMessageIds) {
                    all, expanded, collapsed -> CollapseState(all, expanded, collapsed)
                }.collect { }
            }
            withTimeout(WAIT_MS) {
                onMain { vm.openSession(sessionId) }.join()
                vm.currentSession.first { it?.id == sessionId }
            }
            block(vm)
        } finally {
            withContext(NonCancellable) {
                observer?.cancelAndJoin()
                onMain { store.clear() }
                withTimeout(WAIT_MS) { viewModelJob?.join() }
            }
        }
    }

    private suspend fun assertState(
        vm: AgentChatViewModel,
        conversation: Conversation,
        expected: CollapseState,
        expectedCollapsedIds: Set<Long>
    ) {
        val actual = withTimeout(WAIT_MS) {
            combine(vm.allMessagesCollapsed, vm.expandedDuringAllCollapseMessageIds, vm.collapsedMessageIds) {
                all, expanded, collapsed -> CollapseState(all, expanded, collapsed)
            }.first { it == expected }
        }
        assertEquals(conversation.sessionId, vm.currentSessionId.value)
        assertEquals(expected, readState(conversation.sessionId))
        val collapsedInUi = conversation.messageIds.filterTo(mutableSetOf()) { messageId ->
            agentMessageIsCollapsed(messageId, actual.allCollapsed, actual.expandedIds, actual.collapsedIds)
        }
        assertEquals(expectedCollapsedIds, collapsedInUi)
    }

    private suspend fun readState(sessionId: Long) = CollapseState(
        prefs.agentAllMessagesCollapsed(sessionId).first(),
        prefs.agentMessagesExpandedDuringAllCollapse(sessionId).first(),
        prefs.agentCollapsedMessageIds(sessionId).first()
    )

    private fun <T> onMain(action: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(action) }
        return requireNotNull(result).getOrThrow()
    }

    private companion object {
        const val WAIT_MS = 10_000L
    }
}
