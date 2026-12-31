package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.desktop.EditorUi.scroll
import com.lianwenqi.sync.BookDraft
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.event.MouseEvent
import javax.swing.*
import javax.swing.table.AbstractTableModel
import javax.swing.table.DefaultTableCellRenderer

internal fun chooseRevisionScope(
    parent: Component, book: BookDraft, meta: ShelfMeta, reference: AssistantContext, access: RevisionAccess,
    excluded: Set<String> = emptySet(), initialTab: Int = 0
): Pair<AssistantContext, RevisionAccess>? {
    var result: Pair<AssistantContext, RevisionAccess>? = null
    showDetailDialog(parent, "大纲范围", "revision.scope", 798) { available, close ->
        DetailCard(close).apply {
            preferredSize = available
            border = pad(16, 20, 20, 20)
            val draft = RevisionScopePanel(book, meta, reference, access, excluded)
            draft.tabs.selectedIndex = initialTab
            initialFocus = draft.tabs
            defaultAction = shelfButton("使用此范围", Mark.CHECK, Tone.PRIMARY, height = 42) {
                result = draft.selection()
                close()
            }.apply { name = "revision.scope.save" }
            add(panel(12).apply {
                add(label("大纲范围", 21, palette.ink, true), BorderLayout.WEST)
                add(label("《${book.title}》", 14))
                add(cancel, BorderLayout.EAST)
            }, BorderLayout.NORTH)
            add(draft)
            add(panel(8).apply {
                add(label("仅影响本会话之后的新计划。写入前仍需确认。", 13))
                add(defaultAction, BorderLayout.EAST)
            }, BorderLayout.SOUTH)
        }
    }
    return result
}

private data class ScopeRow(val id: String, val caption: String, val group: String = "")

/** null follows future additions. Even an empty explicit selection remains an allow-list. */
private class ScopeColumn(val title: String, val allowed: Set<String>, initial: Set<String>?) {
    val selected = (initial?.intersect(allowed) ?: allowed).toMutableSet()
    var unrestricted = initial == null
    fun saved() = if (unrestricted) null else selected.toSet()
    fun mark(id: String, on: Boolean) {
        if (id !in allowed) return
        unrestricted = false
        if (on) selected.add(id) else selected.remove(id)
    }
}

/** Keep all edits local to the modal dialog, including per-volume bulk selection. */
internal class RevisionScopePanel(
    private val book: BookDraft, meta: ShelfMeta, reference: AssistantContext, access: RevisionAccess,
    excluded: Set<String> = emptySet()
) : JPanel(BorderLayout(0, 8)) {
    private val categories = book.revisionCategories(meta).toSet()
    private val outlines = book.outlines.filterNot { "o/${it.id}" in excluded }.mapTo(linkedSetOf()) { it.id }
    // Filtering a protected row out of this dialog must not grant edit access when it returns later.
    private val hiddenProtection = access.readOnly - outlines
    private val read = ScopeColumn("读取", outlines, reference.outlines.takeIf { access.narrowed || it.isNotEmpty() })
    private val protect = ScopeColumn("只读保护", outlines, access.readOnly)
    private val modify = ScopeColumn("修改", categories, access.writeCategories)
    private val add = ScopeColumn("新增", categories, access.addCategories)
    private val text = ScopeColumn("正文", book.chapters.filter {
        "c/${it.id}" !in excluded && it.content.isNotBlank()
    }.mapTo(hashSetOf()) { it.id }, reference.contents)
    private val summary = ScopeColumn("章梗概", book.chapters.filter {
        "s/${it.id}" !in excluded && it.summary.isNotBlank()
    }.mapTo(hashSetOf()) { it.id }, reference.summaries)
    private val volume = ScopeColumn("卷梗概", book.volumes.filter {
        "v/${it.id}" !in excluded && !meta.volumeSummaries[it.id].isNullOrBlank()
    }.mapTo(hashSetOf()) { it.id }, reference.volumeSummaries)
    private val lightning = JCheckBox("仅允许修改有闪电标记的条目", access.lightningOnly).apply {
        name = "revision.scope.lightning"
        addActionListener { updateCount() }
    }
    private val allOutlines = JCheckBox("读取全书大纲（含以后新增的条目）").apply { name = "revision.scope.all" }
    private val count = label("", 14, palette.ink, true)
    val tabs = JTabbedPane()

    init {
        isOpaque = false
        border = pad(8, 0, 12, 0)
        var hasExcluded = false
        fun registered(key: String, kind: String): String {
            if (key !in excluded) return ""
            hasExcluded = true
            return "【${kind}仅登记】"
        }
        val outlineRows = book.outlines.map {
            val flags = if (it.updatable) " · 闪电" else ""
            val note = registered("o/${it.id}", "")
            ScopeRow(it.id, "$note【${outlineCategory(it.category)}】${it.title}$flags", it.category)
        }
        val chapters = book.chapters.groupBy { it.volumeId }
        val volumes = book.volumes.sortedBy { it.order }.mapIndexed { i, v -> v.id to "${i + 1} · ${v.title}" }.toMap()
        val sources = buildList {
            fun appendChapters(id: String?) {
                val title = volumes[id] ?: "未分卷"
                if (id != null) add(ScopeRow(id, registered("v/$id", "卷梗概") + "【分卷】$title", id))
                for (chapter in chapters[id].orEmpty().sortedBy { it.order }) {
                    val note = registered("c/${chapter.id}", "正文") + registered("s/${chapter.id}", "章梗概")
                    add(ScopeRow(chapter.id, "$note【$title】${chapter.title}", id.orEmpty()))
                }
            }
            appendChapters(null)
            volumes.keys.forEach(::appendChapters)
        }
        tabs.addTab("大纲条目", section("outlines", "大纲", outlineRows, listOf(read, protect),
            "未勾选读取的条目不会发送。只读保护优先于分类的修改权限。",
            categories.associateWith(::outlineCategory), allOutlines))
        tabs.addTab("分类权限", section("categories", "分类", categories.map { ScopeRow(it, outlineCategory(it)) },
            listOf(modify, add), "修改只适用于已读取的条目。允许新增的分类可独立选择。", extra = lightning))
        tabs.addTab("章节与分卷", section("sources", "资料", sources, listOf(text, summary, volume),
            "选择分卷后可批量勾选本卷资料。空白内容不可选，梗概仅作参考。", mapOf("" to "未分卷") + volumes))
        val included = reference.without(excluded)
        val stale = (included.outlines - outlines).size + (included.contents - text.allowed).size +
            (included.summaries - summary.allowed).size + (included.volumeSummaries - volume.allowed).size
        add(panel(4).apply {
            add(count)
            if (hasExcluded) add(label("仅登记的资料不会发送。如需使用，请先在自动模式的已选资料中修改。", 13), BorderLayout.NORTH)
            if (stale > 0) add(label("有 $stale 项原选择已删除或为空，保存时将移除，请核对范围。", 13, palette.warning), BorderLayout.SOUTH)
        }, BorderLayout.NORTH)
        add(tabs)
        updateCount()
    }

    fun selection(): Pair<AssistantContext, RevisionAccess> = AssistantContext(
        summaries = summary.selected.toSet(), contents = text.selected.toSet(), outlines = read.saved().orEmpty(),
        volumeSummaries = volume.selected.toSet()
    ) to RevisionAccess(!read.unrestricted, modify.saved(), add.saved(), lightning.isSelected, protect.selected + hiddenProtection)

    private fun updateCount() {
        allOutlines.isSelected = read.unrestricted
        val writable = book.outlines.count { it.id in read.selected && it.id !in protect.selected &&
            it.category in modify.selected && (!lightning.isSelected || it.updatable) }
        val sources = text.selected.size + summary.selected.size + volume.selected.size
        count.text = "读 ${read.selected.size} 条 · 可改 $writable 条 · 可新增至 ${add.selected.size} 类 · " +
            if (read.selected.isEmpty() && sources == 0) "发送前请添加原文附件或勾选资料"
            else "正文 ${text.selected.size} 章 · 章梗概 ${summary.selected.size} 份 · 卷梗概 ${volume.selected.size} 份"
    }

    private fun section(
        key: String, title: String, rows: List<ScopeRow>, columns: List<ScopeColumn>, hint: String,
        groups: Map<String, String> = emptyMap(), extra: JCheckBox? = null
    ): JPanel {
        var visible = rows
        val bulk = columns.map { column -> JCheckBox("全选${column.title}") }
        fun sync() {
            columns.forEachIndexed { index, column ->
                val choices = visible.filter { it.id in column.allowed }
                bulk[index].isEnabled = choices.isNotEmpty()
                bulk[index].isSelected = choices.isNotEmpty() && choices.all { it.id in column.selected }
            }
            updateCount()
        }
        val model = object : AbstractTableModel() {
            override fun getRowCount() = visible.size
            override fun getColumnCount() = columns.size + 1
            override fun getColumnName(i: Int) = if (i == 0) title else columns[i - 1].title
            override fun getColumnClass(i: Int) = if (i == 0) String::class.java else Boolean::class.javaObjectType
            override fun isCellEditable(r: Int, c: Int) = c > 0 && visible[r].id in columns[c - 1].allowed
            override fun getValueAt(r: Int, c: Int): Any? = when {
                c == 0 -> visible[r].caption
                isCellEditable(r, c) -> visible[r].id in columns[c - 1].selected
                else -> null
            }
            override fun setValueAt(value: Any?, r: Int, c: Int) {
                if (!isCellEditable(r, c)) return
                columns[c - 1].mark(visible[r].id, value == true)
                fireTableCellUpdated(r, c)
                sync()
            }
        }
        val plain = DefaultTableCellRenderer().apply { putClientProperty("html.disable", true) }
        val table = object : JTable(model) {
            override fun getCellRenderer(r: Int, c: Int) = if (isCellEditable(r, c)) super.getCellRenderer(r, c) else plain
            override fun getToolTipText(event: MouseEvent) = visible.getOrNull(rowAtPoint(event.point))?.caption?.let { "资料 · $it" }
        }.apply {
            name = "revision.scope.$key"
            accessibleContext.accessibleName = title
            tableHeader.reorderingAllowed = false
            rowHeight = 34
            setShowGrid(false)
            for (i in columns.indices) columnModel.getColumn(i + 1).apply { maxWidth = 96; preferredWidth = 88 }
        }
        val actions = flow(6)
        bulk.forEachIndexed { index, check ->
            actions.add(check)
            check.name = "revision.scope.$key.all.$index"
            check.addActionListener {
                visible.forEach { columns[index].mark(it.id, check.isSelected) }
                model.fireTableDataChanged()
                sync()
            }
        }
        if (extra === allOutlines) allOutlines.addActionListener {
            read.unrestricted = allOutlines.isSelected
            read.selected.clear()
            if (read.unrestricted) read.selected.addAll(outlines)
            model.fireTableDataChanged()
            sync()
        }
        val toolbar = panel(6).apply {
            add(actions, BorderLayout.EAST)
            if (groups.isNotEmpty()) {
                val grouped = rows.groupBy { it.group }
                val ids = groups.keys.filter { it in grouped }
                val labels = listOf(if (key == "outlines") "全部分类" else "全部章节与分卷") + ids.map { groups.getValue(it) }
                add(JComboBox(labels.toTypedArray()).apply {
                    name = "revision.scope.$key.filter"
                    renderer = DefaultListCellRenderer().apply { putClientProperty("html.disable", true) }
                    addActionListener {
                        visible = ids.getOrNull(selectedIndex - 1)?.let { grouped.getValue(it) } ?: rows
                        model.fireTableDataChanged()
                        sync()
                    }
                })
            }
            if (extra != null) add(extra, BorderLayout.SOUTH)
        }
        sync()
        return panel(8).apply {
            border = pad(12, 8, 8, 8)
            add(toolbar, BorderLayout.NORTH)
            add(if (rows.isEmpty()) label("暂无可选$title", 14).apply { horizontalAlignment = SwingConstants.CENTER } else scroll(table))
            add(label(hint, 13), BorderLayout.SOUTH)
        }
    }
}
