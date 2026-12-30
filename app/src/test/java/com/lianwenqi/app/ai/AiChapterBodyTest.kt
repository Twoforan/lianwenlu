package com.lianwenqi.app.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class AiChapterBodyTest {
    @Test fun cleanOnWriteOnly() {
        val raw = "# 第一章\n**重点**、*斜体*、~~原文~~、`词`\n- **结束**"
        assertEquals("第一章\n重点、斜体、原文、词\n结束", aiChapterBody(raw, true))
        assertEquals(raw, aiChapterBody(raw, false))
    }

    @Test fun preserveProse() {
        val raw = "　　2*3*4，a_b_c，#123\n***\n\n他写下 * 号。"
        assertEquals(raw, aiChapterBody(raw, true))
    }
}
