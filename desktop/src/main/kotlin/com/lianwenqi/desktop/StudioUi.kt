package com.lianwenqi.desktop

import java.awt.AlphaComposite
import java.awt.BasicStroke
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.Cursor
import java.awt.Dialog
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Font
import java.awt.FontMetrics
import java.awt.GradientPaint
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GraphicsDevice
import java.awt.GraphicsEnvironment
import java.awt.GridBagLayout
import java.awt.Image
import java.awt.Insets
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.Window
import java.awt.event.ActionEvent
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.font.TextAttribute
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import java.text.AttributedString
import java.util.concurrent.ConcurrentHashMap
import javax.imageio.ImageIO
import javax.swing.AbstractAction
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.Icon
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JDialog
import javax.swing.JLabel
import javax.swing.JMenuItem
import javax.swing.JPanel
import javax.swing.JPopupMenu
import javax.swing.JRootPane
import javax.swing.JScrollPane
import javax.swing.JTextArea
import javax.swing.JTextPane
import javax.swing.JToggleButton
import javax.swing.JViewport
import javax.swing.KeyStroke
import javax.swing.Scrollable
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.Timer
import javax.swing.WindowConstants
import javax.swing.plaf.basic.BasicScrollBarUI
import javax.swing.text.SimpleAttributeSet
import javax.swing.text.StyleConstants
import javax.swing.text.StyledDocument
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Chapter details and assistant use exactly the same roles as the shelf. */
internal class StudioPalette(base: ShelfPalette) {
    val night = base.night
    val paper = base.card
    val side = base.card
    val rail = base.page
    val field = base.page
    val ink = base.ink
    val text = base.ink
    val dim = base.muted
    val smallText = base.smallText
    val light = base.muted
    val line = base.line
    val edge = base.edge
    val hover = base.soft
    val accent = base.accent
    val onAccent = base.onAccent
    val hot = base.accent
    val soft = base.soft
    val pale = base.soft
    val note = base.page
    val chip = base.soft
    val good = base.success
}

internal fun studioColors(): StudioPalette = palette.studio
internal fun sidebarColors(): StudioPalette = palette.studio

internal interface StudioThemed {
    val studioPalette: StudioPalette
}

internal fun Component.studioColorsResolved(): StudioPalette {
    var current: Component? = this
    while (current != null) {
        if (current is StudioThemed) return current.studioPalette
        current = current.parent
    }
    return studioColors()
}

internal fun Color.alpha(value: Float) = Color(red, green, blue, (value.coerceIn(0f, 1f) * 255).roundToInt())
// Respect Windows ClearType settings when painting text on custom Swing surfaces.
internal val desktopTextAA by lazy {
    val hints = java.awt.Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints") as? Map<*, *>
    hints?.get(RenderingHints.KEY_TEXT_ANTIALIASING) ?: RenderingHints.VALUE_TEXT_ANTIALIAS_ON
}

internal object StudioFonts {
    private val serifBase: Font? = runCatching {
        val stream = StudioFonts::class.java.getResourceAsStream("/fonts/NotoSerifSC-Regular.ttf")
        if (stream == null) null else stream.use { Font.createFont(Font.TRUETYPE_FONT, it) }
    }.getOrNull()
    private val sansFamily: String = GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.toSet().let { available ->
        listOf("Microsoft YaHei UI", "Microsoft YaHei", "PingFang SC", "Noto Sans SC", "SimHei", "Segoe UI")
            .firstOrNull { it in available } ?: Font.DIALOG
    }

    fun pxToPt(px: Float): Float = px
    fun sans(px: Float, bold: Boolean = false, tracking: Float = 0f): Font {
        val base = Font(sansFamily, if (bold) Font.BOLD else Font.PLAIN, 1).deriveFont(pxToPt(px))
        return if (tracking == 0f) base else base.deriveFont(mapOf(TextAttribute.TRACKING to tracking))
    }
    fun serif(px: Float, bold: Boolean = false, tracking: Float = 0f): Font {
        val base = serifBase?.deriveFont(if (bold) Font.BOLD else Font.PLAIN, pxToPt(px))
            ?: Font(Font.SERIF, if (bold) Font.BOLD else Font.PLAIN, 1).deriveFont(pxToPt(px))
        return if (tracking == 0f) base else base.deriveFont(mapOf(TextAttribute.TRACKING to tracking))
    }
    fun tracking(font: Font, value: Float): Font = font.deriveFont(mapOf(TextAttribute.TRACKING to value))
}

internal object SvgPaths {
    private val cache = ConcurrentHashMap<String, Path2D>()

    private val data = mapOf(
        // The solid task paw from ic_agent_task_paw.xml, fitted to the desktop 24-unit icon grid.
        "paw" to ("M18 5C17.7 7 16.3 8.6 14.8 8.4C13.3 8.2 12.4 6.4 12.6 4.3C12.9 2.3 14.4 .8 15.8 1C17.3 1.2 18.3 3.1 18 5Z" +
            "M9.5 8.4C11 8.2 12 6.4 11.7 4.3C11.4 2.3 10 .8 8.5 1C7 1.2 6 3.1 6.3 5C6.6 7 8 8.6 9.5 8.4Z" +
            "M4.5 12.8C5.8 12.2 6.2 10 5.4 8.2C4.5 6.4 2.7 5.4 1.4 6C0 6.7 -.4 8.7 .4 10.6C1.3 12.5 3.1 13.5 4.5 12.8Z" +
            "M23.6 10.9C22.7 12.8 20.9 13.8 19.6 13.1C18.2 12.5 17.8 10.4 18.6 8.5C19.5 6.7 21.3 5.7 22.6 6.3C24 7 24.4 9 23.6 10.9Z" +
            "M11.4 11.6C8 11.6 6.5 14.4 4.4 16.6C2 19.4 3.5 23.5 7.2 23.1C9 22.8 9.9 21.6 11.4 21.6C13 21.6 13.8 22.8 15.6 23.1C19.3 23.5 20.8 19.4 18.4 16.6C16.2 14.4 14.7 11.6 11.4 11.6Z"),
        "image" to "M5 4h14q2 0 2 2v12q0 2-2 2H5q-2 0-2-2V6q0-2 2-2ZM3 17l6-6 4 4 3-3 5 5M15 8h.1",
        "link" to "M10 13a5 5 0 0 0 7 0l3-3a5 5 0 0 0-7-7l-2 2M14 11a5 5 0 0 0-7 0l-3 3a5 5 0 0 0 7 7l2-2",
        "leftbar" to "M9 4v16M5 4h14q2 0 2 2v12q0 2-2 2H5q-2 0-2-2V6q0-2 2-2Z",
        "rightbar" to "M15 4v16M5 4h14q2 0 2 2v12q0 2-2 2H5q-2 0-2-2V6q0-2 2-2Z",
        "book" to "M12 6Q8 3 2 5v14q6-2 10 1 4-3 10-1V5q-6-2-10 1v14",
        "more" to "M4 12h.1M12 12h.1M20 12h.1",
        "search" to "M17 10a7 7 0 1 1-14 0 7 7 0 1 1 14 0Zm-2 5 6 6",
        "sort" to "M3 5h12M3 11h9M3 17h6M18 4v16m-4-4 4 4 4-4",
        "left" to "m15 6-6 6 6 6", "right" to "m9 6 6 6-6 6", "down" to "m6 9 6 6 6-6", "up" to "m6 15 6-6 6 6",
        "undo" to "M9 5 3 11l6 6M3 11h11q7 0 7 8", "redo" to "m15 5 6 6-6 6m6-6H10q-7 0-7 8",
        "back" to "M21 12H4m7-7-7 7 7 7", "arrowup" to "M12 21V3m-7 7 7-7 7 7",
        "align" to "M3 5h18M3 10h12M3 15h18M3 20h12", "plus" to "M12 5v14M5 12h14", "x" to "m6 6 12 12M6 18 18 6",
        "bolt" to "M13 2 4.5 14H11l-1 8 8.5-12H12l1-8Z",
        "shield" to "M12 2 4 5v6q0 7 8 11 8-4 8-11V5L12 2ZM8 12l3 3 5-6",
        "wrench" to "M14.8 5.1 18.9 1a5.5 5.5 0 0 1-6.8 6.8L1.9 18a3 3 0 0 0 4.1 4.1L16.2 11.9A5.5 5.5 0 0 1 23 5.1L18.9 9.2",
        "send" to "M21 3 3 10l7 3 3 7 8-17Zm-11 10 5-5",
        "folder" to "M3 7a2 2 0 0 1 2-2h5l2 2h7q2 0 2 2v9q0 2-2 2H5q-2 0-2-2ZM3 10h18",
        "summary" to "M6 3h12q2 0 2 2v14q0 2-2 2H6q-2 0-2-2V5q0-2 2-2ZM8 8h8m-8 4h8m-8 4h5",
        "file" to "M6 3h8l5 5v11q0 2-2 2H6q-2 0-2-2V5q0-2 2-2ZM14 3v6h5M8 13h7m-7 4h5",
        "checked" to "M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0Zm-13 .2 2.8 2.9L16 9.6",
        "eye" to "M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12Zm13 0a3 3 0 1 1-6 0 3 3 0 1 1 6 0Z",
        "focus" to "M8 3H5Q3 3 3 5v3M16 3h3q2 0 2 2v3M8 21H5q-2 0-2-2v-3m13 5h3q2 0 2-2v-3",
        "expand" to "M14 4h6v6m0-6-7 7m-3 9H4v-6m0 6 7-7",
        "stars" to "M10.4 3.4C11.7 9 13.5 11 19 12.4c.8.2.8 1.1 0 1.3-5.5 1.3-7.3 3.3-8.6 8.7-.2.8-1.1.8-1.3 0-1.3-5.4-3.2-7.4-8.5-8.7-.8-.2-.8-1.1 0-1.3C6 11 7.8 9 9.1 3.4c.2-.8 1.1-.8 1.3 0ZM19 0q.9 4.5 5 5.2-4.2 1-5 5.1-.8-4.1-5-5.1Q18 4.5 19 0Z",
        "newchat" to "M20 13v5q0 3-3 3H6q-3 0-3-3V7q0-3 3-3h6m7-2 3 3-10 10-4 1 1-4Z",
        "history" to "M3 4v6h6m-6 0a9 9 0 1 1 1.7 8M12 7v5l3.5 2",
        "sliders" to "M3 6h3m4 0h11M3 12h11m4 0h3M3 18h3m4 0h11M10 6a2 2 0 1 1-4 0 2 2 0 1 1 4 0Zm8 6a2 2 0 1 1-4 0 2 2 0 1 1 4 0Zm-8 6a2 2 0 1 1-4 0 2 2 0 1 1 4 0Z",
        "pen" to "m16 4 4 4M4 20l5-1L21 7q2-2 0-4t-4 0L5 15Z",
        "feather" to "M3 21 15 9m-9 9v-6l8-8a4.6 4.6 0 0 1 6.5 6.5L18 13h-5l2 2-3 3Z",
        "magic" to "M3 18 14 7l3 3L6 21Zm8-8 3 3M6 3v4M4 5h4m11-3v4m-2-2h4m-2 10v5m-2.5-2.5h5",
        "copy" to "M10 8h9q2 0 2 2v9q0 2-2 2h-9q-2 0-2-2v-9q0-2 2-2Zm6-4q0-1-2-1H5q-2 0-2 2v9q0 2 1 2",
        "refresh" to "M20 4v6h-6M4 20v-6h6M20 10A8 8 0 0 0 4.4 9M4 14a8 8 0 0 0 15.6 1",
        "moon" to "M21 14A9 9 0 1 1 10 3a8 8 0 0 0 11 11Z",
        "sun" to "M16 12a4 4 0 1 1-8 0 4 4 0 1 1 8 0ZM12 2v2m0 16v2M2 12h2m16 0h2M5 5l1.5 1.5m11 11L19 19M5 19l1.5-1.5m11-11L19 5",
        "settings" to "M10 2h4l.8 2.7 2 .9 2.7-.7 2 3.4-2 2v3.3l2 2-2 3.5-2.7-.8-2 .9L14 22h-4l-.8-2.8-2-.9-2.7.8-2-3.5 2-2v-3.3l-2-2 2-3.4 2.7.7 2-.9ZM15.5 12a3.5 3.5 0 1 1-7 0 3.5 3.5 0 1 1 7 0Z",
        "download" to "M12 3v12m-5-5 5 5 5-5M4 15v4q0 2 2 2h12q2 0 2-2v-4",
        "check" to "m5 12 5 5L20 6", "chat" to "M4 4h16q2 0 2 2v10q0 2-2 2H9l-6 4V6q0-2 1-2Z",
        "trash" to "M4 7h16M9 7V5q0-1 1-1h4q1 0 1 1v2m-9 0 1 13q0 1 1 1h8q1 0 1-1l1-13M10 11v6m4-6v6"
    )

    fun path(name: String): Path2D? = data[name]?.let { cache.getOrPut(name) { parse(it) } }

    private fun parse(d: String): Path2D {
        val tokens = Regex("[MmLlHhVvCcSsQqTtAaZz]|-?(?:\\d*\\.\\d+|\\d+\\.?)(?:[eE][-+]?\\d+)?").findAll(d).map { it.value }.toList()
        val path = Path2D.Double()
        var i = 0
        var cmd = ' '
        var cx = 0.0; var cy = 0.0; var sx = 0.0; var sy = 0.0
        var lastCtrlX = 0.0; var lastCtrlY = 0.0; var lastCmd = ' '
        fun number(): Double = tokens[i++].toDouble()
        fun isNumber() = i < tokens.size && tokens[i].length > 1 || (i < tokens.size && tokens[i][0].isDigit())
        while (i < tokens.size) {
            val token = tokens[i]
            if (token.length == 1 && token[0].isLetter()) { cmd = token[0]; i++ }
            if (cmd == 'Z' || cmd == 'z') {
                path.closePath(); cx = sx; cy = sy; lastCmd = cmd; cmd = ' '; continue
            }
            if (cmd == ' ') { if (i < tokens.size && tokens[i].length == 1) { cmd = tokens[i][0]; i++ } else { i++; continue } }
            when (cmd) {
                'M' -> { cx = number(); cy = number(); path.moveTo(cx, cy); sx = cx; sy = cy; cmd = 'L' }
                'm' -> { cx += number(); cy += number(); path.moveTo(cx, cy); sx = cx; sy = cy; cmd = 'l' }
                'L' -> { cx = number(); cy = number(); path.lineTo(cx, cy) }
                'l' -> { cx += number(); cy += number(); path.lineTo(cx, cy) }
                'H' -> { cx = number(); path.lineTo(cx, cy) }
                'h' -> { cx += number(); path.lineTo(cx, cy) }
                'V' -> { cy = number(); path.lineTo(cx, cy) }
                'v' -> { cy += number(); path.lineTo(cx, cy) }
                'C' -> {
                    val x1 = number(); val y1 = number(); val x2 = number(); val y2 = number(); val x = number(); val y = number()
                    path.curveTo(x1, y1, x2, y2, x, y); lastCtrlX = x2; lastCtrlY = y2; cx = x; cy = y
                }
                'c' -> {
                    val x1 = cx + number(); val y1 = cy + number(); val x2 = cx + number(); val y2 = cy + number()
                    val x = cx + number(); val y = cy + number()
                    path.curveTo(x1, y1, x2, y2, x, y); lastCtrlX = x2; lastCtrlY = y2; cx = x; cy = y
                }
                'S' -> {
                    val x1 = if (lastCmd in "CcSs") 2 * cx - lastCtrlX else cx
                    val y1 = if (lastCmd in "CcSs") 2 * cy - lastCtrlY else cy
                    val x2 = number(); val y2 = number(); val x = number(); val y = number()
                    path.curveTo(x1, y1, x2, y2, x, y); lastCtrlX = x2; lastCtrlY = y2; cx = x; cy = y
                }
                's' -> {
                    val x1 = if (lastCmd in "CcSs") 2 * cx - lastCtrlX else cx
                    val y1 = if (lastCmd in "CcSs") 2 * cy - lastCtrlY else cy
                    val x2 = cx + number(); val y2 = cy + number(); val x = cx + number(); val y = cy + number()
                    path.curveTo(x1, y1, x2, y2, x, y); lastCtrlX = x2; lastCtrlY = y2; cx = x; cy = y
                }
                'Q' -> {
                    val x1 = number(); val y1 = number(); val x = number(); val y = number()
                    path.quadTo(x1, y1, x, y); lastCtrlX = x1; lastCtrlY = y1; cx = x; cy = y
                }
                'q' -> {
                    val x1 = cx + number(); val y1 = cy + number(); val x = cx + number(); val y = cy + number()
                    path.quadTo(x1, y1, x, y); lastCtrlX = x1; lastCtrlY = y1; cx = x; cy = y
                }
                'T' -> {
                    val x1 = if (lastCmd in "QqTt") 2 * cx - lastCtrlX else cx
                    val y1 = if (lastCmd in "QqTt") 2 * cy - lastCtrlY else cy
                    val x = number(); val y = number()
                    path.quadTo(x1, y1, x, y); lastCtrlX = x1; lastCtrlY = y1; cx = x; cy = y
                }
                't' -> {
                    val x1 = if (lastCmd in "QqTt") 2 * cx - lastCtrlX else cx
                    val y1 = if (lastCmd in "QqTt") 2 * cy - lastCtrlY else cy
                    val x = cx + number(); val y = cy + number()
                    path.quadTo(x1, y1, x, y); lastCtrlX = x1; lastCtrlY = y1; cx = x; cy = y
                }
                'A', 'a' -> {
                    val rx = number(); val ry = number(); val rot = number(); val large = number() != 0.0
                    val sweep = number() != 0.0
                    val x = if (cmd == 'A') number() else cx + number()
                    val y = if (cmd == 'A') number() else cy + number()
                    arcTo(path, cx, cy, rx, ry, rot, large, sweep, x, y); cx = x; cy = y
                }
                else -> { i++ }
            }
            lastCmd = cmd
        }
        return path
    }

    private fun arcTo(path: Path2D, x1: Double, y1: Double, rx0: Double, ry0: Double, rotation: Double, large: Boolean, sweep: Boolean, x2: Double, y2: Double) {
        var rx = kotlin.math.abs(rx0); var ry = kotlin.math.abs(ry0)
        if (rx == 0.0 || ry == 0.0 || (x1 == x2 && y1 == y2)) { path.lineTo(x2, y2); return }
        val phi = Math.toRadians(rotation % 360.0)
        val cos = kotlin.math.cos(phi); val sin = kotlin.math.sin(phi)
        val dx = (x1 - x2) / 2.0; val dy = (y1 - y2) / 2.0
        val x1p = cos * dx + sin * dy; val y1p = -sin * dx + cos * dy
        val lambda = (x1p * x1p) / (rx * rx) + (y1p * y1p) / (ry * ry)
        if (lambda > 1.0) { val s = kotlin.math.sqrt(lambda); rx *= s; ry *= s }
        val numerator = rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p
        val denominator = rx * rx * y1p * y1p + ry * ry * x1p * x1p
        val coef = (if (large == sweep) -1.0 else 1.0) * kotlin.math.sqrt(max(0.0, numerator / denominator))
        val cxp = coef * rx * y1p / ry; val cyp = -coef * ry * x1p / rx
        val cx = cos * cxp - sin * cyp + (x1 + x2) / 2.0
        val cy = sin * cxp + cos * cyp + (y1 + y2) / 2.0
        fun vectorAngle(ux: Double, uy: Double, vx: Double, vy: Double): Double {
            val dot = ux * vx + uy * vy
            val len = kotlin.math.sqrt((ux * ux + uy * uy) * (vx * vx + vy * vy))
            val a = kotlin.math.acos((dot / len).coerceIn(-1.0, 1.0))
            return if (ux * vy - uy * vx < 0) -a else a
        }
        val ux = (x1p - cxp) / rx; val uy = (y1p - cyp) / ry
        val vx = (-x1p - cxp) / rx; val vy = (-y1p - cyp) / ry
        val theta1 = vectorAngle(1.0, 0.0, ux, uy)
        var delta = vectorAngle(ux, uy, vx, vy)
        if (!sweep && delta > 0) delta -= Math.PI * 2
        if (sweep && delta < 0) delta += Math.PI * 2
        val steps = max(8, ceil(kotlin.math.abs(delta) / (Math.PI / 12)).toInt())
        for (step in 1..steps) {
            val theta = theta1 + delta * step / steps
            val px = cx + rx * kotlin.math.cos(theta) * cos - ry * kotlin.math.sin(theta) * sin
            val py = cy + rx * kotlin.math.cos(theta) * sin + ry * kotlin.math.sin(theta) * cos
            path.lineTo(px, py)
        }
    }
}

internal object StudioIcons {
    fun paint(g: Graphics2D, name: String, size: Int, color: Color) {
        val copy = g.create() as Graphics2D
        copy.color = color
        copy.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        copy.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        copy.scale(size / 24.0, size / 24.0)
        if (name == "stop") {
            copy.fill(java.awt.geom.RoundRectangle2D.Float(6f, 6f, 12f, 12f, 4f, 4f))
            copy.dispose(); return
        }
        val path = SvgPaths.path(name) ?: run { copy.dispose(); return }
        if (name == "stars" || name == "paw") {
            copy.fill(path)
        } else {
            copy.stroke = BasicStroke(if (name == "more") 3.2f else 1.95f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            copy.draw(path)
        }
        copy.dispose()
    }
    fun icon(name: String, size: Int, color: Color) = object : Icon {
        override fun getIconWidth() = size
        override fun getIconHeight() = size
        override fun paintIcon(c: Component, g: Graphics, x: Int, y: Int) {
            val copy = g.create() as Graphics2D
            copy.translate(x, y)
            copy.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            paint(copy, name, size, color)
            copy.dispose()
        }
    }
}

internal interface WidthAware {
    fun heightFor(width: Int): Int
}

internal fun roundRectPath(x: Float, y: Float, w: Float, h: Float, tl: Float, tr: Float, br: Float, bl: Float): Path2D {
    val p = Path2D.Float()
    p.moveTo(x + tl, y)
    p.lineTo(x + w - tr, y); p.quadTo(x + w, y, x + w, y + tr)
    p.lineTo(x + w, y + h - br); p.quadTo(x + w, y + h, x + w - br, y + h)
    p.lineTo(x + bl, y + h); p.quadTo(x, y + h, x, y + h - bl)
    p.lineTo(x, y + tl); p.quadTo(x, y, x + tl, y)
    p.closePath()
    return p
}

internal data class StudioWrappedLine(val text: String, val width: Int, val last: Boolean)

internal fun wrapStudioText(text: String, fm: FontMetrics, maxWidth: Int): List<StudioWrappedLine> {
    val result = mutableListOf<StudioWrappedLine>()
    val limit = max(1, maxWidth)
    val noLineStart = "、。，．！？；：）】》」』”’…—"
    val paragraphs = text.split('\n')
    for ((_, paragraph) in paragraphs.withIndex()) {
        if (paragraph.isEmpty()) { result += StudioWrappedLine("", 0, true); continue }
        var start = 0
        val lines = mutableListOf<Pair<String, Int>>()
        while (start < paragraph.length) {
            var end = start
            var width = 0
            while (end < paragraph.length) {
                val cp = paragraph.codePointAt(end)
                val count = Character.charCount(cp)
                val w = fm.charWidth(cp)
                if (width + w > limit && end > start) break
                width += w
                end += count
            }
            if (end == start) {
                val cp = paragraph.codePointAt(start)
                width += fm.charWidth(cp); end += Character.charCount(cp)
            }
            // Do not leave closing punctuation at the start of the next line.
            while (end < paragraph.length) {
                val cp = paragraph.codePointAt(end)
                if (noLineStart.indexOf(cp.toChar()) < 0) break
                width += fm.charWidth(cp)
                end += Character.charCount(cp)
            }
            lines += paragraph.substring(start, end) to width
            start = end
        }
        lines.forEachIndexed { index, (line, width) ->
            result += StudioWrappedLine(line, width, index == lines.lastIndex)
        }
    }
    return result
}

internal class StudioTextBlock(
    var value: String = "",
    var textFont: Font = StudioFonts.sans(14f),
    var color: Color = studioColors().text,
    var lineHeight: Float = 27f,
    var justify: Boolean = false,
    var padding: Insets = Insets(0, 0, 0, 0),
    var alignment: Int = SwingConstants.LEFT
) : JComponent(), WidthAware {
    init { isOpaque = false }
    fun update(next: String) { if (next != value) { value = next; revalidate(); repaint() } }
    private fun linesFor(width: Int): List<StudioWrappedLine> {
        val fm = getFontMetrics(textFont)
        val contentWidth = (width - padding.left - padding.right).coerceAtLeast(1)
        return wrapStudioText(value, fm, contentWidth)
    }
    override fun heightFor(width: Int): Int {
        val lines = linesFor(width)
        return ceil(lines.size * lineHeight).toInt() + padding.top + padding.bottom
    }
    override fun getPreferredSize(): Dimension {
        val width = parent?.width?.takeIf { it > 0 } ?: 320
        return Dimension(width, heightFor(width))
    }
    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, desktopTextAA)
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        val fm = g2.getFontMetrics(textFont)
        val lines = linesFor(width)
        val contentWidth = (width - padding.left - padding.right).coerceAtLeast(1)
        g2.color = color
        g2.font = textFont
        for ((index, line) in lines.withIndex()) {
            val top = padding.top + index * lineHeight
            val baseline = (top + (lineHeight - fm.height) / 2f + fm.ascent).toFloat()
            val x = when (alignment) {
                SwingConstants.CENTER -> padding.left + (contentWidth - line.width) / 2
                SwingConstants.RIGHT -> padding.left + contentWidth - line.width
                else -> padding.left
            }
            if (justify && !line.last && line.text.length > 1) {
                val extra = (contentWidth - line.width).coerceAtLeast(0)
                val gap = extra.toFloat() / (line.text.length - 1)
                var cursor = x.toFloat()
                var i = 0
                while (i < line.text.length) {
                    val cp = line.text.codePointAt(i)
                    val count = Character.charCount(cp)
                    g2.drawString(String(Character.toChars(cp)), cursor, baseline)
                    cursor += fm.charWidth(cp) + gap
                    i += count
                }
            } else {
                g2.drawString(line.text, x.toFloat(), baseline)
            }
        }
        g2.dispose()
    }
}

/** Right aligned soft bubble used for the user's question in the assistant thread. */
internal class StudioBubble(
    var value: String = "",
    private val colors: StudioPalette = studioColors()
) : JComponent(), WidthAware {
    private val font = StudioFonts.sans(14f)
    private val lineHeight = 14f * 1.85f
    private val padH = 16
    private val padV = 12
    private var bubbleWidth = 0
    private var bubbleHeight = 0
    init { isOpaque = false }
    fun update(next: String) { if (next != value) { value = next; revalidate(); repaint() } }
    private fun layoutFor(width: Int) {
        val fm = getFontMetrics(font)
        val maxBubble = (width * 0.89f).toInt().coerceAtLeast(60)
        val lines = wrapStudioText(value, fm, (maxBubble - padH * 2).coerceAtLeast(1))
        val natural = lines.maxOfOrNull { it.width } ?: 0
        bubbleWidth = (natural + padH * 2).coerceIn(min(maxBubble, 40), maxBubble)
        bubbleHeight = ceil(lines.size * lineHeight).toInt() + padV * 2
    }
    override fun heightFor(width: Int): Int { layoutFor(width); return bubbleHeight }
    override fun getPreferredSize(): Dimension {
        val width = parent?.width?.takeIf { it > 0 } ?: 320
        layoutFor(width)
        return Dimension(width, bubbleHeight)
    }
    override fun paintComponent(g: Graphics) {
        layoutFor(width)
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, desktopTextAA)
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        val x = (width - bubbleWidth).toFloat()
        g2.color = colors.soft
        g2.fill(roundRectPath(x, 0f, bubbleWidth.toFloat(), bubbleHeight.toFloat(), 15f, 15f, 3f, 15f))
        val fm = g2.getFontMetrics(font)
        val lines = wrapStudioText(value, fm, (bubbleWidth - padH * 2).coerceAtLeast(1))
        g2.color = colors.text
        g2.font = font
        for ((index, line) in lines.withIndex()) {
            val top = padV + index * lineHeight
            val baseline = (top + (lineHeight - fm.height) / 2f + fm.ascent).toFloat()
            g2.drawString(line.text, x + padH, baseline)
        }
        g2.dispose()
    }
}

internal open class StudioStack(
    var gap: Int = 0,
    var padding: Insets = Insets(0, 0, 0, 0)
) : JPanel(), Scrollable, WidthAware {
    init { isOpaque = false; layout = null }
    override fun getPreferredSize(): Dimension {
        val width = parent?.width?.takeIf { it > 0 } ?: 320
        return Dimension(width, heightFor(width))
    }
    override fun heightFor(width: Int): Int {
        val contentWidth = (width - padding.left - padding.right).coerceAtLeast(1)
        var total = padding.top + padding.bottom
        var count = 0
        for (child in components) {
            if (!child.isVisible) continue
            if (count > 0) total += gap
            total += if (child is WidthAware) child.heightFor(contentWidth) else child.preferredSize.height
            count++
        }
        return total
    }
    override fun doLayout() {
        val contentWidth = (width - padding.left - padding.right).coerceAtLeast(1)
        var y = padding.top
        var count = 0
        for (child in components) {
            if (!child.isVisible) continue
            if (count > 0) y += gap
            val h = if (child is WidthAware) child.heightFor(contentWidth) else child.preferredSize.height
            child.setBounds(padding.left, y, contentWidth, h)
            y += h
            count++
        }
    }
    override fun getPreferredScrollableViewportSize() = preferredSize
    override fun getScrollableTracksViewportWidth() = true
    override fun getScrollableTracksViewportHeight() = (parent as? JViewport)?.height?.let { it >= preferredSize.height } ?: false
    override fun getScrollableUnitIncrement(visibleRect: Rectangle, orientation: Int, direction: Int) = 24
    override fun getScrollableBlockIncrement(visibleRect: Rectangle, orientation: Int, direction: Int) = (visibleRect.height - 24).coerceAtLeast(24)
}

internal class StudioSpacer(private val height: Int) : JComponent() {
    init { isOpaque = false }
    override fun getPreferredSize() = Dimension(0, height)
    override fun getMaximumSize() = Dimension(Int.MAX_VALUE, height)
}

internal class StudioHLine(private val color: Color = studioColors().line, private val insetLeft: Int = 0, private val insetRight: Int = 0) : JComponent() {
    init { isOpaque = false }
    override fun getPreferredSize() = Dimension(0, 1)
    override fun paintComponent(g: Graphics) {
        g.color = color
        g.fillRect(insetLeft, 0, (width - insetLeft - insetRight).coerceAtLeast(0), 1)
    }
}

internal class StudioWrapPanel(
    var hgap: Int = 8,
    var vgap: Int = 8
) : JPanel(), WidthAware {
    init { isOpaque = false; layout = null }
    override fun getPreferredSize(): Dimension {
        val width = parent?.run { width - insets.left - insets.right }?.takeIf { it > 0 } ?: 320
        return Dimension(width, heightFor(width))
    }
    private fun rows(width: Int): List<List<JComponent>> {
        val visible = components.filterIsInstance<JComponent>().filter { it.isVisible }
        val result = mutableListOf<MutableList<JComponent>>()
        var current = mutableListOf<JComponent>()
        var used = 0
        for (child in visible) {
            val w = child.preferredSize.width
            if (current.isNotEmpty() && used + hgap + w > width) {
                result += current; current = mutableListOf(); used = 0
            }
            if (current.isNotEmpty()) used += hgap
            current += child; used += w
        }
        if (current.isNotEmpty()) result += current
        return result
    }
    override fun heightFor(width: Int): Int {
        val rows = rows(width)
        if (rows.isEmpty()) return 0
        return rows.sumOf { row -> row.maxOf { it.preferredSize.height } } + vgap * (rows.size - 1)
    }
    override fun doLayout() {
        val rows = rows(width)
        var y = 0
        for (row in rows) {
            var x = 0
            val h = row.maxOf { it.preferredSize.height }
            for (child in row) {
                val size = child.preferredSize
                child.setBounds(x, y, size.width, h)
                x += size.width + hgap
            }
            y += h + vgap
        }
    }
}

// Leave one logical pixel beyond the stroke for fractional Windows display scaling.
internal fun Graphics2D.drawStudioBorder(w: Int, h: Int, arc: Int) {
    val inset = 1f + ((stroke as? BasicStroke)?.lineWidth ?: 1f) / 2
    val copy = create() as Graphics2D
    copy.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
    copy.draw(java.awt.geom.RoundRectangle2D.Float(inset, inset, w - 2 * inset, h - 2 * inset,
        arc.toFloat(), arc.toFloat()))
    copy.dispose()
}

// Keep the whole contrasting ring on the button fill, including the rounded corners.
internal fun Graphics2D.drawPrimaryHoverBorder(w: Int, h: Int, arc: Int) {
    val inset = 3f
    if (w <= 2 * inset || h <= 2 * inset) return
    val innerArc = (arc - 2 * inset).coerceAtLeast(0f)
    val copy = create() as Graphics2D
    copy.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
    copy.stroke = BasicStroke(1.5f)
    copy.draw(RoundRectangle2D.Float(inset, inset, w - 2 * inset, h - 2 * inset, innerArc, innerArc))
    copy.dispose()
}

internal enum class StudioButtonKind { QUIET, ICON, OUTLINE, PRIMARY, TINT, ACT, SHORTCUT, PLAN }

internal class StudioButton(
    text: String = "",
    var iconName: String? = null,
    var kind: StudioButtonKind = StudioButtonKind.QUIET,
    height: Int = 36,
    var radius: Int = 7,
    var paddingH: Int = 10,
    var gap: Int = 7,
    var fontSizePx: Float = 14f,
    var iconSize: Int = 18,
    var bold: Boolean = false,
    var fixedWidth: Int? = null,
    var drawText: Boolean = text.isNotEmpty(),
    var accentHover: Boolean = false,
    var textColor: Color? = null,
    var baseForeground: Color? = null,
    var hoverForeground: Color? = null,
    var iconRight: Boolean = false,
    var alignLeft: Boolean = false,
    var ellipsize: Boolean = false,
    var shadow: Boolean = false,
    action: () -> Unit = {}
) : JButton(text) {
    private val h = height
    var paintInset = 0
    var badgeCount = 0
        set(value) { field = value; repaint() }
    init {
        putClientProperty("html.disable", true)
        isContentAreaFilled = false
        isBorderPainted = false
        isFocusPainted = false
        isOpaque = false
        isRolloverEnabled = true
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        font = StudioFonts.sans(fontSizePx, bold)
        border = BorderFactory.createEmptyBorder()
        if (this.text.isNotEmpty()) {
            toolTipText = this.text
            runCatching { accessibleContext?.accessibleName = this.text }
        }
        addActionListener { action() }
    }
    fun configure(action: () -> Unit) { addActionListener { action() } }
    override fun getPreferredSize(): Dimension {
        val fm = getFontMetrics(font)
        val textWidth = if (drawText && text.isNotEmpty()) fm.stringWidth(text) else 0
        val iconWidth = if (iconName != null) iconSize else 0
        val combined = textWidth + iconWidth + if (textWidth > 0 && iconWidth > 0) gap else 0
        val width = fixedWidth ?: (combined + paddingH * 2).coerceAtLeast(h)
        return Dimension(width, h)
    }
    override fun getMinimumSize(): Dimension = preferredSize
    override fun getMaximumSize(): Dimension = preferredSize
    override fun paintComponent(g: Graphics) {
        val colors = studioColorsResolved()
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, desktopTextAA)
        val enabled = isEnabled
        val hover = enabled && (model.isRollover || model.isPressed || model.isSelected)
        val pressed = enabled && model.isPressed
        // Keep the rounded edges inside Swing's device-pixel clip at fractional DPI.
        val height = this.height - 2 * paintInset
        val width = this.width - 2 * paintInset
        g2.translate(paintInset, paintInset)
        if (pressed) g2.translate(0, 1)
        if (!enabled) g2.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.38f)
        var fill: Color = Color(0, true)
        var border: Color = Color(0, true)
        var fg: Color = baseForeground ?: when (kind) {
            StudioButtonKind.PRIMARY -> colors.onAccent
            StudioButtonKind.TINT, StudioButtonKind.ACT -> colors.accent
            StudioButtonKind.OUTLINE, StudioButtonKind.SHORTCUT -> colors.text
            else -> colors.dim
        }
        when (kind) {
            StudioButtonKind.ICON, StudioButtonKind.QUIET -> {
                if (hover) { fill = colors.hover; fg = hoverForeground ?: colors.ink }
            }
            StudioButtonKind.OUTLINE -> {
                fill = if (hover) colors.note else colors.field
                border = if (hover) colors.light else colors.edge
                if (hover && accentHover) { border = colors.accent; fg = colors.accent }
            }
            StudioButtonKind.PLAN -> {
                fill = Color.WHITE
                fg = Color(0x6658E8)
                border = fg
            }
            StudioButtonKind.SHORTCUT -> {
                fill = colors.field
                border = if (hover) colors.accent else colors.edge
                fg = if (hover) colors.accent else colors.text
            }
            StudioButtonKind.PRIMARY -> {
                fill = colors.hot
                if (hover) border = colors.onAccent
                fg = colors.onAccent
            }
            StudioButtonKind.TINT -> {
                fill = colors.soft
                if (hover) border = colors.accent
                fg = colors.accent
            }
            StudioButtonKind.ACT -> {
                fill = if (hover) colors.soft else colors.field
                border = colors.hot.alpha(0.3f)
                fg = colors.accent
            }
        }
        textColor?.let { fg = it }
        if (!enabled) fg = fg.alpha(0.38f)
        val r = radius.coerceAtMost(min(width, height) / 2)
        if (shadow && enabled) {
            g2.color = colors.accent.alpha(0.16f)
            val offset = if (paintInset > 0) 1 else 4
            g2.fillRoundRect(0, offset, width, height, r * 2, r * 2)
            g2.color = colors.accent.alpha(0.10f)
            g2.fillRoundRect(0, min(2, offset), width, height, r * 2, r * 2)
        }
        if (fill.alpha > 0) {
            g2.color = fill
            g2.fillRoundRect(0, 0, width, height, r * 2, r * 2)
        }
        if (border.alpha > 0) {
            g2.color = border
            g2.stroke = BasicStroke(if (kind == StudioButtonKind.PLAN) 1.5f else 1f)
            if (kind == StudioButtonKind.PRIMARY) g2.drawPrimaryHoverBorder(width, height, r * 2)
            else g2.drawStudioBorder(width, height, r * 2)
        }
        val fm = g2.getFontMetrics(font)
        val shownText = if (ellipsize) ellipsizeStudio(text, fm, (width - paddingH * 2 - (if (iconName != null) iconSize + gap else 0) + 6).coerceAtLeast(0)) else text
        val textWidth = if (drawText && shownText.isNotEmpty()) fm.stringWidth(shownText) else 0
        val iconWidth = if (iconName != null) iconSize else 0
        val total = textWidth + iconWidth + if (textWidth > 0 && iconWidth > 0) gap else 0
        var x = if (alignLeft) paddingH.toFloat() else ((width - total) / 2f)
        val iconY = (height - iconSize) / 2
        if (iconName != null && !iconRight) {
            val copy = g2.create() as Graphics2D
            copy.translate(x.toInt(), iconY)
            StudioIcons.paint(copy, iconName!!, iconSize, fg)
            copy.dispose()
            x += iconSize + if (textWidth > 0) gap else 0
        }
        if (drawText && shownText.isNotEmpty()) {
            g2.color = fg
            g2.font = font
            val baseline = (height - fm.height) / 2f + fm.ascent
            g2.drawString(shownText, x, baseline)
            if (iconName != null && iconRight) x += textWidth + gap
        }
        if (iconName != null && iconRight) {
            val copy = g2.create() as Graphics2D
            copy.translate(x.toInt(), iconY)
            StudioIcons.paint(copy, iconName!!, iconSize, fg)
            copy.dispose()
        }
        if (badgeCount > 0) {
            val badge = badgeCount.toString()
            g2.font = StudioFonts.sans(10f, bold = true)
            val metrics = g2.fontMetrics
            val span = maxOf(15, metrics.stringWidth(badge) + 6)
            g2.color = colors.accent
            g2.fillRoundRect(width - span, 0, span, 15, 15, 15)
            g2.color = colors.onAccent
            g2.drawString(badge, width - (span + metrics.stringWidth(badge)) / 2, (15 - metrics.height) / 2 + metrics.ascent)
        }
        g2.dispose()
    }
}

internal fun studioIconButton(name: String, tip: String, size: Int = 32, iconSize: Int = 18, action: () -> Unit) =
    StudioButton("", iconName = name, kind = StudioButtonKind.ICON, height = size, fixedWidth = size, paddingH = 0,
        iconSize = iconSize, drawText = false, action = action).apply {
        toolTipText = tip
        runCatching { accessibleContext?.accessibleName = tip }
    }

internal fun studioQuietButton(text: String, iconName: String? = null, height: Int = 34, iconSize: Int = 18, fontSizePx: Float = 14f, action: () -> Unit) =
    StudioButton(text, iconName = iconName, kind = StudioButtonKind.QUIET, height = height, paddingH = 10, gap = 7,
        iconSize = iconSize, fontSizePx = fontSizePx, action = action)

internal class StudioCheckRow(
    var labelText: String = "",
    initialChecked: Boolean = false,
    var trailing: String = "",
    var bottomLine: Boolean = false,
    height: Int = if (bottomLine) 46 else 40,
    var onToggle: (Boolean) -> Unit = {}
) : JToggleButton(labelText, initialChecked) {
    private val h = height
    private var lastChecked = initialChecked
    init {
        putClientProperty("html.disable", true)
        isContentAreaFilled = false
        isBorderPainted = false
        isFocusPainted = false
        isOpaque = false
        isRolloverEnabled = true
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        font = StudioFonts.sans(14f)
        border = BorderFactory.createEmptyBorder()
        model.addChangeListener { if (isSelected != lastChecked) { lastChecked = isSelected; onToggle(isSelected); repaint() } }
    }
    fun setChecked(value: Boolean) { lastChecked = value; if (isSelected != value) isSelected = value; repaint() }
    override fun getPreferredSize(): Dimension {
        val fm = getFontMetrics(font)
        val trailingWidth = if (trailing.isNotEmpty()) fm.stringWidth(trailing) + 12 else 0
        return Dimension(fm.stringWidth(labelText) + 26 + trailingWidth, h)
    }
    override fun paintComponent(g: Graphics) {
        val colors = studioColorsResolved()
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, desktopTextAA)
        val boxY = (height - 16) / 2
        val boxX = 0
        if (isSelected) {
            g2.color = colors.hot
            g2.fillRoundRect(boxX, boxY, 16, 16, 6, 6)
            val check = SvgPaths.path("check")
            if (check != null) {
                val copy = g2.create() as Graphics2D
                copy.color = colors.onAccent
                copy.translate(boxX + 2.5, boxY + 2.5)
                copy.scale(11 / 24.0, 11 / 24.0)
                copy.stroke = BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                copy.draw(check)
                copy.dispose()
            }
        } else {
            g2.color = colors.field
            g2.fillRoundRect(boxX, boxY, 16, 16, 6, 6)
            g2.color = colors.edge
            g2.stroke = BasicStroke(1f)
            g2.drawRoundRect(boxX, boxY, 15, 15, 6, 6)
        }
        g2.font = font
        g2.color = colors.ink
        val fm = g2.fontMetrics
        val baseline = (height - fm.height) / 2f + fm.ascent
        g2.drawString(labelText, 26f, baseline)
        if (trailing.isNotEmpty()) {
            g2.font = StudioFonts.sans(13f)
            g2.color = colors.dim
            val tw = g2.fontMetrics.stringWidth(trailing)
            g2.drawString(trailing, (width - tw - 2).toFloat(), (height - g2.fontMetrics.height) / 2f + g2.fontMetrics.ascent)
        }
        if (bottomLine) {
            g2.color = colors.line
            g2.fillRect(0, height - 1, width, 1)
        }
        g2.dispose()
    }
}

internal class StudioTabs(
    private val items: List<String>,
    var activeIndex: Int = 0,
    private var badges: Map<Int, String> = emptyMap(),
    private val heightPx: Int = 51,
    private val onSelect: (Int) -> Unit = {},
    private val showBottomLine: Boolean = true
) : JComponent() {
    private var hoverIndex = -1
    init {
        isOpaque = false
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        val mouse = object : MouseAdapter() {
            override fun mouseMoved(e: MouseEvent) { hoverIndex = indexAt(e.x); repaint() }
            override fun mouseExited(e: MouseEvent) { hoverIndex = -1; repaint() }
            override fun mouseClicked(e: MouseEvent) { val i = indexAt(e.x); if (i in items.indices) onSelect(i) }
        }
        addMouseListener(mouse); addMouseMotionListener(mouse)
        isFocusable = true
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, 0), "next")
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, 0), "prev")
        actionMap.put("next", object : AbstractAction() { override fun actionPerformed(e: ActionEvent) { onSelect((activeIndex + 1) % items.size) } })
        actionMap.put("prev", object : AbstractAction() { override fun actionPerformed(e: ActionEvent) { onSelect((activeIndex - 1 + items.size) % items.size) } })
    }
    fun setActive(index: Int) { activeIndex = index; repaint() }
    fun setBadges(values: Map<Int, String>) { badges = values; repaint() }
    private fun indexAt(x: Int): Int {
        if (items.isEmpty()) return -1
        return (x.toFloat() / width.coerceAtLeast(1) * items.size).toInt().coerceIn(0, items.lastIndex)
    }
    override fun getPreferredSize() = Dimension(260, heightPx)
    override fun paintComponent(g: Graphics) {
        val colors = studioColorsResolved()
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, desktopTextAA)
        if (showBottomLine) {
            g2.color = colors.line
            g2.fillRect(0, heightPx - 1, width, 1)
        }
        if (items.isEmpty()) { g2.dispose(); return }
        val cell = width.toFloat() / items.size
        for (i in items.indices) {
            val active = i == activeIndex
            val hover = i == hoverIndex
            val font = StudioFonts.sans(16f, bold = active)
            g2.font = font
            val fm = g2.fontMetrics
            val label = items[i]
            val textW = fm.stringWidth(label)
            val badge = badges[i]
            val badgeFont = StudioFonts.sans(10f)
            val badgeW = if (badge != null) max(17, g2.getFontMetrics(badgeFont).stringWidth(badge) + 8) else 0
            val gap = if (badge != null) 6 else 0
            val total = textW + gap + badgeW
            val start = i * cell + (cell - total) / 2f
            val baseline = (heightPx - fm.height) / 2f + fm.ascent - 1f
            g2.color = when { active -> colors.accent; hover -> colors.ink; else -> colors.light }
            g2.drawString(label, start, baseline)
            if (badge != null) {
                val bx = start + textW + gap
                val by = (heightPx - 17) / 2f
                g2.color = colors.soft
                g2.fillRoundRect(bx.toInt(), by.toInt(), badgeW.toInt(), 17, 10, 10)
                g2.font = badgeFont
                g2.color = colors.accent
                val bfm = g2.fontMetrics
                g2.drawString(badge, bx + (badgeW - bfm.stringWidth(badge)) / 2f, by + (17 - bfm.height) / 2f + bfm.ascent)
            }
            if (active) {
                g2.color = colors.hot
                g2.fillRoundRect((i * cell + cell / 2f - 16.5f).roundToInt(), heightPx - 2, 33, 2, 2, 2)
            }
        }
        g2.dispose()
    }
}

internal open class StudioCard(
    var radius: Int = 12,
    var fill: Color = studioColors().field,
    var borderColor: Color = studioColors().line,
    var borderWidth: Int = 1,
    var shadow: Boolean = false
) : JPanel() {
    init { isOpaque = false; layout = BorderLayout() }
    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        if (shadow) {
            g2.color = Color.BLACK.alpha(0.06f)
            g2.fillRoundRect(0, 3, width, height, radius * 2, radius * 2)
            g2.color = Color.BLACK.alpha(0.04f)
            g2.fillRoundRect(0, 1, width, height, radius * 2, radius * 2)
        }
        g2.color = fill
        g2.fillRoundRect(0, 0, width, height, radius * 2, radius * 2)
        if (borderWidth > 0) {
            g2.color = borderColor
            g2.stroke = BasicStroke(borderWidth.toFloat())
            g2.drawStudioBorder(width, height, radius * 2)
        }
        g2.dispose()
    }
}

internal class StudioTextArea(placeholder: String = "", rows: Int = 2, font: Font = StudioFonts.sans(14f),
                              private val paletteOverride: StudioPalette? = null) : JTextArea(rows, 0) {
    var placeholderText: String = placeholder
    private fun colors() = paletteOverride ?: studioColorsResolved()
    init {
        putClientProperty("html.disable", true)
        this.font = font
        isOpaque = false
        lineWrap = true
        wrapStyleWord = true
        border = BorderFactory.createEmptyBorder()
        caretColor = colors().accent
        foreground = colors().ink
        selectionColor = colors().soft
        selectedTextColor = colors().ink
    }
    fun syncColors() {
        val colors = colors()
        foreground = colors.ink
        caretColor = colors.accent
        selectedTextColor = colors.ink
    }
    override fun paintComponent(g: Graphics) {
        super.paintComponent(g)
        if (text.isEmpty() && placeholderText.isNotEmpty()) {
            val colors = colors()
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, desktopTextAA)
            g2.color = colors.light
            g2.font = font
            val fm = g2.fontMetrics
            g2.drawString(placeholderText, insets.left, insets.top + fm.ascent)
            g2.dispose()
        }
    }
}

/** Rounded text area wrapper used by the chapter details summary field. */
internal class StudioFieldBox(
    boxRadius: Int = 12,
    boxFill: Color = studioColors().note,
    boxBorder: Color = studioColors().line
) : StudioCard(boxRadius, boxFill, boxBorder, 1, false) {
    private var focused = false
    var onFocusChanged: () -> Unit = {}
    fun attach(field: JComponent) {
        field.addFocusListener(object : FocusAdapter() {
            override fun focusGained(e: FocusEvent) { focused = true; onFocusChanged() }
            override fun focusLost(e: FocusEvent) { focused = false; onFocusChanged() }
        })
    }
    override fun paintComponent(g: Graphics) {
        val colors = studioColorsResolved()
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        if (focused) {
            g2.color = colors.pale
            g2.fillRoundRect(-3, -3, width + 6, height + 6, (radius + 3) * 2, (radius + 3) * 2)
        }
        g2.color = fill
        g2.fillRoundRect(0, 0, width, height, radius * 2, radius * 2)
        g2.color = if (focused) colors.accent else borderColor
        g2.stroke = BasicStroke(1f)
        g2.drawStudioBorder(width, height, radius * 2)
        g2.dispose()
    }
}

internal class StudioTextPane(font: Font = StudioFonts.sans(14f), color: Color = studioColors().text, var lineHeight: Float = 1.9f) : JTextPane() {
    init {
        putClientProperty("html.disable", true)
        isOpaque = false
        border = BorderFactory.createEmptyBorder()
        this.font = font
        foreground = color
        caretColor = studioColors().accent
        selectionColor = studioColors().soft
        selectedTextColor = studioColors().ink
        applySpacing(lineHeight)
    }
    fun applySpacing(lineHeight: Float) {
        val paragraph = SimpleAttributeSet().apply {
            StyleConstants.setLineSpacing(this, lineHeight - 1f)
            StyleConstants.setAlignment(this, StyleConstants.ALIGN_LEFT)
        }
        styledDocument.setParagraphAttributes(0, document.length, paragraph, false)
    }
    override fun setText(value: String) {
        super.setText(value)
        applySpacing(lineHeight)
    }
    fun heightForWidth(width: Int): Int {
        val old = size
        setSize(width.coerceAtLeast(1), Short.MAX_VALUE.toInt())
        val h = preferredSize.height
        size = old
        return h
    }
}

internal object StudioScroll {
    private class StudioScrollBarUI : BasicScrollBarUI() {
        override fun configureScrollBarColors() {}
        override fun createDecreaseButton(orientation: Int) = zeroButton()
        override fun createIncreaseButton(orientation: Int) = zeroButton()
        private fun zeroButton() = JButton().apply { preferredSize = Dimension(0, 0); minimumSize = Dimension(0, 0); maximumSize = Dimension(0, 0); isVisible = false }
        override fun paintTrack(g: Graphics, c: JComponent, bounds: Rectangle) {}
        override fun paintThumb(g: Graphics, c: JComponent, bounds: Rectangle) {
            if (bounds.width <= 0 || bounds.height <= 0) return
            val colors = c.studioColorsResolved()
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            val hover = isThumbRollover
            g2.color = colors.dim.alpha(if (hover) 0.42f else 0.24f)
            g2.fillRoundRect(bounds.x + 1, bounds.y + 2, (bounds.width - 2).coerceAtLeast(2), (bounds.height - 4).coerceAtLeast(2), 8, 8)
            g2.dispose()
        }
        override fun getPreferredSize(c: JComponent) = Dimension(8, 8)
    }
    fun wrap(view: JComponent, background: Color = Color(0, true)): JScrollPane = JScrollPane(view).apply {
        border = BorderFactory.createEmptyBorder()
        isOpaque = false
        viewport.isOpaque = false
        viewport.background = background
        horizontalScrollBarPolicy = JScrollPane.HORIZONTAL_SCROLLBAR_NEVER
        verticalScrollBarPolicy = JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED
        verticalScrollBar.apply {
            ui = StudioScrollBarUI()
            isOpaque = false
            preferredSize = Dimension(8, 0)
            unitIncrement = 24
            setBorder(null)
        }
        viewport.addChangeListener { viewport.repaint() }
    }
}

internal sealed class StudioMenuEntry {
    data class Item(val text: String, val icon: String? = null, val selected: Boolean = false, val enabled: Boolean = true, val action: () -> Unit) : StudioMenuEntry()
    object Separator : StudioMenuEntry()
}

internal fun showStudioMenu(invoker: Component, entries: List<StudioMenuEntry>, alignRight: Boolean = false, below: Boolean = true) {
    val menu = studioMenu(invoker.studioColorsResolved(), entries)
    val size = menu.preferredSize
    val x = if (alignRight) invoker.width - size.width else 0
    menu.show(invoker, x, if (below) invoker.height + 4 else -size.height - 4)
}

internal fun studioMenu(colors: StudioPalette, entries: List<StudioMenuEntry>): JPopupMenu {
    // Swing walks MenuElement parents on mouse entry. A wrapping JPanel breaks that path.
    val menu = object : JPopupMenu() {
        init {
            isOpaque = false
            background = Color(0, true)
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            border = BorderFactory.createEmptyBorder(6, 6, 6, 6)
        }
        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = Color(0, 0, 0, 18)
            g2.fillRoundRect(2, 3, width - 4, height - 3, 24, 24)
            g2.color = colors.field
            g2.fillRoundRect(0, 0, width - 2, height - 4, 24, 24)
            g2.color = colors.line
            g2.stroke = BasicStroke(1f)
            g2.drawStudioBorder(width - 2, height - 4, 24)
            g2.dispose()
        }
    }
    var minWidth = 166
    for (entry in entries) {
        when (entry) {
            is StudioMenuEntry.Separator -> {
                menu.add(object : JPopupMenu.Separator() {
                    init { isOpaque = false; preferredSize = Dimension(0, 13); maximumSize = Dimension(Int.MAX_VALUE, 13) }
                    override fun paintComponent(g: Graphics) {
                        g.color = colors.line
                        g.fillRect(6, 6, width - 12, 1)
                    }
                })
            }
            is StudioMenuEntry.Item -> {
                val item = object : JMenuItem(entry.text) {
                    private var hover = false
                    init {
                        putClientProperty("html.disable", true)
                        isOpaque = false
                        isBorderPainted = false
                        isFocusPainted = false
                        border = BorderFactory.createEmptyBorder()
                        font = StudioFonts.sans(13.5f)
                        isEnabled = entry.enabled
                        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                        addActionListener { menu.isVisible = false; entry.action() }
                        addMouseListener(object : MouseAdapter() {
                            override fun mouseEntered(e: MouseEvent) { hover = true; repaint() }
                            override fun mouseExited(e: MouseEvent) { hover = false; repaint() }
                        })
                    }
                    override fun getPreferredSize(): Dimension {
                        val fm = getFontMetrics(font)
                        val w = max(140, fm.stringWidth(entry.text) + 16 + 10 + 22)
                        minWidth = max(minWidth, w)
                        return Dimension(minWidth, 34)
                    }
                    override fun getMaximumSize() = Dimension(Int.MAX_VALUE, 34)
                    override fun paintComponent(g: Graphics) {
                        val g2 = g.create() as Graphics2D
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, desktopTextAA)
                        val active = entry.selected || hover || model.isArmed
                        if (active) {
                            g2.color = if (entry.selected) colors.pale else colors.hover
                            g2.fillRoundRect(0, 0, width, height, 14, 14)
                        }
                        val fg = when { !entry.enabled -> colors.light; entry.selected -> colors.accent; else -> colors.ink }
                        if (entry.icon != null) {
                            val copy = g2.create() as Graphics2D
                            copy.translate(8.0, ((height - 16) / 2.0))
                            StudioIcons.paint(copy, entry.icon, 16, if (entry.selected) colors.accent else colors.dim)
                            copy.dispose()
                        }
                        g2.font = font
                        g2.color = fg
                        val fm = g2.fontMetrics
                        g2.drawString(entry.text, 34f, (height - fm.height) / 2f + fm.ascent)
                        g2.dispose()
                    }
                }
                menu.add(item)
            }
        }
    }
    return menu
}

internal class StudioOverlay(
    private val card: JComponent, private val backdrop: JComponent?, private val shade: Color,
    private val shadow: Boolean = false, close: () -> Unit
) : JPanel(GridBagLayout()) {
    init {
        isOpaque = false
        add(card)
        addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) { if (!card.bounds.contains(e.point)) close() }
        })
    }
    override fun paintComponent(g: Graphics) {
        backdrop?.printAll(g)
        g.drawSmooth {
            color = shade
            fillRect(0, 0, this@StudioOverlay.width, this@StudioOverlay.height)
            if (shadow) {
                color = Color(0, 0, 0, 5)
                for (i in 1..10) fillRoundRect(card.x - i, card.y - i + 4,
                    card.width + i * 2, card.height + i * 2, 48 + 2 * i, 48 + 2 * i)
            }
        }
    }
}

internal fun showStudioModal(
    parent: Component, title: String, build: (Dimension, () -> Unit) -> JComponent
) {
    val owner = parent as? Window ?: SwingUtilities.getWindowAncestor(parent)
    val dialog = JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL).apply {
        isUndecorated = true
        isResizable = false
        rootPane.windowDecorationStyle = JRootPane.NONE
        defaultCloseOperation = WindowConstants.DISPOSE_ON_CLOSE
    }
    val host = (owner as? javax.swing.RootPaneContainer)?.rootPane?.takeIf { it.isShowing }
    val area = host?.let { Rectangle(it.locationOnScreen, it.size) } ?: GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    val card = build(area.size, dialog::dispose)
    val transparent = dialog.graphicsConfiguration.device.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT)
    if (transparent) dialog.background = Color(0, true)
    dialog.contentPane = StudioOverlay(card, host.takeUnless { transparent }, Color.BLACK.alpha(0.29f), close = dialog::dispose)
    dialog.bounds = area
    dialog.rootPane.registerKeyboardAction({ dialog.dispose() }, KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW)
    try { dialog.isVisible = true } finally { dialog.dispose() }
}

internal fun showStudioSheet(
    parent: Component, title: String, preferredWidth: Int = 460, okLabel: String? = null,
    onOk: (() -> Unit)? = null, content: (close: () -> Unit) -> JComponent
) = showStudioModal(parent, title) { area, close ->
    val colors = parent.studioColorsResolved()
    val cardWidth = minOf(preferredWidth, area.width - 28).coerceAtLeast(240)
    val maxHeight = (area.height * 0.88).toInt().coerceAtLeast(220)
    val header = JPanel(BorderLayout()).apply {
        isOpaque = false
        border = BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, colors.line), BorderFactory.createEmptyBorder(19, 23, 19, 16))
        add(JLabel(title).apply {
            putClientProperty("html.disable", true)
            font = StudioFonts.sans(17f, bold = true)
            foreground = colors.ink
        }, BorderLayout.WEST)
        add(studioIconButton("x", "关闭", 32, 18) { close() }, BorderLayout.EAST)
    }
    val body = content(close)
    val article = JPanel(BorderLayout()).apply {
        isOpaque = false
        border = BorderFactory.createEmptyBorder(19, 24, 12, 24)
        add(body)
    }
    val footer = JPanel(FlowLayout(FlowLayout.RIGHT, 10, 0)).apply {
        isOpaque = false
        border = BorderFactory.createEmptyBorder(12, 23, 19, 23)
        add(StudioButton(if (okLabel == null) "关闭" else "取消", kind = StudioButtonKind.OUTLINE, height = 36, radius = 9,
            paddingH = 14, fontSizePx = 13f, bold = true) { close() })
        if (okLabel != null) add(StudioButton(okLabel, kind = StudioButtonKind.PRIMARY, height = 36, radius = 9,
            paddingH = 14, fontSizePx = 13f, bold = true) {
            try { onOk?.invoke(); close() } catch (failure: Exception) {
                javax.swing.JOptionPane.showMessageDialog(dialogOwner(body.rootPane), failure.message ?: "操作失败", title, javax.swing.JOptionPane.WARNING_MESSAGE)
            }
        })
    }
    val card = object : JPanel(BorderLayout()), StudioThemed {
        override val studioPalette = colors
        init { isOpaque = false; border = BorderFactory.createEmptyBorder(4, 4, 8, 4) }
        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = Color.BLACK.alpha(0.125f)
            g2.fillRoundRect(0, 3, width, height - 3, 36, 36)
            g2.color = colors.paper
            g2.fillRoundRect(0, 0, width, height - 6, 36, 36)
            g2.color = colors.line
            g2.stroke = BasicStroke(1f)
            g2.drawStudioBorder(width, height - 6, 36)
            g2.dispose()
        }
    }
    card.add(header, BorderLayout.NORTH)
    card.add(article, BorderLayout.CENTER)
    card.add(footer, BorderLayout.SOUTH)
    val preferredBody = body.preferredSize
    val chromeHeight = header.preferredSize.height + footer.preferredSize.height + card.insets.top + card.insets.bottom
    val bodyHeight = (preferredBody.height + 31).coerceAtMost((maxHeight - chromeHeight).coerceAtLeast(80))
    card.preferredSize = Dimension(cardWidth, chromeHeight + bodyHeight)
    card
}

internal object StudioScene {
    private val scene: BufferedImage? = runCatching {
        StudioScene::class.java.getResourceAsStream("/scene.png")?.use { ImageIO.read(it) }
    }.getOrNull()
    private val cache = object : LinkedHashMap<String, BufferedImage>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, BufferedImage>?) = size > 12
    }

    private fun masked(width: Int, height: Int, night: Boolean, opacity: Float, paper: Color): BufferedImage {
        val key = "$night-$width-$height-${"%.2f".format(opacity)}-${paper.rgb}"
        synchronized(cache) { cache[key]?.let { return it } }
        val src = scene ?: return BufferedImage(max(1, width), max(1, height), BufferedImage.TYPE_INT_ARGB)
        val out = BufferedImage(max(1, width), max(1, height), BufferedImage.TYPE_INT_ARGB)
        val scale = min(width.toFloat() / src.width, height.toFloat() / src.height)
        val drawW = (src.width * scale).roundToInt().coerceAtLeast(1)
        val drawH = (src.height * scale).roundToInt().coerceAtLeast(1)
        val temp = BufferedImage(drawW, drawH, BufferedImage.TYPE_INT_RGB)
        val tg = temp.createGraphics()
        tg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        tg.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        tg.drawImage(src.getScaledInstance(drawW, drawH, Image.SCALE_SMOOTH), 0, 0, null)
        tg.dispose()
        val pixels = IntArray(drawW * drawH)
        temp.getRGB(0, 0, drawW, drawH, pixels, 0, drawW)
        val paperR = paper.red; val paperG = paper.green; val paperB = paper.blue
        val offsetX = width - drawW
        val offsetY = (height - drawH) / 2
        val target = IntArray(width * height) { paper.rgb }
        for (y in 0 until drawH) {
            val ty = y + offsetY
            if (ty !in 0 until height) continue
            for (x in 0 until drawW) {
                val tx = x + offsetX
                if (tx !in 0 until width) continue
                val rgb = pixels[y * drawW + x]
                var r = (rgb shr 16) and 255; var g = (rgb shr 8) and 255; var b = rgb and 255
                if (night) {
                    r = 255 - r; g = 255 - g; b = 255 - b
                    val hsb = Color.RGBtoHSB(r, g, b, null)
                    val rotated = Color.HSBtoRGB((hsb[0] + 0.5f) % 1f, hsb[1], hsb[2])
                    val rr = (rotated shr 16) and 255; val gg = (rotated shr 8) and 255; val bb = rotated and 255
                    r = 255 - (255 - paperR) * (255 - rr) / 255
                    g = 255 - (255 - paperG) * (255 - gg) / 255
                    b = 255 - (255 - paperB) * (255 - bb) / 255
                    r = (paperR * (1 - opacity) + r * opacity).roundToInt()
                    g = (paperG * (1 - opacity) + g * opacity).roundToInt()
                    b = (paperB * (1 - opacity) + b * opacity).roundToInt()
                }
                val progress = x.toFloat() / drawW
                val mask = when {
                    progress <= 0.02f -> 0f
                    progress >= 0.45f -> 1f
                    else -> (progress - 0.02f) / 0.43f
                } * opacity
                val fr = (paperR * (1 - mask) + r * mask).roundToInt()
                val fg = (paperG * (1 - mask) + g * mask).roundToInt()
                val fb = (paperB * (1 - mask) + b * mask).roundToInt()
                target[ty * width + tx] = (0xFF shl 24) or (fr shl 16) or (fg shl 8) or fb
            }
        }
        out.setRGB(0, 0, width, height, target, 0, width)
        synchronized(cache) { cache[key] = out }
        return out
    }

    fun paintDetailScene(g: Graphics, boxX: Int, boxY: Int, boxW: Int, boxH: Int, opacity: Float) {
        if (boxW <= 0 || boxH <= 0) return
        val colors = studioColors()
        val image = masked(boxW, boxH, colors.night, opacity.coerceIn(0f, 1f), colors.paper)
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g2.drawImage(image, boxX, boxY, null)
        g2.dispose()
    }

    fun paintCover(g: Graphics, x: Int, y: Int, w: Int, h: Int, title: String) {
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        val shape = roundRectPath(x.toFloat(), y.toFloat(), w.toFloat(), h.toFloat(), 2f, 5f, 5f, 2f)
        val oldClip = g2.clip
        g2.clip = shape
        g2.color = Color(0xF2F1EB)
        g2.fillRect(x, y, w, h)
        val src = scene
        if (src != null) {
            val ih = (h * 0.68f).roundToInt().coerceAtLeast(1)
            val iw = (src.width * ih / src.height.toFloat()).roundToInt().coerceAtLeast(1)
            val ix = x + ((w - iw) * 0.75f).roundToInt()
            val iy = y + ((h - ih) * 0.96f).roundToInt()
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g2.drawImage(src, ix, iy, iw, ih, null)
        }
        g2.paint = GradientPaint(0f, (y + h).toFloat(), Color(0x4D6368).alpha(0.35f), 0f, y + h * 0.37f, Color(0x4D6368).alpha(0f))
        g2.fillRect(x, y, w, h)
        g2.paint = GradientPaint(x.toFloat(), 0f, Color(0x312516).alpha(0.14f), x + w * 0.10f, 0f, Color(0x262215).alpha(0f))
        g2.fillRect(x, y, w, h)
        g2.clip = oldClip
        g2.font = StudioFonts.serif(9f, bold = true, tracking = 0.03f)
        g2.color = Color(0x292B29)
        val fm = g2.fontMetrics
        val tw = fm.stringWidth(title)
        g2.drawString(title, x + (w - tw) / 2f, y + h * 0.13f + fm.ascent)
        g2.dispose()
    }
}

internal class StudioNoteCard(
    var titleText: String,
    var bodyText: String,
    private val clickable: Boolean = false,
    private val onClick: (() -> Unit)? = null
) : JComponent(), WidthAware {
    private var hover = false
    private val titleFont = StudioFonts.sans(14f, bold = true)
    private val bodyFont = StudioFonts.sans(13f)
    private val bodyLineHeight = 13f * 1.75f
    private val padH = 14
    private val padV = 14
    init {
        isOpaque = false
        if (clickable) {
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            addMouseListener(object : MouseAdapter() {
                override fun mouseEntered(e: MouseEvent) { hover = true; repaint() }
                override fun mouseExited(e: MouseEvent) { hover = false; repaint() }
                override fun mouseClicked(e: MouseEvent) { onClick?.invoke() }
            })
        }
    }
    private fun bodyLines(width: Int): List<StudioWrappedLine> {
        val fm = getFontMetrics(bodyFont)
        return wrapStudioText(bodyText, fm, (width - padH * 2).coerceAtLeast(1))
    }
    override fun heightFor(width: Int): Int {
        val titleFm = getFontMetrics(titleFont)
        val lines = bodyLines(width)
        val bodyHeight = ceil(lines.size * bodyLineHeight).toInt()
        return padV + titleFm.height + 6 + bodyHeight + padV
    }
    override fun getPreferredSize(): Dimension {
        val width = parent?.width?.takeIf { it > 0 } ?: 280
        return Dimension(width, heightFor(width))
    }
    override fun paintComponent(g: Graphics) {
        val colors = studioColorsResolved()
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, desktopTextAA)
        g2.color = if (hover && clickable) colors.pale else colors.field
        g2.fillRoundRect(0, 0, width, height, 20, 20)
        g2.color = if (hover && clickable) colors.accent else colors.line
        g2.stroke = BasicStroke(1f)
        g2.drawStudioBorder(width, height, 20)
        val titleFm = g2.getFontMetrics(titleFont)
        g2.font = titleFont
        g2.color = colors.ink
        g2.drawString(ellipsizeStudio(titleText, titleFm, width - padH * 2), padH, padV + titleFm.ascent)
        val top = padV + titleFm.height + 6
        g2.font = bodyFont
        g2.color = colors.dim
        val fm = g2.fontMetrics
        val lines = wrapStudioText(bodyText, fm, (width - padH * 2).coerceAtLeast(1))
        for ((index, line) in lines.withIndex()) {
            val lineTop = top + index * bodyLineHeight
            val baseline = lineTop + (bodyLineHeight - fm.height) / 2f + fm.ascent
            g2.drawString(line.text, padH.toFloat(), baseline)
        }
        g2.dispose()
    }
}

internal fun ellipsizeStudio(text: String, fm: FontMetrics, maxWidth: Int): String {
    if (fm.stringWidth(text) <= maxWidth) return text
    val ellipsis = "…"
    var end = text.length
    while (end > 0 && fm.stringWidth(text.substring(0, end) + ellipsis) > maxWidth) end--
    return text.substring(0, end) + ellipsis
}
