package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.sync.BookDraft
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import javax.swing.JCheckBox
import javax.swing.JComboBox
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.JTabbedPane
import javax.swing.JTextField

/** A private draft for the nested dialog. Nothing is published until the outer book form is saved. */
internal class ShelfNotes(book: BookDraft, private val initial: ShelfMeta) : JPanel(BorderLayout(0, 12)) {
    private val summaries = initial.volumeSummaries.toMutableMap()
    private val templates = initial.outlineTemplates.toMutableMap()
    private val volumes = book.volumes
    private val volume = JComboBox(volumes.mapIndexed { index, v -> "${index + 1}  ·  ${v.title}" }.toTypedArray()).apply {
        name = "notes.volume"
    }
    private val summary = EditorUi.area("本机卷梗概", 8).apply { name = "notes.summary" }
    private val categories = outlineCategories(templates.keys + book.outlines.map { it.category }).toMutableList()
    private val category = JComboBox(categories.map(::outlineCategory).toTypedArray()).apply { name = "notes.category" }
    private val fields = EditorUi.area("字段模板", 7).apply { name = "notes.fields" }
    private val pinned = JCheckBox("常驻分类，优先在大纲目录显示").apply { name = "notes.pinned" }
    private val removeTemplate: javax.swing.JButton = shelfButton("移除模板", Mark.TRASH, Tone.DANGER) {
        val key = categories.getOrNull(category.selectedIndex) ?: return@shelfButton
        if (key !in templates) return@shelfButton
        val note = "将移除字段模板和常驻设置，已有大纲不受影响。保存书籍后生效。"
        if (confirmDeletion(this, "大纲模板", "「${outlineCategory(key)}」", note, "移除模板")) {
            templates.remove(key)
            showTemplate()
        }
    }.apply { name = "notes.removeTemplate" }
    private var loading = false

    init {
        preferredSize = Dimension(492, 340)
        val tabs = JTabbedPane().apply {
            name = "notes.tabs"
            addTab("卷梗概", section().apply {
                if (volumes.isEmpty()) add(label("这本书还没有分卷，请在写作页新建卷。"))
                else {
                    add(volume, BorderLayout.NORTH)
                    add(JScrollPane(summary))
                    add(label("每卷保留一份当前梗概，清空内容即可移除。", 12), BorderLayout.SOUTH)
                }
            })
            addTab("大纲模板", section().apply {
                add(panel(8).apply {
                    add(category)
                    add(shelfButton("新增分类", Mark.ADD) { addCategory() }, BorderLayout.EAST)
                }, BorderLayout.NORTH)
                add(panel(6).apply {
                    add(label("每行一个字段名，新建大纲时按所选分类填入。", 12), BorderLayout.NORTH)
                    add(JScrollPane(fields))
                })
                add(panel().apply {
                    add(pinned)
                    add(removeTemplate, BorderLayout.EAST)
                }, BorderLayout.SOUTH)
            })
            if (volumes.isEmpty()) selectedIndex = 1
        }
        add(tabs)
        add(label("仅保存在本机。点「确定」后，还需在书籍窗口点「保存修改」。", 12), BorderLayout.SOUTH)
        volume.addActionListener { showSummary() }
        summary.onEditorInput {
            if (!loading) volumes.getOrNull(volume.selectedIndex)?.let { v ->
                if (summary.text.isBlank()) summaries.remove(v.id) else summaries[v.id] = summary.text
            }
        }
        category.addActionListener { showTemplate() }
        fields.onEditorInput { if (!loading) updateTemplate() }
        pinned.addActionListener { updateTemplate() }
        showSummary()
        showTemplate()
    }

    private fun section() = panel(10).apply { border = EditorUi.pad(14, 12, 8, 12) }

    private fun showSummary() {
        loading = true
        try {
            summary.text = volumes.getOrNull(volume.selectedIndex)?.let { summaries[it.id] }.orEmpty()
            summary.caretPosition = 0
        } finally { loading = false }
    }

    private fun addCategory() {
        val input = JTextField(22).apply { putClientProperty("JTextField.placeholderText", "自定义分类名称") }
        shelfDialog(this, "新增分类", input, "添加", input) {
            val key = outlineCategoryKey(input.text.trim())
            require(key.isNotBlank() && key.length <= 4096) { "请填写有效的分类名称。" }
            require(key !in categories) { "该分类已存在，请直接选择。" }
            templates[key] = OutlineTemplate()
            categories.add(key)
            category.addItem(outlineCategory(key))
            category.selectedIndex = categories.lastIndex
        }
    }

    private fun showTemplate() {
        val template = templates[categories[category.selectedIndex]]
        removeTemplate.isEnabled = template != null
        loading = true
        try {
            fields.text = template?.fields.orEmpty().joinToString("\n")
            fields.caretPosition = 0
            pinned.isSelected = template?.pinned == true
        } finally { loading = false }
    }

    private fun updateTemplate() {
        val names = fields.text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        templates[categories[category.selectedIndex]] = OutlineTemplate(names, pinned.isSelected)
        removeTemplate.isEnabled = true
    }

    fun confirmRemovedSummaries(): Boolean {
        val removed = volumes.filter { it.id in initial.volumeSummaries && it.id !in summaries }
        if (removed.isEmpty()) return true
        val target = removed.singleOrNull()?.title?.ifBlank { "未命名分卷" } ?: "已清空的 ${removed.size} 份卷梗概"
        return confirmDeletion(this, "卷梗概", target, "仅移除本机梗概，卷内章节将保留。保存书籍后生效。")
    }

    fun result(): ShelfMeta {
        for ((key, template) in templates) {
            require("显示标签" !in template.fields) { "「${outlineCategory(key)}」已有显示标签，请从模板移除该字段。" }
        }
        return initial.copy(volumeSummaries = summaries.toMap(), outlineTemplates = templates.toMap())
    }
}

internal fun editShelfNotes(parent: Component, book: BookDraft, initial: ShelfMeta): ShelfMeta? {
    val notes = ShelfNotes(book, initial)
    var result: ShelfMeta? = null
    shelfDialog(parent, "卷梗概与大纲模板", notes, "确定", beforeAccept = notes::confirmRemovedSummaries) {
        result = notes.result()
    }
    return result
}
