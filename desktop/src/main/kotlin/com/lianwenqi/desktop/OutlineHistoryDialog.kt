package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.area
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.desktop.EditorUi.scroll
import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftOutline
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.FlowLayout
import javax.swing.*
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeModel
import javax.swing.tree.TreePath
import javax.swing.tree.TreeSelectionModel

internal fun DraftOutline.preview(): String = buildString {
    val entry = EditorOutlineFields(this@preview)
    append("【${outlineCategory(category)}】${entry.title}")
    if (tag.isNotBlank()) append(" · $tag")
    if (pinned) append(" · 常驻")
    if (updatable) append(" · 可更新")
    appendLine()
    for ((name, value) in entry.fields) appendLine("$name　$value")
}

internal fun OutlineSnapshot.previewComparedTo(other: OutlineSnapshot?, reference: String = "当前"): String = buildString {
    if (other == null) {
        if (items.isEmpty()) appendLine("当前大纲为空。")
        items.forEach { appendLine(it.preview()) }
        return@buildString
    }
    if (this@previewComparedTo == other) {
        append("与${reference}大纲一致。")
        return@buildString
    }
    val before = other.items.associateBy { it.id }
    val after = items.associateBy { it.id }
    if (categories != other.categories || templates != other.templates) appendLine("分类顺序或字段模板有变化。\n")
    for (item in items) {
        val old = before[item.id]
        if (old == item) continue
        if (old == null) appendLine("仅所选大纲有")
        else {
            appendLine("${reference}大纲 · 排序 ${old.order + 1}")
            appendLine(old.preview())
            appendLine("所选大纲 · 排序 ${item.order + 1}")
        }
        appendLine(item.preview())
    }
    for (item in other.items) if (item.id !in after) {
        appendLine("仅${reference}大纲有")
        appendLine(item.preview())
    }
}

private fun chooseAdditions(parent: Component, original: OutlineSnapshot, source: OutlineSnapshot,
                            save: (OutlineSnapshot) -> Unit) {
    val changes = original.additionsFrom(source)
    if (changes.isEmpty()) {
        JOptionPane.showMessageDialog(dialogOwner(parent), "没有可补入的新条目或已变化的非空字段。")
        return
    }
    val list = JPanel().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS); background = palette.card }
    val details = area("字段详情", 7).apply { isEditable = false }
    val checks = changes.map { change ->
        val item = change.item
        val action = if (change.before == null) "新增" else "修改"
        val detail = if (change.kind == OutlineAddition.Kind.NEW) "新增条目" else "$action · ${change.label}　${change.after.take(24)}"
        val caption = "${item.title.take(20)} · $detail"
        val check = JCheckBox().apply {
            putClientProperty("html.disable", true)
            text = caption
            isOpaque = false
            font = EditorUi.font(14)
            alignmentX = Component.LEFT_ALIGNMENT
            fun preview() {
                details.text = buildString {
                    appendLine("${item.title} · ${change.label}")
                    if (change.before != null) appendLine("原始内容\n${change.before}\n")
                    append("待补入内容\n${change.after.ifBlank { "（空）" }}")
                }
                details.caretPosition = 0
            }
            addActionListener { preview() }
            if (list.componentCount == 0) preview()
        }
        list.add(check)
        check
    }
    shelfDialog(parent, "选择补入原始大纲的内容", panel(10).apply {
        preferredSize = Dimension(540, 390)
        add(label("勾选可预览。替换字段会覆盖原值，未勾选的内容保持不变。", 13), BorderLayout.NORTH)
        add(scroll(list))
        add(scroll(details), BorderLayout.SOUTH)
    }, "补入所选") {
        val selected = changes.filterIndexed { index, _ -> checks[index].isSelected }
        require(selected.isNotEmpty()) { "请至少选择一项。" }
        save(original.merge(selected, source))
    }
}

private data class HistoryRow(val text: String, val source: OutlineSource? = null) {
    override fun toString() = text
}

internal fun outlineHistoryDialog(parent: Component, data: ShelfData, book: BookDraft,
                                  restore: (OutlineSnapshot, ShelfMeta) -> Unit) {
    showDetailDialog(parent, "大纲版本", "detail.outlineHistory", 824) { available, close ->
        DetailCard(close).apply {
            border = pad(20, 20, 18, 20)
            preferredSize = Dimension(available.width, 586)
            var meta = data.meta(book.id)
            var picked: OutlineSource? = null
            val tip = label("", 12)
            val title = label("", 14, palette.ink, true)
            val compare = JCheckBox("仅看差异").apply { isOpaque = false }
            val preview = area("所选版本大纲", 12).apply {
                name = "versions.preview"
                isEditable = false
                border = pad(8, 10, 10, 10)
            }
            val tree = JTree().apply {
                name = "versions.tree"
                isRootVisible = false
                showsRootHandles = true
                toggleClickCount = 1
                rowHeight = 32
                font = EditorUi.font(13)
                background = palette.page
                selectionModel.selectionMode = TreeSelectionModel.SINGLE_TREE_SELECTION
            }
            initialFocus = tree
            fun reload(select: OutlineSource? = null) {
                val choices = book.outlineSources(meta)
                val root = DefaultMutableTreeNode()
                var path: TreePath? = null
                fun child(node: DefaultMutableTreeNode, source: OutlineSource, title: String) {
                    val item = DefaultMutableTreeNode(HistoryRow(title, source))
                    node.add(item)
                    if (source == (select ?: choices.first())) path = TreePath(item.path)
                }
                choices.filter { it.version == null }.forEach { child(root, it, it.toString()) }
                val groups = choices.filter { it.version != null }.groupBy { it.version?.volumeId to it.version?.revisionBackup }
                for ((key, group) in groups) {
                    val (id, revision) = key
                    val name = when {
                        revision == true -> "计划模式"
                        id == null -> "手动保存"
                        else -> "卷压缩 · ${group.first().version?.title?.take(18)}"
                    }
                    val folder = DefaultMutableTreeNode(HistoryRow("$name（${group.size}）"))
                    root.add(folder)
                    group.forEachIndexed { index, source ->
                        val short = if (id == null) source.version!!.title.take(10) else source.toString().substringAfterLast(" · ")
                        child(folder, source, "${group.size - index} · $short")
                    }
                }
                tip.text = if (meta.outlineHistory.original == null)
                    "尚未保留原始大纲。可选定一份大纲设为原始，已有书稿无法自动找回早期设定。"
                else "写作和 AI 使用当前大纲。卷压缩更新后和计划模式写入前会自动保存版本。"
                tree.model = DefaultTreeModel(root)
                tree.selectionPath = path
                path?.let { tree.scrollPathToVisible(it) }
            }
            fun save(history: OutlineHistory, selected: OutlineSource?) {
                data.editOutlineHistory(book, meta, history)
                meta = data.meta(book.id)
                reload(selected)
            }
            fun confirm(message: String) = JOptionPane.showConfirmDialog(dialogOwner(tree), message, "大纲版本",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION
            val manual = shelfButton("保存当前版本", Mark.SAVE) {
                val field = EditorUi.input("版本名称").apply { columns = 22 }
                shelfDialog(tree, "保存当前大纲为历史版本", field, "保存", field) {
                    val old = meta.outlineHistory
                    val history = old.saveManual(book.outlineSnapshot(meta), field.text)
                    require(history != old) { "大纲没有变化，未新增版本。" }
                    val latest = history.versions.last()
                    save(history, OutlineSource(latest.snapshot, version = latest))
                }
            }.apply { isEnabled = book.outlines.isNotEmpty() }
            val remove = shelfButton("删除版本", Mark.TRASH, Tone.DANGER) {
                val source = picked ?: return@shelfButton
                val version = source.version ?: return@shelfButton
                if (confirmDeletion(tree, "历史版本", source.toString(), "仅删除这条历史，原始大纲、当前大纲、正文和梗概均保留。")) {
                    shelfAction(tree) { save(meta.outlineHistory.delete(version.id), null) }
                }
            }.apply { name = "versions.delete" }
            val replace = shelfButton("设为原始") {
                val source = picked ?: return@shelfButton
                val action = if (meta.outlineHistory.original == null) "保存为原始大纲" else "覆盖原始大纲"
                if (confirm("用「$source」$action？当前大纲、正文和历史版本保持不变。")) shelfAction(tree) {
                    save(meta.outlineHistory.copy(original = source.snapshot, awaitingFirstBody = false), OutlineSource(source.snapshot, original = true))
                }
            }
            val merge = shelfButton("补入原始", Mark.MERGE) {
                val source = picked ?: return@shelfButton
                val original = meta.outlineHistory.original ?: return@shelfButton
                chooseAdditions(tree, original, source.snapshot) { merged ->
                    save(meta.outlineHistory.copy(original = merged), OutlineSource(merged, original = true))
                }
            }
            val duplicate = shelfButton("复制为新书", Mark.BOOK) {
                val source = picked ?: return@shelfButton
                shelfAction(tree) {
                    copyBook(tree, data, book, source)?.let { JOptionPane.showMessageDialog(dialogOwner(tree), "已创建《${it.title}》。") }
                }
            }
            val apply = shelfButton("恢复为当前", Mark.UNDO, Tone.PRIMARY) {
                val source = picked ?: return@shelfButton
                if (confirm("用「$source」覆盖当前大纲、分类和字段模板？\n正文、梗概和会话将保留。要保留当前设定，请先保存当前版本。")) {
                    shelfAction(tree) {
                        val latest = data.meta(book.id)
                        check(latest.outlineHistory == meta.outlineHistory && book.outlineSnapshot(latest) == book.outlineSnapshot(meta)) {
                            "大纲已变化，请重新打开。"
                        }
                        restore(source.snapshot, latest)
                        close()
                    }
                }
            }
            fun refresh() {
                val source = picked
                val original = meta.outlineHistory.original
                val current = book.outlineSnapshot(meta)
                val reference = if (source?.current == true) original else current
                val other = if (source?.current == true) "原始" else "当前"
                compare.text = "与${other}对比"
                compare.isEnabled = source != null && reference != null
                if (!compare.isEnabled) compare.isSelected = false
                title.text = source?.let { "$it · ${it.snapshot.items.size} 条" } ?: "展开并选择一个版本"
                title.toolTipText = title.text
                preview.text = source?.snapshot?.previewComparedTo(reference.takeIf { compare.isSelected }, other).orEmpty()
                preview.caretPosition = 0
                remove.isEnabled = source?.version != null
                replace.isEnabled = source != null && source.snapshot != original && source.snapshot.hasContent()
                merge.isEnabled = replace.isEnabled && original != null
                apply.isEnabled = source != null && source.snapshot != current
                duplicate.isEnabled = source != null
            }
            tree.addTreeSelectionListener {
                val node = tree.lastSelectedPathComponent as? DefaultMutableTreeNode
                picked = (node?.userObject as? HistoryRow)?.source
                refresh()
            }
            compare.addActionListener { refresh() }
            cancel.text = "关闭"
            add(panel(10).apply {
                add(label("大纲版本", 21, palette.ink, true))
                add(flow(6, FlowLayout.RIGHT).apply { add(manual); add(cancel) }, BorderLayout.EAST)
                add(tip, BorderLayout.SOUTH)
            }, BorderLayout.NORTH)
            add(panel(14).apply {
                border = pad(14, 0, 14, 0)
                add(scroll(tree).apply {
                    preferredSize = Dimension(minOf(248, available.width / 3), 320)
                    horizontalScrollBarPolicy = JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED
                }, BorderLayout.WEST)
                add(panel(6).apply {
                    add(panel().apply { add(title); add(compare, BorderLayout.EAST) }, BorderLayout.NORTH)
                    add(scroll(preview))
                })
            })
            add(panel(4).apply {
                add(remove, BorderLayout.WEST)
                add(flow(4, FlowLayout.RIGHT).apply { add(replace); add(merge); add(duplicate); add(apply) })
            }, BorderLayout.SOUTH)
            reload()
        }
    }
}
