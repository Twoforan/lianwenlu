package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.font
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import java.awt.BorderLayout
import java.awt.Dimension
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.JCheckBox
import javax.swing.JPanel
import javax.swing.JTextArea
import javax.swing.JTextField
import kotlinx.serialization.Serializable

/** Local associations are kept separate from the summary text and LAN manuscript. */
@Serializable
internal data class SummaryTagEntry(
    val chapterId: String,
    val summaryHash: String,
    val segmentIndex: Int,
    val segmentStart: Int,
    val segmentEnd: Int,
    val segmentText: String,
    val tags: List<String> = emptyList()
)

internal data class SummaryTagSegment(val index: Int, val start: Int, val end: Int, val text: String)

internal fun summaryTagHash(summary: String): String = MessageDigest.getInstance("SHA-256")
    .digest(summary.trim().toByteArray(StandardCharsets.UTF_8)).joinToString("") { "%02x".format(it) }

/** Android groups each three sentences, preserving their exact substring offsets. */
internal fun summaryTagSegments(summary: String): List<SummaryTagSegment> {
    val text = summary.trim()
    val delimiters = "。！？；…!?;\n\r"
    val sentences = mutableListOf<Pair<Int, Int>>()
    var cursor = 0
    while (cursor < text.length) {
        var start = cursor
        while (start < text.length && text[start].isWhitespace()) start++
        if (start >= text.length) break
        var end = start
        while (end < text.length && text[end] !in delimiters) end++
        while (end < text.length && text[end] in delimiters) end++
        cursor = end
        while (end > start && text[end - 1].isWhitespace()) end--
        if (text.substring(start, end).any { !it.isWhitespace() && it !in delimiters }) sentences += start to end
    }
    return sentences.chunked(3).mapIndexed { index, chunk ->
        val start = chunk.first().first
        val end = chunk.last().second
        SummaryTagSegment(index, start, end, text.substring(start, end))
    }
}

internal fun SummaryTagEntry.matches(summary: String, segment: SummaryTagSegment): Boolean =
    summaryHash == summaryTagHash(summary) && segmentIndex == segment.index && segmentStart == segment.start &&
        segmentEnd == segment.end && segmentText == segment.text

/** Clearing a segment removes its current association while retaining other segments and stale history. */
internal fun replaceSummaryTagSelection(
    chapterId: String, summary: String, entries: List<SummaryTagEntry>, segment: SummaryTagSegment, tags: List<String>
): List<SummaryTagEntry> {
    require(summaryTagSegments(summary).getOrNull(segment.index) == segment) { "梗概句段已经变化，请重新选择。" }
    val chosen = tags.map(String::trim).filter(String::isNotBlank).distinct()
    require(chosen.all { it.length <= 80 }) { "标签名称不能超过 80 个字符。" }
    val next = entries.filterNot { it.chapterId == chapterId && it.matches(summary, segment) }.toMutableList()
    if (chosen.isNotEmpty()) next += SummaryTagEntry(chapterId, summaryTagHash(summary), segment.index,
        segment.start, segment.end, segment.text, chosen)
    return next
}

/** showSummary and onChange exchange only the current chapter's entries. */
internal class ChapterSummaryTags(
    private val chapterId: () -> String?,
    private val rememberExpanded: (Boolean) -> Unit,
    private val onChange: (List<SummaryTagEntry>) -> Unit
) : JPanel(BorderLayout(0, 6)) {
    private var summary = ""
    private var entries = emptyList<SummaryTagEntry>()
    private var candidates = emptyList<String>()
    private var library = StyleSampleLibrary()
    private var profile = ""
    private var expanded = false
    private val toggle = shelfButton("本章标签", Mark.DOWN, Tone.QUIET) {
        expanded = !expanded
        rememberExpanded(expanded)
        rebuild()
    }.apply { name = "editor.summaryTags.toggle"; horizontalAlignment = javax.swing.SwingConstants.LEFT }
    private val body = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }

    init {
        name = "editor.summaryTags"
        isOpaque = false
        add(toggle, BorderLayout.NORTH)
        add(body)
    }

    fun showSummary(summary: String, entries: List<SummaryTagEntry>, candidates: List<String>,
                    library: StyleSampleLibrary, profile: String, expanded: Boolean) {
        this.summary = summary
        this.library = library
        this.profile = profile
        this.expanded = expanded
        this.entries = entries.filter { it.chapterId == chapterId() }
        this.candidates = candidates.map(String::trim).filter(String::isNotBlank).distinct()
        rebuild()
    }

    fun collapse() { expanded = false; rebuild() }

    private fun rebuild() {
        val segments = summaryTagSegments(summary)
        val hash = summaryTagHash(summary)
        val active = entries.filter { entry ->
            val segment = segments.getOrNull(entry.segmentIndex)
            segment != null && entry.summaryHash == hash && entry.segmentStart == segment.start &&
                entry.segmentEnd == segment.end && entry.segmentText == segment.text
        }
        val tagsBySegment = active.groupBy { it.segmentIndex }
        val count = tagsBySegment.count { (_, rows) -> rows.any { it.tags.isNotEmpty() } }
        toggle.text = "本章标签    $count/${segments.size} 段已标注    ${if (expanded) "收起" else "展开"}"
        toggle.icon = (if (expanded) Mark.UP else Mark.DOWN).icon(15)
        body.removeAll()
        body.isVisible = expanded
        if (expanded) {
            if (segments.isEmpty()) body.add(label("梗概为空，暂无可标注的句段。", 12))
            for (segment in segments) {
                val tags = tagsBySegment[segment.index].orEmpty().flatMap { it.tags }.distinct()
                val card = SurfacePanel(4).apply {
                    name = "editor.summaryTags.segment.${segment.index}"
                    border = pad(8, 12, 5, 12)
                    maximumSize = Dimension(Int.MAX_VALUE, 112)
                    val excerpt = JTextArea(segment.text.take(220), 2, 0).apply {
                        isEditable = false; isFocusable = false; isOpaque = false
                        lineWrap = true; wrapStyleWord = true
                        font = font(12); foreground = palette.muted
                        border = null
                    }
                    add(excerpt)
                    add(shelfButton(if (tags.isEmpty()) "未选择标签 · 点击选择" else tags.joinToString(" · "),
                        tone = Tone.QUIET, tip = "选择该句段标签", height = 30) { edit(segment, tags) }.apply {
                        name = "editor.summaryTags.edit.${segment.index}"
                        foreground = palette.link
                        horizontalAlignment = javax.swing.SwingConstants.LEFT
                    }, BorderLayout.SOUTH)
                }
                body.add(card)
                body.add(javax.swing.Box.createVerticalStrut(6))
            }
            if (active.size != entries.size) {
                body.add(label("梗概已修改，旧句段关联已失效，不参与正文参考。", 11, palette.danger))
                body.add(shelfButton("移除失效关联", Mark.TRASH, Tone.DANGER) {
                    if (confirmDeletion(this, "失效标签关联", "本章旧句段关联", "保留当前有效标签与梗概原文。")) {
                        publish(active)
                    }
                }.apply { name = "editor.summaryTags.removeStale" })
            }
        }
        revalidate(); repaint()
    }

    private fun publish(next: List<SummaryTagEntry>) {
        onChange(next)
        entries = next
        rebuild()
    }

    private fun edit(segment: SummaryTagSegment, selected: List<String>) {
        val id = chapterId() ?: return
        val originalSummary = summary
        val originalEntries = entries
        val fields = JPanel().apply { isOpaque = false; layout = BoxLayout(this, BoxLayout.Y_AXIS) }
        val choices = mutableListOf<JCheckBox>()
        val selectedCount = label("", 12, palette.link, true)
        fun updateCount() { selectedCount.text = "已选择 ${choices.count { it.isSelected }} 个标签" }
        fun addChoice(value: String, checked: Boolean) {
            if (choices.any { it.text == value }) return
            val choice = JCheckBox(value, checked).apply { isOpaque = false; font = font(13); foreground = palette.ink }
            choices += choice
            choice.addItemListener { updateCount() }
            updateCount()
            fields.add(choice)
            fields.revalidate(); fields.repaint()
        }
        fun group(title: String, items: List<String>) {
            val names = items.distinct().filter { value -> choices.none { it.text == value } }
            if (names.isEmpty()) return
            fields.add(label(title, 12, palette.muted, true).apply { border = pad(6, 2, 3, 0) })
            names.forEach { addChoice(it, it in selected) }
        }
        group("全局标签", library.tags)
        if (profile.isNotBlank()) group("文风档案 · $profile", library.labels(profile) - library.tags.toSet())
        group("本书标签", candidates + entries.flatMap { it.tags } + selected)
        updateCount()
        val custom = JTextField().apply {
            name = "editor.summaryTags.custom"
            putClientProperty("JTextField.placeholderText", "新标签名称")
            preferredSize = Dimension(190, 34)
        }
        fun addCustom() {
            val value = custom.text.trim()
            require(value.isNotBlank() && value.length <= 80) { "标签名称请输入 1 至 80 个字符。" }
            val existing = choices.firstOrNull { it.text == value }
            if (existing != null) existing.isSelected = true else addChoice(value, true)
            custom.text = ""
        }
        custom.addActionListener { shelfAction(custom, ::addCustom) }
        val form = panel(10).apply {
            preferredSize = Dimension(450, 340)
            add(EditorUi.scroll(JTextArea(segment.text, 3, 0).apply {
                isEditable = false; lineWrap = true; wrapStyleWord = true
                background = palette.page; foreground = palette.ink; font = font(13)
                border = pad(8, 10, 8, 10)
                caretPosition = 0
            }), BorderLayout.NORTH)
            add(panel(4).apply {
                add(selectedCount, BorderLayout.NORTH)
                add(EditorUi.scroll(fields).apply { verticalScrollBar.unitIncrement = 24 })
            })
            add(panel(8).apply {
                add(custom)
                add(shelfButton("添加标签", Mark.ADD) { shelfAction(custom, ::addCustom) }, BorderLayout.EAST)
            }, BorderLayout.SOUTH)
        }
        val clear = shelfButton("清空本段选择", tone = Tone.QUIET) { choices.forEach { it.isSelected = false } }
        shelfDialog(this, "选择句段标签", form, "保存", custom, extra = clear) {
            check(id == chapterId() && originalSummary == summary && originalEntries == entries) { "当前章节或梗概已变化，请重新打开标签选择。" }
            if (custom.text.isNotBlank()) addCustom()
            val tags = choices.filter { it.isSelected }.map { it.text }.distinct()
            publish(replaceSummaryTagSelection(id, summary, entries, segment, tags))
        }
    }
}
