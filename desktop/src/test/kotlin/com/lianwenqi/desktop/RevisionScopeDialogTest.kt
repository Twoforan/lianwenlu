package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftOutline
import com.lianwenqi.sync.DraftVolume
import com.lianwenqi.sync.newId
import java.awt.Component
import java.awt.Container
import javax.swing.JCheckBox
import javax.swing.JComboBox
import javax.swing.JLabel
import javax.swing.JTable
import javax.swing.SwingUtilities
import org.junit.Assert.*
import org.junit.Test

class RevisionScopeDialogTest {
    private val first = DraftVolume(title = "出发")
    private val second = DraftVolume(title = "出发", order = 1)
    private val preface = DraftChapter(title = "前言", summary = "旅人的故事")
    private val start = DraftChapter(volumeId = first.id, title = "渡口", content = "夜色", summary = "渡江")
    private val rest = DraftChapter(volumeId = first.id, title = "休息", content = "落脚", summary = " ", order = 1)
    private val end = DraftChapter(volumeId = second.id, title = "渡口", content = "归来")
    private val person = DraftOutline(category = "CHARACTER", title = "林白", updatable = true)
    private val setting = DraftOutline(category = "WORLD", title = "渡口")
    private val book = BookDraft(title = "东行", volumes = listOf(second, first),
        chapters = listOf(preface, end, rest, start), outlines = listOf(person, setting))
    private val meta = ShelfMeta(volumeSummaries = mapOf(first.id to "启程"), outlineCategoryOrder = listOf("法器"))
    private fun dialog(reference: AssistantContext = AssistantContext(), access: RevisionAccess = RevisionAccess()) =
        RevisionScopePanel(book, meta, reference, access)

    @Test fun explicitEmptyNeverFollowsNewEntriesUntilUserRestoresFullAccess() = SwingUtilities.invokeAndWait {
        val panel = dialog()
        assertEquals(AssistantContext() to RevisionAccess(), panel.selection())
        panel.check("outlines.all.0").doClick(0)
        val (context, access) = panel.selection()
        assertEquals(AssistantContext(), context)
        assertTrue(access.narrowed)
        assertEquals(emptySet<Long>(), RevisionBook(book, meta).scope(access, context, emptySet()).readIds)
        val restored = dialog(context, access)
        assertFalse(restored.check("all").isSelected)
        restored.check("outlines.all.0").doClick(0)
        assertTrue(restored.selection().second.narrowed)
        assertEquals(setOf(person.id, setting.id), restored.selection().first.outlines)
        restored.check("all").doClick(0)
        assertEquals(AssistantContext() to RevisionAccess(), restored.selection())
    }

    @Test fun filteringLimitsBulkActionsAndKeepsProtectedRowsIndependentOfCategoryPermissions() = SwingUtilities.invokeAndWait {
        val panel = dialog()
        panel.filter("outlines").selectedIndex = 1
        panel.check("outlines.all.1").doClick(0)
        panel.filter("outlines").selectedIndex = 2
        panel.check("outlines.all.0").doClick(0)
        panel.check("categories.all.0").doClick(0)
        panel.check("categories.all.1").doClick(0)
        val table = panel.table("categories")
        table.setValueAt(true, (0 until table.rowCount).single { table.getValueAt(it, 0) == "人设" }, 1)
        table.setValueAt(true, (0 until table.rowCount).single { table.getValueAt(it, 0) == "法器" }, 2)
        panel.check("lightning").doClick(0)
        val (context, access) = panel.selection()
        assertEquals(setOf(person.id), context.outlines)
        assertEquals(RevisionAccess(true, setOf("CHARACTER"), setOf("法器"), true, setOf(person.id)), access)
        assertEquals(context to access, dialog(context, access).selection())
    }

    @Test fun volumeSelectionUsesIdsAndSkipsMissingOrBlankSources() = SwingUtilities.invokeAndWait {
        val panel = dialog()
        val filter = panel.filter("sources")
        val table = panel.table("sources")
        filter.selectedIndex = 2 // after the ungrouped preface
        assertEquals(3, table.rowCount)
        assertFalse(table.isCellEditable(0, 1))
        assertFalse(table.isCellEditable(2, 2))
        assertFalse(table.isCellEditable(1, 3))
        for (column in 0..2) panel.check("sources.all." + column).doClick(0)
        filter.selectedIndex = 3
        assertFalse(panel.check("sources.all.2").isEnabled)
        assertFalse(panel.check("sources.all.0").isSelected)
        val expected = AssistantContext(contents = setOf(start.id, rest.id), summaries = setOf(start.id),
            volumeSummaries = setOf(first.id))
        assertEquals(expected to RevisionAccess(), panel.selection())
        assertEquals(panel.selection(), dialog(expected).selection())
    }

    @Test fun registeredOnlySourcesAreExcludedFromIndividualAndBulkSelection() = SwingUtilities.invokeAndWait {
        val excluded = setOf("o/${person.id}", "c/${start.id}", "s/${start.id}", "v/${first.id}")
        val input = AssistantContext(contents = setOf(start.id), summaries = setOf(start.id), volumeSummaries = setOf(first.id))
        val panel = RevisionScopePanel(book, meta, input, RevisionAccess(), excluded)
        assertEquals(AssistantContext() to RevisionAccess(), panel.selection())
        val labels = panel.tree().filterIsInstance<JLabel>().map { it.text.orEmpty() }
        assertTrue(labels.any { it.startsWith("读 1 条 · 可改 1 条") })
        assertTrue(labels.any { "仅登记" in it && "自动模式" in it })
        val outlines = panel.table("outlines")
        assertFalse(outlines.isCellEditable(0, 1))
        assertFalse(outlines.isCellEditable(0, 2))
        val sources = panel.table("sources")
        assertFalse(sources.isCellEditable(1, 3))
        assertFalse(sources.isCellEditable(2, 1))
        assertFalse(sources.isCellEditable(2, 2))
        panel.check("outlines.all.0").doClick(0)
        panel.check("outlines.all.0").doClick(0)
        for (column in 0..2) panel.check("sources.all." + column).doClick(0)
        val (context, access) = panel.selection()
        assertEquals(AssistantContext(contents = setOf(rest.id, end.id), summaries = setOf(preface.id),
            outlines = setOf(setting.id)), context)
        assertTrue(access.narrowed)
        panel.check("all").doClick(0)
        assertFalse(panel.selection().second.narrowed)
        assertNull(outlines.getValueAt(0, 1))
        val onlyExcluded = RevisionScopePanel(book, meta, input.copy(outlines = setOf(person.id)), RevisionAccess(), excluded)
        assertEquals(AssistantContext() to RevisionAccess(narrowed = true), onlyExcluded.selection())
    }

    @Test fun deletedExplicitSelectionCannotTurnIntoReadAllOnSave() = SwingUtilities.invokeAndWait {
        val stale = AssistantContext(outlines = setOf(newId()), contents = setOf(preface.id), summaries = setOf(rest.id))
        val (context, access) = dialog(stale).selection()
        assertTrue(access.narrowed)
        assertEquals(AssistantContext(), context)
    }

    private fun Component.tree(): Sequence<Component> = sequence {
        yield(this@tree)
        if (this@tree is Container) for (child in components) yieldAll(child.tree())
    }
    private fun Component.check(id: String) = tree().single { it.name == "revision.scope." + id } as JCheckBox
    private fun Component.table(id: String) = tree().single { it.name == "revision.scope." + id } as JTable
    private fun Component.filter(id: String) = tree().single { it.name == "revision.scope." + id + ".filter" } as JComboBox<*>
}
