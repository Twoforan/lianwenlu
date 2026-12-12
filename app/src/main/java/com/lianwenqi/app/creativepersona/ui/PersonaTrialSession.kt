package com.lianwenqi.app.creativepersona.ui

import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.AiError
import com.lianwenqi.app.ai.AiException
import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.data.entity.ChatRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal typealias PersonaTrialCall = suspend (String?, List<ChatTurn>, ((String, String) -> Unit)?) -> AiResult
internal typealias PersonaTrialPreparer = suspend (Long) -> PersonaTrialCall

internal data class PersonaTrialBranch(
    val text: String = "", val running: Boolean = false, val error: String? = null,
    val cancelled: Boolean = false, val truncated: Boolean = false
) {
    val usable: Boolean get() = !running && error == null && !cancelled && !truncated && text.isNotBlank()
}

internal data class PersonaTrialRound(
    val id: Long, val modelId: Long, val prompt: String, val persona: String,
    val turns: List<ChatTurn>, val comparison: Boolean,
    val baseline: PersonaTrialBranch = PersonaTrialBranch(),
    val withPersona: PersonaTrialBranch = PersonaTrialBranch(),
    val continuedWith: Boolean? = null
)

internal data class PersonaTrialState(
    val input: String = "", val modelId: Long = 0, val comparison: Boolean = false,
    val rounds: List<PersonaTrialRound> = emptyList(), val sharedTurns: List<ChatTurn> = emptyList()
) {
    val running: Boolean get() = rounds.any { it.baseline.running || it.withPersona.running }
    val needsContinuation: Boolean get() = rounds.lastOrNull()?.let { it.comparison && it.continuedWith == null } == true
}

/** Ephemeral only: this class never reads bindings, a chat repository, memory, or saved state. */
internal class PersonaTrialSession(private val scope: CoroutineScope, private val prepare: PersonaTrialPreparer) {
    private val _state = MutableStateFlow(PersonaTrialState())
    val state = _state.asStateFlow()
    private var nextRound = 0L
    private var nextAttempt = 0L
    private val jobs = mutableMapOf<Pair<Long, Boolean>, Job>()
    private val attempts = mutableMapOf<Pair<Long, Boolean>, Long>()
    private val responders = mutableMapOf<Long, PersonaTrialCall>()

    fun input(value: String) { _state.update { it.copy(input = value) } }
    fun model(id: Long) { if (!_state.value.running && _state.value.rounds.isEmpty()) _state.update { it.copy(modelId = id) } }
    fun compare(value: Boolean) { if (!_state.value.running) _state.update { it.copy(comparison = value) } }

    fun send(personaText: String) {
        val before = _state.value
        require(!before.running && !before.needsContinuation) { "请先选择用于继续的回答，或清空试演。" }
        require(before.modelId > 0 && before.input.isNotBlank() && personaText.isNotBlank()) { "请选择模型并输入试演内容。" }
        val prompt = before.input.trim()
        val round = PersonaTrialRound(++nextRound, before.modelId, prompt, personaText,
            before.sharedTurns.toList() + ChatTurn(ChatRole.USER, prompt), before.comparison,
            baseline = PersonaTrialBranch(running = before.comparison), withPersona = PersonaTrialBranch(running = true))
        _state.update { it.copy(input = "", rounds = it.rounds + round) }
        val key = round.id to true
        val attempt = ++nextAttempt
        attempts[key] = attempt
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val frozen = prepare(round.modelId)
                if (attempts[key] != attempt) return@launch
                responders[round.id] = frozen
                attempts.remove(key); jobs.remove(key)
                val current = _state.value.rounds.firstOrNull { it.id == round.id } ?: return@launch
                if (round.comparison && !current.baseline.cancelled) request(round, false)
                if (!current.withPersona.cancelled) request(round, true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val message = trialFailureMessage(error, "模型准备失败，请检查配置后清空重试。")
                if (attempts[key] == attempt) {
                    change(round.id, true) { it.copy(running = false, error = message) }
                    if (round.comparison) change(round.id, false) { it.copy(running = false, error = message) }
                    attempts.remove(key); jobs.remove(key)
                }
            }
        }
        jobs[key] = job
        job.start()
    }

    fun retry(roundId: Long, withPersona: Boolean) {
        val round = _state.value.rounds.lastOrNull()?.takeIf { it.id == roundId } ?: return
        if (round.continuedWith != null || (!round.comparison && !withPersona)) return
        val branch = if (withPersona) round.withPersona else round.baseline
        if (branch.running || branch.usable) return
        request(round, withPersona)
    }

    /** Explicitly choose one answer as the shared history; the other answer is never appended. */
    fun continueWith(roundId: Long, withPersona: Boolean) {
        val round = _state.value.rounds.lastOrNull()?.takeIf { it.id == roundId } ?: return
        if (_state.value.running || round.continuedWith != null) return
        val branch = if (withPersona) round.withPersona else round.baseline
        if (!branch.usable) return
        _state.update { state -> state.copy(
            sharedTurns = round.turns + ChatTurn(ChatRole.ASSISTANT, branch.text),
            rounds = state.rounds.map { if (it.id == roundId) it.copy(continuedWith = withPersona) else it }
        ) }
    }

    fun cancel(roundId: Long? = null, withPersona: Boolean? = null) {
        jobs.keys.toList().filter { (id, branch) -> (roundId == null || id == roundId) && (withPersona == null || (responders.containsKey(id) && branch == withPersona)) }
            .forEach { key ->
                attempts.remove(key)
                jobs.remove(key)?.cancel()
                change(key.first, key.second) { it.copy(running = false, cancelled = true, error = null) }
            }
        _state.update { state -> state.copy(rounds = state.rounds.map { round ->
            round.copy(baseline = if (round.baseline.running && (roundId == null || roundId == round.id) && withPersona != true)
                round.baseline.copy(running = false, cancelled = true) else round.baseline,
                withPersona = if (round.withPersona.running && (roundId == null || roundId == round.id) && withPersona != false)
                    round.withPersona.copy(running = false, cancelled = true) else round.withPersona)
        }) }
    }

    fun clear() {
        cancel()
        responders.clear()
        _state.update { PersonaTrialState(modelId = it.modelId, comparison = it.comparison) }
    }

    private fun change(id: Long, branch: Boolean, transform: (PersonaTrialBranch) -> PersonaTrialBranch) {
        _state.update { state -> state.copy(rounds = state.rounds.map { round ->
            if (round.id != id) round else if (branch) round.copy(withPersona = transform(round.withPersona))
            else round.copy(baseline = transform(round.baseline))
        }) }
    }

    private fun trialFailureMessage(error: Exception, fallback: String): String = when (error) {
        is AiException -> trialResultError(error.error, fallback)
        is IllegalArgumentException -> error.message?.take(200) ?: fallback
        else -> fallback
    }

    private fun trialResultError(error: AiError?, fallback: String): String = when (error) {
        is AiError.Server -> "试演供应商返回错误 ${error.code}，请检查模型配置或稍后重试。"
        is AiError.Unknown, null -> fallback
        else -> error.userMessage
    }

    private fun request(round: PersonaTrialRound, withPersona: Boolean) {
        val frozen = responders[round.id] ?: return
        val key = round.id to withPersona
        val attempt = ++nextAttempt
        attempts[key] = attempt
        change(round.id, withPersona) { PersonaTrialBranch(running = true) }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val result = frozen(if (withPersona) round.persona else null, round.turns) { delta, _ ->
                    if (attempts[key] == attempt && delta.isNotEmpty()) change(round.id, withPersona) { it.copy(text = it.text + delta) }
                }
                if (attempts[key] != attempt) return@launch
                change(round.id, withPersona) { previous -> previous.copy(
                    text = result.content.ifBlank { result.partialContent.ifBlank { previous.text } }, running = false,
                    error = if (!result.success) trialResultError(result.error, "本分支未完成，请重试。")
                    else if (result.content.isBlank()) "模型未返回正文，请重试本分支。" else null,
                    truncated = result.truncated
                ) }
                if (!round.comparison) continueWith(round.id, true)
            } catch (cancelled: CancellationException) {
                if (attempts[key] == attempt) change(round.id, withPersona) { it.copy(running = false, cancelled = true) }
                throw cancelled
            } catch (error: Exception) {
                val message = trialFailureMessage(error, "试演请求失败，请检查模型配置后重试本分支。")
                if (attempts[key] == attempt) change(round.id, withPersona) { it.copy(running = false, error = message) }
            } finally {
                if (attempts[key] == attempt) { attempts.remove(key); jobs.remove(key) }
            }
        }
        jobs[key] = job
        job.start()
    }
}
