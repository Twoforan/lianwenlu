package com.lianwenqi.desktop

import java.awt.BorderLayout
import java.awt.Color
import java.awt.Cursor
import java.awt.Font
import java.awt.GraphicsEnvironment
import java.awt.event.ActionEvent
import javax.swing.AbstractAction
import javax.swing.BorderFactory
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.JTextArea
import javax.swing.JTextField
import javax.swing.KeyStroke
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener
import javax.swing.text.JTextComponent

internal object EditorUi {
    val paper get() = palette.page
    val ink get() = palette.ink
    val accent get() = palette.link
    val muted get() = palette.smallText
    val line get() = palette.line
    val selection get() = palette.soft
    private val family = GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.toSet().let { available ->
        listOf("Microsoft YaHei UI", "PingFang SC", "Noto Sans CJK SC", "Microsoft YaHei", "SimHei")
            .firstOrNull { it in available } ?: Font.DIALOG
    }

    fun font(size: Int, bold: Boolean = false) = Font(family, if (bold) Font.BOLD else Font.PLAIN, size)
    fun pad(top: Int, left: Int, bottom: Int, right: Int) = BorderFactory.createEmptyBorder(top, left, bottom, right)
    fun panel(gap: Int = 0) = JPanel(BorderLayout(gap, gap)).apply { isOpaque = false }

    fun label(value: String, size: Int = 14, color: Color = muted, bold: Boolean = false) = JLabel().apply {
        putClientProperty("html.disable", true)
        text = value
        font = font(size, bold)
        foreground = color
    }

    fun button(value: String, tip: String = value, action: () -> Unit) = JButton(value).apply {
        font = font(14)
        foreground = accent
        border = pad(7, 9, 7, 9)
        isContentAreaFilled = false
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        toolTipText = tip
        addActionListener { action() }
    }

    fun input(description: String, value: String = "") = JTextField(value).apply {
        font = font(14)
        foreground = ink
        caretColor = accent
        selectionColor = selection
        selectedTextColor = ink
        background = palette.card
        border = BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(line), pad(6, 8, 6, 8))
        toolTipText = description
        accessibleContext.accessibleName = description
    }

    fun area(description: String, rows: Int, size: Int = 14) = JTextArea(rows, 0).apply {
        font = font(size)
        foreground = ink
        caretColor = accent
        selectionColor = selection
        selectedTextColor = ink
        background = palette.card
        lineWrap = true
        wrapStyleWord = true
        border = pad(4, 0, 4, 4)
        accessibleContext.accessibleName = description
    }

    fun scroll(content: JComponent) = JScrollPane(content).apply {
        border = null
        viewport.background = content.background
        horizontalScrollBarPolicy = JScrollPane.HORIZONTAL_SCROLLBAR_NEVER
        verticalScrollBar.unitIncrement = 20
    }
}

internal fun JTextComponent.onEditorInput(block: () -> Unit) {
    document.addDocumentListener(object : DocumentListener {
        override fun insertUpdate(e: DocumentEvent) = block()
        override fun removeUpdate(e: DocumentEvent) = block()
        override fun changedUpdate(e: DocumentEvent) = block()
    })
}

internal fun JComponent.editorShortcut(key: String, action: () -> Unit) {
    val stroke = KeyStroke.getKeyStroke(key)
    val scope = if (this is JTextComponent) JComponent.WHEN_FOCUSED else JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT
    getInputMap(scope).put(stroke, key)
    actionMap.put(key, object : AbstractAction() {
        override fun actionPerformed(e: ActionEvent) = action()
    })
}
