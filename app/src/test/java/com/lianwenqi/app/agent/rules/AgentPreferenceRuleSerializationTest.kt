package com.lianwenqi.app.agent.rules

import com.lianwenqi.app.agent.data.agentJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AgentPreferenceRuleSerializationTest {
    @Test
    fun oldWriteSnapshotWithoutNameStillMatchesUnmodifiedMigratedRule() {
        val oldSnapshot = """{"id":7,"content":"保持人物语气","enabled":true,"createdAt":11,"updatedAt":22}"""
        val decoded = agentJson.decodeFromString(AgentPreferenceRule.serializer(), oldSnapshot)
        val migrated = AgentPreferenceRule(id = 7, content = "保持人物语气", enabled = true, createdAt = 11, updatedAt = 22)
        assertEquals(migrated, decoded)
        assertEquals("规则 #7", decoded.displayName)
        assertNotEquals(decoded, migrated.copy(name = "人设规则"))
    }

    @Test
    fun namedSnapshotRoundTripsIncludingQuotesUnicodeAndLineBreaksInContent() {
        val rule = AgentPreferenceRule(
            id = 7, content = "第一行\n第二行🌙", enabled = true, createdAt = 11, updatedAt = 22, name = "人设「对话」规则"
        )
        val snapshot = agentJson.encodeToString(AgentPreferenceRule.serializer(), rule)
        assertEquals(rule, agentJson.decodeFromString(AgentPreferenceRule.serializer(), snapshot))
        assertEquals(rule.name, rule.displayName)
    }
}
