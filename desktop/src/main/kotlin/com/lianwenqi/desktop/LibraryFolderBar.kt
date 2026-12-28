package com.lianwenqi.desktop

import java.awt.BorderLayout
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.nio.file.Files
import java.nio.file.Path
import javax.swing.JPanel

internal fun libraryFolderBar(library: Library, startup: LibraryStartup?, expanded: Boolean = false): LibraryFolderBar =
    LibraryFolderBar(library.root, titles = library.shelf().associate { it.id to it.title }, expanded = expanded).apply {
        if (startup != null) enableSelection(library, startup)
    }

/** A failure to start a file manager does not change the active library or its write status. */
internal class LibraryFolderBar(
    private val root: Path,
    openFolder: (Path) -> Unit = ::openLibraryFolder,
    copyPath: (String) -> Unit = { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(it), null) },
    private val titles: Map<String, String> = emptyMap(),
    expanded: Boolean = false
) : JPanel(BorderLayout(0, 6)) {
    private val pathField = EditorUi.input("书库完整路径", root.toString()).apply {
        name = "library.path"
        isEditable = false
        toolTipText = text
        caretPosition = text.length
    }
    private val hint = EditorUi.label("更新或搬家前，请先备份整个书库文件夹。", 12).apply { name = "library.hint" }
    private val footer = EditorUi.panel(6).apply { add(hint) }
    private val listing = EditorUi.area("书库文件清单", 7, 13).apply {
        name = "library.files"
        isEditable = false
        border = EditorUi.pad(8, 10, 8, 10)
    }
    private val details = EditorUi.scroll(listing).apply { isVisible = false }
    private val toggle = EditorUi.button("查看书库") { showDetails(!details.isVisible) }

    init {
        isOpaque = false
        val controls = EditorUi.panel(6).apply {
            add(toggle, BorderLayout.WEST)
            add(EditorUi.button("复制路径") {
                try {
                    copyPath(pathField.text)
                    hint.text = "路径已复制，粘贴到文件资源管理器的地址栏并按回车。"
                } catch (_: Exception) {
                    selectPath("剪贴板暂不可用，已选中路径，可按 Ctrl+C 复制。")
                }
            })
            add(EditorUi.button("打开书库目录") {
                showDetails(true)
                try {
                    openFolder(root)
                    hint.text = "若文件夹没有打开，请复制路径，粘贴到文件资源管理器的地址栏。"
                } catch (_: Exception) {
                    selectPath("系统未能打开文件夹。请复制上方路径，在文件资源管理器的地址栏粘贴后按回车。")
                }
            }, BorderLayout.EAST)
        }
        add(EditorUi.panel(8).apply {
            add(EditorUi.label("当前书库"), BorderLayout.WEST)
            add(pathField)
            add(controls, BorderLayout.EAST)
        }, BorderLayout.NORTH)
        add(details)
        add(footer, BorderLayout.SOUTH)
        if (expanded) showDetails(true)
    }

    fun enableSelection(library: Library, startup: LibraryStartup) {
        val next = EditorUi.input("下次启动使用的书库").apply { isEditable = false }
        val pending = EditorUi.panel(8)
        fun refresh() {
            val target = startup.pendingRoot
            pending.isVisible = target != null
            next.text = target?.toString().orEmpty()
            next.toolTipText = next.text
            hint.text = if (target == null) "更新或搬家前，请先备份整个书库文件夹。"
                else "当前仍使用原书库。请完全退出后重开，后台运行时请从托盘退出。"
            revalidate()
            repaint()
        }
        pending.add(EditorUi.label("下次启动"), BorderLayout.WEST)
        pending.add(next)
        pending.add(EditorUi.button("撤销更换") {
            shelfAction(this) {
                startup.selectForNextLaunch(library, root)
                refresh()
            }
        }, BorderLayout.EAST)
        footer.add(pending, BorderLayout.NORTH)
        footer.add(shelfButton("更换书库", Mark.FOLDER, Tone.ACTIVE) {
            chooseLibrary(this, startup, root) { startup.selectForNextLaunch(library, it) }
            refresh()
        }, BorderLayout.EAST)
        refresh()
    }

    private fun showDetails(expanded: Boolean) {
        details.isVisible = expanded
        toggle.text = if (expanded) "收起清单" else "查看书库"
        toggle.toolTipText = toggle.text
        if (expanded) {
            listing.text = describeLibrary()
            listing.caretPosition = 0
        }
        revalidate()
        repaint()
    }

    /** Match filenames against the shelf already in memory. Never open manuscript or backup contents. */
    private fun describeLibrary(): String = buildString {
        appendLine(root)
        fun section(label: String, folder: Path, vararg extensions: String) {
            val names = try {
                Files.newDirectoryStream(folder).use { files ->
                    files.map { it.fileName.toString() }.filter { name -> extensions.any { name.endsWith(it, ignoreCase = true) } }.sorted()
                }
            } catch (_: java.io.IOException) {
                appendLine("$label　无法读取目录")
                return
            } catch (_: java.nio.file.DirectoryIteratorException) {
                appendLine("$label　无法读取目录")
                return
            } catch (_: SecurityException) {
                appendLine("$label　无法读取目录")
                return
            }
            appendLine("$label　${names.size} 份")
            for (name in names) {
                val title = if (extensions.singleOrNull() == ".json") titles[name.substringBefore('.')] else null
                append("    ")
                if (title != null) append("《${title.take(64)}》  ")
                appendLine(name)
            }
        }
        section("书稿 · books", root.resolve("books"), ".json")
        section("备份 · backups", root.resolve("backups"), ".json")
        val exports = root.resolve("exports")
        if (Files.isDirectory(exports, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            section("导出 · exports", exports, *ShelfExportFormat.entries.map { ".${it.extension}" }.toTypedArray())
        }
        section("导出 · 书库根目录", root, ".txt")
    }

    private fun selectPath(message: String) {
        pathField.requestFocusInWindow()
        pathField.selectAll()
        hint.text = message
    }
}

internal fun openLibraryFolder(root: Path) {
    require(Files.isDirectory(root))
    if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) {
        val windows = Path.of(requireNotNull(System.getenv("SystemRoot")))
        require(windows.isAbsolute)
        // Use the system Explorer with a single path argument. No shell or command string.
        ProcessBuilder(windows.resolve("explorer.exe").toString(), root.toAbsolutePath().toString())
            .redirectInput(ProcessBuilder.Redirect.INHERIT)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
    } else {
        Desktop.getDesktop().open(root.toFile())
    }
}
