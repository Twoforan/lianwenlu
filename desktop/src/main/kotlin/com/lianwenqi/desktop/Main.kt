package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.muted
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.sync.BookDraft
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.util.concurrent.Executors
import javax.swing.BorderFactory
import javax.swing.ImageIcon
import javax.swing.JButton
import javax.swing.JFrame
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.SwingUtilities
import javax.swing.Timer

internal fun actionButton(text: String, primary: Boolean = false, run: () -> Unit) = JButton(text).apply {
    cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
    margin = java.awt.Insets(7, 14, 7, 14)
    if (primary) {
        background = palette.accent
        foreground = palette.onAccent
    }
    addActionListener { run() }
}

fun main() {
    if (!confirmFirstUse()) kotlin.system.exitProcess(0)
    val startup = LibraryStartup()
    val initial = runCatching { startup.open() }
    SwingUtilities.invokeLater {
        val opened = initial.getOrNull() ?: run {
            setupUi()
            resolveLibrary(startup, initial.exceptionOrNull()) ?: kotlin.system.exitProcess(0)
        }
        val state = opened.shelfData.state
        setupUi(state.nightMode, state.themeId)
        MainWindow(opened, startup.takeIf { it.packaged }).apply {
            // Only dispose after a successful flush. A failed save keeps the editor open.
            addWindowListener(object : WindowAdapter() {
                override fun windowClosed(e: WindowEvent) = kotlin.system.exitProcess(0)
            })
            isVisible = true
            if (startup.packaged) startUpdates()
        }
    }
}

internal class MainWindow @JvmOverloads constructor(
    private val library: Library, private val startup: LibraryStartup? = null
) : JFrame("炼文炉") {
    private val data = library.shelfData
    private val config = SessionModel(library.root)
    private val images = ShelfImages()
    private val center = panel()
    private var page = HomePage.SHELF
    private var current: BookDraft? = null
    private var dirty = false
    private val writer = Executors.newSingleThreadExecutor()
    private val saveState = label("已保存", 12)
    private val auto = Timer(600) { autosave() }.apply { isRepeats = false }
    private var editor = makeEditor()
    private var assistant = makeAssistant()
    private val chat = AssistantPanel(null, config, data, library = library, createBook = { bookForm(this, data, images, null) })
    private var shelf = makeShelf()
    private val updates = DesktopUpdateWindow(this) { installer ->
        if (syncDialog?.isDisplayable == true) {
            warn("请先结束同步并关闭局域网同步窗口，再安装更新。")
        } else if (assistant.hasActiveRequest || chat.hasActiveRequest || hasActiveWritingProject()) {
            warn("还有 AI 生成或分析任务在运行。请等任务完成或手动停止后再安装。")
        } else if (flush()) {
            // Keep the editor running if Windows fails to start the installer.
            ProcessBuilder(installer.toString()).directory(installer.parent.toFile()).start()
            exitApplication()
        }
    }

    fun startUpdates() = updates.start()

    init {
        iconImage = javaClass.getResource("/launcher.png")?.let { ImageIcon(it).image }
        defaultCloseOperation = DO_NOTHING_ON_CLOSE
        addWindowListener(object : WindowAdapter() {
            override fun windowClosing(e: WindowEvent) {
                if (!flush()) return
                if (data.state.closeToTray) return hideInTray()
                exitApplication()
            }
        })
        minimumSize = Dimension(910, 620)
        setSize(1180, 790)
        setLocationRelativeTo(null)
        rootPane.editorShortcut("ctrl S") { flush() }
        rootPane.editorShortcut("ctrl N", ::createBook)
        rootPane.editorShortcut("ctrl O") { home(HomePage.SHELF) }
        home(HomePage.SHELF)
        if (library.unreadable.isNotEmpty()) SwingUtilities.invokeLater {
            warn("有 ${library.unreadable.size} 个文件读取失败，原文件已保留。请检查书库及备份。\n" + library.unreadable.take(4).joinToString("\n"))
        }
    }

    private fun exitApplication() {
        updates.shutdown()
        editor.disposeEditor()
        assistant.cancel()
        chat.cancel()
        writer.shutdown()
        library.close()
        dispose()
    }

    private fun hideInTray() {
        fun unavailable() {
            if (JOptionPane.showConfirmDialog(dialogOwner(this), "当前无法显示托盘图标，是否直接退出炼文炉？", "后台运行",
                    JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) exitApplication()
        }
        if (!java.awt.SystemTray.isSupported() || iconImage == null) return unavailable()
        val tray = java.awt.SystemTray.getSystemTray()
        val icon = java.awt.TrayIcon(iconImage, "炼文炉").apply { isImageAutoSize = true }
        fun restore() {
            tray.remove(icon)
            isVisible = true
            extendedState = extendedState and ICONIFIED.inv()
            toFront()
        }
        icon.addActionListener { restore() }
        icon.popupMenu = java.awt.PopupMenu().apply {
            add(java.awt.MenuItem("打开炼文炉").apply { addActionListener { restore() } })
            add(java.awt.MenuItem("退出").apply { addActionListener {
                if (flush()) { tray.remove(icon); exitApplication() } else restore()
            } })
        }
        try {
            tray.add(icon)
            isVisible = false
        } catch (failure: Exception) {
            tray.remove(icon)
            unavailable()
        }
    }

    private fun makeEditor(): EditorPanel = EditorPanel { book ->
        current = book
        title = "${book.title}  ·  炼文炉"
        dirty = true
        saveState.foreground = muted
        saveState.text = "待保存"
        auto.restart()
    }.also { panel ->
        panel.libraryRoot = library.root
        panel.sampleSettings = { AiSettings(AssistantModelProfiles(library.root),config,data) }
        panel.sampleProfiles = { data.state.styles.keys }
        panel.restorePreferences(data.state.editorPreferences)
        panel.onPreferencesChanged = { settings -> shelfAction(panel) { data.update { it.copy(editorPreferences = settings) } } }
        panel.onCursorChanged = { bookId, chapterId, cursor ->
            shelfAction(panel) {
                val meta = data.meta(bookId)
                if (meta.chapterCursors[chapterId] != cursor) data.update {
                    it.copy(books = it.books + (bookId to meta.copy(chapterCursors = meta.chapterCursors + (chapterId to cursor))))
                }
            }
        }
        panel.onOpenAssistant = { if (assistant.parent !== editor.parent) toggleAssistant() }
        panel.saveAfterWrite = ::flush
        panel.onOutlineVersions = {
            if (flush()) panel.currentBook()?.let { book ->
                outlineHistoryDialog(panel, data, book) { snapshot, meta ->
                    val next = book.copy(outlines = snapshot.items)
                    panel.commit(book, next, options = snapshot.applyTo(meta), removed = book.removalsTo(next))
                    assistant.refreshProfile()
                }
            }
        }
        panel.onChapterLoaded = { if (panel.split.assistantVisible) assistant.refreshProfile() }
        panel.onAiGenerate = { prompt, reply ->
            if (!panel.split.assistantVisible) toggleAssistant()
            assistant.generateUtility(prompt, reply)
        }
        panel.onAssistantPreset = { text ->
            if (assistant.parent !== editor.parent) toggleAssistant()
            assistant.presetPrompt(text)
        }
        panel.onPreview = {
            if (flush()) current?.let { book ->
                val preview = javax.swing.JDialog(this, "章节预览", java.awt.Dialog.ModalityType.APPLICATION_MODAL)
                preview.contentPane = BookPreview(book, { preview.dispose() }, panel.activeChapter()?.id) { id ->
                    preview.dispose()
                    // A modal preview still dispatches AI replies. Navigate in the live draft, never reload its old copy.
                    if (panel === editor && current?.id == book.id) panel.selectChapter(id)
                }
                preview.setSize(width.coerceAtLeast(910), height.coerceAtLeast(620))
                preview.setLocationRelativeTo(dialogOwner(this))
                preview.isVisible = true
                preview.dispose()
            }
        }
        panel.split.restore(data.state.sidebarWidth, data.state.sidebarCollapsed)
        panel.split.onResize = { width, collapsed ->
            shelfAction(panel) { data.update { it.copy(sidebarWidth = width, sidebarCollapsed = collapsed) } }
        }
        panel.editDetails = {
            if (flush()) {
                val book = requireNotNull(current)
                bookForm(panel, data, images, book)?.let { saved ->
                    current = saved
                    title = "${saved.title}  ·  炼文炉"
                    panel.openBook(saved, data.meta(saved.id), null)
                    assistant.refreshProfile()
                }
            }
        }
        panel.saveDetails = ::saveDetails
    }

    /** Finish earlier text edits first so a deletion backup includes the most recent typing. */
    private fun saveDetails(base: BookDraft, next: BookDraft, removed: Set<String>, meta: ShelfMeta): ShelfMeta {
        require(base == current) { "书稿已变化，请重新打开。" }
        auto.stop()
        val saved = try {
            writer.submit<ShelfMeta> {
                if (dirty) library.save(base)
                library.saveEditorChange(base, next, removed, meta)
            }.get()
        } catch (error: Exception) {
            if (dirty) auto.restart()
            throw IllegalArgumentException("未保存本次操作。${error.cause?.message ?: error.message}", error)
        }
        current = next
        dirty = false
        title = "${next.title}  ·  炼文炉"
        saveState.foreground = muted
        saveState.text = "已保存"
        return saved
    }

    private fun makeAssistant(): AssistantPanel = AssistantPanel(editor, config, data,
        binding = { current?.let { data.meta(it.id) } ?: ShelfMeta() },
        onFullScreen = ::setAssistantFull, onToggleTheme = ::toggleThemeFromAssistant)

    private fun makeShelf(): ShelfPanel = ShelfPanel(library, images, ::openBook, ::preview, ::sync, ::toggleTheme)

    private fun warn(text: String?) = JOptionPane.showMessageDialog(dialogOwner(this), text ?: "操作失败", "炼文炉", JOptionPane.WARNING_MESSAGE)

    private fun autosave() {
        val draft = current ?: return
        if (!dirty) return
        saveState.text = "保存中…"
        writer.execute {
            val result = runCatching { library.save(draft) }
            SwingUtilities.invokeLater {
                if (current === draft && dirty) {
                    dirty = result.isFailure
                    saveState.foreground = if (dirty) palette.danger else muted
                    saveState.text = if (dirty) "保存失败，点击保存重试" else "已自动保存"
                }
            }
        }
    }

    /** Switching book, pairing and closing all wait for the last queued editor write. */
    private fun flush(): Boolean {
        auto.stop()
        val draft = current ?: return true
        if (!dirty) return true
        return try {
            writer.submit { library.save(draft) }.get()
            dirty = false
            saveState.foreground = muted
            saveState.text = "已保存"
            true
        } catch (e: Exception) {
            saveState.text = "保存失败"
            warn("未保存，当前稿仍在窗口中。请先导出 TXT。\n${e.cause?.message ?: e.message}")
            false
        }
    }

    private fun home(target: HomePage) {
        if (!flush()) return
        if (page == HomePage.CHAT && target != page) chat.cancel()
        val fromEditor = current != null
        if (fromEditor) assistant.resetBook()
        if (fromEditor) editor.pauseEditor()
        current = null
        title = "炼文炉"
        page = target
        val rail = navigationRail(page, iconImage, ::home, ::sync, ::folder)
        val view = when (page) {
            HomePage.SHELF -> shelf.apply { refresh() }
            HomePage.CHAT -> chat.apply { enterHome() }
            HomePage.SETTINGS -> homeSettings(library, startup, config, ::applyTheme, {
                shelf.refresh()
                home(HomePage.SETTINGS)
            }, ::sync, ::openMemory, updates::check)
            HomePage.MODELS, HomePage.PROMPTS -> aiPage(library, config, page)
        }
        showPage(panel().apply { add(rail, BorderLayout.WEST); add(view) })
    }

    private fun showPage(view: JPanel) {
        center.removeAll()
        center.add(view)
        if (center.parent == null) add(center)
        center.revalidate()
        center.repaint()
    }

    private fun openMemory() {
        selectChatBook(this, library, { bookForm(this, data, images, null) }, "选择要管理长期记忆的书籍", false) { book ->
            if (book != null) {
                openBook(book)
                toggleAssistant()
                assistant.openMemorySettings(assistant)
            }
        }
    }

    private fun toggleTheme() = shelfAction(this) {
        data.update { it.copy(nightMode = !it.nightMode) }
        applyTheme()
    }

    private fun rebuildEditor() {
        // Save any partial reply and invalidate queued completions before another editor owns this book.
        assistant.cancel()
        editor.disposeEditor()
        editor = makeEditor()
        assistant = makeAssistant()
    }

    private fun applyTheme() {
        setupUi(data.state.nightMode, data.state.themeId)
        SwingUtilities.updateComponentTreeUI(this)
        rebuildEditor()
        val query = shelf.query
        shelf = makeShelf().also { if (query.isNotEmpty()) it.query = query }
        chat.refreshTheme()
        home(page)
    }

    private fun preview(book: BookDraft) {
        if (book.chapters.isEmpty()) return warn("该书还没有章节")
        title = "${book.title}  ·  预览"
        showPage(BookPreview(book, { home(HomePage.SHELF) }) { chapterId ->
            // A sync can replace the shelf copy while this read-only page is open.
            val latest = library.shelf().find { it.id == book.id }
            if (latest == null) home(HomePage.SHELF) else openBook(latest, chapterId)
        })
    }

    private fun openBook(book: BookDraft, requestedChapter: String? = null) {
        if (current?.id != book.id) assistant.resetBook()
        assistant.resetFullScreen()
        current = book
        dirty = false
        title = "${book.title}  ·  炼文炉"
        saveState.foreground = muted
        saveState.text = "已保存"
        editor.openBook(book, data.meta(book.id), requestedChapter)
        editor.split.assistantVisible = false
        val bar = JPanel(BorderLayout()).apply {
            background = palette.card
            border = BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, palette.edge), pad(8, 10, 8, 10))
            add(flow().apply {
                add(shelfButton("书架", Mark.BACK, Tone.QUIET) { home(HomePage.SHELF) })
                add(shelfButton("新建章节", Mark.ADD, Tone.ACTIVE) { shelfAction(editor) { editor.createChapter() } })
            }, BorderLayout.WEST)
            add(flow(7, FlowLayout.RIGHT).apply {
                add(saveState)
                add(shelfButton("保存", Mark.SAVE, Tone.QUIET) { flush() })
                add(shelfButton("导出 TXT", Mark.DOWNLOAD, Tone.QUIET) { current?.let { exportTxt(this@MainWindow, library.root, it) } })
                add(shelfButton("局域网同步", Mark.SYNC, Tone.QUIET, action = ::sync))
                add(shelfButton("AI 助手", Mark.CHAT, Tone.PRIMARY, action = ::toggleAssistant))
            }, BorderLayout.EAST)
        }
        val workspace = panel().apply { add(editor) }
        showPage(panel().apply { add(bar, BorderLayout.NORTH); add(workspace) })
    }

    private fun toggleAssistant() {
        val workspace = (editor.parent as? JPanel) ?: (assistant.parent as? JPanel) ?: return
        if (assistant.parent === workspace) {
            workspace.remove(assistant)
            if (editor.parent !== workspace) workspace.add(editor, BorderLayout.CENTER)
            assistant.resetFullScreen()
        } else {
            assistant.refreshProfile()
            workspace.add(assistant, BorderLayout.EAST)
        }
        editor.split.assistantVisible = assistant.parent === workspace
        workspace.revalidate()
        workspace.repaint()
    }

    private fun setAssistantFull(full: Boolean) {
        val workspace = (editor.parent as? JPanel) ?: (assistant.parent as? JPanel) ?: return
        if (full) {
            workspace.remove(editor); workspace.remove(assistant)
            workspace.add(assistant, BorderLayout.CENTER)
        } else {
            workspace.remove(assistant); workspace.remove(editor)
            workspace.add(editor, BorderLayout.CENTER)
            workspace.add(assistant, BorderLayout.EAST)
        }
        editor.split.assistantVisible = true
        workspace.revalidate(); workspace.repaint()
    }

    private fun toggleThemeFromAssistant() = shelfAction(this) {
        val book = current ?: return@shelfAction
        if (!flush()) return@shelfAction
        val chapterId = editor.activeChapter()?.id
        val assistantOpen = assistant.parent != null
        val wasFull = assistant.isFullScreen
        data.update { it.copy(nightMode = !it.nightMode) }
        setupUi(data.state.nightMode, data.state.themeId)
        SwingUtilities.updateComponentTreeUI(this)
        rebuildEditor()
        chat.refreshTheme()
        val query = shelf.query
        shelf = makeShelf().also { if (query.isNotEmpty()) it.query = query; it.refresh() }
        openBook(current ?: book, chapterId)
        if (assistantOpen) {
            toggleAssistant()
            if (wasFull) assistant.openFullScreen()
            assistant.refreshProfile()
        }
    }

    private fun createBook() {
        if (!flush()) return
        val result = bookForm(this, data, images, null) ?: return
        home(HomePage.SHELF)
        shelf.reveal(result)
    }

    private fun folder() {
        val before = startup?.pendingRoot
        val view = libraryFolderBar(library, startup, expanded = true)
        view.preferredSize = Dimension(724, 304)
        JOptionPane.showMessageDialog(dialogOwner(this), view, "书库位置", JOptionPane.PLAIN_MESSAGE)
        if (page == HomePage.SETTINGS && before != startup?.pendingRoot) home(page)
    }

    private var syncDialog: SyncDialog? = null
    private fun sync() {
        if (!flush()) return
        shelfAction(this) {
            val dialog = syncDialog?.takeIf { it.isDisplayable } ?: SyncDialog(this,library,
                DesktopShelf(library,::flush) { book ->
                    if (current?.id == book.id) {
                        assistant.resetBook()
                        openBook(book)
                    } else if (current == null) shelf.refresh()
                }).also { syncDialog = it }
            dialog.isVisible = true
            dialog.toFront()
        }
    }
}
