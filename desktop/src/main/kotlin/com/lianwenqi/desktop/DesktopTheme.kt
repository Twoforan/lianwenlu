package com.lianwenqi.desktop

import com.lianwenqi.theme.UiPalette
import java.awt.*
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import javax.swing.*

internal data class Accent(val ink: Int, val onInk: Int, val soft: Int) {
    constructor(rgb: UiPalette) : this(rgb.accent, rgb.onAccent, rgb.accentSoft)
}

/** 日夜共用一个稳定的偏好 ID。紫藤直接使用两端共用的默认色。 */
internal enum class DesktopTheme(
    val id: String, val title: String, val verse: String,
    val light: Accent, val dark: Accent
) {
    WISTERIA("wisteria", "紫藤", "一庭花影落书笺",
        Accent(UiPalette.forNight(false)), Accent(UiPalette.forNight(true))),
    CLOUD("cloud", "闲云", "半卷闲云过远山",
        Accent(0x2369B4, 0xFFFFFF, 0xEEF6FF), Accent(0x87C1FF, 0x0A2C52, 0x202E42)),
    PINE("pine", "苍松", "松风入墨满山青",
        Accent(0x13745B, 0xFFFFFF, 0xEAF8F2), Accent(0x73D6B1, 0x0C382E, 0x1D332E)),
    HEARTH("hearth", "烘炉", "一炉星火暖寒窗",
        Accent(0xB7471D, 0xFFFFFF, 0xFFF2E9), Accent(0xFF9F73, 0x481D0A, 0x3D2822)),
    OSMANTHUS("osmanthus", "金桂", "桂香浮动满庭秋",
        Accent(0x92600B, 0xFFFFFF, 0xFFF6DE), Accent(0xF2C268, 0x402B08, 0x382F21)),
    BEGONIA("begonia", "海棠", "雨过海棠红半枝",
        Accent(0xB33967, 0xFFFFFF, 0xFFF0F5), Accent(0xFF98B9, 0x4D142D, 0x3B2432));

    companion object {
        fun byId(id: String) = entries.firstOrNull { it.id == id } ?: WISTERIA
    }
}

private class ThemeLandscape : JPanel() {
    init {
        preferredSize = Dimension(300, 106)
        isOpaque = false
        name = "general.landscape"
    }

    override fun paintComponent(g: Graphics) = g.drawSmooth {
        val w = width.toFloat()
        clip(RoundRectangle2D.Float(0f, 0f, w, 106f, 28f, 28f))
        paint = GradientPaint(0f, 0f, palette.soft, w, 0f, palette.card)
        fillRect(0, 0, width, 106)
        fun tint(alpha: Int) = Color(palette.accent.rgb and 0xffffff or (alpha shl 24), true)
        color = tint(84)
        fillOval((w * .70).toInt(), 16, 34, 34)
        val noise = java.util.Random(98)
        for (layer in 0..3) {
            val ridge = Path2D.Float()
            ridge.moveTo(w * .18, 106.0)
            for (x in (w * .18).toInt()..width step 2) {
                val u = x / w
                val height = (u - .18) * (87 - 11 * layer) + 10 * kotlin.math.sin(u * 17.0 + layer * 3) +
                    6 * kotlin.math.sin(u * 38.0 + layer) + 2 * kotlin.math.sin(u * 105.0) + noise.nextDouble() * 2.8
                ridge.lineTo(x.toDouble(), 106 - height + layer * 3)
            }
            ridge.lineTo(w.toDouble(), 106.0)
            paint = GradientPaint(0f, 24f, tint(45 + layer * 32), 0f, 110f, tint(9 + layer * 11))
            fill(ridge)
        }
        color = tint(180)
        for ((x, y) in listOf(0.55 to 30, 0.58 to 39, 0.61 to 24)) {
            val p = (w * x).toInt()
            drawArc(p - 8, y, 8, 8, 10, 90)
            drawArc(p, y - 2, 10, 12, 85, 80)
        }
        color = palette.accent
        font = Font("KaiTi", Font.BOLD, 32).takeIf { it.canDisplay('藤') } ?: EditorUi.font(30, true)
        drawString(palette.theme.title, 24, 50)
        fillRoundRect(97, 28, 20, 21, 5, 5)
        color = palette.onAccent
        font = EditorUi.font(13)
        drawString("文", 100, 43)
        color = palette.ink
        font = EditorUi.font(14)
        drawString(palette.theme.verse.toList().joinToString(" "), 26, 78)
    }
}

internal fun themeChooser(change: (DesktopTheme, Boolean) -> Unit) = EditorUi.panel(10).apply {
    add(ThemeLandscape(), BorderLayout.NORTH)
    add(heading("主题色", flow(4).apply {
        for (night in listOf(false, true)) {
            val active = night == palette.night
            add(shelfButton(if (night) "夜间" else "日间", if (night) Mark.MOON else Mark.SUN,
                if (active) Tone.ACTIVE else Tone.QUIET, height = 32) {
                if (!active) change(palette.theme, night)
            }.apply { isSelected = active })
        }
    }))
    add(JPanel(GridLayout(1, 6, 8, 0)).apply {
        isOpaque = false
        for (theme in DesktopTheme.entries) {
            val sample = ShelfPalette(palette.night, theme)
            add(object : JButton(theme.title) {
                init {
                    name = "theme." + theme.id
                    isSelected = theme == palette.theme
                    isContentAreaFilled = false
                    isBorderPainted = false
                    isFocusPainted = false
                    isRolloverEnabled = true
                    preferredSize = Dimension(86, 54)
                    cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                    font = EditorUi.font(14, isSelected)
                    foreground = if (isSelected) sample.accent else palette.ink
                    border = EditorUi.pad(0, 0, 0, 0)
                    iconTextGap = 8
                    icon = object : Icon {
                        override fun getIconWidth() = 26
                        override fun getIconHeight() = 26
                        override fun paintIcon(c: Component, g: Graphics, x: Int, y: Int) = g.drawSmooth {
                            color = sample.accent
                            fillOval(x, y, 26, 26)
                            if (isSelected) Mark.CHECK.icon(18, sample.onAccent).paintIcon(c, this, x + 4, y + 4)
                        }
                    }
                    addActionListener { if (!isSelected) change(theme, palette.night) }
                }
                override fun paintComponent(g: Graphics) {
                    g.drawSmooth {
                        color = if (model.isRollover || isSelected) sample.soft else palette.card
                        fillRoundRect(1, 1, width - 2, height - 2, 18, 18)
                        color = if (isSelected || hasFocus()) sample.accent else palette.edge
                        stroke = BasicStroke(if (isSelected) 1.7f else 1f)
                        drawRoundRect(1, 1, width - 2, height - 2, 18, 18)
                    }
                    super.paintComponent(g)
                }
            })
        }
    }, BorderLayout.SOUTH)
}
