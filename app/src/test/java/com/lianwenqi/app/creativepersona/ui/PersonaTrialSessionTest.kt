package com.lianwenqi.app.creativepersona.ui

import com.lianwenqi.app.ai.AiError
import com.lianwenqi.app.ai.AiException
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.data.entity.ChatRole
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

/** Pure temporary-session regression tests; no model, provider or app database is opened. */
@OptIn(ExperimentalCoroutinesApi::class)
class PersonaTrialSessionTest {
    @Test fun comparisonFreezesOneResponderAndOnlyChosenAnswerEntersSharedContext() = runTest {
        var preparations = 0
        var failed = false
        val calls = mutableListOf<Pair<String?, List<ChatTurn>>>()
        val session = PersonaTrialSession(this) { model ->
            assertEquals(7L, model); preparations++
            val call: PersonaTrialCall = { persona, turns, _ ->
                calls += persona to turns.toList()
                if (persona == null && !failed) { failed = true; AiResult(false, error = AiError.Network(java.io.IOException("synthetic failure"))) }
                else AiResult(true, content = if (persona == null) "基线回答" else "人格回答${calls.size}")
            }
            call
        }
        session.model(7); session.input("先讨论困境"); session.send("人格甲")
        advanceUntilIdle()
        assertEquals(listOf("先讨论困境", "人格回答1"), session.state.value.sharedTurns.map { it.content })
        session.compare(true); session.input("同一份约束"); session.send("人格乙")
        advanceUntilIdle()
        assertEquals(2, preparations)
        val round = session.state.value.rounds.last()
        val baseline = calls[1]; val persona = calls[2]
        assertNull(baseline.first); assertEquals("人格乙", persona.first)
        assertEquals(baseline.second, persona.second)
        assertEquals(listOf("先讨论困境", "人格回答1", "同一份约束"), persona.second.map { it.content })
        assertTrue(session.state.value.needsContinuation)
        assertEquals(2, session.state.value.sharedTurns.size)
        session.retry(round.id, false); advanceUntilIdle()
        assertEquals(2, preparations)
        assertEquals(baseline, calls.last())
        session.continueWith(round.id, true)
        assertEquals(listOf("先讨论困境", "人格回答1", "同一份约束", "人格回答3"), session.state.value.sharedTurns.map { it.content })
        assertFalse(session.state.value.sharedTurns.any { it.content == "基线回答" })
        session.input("下一轮"); session.send("人格乙"); advanceUntilIdle()
        assertEquals(calls[calls.size - 2].second, calls.last().second)
        assertFalse(calls.last().second.any { it.content == "基线回答" })
    }

    @Test fun clearAndCancellationIgnoreLateDeltaAndLateNonCancellableResponses() = runTest {
        val release = CompletableDeferred<Unit>()
        lateinit var delta: (String, String) -> Unit
        val session = PersonaTrialSession(this) {
            val call: PersonaTrialCall = { _, _, onDelta ->
                delta = requireNotNull(onDelta)
                withContext(NonCancellable) { release.await(); delta("过期流片段", ""); AiResult(true, content = "过期完整答复") }
            }
            call
        }
        session.model(2); session.input("请求"); session.send("人格")
        runCurrent(); assertTrue(session.state.value.running)
        session.clear(); release.complete(Unit); advanceUntilIdle()
        assertEquals(emptyList<PersonaTrialRound>(), session.state.value.rounds)
        assertTrue(session.state.value.sharedTurns.isEmpty())
        assertFalse(session.state.value.running)
        delta("更晚片段", "")
        assertTrue(session.state.value.rounds.isEmpty())
    }

    @Test fun oneBranchCanBeCancelledAndRetriedWithoutRepeatingSuccessfulSibling() = runTest {
        val baselineRelease = CompletableDeferred<Unit>()
        val roleRelease = CompletableDeferred<Unit>()
        val calls = mutableListOf<String?>()
        val session = PersonaTrialSession(this) {
            val call: PersonaTrialCall = { persona, _, _ ->
                calls += persona
                if (persona == null) withContext(NonCancellable) { baselineRelease.await() }
                else roleRelease.await()
                AiResult(true, content = if (persona == null) "基线" else "人格")
            }
            call
        }
        session.model(1); session.compare(true); session.input("约束"); session.send("临时人格")
        runCurrent()
        val id = session.state.value.rounds.single().id
        session.cancel(id, false)
        assertTrue(session.state.value.rounds.single().baseline.cancelled)
        assertTrue(session.state.value.rounds.single().withPersona.running)
        baselineRelease.complete(Unit); roleRelease.complete(Unit); advanceUntilIdle()
        assertEquals("", session.state.value.rounds.single().baseline.text)
        assertTrue(session.state.value.rounds.single().withPersona.usable)
        session.retry(id, false); advanceUntilIdle()
        assertEquals(listOf(null, "临时人格", null), calls)
        assertTrue(session.state.value.rounds.single().baseline.usable)
        session.continueWith(id, false)
        assertEquals(listOf(ChatRole.USER, ChatRole.ASSISTANT), session.state.value.sharedTurns.map { it.role })
        assertEquals("基线", session.state.value.sharedTurns.last().content)
    }

    @Test fun budgetErrorsRemainActionableAndTruncatedDraftDoesNotEnterHistory() = runTest {
        var fail = true
        val session = PersonaTrialSession(this) {
            val call: PersonaTrialCall = { _, _, _ ->
                if (fail) { fail = false; throw IllegalArgumentException("人格超出上下文，请缩短扮演正文后重试。") }
                AiResult(true, content = "未完成稿", truncated = true)
            }
            call
        }
        session.model(1); session.input("问题"); session.send("人格"); advanceUntilIdle()
        val id = session.state.value.rounds.single().id
        assertTrue(session.state.value.rounds.single().withPersona.error.orEmpty().contains("缩短扮演正文"))
        session.retry(id, true); advanceUntilIdle()
        assertTrue(session.state.value.rounds.single().withPersona.truncated)
        assertFalse(session.state.value.rounds.single().withPersona.usable)
        assertTrue(session.state.value.sharedTurns.isEmpty())
    }
}
