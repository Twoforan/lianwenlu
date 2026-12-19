package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftVolume
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GridLayout
import java.awt.Insets
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.SwingConstants

/** Keep filtering and disclosure separate from the references persisted for the book. */
internal class PickerState {
    var search = ""
    var pinned: Boolean? = null
    var category: String? = null
    val expanded = mutableMapOf<String, Boolean>()
}

internal class AssistantPicker(
    private val book: BookDraft,
    private val outlines: Boolean,
    private val state: PickerState,
    private val focusVolume: String?,
    volumeSummaries: Map<String, String>,
    private val selection: () -> AssistantContext,
    private val save: (AssistantContext) -> Unit,
    showFiles: () -> Unit,
    private val editVolume: (DraftVolume, Boolean) -> Unit
) : JPanel(BorderLayout(0, 10)) {
    private val c = sidebarColors()
    private val count = label("", 12, c.dim)
    private val rows = StudioStack()
    private val scroll = StudioScroll.wrap(rows, c.paper)
    private val updates = mutableListOf<() -> Unit>()
    private val searchExpansion = mutableMapOf<String, Boolean>()
    private val expansion get() = if (query.isEmpty()) state.expanded else searchExpansion
    private val chapters = book.chapters.map { it.id }
    private val volumes = book.volumes.map { it.id }.filter { !volumeSummaries[it].isNullOrBlank() }.toSet()
    private val query get() = state.search.trim()

    init {
        background = c.rail
        val title = if (outlines) "选择大纲" else "选择上下文"
        val hint = if (outlines) "搜索大纲标题 / 内容" else "搜索章节标题 / 内容 / 梗概"
        val field = EditorUi.input(hint, state.search).apply {
            name = "assistant.search"
            putClientProperty("JTextField.placeholderText", hint)
            border = pad(0, 0, 0, 0)
            isOpaque = false
            font = StudioFonts.sans(13f)
            onEditorInput {
                state.search = text
                searchExpansion.clear()
                rebuild(resetScroll = true)
            }
        }
        val header = panel(10).apply {
            add(panel(2).apply {
                add(label(title, 17, c.ink, true), BorderLayout.NORTH)
                add(count)
            })
            add(StudioButton("查看文件清单", "summary", StudioButtonKind.TINT, height = 34,
                radius = 10, fontSizePx = 13f, iconSize = 16, action = showFiles), BorderLayout.EAST)
        }
        val search = StudioFieldBox(10, c.paper, c.line).apply {
            layout = BorderLayout(8, 0)
            border = pad(4, 12, 4, 6)
            preferredSize = Dimension(100, 38)
            add(JLabel(StudioIcons.icon("search", 16, c.dim)), BorderLayout.WEST)
            add(field)
            attach(field)
            if (outlines) add(categoryButton(), BorderLayout.EAST)
        }
        add(panel(12).apply {
            add(header, BorderLayout.NORTH)
            add(search)
        }, BorderLayout.NORTH)
        add(StudioCard(12, c.paper, c.line).apply {
            border = pad(6, 4, 8, 4)
            add(scroll)
        })
        rebuild()
    }

    override fun doLayout() {
        val inset = maxOf(18, (width - 620) / 2)
        if (insets.left != inset) border = pad(16, inset, 18, inset)
        super.doLayout()
    }

    private fun categoryButton(): StudioButton {
        val categories = book.outlines.map { it.category }.distinct()
        if (state.category !in categories) state.category = null
        fun caption() = state.category?.let(::outlineCategory) ?: "全部分类"
        val button = StudioButton(caption(), "down", height = 28, fixedWidth = 90, fontSizePx = 12f,
            iconRight = true, iconSize = 13, gap = 4, paddingH = 6, ellipsize = true, baseForeground = c.accent)
        button.configure {
            showStudioMenu(button, (listOf(null) + categories).map { key ->
                StudioMenuEntry.Item(key?.let(::outlineCategory) ?: "全部分类", selected = key == state.category) {
                    state.category = key
                    button.text = caption()
                    button.toolTipText = caption()
                    rebuild(resetScroll = true)
                }
            }, alignRight = true)
        }
        return button
    }

    private fun rebuild(resetScroll: Boolean = false) {
        rows.removeAll()
        updates.clear()
        if (outlines) outlineRows() else chapterRows()
        sync()
        rows.revalidate()
        rows.repaint()
        if (resetScroll) scroll.verticalScrollBar.value = 0
    }

    private fun sync() {
        val current = selection()
        count.text = if (outlines) "已选 ${book.outlines.count { it.id in current.outlines }} 项" else {
            val n = chapters.count { it in current.summaries || it in current.contents }
            "已选 ${volumes.count { it in current.volumeSummaries }} 卷 · $n 章"
        }
        updates.forEach { it() }
    }

    private fun check(
        tip: String, title: String = "", checked: (AssistantContext) -> Boolean,
        change: AssistantContext.(Boolean) -> AssistantContext
    ) = StudioCheckRow(title, height = 34) { on ->
        save(selection().change(on))
        sync()
    }.apply {
        font = StudioFonts.sans(13f)
        toolTipText = tip
        getAccessibleContext().accessibleName = tip
        updates += { setChecked(checked(selection())) }
    }

    private fun Set<String>.withIds(ids: Collection<String>, on: Boolean) = if (on) this + ids else this - ids

    private fun line(height: Int, left: Int = 10) = panel(4).apply {
        preferredSize = Dimension(100, height)
        border = pad(0, left, 0, 10)
        rows.add(this)
    }

    private fun group(key: String, title: String, open: Boolean, total: Int, picked: (AssistantContext) -> Int): JPanel {
        val n = label("", 12, c.dim)
        updates += { n.text = "${picked(selection())}/$total" }
        return panel(3).apply {
            add(StudioButton(title, if (open) "down" else "right", height = 32, paddingH = 3,
                iconSize = 14, fontSizePx = 13f, bold = true, gap = 4, alignLeft = true, ellipsize = true,
                baseForeground = c.ink) {
                expansion[key] = !open
                rebuild()
            })
            add(n, BorderLayout.EAST)
        }
    }

    private fun columns(vararg cells: JComponent?) = JPanel(GridLayout(1, 3)).apply {
        isOpaque = false
        preferredSize = Dimension(138, 34)
        for (cell in cells) add(panel().apply {
            if (cell != null) {
                if (cell is StudioCheckRow) border = pad(0, 15, 0, 5)
                add(cell)
            }
        })
    }

    private fun chapterRows() {
        val all = check("全选全书章节的梗概和正文", "全选", {
            chapters.isNotEmpty() && it.summaries.containsAll(chapters) && it.contents.containsAll(chapters)
        }) { on -> copy(summaries = summaries.withIds(chapters, on), contents = contents.withIds(chapters, on)) }
        all.isEnabled = chapters.isNotEmpty()
        val volumeAll = check("选择所有已填写的卷梗概", "卷梗概", {
            volumes.isNotEmpty() && it.volumeSummaries.containsAll(volumes)
        }) { on -> copy(volumeSummaries = volumeSummaries.withIds(volumes, on)) }
        volumeAll.isEnabled = volumes.isNotEmpty()
        fun summaries(ids: List<String>, title: String, caption: String = "") =
            check("$title · 梗概", caption, { ids.isNotEmpty() && it.summaries.containsAll(ids) }) { on ->
                copy(summaries = summaries.withIds(ids, on))
            }
        fun contents(ids: List<String>, title: String, caption: String = "") =
            check("$title · 正文", caption, { ids.isNotEmpty() && it.contents.containsAll(ids) }) { on ->
                copy(contents = contents.withIds(ids, on))
            }
        line(44).add(JPanel(GridLayout(1, 4)).apply {
            isOpaque = false
            add(all)
            add(volumeAll)
            add(summaries(chapters, "全书", "梗概").apply { isEnabled = chapters.isNotEmpty() })
            add(contents(chapters, "全书", "正文").apply { isEnabled = chapters.isNotEmpty() })
        })
        rows.add(StudioHLine())
        fun heading(text: String) = label(text, 12, c.dim).apply { horizontalAlignment = SwingConstants.CENTER }
        line(35, 14).apply {
            add(label("章节", 12, c.dim))
            add(columns(heading("卷梗概"), heading("梗概"), heading("正文")), BorderLayout.EAST)
        }
        rows.add(StudioHLine())
        fun chapterRow(ch: DraftChapter, indent: Boolean) {
            val ids = listOf(ch.id)
            line(39, if (indent) 32 else 14).apply {
                add(label(ch.title, 13, c.ink).apply { toolTipText = ch.title })
                add(columns(null, summaries(ids, ch.title), contents(ids, ch.title)), BorderLayout.EAST)
            }
            rows.add(StudioHLine(insetLeft = if (indent) 32 else 14))
        }
        val q = query
        val grouped = book.chapters.groupBy { it.volumeId }
        val visible = if (q.isEmpty()) grouped else book.chapters.filter {
            it.title.contains(q, true) || it.summary.contains(q, true) || it.content.contains(q, true)
        }.groupBy { it.volumeId }
        if (visible.isEmpty()) line(58).add(label(if (q.isEmpty()) "暂无可选章节" else "没有找到匹配的章节", 13, c.dim))
        for (volume in book.volumes) {
            val items = visible[volume.id] ?: continue
            val ids = grouped.getValue(volume.id).map { it.id }
            val open = expansion[volume.id] ?: (q.isNotEmpty() || volume.id == focusVolume)
            val title = volume.title
            val group = group(volume.id, title, open, ids.size) { current ->
                ids.count { it in current.summaries || it in current.contents }
            }
            val more = studioIconButton("more", "编辑或压缩卷梗概", 24, 15) {}
            more.configure {
                showStudioMenu(more, listOf(
                    StudioMenuEntry.Item("编辑卷梗概") { editVolume(volume, false) },
                    StudioMenuEntry.Item("AI 压缩") { editVolume(volume, true) }
                ))
            }
            val asset = if (volume.id in volumes) {
                check("$title · 卷梗概", checked = { volume.id in it.volumeSummaries }) { on ->
                    copy(volumeSummaries = volumeSummaries.withIds(listOf(volume.id), on))
                }
            } else studioIconButton("plus", "添加卷梗概", 24, 15) { editVolume(volume, false) }
            line(42).apply {
                add(panel(2).apply { add(group); add(more, BorderLayout.EAST) })
                add(columns(asset, summaries(ids, title), contents(ids, title)), BorderLayout.EAST)
            }
            rows.add(StudioHLine())
            if (open) items.forEach { chapterRow(it, true) }
        }
        visible[null]?.forEach { chapterRow(it, false) }
    }

    private fun outlineRows() {
        val q = query
        val visible = book.outlines.filter {
            (state.pinned == null || it.pinned == state.pinned) &&
                (state.category == null || it.category == state.category) &&
                (q.isEmpty() || it.title.contains(q, true) || it.content.contains(q, true))
        }
        line(40).add(JPanel(GridLayout(1, 3, 5, 0)).apply {
            isOpaque = false
            border = pad(4, 0, 4, 0)
            for ((title, pinned) in listOf("全部大纲" to null, "常驻大纲" to true, "普通大纲" to false)) {
                val active = state.pinned == pinned
                add(StudioButton(title, kind = if (active) StudioButtonKind.TINT else StudioButtonKind.QUIET,
                    radius = 9, height = 32, fontSizePx = 13f, bold = active) {
                    state.pinned = pinned
                    rebuild(resetScroll = true)
                })
            }
        })
        fun pick(ids: List<String>, tip: String, title: String = "") =
            check(tip, title, { ids.isNotEmpty() && it.outlines.containsAll(ids) }) { on ->
                copy(outlines = outlines.withIds(ids, on))
            }
        val total = label("", 12, c.accent)
        updates += {
            val picked = selection().outlines
            total.text = "${visible.count { it.id in picked }} / ${visible.size}"
        }
        line(42, 14).apply {
            add(pick(visible.map { it.id }, "全选当前结果", "全选当前结果").apply { isEnabled = visible.isNotEmpty() })
            add(total, BorderLayout.EAST)
        }
        rows.add(StudioHLine())
        if (visible.isEmpty()) line(58).add(label(if (book.outlines.isEmpty()) "暂无可选大纲" else "没有找到匹配的大纲", 13, c.dim))
        for ((category, entries) in visible.groupBy { it.category }) {
            val ids = entries.map { it.id }
            val title = outlineCategory(category)
            val open = expansion[category] ?: true
            line(40, 14).apply {
                add(pick(ids, "选择$title"), BorderLayout.WEST)
                add(group(category, title, open, ids.size) { current -> ids.count { it in current.outlines } })
            }
            if (!open) continue
            for (item in entries) {
                val box = pick(listOf(item.id), item.title)
                val preview = EditorOutlineFields(item).fields.filter { it.second.isNotBlank() }
                    .joinToString(" · ") { (key, value) -> if (key == "内容") value else "$key：$value" }
                    .replace(Regex("\\s+"), " ").trim()
                val titleRow = panel(6).apply {
                    add(label(item.title, 14, c.ink))
                    if (item.pinned) add(label("常驻", 11, c.accent), BorderLayout.EAST)
                }
                line(if (preview.isEmpty()) 40 else 58, 32).apply {
                    add(box, BorderLayout.WEST)
                    add(panel(2).apply {
                        border = pad(7, 1, 7, 0)
                        add(titleRow)
                        if (preview.isNotEmpty()) add(label(preview, 12, c.dim), BorderLayout.SOUTH)
                    })
                    cursor = box.cursor
                    toolTipText = item.title
                    addMouseListener(object : java.awt.event.MouseAdapter() {
                        override fun mouseClicked(e: java.awt.event.MouseEvent) {
                            if (javax.swing.SwingUtilities.isLeftMouseButton(e)) box.doClick(0)
                        }
                    })
                }
                rows.add(StudioHLine(insetLeft = 32))
            }
        }
    }
}

internal data class AssistantFile(val kind: String, val title: String) {
    val description get() = "$kind · $title"
}

internal fun AssistantContext.files(book: BookDraft, meta: ShelfMeta): List<AssistantFile> = buildList {
    for (v in book.volumes) if (v.id in volumeSummaries && !meta.volumeSummaries[v.id].isNullOrBlank()) {
        add(AssistantFile("卷梗概", v.title.ifBlank { "未命名分卷" }))
    }
    for (chapter in book.chapters) {
        val kind = when {
            chapter.id in summaries && chapter.id in contents -> "梗概 + 正文"
            chapter.id in summaries -> "章节梗概"
            chapter.id in contents -> "章节正文"
            else -> continue
        }
        add(AssistantFile(kind, chapter.title.ifBlank { "未命名章节" }))
    }
    for (outline in book.outlines) if (outline.id in outlines) {
        add(AssistantFile("大纲", outline.title.ifBlank { "未命名大纲" }))
    }
}

internal fun assistantFileList(files: List<AssistantFile>, previewText: () -> String, copy: (String) -> Unit): JPanel {
    val c = sidebarColors()
    val list = StudioStack(0, Insets(6, 14, 6, 14))
    if (files.isEmpty()) list.add(label("尚未勾选章节、卷梗概或大纲。", 13, c.dim).apply { border = pad(12, 0, 12, 0) })
    for (file in files) {
        if (list.componentCount > 0) list.add(StudioHLine())
        list.add(panel(8).apply {
            preferredSize = Dimension(100, 40)
            add(label(file.kind, 12, c.accent).apply { preferredSize = Dimension(80, 36) }, BorderLayout.WEST)
            add(label(file.title, 14, c.ink).apply { toolTipText = file.title })
        })
    }
    val preview = StudioTextArea("", 12, StudioFonts.sans(13.5f), c).apply {
        isEditable = false
        border = pad(12, 14, 12, 14)
    }
    val scroll = StudioScroll.wrap(list, c.note)
    val count = "当前勾选 · ${files.size} 项"
    val title = label(count, 13, c.dim)
    val txt by lazy(previewText)
    val toggle = StudioButton("查看TXT", kind = StudioButtonKind.TINT, height = 30, fontSizePx = 13f)
    toggle.configure {
        val showText = scroll.viewport.view === list
        toggle.text = if (showText) "返回清单" else "查看TXT"
        toggle.toolTipText = toggle.text
        title.text = if (showText) "上下文预览（含会话前缀）" else count
        if (showText) {
            preview.text = txt
            preview.caretPosition = 0
        }
        scroll.setViewportView(if (showText) preview else list)
        scroll.verticalScrollBar.value = 0
    }
    val actions = panel(8).apply {
        add(toggle)
        add(studioQuietButton("复制", "copy", 30, 14, 13f) {
            copy(if (scroll.viewport.view === list) files.joinToString("\n") { it.description } else txt)
        }, BorderLayout.EAST)
    }
    return panel(12).apply {
        add(panel().apply { add(title); add(actions, BorderLayout.EAST) }, BorderLayout.NORTH)
        add(StudioFieldBox(12, c.note, c.line).apply {
            preferredSize = Dimension(480, 330)
            add(scroll)
        })
    }
}
