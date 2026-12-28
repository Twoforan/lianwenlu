package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.accent
import com.lianwenqi.desktop.EditorUi.area
import com.lianwenqi.desktop.EditorUi.button
import com.lianwenqi.desktop.EditorUi.ink
import com.lianwenqi.desktop.EditorUi.input
import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.line
import com.lianwenqi.desktop.EditorUi.muted
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.desktop.EditorUi.scroll
import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftOutline
import com.lianwenqi.sync.DraftVolume
import java.awt.BorderLayout
import java.awt.CardLayout
import java.awt.Dimension
import java.awt.FlowLayout
import javax.swing.BorderFactory
import javax.swing.JPanel
import javax.swing.SwingConstants
import javax.swing.*
import java.awt.GridLayout

/**
 * 单本书的编辑器。所有入口与回调均在 Swing EDT 使用。
 * open 只加载数据；用户编辑直接产生不可变快照，文件与网络操作由外层调度。
 */
class EditorPanel(private val onChange: (BookDraft) -> Unit) : JPanel(BorderLayout()) {
    private var draft: BookDraft? = null
    private var paused = false
    private var chapterIndex = -1
    private val positions = mutableMapOf<String, Int>()
    private val title = input("章节标题").apply {
        name = "editor.title"
        font = EditorUi.font(21, true)
        border = pad(6, 0, 8, 0)
        toolTipText = "点击编辑章节标题"
    }
    private val summary = area("章节梗概", 3).apply { name = "editor.summary"; foreground = muted }
    private val body = EditorBody()
    private var preferences = EditorPreferences()
    private val count = label("", color = accent)
    private val notice = label("", color = muted)
    private val history = EditorHistory(::chapterChanged, ::showLimit)
    private val writing = panel(5).apply { border = pad(7, 12, 0, 12) }
    private val search = EditorSearch(body, ::showLimit) {
        writing.width - writing.insets.left - writing.insets.right
    }
    private var local = ShelfMeta()
    internal var saveDetails: ((BookDraft, BookDraft, Set<String>, ShelfMeta) -> ShelfMeta)? = null
    internal var editDetails: (() -> Unit)? = null
    internal var libraryRoot: java.nio.file.Path? = null
    internal var sampleSettings: (() -> AiSettings)? = null
    internal var sampleProfiles: (() -> Set<String>)? = null
    internal var onPreferencesChanged: (EditorPreferences) -> Unit = {}
    internal var onCursorChanged: (String, String, Int) -> Unit = { _, _, _ -> }
    internal var onOpenAssistant: () -> Unit = {}
    internal var onPreview: () -> Unit = {}
    internal var onOutlineVersions: () -> Unit = {}
    internal var onChapterLoaded: () -> Unit = {}
    internal var saveAfterWrite: () -> Boolean = { true }
    internal fun checkWriteLimit(kind: String, text: String) {
        require(activeChapter()?.isOversized() != true) { "原稿超过单章限制，请先拆分章节。" }
        val size = when (kind) {
            "body" -> formatChapter(text, preferences).length
            "append" -> body.document.length + (if (body.document.length == 0) 0 else 2) + text.length
            else -> text.length
        }
        require(size <= EDITOR_LIMIT) { "写入后将超过 20 万字符，原稿已保留，请先缩短回答。" }
    }
    internal var onAiGenerate: (String, (String) -> Unit) -> Unit = { _, _ -> onOpenAssistant() }
    internal var onAssistantPreset: (String) -> Unit = {}
    private var detailsOpen = false
    private var loadingChapter = false
    private var programmaticBody = false
    private val cursorTimer = Timer(500) { rememberCursor() }.apply { isRepeats = false }
    private val sheet = SurfacePanel(4)
    private val sheetTitle = label("", 15, ink, true)
    private val sheetContent = panel()
    private val sheetIcons = linkedMapOf("一键排版" to Mark.MAGIC, "样式" to Mark.BRUSH, "排版" to Mark.LAYOUT,
        "查看" to Mark.SEARCH, "工具箱" to Mark.TOOLS)
    private var activePanel: String? = null
    private val bottomButtons = mutableMapOf<String, JButton>()
    private val summaryPreview = label("尚未添加章节梗概", 13)
    private val summaryInput = panel()
    private var tagLibrary = StyleSampleLibrary()
    private val summaryTags = ChapterSummaryTags({ activeChapter()?.id }, { expanded ->
        preferences = preferences.copy(showSummaryTags = expanded)
        onPreferencesChanged(preferences)
    }) { entries ->
        val book = draft
        val chapter = activeChapter()
        if (book != null && chapter != null) shelfAction(this) {
            commit(book, book, options = local.copy(summaryTags = local.summaryTags + (chapter.id to entries)))
        }
    }
    private val summaryToggle = shelfButton("展开", Mark.DOWN, Tone.QUIET) { toggleSummary(!summaryInput.isVisible) }
    private val manuscript = EditorColumn().apply { add(body) }
    private val bodyScroll = scroll(manuscript).apply { viewport.background = palette.card }
    private val toolbox by lazy { ChapterToolbox(::activeChapter, ::currentBook, { libraryRoot }, ::appendToChapter) { prompt, reply -> onAiGenerate(prompt, reply) } }
    private val navigation: EditorNavigator = EditorNavigator(::selectChapter, ::catalogAction, ::editNote, ::changeNotes)
        .apply { onOutlineVersions = { this@EditorPanel.onOutlineVersions() } }
    private val cards = CardLayout()
    private val pages = JPanel(cards).apply { background = palette.card }
    internal val split = EditorSplit(navigation, pages)
    private val empty = label("打开一本书，开始写作", 16, ink).apply { horizontalAlignment = SwingConstants.CENTER }
    private val detailView = ChapterDetailView(
        onBack = { closeDetails() },
        onRename = { renameChapter() },
        onGenerateSummary = { onAssistantPreset("提炼本章的关键事件与人物动机，写成一段梗概。") },
        onSummaryChanged = { value -> if (activeChapter() != null && summary.text != value) summary.text = value },
        onToggleTag = { tag, checked -> toggleDetailTag(tag, checked) }
    )

    init {
        background = palette.card
        pages.add(empty, "empty")
        pages.add(writingPane(), "chapter")
        pages.add(detailView, "details")
        add(split)
        history.watch(title, 4096)
        history.watch(summary, EDITOR_LIMIT)
        history.watch(body, EDITOR_LIMIT, ::assistInsertion)
        bodyScroll.viewport.addChangeListener { search.viewportChanged() }
        body.addCaretListener { if (!loadingChapter) cursorTimer.restart() }
        title.addActionListener { body.requestFocusInWindow() }
        editorShortcut("ctrl F", ::focusSearch)
        editorShortcut("ctrl H") { openSearch(true) }
        editorShortcut("F3") { if (search.isVisible) search.find(false) else focusSearch() }
        editorShortcut("shift F3") { if (search.isVisible) search.find(true) else focusSearch() }
        editorShortcut("ESCAPE") {
            when {
                search.isVisible -> search.close()
                activePanel != null -> closePanel()
                summaryInput.isVisible -> toggleSummary(false)
            }
        }
        for (field in listOf(title, summary, body)) {
            field.editorShortcut("ctrl F", ::focusSearch)
            field.editorShortcut("ctrl H") { openSearch(true) }
            field.editorShortcut("ctrl Z") { history.undo() }
            field.editorShortcut("ctrl Y") { history.redo() }
            field.editorShortcut("ctrl shift Z") { history.redo() }
        }
        editorShortcut("ctrl B", split::toggle)
        editorShortcut("ctrl L") { split.expand(); navigation.focusFilter() }
        editorShortcut("ctrl shift N") { catalogAction(CatalogAction.ADD_CHAPTER, null) }
        editorShortcut("ctrl shift F", ::openBookSearch)
        body.addFocusListener(object : java.awt.event.FocusAdapter() {
            override fun focusGained(e: java.awt.event.FocusEvent) {
                toggleSummary(false)
                val caret = body.caretPosition
                if (body.selectionStart != body.selectionEnd || caret < body.document.length) return
                val composing = body.styledDocument.getCharacterElement(caret).attributes
                    .isDefined(javax.swing.text.StyleConstants.ComposedTextAttribute)
                val edit = ensureChapterIndent(body.text, caret, preferences, composing)
                if (edit.replacement.isNotEmpty()) {
                    programmaticBody = true
                    try { body.replaceRange(edit.replacement, caret, caret); body.caretPosition = edit.caret }
                    finally { programmaticBody = false }
                }
            }
        })
    }

    /** 切书或同步刷新不触发 onChange。同书优先保持当前章节和光标。 */
    fun open(book: BookDraft) = openBook(book, ShelfMeta(), null)

    internal fun openBook(book: BookDraft, meta: ShelfMeta, requestedChapter: String?) {
        rememberCursor()
        paused = false
        local = meta
        val previous = activeChapter()
        val sameBook = draft?.id == book.id
        if (!sameBook) {
            positions.clear()
            positions.putAll(meta.chapterCursors)
            search.close(false)
            closePanel()
            detailsOpen = false
            if (toolboxInitialized) toolbox.resetBook()
        }
        val loaded = book.canonical()
        val target = requestedChapter ?: if (sameBook) previous?.id else meta.lastChapterId
        val chapter = loaded.chapters.find { it.id == target } ?: run {
            val groups = loaded.chapters.groupBy { it.volumeId }
            loaded.volumes.firstNotNullOfOrNull { groups[it.id]?.firstOrNull() } ?: loaded.chapters.firstOrNull()
        }
        if (sameBook && previous != null) positions[previous.id] = body.caretPosition
        draft = loaded
        chapterIndex = loaded.chapters.indexOfFirst { it.id == chapter?.id }
        navigation.showBook(loaded, local, chapter?.id, chapter?.id?.takeIf { requestedChapter != null })
        if (!sameBook || previous != chapter || chapter == null) loadChapter()
    }

    fun activeChapter(): DraftChapter? = draft?.chapters?.getOrNull(chapterIndex)

    private fun DraftChapter.isOversized() = content.length > EDITOR_LIMIT || summary.length > EDITOR_LIMIT

    /** 原样追加，空内容或无当前章时不修改书稿。超限时整次拒绝。 */
    fun appendToChapter(text: String) {
        if (activeChapter() == null || text.isEmpty()) return
        if (text.length > EDITOR_LIMIT - body.document.length) return showLimit()
        programmaticBody = true
        try { body.append(text) } finally { programmaticBody = false }
        body.caretPosition = body.document.length
    }

    fun focusSearch() = openSearch(false)

    private fun openSearch(replace: Boolean) {
        if (activeChapter() == null) return
        closePanel()
        toggleSummary(false)
        search.open(replace)
    }

    internal fun currentBook(): BookDraft? = draft
    internal fun previewChapter() = onPreview()
    internal fun renameAssistantChapter(id: String, value: String) {
        val book = draft ?: return
        commit(book, book.copy(chapters = book.chapters.map { if (it.id == id) it.copy(title = value) else it }))
    }
    internal fun renameChapter() {
        if (activeChapter()?.isOversized() != false) return
        closeDetails()
        title.requestFocusInWindow()
        title.selectAll()
    }
    internal fun replaceBody(text: String) {
        if (activeChapter() == null) return
        val formatted = formatChapter(text, preferences)
        if (formatted.length > EDITOR_LIMIT) return showLimit()
        replaceFormattedBody(formatted)
    }
    private fun replaceFormattedBody(formatted: String) {
        programmaticBody = true
        try { body.replaceRange(formatted, 0, body.document.length) } finally { programmaticBody = false }
        body.caretPosition = body.document.length
    }

    /** 生成期间可能继续编辑或切章，按原章 ID 核对现在的稿件。 */
    internal fun writeGeneratedBody(
        target: AssistantTarget, text: String, settings: BodyWriteSettings, confirmOverwrite: (DraftChapter) -> Boolean
    ): DraftChapter? {
        if (paused || !settings.enabled || text.isBlank()) return null
        val book = draft?.takeIf { it.id == target.bookId } ?: return null
        val chapter = book.chapters.singleOrNull { it.id == target.chapterId } ?: return null
        require(!chapter.isOversized()) { "原稿超过单章限制，请先拆分章节。" }
        val formatted = formatChapter(text, preferences)
        require(formatted.length <= EDITOR_LIMIT) { "写入后将超过 20 万字符，原稿已保留，请先缩短回答。" }
        if (!settings.canWriteDirectly(chapter.content) && !confirmOverwrite(chapter)) return null
        require(!paused && draft === book) { "书稿已变化，请核对后手动写入。" }
        val updated = chapter.copy(content = formatted)
        if (activeChapter()?.id == chapter.id) {
            replaceFormattedBody(formatted)
        } else {
            // Keep the open chapter's selection, edits and undo history intact.
            commit(book, book.copy(chapters = book.chapters.map { if (it.id == chapter.id) updated else it }))
        }
        return updated
    }

    internal fun replaceSummary(text: String) {
        if (activeChapter() == null) return
        if (text.length > EDITOR_LIMIT) return showLimit()
        summary.replaceRange(text, 0, summary.document.length)
        toggleSummary(true)
    }
    internal fun navigateChapter(delta: Int) {
        val book = draft ?: return
        val current = activeChapter() ?: return
        val chapters = book.chapters.filter { it.volumeId == current.volumeId }
        val index = chapters.indexOfFirst { it.id == current.id }
        val next = chapters.getOrNull(index + delta)
        if (next != null) selectChapter(next.id)
        else if (delta > 0) {
            val new = DraftChapter(volumeId = current.volumeId,
                title = nextEditorTitle(book.chapterPrefix, chapters.map { it.title }),
                order = (book.chapters.maxOfOrNull { it.order } ?: -1) + 1)
            commit(book, book.copy(chapters = book.chapters + new), new.id)
        } else JOptionPane.showMessageDialog(dialogOwner(this), "已经是本卷第一章。")
    }
    internal fun createChapter() {
        val book = draft ?: return
        val volume = activeChapter()?.volumeId ?: book.volumes.lastOrNull()?.id
        val chapter = DraftChapter(volumeId = volume,
            title = nextEditorTitle(book.chapterPrefix, book.chapters.filter { it.volumeId == volume }.map { it.title }),
            order = (book.chapters.maxOfOrNull { it.order } ?: -1) + 1)
        commit(book, book.copy(chapters = book.chapters + chapter), chapter.id)
        onOpenAssistant()
    }
    internal fun pauseEditor() {
        rememberCursor()
        paused = true
        cursorTimer.stop()
        if (toolboxInitialized) toolbox.disposeTools()
    }
    internal fun disposeEditor() {
        pauseEditor()
        // Detached controls must not be able to publish a draft through their old callbacks.
        draft = null
        chapterIndex = -1
    }
    private var toolboxInitialized = false
    internal fun restorePreferences(settings: EditorPreferences) {
        preferences = settings
        body.applyAppearance(settings, libraryRoot)
        bodyScroll.viewport.background = body.background
        writing.revalidate(); writing.repaint()
    }
    private fun rememberCursor() {
        if (paused || loadingChapter || activeChapter()?.isOversized() == true) return
        val book = draft ?: return
        val chapter = activeChapter() ?: return
        positions[chapter.id] = body.caretPosition
        local = local.copy(chapterCursors = positions.toMap())
        if (preferences.quickLocate) onCursorChanged(book.id, chapter.id, body.caretPosition)
    }

    private fun assistInsertion(offset: Int, length: Int, inserted: String): String {
        if (programmaticBody || body.pasting) return inserted
        val text = body.text
        val edit = assistChapterInput(text, offset, length, inserted, preferences)
        if (edit.replacement != inserted) {
            val expected = text.replaceRange(offset, offset + length, edit.replacement)
            SwingUtilities.invokeLater { if (body.text == expected) body.caretPosition = edit.caret.coerceIn(0, body.document.length) }
        }
        return edit.replacement
    }

    private fun chapterHeading(): JPanel {
        fun actionRows(components: Array<java.awt.Component>, width: Int): List<List<java.awt.Component>> {
            val rows = mutableListOf<MutableList<java.awt.Component>>(mutableListOf())
            var used = 0
            for (component in components) {
                val w = component.preferredSize.width.coerceAtMost(width)
                if (used + w + 2 > width && rows.last().isNotEmpty()) { rows.add(mutableListOf()); used = 0 }
                rows.last().add(component); used += w + 2
            }
            return rows
        }
        val actions = object : JPanel(null) {
            override fun getPreferredSize() = Dimension(components.sumOf { it.preferredSize.width + 2 }, components.maxOf { it.preferredSize.height })
            override fun doLayout() {
                var y = 0
                for (row in actionRows(components, width.coerceAtLeast(1))) {
                    var x = (width - row.sumOf { it.preferredSize.width + 2 }).coerceAtLeast(0)
                    val height = row.maxOf { it.preferredSize.height }
                    for (component in row) { component.setBounds(x, y, component.preferredSize.width.coerceAtMost(width), height); x += component.width + 2 }
                    y += height + 2
                }
            }
        }.apply {
            isOpaque = false
            add(history.undo)
            add(history.redo)
            add(shelfButton("查找替换", Mark.REPLACE, Tone.QUIET, "本章正文  Ctrl+F / Ctrl+H", 32, action = ::focusSearch))
            add(shelfButton("", Mark.EYE, Tone.QUIET, "预览", 32) { previewChapter() })
            add(shelfButton("", Mark.TOP, Tone.QUIET, "回到顶部", 32) { bodyScroll.verticalScrollBar.value = 0 })
        }
        return object : JPanel(null) {
            init { isOpaque = false; add(title); add(actions) }
            private val stacked get() = pages.width - writing.insets.left - writing.insets.right < actions.preferredSize.width + 238
            private fun actionHeight(): Int {
                val available = (pages.width - writing.insets.left - writing.insets.right).coerceAtLeast(1)
                return actionRows(actions.components, available).sumOf { row -> row.maxOf { it.preferredSize.height } + 2 }
            }
            override fun getPreferredSize() = Dimension(200, title.preferredSize.height + if (stacked) actionHeight() else 0)
            override fun doLayout() {
                val h = title.preferredSize.height
                val w = actions.preferredSize.width.coerceAtMost(width)
                title.setBounds(0, 0, if (stacked) width else (width - w - 6).coerceAtLeast(0), h)
                actions.setBounds(width - w, if (stacked) h else 3, w, if (stacked) actionHeight() else actions.preferredSize.height)
            }
        }
    }

    private fun summaryCard() = SurfacePanel(5).apply {
        background = palette.page
        outline = palette.page
        border = pad(9, 14, 9, 8)
        val header = panel(3).apply {
            add(panel(2).apply {
                add(label("章节梗概", 12, muted, true).apply { icon = Mark.DOCUMENT.icon(15, accent); iconTextGap = 6 }, BorderLayout.NORTH)
                add(summaryPreview)
            })
            add(JPanel(FlowLayout(FlowLayout.RIGHT, 4, 0)).apply {
                isOpaque = false
                add(summaryToggle.apply { iconTextGap = 4; foreground = accent })
            }, BorderLayout.EAST)
        }
        header.cursor = java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR)
        header.addMouseListener(object : java.awt.event.MouseAdapter() {
            override fun mouseClicked(e: java.awt.event.MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(e)) toggleSummary(!summaryInput.isVisible)
            }
        })
        add(header, BorderLayout.NORTH)
        add(summaryInput.apply {
            border = pad(2, 0, 0, 6)
            summary.background = palette.page
            summary.foreground = ink
            add(scroll(summary).apply { preferredSize = Dimension(100, 104) }, BorderLayout.NORTH)
            add(summaryTags)
            add(shelfButton("标签库与文风样本", Mark.BOOKMARK, Tone.QUIET, height = 30) {
                val root = libraryRoot
                if (root != null) shelfAction(this){
                    manageAssistantStyles(this, root, local.style,sampleSettings?.invoke(),sampleProfiles?.invoke().orEmpty()) { reloadTagLibrary() }
                }
            }, BorderLayout.SOUTH)
            isVisible = false
        })
    }

    private fun writingPane() = writing.apply {
        add(panel(5).apply {
            add(chapterHeading(), BorderLayout.NORTH)
            add(search)
        }, BorderLayout.NORTH)
        manuscript.add(summaryCard(), BorderLayout.NORTH)
        add(bodyScroll)
        add(panel(3).apply {
            add(panel(6).apply {
                border = pad(0, 4, 3, 4)
                add(notice.apply { font = EditorUi.font(13) })
                add(count.apply { font = EditorUi.font(13, true) }, BorderLayout.EAST)
            }, BorderLayout.NORTH)
            add(sheet.apply {
                isVisible = false
                border = pad(6, 12, 8, 12)
                add(panel().apply {
                    add(object : JComponent() {
                        override fun getPreferredSize() = Dimension(32, 6)
                        override fun paintComponent(g: java.awt.Graphics) = g.drawSmooth {
                            color = palette.line
                            fillRoundRect((width - 36) / 2, 0, 36, 4, 4, 4)
                        }
                    }, BorderLayout.NORTH)
                    add(sheetTitle.apply { iconTextGap = 8 })
                    add(shelfButton("", Mark.CLOSE, Tone.QUIET, "关闭面板  Esc", 30) { closePanel() }, BorderLayout.EAST)
                }, BorderLayout.NORTH)
                add(object : JPanel(BorderLayout()) {
                    init { isOpaque = false; add(sheetContent) }
                    override fun getPreferredSize(): Dimension {
                        val maxHeight = minOf((pages.height * 0.56).toInt() - 54,
                            pages.height - 315 - if (pages.width < 560) 34 else 0).coerceIn(100, 398)
                        val desired = if (activePanel == "工具箱") maxHeight else sheetContent.preferredSize.height
                        return Dimension(220, desired.coerceIn(100, maxHeight))
                    }
                })
            })
            add(object : JPanel(GridLayout(1, 5, 4, 0)) {
                override fun doLayout() {
                    bottomButtons.forEach { (caption, button) -> button.text = if (width < 285) "" else caption }
                    super.doLayout()
                }
            }.apply {
                isOpaque = false
                border = BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, palette.edge), pad(5, 0, 5, 0))
                for ((caption, mark) in sheetIcons) {
                    val button = shelfButton(caption, mark, Tone.QUIET, height = 52, iconSize = 21) {
                        if (caption == "一键排版") replaceBody(body.text) else showPanel(caption)
                    }.apply {
                        name = "editor.panel.$caption"
                        foreground = if (caption == "一键排版") accent else muted
                        border = pad(3, 0, 3, 0)
                        horizontalTextPosition = SwingConstants.CENTER
                        verticalTextPosition = SwingConstants.BOTTOM
                        iconTextGap = 3
                        font = EditorUi.font(13)
                    }
                    bottomButtons[caption] = button
                    add(button)
                }
            }, BorderLayout.SOUTH)
        }, BorderLayout.SOUTH)
    }

    private fun detailData(): ChapterDetailData? {
        val book = draft ?: return null
        val chapter = activeChapter() ?: return null
        val candidates = local.summaryTags[chapter.id].orEmpty().flatMap { it.tags }.distinct()
        return ChapterDetailData(book, chapter, local.chapterTags[chapter.id].orEmpty(), candidates)
    }

    private fun showChapterDetails() {
        val data = detailData() ?: return
        if (activeChapter()?.isOversized() == true) return
        detailsOpen = true
        closePanel()
        search.close(false)
        detailView.show(data)
        cards.show(pages, "details")
        detailView.revalidate(); detailView.repaint()
    }

    internal fun openChapter(id: String) {
        if (activeChapter()?.id != id) selectChapter(id)
    }

    private fun closeDetails() {
        if (!detailsOpen) return
        detailsOpen = false
        cards.show(pages, if (activeChapter() != null) "chapter" else "empty")
        body.requestFocusInWindow()
    }

    private fun refreshDetail() {
        if (!detailsOpen) return
        val data = detailData() ?: return
        detailView.updateAfterEdit(data)
    }

    private fun toggleDetailTag(tag: String, checked: Boolean) {
        val book = draft ?: return
        val chapter = activeChapter() ?: return
        val current = local.chapterTags[chapter.id].orEmpty().toMutableList()
        if (checked) { if (tag !in current) current += tag } else current.remove(tag)
        shelfAction(this) {
            commit(book, book, options = local.copy(chapterTags = local.chapterTags + (chapter.id to current)))
        }
        refreshDetail()
    }

    private fun reloadTagLibrary() {
        tagLibrary = runCatching { libraryRoot?.let { AssistantStyles(it).load() } }.getOrNull() ?: StyleSampleLibrary()
        activeChapter()?.let { refreshStatus(it) }
    }
    private fun toggleSummary(expanded: Boolean) {
        if (summaryInput.isVisible == expanded) return
        summaryInput.isVisible = expanded
        if (expanded) {
            closePanel()
            search.close(false)
            reloadTagLibrary()
            bodyScroll.verticalScrollBar.value = 0
        } else summaryTags.collapse()
        summaryPreview.isVisible = !expanded
        summaryToggle.text = if (expanded) "收起" else "展开"
        summaryToggle.icon = (if (expanded) Mark.UP else Mark.DOWN).icon(16)
        writing.revalidate(); writing.repaint()
    }

    private fun setPanel(key: String?) {
        activePanel = key
        sheet.isVisible = key != null
        bottomButtons.forEach { (name, btn) ->
            btn.isSelected = name == key
            btn.foreground = if (name == key || name == "一键排版") accent else muted
        }
        writing.revalidate(); writing.repaint()
    }

    private fun closePanel() = setPanel(null)

    private fun showPanel(key: String) {
        if (activePanel == key) return closePanel()
        search.close(false)
        toggleSummary(false)
        sheetTitle.text = key
        sheetTitle.icon = sheetIcons.getValue(key).icon(19, accent)
        sheetContent.removeAll()
        val view = when (key) {
            "样式", "排版" -> editorAppearancePanel(key == "样式", preferences, libraryRoot) {
                restorePreferences(it); onPreferencesChanged(it)
            }
            "查看" -> viewPanel()
            else -> toolbox.also { toolboxInitialized = true }
        }
        sheetContent.add(if (key == "工具箱") view else scroll(EditorColumn().apply {
            background = palette.card
            add(view, BorderLayout.NORTH)
        }))
        setPanel(key)
    }

    private fun viewPanel() = object : JPanel(GridLayout(0, 3, 8, 8)) {
        private val cols get() = if (pages.width < 360) 2 else 3
        override fun getPreferredSize(): Dimension {
            (layout as GridLayout).columns = cols
            return super.getPreferredSize()
        }
    }.apply {
        isOpaque = false; border = pad(5, 4, 6, 4)
        fun tile(caption: String, mark: Mark, action: () -> Unit) {
            add(shelfButton(caption, mark, if (mark == Mark.TRASH) Tone.DANGER else Tone.NORMAL,
                height = 66, iconSize = 20, action = action).apply {
                horizontalTextPosition = SwingConstants.CENTER
                verticalTextPosition = SwingConstants.BOTTOM
                iconTextGap = 5
                border = pad(2, 0, 2, 0)
                if (mark != Mark.TRASH) icon = mark.icon(20, accent)
            })
        }
        tile("查找替换", Mark.REPLACE, ::focusSearch)
        tile("全书查找", Mark.SEARCH, ::openBookSearch)
        tile("字数统计", Mark.STATS) {
            JOptionPane.showMessageDialog(dialogOwner(this), "字数 ${editorWordCount(body.text)}\n字符 ${body.text.length}\n段落 ${body.text.lines().count { it.isNotBlank() }}", "字数统计", JOptionPane.INFORMATION_MESSAGE)
        }
        tile("粘贴", Mark.PASTE) { body.paste() }
        tile("全选", Mark.SELECT) { closePanel(); body.requestFocusInWindow(); body.selectAll() }
        tile("清空", Mark.TRASH) {
            if (body.document.length > 0 && confirmDeletion(this, "本章正文", title.text, "可使用撤销恢复。")) body.replaceRange("", 0, body.document.length)
        }
    }

    private fun openBookSearch() {
        closePanel()
        val book = draft ?: return
        showChapterBookSearch(this, book) { id, offset ->
            selectChapter(id)
            body.caretPosition = offset.coerceIn(0, body.document.length)
            body.requestFocusInWindow()
        }
    }

    private fun showLimit() {
        notice.foreground = palette.danger
        notice.text = "未写入。标题限 4096 字符，梗概和正文各限 20 万字符。"
    }

    private fun refreshStatus(chapter: DraftChapter, words: Int = editorWordCount(chapter.content), refreshSummary: Boolean = true) {
        notice.foreground = muted
        notice.text = "本章  ·  ${chapter.content.length} 字符"
        notice.toolTipText = "正文和梗概各限 20 万字符"
        count.text = "$words 字"
        if (refreshSummary) {
            summaryPreview.text = chapter.summary.trim().replace('\n', ' ').ifBlank { "尚未添加章节梗概" }
            summaryPreview.foreground = if (chapter.summary.isBlank()) muted else ink
            if (summaryInput.isVisible) summaryTags.showSummary(chapter.summary, local.summaryTags[chapter.id].orEmpty(),
                local.summaryTags.values.flatten().flatMap { it.tags }.distinct(), tagLibrary, local.style, preferences.showSummaryTags)
        }
        search.refresh()
    }

    private fun loadChapter() {
        val chapter = activeChapter()
        val editable = chapter?.takeUnless { it.isOversized() }
        cursorTimer.stop(); loadingChapter = true
        history.load {
            title.text = chapter?.title.orEmpty()
            summary.text = editable?.summary.orEmpty()
            body.text = editable?.content.orEmpty()
            title.caretPosition = 0
            summary.caretPosition = 0
            body.applyAppearance(preferences, libraryRoot)
            body.caretPosition = (if (preferences.quickLocate) chapter?.let { positions[it.id] } ?: 0 else 0).coerceIn(0, body.document.length)
        }
        loadingChapter = false
        toggleSummary(false)
        bodyScroll.verticalScrollBar.value = 0
        if (body.caretPosition > 0) SwingUtilities.invokeLater {
            if (activeChapter()?.id == chapter?.id) body.modelToView2D(body.caretPosition)?.let { body.scrollRectToVisible(it.bounds) }
        }
        if (chapter == null || chapter.isOversized()) {
            empty.text = if (chapter == null) "还没有章节，按 Ctrl+Shift+N 新建章节" else "本章正文或梗概超过 20 万字符，已保留原稿并暂停编辑。"
            cards.show(pages, "empty")
        } else {
            refreshStatus(chapter)
            if (detailsOpen) {
                refreshDetail()
                cards.show(pages, "details")
            } else cards.show(pages, "chapter")
        }
        onChapterLoaded()
    }

    internal fun selectChapter(id: String) {
        val book = draft ?: return
        val next = book.chapters.indexOfFirst { it.id == id }
        if (next < 0 || next == chapterIndex) return
        rememberCursor()
        chapterIndex = next
        loadChapter()
        navigation.revealChapter(id)
    }

    private fun chapterChanged() {
        if (paused) return
        val book = draft ?: return
        val before = activeChapter() ?: return
        if (before.isOversized()) return showLimit()
        val titleValue = if (title.text == before.title.replace('\n', ' ')) before.title else title.text
        val after = before.copy(title = titleValue, summary = summary.text, content = body.text)
        if (after == before) return
        val updated = book.copy(chapters = book.chapters.toMutableList().apply { set(chapterIndex, after) })
        draft = updated
        local = local.copy(lastChapterId = after.id)
        val words = editorWordCount(after.content)
        navigation.updateChapter(updated, before.title != after.title, words)
        refreshStatus(after, words, before.summary != after.summary)
        if (detailsOpen) refreshDetail()
        onChange(updated)
        if (before.title != after.title) onChapterLoaded()
    }

    /** Resolve the writing target by ID before replacing any list. Reordering alone must not reload the text or undo history. */
    internal fun commit(base: BookDraft, next: BookDraft, selected: String? = null,
                        options: ShelfMeta = local, removed: Set<String> = emptySet()) {
        require(draft === base) { "书稿已经刷新，请重新打开编辑窗口。" }
        if (next == base && options == local) return
        val updated = if (next == base) base else next.validated().canonical()
        require(updated.id == base.id && base.removalsTo(updated) == removed) { "所选条目已变化，请重新选择。" }
        val previous = activeChapter()
        val target = updated.chapters.find { it.id == selected } ?: updated.chapters.find { it.id == previous?.id }
            ?: adjacentChapter(base, updated, previous?.id)
        val store = saveDetails
        local = store?.invoke(base, updated, removed, options) ?: options
        if (previous != null && previous.id != target?.id) positions[previous.id] = body.caretPosition
        positions.keys.removeAll(removed)
        draft = updated
        chapterIndex = updated.chapters.indexOfFirst { it.id == target?.id }
        val reveal = selected ?: target?.takeIf { previous?.id != it.id || previous.volumeId != it.volumeId }?.id
        navigation.showBook(updated, local, target?.id, reveal)
        if (previous?.id != target?.id || previous?.title != target?.title || previous?.content != target?.content ||
            previous?.summary != target?.summary) {
            if (previous?.id == target?.id && target != null) positions[target.id] = body.caretPosition
            loadChapter()
        }
        if (store == null && updated != base) onChange(updated)
    }

    private fun adjacentChapter(old: BookDraft, next: BookDraft, current: String?): DraftChapter? {
        if (next.chapters.isEmpty()) return null
        val kept = next.chapters.associateBy { it.id }
        val byVolume = old.chapters.groupBy { it.volumeId }
        val ordered = old.volumes.flatMap { byVolume[it.id].orEmpty() } + byVolume[null].orEmpty()
        val index = ordered.indexOfFirst { it.id == current }
        return ordered.drop(index + 1).firstNotNullOfOrNull { kept[it.id] }
            ?: ordered.asReversed().firstNotNullOfOrNull { kept[it.id] } ?: next.chapters.first()
    }

    private fun editBook() {
        val book = draft ?: return
        val name = input("书名", book.title)
        val intro = area("简介", 8).apply { text = book.intro; caretPosition = 0 }
        val form = panel(8).apply {
            preferredSize = Dimension(420, 280)
            add(panel(8).apply {
                add(label("书名"), BorderLayout.WEST)
                add(name)
            }, BorderLayout.NORTH)
            add(panel(6).apply {
                add(label("作品简介"), BorderLayout.NORTH)
                add(scroll(intro))
            })
        }
        editorDialog("编辑书籍", form) { commit(book, book.copy(title = name.text.trim(), intro = intro.text)) }
    }

    private fun catalogAction(action: CatalogAction, id: String?) = shelfAction(this) {
        val book = draft ?: return@shelfAction
        when (action) {
            CatalogAction.BOOK -> editDetails?.invoke() ?: editBook()
            CatalogAction.ADD_VOLUME -> editVolume(book, null)
            CatalogAction.ADD_CHAPTER -> newChapter(book, navigation.targetVolume(), true)
            CatalogAction.ADD_HERE -> newChapter(book, id, false)
            CatalogAction.RENAME_VOLUME -> editVolume(book, book.volumes.first { it.id == id })
            CatalogAction.VOLUME_MENU -> volumeMenu(book, book.volumes.first { it.id == id })
            CatalogAction.CHAPTER_MENU -> chapterMenu(book, book.chapters.first { it.id == id })
            CatalogAction.SORT -> sortVolumes(this, book) { commit(book, it) }
        }
    }

    internal fun editVolumeSummary(volume: DraftVolume, proposal: String? = null) {
        val book = draft ?: return
        if (volume !in book.volumes) return
        val summaries = local.volumeSummaries
        val text = area("卷梗概", 10).apply {
            name = "editor.volume.summary"; text = proposal ?: summaries[volume.id].orEmpty(); caretPosition = 0
        }
        val form = panel(9).apply {
            preferredSize = Dimension(452, 264)
            add(label(volume.title, 15, ink, true), BorderLayout.NORTH)
            add(scroll(text))
            add(label(if (proposal == null) "保存在本机，清空内容可移除梗概。" else "这是候选梗概。保存后替换本机卷梗概，取消可保留原文。", 12), BorderLayout.SOUTH)
        }
        shelfDialog(this, "整卷梗概", form, "保存", text, beforeAccept = {
            text.text.isNotBlank() || volume.id !in summaries || confirmDeletion(form, "卷梗概", volume.title,
                "仅移除本机梗概，卷内章节将保留。")
        }) {
            val updated = if (text.text.isBlank()) summaries - volume.id else summaries + (volume.id to text.text)
            commit(book, book, options = local.copy(volumeSummaries = updated))
        }
    }

    private fun volumeMenu(book: BookDraft, volume: DraftVolume) {
        val chapters = book.chapters.filter { it.volumeId == volume.id }
        val stats = navigation.volumeStats(volume.id, chapters.size)
        showDetailMenu(this, volume.title, "分卷管理 · $stats", Mark.FOLDER, listOf(
            DetailAction("整卷梗概", "查看或编辑本机卷梗概", Mark.DOCUMENT) {
                editVolumeSummary(volume)
            },
            DetailAction("排序", "调整分卷在目录中的顺序", Mark.SORT) { sortVolumes(this, book) { commit(book, it) } },
            DetailAction("重命名", "修改分卷标题", Mark.PEN) { editVolume(book, volume) },
            DetailAction("删除分卷", "删除分卷及其下的章节", Mark.TRASH, true) {
                if (confirmDeletion(this, "分卷", volume.title, "将同时移除本机卷梗概和卷内 ${chapters.size} 章的正文、梗概。手机端不受影响。")) {
                    commit(book, book.removeVolume(volume.id), removed = chapters.mapTo(mutableSetOf(volume.id)) { it.id },
                        options = local.copy(volumeSummaries = local.volumeSummaries - volume.id))
                }
            }
        ))
    }

    private fun chapterMenu(book: BookDraft, chapter: DraftChapter) {
        val heading = chapter.title.ifBlank { "未命名章节" }
        showDetailMenu(this, heading, "章节管理 · ${editorWordCount(chapter.content)} 字", Mark.DOCUMENT, listOf(
            DetailAction("章节详情", "查看字数、梗概、标签和正文预览", Mark.DOCUMENT) {
                shelfAction(this) {
                    selectChapter(chapter.id)
                    showChapterDetails()
                }
            },
            DetailAction("批量管理", "管理本卷章节，支持多选与排序", Mark.CHECKLIST) {
                manageChapters(this, book, chapter, libraryRoot) { result, removed ->
                    commit(book, result, removed = removed)
                }
            },
            DetailAction("重命名", "修改章节标题", Mark.PEN) {
                selectChapter(chapter.id)
                renameChapter()
            },
            DetailAction("删除章节", "删除本章正文与梗概", Mark.TRASH, true) {
                if (confirmDeletion(this, "章节", heading, "本机将移除此章的正文和梗概。手机端不受影响。")) {
                    commit(book, book.copy(chapters = book.chapters.filterNot { it.id == chapter.id }), removed = setOf(chapter.id))
                }
            }
        ))
    }

    private fun editVolume(book: BookDraft, existing: DraftVolume?) {
        val suggested = existing?.title ?: nextEditorTitle(book.volumePrefix, book.volumes.map { it.title })
        catalogName(this, if (existing == null) "新建分卷" else "重命名分卷", suggested) { value ->
            val volume = existing?.copy(title = value) ?: DraftVolume(title = value, order = (book.volumes.lastOrNull()?.order ?: -1) + 1)
            commit(book, book.copy(volumes = book.volumes.filterNot { it.id == volume.id } + volume), volume.id)
        }
    }

    private fun newChapter(book: BookDraft, target: String?, choose: Boolean) {
        createChapter(this, book, target, choose) { chapter ->
            commit(book, book.copy(chapters = book.chapters + chapter), chapter.id)
        }
    }

    private fun changeNotes(items: List<DraftOutline>, templates: Map<String, OutlineTemplate>, order: List<String>) {
        val book = requireNotNull(draft)
        val kept = items.mapTo(hashSetOf()) { it.id }
        val removed = book.outlines.mapNotNullTo(hashSetOf()) { it.id.takeUnless(kept::contains) }
        commit(book, book.copy(outlines = items), options = local.copy(outlineTemplates = templates, outlineCategoryOrder = order), removed = removed)
    }

    private fun editNote(id: String?, category: String) {
        val book = draft ?: return
        val note = if (id == null) DraftOutline(title = "", category = category, order = (book.outlines.lastOrNull()?.order ?: -1) + 1)
            else book.outlines.find { it.id == id } ?: return
        editOutline(note, id == null, local.outlineTemplates, saveTemplates = { templates ->
            commit(book, book, options = local.copy(outlineTemplates = templates))
        }, extraCategories = book.outlines.map { it.category }) { changed ->
            commit(book, book.copy(outlines = book.outlines.filterNot { it.id == note.id } + changed), changed.id)
        }
    }
}
