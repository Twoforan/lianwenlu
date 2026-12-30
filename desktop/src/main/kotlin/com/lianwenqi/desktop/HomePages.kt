package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.font
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.sync.BookDraft
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.GridLayout
import java.awt.Image
import javax.swing.BorderFactory
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.ImageIcon
import javax.swing.JComponent
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.ListCellRenderer
import javax.swing.ListSelectionModel
import javax.swing.SwingConstants

internal enum class HomePage(val title: String, val mark: Mark) {
    SHELF("书架", Mark.BOOK), CHAT("AI 聊天", Mark.CHAT), SETTINGS("设置", Mark.SETTINGS),
    MODELS("模型与供应商", Mark.TOOLS), PROMPTS("提示词库", Mark.DOCUMENT)
}

internal fun navigationRail(page: HomePage, logo: Image?, navigate: (HomePage) -> Unit, sync: () -> Unit, folder: () -> Unit) =
    JPanel(BorderLayout()).apply {
        name = "home.navigation"
        preferredSize = Dimension(188, 440)
        background = palette.card
        border = BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, palette.edge), pad(25, 14, 20, 14))
        fun row(text: String, mark: Mark, selected: Boolean = false, onClick: () -> Unit) =
            shelfButton(text, mark, if (selected) Tone.ACTIVE else Tone.QUIET, height = 46, iconSize = 21, action = onClick).apply {
                font = font(15, selected)
                iconTextGap = 14
                horizontalAlignment = SwingConstants.LEFT
                border = pad(0, 19, 0, 0)
                isSelected = selected
            }
        add(panel(34).apply {
            add(label("炼文炉", 21, palette.ink, true).apply {
                border = pad(0, 12, 0, 0)
                logo?.let { icon = ImageIcon(it.getScaledInstance(37, 37, Image.SCALE_SMOOTH)) }
                iconTextGap = 10
            }, BorderLayout.NORTH)
            add(JPanel(GridLayout(0, 1, 0, 7)).apply {
                isOpaque = false
                HomePage.entries.forEach { tab -> add(row(tab.title, tab.mark, page == tab) { navigate(tab) }) }
            })
        }, BorderLayout.NORTH)
        add(JPanel(GridLayout(0, 1, 0, 3)).apply {
            isOpaque = false
            border = BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, palette.edge), pad(12, 0, 0, 0))
            add(row("局域网同步", Mark.SYNC, onClick = sync))
            add(row("查看书库", Mark.FOLDER, onClick = folder))
        }, BorderLayout.SOUTH)
    }

/** A read-only view, in the same volume order used by the editor and text export. */
internal class BookPreview(book: BookDraft, back: () -> Unit, requestedChapter: String? = null, edit: (String) -> Unit) : JPanel(BorderLayout(22, 16)) {
    init {
        name = "shelf.preview"
        background = palette.page
        border = pad(19, 22, 20, 22)
        val byVolume = book.chapters.groupBy { it.volumeId }
        val chapters = book.volumes.flatMap { byVolume[it.id].orEmpty() } + byVolume[null].orEmpty()
        val volumes = book.volumes.associate { it.id to it.title }
        val heading = label("", 21, palette.ink, true)
        val body = EditorUi.area("预览正文", 12, 18).apply {
            isEditable = false
            border = pad(4, 14, 18, 16)
        }
        val list = JList(chapters.toTypedArray()).apply {
            name = "preview.chapters"
            background = palette.page
            fixedCellHeight = 44
            fixedCellWidth = 204
            selectionMode = ListSelectionModel.SINGLE_SELECTION
            cellRenderer = ListCellRenderer { _, chapter, _, selected, _ ->
                label(chapter.title.ifBlank { "未命名章节" }, 14, if (selected) palette.link else palette.ink, selected).apply {
                    toolTipText = volumes[chapter.volumeId] ?: "未分卷"
                    isOpaque = true
                    background = if (selected) palette.soft else palette.page
                    border = pad(0, 10, 0, 10)
                }
            }
        }
        val previous = shelfButton("上一章") { list.selectedIndex-- }
        val next = shelfButton("下一章") { list.selectedIndex++ }
        val progress = label("")
        list.addListSelectionListener {
            val chapter = list.selectedValue ?: return@addListSelectionListener
            heading.text = listOfNotNull(volumes[chapter.volumeId], chapter.title).joinToString("  ·  ")
            body.text = chapter.content.ifBlank { "本章暂无正文" }
            body.caretPosition = 0
            progress.text = "${list.selectedIndex + 1} / ${chapters.size}"
            previous.isEnabled = list.selectedIndex > 0
            next.isEnabled = list.selectedIndex < chapters.lastIndex
            list.ensureIndexIsVisible(list.selectedIndex)
        }
        add(panel(16).apply {
            add(shelfButton(if (requestedChapter == null) "返回书架" else "返回编辑", Mark.BACK, action = back), BorderLayout.WEST)
            add(label(book.title, 17, palette.ink, true))
            add(shelfButton("进入详情", Mark.PEN, Tone.PRIMARY) {
                list.selectedValue?.let { edit(it.id) }
            }, BorderLayout.EAST)
        }, BorderLayout.NORTH)
        add(EditorUi.scroll(list).apply { preferredSize = Dimension(220, 400) }, BorderLayout.WEST)
        add(SurfacePanel(18).apply {
            border = pad(26, 30, 16, 30)
            add(heading.apply { border = pad(0, 14, 0, 0) }, BorderLayout.NORTH)
            add(EditorUi.scroll(body))
            add(flow(14, FlowLayout.CENTER).apply { add(previous); add(progress); add(next) }, BorderLayout.SOUTH)
        })
        editorShortcut("ESCAPE", back)
        list.selectedIndex = chapters.indexOfFirst { it.id == requestedChapter }.coerceAtLeast(0)
    }
}
