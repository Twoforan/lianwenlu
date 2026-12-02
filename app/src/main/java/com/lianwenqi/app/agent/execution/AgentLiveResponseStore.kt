package com.lianwenqi.app.agent.execution

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** In-memory user-facing response text streamed by an active Agent task. */
class AgentLiveResponseStore {
    private val mutableResponses = MutableStateFlow<Map<Long, String>>(emptyMap())
    val responses: StateFlow<Map<Long, String>> = mutableResponses.asStateFlow()

    fun begin(taskId: Long) {
        mutableResponses.update { it + (taskId to "") }
    }

    fun append(taskId: Long, delta: String) {
        if (delta.isEmpty()) return
        mutableResponses.update { current ->
            val next = current[taskId].orEmpty() + delta
            current + (taskId to next.takeLast(MAX_RESPONSE_CHARS))
        }
    }

    fun clear(taskId: Long) {
        mutableResponses.update { it - taskId }
    }

    private companion object {
        const val MAX_RESPONSE_CHARS = 16_000
    }
}
