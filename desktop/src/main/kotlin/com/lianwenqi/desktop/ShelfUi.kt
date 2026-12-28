package com.lianwenqi.desktop

import com.formdev.flatlaf.FlatDarkLaf
import com.formdev.flatlaf.FlatLightLaf
import com.formdev.flatlaf.FlatSystemProperties
import com.lianwenqi.desktop.EditorUi.font
import com.lianwenqi.desktop.EditorUi.pad
import java.awt.BasicStroke
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.Cursor
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Path2D
import javax.swing.Icon
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.UIManager
import javax.swing.plaf.FontUIResource
import kotlin.math.PI

/** Color roles shared with the Android UI. */
internal class ShelfPalette(val night: Boolean, val theme: DesktopTheme = DesktopTheme.WISTERIA) {
    private val colors = if (night) theme.dark else theme.light
    private val rgb = com.lianwenqi.theme.UiPalette.forNight(night)
    val page = Color(rgb.page)
    val card = Color(rgb.surface)
    val edge = Color(rgb.divider)
    val line = edge
    val ink = Color(rgb.text)
    val muted = Color(rgb.muted)
    val smallText = if (night) muted else Color(0x505B70)
    val accent = Color(colors.ink)
    val onAccent = Color(colors.onInk)
    val link = accent
    val soft = Color(colors.soft)
    val hover = soft
    val danger = Color(rgb.danger)
    val warning = Color(rgb.warning)
    val success = Color(rgb.success)
    val info = Color(rgb.info)
    val studio = StudioPalette(this)
}

internal var palette = ShelfPalette(false)
    private set

internal fun setupUi(night: Boolean = false, themeId: String = "wisteria") {
    System.setProperty(FlatSystemProperties.USE_NATIVE_LIBRARY, "false")
    palette = ShelfPalette(night, DesktopTheme.byId(themeId))
    if (night) FlatDarkLaf.setup() else FlatLightLaf.setup()
    UIManager.put("defaultFont", FontUIResource(font(14)))
    UIManager.put("Button.arc", 18)
    UIManager.put("Component.arc", 18)
    UIManager.put("TextComponent.arc", 20)
    UIManager.put("Component.focusColor", palette.accent)
    UIManager.put("Component.focusedBorderColor", palette.accent)
    UIManager.put("Component.borderColor", palette.line)
    UIManager.put("TabbedPane.underlineColor", palette.accent)
    UIManager.put("TabbedPane.inactiveUnderlineColor", palette.accent)
    UIManager.put("TabbedPane.selectedBackground", palette.soft)
    UIManager.put("TabbedPane.background", palette.card)
    UIManager.put("TabbedPane.hoverColor", palette.hover)
    UIManager.put("TabbedPane.contentAreaColor", palette.edge)
    UIManager.put("TabbedPane.tabHeight", 34)
    UIManager.put("CheckBox.background", palette.card)
    UIManager.put("CheckBox.foreground", palette.ink)
    for (state in listOf("focused", "hover", "pressed")) {
        UIManager.put("CheckBox.icon."+state+"SelectedBackground", palette.accent)
        UIManager.put("CheckBox.icon."+state+"SelectedBorderColor", palette.accent)
        UIManager.put("CheckBox.icon."+state+"CheckmarkColor", palette.onAccent)
    }
    UIManager.put("CheckBox.icon.selectedBackground", palette.accent)
    UIManager.put("CheckBox.icon.selectedBorderColor", palette.accent)
    UIManager.put("CheckBox.icon.checkmarkColor", palette.onAccent)
    UIManager.put("ToggleButton.selectedBackground", palette.soft)
    UIManager.put("ToggleButton.selectedForeground", palette.link)
    for (key in listOf("Button", "TextField", "TextArea", "TextPane", "FormattedTextField",
        "PasswordField", "ComboBox", "List", "Tree", "Table", "Spinner", "OptionPane", "ToolTip")) {
        UIManager.put("$key.background", palette.card)
        UIManager.put("$key.foreground", palette.ink)
        UIManager.put("$key.selectionBackground", palette.soft)
        UIManager.put("$key.selectionForeground", palette.accent)
        UIManager.put("$key.caretForeground", palette.accent)
    }
    UIManager.put("Button.hoverBackground", palette.soft)
    UIManager.put("Button.pressedBackground", palette.soft)
    UIManager.put("Component.accentColor", palette.accent)
    UIManager.put("Separator.foreground", palette.line)
    UIManager.put("Panel.background", palette.card)
    UIManager.put("Label.foreground", palette.ink)
    UIManager.put("PopupMenu.background", palette.card)
    UIManager.put("MenuItem.background", palette.card)
    UIManager.put("MenuItem.selectionBackground", palette.soft)
    UIManager.put("MenuItem.selectionForeground", palette.link)
    UIManager.put("MenuItem.minimumWidth", 140)
    UIManager.put("ScrollBar.width", 8)
    UIManager.put("ScrollBar.track", palette.card)
    UIManager.put("ScrollBar.thumb", palette.line)
    UIManager.put("ScrollBar.thumbArc", 10)
    UIManager.put("OptionPane.okButtonText", "确定")
    UIManager.put("OptionPane.cancelButtonText", "取消")
    UIManager.put("OptionPane.yesButtonText", "是")
    UIManager.put("OptionPane.noButtonText", "否")
}

internal inline fun Graphics.drawSmooth(block: Graphics2D.() -> Unit) {
    val g = create() as Graphics2D
    try {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        block(g)
    } finally {
        g.dispose()
    }
}

/** Vector icons follow the foreground of their control, including disabled and dark states. */
internal enum class Mark {
    BOOK, CHAT, SETTINGS, SYNC, FOLDER, MOON, SUN, ADD, MORE, SEARCH, SORT, GRID, LIST, EYE, PEN, PIN, BACK, CHECK,
    TRASH, DOCUMENT, CHECKLIST, CHEVRON, DOWN, UP, MOVE, CLOSE, COLLAPSE, EXPAND, GRIP, DOWNLOAD, MERGE, BOOKMARK,
    UNDO, REDO, MAGIC, BRUSH, LAYOUT, TOOLS, PASTE, SELECT, STATS, SAVE, TOP, REPLACE, INFO;

    fun icon(size: Int = 18, tint: Color? = null) = object : Icon {
        override fun getIconWidth() = size
        override fun getIconHeight() = size
        override fun paintIcon(c: Component, g: Graphics, x: Int, y: Int) = g.drawSmooth {
            translate(x, y)
            scale(size / 24.0, size / 24.0)
            color = tint ?: c.foreground
            stroke = BasicStroke(2.05f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            fun path(vararg p: Int) = draw(Path2D.Double().apply {
                moveTo(p[0].toDouble(), p[1].toDouble())
                for (i in 2 until p.size step 2) lineTo(p[i].toDouble(), p[i + 1].toDouble())
            })
            when (this@Mark) {
                INFO -> { drawOval(2, 2, 20, 20); fillOval(11, 6, 2, 2); drawLine(12, 11, 12, 17) }
                UNDO, REDO -> {
                    if (this@Mark == REDO) { translate(24, 0); scale(-1.0, 1.0) }
                    path(9, 4, 3, 10, 9, 16)
                    draw(Path2D.Double().apply {
                        moveTo(3.0, 10.0); lineTo(13.0, 10.0); curveTo(19.0, 10.0, 21.0, 13.0, 21.0, 19.0)
                    })
                }
                TOP -> { drawLine(5, 4, 19, 4); path(5, 14, 12, 7, 19, 14); drawLine(12, 7, 12, 21) }
                MAGIC -> {
                    path(3, 18, 14, 7, 17, 10, 6, 21, 3, 18); drawLine(11, 10, 14, 13)
                    path(6, 3, 6, 9); path(3, 6, 9, 6); path(19, 2, 19, 6); path(17, 4, 21, 4)
                    path(18, 15, 18, 21); path(15, 18, 21, 18)
                }
                BRUSH -> {
                    draw(Path2D.Double().apply {
                        moveTo(8.0, 13.0); curveTo(9.0, 10.0, 18.0, 2.0, 20.0, 3.0)
                        curveTo(22.0, 5.0, 14.0, 14.0, 11.0, 15.0); closePath()
                        moveTo(11.0, 15.0); curveTo(12.0, 21.0, 6.0, 22.0, 2.5, 20.0)
                        curveTo(6.0, 18.0, 3.0, 13.0, 8.0, 13.0); closePath()
                    })
                }
                LAYOUT -> for ((y, x) in listOf(5 to 9, 12 to 16, 19 to 8)) {
                    drawLine(3, y, x - 3, y); drawOval(x - 2, y - 2, 4, 4); drawLine(x + 3, y, 21, y)
                }
                TOOLS -> {
                    drawRoundRect(3, 7, 18, 14, 4, 4); path(8, 7, 8, 4, 16, 4, 16, 7)
                    drawLine(3, 13, 21, 13); drawLine(8, 12, 8, 15); drawLine(16, 12, 16, 15)
                }
                PASTE -> { drawRoundRect(5, 5, 14, 16, 3, 3); drawRoundRect(9, 3, 6, 4, 2, 2); drawLine(9, 11, 15, 11); drawLine(9, 15, 14, 15) }
                SELECT -> { path(3, 8, 3, 3, 8, 3); path(16, 3, 21, 3, 21, 8); path(21, 16, 21, 21, 16, 21); path(8, 21, 3, 21, 3, 16); drawRect(8, 8, 8, 8) }
                STATS -> { drawLine(4, 20, 21, 20); drawLine(6, 16, 6, 11); drawLine(12, 16, 12, 4); drawLine(18, 16, 18, 8) }
                SAVE -> { path(4, 3, 17, 3, 21, 7, 21, 21, 3, 21, 3, 3, 4, 3); path(8, 3, 8, 9, 16, 9, 16, 3); path(8, 21, 8, 14, 16, 14, 16, 21) }
                REPLACE -> { path(3, 8, 20, 8, 16, 4); path(21, 16, 4, 16, 8, 20) }
                BOOKMARK -> path(5, 3, 19, 3, 19, 21, 12, 16, 5, 21, 5, 3)
                BOOK -> {
                    drawRoundRect(4, 3, 16, 18, 3, 3)
                    drawLine(4, 17, 20, 17)
                    drawLine(9, 8, 16, 8)
                }
                CHAT -> {
                    draw(Path2D.Double().apply {
                        moveTo(5.0, 17.0); curveTo(-2.0, 7.0, 10.0, -1.0, 18.0, 5.0)
                        curveTo(26.0, 12.0, 18.0, 23.0, 8.0, 19.0); lineTo(3.0, 21.0); closePath()
                    })
                    for (a in 7..15 step 4) fillOval(a, 10, 2, 2)
                }
                SETTINGS -> {
                    drawOval(5, 5, 14, 14); drawOval(9, 9, 6, 6)
                    stroke = BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                    repeat(8) { drawLine(12, 3, 12, 4); rotate(PI / 4, 12.0, 12.0) }
                }
                SYNC -> {
                    drawArc(3, 4, 18, 16, 15, 145); path(3, 4, 3, 10, 9, 10)
                    drawArc(3, 4, 18, 16, 195, 145); path(15, 14, 21, 14, 21, 20)
                }
                FOLDER -> path(2, 5, 9, 5, 12, 8, 22, 8, 22, 20, 2, 20, 2, 5)
                MOON -> draw(Path2D.Double().apply {
                    moveTo(11.0, 3.0); curveTo(-1.0, 5.0, 1.0, 21.0, 13.0, 21.0)
                    curveTo(17.0, 21.0, 20.0, 18.0, 21.0, 15.0)
                    curveTo(13.0, 18.0, 7.0, 10.0, 11.0, 3.0); closePath()
                })
                SUN -> {
                    drawOval(7, 7, 10, 10)
                    repeat(8) { drawLine(12, 2, 12, 4); rotate(PI / 4, 12.0, 12.0) }
                }
                ADD -> { drawLine(4, 12, 20, 12); drawLine(12, 4, 12, 20) }
                MORE -> for (a in 2..18 step 8) fillOval(a, 10, 4, 4)
                SEARCH -> { drawOval(3, 3, 14, 14); drawLine(15, 15, 21, 21) }
                SORT -> { drawLine(3, 6, 14, 6); drawLine(3, 12, 11, 12); drawLine(3, 18, 8, 18)
                    drawLine(18, 5, 18, 19); path(14, 15, 18, 19, 22, 15) }
                GRID -> for (a in listOf(3, 14)) for (b in listOf(3, 14)) drawRoundRect(a, b, 7, 7, 2, 2)
                LIST -> for (a in 5..19 step 7) { fillOval(2, a - 1, 3, 3); drawLine(9, a, 21, a) }
                EYE -> {
                    draw(Path2D.Double().apply {
                        moveTo(2.0, 12.0); curveTo(7.0, 2.0, 17.0, 2.0, 22.0, 12.0)
                        curveTo(17.0, 22.0, 7.0, 22.0, 2.0, 12.0)
                    })
                    drawOval(9, 9, 6, 6)
                }
                PEN -> { path(4, 16, 16, 4, 20, 8, 8, 20, 3, 21, 4, 16); drawLine(13, 7, 17, 11) }
                PIN -> { path(7, 4, 17, 4, 16, 11, 19, 15, 5, 15, 8, 11, 7, 4); drawLine(12, 15, 12, 21) }
                BACK -> { path(10, 5, 3, 12, 10, 19); drawLine(3, 12, 21, 12) }
                CHECK -> path(4, 12, 10, 18, 20, 6)
                TRASH -> {
                    drawLine(3, 6, 21, 6); path(9, 5, 9, 3, 15, 3, 15, 5)
                    path(5, 7, 6, 21, 18, 21, 19, 7); drawLine(10, 10, 10, 17); drawLine(14, 10, 14, 17)
                }
                DOCUMENT -> {
                    path(5, 2, 14, 2, 19, 7, 19, 22, 5, 22, 5, 2); path(14, 2, 14, 7, 19, 7)
                    drawLine(9, 12, 15, 12); drawLine(9, 16, 14, 16)
                }
                CHECKLIST -> for (a in 5..19 step 7) { path(2, a, 4, a + 2, 8, a - 2); drawLine(11, a, 21, a) }
                CHEVRON -> path(9, 5, 16, 12, 9, 19)
                DOWN -> path(5, 9, 12, 16, 19, 9)
                UP -> path(5, 15, 12, 8, 19, 15)
                MOVE -> { path(3, 8, 3, 4, 10, 4, 13, 7, 21, 7, 21, 20, 3, 20, 3, 17); drawLine(2, 13, 14, 13); path(10, 9, 14, 13, 10, 17) }
                CLOSE -> { drawLine(5, 5, 19, 19); drawLine(5, 19, 19, 5) }
                COLLAPSE, EXPAND -> {
                    drawRoundRect(2, 4, 20, 16, 4, 4); drawLine(9, 5, 9, 19)
                    if (this@Mark == COLLAPSE) path(17, 9, 14, 12, 17, 15) else path(14, 9, 17, 12, 14, 15)
                }
                GRIP -> for (a in 5..19 step 7) { fillOval(7, a - 1, 3, 3); fillOval(14, a - 1, 3, 3) }
                DOWNLOAD -> { drawLine(12, 3, 12, 15); path(7, 10, 12, 15, 17, 10); path(4, 15, 4, 21, 20, 21, 20, 15) }
                MERGE -> { path(5, 21, 5, 17, 12, 10, 12, 3); path(19, 21, 19, 17, 12, 10); path(7, 8, 12, 3, 17, 8) }
            }
        }
    }
}

internal fun flow(gap: Int = 8, align: Int = FlowLayout.LEFT) = JPanel(FlowLayout(align, gap, 0)).apply {
    isOpaque = false
}

internal open class SurfacePanel(gap: Int = 0) : JPanel(BorderLayout(gap, gap)) {
    var outline = palette.edge
    init { isOpaque = false; background = palette.card }
    override fun paintComponent(g: Graphics) {
        g.drawSmooth {
            color = this@SurfacePanel.background
            fillRoundRect(0, 0, width, height, 28, 28)
            color = outline
            drawRoundRect(1, 1, width - 2, height - 2, 28, 28)
        }
        super.paintComponent(g)
    }
}

internal enum class Tone { NORMAL, PRIMARY, QUIET, ACTIVE, DANGER }

internal fun shelfButton(
    text: String, mark: Mark? = null, tone: Tone = Tone.NORMAL, tip: String = text,
    height: Int = 36, iconSize: Int = 17, action: () -> Unit
) = object : JButton(text, mark?.icon(iconSize)) {
    init {
        putClientProperty("html.disable", true)
        isContentAreaFilled = false
        isFocusPainted = false
        isBorderPainted = false
        isOpaque = false
        isRolloverEnabled = true
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        toolTipText = tip
        getAccessibleContext().accessibleName = tip
        font = font(14, tone == Tone.PRIMARY || tone == Tone.ACTIVE)
        foreground = when (tone) {
            Tone.PRIMARY -> palette.onAccent
            Tone.ACTIVE -> palette.link
            Tone.DANGER -> palette.danger
            Tone.QUIET -> palette.smallText
            else -> palette.ink
        }
        iconTextGap = 7
        border = if (text.isEmpty()) pad(0, 0, 0, 0) else pad(0, 9, 0, 9)
        preferredSize = Dimension(if (text.isEmpty()) height else preferredSize.width + 6, height)
        addActionListener { action() }
    }

    override fun paintComponent(g: Graphics) {
        val hover = isEnabled && (model.isRollover || model.isPressed)
        g.drawSmooth {
            color = when {
                tone == Tone.PRIMARY -> palette.accent
                tone == Tone.ACTIVE || model.isPressed || model.isSelected -> palette.soft
                hover -> palette.hover
                tone == Tone.QUIET || tone == Tone.DANGER -> Color(0, true)
                else -> palette.card
            }
            fillRoundRect(0, 0, width, getHeight(), 20, 20)
            if (hover && tone == Tone.PRIMARY) {
                color = palette.onAccent
                drawPrimaryHoverBorder(width, getHeight(), 20)
            } else if (tone == Tone.NORMAL) {
                color = palette.line
                drawRoundRect(1, 1, width - 2, getHeight() - 2, 20, 20)
            }
        }
        super.paintComponent(g)
    }
}
