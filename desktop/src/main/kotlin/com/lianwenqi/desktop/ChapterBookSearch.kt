package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.font
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.sync.BookDraft
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dialog
import java.awt.Dimension
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.BorderFactory
import javax.swing.DefaultListModel
import javax.swing.JButton
import javax.swing.JCheckBox
import javax.swing.JDialog
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.JTextField
import javax.swing.JTextArea
import javax.swing.ListCellRenderer
import javax.swing.ListSelectionModel
import javax.swing.SwingUtilities
import javax.swing.SwingWorker
import javax.swing.Timer

internal data class ChapterSearchHit(val chapterId: String, val title: String, val count: Int, val offset: Int, val snippet: String)

/** Same literal, non-overlapping, case-sensitive search as Android's BookSearchScreen. */
internal fun chapterSearchHits(book: BookDraft, query: String, includeTitles: Boolean): List<ChapterSearchHit> {
    if (query.isBlank()) return emptyList()
    fun count(text: String): Int {
        var at = 0
        var hits = 0
        while (true) {
            at = text.indexOf(query, at)
            if (at < 0) return hits
            hits++
            at += query.length
        }
    }
    return book.chapters.mapNotNull { chapter ->
        val bodyCount = count(chapter.content)
        val total = bodyCount + if (includeTitles) count(chapter.title) else 0
        if (total == 0) null else {
            val at = chapter.content.indexOf(query)
            val snippet = if (at >= 0) {
                val start = (at - 42).coerceAtLeast(0)
                val end = (at + query.length + 58).coerceAtMost(chapter.content.length)
                (if (start > 0) "…" else "") + chapter.content.substring(start, end).replace('\n', ' ').replace('\r', ' ') +
                    (if (end < chapter.content.length) "…" else "")
            } else "标题匹配 · ${chapter.title}"
            ChapterSearchHit(chapter.id, chapter.title, total, at.coerceAtLeast(0), snippet)
        }
    }
}

internal fun showChapterBookSearch(parent: Component, book: BookDraft, openChapter: (String, Int) -> Unit) {
    val owner = parent as? java.awt.Window ?: SwingUtilities.getWindowAncestor(parent)
    val dialog = JDialog(owner, "全书查找", Dialog.ModalityType.APPLICATION_MODAL).apply { name = "editor.bookSearch" }
    val search = ChapterBookSearch(book) { id, offset -> dialog.dispose(); openChapter(id, offset) }
    dialog.contentPane = panel(12).apply {
        isOpaque = true; background = palette.page; border = pad(18, 22, 18, 22)
        add(panel().apply {
            add(label("全书查找 · 《${book.title.take(40)}》", 19, palette.ink, true))
            add(shelfButton("关闭", Mark.CLOSE, Tone.QUIET) { dialog.dispose() }, BorderLayout.EAST)
        }, BorderLayout.NORTH)
        add(search)
        editorShortcut("ESCAPE") { dialog.dispose() }
    }
    val screen = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    dialog.setSize(minOf(700, screen.width), minOf(620, screen.height))
    dialog.setLocationRelativeTo(dialogOwner(parent))
    try { dialog.isVisible = true } finally { search.stop(); dialog.dispose() }
}

internal class ChapterBookSearch(private val book: BookDraft, private val openChapter: (String, Int) -> Unit) : JPanel(BorderLayout(0, 12)) {
    private val query = JTextField().apply {
        name = "editor.bookSearch.query"
        preferredSize = Dimension(200, 40)
        font = font(15)
        putClientProperty("JTextField.placeholderText", "输入关键词，查找整本书")
        putClientProperty("JTextField.leadingIcon", Mark.SEARCH.icon(18, palette.muted))
        putClientProperty("JTextField.showClearButton", true)
    }
    private val includeTitles = JCheckBox("搜索章节标题").apply { name = "editor.bookSearch.titles"; isOpaque = false }
    private val stats = label("输入关键词后自动查找", 12)
    private val model = DefaultListModel<ChapterSearchHit>()
    private val results = JList(model).apply {
        name = "editor.bookSearch.results"
        selectionMode = ListSelectionModel.SINGLE_SELECTION
        fixedCellHeight = 96
        background = palette.card; selectionBackground = palette.soft; selectionForeground = palette.ink
        cellRenderer = ListCellRenderer<ChapterSearchHit> { _, hit, index, selected, _ ->
            panel(6).apply {
                isOpaque = true
                background = if (selected) palette.soft else palette.card
                border = BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(if (selected) palette.accent else palette.line),
                    pad(10, 12, 10, 12))
                add(panel().apply {
                    add(label("${index + 1}. ${hit.title}", 14, palette.ink, selected))
                    add(label("${hit.count} 处", 12, palette.accent), BorderLayout.EAST)
                }, BorderLayout.NORTH)
                add(JTextArea(hit.snippet, 2, 0).apply {
                    isEditable = false; isFocusable = false; isOpaque = false
                    lineWrap = true; wrapStyleWord = true
                    font = font(12); foreground = palette.muted; border = null
                })
            }
        }
        addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                val index = locationToIndex(e.point)
                if (e.clickCount == 2 && index >= 0 && getCellBounds(index, index).contains(e.point)) openSelected()
            }
        })
        editorShortcut("ENTER") { openSelected() }
    }
    private val previous: JButton = shelfButton("上一章", Mark.UP) { move(-1) }
    private val next: JButton = shelfButton("下一章", Mark.DOWN) { move(1) }
    private val open: JButton = shelfButton("打开章节", Mark.EYE, Tone.PRIMARY) { openSelected() }
    private var work: SwingWorker<List<ChapterSearchHit>, Unit>? = null
    private val delay = Timer(180) { search() }.apply { isRepeats = false }

    init {
        name = "editor.bookSearch.panel"
        isOpaque = false
        add(panel(8).apply {
            add(query, BorderLayout.NORTH)
            add(includeTitles, BorderLayout.WEST)
            add(stats)
        }, BorderLayout.NORTH)
        add(EditorUi.scroll(results))
        add(flow(8).apply { add(previous); add(next); add(open) }, BorderLayout.SOUTH)
        results.addListSelectionListener { updateButtons() }
        query.onEditorInput {
            work?.cancel(true); model.clear(); updateButtons()
            stats.text = if (query.text.isBlank()) "输入关键词后自动查找" else "正在查找…"
            delay.restart()
        }
        query.addActionListener { delay.stop(); search() }
        includeTitles.addActionListener { delay.stop(); search() }
        updateButtons()
    }

    fun stop() { delay.stop(); work?.cancel(true) }

    private fun search() {
        work?.cancel(true)
        val text = query.text
        val titles = includeTitles.isSelected
        if (text.isBlank()) {
            model.clear(); stats.text = "输入关键词后自动查找"; updateButtons(); return
        }
        stats.text = "正在查找…"
        work = object : SwingWorker<List<ChapterSearchHit>, Unit>() {
            override fun doInBackground() = chapterSearchHits(book, text, titles)
            override fun done() {
                if (isCancelled || work !== this) return
                shelfAction(this@ChapterBookSearch) {
                    val found = get()
                    model.clear(); model.addAll(found)
                    results.selectedIndex = if (found.isEmpty()) -1 else 0
                    stats.text = "${found.size} 章 · ${found.sumOf { it.count }} 处匹配"
                    updateButtons()
                }
            }
        }.also { it.execute() }
    }

    private fun updateButtons() {
        previous.isEnabled = results.selectedIndex > 0
        next.isEnabled = results.selectedIndex in 0 until model.size - 1
        open.isEnabled = results.selectedValue != null
    }
    private fun move(delta: Int) {
        if (model.isEmpty) return
        results.selectedIndex = (results.selectedIndex + delta).coerceIn(0, model.size - 1)
        results.ensureIndexIsVisible(results.selectedIndex)
    }
    private fun openSelected() { results.selectedValue?.let { openChapter(it.chapterId, it.offset) } }
}
