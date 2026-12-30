package com.lianwenqi.desktop

import java.awt.Component
import java.awt.Container
import java.awt.Dimension
import java.awt.image.BufferedImage
import javax.swing.JButton
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.JTextPane
import javax.swing.SwingUtilities
import javax.swing.text.StyleConstants
import org.junit.Assert.*
import org.junit.Test

class DetailDialogsTest {
    @Test fun deletionKeepsTheWholeNameLiteralAndActionsReachableInBothThemes() = onEdt {
        for (night in listOf(false, true)) {
            setupUi(night)
            val target = "《<html>" + "很长的章节名与标点&".repeat(28) + "》"
            var accepted = 0
            var cancelled = 0
            val card = deletionCard(324, "章节", target, "仅删除此章。", "确认删除", { cancelled++ }) { accepted++ }
            card.render(324, 238)
            val text = card.tree().filterIsInstance<JTextPane>().first { target in it.text }
            assertEquals("确定删除 $target 吗？", text.text)
            val doc = text.styledDocument
            assertFalse(StyleConstants.isBold(doc.getCharacterElement(0).attributes))
            assertTrue(StyleConstants.isBold(doc.getCharacterElement(text.text.indexOf(target)).attributes))
            assertTrue(card.tree().filterIsInstance<JScrollPane>().single().verticalScrollBar.isVisible)
            val confirm = card.button("detail.confirm")
            assertFalse(confirm.isDefaultCapable)
            assertEquals("确认删除", confirm.text)
            assertEquals(44, confirm.height)
            assertEquals(card.cancel.width, confirm.width)
            assertTrue(SwingUtilities.convertRectangle(confirm.parent, confirm.bounds, card).maxY <= card.height)
            card.cancel.doClick(0)
            assertEquals(1, cancelled)
            assertEquals(0, accepted)
            confirm.doClick(0)
            assertEquals(1, accepted)
        }
    }

    @Test fun menuRendersLongHeadingsSeparatesDangerAndDispatchesOnlyTheChosenAction() = onEdt {
        val events = mutableListOf<String>()
        val actions = List(9) { i ->
            DetailAction("第 $i 项", "说明 $i", if (i == 8) Mark.TRASH else Mark.DOCUMENT, danger = i == 8) { events += "run $i" }
        }
        val card = detailMenuCard(350, "卷名".repeat(50), "共 10 章", Mark.FOLDER, actions,
            { events += "cancel" }) { events += it.description }
        card.render(350, 360)
        val scroll = card.tree().filterIsInstance<JScrollPane>().single()
        assertTrue(scroll.verticalScrollBar.isVisible)
        assertTrue(scroll.height >= 56)
        val lines = card.tree().filterIsInstance<JLabel>().filter { it.text.orEmpty().startsWith("卷") || it.text.orEmpty().startsWith("名") }.toList()
        assertTrue(lines.size in 1..3)
        assertTrue(lines.last().text.endsWith("…"))
        val last = card.button("detail.action.8")
        assertEquals(palette.danger, last.foreground)
        assertEquals("说明 8", last.accessibleContext.accessibleDescription)
        assertTrue(last.y > card.button("detail.action.7").bounds.maxY)
        assertTrue(last.width <= scroll.viewport.width)
        card.button("detail.action.1").doClick(0)
        assertEquals(listOf("说明 1"), events)
        card.button("detail.close").doClick(0)
        card.cancel.doClick(0)
        assertEquals(listOf("说明 1", "cancel", "cancel"), events)
    }

    @Test fun templateRemovalFollowsTheSelectedCategoryWithoutChangingTheOriginal() = onEdt {
        val initial = ShelfMeta(outlineTemplates = mapOf("CHARACTER" to OutlineTemplate(listOf("称谓"))))
        val notes = ShelfNotes(newBook("卷首"), initial)
        val category = notes.tree().filterIsInstance<javax.swing.JComboBox<*>>().single { it.name == "notes.category" }
        val remove = notes.button("notes.removeTemplate")
        category.selectedItem = "人设"
        assertTrue(remove.isEnabled)
        category.selectedItem = "世界观"
        assertFalse(remove.isEnabled)
        notes.tree().filterIsInstance<javax.swing.JTextArea>().single { it.name == "notes.fields" }.text = "城镇"
        assertTrue(remove.isEnabled)
        assertEquals(2, notes.result().outlineTemplates.size)
        assertEquals(setOf("CHARACTER"), initial.outlineTemplates.keys)
    }

    @Test fun emptyMenuAndSelectionAreNonDestructive() = onEdt {
        val card = detailMenuCard(380, "章节管理", "", Mark.CHECKLIST, emptyList(), {}) { fail() }
        card.render(380, 240)
        assertTrue(card.tree().filterIsInstance<JLabel>().any { it.text == "暂无可选项" })
        assertFalse(confirmDelete(JPanel(), emptyList()))
    }

    private fun onEdt(block: () -> Unit) = SwingUtilities.invokeAndWait {
        setupUi()
        try { block() } finally { setupUi() }
    }

    private fun Container.tree(): Sequence<Component> = sequence {
        for (child in components) {
            yield(child)
            if (child is Container) yieldAll(child.tree())
        }
    }

    private fun Container.button(id: String) = tree().filterIsInstance<JButton>().single { it.name == id }

    private fun DetailCard.render(w: Int, h: Int) {
        size = Dimension(w, h)
        repeat(2) {
            doLayout()
            tree().filterIsInstance<Container>().forEach { it.doLayout() }
        }
        val image = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try { printAll(graphics) } finally { graphics.dispose() }
        assertEquals(0, image.getRGB(0, 0))
    }
}
