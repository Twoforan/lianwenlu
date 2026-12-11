package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.creativepersona.data.CreativePersonaDetails
import com.lianwenqi.app.creativepersona.data.CreativePersonaTrait
import org.junit.Assert.*
import org.junit.Test

class CreativePersonaWritingPersonaTest {
    @Test fun `copyable prose preserves formatting without storage metadata`() {
        val body = "你关注选择的代价。\n\n**情节**\n让隐瞒先奏效，再产生损失。😀"
        val value = PersonaWritingPersona(body, material = "不应复制的章节素材")
        val saved = CreativePersonaWritingPersona.put("{}", value)
        assertEquals(body, CreativePersonaWritingPersona.text(requireNotNull(CreativePersonaWritingPersona.read(saved))))
        assertFalse(body.contains("writing_persona"))
    }

    @Test fun `manual text and restoration retain the AI original and all source notes`() {
        val original = PersonaWritingPersona("AI人格\n自由排版", material = "原章节素材")
        val saved = CreativePersonaWritingPersona.put("{\"legacy\":\"原报告\"}", original.copy(editedText = "我修订的正文\n\n保留换行"))
        val edited = requireNotNull(CreativePersonaWritingPersona.read(saved))
        assertEquals("我修订的正文\n\n保留换行", CreativePersonaWritingPersona.text(edited))
        assertEquals(original.text, edited.text)
        assertEquals(original.material, edited.material)
        assertTrue(saved.contains("原报告"))
        val restored = requireNotNull(CreativePersonaWritingPersona.read(CreativePersonaWritingPersona.put(saved, edited.copy(editedText = null))))
        assertEquals(original.text, CreativePersonaWritingPersona.text(restored))
    }

    @Test fun `legacy content is material without dimension evidence or confidence requirements`() {
        val old = PersonaFixtures.oldReport().copy(dimensionsJson = """{"free_dimension":{"core_beliefs":["人优先保护尊严"],"confidence":0,"supporting_evidence":[]}}""")
        val trait = CreativePersonaTrait(profileId = 1, dimensionId = "old-free-id", name = "条件", hypothesis = "当退让损伤尊严时会反抗",
            basisJson = "[]", alternativeExplanationsJson = "[]", testablePredictionsJson = "[]", scope = "任意旧状态",
            applicability = "亲密关系中", limitations = "不强迫所有人物反抗", confidence = 0f, evidenceCount = 0)
        val material = CreativePersonaWritingPersona.material(CreativePersonaDetails(analysis = old, traits = listOf(trait)))
        assertTrue(material.contains("旧报告保留"))
        assertTrue(material.contains("人优先保护尊严"))
        assertTrue(material.contains(trait.limitations))
        assertFalse(material.contains("supporting_evidence"))
        val rejected = trait.copy(status = "REJECTED", hypothesis = "不应成为人格立场")
        assertFalse(CreativePersonaWritingPersona.material(CreativePersonaDetails(analysis = old, traits = listOf(rejected))).contains("不应成为人格立场"))
    }

    @Test fun `new persona reuses chapter material rather than its previously generated prose`() {
        val value = PersonaWritingPersona("已生成人格", editedText = "人工改写人格", material = "完整章节素材")
        val report = PersonaFixtures.oldReport().copy(rawResultJson = CreativePersonaWritingPersona.put("{}", value))
        assertEquals("完整章节素材", CreativePersonaWritingPersona.material(CreativePersonaDetails(analysis = report)))
    }

    @Test fun `old missing or corrupt stored documents are not mistaken for a persona`() {
        for (raw in listOf("", "{}", "旧文本", "{\"writing_persona\":null}", "{\"writing_persona\":{\"text\":\" \"}}")) {
            assertNull(CreativePersonaWritingPersona.read(raw))
        }
    }
}
