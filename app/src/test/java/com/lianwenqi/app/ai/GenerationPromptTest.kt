package com.lianwenqi.app.ai

import com.lianwenqi.app.data.entity.ChatRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerationPromptTest {

    @Test
    fun buildSummaryTurns_systemInstructionCarriesWordRange() {
        val turns = buildSummaryTurns("写一段开场", 100..150)
        assertEquals(3, turns.size)
        assertEquals(ChatRole.SYSTEM, turns[0].role)
        // 稳定指令不再携带章节相关的字数范围，避免每章前缀都不同
        assertFalse(turns[0].content.contains("100–150"))
        assertTrue(turns[0].content.contains("只作为你的内部思考"))
        assertTrue(turns[1].content.contains("100–150"))
        assertTrue(turns[1].content.contains("不得输出任何其他内容"))
        assertEquals(ChatRole.USER, turns.last().role)
        assertEquals("写一段开场", turns.last().content)
    }

    @Test
    fun buildSummaryTurns_noLowerBoundOnlyLimitsUpper() {
        val turns = buildSummaryTurns("", 0..500)
        val sys = turns[1].content
        assertTrue(sys.contains("不要超过 500 字"))
        // 下限为 0 时不再给「必须在 X–Y 字之间」的区间约束
        assertFalse(sys.contains("字之间"))
        // 空输入时给一句兜底，避免空 user 轮次
        assertTrue(turns.last().content.isNotBlank())
    }

    @Test
    fun buildSummaryTurns_referenceBlockBecomesSeparateSystemTurn() {
        val turns = buildSummaryTurns("梗概", null, "【本会话参考资料】\n书A")
        assertEquals(4, turns.size)
        assertEquals(ChatRole.SYSTEM, turns[1].role)
        assertTrue(turns[1].content.contains("书A"))
    }

    @Test
    fun buildContentTurns_blocksAreOrderedAndNoAssistantTurn() {
        val turns = buildContentTurns(
            summary = "本章梗概",
            outlineSlot = "人物设定",
            memoryBlock = "【参考资料·本书相关正文片段】\n片段1：旧正文",
            userInput = "开写",
            range = 1000..6000
        )
        assertEquals(
            listOf(ChatRole.SYSTEM, ChatRole.SYSTEM, ChatRole.SYSTEM, ChatRole.USER),
            turns.map { it.role }
        )
        // 验收 #3：正文请求里不能出现梗概生成那一轮的 assistant 消息，梗概只以文本变量注入
        assertTrue(turns.none { it.role == ChatRole.ASSISTANT })
        val ref = turns[1].content
        assertTrue(ref.indexOf("【本章梗概】") < ref.indexOf("【大纲 / 人物设定】"))
        assertTrue(ref.indexOf("【大纲 / 人物设定】") < ref.indexOf("【记忆检索参考资料】"))
        assertTrue(ref.contains("本章梗概"))
        assertTrue(turns[2].content.contains("1000–6000"))
        assertEquals("开写", turns.last().content)
    }

    @Test
    fun buildContentTurns_omitsMemoryBlockWhenRetrievalOff() {
        val turns = buildContentTurns("梗概", "大纲", "", "写", null)
        assertEquals(4, turns.size)
        assertFalse(turns[1].content.contains("【记忆检索参考资料】"))
    }

    @Test
    fun buildContentTurns_sentenceBlockSitsBetweenSummaryAndOutline() {
        val hits = listOf(
            com.lianwenqi.app.data.style.StyleSampleHit(
                chunkId = 1,
                sampleId = 10,
                chunkIndex = 0,
                text = "他把杯子放下，没有抬头。",
                tagLabels = listOf("表达方式：潜台词"),
                weight = 4.5
            )
        )
        val sentenceBlock = buildSummarySentenceTagBlock(
            listOf(com.lianwenqi.app.data.style.SummarySentenceSample("他停在门口。", listOf("潜台词")))
        )
        val turns = buildContentTurns(
            summary = "本章梗概",
            outlineSlot = "人物设定",
            memoryBlock = "片段1",
            userInput = "开写",
            range = 1000..6000,
            summarySentenceBlock = sentenceBlock,
            styleSamplesBlock = buildStyleSampleBlock(hits)
        )
        // 参考块顺序：梗概 → 句例 → 大纲 → 临时文风样本 → 记忆检索
        val ref = turns[1].content
        val heads = listOf(
            "【本章梗概】",
            "【本章梗概·文风标签句例】",
            "【大纲 / 人物设定】",
            "【临时文风样本】",
            "【记忆检索参考资料】"
        )
        val positions = heads.map { ref.indexOf(it) }
        assertTrue(positions.all { it >= 0 })
        assertTrue(positions.zipWithNext().all { (a, b) -> a < b })
        assertTrue(ref.contains("原文：他停在门口。"))
        assertTrue(ref.contains("标签：潜台词"))
    }

    @Test
    fun buildContentTurns_pointsOutChapterTitle() {
        val turns = buildContentTurns("梗概", "大纲", "", "写", null, chapterTitle = "第2章")
        // 章节标题放在末尾的任务参数块，稳定指令保持跨章节一致
        assertTrue(turns[2].content.contains("本章标题：第2章"))
        assertFalse(turns[0].content.contains("第2章"))
        assertTrue(turns[0].content.contains("依据下方「本章梗概」"))
    }

    @Test
    fun buildSummaryTurns_pointsOutChapterTitle() {
        val turns = buildSummaryTurns("梗概", null, "", chapterTitle = "第2章")
        assertTrue(turns[1].content.contains("本章标题：第2章"))
        assertFalse(turns[0].content.contains("第2章"))
    }

    @Test
    fun buildGenerationPrefixTurns_styleBlockComesFirst() {
        val turns = buildGenerationPrefixTurns(
            customPrefix = "自定义前缀",
            reference = "书A",
            styleBlock = "【文风约束】\n整体风格：短句为主"
        )
        assertEquals(listOf(ChatRole.SYSTEM, ChatRole.SYSTEM, ChatRole.SYSTEM), turns.map { it.role })
        // 文风块冻结在会话前缀最前，先于自定义前缀与参考资料载入
        assertTrue(turns[0].content.startsWith("【文风约束】"))
        assertEquals("自定义前缀", turns[1].content)
        assertTrue(turns[2].content.contains("书A"))
        assertEquals(1, turns.sumOf { Regex("【文风约束】").findAll(it.content).count() })
    }

    @Test
    fun buildGenerationPrefixTurns_blankStyleBlockKeepsLegacyOrder() {
        val legacy = buildGenerationPrefixTurns("自定义前缀", "书A")
        val blankStyle = buildGenerationPrefixTurns("自定义前缀", "书A", styleBlock = "")
        assertEquals(legacy, blankStyle)
        assertEquals(2, blankStyle.size)
    }

    @Test
    fun buildContentTurns_neverCarriesStyleBlock() {
        val turns = buildContentTurns("梗概", "大纲", "", "只写三个自然段", null)
        assertTrue(turns.none { it.content.contains("【文风约束】") })
        // 用户本次任务的明确要求原样保留
        assertEquals("只写三个自然段", turns.last().content)
    }

    @Test
    fun buildSummaryTurns_hasNoStyleInjectionPoint() {
        // 内部剧情提纲不注入文风：构建结果不包含任何文风块
        val turns = buildSummaryTurns("写梗概", 100..200, "【参考资料】书A", "第2章")
        assertTrue(turns.none { it.content.contains("【文风约束】") })
        assertEquals(4, turns.size)
    }

    @Test
    fun buildGenerationPrefixTurns_mirrorsChatBlockOrderAndHeader() {
        val turns = buildGenerationPrefixTurns(
            customPrefix = "前缀文本",
            reference = "书A"
        )
        // 与聊天发送的块顺序一致：自定义前缀 → 「以下是参考资料」
        assertEquals(2, turns.size)
        assertTrue(turns.all { it.role == ChatRole.SYSTEM })
        assertEquals("前缀文本", turns[0].content)
        // 参考资料抬头必须与聊天发送逐字一致，两条路径才能命中同一段供应商侧前缀缓存
        assertEquals(REFERENCE_BLOCK_HEADER + "书A", turns[1].content)
    }

    @Test
    fun buildGenerationPrefixTurns_skipsBlankBlocks() {
        assertTrue(buildGenerationPrefixTurns("", "").isEmpty())
    }

    @Test
    fun buildSummaryReferenceBlock_injectedTagsOnlyShowCrossReference() {
        val block = buildSummaryReferenceBlock(
            outlineIds = listOf(1L, 2L),
            injected = { it == 1L },
            label = { "标题$it" },
            renderFull = { "｛标题$it｝\n内容$it" }
        )
        assertTrue(block.contains("参见大纲『标题1』"))
        assertFalse(block.contains("内容1"))
        assertTrue(block.contains("内容2"))
    }

    @Test
    fun buildSummaryReferenceBlock_dedupesIdsAndHandlesEmpty() {
        assertEquals("", buildSummaryReferenceBlock(emptyList(), { false }, { "$it" }, { "$it" }))
        val block = buildSummaryReferenceBlock(listOf(7L, 7L), { false }, { "七" }, { "｛七｝\n正文" })
        assertEquals(1, Regex("正文").findAll(block).count())
    }

    @Test
    fun buildRetrievalQuery_summaryThenTagHeads() {
        assertEquals("本章梗概\n主角\n反派", buildRetrievalQuery("本章梗概", listOf("主角", "反派")))
        assertEquals("本章梗概", buildRetrievalQuery("本章梗概"))
    }

    @Test
    fun buildContentTurns_tailIsTemporaryReferenceAndLeavesStableInstructionAndUserUnchanged() {
        val tail = CHAPTER_TAIL_CONTEXT_HEADER + "\n上一章最后的完整自然段。"
        val before = buildContentTurns("梗概", "大纲", "记忆", "本轮指令", 100..500)
        val withTail = buildContentTurns("梗概", "大纲", "记忆", "本轮指令", 100..500, tailContext = tail)

        assertEquals(before.first(), withTail.first())
        assertTrue(withTail.first().cacheBreakpoint)
        assertEquals(before.last(), withTail.last())
        assertEquals(before[2], withTail[2])
        assertEquals(listOf(ChatRole.SYSTEM, ChatRole.SYSTEM, ChatRole.SYSTEM, ChatRole.USER), withTail.map { it.role })
        assertTrue(withTail[1].content.contains(tail))
        assertEquals(1, withTail.count { it.content.contains(tail) })
        assertFalse(withTail[1].cacheBreakpoint)
    }

    @Test
    fun buildContentTurns_blankTailKeepsExistingRequestUnchanged() {
        val before = buildContentTurns("梗概", "大纲", "", "写正文", null)
        val blankTail = buildContentTurns("梗概", "大纲", "", "写正文", null, tailContext = " \r\n ")
        assertEquals(before, blankTail)
    }

    @Test
    fun contentTailDoesNotAffectSummarySubcallOrSharedPrefix() {
        val prefix = buildGenerationPrefixTurns("固定前缀", "书籍资料", "固定文风")
        val summaryTurns = buildSummaryTurns("先生成梗概", 100..200, "选定大纲", "本章")
        val tail = CHAPTER_TAIL_CONTEXT_HEADER + "\n只属于这次正文的前章结尾"
        val content = buildContentTurns("本次梗概", "大纲", "", "生成正文", null, tailContext = tail)

        assertTrue(content.any { it.content.contains(tail) })
        assertTrue((prefix + summaryTurns).none { it.content.contains(tail) })
        assertEquals(prefix, buildGenerationPrefixTurns("固定前缀", "书籍资料", "固定文风"))
        assertEquals("生成正文", content.last().content)
    }

    @Test
    fun enforceWordRange_withinRangeKeepsText() {
        val r = enforceWordRange("一二三。四五六。", 0..10)
        assertEquals("一二三。四五六。", r.text)
        assertFalse(r.over)
        assertFalse(r.under)
    }

    @Test
    fun enforceWordRange_overUpperTrimsToLastCompleteSentence() {
        // 6 个字（标点不计）超出上限 4 → 截到不超过 4 字的最后一个句末标点
        val r = enforceWordRange("一二三。四五六。", 0..4)
        assertEquals("一二三。", r.text)
        assertTrue(r.over)
    }

    @Test
    fun enforceWordRange_underLowerOnlyFlagsWithoutRetry() {
        val r = enforceWordRange("一二三。", 100..150)
        assertEquals("一二三。", r.text)
        assertTrue(r.under)
        assertFalse(r.over)
    }

    @Test
    fun enforceWordRange_noConstraintKeepsText() {
        val r = enforceWordRange("一二三。", 0..0)
        assertEquals("一二三。", r.text)
        assertFalse(r.over)
        assertFalse(r.under)
    }
}
