package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.data.entity.ChatRole
import org.junit.Assert.*
import org.junit.Test

class CreativePersonaContextBudgetTest {
    @Test fun `half window is only a trigger and does not reject larger usable input`() {
        val b = PersonaContextBudget(32_768)
        assertEquals(16_384, b.compressionThreshold)
        val text = "甲".repeat(20_000)
        assertTrue(b.shouldCompress("完整系统提示", text)); assertTrue(b.fits("完整系统提示", text))
    }
    @Test fun `window setting scales token trigger without a fixed character ceiling`() {
        val small = PersonaContextBudget(32_768); val big = PersonaContextBudget(131_072)
        val text = "甲".repeat(40_000)
        assertFalse(small.fits("系统", text)); assertTrue(big.fits("系统", text))
        assertFalse(big.shouldCompress("系统", text))
    }
    @Test fun `equal character lengths have different token estimates`() {
        val b = PersonaContextBudget(32_768)
        assertTrue(b.tokens("汉".repeat(20_000)) > b.tokens("a".repeat(20_000)))
    }
    @Test fun `supplementary unicode is not estimated as fractional ascii tokens`() {
        val b = PersonaContextBudget(32_768)
        assertEquals(4_000, b.tokens("😀".repeat(1_000)))
        assertEquals(4_000, b.tokens("𠀀".repeat(1_000)))
    }
    @Test fun `request estimate includes every complete retry turn and system prompt`() {
        val b = PersonaContextBudget(32_768)
        val turns = listOf(ChatTurn(ChatRole.USER, "原文"), ChatTurn(ChatRole.ASSISTANT, "旧结果"), ChatTurn(ChatRole.USER, "修正"))
        assertEquals(b.tokens("系统") + 6 + turns.sumOf { b.tokens(it.content) + 6 }, b.requestTokens("系统", turns))
    }
    @Test fun `overwindow materials are partitioned without losing a codepoint`() {
        val b = PersonaContextBudget(4_096)
        val text = ("abc\n甲😀𠀀".repeat(5_000))
        val parts = b.split(text, "系统", "本段：")
        assertEquals(text, parts.joinToString("")); assertTrue(parts.size > 1)
        assertTrue(parts.all { b.fits("系统", "本段：$it") })
        assertTrue(parts.all { !it.first().isLowSurrogate() && !it.last().isHighSurrogate() })
    }
    @Test fun `splitting allows full claim beyond half window without turning trigger into a cap`() {
        val b = PersonaContextBudget(4_096)
        val prefix = "证".repeat(2_500)
        val text = "原".repeat(8_000)
        val parts = b.split(text, "系统", prefix)
        assertEquals(text, parts.joinToString("")); assertTrue(parts.all { b.fits("系统", prefix + it) })
    }
    @Test fun `split estimates the rendered escaped payload not only its original text`() {
        val b = PersonaContextBudget(4_096)
        val text = "\"\\甲😀".repeat(3_000)
        fun render(value: String) = kotlinx.serialization.json.JsonPrimitive(value).toString()
        val parts = b.split(text, "系统", "片段：", ::render)
        assertEquals(text, parts.joinToString("")); assertTrue(parts.all { b.fits("系统", "片段：" + render(it)) })
    }
    @Test fun `split keeps a supplementary codepoint that exactly fills the remaining half window`() {
        val b = PersonaContextBudget(100)
        val system = "系".repeat(34)
        assertEquals(46, b.requestTokens(system, ""))
        for (point in listOf("😀", "𠀀")) {
            val text = point + "a".repeat(1_000)
            assertEquals(b.compressionThreshold, b.requestTokens(system, point))
            assertFalse(b.fits(system, text))
            val parts = b.split(text, system)
            assertEquals(point, parts.first())
            assertEquals(text, parts.joinToString(""))
            assertTrue(parts.all { b.fits(system, it) })
            assertTrue(parts.all { !it.first().isLowSurrogate() && !it.last().isHighSurrogate() })
        }
    }
    @Test fun `unknown model context uses an explicit conservative fallback`() {
        val b = PersonaContextBudget(0)
        assertFalse(b.knownWindow); assertEquals(32_768, b.window); assertEquals(16_384, b.compressionThreshold)
    }
}
