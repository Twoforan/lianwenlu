package com.lianwenqi.desktop

import com.lianwenqi.app.agent.revision.*
import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.encodeOutlineFields
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.desktop.EditorUi.area
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.desktop.EditorUi.scroll
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.GridLayout
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.*

internal fun showRevisionReview(
    parent: Component, input: RevisionInput, sources: List<RevisionSource>, review: Review,
    selection: Selection?, remember: (Selection) -> Unit, preview: (Approval) -> WriteSet,
    save: (Review) -> Unit, commit: (Approval, WriteSet) -> Review, undone: Set<String> = emptySet(),
    undo: ((String) -> Unit)? = null
) = showDetailDialog(parent, "大纲变更清单", "revision.review", 1000) { available, close ->
    DetailCard(close).apply {
        preferredSize = available
        border = pad(16, 22, 20, 22)
        val body = DesktopRevisionReview(input, sources, review, selection, remember, preview, save, commit, undone, undo)
        initialFocus = body.list
        cancel.text = "关闭"
        add(panel(12).apply {
            add(label("大纲变更清单", 21, palette.ink, true), BorderLayout.WEST)
            add(label("《${input.bookTitle}》 · ${input.modelName}", 14))
            add(cancel, BorderLayout.EAST)
        }, BorderLayout.NORTH)
        add(body)
    }
}

/** Changing a proposal invalidates all approvals for the old revision. */
internal fun Review.reviseProposal(input: RevisionInput, index: Int, edited: OutlineItem? = null, primary: Long? = null): Review {
    require(index in pending) { "这组建议已处理，请重新打开清单。" }
    val old = proposals[index]
    val next = copy(revision = revision + 1)
    val replacement = when {
        primary != null -> {
            require(old.before.size > 1 && old.before.any { it.id == primary }) { "请选择原合并组中的主项。" }
            // Rebuild the unmerged proposal to avoid carrying aliases across repeated changes of primary.
            val raw = RevisionEdits.review(input, listOf(RevisionResponse(1, old.ops, emptyList())),
                old.before, mergeSources = false).proposals.single()
            RevisionEdits.merge(raw, primary)
        }
        edited != null -> {
            require(old.result.archivedTo == null && edited.id == old.result.id && edited.bookId == input.scope.bookId)
            val title = edited.title.trim()
            require(title.length in 1..200) { "请填写 1 至 200 个字符的显示标签。" }
            val fields = edited.revisionFields().filterNot { it.first == OUTLINE_HEAD_LABEL }.toMutableList()
            val original = old.before.find { it.id == old.result.id }?.title
            if (original != null && original != title && ("别名" to original) !in fields) fields += "别名" to original
            if (old.before.isEmpty()) require(fields.any { it.second.isNotBlank() }) { "请填写新增条目的内容。" }
            val content = encodeOutlineFields(listOf(OUTLINE_HEAD_LABEL to title) + fields)
            require(content.length <= 300_000) { "条目内容超过 30 万字符。" }
            old.copy(result = old.result.copy(title = title, content = content), risk = true)
        }
        else -> return next.copy(rejected = rejected + index)
    }
    return next.copy(proposals = proposals.toMutableList().apply { set(index, replacement) })
}

private fun OutlineItem.describe() = buildString {
    append("【${outlineCategory(category)}】$title")
    if (id != 0L) append("  #$id")
    if (tag.isNotBlank()) append(" · $tag")
    if (pinned) append(" · 常驻")
    if (updatable) append(" · 可更新")
    revisionFields().filterNot { it.first == OUTLINE_HEAD_LABEL }.forEach { (name, value) -> append("\n$name　$value") }
}

private fun Proposal.originals() = before.joinToString("\n\n") {
    when {
        result.archivedTo != null || it.id != result.id -> "将归档 · "
        before.size > 1 -> "保留主项 · "
        else -> ""
    } + it.describe()
}.ifBlank { "新增条目" }

private fun Proposal.proposed() = when {
    result.archivedTo != null -> "移入回收站，可在本书写入记录中恢复。"
    anchor != null -> result.describe() + "\n\n移动至 #$anchor 之后"
    before.any { it.id == result.id && it.category != result.category } -> result.describe() + "\n\n移动至目标分类末尾"
    else -> result.describe()
}

private fun readingPane(name: String, value: String, rows: Int = 6) = scroll(area(name, rows).apply {
    this.name = name
    isEditable = false
    background = palette.page
    border = pad(9, 10, 9, 10)
    text = value
    caretPosition = 0
})

private fun confirmReview(parent: Component, title: String, detail: String) = JOptionPane.showOptionDialog(
    dialogOwner(parent), readingPane("核对操作", detail).apply {
        preferredSize = Dimension(450, if (detail.length > 110 || detail.count { it == '\n' } > 3) 250 else 105)
    }, title, JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, arrayOf("确认", "取消"), "取消") == 0

/** Build comparison panes only for the selected row, even for reviews with thousands of items. */
internal class DesktopRevisionReview(
    private val input: RevisionInput, private val sources: List<RevisionSource>, initial: Review,
    selection: Selection?, private val remember: (Selection) -> Unit, private val preview: (Approval) -> WriteSet,
    private val save: (Review) -> Unit, private val commit: (Approval, WriteSet) -> Review,
    undone: Set<String> = emptySet(), private val undo: ((String) -> Unit)? = null,
    private val confirm: (Component, String, String) -> Boolean = ::confirmReview
) : JPanel(BorderLayout(12, 10)) {
    private enum class Kind { PROPOSAL, DISPUTE, RECEIPT, DECISION }
    private data class Row(val kind: Kind, val index: Int, val title: String)
    private var review = initial
    private val reversed = undone.toMutableSet()
    private val originals = input.items.associateBy { it.id }
    private val batch = input.policy in setOf(AgentWritePolicy.BATCH_CONFIRM.name, AgentWritePolicy.AUTO_ALLOW_NORMAL.name)
    private var low = lowRisk()
    private var choice = selection?.takeIf {
        it.revision == review.revision && review.pending.toSet().containsAll(it.selected) && it.selected.containsAll(it.explicit) &&
            it.selected.all { i -> i in it.explicit || batch && i in low }
    } ?: defaultSelection()
    private fun lowRisk() = review.pending.filterNot { review.proposals[it].risk }.toSet()
    private fun defaultSelection() = Selection(review.revision,
        if (input.policy == AgentWritePolicy.AUTO_ALLOW_NORMAL.name) low else emptySet(), emptySet())

    private val summary = label("", 14, palette.ink, true)
    private val filter = JComboBox<String>().apply { name = "revision.filter" }
    private val details = panel(8)
    private val status = label("", 13)
    private val all = JCheckBox().apply { name = "revision.all"; isOpaque = false }
    private val discard = shelfButton("放弃剩余草案", tone = Tone.DANGER) {
        if (confirm(this, "放弃剩余草案？", "未写入的建议和争议将停止审核，已写入的内容保持不变。")) {
            shelfAction(this) { update(review.copy(discarded = true, revision = review.revision + 1)) }
        }
    }.apply { name = "revision.discard" }
    private var plan: WriteSet? = null
    private val submit = StudioButton("确认写入", kind = StudioButtonKind.PRIMARY, height = 38, bold = true) {
        shelfAction(this) { submitSelection() }
    }.apply { name = "revision.commit" }
    private val rows = JList<Row>().apply {
        name = "revision.rows"
        selectionMode = ListSelectionModel.SINGLE_SELECTION
        fixedCellHeight = 38
        fixedCellWidth = 230
        val check = JCheckBox().apply { isOpaque = true; putClientProperty("html.disable", true) }
        val note = label("").apply { isOpaque = true; border = pad(0, 8, 0, 8) }
        cellRenderer = ListCellRenderer { _, row, _, focused, _ ->
            val cell = if (row.kind == Kind.PROPOSAL) check.apply {
                isSelected = row.index in choice.selected
                text = row.title
            } else note.apply { text = row.title }
            cell.background = if (focused) palette.soft else palette.card
            cell.foreground = when {
                row.kind == Kind.DISPUTE -> palette.danger
                focused -> palette.link
                else -> palette.ink
            }
            cell
        }
        addListSelectionListener { if (!it.valueIsAdjusting) showDetails() }
        addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(e) && e.clickCount == 1 && e.x < 26 && selectedIndex >= 0 &&
                    getCellBounds(selectedIndex, selectedIndex).contains(e.point)) toggle()
            }
        })
        registerKeyboardAction({ toggle() }, KeyStroke.getKeyStroke("SPACE"), WHEN_FOCUSED)
    }
    val list: JList<*> get() = rows

    init {
        isOpaque = false
        add(summary, BorderLayout.NORTH)
        add(panel(8).apply {
            preferredSize = Dimension(256, 280)
            add(filter, BorderLayout.NORTH)
            add(scroll(rows))
            add(label("勾选左侧方框，或按空格键选择", 12), BorderLayout.SOUTH)
        }, BorderLayout.WEST)
        add(details)
        add(panel(8).apply {
            add(status, BorderLayout.NORTH)
            add(all, BorderLayout.WEST)
            add(flow(6, FlowLayout.RIGHT).apply { add(discard); add(submit) }, BorderLayout.EAST)
        }, BorderLayout.SOUTH)
        all.addActionListener {
            if (batch) {
                val selected = if (all.isSelected) choice.selected + low else choice.selected - low
                changeSelection(choice.copy(selected = selected, explicit = choice.explicit intersect selected))
            }
        }
        filter.addActionListener { loadRows() }
        refresh()
    }

    private fun refresh(receipt: Boolean = false) {
        val pending = review.pending.map(review.proposals::get)
        summary.text = "${review.statusAfterUndo(reversed)}　·　${input.items.size} 条大纲　·　${input.sources.size} 份资料　·　待审 ${pending.size} 组　·　争议 ${review.conflicts.size} 项"
        val filters = listOf("全部", "高风险", "争议", "审核记录") + pending.map { "操作 · ${it.label}" } +
            pending.map { "分类 · ${outlineCategory(it.result.category)}" }
        filter.model = DefaultComboBoxModel(filters.distinct().toTypedArray())
        loadRows()
        if (receipt) rows.selectedIndex = (0 until rows.model.size).lastOrNull { rows.model.getElementAt(it).kind == Kind.RECEIPT } ?: 0
        discard.isVisible = !review.discarded && (pending.isNotEmpty() || review.conflicts.isNotEmpty())
        all.isVisible = batch && low.isNotEmpty()
        all.text = "选中全部普通项（${low.size}）"
        submit.isVisible = pending.isNotEmpty()
        recalculate()
    }

    private fun loadRows() {
        val selected = filter.selectedItem
        val visible = buildList {
            for (i in review.pending) {
                val p = review.proposals[i]
                if (selected == "全部" || selected == "高风险" && p.risk || selected == "操作 · ${p.label}" ||
                    selected == "分类 · ${outlineCategory(p.result.category)}") {
                    add(Row(Kind.PROPOSAL, i, (if (p.risk) "需确认 · " else "") + "${p.label} · ${p.result.title}"))
                }
            }
            if (selected == "全部" || selected == "争议") review.conflicts.forEachIndexed { i, c ->
                add(Row(Kind.DISPUTE, i, "争议 · ${c.reason.take(40)}"))
            }
            if (selected == "全部" || selected == "审核记录") {
                review.receipts.forEachIndexed { i, _ ->
                    val state = if (review.commits.getOrNull(i) in reversed) "已撤销" else "已写入"
                    add(Row(Kind.RECEIPT, i, "第 ${i + 1} 批 · $state"))
                }
                review.decisions.forEachIndexed { i, text -> add(Row(Kind.DECISION, i, "争议处理 · ${text.take(40)}")) }
                review.rejected.sorted().forEach { i -> add(Row(Kind.DECISION, -1 - i, "保留原文 · ${review.proposals[i].result.title}")) }
            }
        }
        rows.setListData(visible.toTypedArray())
        if (visible.isNotEmpty()) rows.selectedIndex = 0 else showDetails()
    }

    private fun showDetails() {
        details.removeAll()
        val row = rows.selectedValue
        val actions = flow(4)
        fun action(text: String, run: () -> Unit) = actions.add(shelfButton(text, height = 32) { shelfAction(this, run) })
        fun compare(reason: String, left: String, right: String, evidence: List<String>) {
            details.add(readingPane("变更依据", reason, 3), BorderLayout.NORTH)
            details.add(JPanel(GridLayout(1, 2, 10, 0)).apply {
                isOpaque = false
                add(panel(4).apply { add(label("原大纲", 14, palette.ink, true), BorderLayout.NORTH); add(readingPane("原大纲", left)) })
                add(panel(4).apply { add(label("建议", 14, palette.link, true), BorderLayout.NORTH); add(readingPane("建议", right)) })
            })
            val links = JComboBox(evidence.toTypedArray()).apply { name = "revision.evidence" }
            details.add(panel(6).apply {
                add(panel(6).apply {
                    add(links)
                    add(shelfButton("查看证据", height = 32) {
                        shelfAction(details) { showEvidence(details, originals, input, sources, evidence[links.selectedIndex]) }
                    }, BorderLayout.EAST)
                }, BorderLayout.NORTH)
                add(actions)
            }, BorderLayout.SOUTH)
        }
        when (row?.kind) {
            Kind.PROPOSAL -> {
                val p = review.proposals[row.index]
                val reason = (p.ops.map { it.reason } + p.warning).filter { it.isNotBlank() }.joinToString("\n")
                compare((if (p.risk) "需单独确认 · " else "") + reason, p.originals(), p.proposed(), p.evidence)
                if (p.result.archivedTo == null) action("编辑建议") {
                    editSuggestion(details, p.result) { update(review.reviseProposal(input, row.index, edited = it)) }
                }
                if (p.before.size > 1) action("更换保留主项") {
                    choose(details, "重新合并将清除这组手动编辑", p.before.filterNot { it.id == p.result.id },
                        { "#${it.id} · ${it.title}" }) { update(review.reviseProposal(input, row.index, primary = it.id)) }
                }
                action("保留原文") { update(review.reviseProposal(input, row.index)) }
            }
            Kind.DISPUTE -> {
                val c = review.conflicts[row.index]
                val candidates = c.candidateIds.map(originals::getValue)
                compare("争议 · ${c.reason}", candidates.joinToString("\n\n") { it.describe() }.ifBlank { "没有可修改的候选条目" },
                    "默认保留原文。人工修改或另建条目后，请重新审核。", c.evidence)
                if (!review.discarded) {
                    fun resolve(item: OutlineItem?) = update(RevisionEdits.resolve(input, review, row.index, item))
                    val editable = candidates.filter(input::editable)
                    if (editable.isNotEmpty()) action("人工修改") {
                        choose(details, "选择待修改的条目", editable, { "#${it.id} · ${it.title}" }) { editSuggestion(details, it, ::resolve) }
                    }
                    if (input.additions.isNotEmpty()) action("另建条目") {
                        choose(details, "选择允许新增的分类", input.additions, { "分类 · ${outlineCategory(it)}" }) {
                            editSuggestion(details, OutlineItem(bookId = input.scope.bookId, category = it, title = "", content = "", updatedAt = 0), ::resolve)
                        }
                    }
                    action("保留原文") { resolve(null) }
                }
            }
            Kind.RECEIPT -> {
                val key = review.commits.getOrNull(row.index)
                val hint = if (key in reversed) "本批已撤销" else "在自动化的「写入记录与回收站」中可核对历史和还原归档。"
                details.add(readingPane("写入回执", review.receipts[row.index] + "\n\n" + hint))
                if (key != null && key !in reversed && undo != null) {
                    action("撤销本次更新") {
                        if (confirm(this, "撤销本次更新？", "撤销前会保存独立版本。已手动修改的条目不会被覆盖。")) {
                            undo.invoke(key)
                            reversed += key
                            refresh(receipt = true)
                        }
                    }
                    details.add(actions, BorderLayout.SOUTH)
                }
            }
            Kind.DECISION -> details.add(readingPane("审核记录", if (row.index < 0) row.title else review.decisions[row.index]))
            null -> details.add(label(if (filter.selectedItem == "全部") review.status else "没有符合条件的记录"))
        }
        details.revalidate()
        details.repaint()
    }

    private fun toggle() {
        val row = rows.selectedValue?.takeIf { it.kind == Kind.PROPOSAL } ?: return
        val i = row.index
        val p = review.proposals[i]
        if (i in choice.selected) {
            changeSelection(choice.copy(selected = choice.selected - i, explicit = choice.explicit - i))
        } else if (!p.risk || confirm(this, "单独确认这组变更", "${p.label} · 涉及 ${p.before.size} 个原条目，归档 ${p.archived.size} 条。\n\n" +
                "原大纲\n${p.originals()}\n\n建议\n${p.proposed()}\n${p.warning}")) {
            changeSelection(choice.copy(selected = choice.selected + i, explicit = choice.explicit + i))
        }
    }

    private fun update(next: Review, receipt: Boolean = false) {
        if (!receipt) save(next)
        review = next
        low = lowRisk()
        choice = defaultSelection()
        refresh(receipt)
    }

    private fun changeSelection(next: Selection) {
        shelfAction(this) {
            remember(next)
            choice = next
        }
        recalculate()
    }

    private fun approval() = Approval(review, choice.selected, choice.explicit)
    private fun recalculate() {
        rows.repaint()
        all.isSelected = choice.selected.containsAll(low)
        status.foreground = palette.muted
        status.text = if (review.pending.isEmpty()) "" else "已选 ${choice.selected.size} 组。只有最终确认后才会写入。"
        plan = if (choice.selected.isEmpty()) null else try { preview(approval()) } catch (e: Exception) {
            status.foreground = palette.danger
            status.text = e.message ?: "请重新核对选中项。"
            null
        }
        submit.text = plan?.let { "确认写入 ${it.after.size + it.adds.size} 条 · 归档 ${it.after.count { row -> row.archivedTo != null }} 条" }
            ?: if (choice.selected.isEmpty()) "请选择要写入的建议" else "请核对选中项"
        submit.isEnabled = plan != null
        submit.accessibleContext.accessibleName = submit.text
        submit.toolTipText = submit.text
        revalidate()
    }

    private fun submitSelection() {
        val expected = plan ?: return
        val approved = approval()
        val direct = approved.selected.flatMap { review.proposals[it].before }.mapTo(mutableSetOf()) { it.id }
        val reordered = expected.after.filterNot { it.id in direct }
        val message = buildString {
            appendLine("将写入《${input.bookTitle}》，写入前会保存独立的大纲版本。")
            if (expected.after.any { it.archivedTo != null }) appendLine("有归档条目期间，本书将暂停局域网同步。")
            if (reordered.isNotEmpty()) appendLine("同时调整以下条目的顺序\n" + reordered.joinToString { it.title })
            appendLine("\n本次选中的 ${approved.selected.size} 组建议")
            approved.selected.sorted().forEach { i ->
                val p = review.proposals[i]
                appendLine("${p.label} · ${outlineCategory(p.result.category)} / ${p.result.title}")
            }
        }
        if (confirm(this, submit.text, message)) update(commit(approved, expected), receipt = true)
    }
}

private fun <T> choose(parent: Component, title: String, options: List<T>, label: (T) -> String, pick: (T) -> Unit) {
    val box = JComboBox(options.map(label).toTypedArray()).apply { preferredSize = Dimension(360, 36) }
    if (JOptionPane.showConfirmDialog(dialogOwner(parent), box, title, JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) pick(options[box.selectedIndex])
}

private fun editSuggestion(parent: Component, row: OutlineItem, save: (OutlineItem) -> Unit) {
    val title = EditorUi.input(OUTLINE_HEAD_LABEL, row.title)
    val fields = StudioStack(12)
    val rows = mutableListOf<Pair<JTextField, JTextArea>>()
    fun field(name: String, value: String) {
        val key = EditorUi.input("字段名", name)
        val text = area("字段内容", 3).apply { this.text = value; caretPosition = 0 }
        val pair = key to text
        rows += pair
        val card = panel(4)
        card.add(panel(4).apply {
            add(key)
            add(shelfButton("移除字段", tone = Tone.DANGER, height = 32) {
                rows.remove(pair)
                fields.remove(card)
                fields.revalidate()
                fields.repaint()
            }, BorderLayout.EAST)
        }, BorderLayout.NORTH)
        card.add(scroll(text).apply { preferredSize = Dimension(380, 76) })
        fields.add(card)
        fields.revalidate()
    }
    val existing = row.revisionFields().filterNot { it.first == OUTLINE_HEAD_LABEL }
    existing.ifEmpty { listOf("内容" to "") }.forEach { (key, text) -> field(key, text) }
    showStudioSheet(parent, "编辑建议 · 保存后需重新审核", 560, "保存建议", onOk = {
        val heading = title.text.trim()
        require(heading.length in 1..200) { "请填写 1 至 200 个字符的显示标签。" }
        val values = rows.map { (key, text) ->
            val name = key.text.trim()
            require(name.isNotBlank() && name != OUTLINE_HEAD_LABEL) { "请填写字段名，显示标签已单独设置。" }
            name to text.text
        }
        val content = encodeOutlineFields(listOf(OUTLINE_HEAD_LABEL to heading) + values)
        require(content.length <= 300_000) { "条目内容超过 30 万字符。" }
        save(row.copy(title = heading, content = content))
    }) {
        panel(10).apply {
            add(panel(8).apply { add(label(OUTLINE_HEAD_LABEL), BorderLayout.WEST); add(title) }, BorderLayout.NORTH)
            val sheet = StudioScroll.wrap(fields).apply { preferredSize = Dimension(490, 310) }
            add(sheet)
            add(panel(8).apply {
                add(shelfButton("添加字段", Mark.ADD, Tone.ACTIVE) {
                    field("", "")
                    SwingUtilities.invokeLater {
                        sheet.verticalScrollBar.value = sheet.verticalScrollBar.maximum
                        rows.lastOrNull()?.first?.requestFocusInWindow()
                    }
                }, BorderLayout.WEST)
                add(label("分类 · ${outlineCategory(row.category)}"))
            }, BorderLayout.SOUTH)
        }
    }
}

private fun showEvidence(parent: Component, items: Map<Long, OutlineItem>, input: RevisionInput,
                         sources: List<RevisionSource>, key: String) {
    val (name, text, offset) = if (key.startsWith("o")) {
        Triple("原大纲", items.getValue(key.drop(1).toLong()).describe(), 0)
    } else {
        val index = key.substringAfter('s').substringBefore('.').toInt() - 1
        val source = requireNotNull(sources.getOrNull(index)?.takeIf { it.stamp == input.sources.getOrNull(index) }) {
            "原文已变化或无法读取，请重新分析。"
        }
        Triple(source.stamp.label, source.text, key.substringAfterLast('p').toInt())
    }
    showRevisionText(parent, name, text, offset, "证据 $key")
}

internal fun showRevisionText(parent: Component, name: String, text: String, offset: Int, title: String = "原文预览") {
    require(offset in text.indices) { "证据位置已失效。" }
    // Keep the model's UTF-16 offset intact without loading a multi-megabyte novel into a Swing document.
    fun boundary(at: Int): Int {
        val i = at.coerceIn(0, text.length)
        return if (i in 1 until text.length && text[i].isLowSurrogate()) i - 1 else i
    }
    showStudioSheet(parent, title, 680) {
        val location = label("")
        val reader = area("证据原文", 15).apply { isEditable = false }
        var start = offset
        var end = offset
        val previous = shelfButton("上页") {}
        val next = shelfButton("下页") {}
        fun render(from: Int) {
            start = boundary(from)
            end = boundary(start + 1600)
            location.text = "${start + 1}–$end / ${text.length}　·　$name"
            reader.text = text.substring(start, end)
            reader.caretPosition = 0
            previous.isEnabled = start > 0
            next.isEnabled = end < text.length
        }
        previous.addActionListener { render(start - 1600) }
        next.addActionListener { render(end) }
        render(offset)
        panel(8).apply {
            add(location, BorderLayout.NORTH)
            add(scroll(reader))
            add(flow().apply { add(previous); add(shelfButton("返回证据位置") { render(offset) }); add(next) }, BorderLayout.SOUTH)
        }
    }
}
