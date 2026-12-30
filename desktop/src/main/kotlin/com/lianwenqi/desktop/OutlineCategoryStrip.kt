package com.lianwenqi.desktop

import java.awt.Cursor
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Point
import java.awt.Rectangle
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.SwingUtilities
import javax.swing.Timer

/** The first tab is the permanent "全部" filter, outside the saved category order. */
internal class OutlineCategoryStrip(
    private val expanded: Boolean,
    private val reorder: (Int, Int) -> Unit
) : JPanel(null) {
    private val tabs = mutableListOf<JButton>()
    private var held: JButton? = null
    private var insertion: Int? = null

    init {
        name = "outline.categories"
        background = palette.page
    }

    fun scroller(space: () -> Pair<Int, Int>) = object : JScrollPane(this) {
        init {
            border = null
            viewport.background = palette.page
            horizontalScrollBarPolicy = HORIZONTAL_SCROLLBAR_NEVER
            verticalScrollBar.unitIncrement = ROW
        }
        override fun getPreferredSize(): Dimension {
            val (width, limit) = space()
            return Dimension(120, arrange(width, false).coerceAtMost(limit))
        }
        override fun doLayout() {
            // Measure before reserving a scrollbar. Otherwise the bar itself can force a new row.
            val policy = if (arrange(width, false) > height) VERTICAL_SCROLLBAR_ALWAYS else VERTICAL_SCROLLBAR_NEVER
            if (verticalScrollBarPolicy != policy) verticalScrollBarPolicy = policy
            super.doLayout()
        }
    }

    override fun getPreferredSize() = Dimension(1, arrange(parent?.width ?: width, false))
    override fun doLayout() { arrange(width, true) }

    private fun arrange(available: Int, place: Boolean): Int {
        val limit = available.coerceAtLeast(1)
        val selected = tabs.firstOrNull { it.isSelected }
        var reserve = if (expanded || selected == null) 0 else selected.preferredSize.width.coerceAtMost(limit) + GAP
        var x = 0
        var y = 0
        for (button in tabs) {
            if (button === selected) reserve = 0
            val w = button.preferredSize.width.coerceAtMost(limit)
            if (expanded && x + w > limit) {
                x = 0
                y += ROW
            }
            val show = x + w + reserve <= limit
            if (place) {
                button.isVisible = show
                if (show) button.setBounds(x, y + 1, w, 31)
            }
            if (show) x += w + GAP
        }
        return y + ROW
    }

    fun addTab(button: JButton, movable: Boolean) {
        tabs.add(button)
        add(button)
        if (!movable) return
        val drag = object : MouseAdapter() {
            private val hold = Timer(320) {
                if (button.model.isPressed) {
                    held = button
                    // End the button press without firing its filter action on mouse-up.
                    button.model.isArmed = false
                    button.model.isPressed = false
                    button.cursor = Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR)
                    repaint()
                }
            }.apply { isRepeats = false }

            override fun mousePressed(e: MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(e)) hold.restart()
            }

            override fun mouseDragged(e: MouseEvent) {
                if (held !== button) return
                val p = SwingUtilities.convertPoint(button, e.point, this@OutlineCategoryStrip)
                scrollRectToVisible(Rectangle(p.x, p.y - 10, 1, 21))
                insertion = slot(p)
                repaint()
            }

            override fun mouseReleased(e: MouseEvent) {
                hold.stop()
                if (held !== button) return
                val from = tabs.indexOf(button)
                val target = insertion
                button.cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                held = null
                insertion = null
                repaint()
                if (target == null || !visibleRect.contains(SwingUtilities.convertPoint(button, e.point, this@OutlineCategoryStrip))) return
                val to = if (target > from) target - 1 else target
                if (to != from) reorder(from - 1, to - 1)
            }
        }
        button.addMouseListener(drag)
        button.addMouseMotionListener(drag)
    }

    private fun slot(p: Point): Int? {
        val row = tabs.indices.filter { it > 0 && tabs[it].isVisible && tabs[it].y / ROW == p.y / ROW }
        return row.firstOrNull { p.x < tabs[it].bounds.centerX } ?: row.lastOrNull()?.plus(1)
    }

    override fun paintChildren(g: Graphics) {
        super.paintChildren(g)
        val source = held ?: return
        g.drawSmooth {
            color = palette.accent
            drawRoundRect(source.x + 1, source.y + 1, source.width - 2, source.height - 2, 20, 20)
            val index = insertion ?: return@drawSmooth
            val next = tabs.getOrNull(index)?.takeIf { it.isVisible }
            val anchor = next ?: tabs[index - 1]
            val x = if (next != null) anchor.x - 3 else anchor.x + anchor.width + 1
            fillRoundRect(x.coerceIn(0, (width - 3).coerceAtLeast(0)), anchor.y + 3, 3, 25, 3, 3)
        }
    }

    private companion object {
        const val GAP = 5
        const val ROW = 36
    }
}
