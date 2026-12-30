package com.lianwenqi.app.data

import com.lianwenqi.app.data.entity.OutlineItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OutlineVersionEditsTest {
    private fun person(id: Long = 1, title: String = "林舟", vararg fields: Pair<String, String>) =
        OutlineItem(id = id, bookId = 5, title = title, category = "人设", sortOrder = id.toInt(),
            content = encodeOutlineFields(listOf(OUTLINE_HEAD_LABEL to title) + fields))

    private fun snapshot(vararg rows: OutlineItem) = OutlineSnapshot(
        rows.toList(), listOf("人设"), emptySet(), mapOf("人设" to listOf("关系", "身世"))
    )

    @Test fun chosenFieldsKeepOriginalNameRelationshipsAndUnmentionedItems() {
        val base = snapshot(person(1, "林舟", "关系" to "陌生人", "身世" to "未明"), person(2, "沈青"))
        val source = snapshot(person(1, "林小舟", "关系" to "已结盟", "籍贯" to "白鹭镇").copy(pinned = true, updatable = true))
        val edits = outlineEdits(base, source)
        val merged = mergeOutlineEdits(base, source, edits.filter { it.field == "籍贯" || it.kind == OutlineEdit.Kind.PIN })
        val first = merged.items.first()
        assertEquals("林舟", first.title)
        assertEquals(listOf(OUTLINE_HEAD_LABEL to "林舟", "关系" to "陌生人", "身世" to "未明", "籍贯" to "白鹭镇"),
            decodeOutlineFields(first.content))
        assertTrue(first.pinned && !first.updatable)
        assertEquals(base.items.last(), merged.items.last())
        assertEquals("林小舟", source.items.first().title)
        val renamed = mergeOutlineEdits(base, source, edits.filter { it.field == OUTLINE_HEAD_LABEL }).items.first()
        assertEquals("林小舟", renamed.title)
        assertEquals("林小舟", decodeOutlineFields(renamed.content).first().second)
    }

    @Test fun additionsFollowIdentityAndOnlyBringInSelectedCategories() {
        val base = snapshot(person())
        val source = snapshot(person(3), person(4, "白鹭镇").copy(category = "地点"), person(5, "书院").copy(category = "势力"))
            .copy(categories = listOf("人设", "地点", "势力"), pinned = setOf("地点", "势力"),
                fields = mapOf("人设" to listOf("新模板"), "地点" to listOf("位置"), "势力" to listOf("门人")))
        val edits = outlineEdits(base, source)
        assertTrue(edits.all { it.kind == OutlineEdit.Kind.ADD })
        val merged = mergeOutlineEdits(base, source, edits.take(2))
        assertEquals(listOf(1L, 3L, 4L), merged.items.map { it.id })
        assertEquals(listOf("人设", "地点"), merged.categories)
        assertEquals(setOf("地点"), merged.pinned)
        assertEquals(base.fields + ("地点" to listOf("位置")), merged.fields)
        assertTrue(outlineEdits(merged, source).single().source.id == 5L)
    }

    @Test fun plainTextAndDuplicateLabelsCanOnlyBeMergedWhole() {
        val before = snapshot(person().copy(content = "旧记录\n关系：朋友"))
        val after = snapshot(person(1, "林舟", "关系" to "同盟", "关系" to "旧识"))
        val edits = outlineEdits(before, after)
        assertEquals(OutlineEdit.Kind.TEXT, edits.single().kind)
        assertEquals(after.items.first().content, mergeOutlineEdits(before, after, edits).items.single().content)
        assertTrue(outlineEdits(before, before.copy(items = before.items.map { it.copy(updatedAt = 1) })).isEmpty())
    }
}
