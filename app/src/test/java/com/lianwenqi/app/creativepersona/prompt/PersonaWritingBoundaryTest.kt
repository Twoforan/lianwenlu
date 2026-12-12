package com.lianwenqi.app.creativepersona.prompt

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonaWritingBoundaryTest {
    @Test fun evidenceBelongsOnlyInAnalysis() {
        val role = CreativePersonaWritingPrompt.SYSTEM
        assertTrue(CreativePersonaScenePrompt.SYSTEM.contains("可核对的简短理由"))
        assertFalse(role.contains("可核对的简短理由"))
        assertTrue(role.contains(CreativePersonaScenePrompt.SENSITIVE_CONTENT))
        assertTrue(role.contains("不带原作世界观"))
        assertTrue(role.contains("不得换名复述"))
        assertTrue(role.contains("不向作者提建议"))
    }
}
