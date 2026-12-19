package com.lianwenqi.desktop

import java.awt.BorderLayout
import java.awt.Color
import java.awt.Font
import java.awt.GridLayout
import java.awt.font.TextAttribute
import java.nio.file.Files
import java.nio.file.Path
import javax.swing.*
import javax.swing.text.SimpleAttributeSet
import javax.swing.text.StyleConstants
import kotlinx.serialization.Serializable

@Serializable
internal data class EditorPreferences(
    val fontLabel: String = "默认", val fontSize: Int = 17,
    val bold: Boolean = false, val thin: Boolean = false, val italic: Boolean = false, val center: Boolean = false,
    val textColor: Int? = null, val backgroundColor: Int? = null,
    val lineSpacing: Float = 1.5f, val paddingHorizontal: Int = 16, val paddingBottom: Int = 24,
    val indent: Int = 2, val blankLines: Int = 0, val quickLocate: Boolean = true,
    val autoPair: Boolean = true, val colonFollowQuote: Boolean = true, val textBaseline: Boolean = false,
    val importedFonts: Map<String, String> = emptyMap(), val showSummaryTags: Boolean = false
)

internal fun formatChapter(text: String, settings: EditorPreferences): String = text.replace("\r\n", "\n")
    .split('\n').map { it.trim() }.filter { it.isNotBlank() }
    .joinToString("\n".repeat(settings.blankLines.coerceIn(0, 2) + 1)) { "　".repeat(settings.indent.coerceIn(0, 4)) + it }

/** Styled presentation uses document attributes and never changes manuscript characters. */
internal class EditorBody : JTextPane() {
    var preferences = EditorPreferences()
        private set
    init {
        name = "editor.body"
        getAccessibleContext().accessibleName = "章节正文"
        editorKit = object : javax.swing.text.StyledEditorKit() {
            override fun getViewFactory() = javax.swing.text.ViewFactory { element ->
                when (element.name) {
                    javax.swing.text.AbstractDocument.ContentElementName -> object : javax.swing.text.LabelView(element) {
                        override fun getMinimumSpan(axis: Int): Float = if (axis == javax.swing.text.View.X_AXIS) 0f else super.getMinimumSpan(axis)
                    }
                    javax.swing.text.AbstractDocument.ParagraphElementName -> javax.swing.text.ParagraphView(element)
                    javax.swing.text.AbstractDocument.SectionElementName -> javax.swing.text.BoxView(element, javax.swing.text.View.Y_AXIS)
                    javax.swing.text.StyleConstants.ComponentElementName -> javax.swing.text.ComponentView(element)
                    javax.swing.text.StyleConstants.IconElementName -> javax.swing.text.IconView(element)
                    else -> javax.swing.text.LabelView(element)
                }
            }
        }
        // ParagraphView includes the extra line spacing below the glyphs in the caret rectangle.
        caret = object : javax.swing.text.DefaultCaret() {
            override fun paint(g: java.awt.Graphics) {
                if (!isVisible) return
                val editor = component ?: return
                val row = editor.ui.modelToView2D(editor, dot, dotBias)?.bounds ?: return
                val metrics = editor.getFontMetrics(editor.font)
                val h = editor.font.size.coerceAtMost(row.height)
                val top = row.y + ((metrics.ascent + metrics.descent - h) / 2).coerceIn(0, row.height - h)
                g.color = editor.caretColor
                g.fillRect(row.x, top, 1, h)
            }
        }.apply { blinkRate = UIManager.getInt("TextPane.caretBlinkRate").takeIf { it > 0 } ?: 500 }
        selectionColor = palette.soft
        selectedTextColor = palette.ink
        border = EditorUi.pad(8, 0, 24, 0)
    }
    fun append(value: String) = replaceRange(value, document.length, document.length)
    var pasting = false
        private set
    override fun paste() {
        val clipboard = java.awt.Toolkit.getDefaultToolkit().systemClipboard
        val flavor = java.awt.datatransfer.DataFlavor.stringFlavor
        if (!clipboard.isDataFlavorAvailable(flavor)) return
        val text = runCatching { clipboard.getData(flavor) as String }.getOrNull() ?: return
        pasting = true
        try { replaceSelection(text.replace("\r\n", "\n").replace('\r', '\n')) }
        finally { pasting = false }
    }
    override fun getScrollableTracksViewportWidth() = true
    fun replaceRange(value: String, start: Int, end: Int) {
        (document as javax.swing.text.AbstractDocument).replace(start, end - start, value, null)
    }
    fun applyAppearance(settings: EditorPreferences, root: Path?) {
        preferences = settings
        val label = settings.fontLabel
        val imported = settings.importedFonts[label]?.let { relative ->
            val path = root?.resolve(relative)?.normalize()
            if (root != null && path != null && path.startsWith(root.normalize()) && Files.isRegularFile(path))
                runCatching { Font.createFont(Font.TRUETYPE_FONT, path.toFile()) }.getOrNull() else null
        }
        val family = when (label) {
            "楷体", "手写" -> "KaiTi"
            "宋体" -> "SimSun"
            "衬线" -> Font.SERIF
            "等宽" -> Font.MONOSPACED
            else -> EditorUi.font(settings.fontSize).family
        }
        val attributes = mutableMapOf<TextAttribute, Any>(TextAttribute.SIZE to settings.fontSize.coerceIn(12, 40).toFloat(),
            TextAttribute.WEIGHT to if (settings.bold) TextAttribute.WEIGHT_BOLD else if (settings.thin) TextAttribute.WEIGHT_LIGHT else TextAttribute.WEIGHT_REGULAR,
            TextAttribute.POSTURE to if (settings.italic) TextAttribute.POSTURE_OBLIQUE else TextAttribute.POSTURE_REGULAR)
        font = (imported ?: Font(family, Font.PLAIN, settings.fontSize)).deriveFont(attributes)
        foreground = settings.textColor?.let { Color(it, true) } ?: palette.ink
        background = settings.backgroundColor?.let { Color(it, true) } ?: palette.card
        caretColor = foreground
        val margin = settings.paddingHorizontal.coerceIn(0, 64)
        border = EditorUi.pad(14, margin, settings.paddingBottom.coerceIn(0, 120), margin)
        val paragraph = SimpleAttributeSet().apply {
            StyleConstants.setAlignment(this, if (settings.center) StyleConstants.ALIGN_CENTER else StyleConstants.ALIGN_LEFT)
            StyleConstants.setLineSpacing(this, settings.lineSpacing.coerceIn(1f, 3f) - 1f)
        }
        styledDocument.setParagraphAttributes(0, document.length, paragraph, false)
        revalidate(); repaint()
    }
    override fun paintComponent(g: java.awt.Graphics) {
        super.paintComponent(g)
        if (!preferences.textBaseline) return
        val copy = g.create()
        copy.color = Color(foreground.red, foreground.green, foreground.blue, 40)
        val first = viewToModel2D(java.awt.Point(0, visibleRect.y)).coerceAtLeast(0)
        val last = viewToModel2D(java.awt.Point(width, visibleRect.y + visibleRect.height)).coerceAtLeast(first)
        var pos = first
        while (pos <= last) {
            val line = modelToView2D(pos) ?: break
            val y = (line.y + line.height - 1).toInt()
            copy.drawLine(insets.left, y, width - insets.right, y)
            val next = javax.swing.text.Utilities.getRowEnd(this, pos) + 1
            if (next <= pos) break
            pos = next
        }
        copy.dispose()
    }
}

internal fun editorAppearancePanel(style: Boolean, initial: EditorPreferences, root: Path?, change: (EditorPreferences) -> Unit): JPanel {
    var settings = initial
    val content = JPanel().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS); isOpaque = false; border = EditorUi.pad(0, 8, 8, 8) }
    fun row(title: String, control: JComponent) {
        content.add(EditorUi.panel(8).apply {
            maximumSize = java.awt.Dimension(Int.MAX_VALUE, 42)
            border = EditorUi.pad(4, 0, 4, 0)
            add(EditorUi.label(title), BorderLayout.WEST); add(control)
        })
    }
    val flags = mutableMapOf<String, AbstractButton>()
    fun update(next: EditorPreferences) {
        settings = next
        flags["粗体"]?.isSelected = next.bold
        flags["细体"]?.isSelected = next.thin
        change(next)
        content.repaint()
    }
    fun slider(label: String, min: Int, max: Int, value: Int, unit: String = "", apply: (Int) -> EditorPreferences): JPanel {
        fun display(n: Int) = if (label == "行距") "%.2f 倍".format(n / 100f) else "$n$unit"
        val text = EditorUi.label(display(value), 12, palette.link, true)
        val control = JSlider(min, max, value.coerceIn(min, max)).apply {
            isOpaque = false; name = "editor.setting.$label"
            foreground = palette.accent
            addChangeListener { text.text = display(this.value); update(apply(this.value)) }
        }
        return EditorUi.panel(8).apply {
            add(EditorUi.label(label, 13, palette.ink), BorderLayout.WEST)
            add(EditorUi.panel(4).apply {
                add(control)
                if (label == "字号") {
                    add(shelfButton("A−", tone = Tone.QUIET, tip = "减小字号", height = 32) { control.value-- }, BorderLayout.WEST)
                    add(shelfButton("A+", tone = Tone.QUIET, tip = "增大字号", height = 32) { control.value++ }, BorderLayout.EAST)
                }
            })
            add(text, BorderLayout.EAST)
        }
    }
    fun options(vararg buttons: JComponent) = JPanel(GridLayout(1, buttons.size, 7, 0)).apply {
        isOpaque = false
        buttons.forEach(::add)
    }
    fun toggle(caption: String, checked: Boolean, apply: (Boolean) -> EditorPreferences): JButton {
        val button = shelfButton(caption, tone = if (style) Tone.NORMAL else Tone.QUIET, height = 34) {
            val item = flags.getValue(caption)
            item.isSelected = !item.isSelected
            update(apply(item.isSelected))
        }.apply {
            name = "editor.setting.$caption"
            isSelected = checked
            font = EditorUi.font(12)
            border = EditorUi.pad(0, 3, 0, 3)
            if (!style) {
                foreground = palette.ink
                horizontalAlignment = SwingConstants.LEFT
                icon = object : Icon {
                    override fun getIconWidth() = 32
                    override fun getIconHeight() = 19
                    override fun paintIcon(c: java.awt.Component, g: java.awt.Graphics, x: Int, y: Int) = g.drawSmooth {
                        color = if (isSelected) palette.accent else palette.muted
                        fillRoundRect(x, y, 32, 19, 19, 19)
                        color = palette.onAccent
                        fillOval(x + (if (isSelected) 16 else 3), y + 3, 13, 13)
                    }
                }
            }
        }
        flags[caption] = button
        return button
    }
    if (style) {
        val builtins = listOf("默认", "楷体", "衬线", "宋体", "等宽", "手写")
        var showAllFonts = false
        val fontGrid = JPanel(GridLayout(0, 4, 6, 6)).apply { isOpaque = false }
        fun refreshFontChoices() {
            fontGrid.removeAll()
            val all = (builtins + settings.importedFonts.keys).distinct()
            val visible = when {
                showAllFonts -> all
                settings.fontLabel in all.take(4) -> all.take(4)
                else -> all.take(3) + settings.fontLabel
            }
            for (label in visible) fontGrid.add(shelfButton(label,
                tone = if (label == settings.fontLabel) Tone.ACTIVE else Tone.NORMAL, height = 34) {
                update(settings.copy(fontLabel = label)); refreshFontChoices()
            }.apply { border = EditorUi.pad(2, 2, 2, 2); font = EditorUi.font(12) })
            fontGrid.maximumSize = java.awt.Dimension(Int.MAX_VALUE, ((visible.size + 3) / 4) * 40)
            fontGrid.revalidate(); fontGrid.repaint()
        }
        lateinit var expand: JButton
        expand = shelfButton("展开全部字体", Mark.DOWN, Tone.QUIET, height = 32) {
            showAllFonts = !showAllFonts
            expand.text = if (showAllFonts) "收起字体" else "展开全部字体"
            expand.icon = (if (showAllFonts) Mark.UP else Mark.DOWN).icon(16)
            refreshFontChoices()
        }
        row("正文字体", EditorUi.panel().apply { add(expand, BorderLayout.EAST) })
        content.add(fontGrid)
        refreshFontChoices()
        row("", flow().apply {
            add(shelfButton("导入字体", Mark.ADD, Tone.QUIET) {
                shelfAction(content) {
                    require(root != null) { "请先打开书库。" }
                    val chooser = JFileChooser().apply { fileFilter = javax.swing.filechooser.FileNameExtensionFilter("字体 TTF / OTF", "ttf", "otf") }
                    if (chooser.showOpenDialog(dialogOwner(content)) == JFileChooser.APPROVE_OPTION) {
                        val source = chooser.selectedFile.toPath()
                        require(Files.size(source) <= 30 * 1024 * 1024) { "字体文件不能超过 30 MB。" }
                        val font = Font.createFont(Font.TRUETYPE_FONT, source.toFile())
                        val relative = "fonts/${java.util.UUID.randomUUID()}.ttf"
                        Files.createDirectories(root.resolve("fonts")); Files.copy(source, root.resolve(relative))
                        update(settings.copy(fontLabel = font.fontName, importedFonts = settings.importedFonts + (font.fontName to relative)))
                        refreshFontChoices()
                    }
                }
            })
            add(shelfButton("删除导入字体", tone = Tone.QUIET) {
                val chosen = settings.fontLabel
                if (chosen !in settings.importedFonts) JOptionPane.showMessageDialog(dialogOwner(content), "请先选择要移除的已导入字体。")
                if (chosen in settings.importedFonts && confirmDeletion(content, "字体", chosen, "从字体列表中移除，正文保留。")) {
                    update(settings.copy(fontLabel = "默认", importedFonts = settings.importedFonts - chosen))
                    refreshFontChoices()
                }
            })
        })
        row("", slider("字号", 12, 40, settings.fontSize, " px") { settings.copy(fontSize = it) })
        row("", options(
            toggle("粗体", settings.bold) { settings.copy(bold = it, thin = false) },
            toggle("细体", settings.thin) { settings.copy(thin = it, bold = false) },
            toggle("斜体", settings.italic) { settings.copy(italic = it) },
            toggle("居中对齐", settings.center) { settings.copy(center = it) }))
        fun colors(title: String, values: List<Int>, text: Boolean) {
            fun selected() = if (text) settings.textColor ?: palette.ink.rgb else settings.backgroundColor ?: palette.card.rgb
            fun choose(color: Color) = update(if (text) settings.copy(textColor = color.rgb) else settings.copy(backgroundColor = color.rgb))
            row(title, JPanel(GridLayout(1, values.size + 1, 3, 0)).apply {
                isOpaque = false
                for (value in values) add(object : JButton() {
                    init {
                        preferredSize = java.awt.Dimension(28, 34)
                        toolTipText = "#%06X".format(value)
                        getAccessibleContext().accessibleName = "$title $toolTipText"
                        cursor = java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR)
                        isContentAreaFilled = false; isBorderPainted = false
                        addActionListener { choose(Color(value)) }
                    }
                    override fun paintComponent(g: java.awt.Graphics) = g.drawSmooth {
                        val d = minOf(22, width - 8, height - 8).coerceAtLeast(5)
                        val x = (width - d) / 2; val y = (height - d) / 2
                        color = Color(value); fillOval(x, y, d, d)
                        color = palette.line; drawOval(x, y, d, d)
                        if (selected() == Color(value).rgb || model.isRollover) {
                            stroke = java.awt.BasicStroke(2f); color = palette.accent
                            drawOval(x - 3, y - 3, d + 6, d + 6)
                        }
                    }
                })
                add(shelfButton("", Mark.ADD, Tone.QUIET, "自定义$title", 32) {
                    JColorChooser.showDialog(content, "自定义$title", Color(selected()))?.let(::choose)
                })
            })
        }
        colors("文字颜色", listOf(0x1A1A1A, 0x37474F, 0x8D6E63, 0x00695C, 0x283593, 0x6A1B9A, 0xAD1457, 0xC62828), true)
        colors("阅读背景", listOf(0xFFFFFF, 0xF7F5F0, 0xFFF8E1, 0xE8F5E9, 0xE3F2FD, 0xF3E5F5, 0x1B1B1B, 0xECEFF1), false)
    } else {
        row("", options(
            slider("左右边距", 0, 64, settings.paddingHorizontal, " px") { settings.copy(paddingHorizontal = it) },
            slider("行距", 100, 300, (settings.lineSpacing * 100).toInt()) { settings.copy(lineSpacing = it / 100f) }))
        row("", options(
            slider("段距", 0, 2, settings.blankLines, " 行") { settings.copy(blankLines = it) },
            slider("首行缩进", 0, 4, settings.indent, " 字") { settings.copy(indent = it) }))
        row("", slider("底部留白", 0, 120, settings.paddingBottom, " px") { settings.copy(paddingBottom = it) })
        row("", options(
            toggle("快速定位上次光标", settings.quickLocate) { settings.copy(quickLocate = it) },
            toggle("中文冒号接双引号", settings.colonFollowQuote) { settings.copy(colonFollowQuote = it) }))
        row("", options(
            toggle("成对标点自动补全", settings.autoPair) { settings.copy(autoPair = it) },
            toggle("文本底线", settings.textBaseline) { settings.copy(textBaseline = it) }))
    }
    return content
}
