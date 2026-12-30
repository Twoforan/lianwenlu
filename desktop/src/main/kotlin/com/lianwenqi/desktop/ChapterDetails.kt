package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.FontMetrics
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Insets
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import java.text.NumberFormat
import java.util.Locale
import javax.swing.BorderFactory
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JViewport
import javax.swing.Scrollable
import javax.swing.SwingConstants
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

internal fun chapterOrdinalLabel(book: BookDraft, chapter: DraftChapter): String {
    val index = book.chapters.indexOfFirst { it.id == chapter.id }
    return numberedTitle("第%N章", if (index < 0) 1 else index + 1)
}

internal fun chapterVolumeLabel(book: BookDraft, chapter: DraftChapter): String =
    book.volumes.firstOrNull { it.id == chapter.volumeId }?.title?.ifBlank { "未分卷" } ?: "未分卷"

internal data class ChapterDetailData(
    val book: BookDraft,
    val chapter: DraftChapter,
    val tags: List<String>,
    val candidates: List<String>
)

internal class ChapterDetailView(
    private val onBack: () -> Unit,
    private val onRename: () -> Unit,
    private val onGenerateSummary: () -> Unit,
    private val onSummaryChanged: (String) -> Unit,
    private val onToggleTag: (String, Boolean) -> Unit
) : JPanel(BorderLayout()) {
    private val colors get() = studioColors()
    private val head = DetailHead(onRename)
    private val summaryPane = StudioTextPane(StudioFonts.sans(15f), colors.ink, 1.9f).apply {
        name = "detail.summary"
        border = BorderFactory.createEmptyBorder(14, 16, 14, 16)
        isEditable = true
    }
    private val summaryBox = StudioFieldBox(12, colors.note, colors.line).apply {
        preferredSize = Dimension(100, 144)
        attach(summaryPane)
        val scroll = StudioScroll.wrap(summaryPane, colors.note)
        scroll.preferredSize = Dimension(100, 144)
        add(scroll, BorderLayout.CENTER)
    }
    private val tagWrap = StudioWrapPanel(8, 8)
    private val excerpt = StudioTextBlock("", StudioFonts.serif(16f), colors.text, 32f, justify = false)
    private val summaryTitle = sectionTitle("章节梗概", StudioButton("生成梗概", iconName = "stars",
        kind = StudioButtonKind.QUIET, height = 30, paddingH = 7, gap = 7, fontSizePx = 13f, iconSize = 17,
        baseForeground = colors.accent, hoverForeground = colors.accent) { onGenerateSummary() }.apply {
        name = "detail.generateSummary"
    })
    private val tagTitle = sectionTitle("本章标签")
    private val excerptTitle = sectionTitle("正文预览")
    private val topRow = DetailTopRow(onBack)
    private val continueButton = StudioButton("继续编辑", iconName = "pen", kind = StudioButtonKind.PRIMARY, height = 36,
        radius = 9, paddingH = 14, gap = 7, fontSizePx = 13f, iconSize = 16, bold = true) { onBack() }
    private val column = DetailColumn()
    private val stack = StudioStack().apply {
        add(topRow)
        add(StudioSpacer(15))
        add(StudioHLine(colors.line))
        add(head)
        add(StudioSpacer(14))
        add(summaryTitle)
        add(StudioSpacer(12))
        add(summaryBox)
        add(StudioSpacer(25))
        add(tagTitle)
        add(StudioSpacer(12))
        add(tagWrap)
        add(StudioSpacer(25))
        add(excerptTitle)
        add(StudioSpacer(12))
        add(excerpt)
        add(StudioSpacer(20))
        add(object : JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)) {
            init { isOpaque = false; add(continueButton) }
        })
    }
    private var updating = false
    private var currentTags = emptyList<String>()
    private var currentCandidates = emptyList<String>()

    init {
        name = "editor.details"
        isOpaque = false
        column.add(stack)
        add(StudioScroll.wrap(column, colors.paper), BorderLayout.CENTER)
        summaryPane.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent) { if (!updating) onSummaryChanged(summaryPane.text) }
            override fun removeUpdate(e: DocumentEvent) { if (!updating) onSummaryChanged(summaryPane.text) }
            override fun changedUpdate(e: DocumentEvent) { if (!updating) onSummaryChanged(summaryPane.text) }
        })
    }

    private fun sectionTitle(text: String, trailing: JComponent? = null) = object : JPanel(BorderLayout()) {
        init {
            isOpaque = false
            preferredSize = Dimension(100, 30)
            add(JLabel(text).apply {
                putClientProperty("html.disable", true)
                font = StudioFonts.sans(15f, bold = true)
                foreground = colors.ink
            }, BorderLayout.WEST)
            if (trailing != null) add(trailing, BorderLayout.EAST)
        }
    }

    fun show(data: ChapterDetailData) {
        val chapter = data.chapter
        val book = data.book
        head.update(
            volumeChapter = "${chapterVolumeLabel(book, chapter)}　/　${chapterOrdinalLabel(book, chapter)}",
            title = chapter.title.ifBlank { "未命名章节" },
            statsText = statsText(chapter)
        )
        updating = true
        try {
            if (summaryPane.text != chapter.summary) summaryPane.text = chapter.summary
            summaryPane.applySpacing(1.9f)
        } finally { updating = false }
        val trimmed = chapter.content.trim()
        val compact = trimmed.replace(Regex("\n+"), "\n")
        excerpt.update(if (compact.length > 128) compact.take(128) + "…" else compact)
        currentTags = data.tags
        currentCandidates = data.candidates
        rebuildTags()
        revalidate(); repaint()
    }

    fun updateSummaryOnly(chapter: DraftChapter) {
        if (summaryPane.hasFocus() || summaryPane.text == chapter.summary) return
        updating = true
        try {
            val caret = summaryPane.caretPosition
            summaryPane.text = chapter.summary
            summaryPane.applySpacing(1.9f)
            summaryPane.caretPosition = caret.coerceIn(0, summaryPane.document.length)
        } finally { updating = false }
    }

    fun updateAfterEdit(data: ChapterDetailData) {
        val chapter = data.chapter
        head.update(
            volumeChapter = "${chapterVolumeLabel(data.book, chapter)}　/　${chapterOrdinalLabel(data.book, chapter)}",
            title = chapter.title.ifBlank { "未命名章节" },
            statsText = statsText(chapter)
        )
        val trimmed = chapter.content.trim()
        val compact = trimmed.replace(Regex("\n+"), "\n")
        excerpt.update(if (compact.length > 128) compact.take(128) + "…" else compact)
        currentTags = data.tags
        currentCandidates = data.candidates
        rebuildTags()
        updateSummaryOnly(chapter)
    }

    private fun statsText(chapter: DraftChapter): String {
        val words = NumberFormat.getIntegerInstance(Locale.US).format(editorWordCount(chapter.content))
        val paragraphs = chapter.content.lines().count { it.isNotBlank() }
        return "本章 $words 字　 ·　 $paragraphs 段"
    }

    private fun rebuildTags() {
        tagWrap.removeAll()
        val selected = currentTags.toSet()
        val all = (listOf("悬疑", "环境描写", "人物对话", "心理活动", "伏笔", "转折") + currentTags + currentCandidates).distinct()
        for (tag in all) {
            val active = tag in selected
            val button = StudioButton(if (active) "✓ $tag" else tag,
                kind = if (active) StudioButtonKind.TINT else StudioButtonKind.OUTLINE,
                height = 32, radius = 20, paddingH = 14, gap = 5, fontSizePx = 13f, bold = active) {
                onToggleTag(tag, !active)
            }.apply { name = "detail.tag.$tag" }
            tagWrap.add(button)
        }
        tagWrap.revalidate(); tagWrap.repaint()
        column.revalidate(); column.repaint()
    }

    private inner class DetailTopRow(back: () -> Unit) : JPanel(BorderLayout()) {
        init {
            isOpaque = false
            preferredSize = Dimension(100, 32)
            add(StudioButton("返回编辑", iconName = "back", kind = StudioButtonKind.QUIET, height = 32, paddingH = 10,
                gap = 7, fontSizePx = 13f, iconSize = 18) { back() }.apply { name = "detail.back" }, BorderLayout.WEST)
            add(JLabel("章节详情").apply {
                putClientProperty("html.disable", true)
                font = StudioFonts.sans(12f)
                foreground = colors.dim
            }, BorderLayout.EAST)
        }
    }

    private inner class DetailHead(private val rename: () -> Unit) : JPanel(), WidthAware {
        private val accent = JLabel("").apply {
            putClientProperty("html.disable", true)
            font = StudioFonts.sans(13f, bold = true, tracking = 0.08f)
            foreground = colors.accent
        }
        private val titlePane = StudioTextPane(StudioFonts.serif(28f, bold = true), colors.ink, 1.5f).apply {
            isEditable = false
            isFocusable = false
            name = "detail.title"
        }
        private val pen = studioIconButton("pen", "修改标题", 32, 17) { rename() }.apply { name = "detail.rename" }
        private val stats = JLabel("").apply {
            putClientProperty("html.disable", true)
            font = StudioFonts.sans(12f)
            foreground = colors.dim
        }
        private var titleText = ""
        private var titleY = 0
        private var titleWidth = 0
        private var titleHeight = 0
        init {
            isOpaque = false
            layout = null
            add(accent); add(titlePane); add(pen); add(stats)
        }
        fun update(volumeChapter: String, title: String, statsText: String) {
            accent.text = volumeChapter
            titleText = title
            if (titlePane.text != title) titlePane.text = title
            titlePane.applySpacing(1.5f)
            stats.text = statsText
            revalidate(); repaint()
        }
        private fun compute(width: Int): Int {
            val contentWidth = width.coerceAtLeast(1)
            val accentHeight = accent.preferredSize.height
            titleY = 24 + accentHeight + 12
            titleWidth = (contentWidth - 40).coerceAtLeast(80)
            titleHeight = titlePane.heightForWidth(titleWidth)
            val statsTop = titleY + titleHeight + 6
            return statsTop + stats.preferredSize.height + 24
        }
        override fun heightFor(width: Int): Int = compute(width)
        override fun getPreferredSize(): Dimension {
            val width = parent?.width?.takeIf { it > 0 } ?: 620
            return Dimension(width, compute(width))
        }
        override fun doLayout() {
            compute(width)
            accent.setBounds(0, 24, width, accent.preferredSize.height)
            val fm = titlePane.getFontMetrics(titlePane.font)
            val firstLine = titleText.lineSequence().firstOrNull().orEmpty()
            val textWidth = fm.stringWidth(firstLine)
            val penX = if (firstLine == titleText && textWidth + 40 <= width) (textWidth + 8).coerceAtMost(width - 32) else width - 32
            titlePane.setBounds(0, titleY, titleWidth, titleHeight)
            pen.setBounds(penX.coerceAtLeast(0), titleY + 4, 32, 32)
            val statsTop = titleY + titleHeight + 6
            stats.setBounds(0, statsTop, width, stats.preferredSize.height)
        }
        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.color = colors.paper
            g2.fillRect(0, 0, width, height)
            g2.dispose()
            val boxW = (width * 0.62f).toInt().coerceAtLeast(1)
            val boxX = width - boxW + (width * 0.05f).toInt()
            StudioScene.paintDetailScene(g, boxX, 0, boxW, height, if (titleText.length > 7) 0.18f else 1f)
        }
    }

    private inner class DetailColumn : JPanel(), Scrollable, WidthAware {
        init { isOpaque = false; layout = null }
        private fun pad(width: Int) = (width * 0.07f).toInt().coerceIn(22, 110)
        private fun contentWidth(width: Int): Int = (width - pad(width) * 2).coerceAtLeast(1).coerceAtMost(720)
        override fun heightFor(width: Int): Int {
            val inner = contentWidth(width)
            return 29 + stack.heightFor(inner) + 60
        }
        override fun getPreferredSize(): Dimension {
            val width = parent?.width?.takeIf { it > 0 } ?: 700
            return Dimension(width, heightFor(width))
        }
        override fun doLayout() {
            val inner = contentWidth(width)
            val x = (width - inner) / 2
            val h = stack.heightFor(inner)
            stack.setBounds(x, 29, inner, h)
        }
        override fun paintComponent(g: Graphics) {
            g.color = colors.paper
            g.fillRect(0, 0, width, height)
        }
        override fun getPreferredScrollableViewportSize() = preferredSize
        override fun getScrollableTracksViewportWidth() = true
        override fun getScrollableTracksViewportHeight() = (parent as? JViewport)?.height?.let { it >= preferredSize.height } ?: false
        override fun getScrollableUnitIncrement(visibleRect: Rectangle, orientation: Int, direction: Int) = 24
        override fun getScrollableBlockIncrement(visibleRect: Rectangle, orientation: Int, direction: Int) = (visibleRect.height - 24).coerceAtLeast(24)
    }
}
