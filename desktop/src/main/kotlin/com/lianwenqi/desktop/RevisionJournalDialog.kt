package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.area
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.desktop.EditorUi.scroll
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.swing.DefaultListModel
import javax.swing.JList
import javax.swing.JOptionPane
import javax.swing.ListSelectionModel

private class JournalEntry(val caption: String, val details: () -> String, val action: String?, val apply: () -> Unit) {
    override fun toString() = caption
}

internal fun showRevisionJournal(parent: Component, library: Library, bookId: String, changed: () -> Unit) {
    val time = DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault())
    showDetailDialog(parent, "本书写入记录与回收站", "revision.journal", 794) { available, close ->
        DetailCard(close).apply {
            preferredSize = Dimension(available.width, 506)
            border = pad(20, 20, 20, 20)
            val rows = DefaultListModel<JournalEntry>()
            val list = JList(rows).apply {
                name = "revision.history"
                selectionMode = ListSelectionModel.SINGLE_SELECTION
                font = EditorUi.font(14)
                fixedCellHeight = 34
                background = palette.page
            }
            val text = area("写入记录或归档内容", 12).apply { isEditable = false }
            val status = label("", 13)
            fun refresh() {
                val book = requireNotNull(library.shelf().find { it.id == bookId }) { "书籍已不存在。" }
                val journal = library.shelfData.meta(bookId).revisionJournal
                val active = book.outlines.associateBy { it.id }
                rows.clear()
                for (row in journal.archived) {
                    val target = journal.archivedTo[row.id]?.let { active[it] }
                    val label = if (target == null) "回收站" else "合并副本"
                    rows.addElement(JournalEntry("$label · ${row.title.take(25)}", {
                        buildString {
                            if (target != null) appendLine("已合并到「${target.title}」。单独还原会保留主项的合并结果。\n")
                            append(row.preview())
                        }
                    }, "还原条目") { library.restoreRevision(bookId, row.id) })
                }
                for (batch in journal.batches.asReversed()) {
                    val stamp = time.format(Instant.ofEpochMilli(batch.savedAt))
                    val label = if (batch.undone) "已撤销" else "已写入"
                    rows.addElement(JournalEntry("$stamp · $label", {
                        buildString {
                            appendLine("$label · ${batch.title}\n")
                            if (batch.before.isNotEmpty()) {
                                appendLine("写入前")
                                batch.before.forEach { appendLine(it.preview()) }
                            }
                            if (batch.after.isNotEmpty()) {
                                appendLine("写入后")
                                batch.after.forEach { appendLine(it.preview()) }
                            }
                            batch.before.filter { it.id in batch.archivedTo }.forEach { appendLine("已归档 · ${it.title}") }
                        }
                    }, if (batch.undone) null else "撤销本批") { library.undoRevision(bookId, batch.id) })
                }
                status.text = "写入 ${journal.batches.size} 批 · 归档 ${journal.archived.size} 条" +
                    if (journal.archived.isEmpty()) "" else " · 还原全部归档后可同步本书"
                if (rows.isEmpty) text.text = "本书还没有计划模式的写入记录或归档。" else list.selectedIndex = 0
            }
            val apply = shelfButton("撤销本批", Mark.UNDO, Tone.PRIMARY) {
                val item = list.selectedValue ?: return@shelfButton
                val action = item.action ?: return@shelfButton
                val hint = if (action == "撤销本批") "撤销只影响该批条目，新增条目会移入回收站。" else "还原后该条目会重新进入当前大纲。"
                if (JOptionPane.showConfirmDialog(list, "${item.caption}\n$hint\n操作前将自动保存大纲版本，确认继续？", action,
                        JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION) {
                    shelfAction(list) { item.apply(); refresh(); changed() }
                }
            }.apply { isEnabled = false; name = "revision.journal.apply" }
            list.addListSelectionListener {
                val row = list.selectedValue
                apply.isEnabled = row?.action != null
                apply.text = row?.action ?: "撤销本批"
                apply.accessibleContext.accessibleName = apply.text
                apply.toolTipText = apply.text
                text.text = row?.details?.invoke().orEmpty()
                text.caretPosition = 0
            }
            cancel.text = "关闭"
            initialFocus = list
            add(panel(8).apply {
                add(label("本书写入记录与回收站", 20, palette.ink, true))
                add(cancel, BorderLayout.EAST)
            }, BorderLayout.NORTH)
            add(panel(14).apply {
                border = pad(12, 0, 12, 0)
                add(scroll(list).apply { preferredSize = Dimension(minOf(238, available.width / 3), 300) }, BorderLayout.WEST)
                add(scroll(text))
            })
            add(panel(6).apply { add(status); add(apply, BorderLayout.EAST) }, BorderLayout.SOUTH)
            refresh()
        }
    }
}
