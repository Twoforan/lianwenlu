package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftOutline
import org.junit.Assert.*
import org.junit.Test

class AssistantPromptPolicyTest {
    private val a = DraftChapter(title = "第一章", summary = "前章梗概", content = "前章正文")
    private val b = DraftChapter(title = "第二章", summary = "江边的钟楼。", content = "尚未公开")
    private val tower = DraftOutline(title = "建筑", content = """[{"n":"显示标签","v":"钟楼"}]""")
    private val book = BookDraft(title = "江岸", chapters = listOf(a, b), outlines = listOf(tower))
    private val turn = AssistantTurn(chapterId = a.id, prompt = "旧问题", variants = listOf("旧回答"))

    @Test fun defaultDoesNotSendUncheckedTextAndHistoryUsesLatestUniquePastChapter() {
        val session = AssistantSession(turns = listOf(turn, turn.copy(id = "other"), turn.copy(id = "current", chapterId = b.id)))
        val plan = AssistantPromptPolicy().plan(session, book, ShelfMeta(), b, AssistantContext(), true, false, null)
        assertTrue(plan.text.contains(b.summary))
        assertFalse(plan.text.contains(a.content))
        assertFalse(plan.text.contains(b.content))
        assertFalse(plan.text.contains(tower.content))
        assertTrue(plan.history.isEmpty())
        val latest = book.copy(chapters = listOf(a.copy(content = "最新内容"), b))
        val history = AssistantPromptPolicy(historyContents = true, historySummaries = true, turns = true, questions = true)
            .plan(session, latest, ShelfMeta(), b, AssistantContext(), false, false, null)
        assertTrue(history.text.contains(a.summary))
        assertEquals(1, Regex("最新内容").findAll(history.text).count())
        assertFalse(history.text.contains(b.content))
        assertEquals(List(3) { "user" to turn.prompt }, history.history)
    }

    @Test fun prefixIsPerSessionAndAdaptiveSelectionOnlyUsesDisplayName() {
        val policy = AssistantPromptPolicy(custom = "旧前缀", adaptive = true, outlines = false)
        val first = policy.plan(AssistantSession(), book, ShelfMeta(), b, AssistantContext(), false, false, "旧文风")
        assertTrue(first.text.contains(tower.content))
        val other = b.copy(summary = "建筑")
        val next = policy.copy(custom = "新前缀").plan(AssistantSession(prefix = first.prefix), book, ShelfMeta(), other,
            AssistantContext(), false, false, "新文风")
        assertTrue(next.text.contains("旧前缀"))
        assertTrue(next.text.contains("旧文风"))
        assertTrue(next.text.contains(tower.content))
        assertFalse(policy.plan(AssistantSession(), book, ShelfMeta(), other, AssistantContext(), false, false, null).text.contains(tower.content))
    }

    @Test fun reselectingOutlineRefreshesFrozenContent() {
        val policy = AssistantPromptPolicy()
        val choice = AssistantContext(outlines = setOf(tower.id))
        val first = policy.plan(AssistantSession(), book, ShelfMeta(), b, choice, false, false, null)
        val latest = book.copy(outlines = listOf(tower.copy(content = "最新大纲")))
        val same = policy.plan(AssistantSession(prefix = first.prefix), latest, ShelfMeta(), b, choice, false, false, null)
        assertFalse(same.text.contains("最新大纲"))
        val off = policy.plan(AssistantSession(prefix = same.prefix), latest, ShelfMeta(), b, AssistantContext(), false, false, null)
        assertTrue(off.text.contains(tower.content))
        val on = policy.plan(AssistantSession(prefix = off.prefix), latest, ShelfMeta(), b, choice, false, false, null)
        assertTrue(on.text.contains("最新大纲"))
    }

    @Test fun automaticTagsAreLimitedToExistingSegmentsAndAllowedVocabulary() {
        val input = """[{"段":1,"标签":["伏笔","陌生标签","伏笔"]},{"段":3,"标签":["伏笔"]}]"""
        val tag = parseAssistantTags(b, listOf("伏笔"), input).single()
        assertEquals(listOf("伏笔"), tag.tags)
        assertTrue(tag.matches(b.summary, summaryTagSegments(b.summary).single()))
        assertFalse(tag.matches("修改后的剧情", summaryTagSegments(b.summary).single()))
    }
}
