package com.lianwenqi.app.agent.tool

import com.lianwenqi.app.agent.model.AgentToolCallInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentPreviewToolIdempotencyTest {
    private val previewNames = listOf(
        "preview_chapter_content", "preview_outline", "preview_synopsis"
    )

    private fun key(
        name: String,
        arguments: String = """{"title":"草稿","text":"内容"}""",
        callId: String = "call_0",
        taskId: Long = 17L
    ): String = agentToolIdempotencyKey(
        taskId,
        callId,
        AgentToolCallInfo(callId, name, arguments)
    )

    @Test
    fun threePreviewToolsWithSameUpstreamCallIdHaveIndependentKeys() {
        val keys = previewNames.map { key(it) }
        assertEquals(3, keys.toSet().size)
        assertTrue(keys.all { it.startsWith("task:17:call_0:preview:") })
    }

    @Test
    fun samePreviewCallIdWithDifferentArgumentsDoesNotReuseAnotherDraft() {
        previewNames.forEach { name ->
            assertNotEquals(
                key(name, """{"title":"初稿","text":"第一版"}"""),
                key(name, """{"title":"初稿","text":"第二版"}""")
            )
        }
    }

    @Test
    fun exactPreviewCallRetryKeepsItsStableKey() {
        previewNames.forEach { name ->
            val call = AgentToolCallInfo("call_0", name, """{"title":"草稿","text":"正文"}""")
            assertEquals(
                agentToolIdempotencyKey(17L, call.id, call),
                agentToolIdempotencyKey(17L, call.id, call.copy())
            )
        }
    }

    @Test
    fun taskAndOriginalCallIdRemainPartOfPreviewIdentity() {
        previewNames.forEach { name ->
            assertNotEquals(key(name), key(name, taskId = 18L))
            assertNotEquals(key(name), key(name, callId = "call_1"))
        }
    }

    @Test
    fun existingReadGenerateAndWriteToolsKeepTheirExactLegacyKey() {
        listOf("get_outline", "generate_chapter_content", "create_chapter", "preview_other").forEach { name ->
            assertEquals("task:17:call_0", key(name))
            assertEquals("task:17:auto_legacy_hash", key(name, callId = "auto_legacy_hash"))
            assertEquals("task:18:custom_id", key(name, callId = "custom_id", taskId = 18L))
            assertEquals("task:17:call_0", key(name, arguments = "{\"other\":true}"))
        }
    }
}
