package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.creativepersona.data.CreativePersonaDetails
import com.lianwenqi.app.creativepersona.data.CreativePersonaScene
import org.junit.Assert.*
import org.junit.Test

class PersonaAnalysisDocumentTest {
    @Test fun sixValueSectionsKeepNestedEvidenceAndCreativeChoicesTogether() {
        val report = PersonaDocuments.valueCategories.joinToString("\n") { key ->
            "## " + PersonaDocuments.categoryNames.getValue(key) + "\n立场 $key\n**反例**\n不同选择\n### 创作影响\n后果 $key"
        }
        val cards = PersonaDocuments.parse(report)
        assertEquals(PersonaDocuments.valueCategories, cards.map { it.category })
        assertTrue(cards.all { it.text.contains("后果 " + it.category) })
        val prompt = com.lianwenqi.app.creativepersona.prompt.CreativePersonaExplorationPrompt.SYSTEM.lines()
        assertTrue(cards.all { "## " + it.title in prompt })
    }

    @Test fun sixValuesSurviveMixedHeadingsWithoutAdoptingMissingEvidence() {
        val report = """
            ## 人格核心
            关注承诺。
            ## 深层心理
            害怕被替代。
            ### 1. **亲密关系观**：靠近伴随着迟疑。
            （二）人性观：人可以改变。另一种解释可能是自保。
            - **欲望与道德观：**约束带来冲突。
            【权力与控制观】决定权可以交换。
            ## 痛苦与救赎观
            痛苦不保证改变。
            **存在与命运观**
            依据不足，尚无结局线索。
        """.trimIndent()
        val cards = PersonaDocuments.parse(report)
        assertEquals(listOf("CORE", "PSYCHOLOGY") + PersonaDocuments.valueCategories, cards.map { it.category })
        assertTrue(cards.dropLast(1).all { it.enabled })
        assertFalse(cards.last().enabled)
        assertEquals("约束带来冲突。", cards[4].text)
        val material = PersonaAnalysisDocument(originalReport = report, insights = cards).compilationMaterial()
        assertTrue(material.contains("人可以改变"))
        assertFalse(material.contains("尚无结局线索"))
    }

    @Test fun `headings aliases free paragraphs and unknown content are preserved without schema repair`() {
        val prose = "开头是没有字段的自由中文。😀\n\n## 深层心理\n可能害怕被替代。\n\n## 亲密关系观\n人物选择拒绝背叛。\n\n## 未知的观察\n完整保留这一段。"
        val parsed = PersonaDocuments.parse(prose)
        assertTrue(parsed.any { it.category == "PSYCHOLOGY" && it.hypothesis })
        assertTrue(parsed.any { it.category == "INTIMACY" && it.text.contains("拒绝背叛") })
        assertTrue(parsed.any { it.text.contains("开头是没有字段") })
        assertTrue(parsed.any { it.title == "未知的观察" && it.text.contains("完整保留") })
        assertFalse(parsed.first { it.hypothesis }.enabled)
        assertTrue(PersonaDocuments.parse("只有一段不标准输出。😀").single().text.contains("不标准"))
    }

    @Test fun `scene links are validated and deduplicated never inferred from part count`() {
        val scene = CreativePersonaScene(id = 7, profileId = 1, chapterId = 3, sceneIndex = 0,
            startOffset = 0, endOffset = 5, wordCount = 5, summary = "安全抽象素材")
        val insight = PersonaDocuments.parse("## 人格核心\n见 [S7]，再次回顾〔S7〕，未知 [S999]。", listOf(scene)).single()
        assertEquals(1, insight.linkedSceneCount)
        assertEquals(listOf(7L), insight.evidence.map { it.sceneId })
        assertEquals(3L, insight.evidence.single().chapterId)
        assertEquals("安全抽象素材", insight.evidence.single().note)
    }

    @Test fun `disabled and deleted insights cannot reenter compilation via full report or old material`() {
        val doc = PersonaAnalysisDocument(originalReport = "禁用哨兵 + 已启用", insights = listOf(
            PersonaInsight("a", title = "已启用", originalText = "保留这一条"),
            PersonaInsight("b", title = "已停用", originalText = "禁用哨兵", enabled = false),
            PersonaInsight("c", title = "已删除", originalText = "删除哨兵", removed = true)))
        val role = CreativePersonaWritingPersona.put("{}", PersonaWritingPersona("旧正文", material = "禁用哨兵"))
        val raw = PersonaDocuments.put(role, doc)
        val details = CreativePersonaDetails(analysis = PersonaFixtures.oldReport().copy(rawResultJson = raw))
        val material = CreativePersonaWritingPersona.material(details)
        assertTrue(material.contains("保留这一条"))
        assertFalse(material.contains("禁用哨兵"))
        assertFalse(material.contains("删除哨兵"))
        val changed = doc.copy(insights = doc.insights.map { it.copy(enabled = false) })
        assertNotEquals(doc.enabledFingerprint(), changed.enabledFingerprint())
    }

    @Test fun `old manual role unknown fields and null restoration survive roundtrip`() {
        val raw = """{"future_root":9,"writing_persona":{"text":"AI原稿😀","editedText":"人工稿","material":"旧素材","future_nested":true}}"""
        val role = requireNotNull(CreativePersonaWritingPersona.read(raw))
        assertEquals("人工稿", CreativePersonaWritingPersona.currentText(raw))
        val restored = CreativePersonaWritingPersona.put(raw, role.copy(editedText = null))
        assertEquals("AI原稿😀", CreativePersonaWritingPersona.currentText(restored))
        assertTrue(restored.contains("future_root"))
        assertTrue(restored.contains("future_nested"))
        val stale = PersonaDocuments.put(restored, PersonaAnalysisDocument(originalReport = "分析", roleInvalidated = true))
        assertNull(CreativePersonaWritingPersona.currentText(stale))
        assertEquals("AI原稿😀", CreativePersonaWritingPersona.read(stale)?.text)
    }

    @Test fun `large unicode report survives storage without losing plain prose`() {
        val text = "甲😀乙\n".repeat(90_000)
        val doc = PersonaAnalysisDocument(originalReport = text, insights = PersonaDocuments.parse(text))
        assertEquals(text, PersonaDocuments.read(PersonaDocuments.put("{\"unknown\":true}", doc))?.report)
    }

    @Test fun `inline dimension prose and chapter-only links remain available without invented scenes`() {
        val scene = PersonaFixtures.scenes.first().copy(summary = "支持选择独立成长的摘要")
        val parsed = PersonaDocuments.parse("亲密关系观：拒绝诱惑也可以是对承诺的珍惜。\n\n人性观:人物仍有改变的空间 [C${scene.chapterId}]\n替代解释：类型惯例。", listOf(scene))
        assertEquals(2, parsed.size)
        assertTrue(parsed.first().text.contains("拒绝诱惑"))
        assertEquals("HUMANITY", parsed.last().category)
        assertEquals(0, parsed.last().linkedSceneCount)
        assertEquals(scene.chapterId, parsed.last().evidence.single().chapterId)
        assertEquals("类型惯例。", parsed.last().alternatives)
    }

    @Test fun `coverage categories are exclusive and sum to total`() {
        val states = listOf("COMPLETED", "PARTIAL", "RESTRICTED", "FAILED", "WAITING_INPUT", "PENDING", "ANALYZING")
        val scenes = states.mapIndexed { index, state -> PersonaFixtures.scenes.first().copy(id = index.toLong(), status = state) }
        val coverage = PersonaCoverage.from(scenes)
        assertEquals(7, coverage.total)
        assertEquals(7, coverage.processed + coverage.unrun)
        assertEquals(2, coverage.usable)
        assertTrue(coverage.hasGaps)
    }
}
