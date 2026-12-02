package com.lianwenqi.app.agent.novel

import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.decodeOutlineFields
import com.lianwenqi.app.data.encodeOutlineFields
import org.junit.Assert.*
import org.junit.Test

class AgentNovelExtractionLogicTest {
    private val targets = listOf(AgentNovelTarget.CHARACTERS, AgentNovelTarget.WORLD)
    private val field = AgentNovelExtractedField("经历", "认识旧友\n找到线索")

    @Test fun extractionRequiresExplicitItemsAndSelectedCategories() {
        assertTrue(AgentNovelExtractionLogic.parseExtraction("{\"items\":[]}", targets).isEmpty())
        assertThrows(IllegalArgumentException::class.java) { AgentNovelExtractionLogic.parseExtraction("{}", targets) }
        assertThrows(IllegalArgumentException::class.java) { AgentNovelExtractionLogic.parseExtraction("{\"items\":[],\"content\":\"偷偷写正文\"}", targets) }
        val world = """{"items":[{"category":"WORLD","title":"长安","fields":[{"name":"规则","value":"有城门"}]}]}"""
        assertThrows(IllegalArgumentException::class.java) { AgentNovelExtractionLogic.parseExtraction(world, listOf(AgentNovelTarget.CHARACTERS)) }
        assertEquals("长安", AgentNovelExtractionLogic.parseExtraction(world, targets).single().title)
    }

    @Test fun unknownFieldsAndNonStringValuesCannotBeSilentlyWritten() {
        val raw = """{"items":[{"category":"CHARACTER","title":"沈砚","fields":[{"name":"年龄","value":17}]}]}"""
        assertThrows(IllegalArgumentException::class.java) { AgentNovelExtractionLogic.parseExtraction(raw, targets) }
        val missing = """{"items":[{"category":"CHARACTER","title":"沈砚","fields":[]}]}"""
        assertThrows(IllegalArgumentException::class.java) { AgentNovelExtractionLogic.parseExtraction(missing, targets) }
    }

    @Test fun mergingPreservesExistingUnknownFieldsAndDeduplicatesMultilineFacts() {
        val before = encodeOutlineFields(listOf(OUTLINE_HEAD_LABEL to "沈砚", "经历" to "旧经历", "私有字段" to "作者记录"))
        val first = AgentNovelExtractionLogic.mergeOutlineContent("沈砚", before, listOf(field))
        val second = AgentNovelExtractionLogic.mergeOutlineContent("沈砚", first, listOf(field))
        assertEquals(first, second)
        val fields = decodeOutlineFields(second).toMap()
        assertEquals("旧经历\n认识旧友\n找到线索", fields["经历"])
        assertEquals("作者记录", fields["私有字段"])
        assertEquals("沈砚", fields[OUTLINE_HEAD_LABEL])
    }

    @Test fun oldFreeTextAndMalformedStructuredContentRemainVerbatim() {
        listOf("  旧设定：保持原样。\r\n\r\n  第二行。  ", "[{\"unknown\":\"不能丢失\"}]").forEach { original ->
            val result = AgentNovelExtractionLogic.mergeOutlineContent("沈砚", original, listOf(field))
            assertEquals(original, decodeOutlineFields(result).toMap()["原有内容"])
            assertEquals(field.value, decodeOutlineFields(result).toMap()[field.name])
        }
    }

    @Test fun mergedContentOverBudgetFailsInsteadOfDroppingOldFacts() {
        val old = encodeOutlineFields(listOf(OUTLINE_HEAD_LABEL to "沈砚", "经历" to "甲".repeat(AgentNovelExtractionLogic.MAX_OUTLINE_CONTENT_CHARS)))
        assertThrows(IllegalArgumentException::class.java) {
            AgentNovelExtractionLogic.mergeOutlineContent("沈砚", old, listOf(field))
        }
    }

    @Test fun checkpointRetainsAllFactsAndCannotBeReusedForAnotherSelectionOrSource() {
        val text = "沈砚认识旧友。"
        val plan = AgentNovelExtractionPlans.build(1, targets.toSet(), listOf(AgentNovelInput("fixture.txt", "小说.txt", text)))
        val spec = plan.novelExtraction!!
        val batch = plan.steps.single().novelBatch!!
        val items = listOf(AgentNovelExtractedItem("CHARACTER", "沈砚", listOf(field)))
        val checkpoint = AgentNovelCheckpointCodec.encode(spec, batch, text, items)
        assertEquals(items, AgentNovelCheckpointCodec.readOrNull(checkpoint, spec, batch, text))
        assertNull(AgentNovelCheckpointCodec.readOrNull("{}", spec, batch, text))
        assertThrows(IllegalArgumentException::class.java) { AgentNovelCheckpointCodec.readOrNull(checkpoint, spec.copy(targets = listOf(AgentNovelTarget.WORLD)), batch, text) }
        assertThrows(IllegalArgumentException::class.java) { AgentNovelCheckpointCodec.readOrNull(checkpoint, spec, batch, text.replace("旧友", "新友")) }
        assertThrows(IllegalArgumentException::class.java) { AgentNovelCheckpointCodec.readOrNull("{\"result\":\"不是检查点\"}", spec, batch, text) }
    }
}
