package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.font
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.sync.DraftOutline
import java.awt.BorderLayout
import java.awt.Cursor
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.GridLayout
import java.awt.Rectangle
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.BorderFactory
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.Scrollable
import javax.swing.SwingConstants
import javax.swing.SwingUtilities

internal fun compactOutlineButton(
    title: String, id: String, tone: Tone = Tone.QUIET, icon: Mark? = null, hint: String = title,
    action: () -> Unit
): JButton = shelfButton(title, icon, tone, hint, height = 30, iconSize = 15, action = action).apply {
    name = id
    font = font(12, tone == Tone.PRIMARY || tone == Tone.ACTIVE)
    border = pad(0, 6, 0, 6)
    iconTextGap = 4
    val iconWidth = if (icon == null) 0 else 19
    preferredSize = Dimension(if (title.isEmpty()) 30 else getFontMetrics(font).stringWidth(title) + iconWidth + 16, 30)
}

/** Cards fill the viewport width and retain their own height even when another card is opened. */
internal class OutlineColumn : JPanel(null), Scrollable {
    init { background = palette.page }
    override fun getPreferredSize() = Dimension(230, components.sumOf { it.preferredSize.height + 10 })
    override fun doLayout() {
        var y = 0
        for (child in components) {
            val h = child.preferredSize.height
            child.setBounds(0, y, width, h)
            y += h + 10
        }
    }
    override fun getPreferredScrollableViewportSize() = preferredSize
    override fun getScrollableTracksViewportWidth() = true
    override fun getScrollableTracksViewportHeight() = false
    override fun getScrollableUnitIncrement(r: Rectangle, orientation: Int, direction: Int) = 28
    override fun getScrollableBlockIncrement(r: Rectangle, orientation: Int, direction: Int) = (r.height - 30).coerceAtLeast(28)
}

/** The header and preview are always actionable, including when the only field is the title. */
internal class OutlineCard(
    val item: DraftOutline, expanded: Boolean, selecting: Boolean, checked: Boolean,
    toggle: () -> Unit, edit: () -> Unit, move: () -> Unit, delete: () -> Unit,
    pin: () -> Unit, update: () -> Unit, startSelection: () -> Unit
) : SurfacePanel(5) {
    private val data = EditorOutlineFields(item)
    private val title = data.title.lineSequence().first().ifBlank { "未命名大纲" }
    private val avatar = label(title.take(Character.charCount(title.codePointAt(0))), 14, palette.link, true).apply {
        preferredSize = Dimension(30, 30)
        horizontalAlignment = SwingConstants.CENTER
    }
    private val badge = SurfacePanel().apply {
        background = palette.soft
        outline = palette.soft
        add(avatar)
    }
    private val heading = compactOutlineButton(title.take(128), "outline.open.${item.id}",
        hint = if (selecting) "选择「${title.take(50)}」" else title.take(128), action = toggle).apply {
        horizontalAlignment = SwingConstants.LEFT
        font = font(15, true)
        foreground = palette.ink
        border = pad(0, 3, 0, 0)
        editorShortcut("ENTER", toggle)
        addFocusListener(object : FocusAdapter() {
            override fun focusGained(e: FocusEvent) {
                val button = e.component as JButton
                button.scrollRectToVisible(Rectangle(button.size))
            }
        })
    }

    private var marked = false
    private val check = object : JComponent() {
        init { preferredSize = Dimension(30, 30) }
        override fun paintComponent(g: java.awt.Graphics) = g.drawSmooth {
            color = if (marked) palette.accent else palette.muted
            if (marked) {
                fillOval(5, 5, 20, 20)
                Mark.CHECK.icon(15, palette.onAccent).paintIcon(this@OutlineCard, this, 8, 8)
            } else drawOval(6, 6, 18, 18)
        }
    }

    init {
        name = "outline.item.${item.id}"
        border = pad(10, 11, 7, 9)
        val mouse = object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                when {
                    !selecting && SwingUtilities.isRightMouseButton(e) -> startSelection()
                    SwingUtilities.isLeftMouseButton(e) && e.clickCount == 1 && e.component !== heading -> toggle()
                }
            }
        }
        fun clickable(c: JComponent) {
            c.cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            c.addMouseListener(mouse)
        }
        clickable(this)
        clickable(heading)
        clickable(avatar)
        add(panel(4).apply {
            add(badge, BorderLayout.WEST)
            add(heading)
            if (selecting) {
                clickable(check)
                add(check, BorderLayout.EAST)
            } else add(flow(1, FlowLayout.RIGHT).apply {
                add(compactOutlineButton("", "outline.move.${item.id}", Tone.QUIET, Mark.MOVE, "移动到其他分类", move))
                add(compactOutlineButton("", "outline.delete.${item.id}", Tone.DANGER, Mark.TRASH, "删除大纲条目", delete))
            }, BorderLayout.EAST)
        }, BorderLayout.NORTH)
        val description = listOfNotNull(outlineCategory(item.category).take(90), item.tag.trim().takeIf { it.isNotBlank() }?.let { "#${it.take(90)}" })
            .joinToString("  ·  ")
        add(panel(4).apply {
            border = pad(0, 3, 1, 3)
            add(panel(4).apply {
                add(label(description, 11, palette.link).apply {
                    preferredSize = Dimension(preferredSize.width, 22)
                    clickable(this)
                })
                if (!selecting) add(compactOutlineButton(if (expanded) "收起" else "展开", "outline.expand.${item.id}",
                    Tone.QUIET, if (expanded) Mark.UP else Mark.DOWN, action = toggle).apply {
                    preferredSize = Dimension(60, 22)
                }, BorderLayout.EAST)
            }, BorderLayout.NORTH)
            if (expanded) add(detail().also { if (selecting) clickable(it.viewport.view as JComponent) }) else {
                val previews = data.fields.asSequence().flatMap { (key, text) ->
                    if (key == "内容") text.lineSequence().map { "" to it }
                    else sequenceOf(key to text)
                }.filter { it.first.isNotBlank() || it.second.isNotBlank() }.take(2).toList()
                add(JPanel(GridLayout(0, 1, 0, 3)).apply {
                    isOpaque = false
                    border = pad(1, 0, 4, 0)
                    for ((key, value) in previews.ifEmpty { listOf("" to "暂无内容") }) {
                        add(panel(7).apply {
                            if (key.isNotEmpty()) add(label(key.take(40), 12).apply {
                                preferredSize = Dimension(54, 18)
                                clickable(this)
                            }, BorderLayout.WEST)
                            add(label(value.take(180).replace('\n', ' ').ifBlank { "—" }, 12, palette.ink).apply { clickable(this) })
                        })
                    }
                })
            }
        })
        if (selecting) this.checked(checked)
        add(panel().apply {
            border = BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, palette.edge), pad(5, 0, 0, 0))
            add(flow(2).apply {
                fun status(text: String, key: String, icon: Mark, active: Boolean, action: () -> Unit) {
                    if (selecting) {
                        add(label(text, 12, if (active) palette.link else palette.muted, active).apply {
                            this.icon = icon.icon(15)
                            border = pad(0, 6, 0, 6)
                            preferredSize = Dimension(preferredSize.width, 30)
                            clickable(this)
                        })
                    } else {
                        add(compactOutlineButton(text, "outline.$key.${item.id}", if (active) Tone.ACTIVE else Tone.QUIET,
                            icon, if (active) "取消$text" else text, action).apply { isSelected = active })
                    }
                }
                status("常驻化", "pin", Mark.PIN, item.pinned, pin)
                status("可更新", "update", Mark.SYNC, item.updatable, update)
            }, BorderLayout.WEST)
            if (!selecting) add(compactOutlineButton("编辑", "outline.edit.${item.id}", Tone.QUIET, Mark.PEN, "编辑大纲条目", edit).apply {
                foreground = palette.link
            }, BorderLayout.EAST)
        }, BorderLayout.SOUTH)
    }

    fun checked(value: Boolean) {
        marked = value
        outline = if (value) palette.accent else palette.edge
        heading.accessibleContext.accessibleName = (if (value) "已选中" else "未选中") + "「${title.take(50)}」"
        heading.foreground = if (value) palette.link else palette.ink
        repaint()
    }

    private fun detail(): JScrollPane {
        val text = buildString {
            for ((key, value) in data.fields) {
                if (isNotEmpty()) append("\n\n")
                if (key != "内容" && key.isNotBlank()) appendLine(key)
                append(value.ifBlank { "—" })
            }
        }.ifBlank { "暂无内容" }
        val detail = EditorUi.area("大纲正文", 0, 13).apply {
            name = "outline.details.${item.id}"
            isEditable = false
            background = palette.card
            border = pad(8, 9, 8, 9)
            this.text = text
            caretPosition = 0
        }
        return EditorUi.scroll(detail).apply {
            val lines = text.lineSequence().take(10).sumOf { 1 + it.length / 17 }
            preferredSize = Dimension(200, lines.coerceIn(3, 10) * detail.getFontMetrics(detail.font).height + 18)
        }
    }
}
