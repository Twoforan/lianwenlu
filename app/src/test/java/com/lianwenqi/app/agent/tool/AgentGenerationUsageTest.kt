package com.lianwenqi.app.agent.tool

import com.lianwenqi.app.agent.data.entity.AgentToolExecution
import com.lianwenqi.app.agent.data.entity.AgentToolStatus
import com.lianwenqi.app.agent.planning.AgentModelUsage
import com.lianwenqi.app.ai.CacheRateCalculator
import com.lianwenqi.app.ai.CacheRateState
import org.junit.Assert.*
import org.junit.Test

class AgentGenerationUsageTest {
    private fun execution(
        id: Long = 1,
        taskId: Long = 2,
        nodeId: Long = 3,
        status: String = AgentToolStatus.SUCCEEDED,
        toolName: String = "generate_chapter_content",
        result: String = """{"generationUsage":{"promptTokens":1000,"completionTokens":200,"cachedTokens":800}}"""
    ) = AgentToolExecution(
        id = id, taskId = taskId, nodeId = nodeId, toolName = toolName,
        status = status, resultJson = result, createdAt = 1
    )

    private fun aggregate(vararg executions: AgentToolExecution) =
        AgentGenerationUsage.aggregate(executions.toList(), 2, setOf(3, 4))

    @Test fun fullPersistedResultsAreCountedOnceAcrossRecoveryAndIdempotentReuse() {
        val huge = "正文".repeat(30_000)
        val first = execution(result = """{"text":"$huge","generationUsage":{"promptTokens":1000,"completionTokens":200,"cachedTokens":800}}""")
        val recovered = execution(id = 2, nodeId = 4, toolName = "generate_chapter_synopsis")
        val total = aggregate(first, first, recovered,
            execution(id = 3, taskId = 99), execution(id = 4, nodeId = 99),
            execution(id = 5, toolName = "get_outline"))
        assertEquals(AgentModelUsage(2000, 400, 1600), total)
        assertEquals(AgentModelUsage(2200, 420, 1720),
            AgentGenerationUsage.add(AgentModelUsage(200, 20, 120), total))
        assertEquals(AgentModelUsage(2000, 400, 1600),
            AgentGenerationUsage.add(AgentModelUsage(0, 0, 0), total))
    }

    @Test fun failureCancellationAndUncertainOutcomesKeepReceivedUsage() {
        for (status in listOf(AgentToolStatus.FAILED, AgentToolStatus.CANCELLED, AgentToolStatus.UNCERTAIN)) {
            assertEquals(AgentModelUsage(1000, 200, 800), aggregate(execution(status = status)))
        }
    }

    @Test fun noGenerationRequestDoesNotTurnKnownMainUsageUnknown() {
        val main = AgentModelUsage(100, 10, 60)
        assertNull(aggregate())
        val noRequest = aggregate(execution(status = AgentToolStatus.FAILED, result = "{}"))
        assertNull(noRequest)
        assertEquals(main, AgentGenerationUsage.add(main, noRequest))
        assertNull(aggregate(execution(toolName = "get_outline")))
    }

    @Test fun explicitZeroIsDifferentFromMissingCacheOrPrompt() {
        val zero = aggregate(execution(result = """{"generationUsage":{"promptTokens":1000,"completionTokens":200,"cachedTokens":0}}"""))!!
        assertEquals(0, zero.cachedTokens)
        assertEquals(CacheRateState.ZERO, CacheRateCalculator.of(zero.promptTokens, zero.cachedTokens).state)
        val missingCache = aggregate(execution(result = """{"generationUsage":{"promptTokens":1000,"completionTokens":200}}"""))!!
        assertEquals(-1, AgentGenerationUsage.add(AgentModelUsage(100, 10, 60), missingCache).cachedTokens)
        assertEquals(CacheRateState.UNKNOWN, CacheRateCalculator.of(missingCache.promptTokens, missingCache.cachedTokens).state)
        val missingPrompt = aggregate(execution(result = """{"generationUsage":{"cachedTokens":800}}"""))!!
        assertEquals(-1, missingPrompt.promptTokens)
        assertEquals(CacheRateState.INCOMPLETE, CacheRateCalculator.of(missingPrompt.promptTokens, missingPrompt.cachedTokens).state)
    }

    @Test fun legacyAndMalformedUsageRemainUnknownRatherThanZero() {
        for (json in listOf("{}", "not-json", """{"generationUsage":null}""",
            """{"generationUsage":{"promptTokens":"bad","cachedTokens":-2}}""")) {
            assertEquals(AgentModelUsage(), aggregate(execution(result = json)))
        }
        val prepared = execution(status = AgentToolStatus.CANCELLED,
            result = """{"generationRequest":{"modelId":7}}""")
        assertEquals(AgentModelUsage(), aggregate(prepared))
    }

    @Test fun inconsistentUsageIsNotClampedToAValidHitRate() {
        val usage = aggregate(execution(result = """{"generationUsage":{"promptTokens":100,"cachedTokens":200}}"""))!!
        assertEquals(CacheRateState.ANOMALY, CacheRateCalculator.of(usage.promptTokens, usage.cachedTokens).state)
    }
}
