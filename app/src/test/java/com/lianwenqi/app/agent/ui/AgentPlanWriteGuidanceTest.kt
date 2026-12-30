package com.lianwenqi.app.agent.ui

import com.lianwenqi.app.agent.data.entity.AgentTaskStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentPlanWriteGuidanceTest {
    @Test
    fun bodyGenerationAndExplicitChapterWritesUseDifferentConfirmationRules() {
        assertEquals("按 AI 工具的写入设置处理", agentPlanCapabilityLabel("GENERATE_CONTENT"))
        assertEquals("覆盖正文前需逐项确认", agentPlanCapabilityLabel("WRITE_CHAPTER_CONTENT"))
        assertTrue(AGENT_GENERATED_CONTENT_NOTICE.contains("同时开启自动写入和自动覆盖"))
        assertTrue(AGENT_GENERATED_CONTENT_NOTICE.contains("包括手动修改的内容"))
    }

    @Test
    fun onlyReadStepsAreLabelledReadOnly() {
        assertEquals("只读", agentPlanCapabilityLabel("READ_CHAPTER_CONTENT"))
        for (key in listOf("GENERATE_SYNOPSIS", "PREVIEW_CONTENT", "PREVIEW_OUTLINE", "PREVIEW_SYNOPSIS")) {
            assertEquals(key, "仅生成草稿，不自动写入", agentPlanCapabilityLabel(key))
        }
        assertEquals("按写入权限和操作风险处理", agentPlanCapabilityLabel("WRITE_CHAPTER_SYNOPSIS"))
        assertEquals("当前阶段不可执行", agentPlanCapabilityLabel("REWRITE_CONTENT"))
        assertEquals("未登记", agentPlanCapabilityLabel("UNKNOWN"))
        assertEquals("执行中", agentTaskStatusLabel(AgentTaskStatus.RUNNING, planning = false))
    }
}
