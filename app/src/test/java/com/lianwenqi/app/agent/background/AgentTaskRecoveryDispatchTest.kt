package com.lianwenqi.app.agent.background

import androidx.work.ExistingWorkPolicy
import com.lianwenqi.app.agent.execution.AgentRunOutcome
import org.junit.Assert.assertEquals
import org.junit.Test

class AgentTaskRecoveryDispatchTest {

    @Test
    fun leaseLostWorkerOutcomeIsRetryable() {
        val outcome = AgentRunOutcome(
            taskId = 7L,
            type = AgentRunOutcome.LEASE_LOST,
            message = "lease expired"
        )

        assertEquals(AgentTaskWorkerDisposition.RETRY, outcome.workerDisposition())
    }

    @Test
    fun failedOutcomeRemainsPermanentAndNonExecutionOutcomesSucceed() {
        assertEquals(
            AgentTaskWorkerDisposition.FAILURE,
            AgentRunOutcome(7L, AgentRunOutcome.FAILED).workerDisposition()
        )
        assertEquals(
            AgentTaskWorkerDisposition.SUCCESS,
            AgentRunOutcome(7L, AgentRunOutcome.NO_OP).workerDisposition()
        )
    }

    @Test
    fun recoveryReplacesStaleWorkButOrdinaryEnqueueKeepsDeduplication() {
        assertEquals(ExistingWorkPolicy.REPLACE, taskWorkPolicy(recovery = true))
        assertEquals(ExistingWorkPolicy.KEEP, taskWorkPolicy(recovery = false))
    }
}
