package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.pad
import java.awt.BorderLayout
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Graphics
import java.awt.GridLayout
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.SwingUtilities

/** The preferred width is independent of temporary window constraints (e.g. opening the AI panel). */
internal class EditorSplit(
    private val sidebar: EditorNavigator,
    private val writing: JComponent
) : JPanel(null) {
    var onResize: (Int, Boolean) -> Unit = { _, _ -> }
    var requestedWidth = 372
        private set
    var collapsed = false
        private set
    private val strip = JPanel(BorderLayout()).apply {
        name = "editor.rail"
        background = palette.card
        border = pad(8, 4, 0, 4)
        add(JPanel(GridLayout(0, 1, 0, 9)).apply {
            add(shelfButton("", Mark.EXPAND, Tone.QUIET, "展开侧栏  Ctrl+B", 34, 19) { toggle() }.apply { name = "editor.expand" })
            add(shelfButton("", Mark.LIST, Tone.QUIET, "展开章节目录", 34, 19) { expand(); sidebar.switchTo(false) })
            add(shelfButton("", Mark.CHECKLIST, Tone.QUIET, "展开作品大纲", 34, 19) { expand(); sidebar.switchTo(true) })
        }, BorderLayout.NORTH)
    }
    private val divider = object : JComponent() {
        private var active = false
        private var start = 0
        private var initialWidth = 0
        init {
            name = "editor.divider"
            toolTipText = "拖动调整侧栏宽度，双击收起"
            cursor = Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR)
            val mouse = object : MouseAdapter() {
                override fun mouseEntered(e: MouseEvent) { active = true; repaint() }
                override fun mouseExited(e: MouseEvent) { active = false; repaint() }
                override fun mousePressed(e: MouseEvent) {
                    if (!SwingUtilities.isLeftMouseButton(e)) return
                    start = e.xOnScreen
                    initialWidth = sidebar.width
                }
                override fun mouseDragged(e: MouseEvent) {
                    if (!SwingUtilities.isLeftMouseButton(e)) return
                    resizeSidebar(initialWidth + e.xOnScreen - start)
                }
                override fun mouseReleased(e: MouseEvent) {
                    if (SwingUtilities.isLeftMouseButton(e) && initialWidth != requestedWidth) remember()
                }
                override fun mouseClicked(e: MouseEvent) {
                    if (SwingUtilities.isLeftMouseButton(e) && e.clickCount == 2) toggle()
                }
            }
            addMouseListener(mouse); addMouseMotionListener(mouse)
        }
        override fun paintComponent(g: Graphics) = g.drawSmooth {
            color = if (active) palette.soft else palette.page
            fillRect(0, 0, width, height)
            color = if (active) palette.accent else palette.muted
            fillRoundRect((width - 3) / 2, height / 2 - 23, 3, 46, 3, 3)
        }
    }

    init {
        name = "editor.split"
        background = palette.page
        minimumSize = Dimension(420, 300)
        add(sidebar); add(strip); add(divider); add(writing)
        sidebar.collapse = ::toggle
        restore(requestedWidth, false)
    }

    fun restore(width: Int, hidden: Boolean) {
        requestedWidth = width.coerceAtLeast(292)
        collapsed = hidden
        strip.isVisible = hidden
        sidebar.isVisible = !hidden
        divider.isVisible = !hidden
        revalidate(); repaint()
    }

    var assistantVisible = false
        set(value) {
            field = value
            forceExpanded = false
            revalidate()
        }
    private var forceExpanded = false
    private val compact get() = assistantVisible && width < 690 && !forceExpanded

    fun toggle() {
        val expand = collapsed || compact
        forceExpanded = expand && assistantVisible
        restore(requestedWidth, !expand)
        remember()
    }

    fun expand() { if (collapsed || compact) toggle() }
    private fun remember() = onResize(requestedWidth, collapsed)
    private val maxWidth get() = (width - 370 - 9).coerceAtLeast(292)

    private fun resizeSidebar(value: Int) {
        requestedWidth = value.coerceIn(292, maxWidth)
        revalidate(); repaint()
    }

    override fun doLayout() {
        val hidden = collapsed || compact
        strip.isVisible = hidden
        sidebar.isVisible = !hidden
        divider.isVisible = !hidden
        val w = if (hidden) 44 else requestedWidth.coerceAtMost(maxWidth)
        val gap = if (hidden) 1 else 9
        if (hidden) strip.setBounds(0, 0, w, height) else {
            sidebar.setBounds(0, 0, w, height)
            divider.setBounds(w, 0, gap, height)
        }
        writing.setBounds(w + gap, 0, (width - w - gap).coerceAtLeast(0), height)
    }
}
