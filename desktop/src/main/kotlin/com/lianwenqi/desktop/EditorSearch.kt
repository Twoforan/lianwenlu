package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.accent
import com.lianwenqi.desktop.EditorUi.button
import com.lianwenqi.desktop.EditorUi.input
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GridLayout
import javax.swing.JPanel
import javax.swing.text.JTextComponent
import javax.swing.text.DefaultHighlighter
import javax.swing.JTextField

internal const val EDITOR_LIMIT = 200_000

/** Literal, non-overlapping matches. Check size before building a potentially very large replacement. */
internal fun replaceEditorMatches(source: String, query: String, replacement: String): String? {
    if (query.isEmpty()) return source
    var index = 0
    var total = source.length.toLong()
    while (true) {
        index = source.indexOf(query, index)
        if (index < 0) break
        total += replacement.length - query.length
        if (total > EDITOR_LIMIT) return null
        index += query.length
    }
    return source.replace(query, replacement)
}

internal class EditorSearch(
    private val body: JTextComponent,
    private val onLimit: () -> Unit,
    private val availableWidth: () -> Int
) : JPanel(GridLayout(2, 1, 0, 4)) {
    private val query = input("查找正文").apply { name = "editor.query" }
    private val replacement = input("替换为").apply { name = "editor.replacement" }
    private val hits = label("", color = accent)
    private val highlights = mutableListOf<Any>()
    private val offsets = ArrayList<Int>()
    private var current: Any? = null

    init {
        isVisible = false
        isOpaque = false
        border = pad(0, 0, 12, 0)
        fun searchRow(caption: String, field: JTextField, tools: JPanel) = object : JPanel(null) {
            private val title = label(caption)
            private val entry = panel(8).apply { add(title, BorderLayout.WEST); add(field) }
            // BorderLayout measures the header before resizing the search bar's immediate parent.
            private val compact get() = availableWidth() < title.preferredSize.width + 8 + 120 + 8 + tools.preferredSize.width
            init { isOpaque = false; add(entry); add(tools) }
            override fun getPreferredSize(): Dimension {
                val inputHeight = entry.preferredSize.height
                val toolsHeight = tools.preferredSize.height
                return Dimension(240, if (compact) inputHeight + toolsHeight else maxOf(inputHeight, toolsHeight))
            }
            override fun doLayout() {
                val w = tools.preferredSize.width.coerceAtMost(width)
                val h = if (compact) entry.preferredSize.height else height
                entry.setBounds(0, 0, if (compact) width else width - w - 8, h)
                tools.setBounds(width - w, if (compact) h else 0, w, if (compact) height - h else height)
            }
        }
        add(searchRow("查找", query, panel(2).apply {
            add(hits, BorderLayout.WEST)
            add(button("上一个", "上一个  Shift+F3") { find(true) })
            add(button("下一个", "下一个  F3") { find(false) }, BorderLayout.EAST)
        }))
        add(searchRow("替换", replacement, panel().apply {
            add(button("替换") { replaceOne() }, BorderLayout.WEST)
            add(button("全部替换") { replaceAll() })
            add(button("关闭", "关闭  Esc") { close() }, BorderLayout.EAST)
        }))
        query.onEditorInput { refresh() }
        query.addActionListener { find(false) }
        replacement.addActionListener { replaceOne() }
    }

    fun open(replace: Boolean = false) {
        isVisible = true
        body.selectedText?.takeIf { '\n' !in it && it.length <= 256 }?.let { query.text = it }
        refresh()
        val field = if (replace && query.text.isNotEmpty()) replacement else query
        field.requestFocusInWindow()
        field.selectAll()
    }

    fun close(focus: Boolean = true) {
        isVisible = false
        clearHighlights()
        offsets.clear()
        if (focus) body.requestFocusInWindow()
    }

    fun refresh() {
        if (!isVisible) return
        clearHighlights()
        offsets.clear()
        val term = query.text
        if (term.isEmpty()) {
            hits.text = ""
            return
        }
        val text = body.text
        var index = 0
        var count = 0
        while (true) {
            index = text.indexOf(term, index)
            if (index < 0) break
            offsets += index
            count++
            index += term.length
        }
        hits.text = if (count == 0) "未找到" else "$count 处"
        drawMatches()
    }

    // Large chapters can contain hundreds of thousands of matches. Paint only the visible part in that case.
    fun viewportChanged() {
        if (!isVisible || offsets.size <= 1000) return
        clearHighlights()
        drawMatches()
        if (body.selectedText == query.text) markSelection()
    }

    private fun drawMatches() {
        val length = query.document.length
        val bounds = body.visibleRect
        val start = if (offsets.size > 1000) body.viewToModel2D(bounds.location) - length else 0
        val end = if (offsets.size > 1000) body.viewToModel2D(java.awt.Point(bounds.maxX.toInt(), bounds.maxY.toInt())) else body.document.length
        val painter = DefaultHighlighter.DefaultHighlightPainter(palette.soft)
        val first = offsets.binarySearch(start).let { if (it < 0) -it - 1 else it }
        for (i in first until offsets.size) {
            val index = offsets[i]
            if (index > end) break
            highlights += body.highlighter.addHighlight(index, index + length, painter)
        }
    }

    private fun markSelection() {
        current?.let { body.highlighter.removeHighlight(it) }
        current = body.highlighter.addHighlight(body.selectionStart, body.selectionEnd,
            DefaultHighlighter.DefaultHighlightPainter(java.awt.Color(palette.accent.red, palette.accent.green, palette.accent.blue, 95)))
    }

    fun find(back: Boolean): Boolean {
        val term = query.text
        if (term.isEmpty() || !isVisible) {
            open()
            return false
        }
        if (offsets.isEmpty()) return false
        val position = if (back) body.selectionStart else body.selectionEnd
        val insertion = offsets.binarySearch(position).let { if (it < 0) -it - 1 else it }
        val index = offsets[Math.floorMod(insertion - if (back) 1 else 0, offsets.size)]
        body.select(index, index + term.length)
        body.caret.isSelectionVisible = true
        markSelection()
        body.modelToView2D(index)?.let { body.scrollRectToVisible(it.bounds) }
        return true
    }

    private fun replaceOne() {
        val term = query.text
        if (term.isEmpty() || (body.selectedText != term && !find(false))) return
        if (body.document.length - term.length + replacement.document.length > EDITOR_LIMIT) return onLimit()
        body.replaceSelection(replacement.text)
        find(false)
    }

    private fun replaceAll() {
        val text = body.text
        val changed = replaceEditorMatches(text, query.text, replacement.text) ?: return onLimit()
        if (changed != text) (body.document as javax.swing.text.AbstractDocument).replace(0, body.document.length, changed, null)
    }
    private fun clearHighlights() {
        current?.let { body.highlighter.removeHighlight(it) }
        current = null
        highlights.forEach { body.highlighter.removeHighlight(it) }
        highlights.clear()
    }
}
