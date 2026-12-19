package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.font
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import java.awt.BasicStroke
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.Container
import java.awt.Cursor
import java.awt.Dialog
import java.awt.Dimension
import java.awt.Graphics
import java.awt.GraphicsDevice
import java.awt.GridBagLayout
import java.awt.GridLayout
import java.awt.Rectangle
import java.awt.Window
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import java.awt.geom.Path2D
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JDialog
import javax.swing.JPanel
import javax.swing.JRootPane
import javax.swing.JScrollPane
import javax.swing.JTextPane
import javax.swing.KeyStroke
import javax.swing.LayoutFocusTraversalPolicy
import javax.swing.RootPaneContainer
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.WindowConstants
import javax.swing.text.SimpleAttributeSet
import javax.swing.text.StyleConstants

internal data class DetailAction(
    val title: String,
    val description: String,
    val icon: Mark,
    val danger: Boolean = false,
    val run: () -> Unit
)

internal fun confirmDeletion(
    parent: Component, type: String, name: String, note: String = "删除后不可恢复。", confirmLabel: String = "删除"
): Boolean {
    var confirmed = false
    showDetailDialog(parent, "删除$type", "detail.delete", 416) { available, close ->
        deletionCard(available.width, type, name, note, confirmLabel, close) { confirmed = true; close() }
    }
    return confirmed
}

internal fun showDetailMenu(parent: Component, title: String, subtitle: String, icon: Mark, actions: List<DetailAction>) {
    var selected: DetailAction? = null
    showDetailDialog(parent, title, "detail.menu", 440) { available, close ->
        detailMenuCard(available.width, title, subtitle, icon, actions, close, available.height) { selected = it; close() }
    }
    // A callback may open another modal dialog. Release the first modal loop and its scrim first.
    selected?.run?.invoke()
}

/** A single owner-sized modal surface. Clicking the scrim cancels, clicking blank card space does not. */
internal fun showDetailDialog(
    parent: Component, title: String, id: String, preferredWidth: Int, build: (Dimension, () -> Unit) -> DetailCard
) {
    val owner = parent as? Window ?: SwingUtilities.getWindowAncestor(parent)
    val dialog = JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL).apply {
        name = id
        isUndecorated = true
        isResizable = false
        rootPane.windowDecorationStyle = JRootPane.NONE
        defaultCloseOperation = WindowConstants.DISPOSE_ON_CLOSE
    }
    val host = (owner as? RootPaneContainer)?.rootPane?.takeIf { it.isShowing }
    val area = host?.let { Rectangle(it.locationOnScreen, it.size) }
        ?: java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    val available = Dimension(minOf(preferredWidth, area.width - 32).coerceAtLeast(240),
        minOf(640, area.height - 32).coerceAtLeast(180))
    val card = build(available, dialog::dispose)
    card.preferredSize = Dimension(available.width, minOf(card.preferredSize.height, available.height))
    val transparent = dialog.graphicsConfiguration.device.isWindowTranslucencySupported(
        GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT)
    if (transparent) dialog.background = Color(0, true)
    dialog.contentPane = StudioOverlay(card, host.takeUnless { transparent },
        Color(0, 0, 0, if (palette.night) 120 else 82), shadow = true, close = dialog::dispose)
    dialog.bounds = area
    dialog.rootPane.defaultButton = card.defaultAction
    dialog.focusTraversalPolicy = object : LayoutFocusTraversalPolicy() {
        override fun getDefaultComponent(aContainer: Container) = card.initialFocus
    }
    dialog.rootPane.registerKeyboardAction({ dialog.dispose() }, KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW)
    try { dialog.isVisible = true } finally { dialog.dispose() }
}

/** The header and footer never scroll. The body fills the remaining height on smaller displays. */
internal class DetailCard(close: () -> Unit) : JPanel(BorderLayout()) {
    val cancel = shelfButton("取消", height = 44, action = close).apply {
        name = "detail.cancel"
        font = font(14, true)
        foreground = palette.muted
    }

    var initialFocus: JComponent = cancel
    var defaultAction: JButton = cancel

    init { isOpaque = false }

    fun body(component: JComponent) {
        add(EditorUi.scroll(component).apply {
            isOpaque = false
            viewport.isOpaque = false
            verticalScrollBar.unitIncrement = 24
            verticalScrollBarPolicy = JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED
        })
    }

    override fun paintComponent(g: Graphics) = g.drawSmooth {
        color = palette.card
        fillRoundRect(0, 0, width, height, 48, 48)
        color = palette.line
        drawRoundRect(1, 1, width - 2, height - 2, 48, 48)
    }
}

internal class DetailBadge(val mark: Mark, val side: Int, val iconSize: Int, val tint: Color, val fill: Color) : JPanel() {
    init { isOpaque = false; preferredSize = Dimension(side, side) }
    override fun paintComponent(g: Graphics) = g.drawSmooth {
        color = fill
        val x = (width - side) / 2
        val y = (height - side) / 2
        fillRoundRect(x, y, side, side, side * 2 / 3, side * 2 / 3)
        mark.icon(iconSize, tint).paintIcon(this@DetailBadge, this, (width - iconSize) / 2, (height - iconSize) / 2)
    }
}

private fun menuHeading(value: String, lineWidth: Int, size: Int, bold: Boolean, maxLines: Int) =
    JPanel(GridLayout(0, 1, 0, 2)).apply {
        isOpaque = false
        accessibleContext.accessibleName = value
        val metrics = getFontMetrics(font(size, bold))
        var rest = value.replace('\n', ' ').replace('\r', ' ')
        while (rest.isNotEmpty() && componentCount < maxLines) {
            val lastLine = componentCount == maxLines - 1
            val limit = if (lastLine && metrics.stringWidth(rest) > lineWidth) lineWidth - metrics.stringWidth("…") else lineWidth
            var end = 0
            var used = 0
            while (end < rest.length) {
                val cp = rest.codePointAt(end)
                used += metrics.charWidth(cp)
                if (used > limit && end > 0) break
                end += Character.charCount(cp)
            }
            val line = rest.take(end) + if (lastLine && end < rest.length) "…" else ""
            add(label(line, size, if (bold) palette.ink else palette.muted, bold))
            rest = rest.drop(end)
        }
    }

/** Styled plain text keeps user-supplied names literal, including <html>, long URLs and line breaks. */
private fun paragraph(value: String, lineWidth: Int, pointSize: Int, boldText: IntRange = IntRange.EMPTY) = JTextPane().apply {
    isEditable = false
    isFocusable = false
    isOpaque = false
    border = null
    font = font(pointSize)
    foreground = palette.muted
    text = value
    val align = SimpleAttributeSet().apply {
        StyleConstants.setAlignment(this, StyleConstants.ALIGN_CENTER)
        StyleConstants.setLineSpacing(this, 0.16f)
    }
    styledDocument.setParagraphAttributes(0, document.length, align, false)
    if (!boldText.isEmpty()) {
        val emphasis = SimpleAttributeSet().apply {
            StyleConstants.setBold(this, true)
            StyleConstants.setForeground(this, palette.ink)
        }
        styledDocument.setCharacterAttributes(boldText.first, boldText.last - boldText.first + 1, emphasis, false)
    }
    setSize(lineWidth, Short.MAX_VALUE.toInt())
    preferredSize = Dimension(lineWidth, preferredSize.height)
    caretPosition = 0
}

private fun warning() = object : JPanel(BorderLayout()) {
    init {
        isOpaque = false
        border = pad(10, 4, 10, 4)
        add(label("此操作不可撤销，请谨慎操作", 12, palette.warning).apply {
            horizontalAlignment = SwingConstants.CENTER
            iconTextGap = 7
            icon = object : javax.swing.Icon {
                override fun getIconWidth() = 16
                override fun getIconHeight() = 16
                override fun paintIcon(c: Component, g: Graphics, x: Int, y: Int) = g.drawSmooth {
                    translate(x, y)
                    color = c.foreground
                    stroke = BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                    draw(Path2D.Double().apply { moveTo(8.0, 1.5); lineTo(15.0, 14.0); lineTo(1.0, 14.0); closePath() })
                    drawLine(8, 6, 8, 9)
                    fillOval(7, 11, 2, 2)
                }
            }
        })
    }
    override fun paintComponent(g: Graphics) = g.drawSmooth {
        color = palette.warning.alpha(0.12f)
        fillRoundRect(0, 0, width, height, 22, 22)
        color = palette.warning.alpha(0.12f)
        drawRoundRect(1, 1, width - 2, height - 2, 22, 22)
    }
}

private fun destructiveButton(caption: String, confirm: () -> Unit) = object : JButton() {
    init {
        name = "detail.confirm"
        putClientProperty("html.disable", true)
        text = caption
        font = font(14, true)
        foreground = if (palette.night) palette.page else palette.card
        isContentAreaFilled = false
        isBorderPainted = false
        isFocusPainted = false
        isDefaultCapable = false
        isRolloverEnabled = true
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        border = pad(0, 4, 0, 4)
        preferredSize = Dimension(100, 44)
        addActionListener { confirm() }
    }
    override fun paintComponent(g: Graphics) {
        g.drawSmooth {
            val active = model.isRollover || model.isPressed
            color = palette.danger
            fillRoundRect(0, 0, width, height, 26, 26)
            if (active) {
                color = foreground
                drawRoundRect(3, 3, width - 6, height - 6, 20, 20)
            }
        }
        super.paintComponent(g)
    }
}

internal fun deletionCard(
    cardWidth: Int, type: String, target: String, note: String, confirmLabel: String, close: () -> Unit, confirm: () -> Unit
) = DetailCard(close).apply {
    border = pad(22, 20, 18, 20)
    val textWidth = cardWidth - 56
    val description = "确定删除 $target 吗？"
    val start = "确定删除 ".length
    body(panel(14).apply {
        add(DetailBadge(Mark.TRASH, 54, 28, palette.danger,
            palette.danger.alpha(0.12f)), BorderLayout.NORTH)
        add(panel(9).apply {
            add(label("删除$type", 19, palette.ink, true).apply { horizontalAlignment = SwingConstants.CENTER }, BorderLayout.NORTH)
            add(panel(2).apply {
                add(paragraph(description, textWidth, 14, start until start + target.length), BorderLayout.NORTH)
                if (note.isNotBlank()) add(paragraph(note, textWidth, 13))
            })
        })
        add(warning(), BorderLayout.SOUTH)
    })
    add(JPanel(GridLayout(1, 2, 10, 0)).apply {
        isOpaque = false
        border = pad(22, 0, 0, 0)
        add(cancel)
        add(destructiveButton(confirmLabel, confirm))
    }, BorderLayout.SOUTH)
}

private fun actionRow(item: DetailAction, pick: (DetailAction) -> Unit) = object : JButton() {
    init {
        putClientProperty("html.disable", true)
        text = item.title
        getAccessibleContext().accessibleDescription = item.description
        foreground = if (item.danger) palette.danger else palette.ink
        isContentAreaFilled = false
        isFocusPainted = false
        isBorderPainted = false
        isDefaultCapable = false
        isOpaque = false
        isRolloverEnabled = true
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        preferredSize = Dimension(100, if (item.description.isBlank()) 56 else 66)
        maximumSize = Dimension(Int.MAX_VALUE, preferredSize.height)
        addActionListener { pick(item) }
        registerKeyboardAction({ doClick(0) }, KeyStroke.getKeyStroke("ENTER"), WHEN_FOCUSED)
        addFocusListener(object : FocusAdapter() {
            override fun focusGained(e: FocusEvent) = scrollRectToVisible(Rectangle(size))
        })
    }
    override fun paintComponent(g: Graphics) {
        val owner = this
        g.drawSmooth {
            if (model.isRollover || model.isPressed) {
                color = if (model.isPressed) palette.soft else palette.hover
                fillRoundRect(0, 0, width, height, 24, 24)
            }
            item.icon.icon(21, if (item.danger) palette.danger else palette.link).paintIcon(owner, this, 12, (height - 21) / 2)
            if (!item.danger) Mark.CHEVRON.icon(18, palette.muted).paintIcon(owner, this, width - 30, (height - 18) / 2)
            val space = width - if (item.danger) 58 else 86
            val hasDescription = item.description.isNotBlank()
            color = owner.foreground
            font = font(15, true)
            drawString(ellipsize(item.title, space), 47, if (hasDescription) 26 else 34)
            if (hasDescription) {
                color = palette.muted
                font = font(12)
                drawString(ellipsize(item.description, space), 47, 48)
            }
        }
    }
}

internal fun detailMenuCard(
    cardWidth: Int, title: String, subtitle: String, icon: Mark, actions: List<DetailAction>, close: () -> Unit,
    maxHeight: Int = 640, pick: (DetailAction) -> Unit
) = DetailCard(close).apply {
    val headingWidth = (cardWidth - 132).coerceAtLeast(80)
    val compact = maxHeight < 300
    add(panel(12).apply {
        val inset = if (compact) 6 else 18
        border = BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, palette.edge), pad(inset, 20, inset, 10))
        add(DetailBadge(icon, 42, 22, palette.link, palette.soft), BorderLayout.WEST)
        add(panel(2).apply {
            add(menuHeading(title, headingWidth, 18, true, if (compact) 1 else 3), BorderLayout.NORTH)
            if (subtitle.isNotBlank()) add(menuHeading(subtitle, headingWidth, 12, false, if (compact) 1 else 2))
        })
        add(JPanel(GridBagLayout()).apply {
            isOpaque = false
            add(shelfButton("", Mark.CLOSE, Tone.QUIET, "关闭菜单", 36, 20, close).apply { name = "detail.close" })
        }, BorderLayout.EAST)
    }, BorderLayout.NORTH)
    val rows = actions.map { actionRow(it, pick) }
    body(JPanel().apply {
        isOpaque = false
        layout = BoxLayout(this, BoxLayout.Y_AXIS)
        border = pad(8, 12, 8, 12)
        rows.forEachIndexed { index, button ->
            if (index > 0 && actions[index].danger) add(panel().apply {
                maximumSize = Dimension(Int.MAX_VALUE, 13)
                border = BorderFactory.createCompoundBorder(pad(6, 8, 6, 8), BorderFactory.createMatteBorder(1, 0, 0, 0, palette.edge))
            })
            add(button.apply { name = "detail.action.$index" })
        }
        if (rows.isEmpty()) add(label("暂无可选项", 14).apply { border = pad(16, 16, 16, 16) })
    })
    val controls = rows + cancel
    controls.forEachIndexed { i, button ->
        for ((key, step) in listOf("UP" to -1, "DOWN" to 1)) {
            button.registerKeyboardAction({ controls[Math.floorMod(i + step, controls.size)].requestFocusInWindow() },
                KeyStroke.getKeyStroke(key), JComponent.WHEN_FOCUSED)
        }
    }
    add(panel().apply {
        border = BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, palette.edge), pad(8, 16, 8, 16))
        add(cancel)
    }, BorderLayout.SOUTH)
}
