package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.label
import com.lianwenqi.desktop.EditorUi.pad
import com.lianwenqi.desktop.EditorUi.panel
import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftOutline
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dialog
import java.awt.GridLayout
import java.awt.Toolkit
import java.awt.Window
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ExecutionException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.swing.JDialog
import javax.swing.JFileChooser
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JProgressBar
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.SwingWorker
import javax.swing.filechooser.FileNameExtensionFilter
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToStream

internal enum class ShelfExportFormat(val extension: String, val description: String, private val suffix: String = "") {
    TXT("txt", "TXT　整本正文 · UTF-8 纯文本"),
    WORD("doc", "Word　整本正文 · Word / WPS 兼容 .doc"),
    PDF("pdf", "PDF　整本正文 · A4 分页"),
    OUTLINES("json", "JSON　全部大纲条目", "_世界书"),
    BY_TAG("zip", "ZIP　按标签分别生成 JSON", "_世界书_按标签");

    fun fileName(title: String) = "${safeStem(title)}$suffix.$extension"
}

internal fun exportFromShelf(parent: Component, root: Path, book: BookDraft) = onShelfEdt {
    val pane = JOptionPane(null, JOptionPane.PLAIN_MESSAGE, JOptionPane.DEFAULT_OPTION, null, arrayOf("取消"))
    val title = book.title.takeStem(22) + if (book.title.length > 22) "…" else ""
    pane.message = panel(8).apply {
        border = pad(2, 4, 6, 4)
        add(label("《$title》", 16, palette.ink, true), BorderLayout.NORTH)
        add(JPanel(GridLayout(0, 1, 0, 6)).apply {
            isOpaque = false
            for (format in ShelfExportFormat.entries) {
                if (format == ShelfExportFormat.TXT) add(label("导出书籍正文", 13, palette.muted, true))
                if (format == ShelfExportFormat.OUTLINES) add(label("导出世界书", 13, palette.muted, true))
                add(shelfButton(format.description, tone = Tone.ACTIVE, height = 40) {
                    pane.value = format
                }.apply { horizontalAlignment = SwingConstants.LEFT })
            }
        })
    }
    val dialog = pane.createDialog(parent, "导出书籍")
    dialog.isVisible = true
    dialog.dispose()
    (pane.value as? ShelfExportFormat)?.let { chooseShelfFile(parent, root, book, it) }
}

internal fun exportTxt(parent: Component, root: Path, book: BookDraft) = onShelfEdt {
    chooseShelfFile(parent, root, book, ShelfExportFormat.TXT)
}

internal fun shareFromShelf(parent: Component, root: Path, book: BookDraft) = onShelfEdt {
    shelfWork(parent, "正在准备分享文件…", {
        copyShelfTxt(root, book, Toolkit.getDefaultToolkit().systemClipboard)
    }) { path ->
        JOptionPane.showMessageDialog(dialogOwner(parent),
            "已将 ${path.fileName} 文件复制到系统剪贴板。\n请在退出炼文炉前，在聊天窗口或文件夹中按 Ctrl+V 粘贴。\n未发送给任何人，临时文件将在正常退出时清理。",
            "分享本书", JOptionPane.INFORMATION_MESSAGE)
    }
}

private fun onShelfEdt(block: () -> Unit) {
    if (SwingUtilities.isEventDispatchThread()) block() else SwingUtilities.invokeLater(block)
}

internal fun chooseShelfFile(parent: Component, root: Path, book: BookDraft, format: ShelfExportFormat) {
    // Allow rescue to another folder when the portable library isn't writable.
    shelfWork(parent, "正在准备导出…", {
        runCatching { exportDirectory(root) }.getOrElse { root.toAbsolutePath().parent ?: root }
    }) { directory ->
        val chooser = JFileChooser(directory.toFile()).apply {
            dialogTitle = "导出 ${format.extension.uppercase(Locale.ROOT)}"
            isAcceptAllFileFilterUsed = false
            fileFilter = FileNameExtensionFilter("${format.description} (*.${format.extension})", format.extension)
            selectedFile = directory.resolve(format.fileName(book.title)).toFile()
            approveButtonText = "保存"
        }
        if (chooser.showSaveDialog(dialogOwner(parent)) != JFileChooser.APPROVE_OPTION) return@shelfWork
        val requested = chooser.selectedFile.toPath()
        shelfWork(parent, "正在导出 ${format.extension.uppercase(Locale.ROOT)}…", { progress ->
            saveShelfExport(root, requested, book, format) { existing ->
                var replace = false
                SwingUtilities.invokeAndWait {
                    replace = JOptionPane.showOptionDialog(dialogOwner(progress), "文件已存在，确认覆盖吗？\n$existing",
                        "覆盖文件", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE, null,
                        arrayOf("覆盖", "取消"), "取消") == 0
                }
                replace
            }
        }) { path ->
            if (path != null) JOptionPane.showMessageDialog(dialogOwner(parent), "已保存到\n$path", "导出完成", JOptionPane.INFORMATION_MESSAGE)
        }
    }
}

/** A modal dialog keeps Swing's event loop alive and prevents closing the library during publication. */
private fun <T> shelfWork(parent: Component, message: String, task: (Component) -> T, onSuccess: (T) -> Unit) {
    val owner = parent as? Window ?: SwingUtilities.getWindowAncestor(parent)
    val busyDialog = JDialog(owner, "炼文炉", Dialog.ModalityType.APPLICATION_MODAL).apply {
        defaultCloseOperation = JDialog.DO_NOTHING_ON_CLOSE
        contentPane = panel(12).apply {
            isOpaque = true
            border = pad(22, 28, 22, 28)
            add(label(message, 14, palette.ink), BorderLayout.NORTH)
            add(JProgressBar().apply { isIndeterminate = true; foreground = palette.accent })
        }
        pack()
        setLocationRelativeTo(dialogOwner(parent))
    }
    object : SwingWorker<T, Unit>() {
        override fun doInBackground() = task(busyDialog)
        override fun done() {
            busyDialog.dispose()
            try {
                onSuccess(get())
            } catch (e: Exception) {
                val cause = if (e is ExecutionException) e.cause ?: e else e
                JOptionPane.showMessageDialog(dialogOwner(parent), "操作未完成。\n${cause.message ?: "请检查保存位置、磁盘空间和访问权限。"}",
                    "炼文炉", JOptionPane.ERROR_MESSAGE)
            }
        }
    }.execute()
    busyDialog.isVisible = true
}

private fun exportDirectory(root: Path): Path {
    val directory = root.toRealPath().resolve("exports")
    Files.createDirectories(directory)
    require(Files.isDirectory(directory, NOFOLLOW_LINKS) && directory.toRealPath() == directory) { "导出目录不能是链接，请另选位置。" }
    return directory
}

private val illegalName = Regex("""[\\/:*?"<>|\x00-\x1f]""")
private val deviceName = Regex("""(?i)CON|PRN|AUX|NUL|CONIN\$|CONOUT\$|CLOCK\$|(?:COM|LPT)[0-9¹²³]""")
private fun isDevice(name: String) = deviceName.matches(name.substringBefore('.').trimEnd())
private fun String.takeStem(max: Int) = take(max).dropLastWhile { it.isHighSurrogate() }
private fun safeStem(text: String): String {
    val name = text.replace(illegalName, "_").replace(Regex("""\s"""), "_").trim('.').takeStem(60).trimEnd('.').ifBlank { "未命名" }
    return if (isDevice(name)) "_${name.takeStem(59)}" else name
}

private fun checkedDestination(root: Path, requested: Path, format: ShelfExportFormat): Path {
    val file = requested.toAbsolutePath().normalize()
    val name = requireNotNull(file.fileName) { "请选择文件。" }.toString()
    require(name.isNotBlank() && !isDevice(name) && !illegalName.containsMatchIn(name) && !name.endsWith('.') && !name.endsWith(' ')) {
        "文件名不适用于 Windows，请重新命名。"
    }
    val library = root.toAbsolutePath().normalize()
    val realRoot = library.toRealPath()
    val directory = file.parent.toRealPath()
    // Check both names: a junction can lead out of exports, or an external alias can lead into books / backups.
    if (file.parent.startsWith(library) || directory.startsWith(realRoot)) {
        require(directory == realRoot.resolve("exports") && (!file.parent.startsWith(library) || file.parent == library.resolve("exports"))) {
            "为保护书稿和备份，请保存到书库的 exports 文件夹或书库之外。"
        }
    }
    val protectedDirs = listOf(realRoot, realRoot.resolve("books"), realRoot.resolve("backups"))
    require(protectedDirs.none { Files.exists(it) && Files.isSameFile(directory, it) }) {
        "不能把导出文件保存到书库根目录、书稿或备份目录。"
    }
    val extension = ".${format.extension}"
    return directory.resolve(if (name.endsWith(extension, true)) name else name + extension)
}

private fun existingFile(path: Path): BasicFileAttributes? = try {
    Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS).also {
        require(it.isRegularFile && !it.isSymbolicLink) { "不能覆盖链接或目录，请另选文件。" }
    }
} catch (_: NoSuchFileException) { null }

/** Recheck the destination after encoding, before publishing the temporary file. Declining replacement writes nothing. */
internal fun saveShelfExport(
    root: Path, requested: Path, book: BookDraft, format: ShelfExportFormat, confirmReplace: (Path) -> Boolean = { false }
): Path? {
    val path = checkedDestination(root, requested, format)
    val previous = existingFile(path)
    if (previous != null && !confirmReplace(path)) return null
    publishShelfFile(path, book, format, previous) {
        check(checkedDestination(root, requested, format) == path) { "保存位置已改变，请重新选择。" }
    }
    return path
}

private fun publishShelfFile(
    path: Path, book: BookDraft, format: ShelfExportFormat, previous: BasicFileAttributes? = null, checkLocation: () -> Unit = {}
) {
    val temp = Files.createTempFile(path.parent, ".lwl-export-", ".tmp")
    try {
        FileChannel.open(temp, WRITE, NOFOLLOW_LINKS).use { file ->
            val output = object : BufferedOutputStream(Channels.newOutputStream(file)) {
                override fun close() = flush() // A ZIP or Writer may close its stream before force().
            }
            output.use { encodeShelfBook(book, format, it) }
            file.force(true)
        }
        checkLocation()
        val current = existingFile(path)
        check(previous?.fileKey() == current?.fileKey() && previous?.size() == current?.size() &&
            previous?.lastModifiedTime() == current?.lastModifiedTime() && previous?.creationTime() == current?.creationTime()) {
            "目标文件已改变，未覆盖。请重新选择。"
        }
        if (previous == null) {
            // ATOMIC_MOVE may replace even without REPLACE_EXISTING. A hard link is atomic and create-only on NTFS.
            try {
                Files.createLink(path, temp)
                return
            } catch (_: UnsupportedOperationException) {
                // Removable FAT/exFAT media may not support links.
            } catch (e: FileSystemException) {
                if (!Files.notExists(path, NOFOLLOW_LINKS)) throw e
            }
        }
        Files.move(temp, path, ATOMIC_MOVE, REPLACE_EXISTING)
    } finally {
        Files.deleteIfExists(temp)
    }
}

/** Explorer and chat clients can paste this as a file. No application or network service is opened. */
internal fun copyShelfTxt(root: Path, book: BookDraft, clipboard: Clipboard): Path {
    val directory = Files.createTempDirectory(root.toRealPath(), ".share-")
    val path = directory.resolve(ShelfExportFormat.TXT.fileName(book.title))
    try {
        publishShelfFile(path, book, ShelfExportFormat.TXT)
        directory.toFile().deleteOnExit()
        path.toFile().deleteOnExit()
        clipboard.setContents(object : Transferable {
            override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor)
            override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.javaFileListFlavor
            override fun getTransferData(flavor: DataFlavor): Any {
                if (!isDataFlavorSupported(flavor)) throw UnsupportedFlavorException(flavor)
                return listOf(path.toFile())
            }
        }, null)
        return path
    } catch (e: Exception) {
        Files.deleteIfExists(path)
        Files.deleteIfExists(directory)
        if (e is IllegalStateException) throw IOException("剪贴板暂不可用，请稍后重试或导出 TXT。", e)
        throw e
    }
}

internal enum class ShelfBlock { TITLE, INTRO, VOLUME, CHAPTER, BODY }

/** Each nonempty volume appears once. Unassigned chapters follow all volumes. Never include summaries or notes. */
internal fun BookDraft.shelfBlocks(emit: (ShelfBlock, String) -> Unit) {
    emit(ShelfBlock.TITLE, title)
    if (intro.isNotBlank()) emit(ShelfBlock.INTRO, intro)
    val ordered = canonical()
    val ids = ordered.volumes.mapTo(hashSetOf()) { it.id }
    val groups = ordered.chapters.groupBy { if (it.volumeId in ids) it.volumeId else null }
    fun chaptersIn(id: String?) {
        for (chapter in groups[id].orEmpty()) {
            emit(ShelfBlock.CHAPTER, chapter.title)
            emit(ShelfBlock.BODY, chapter.content)
        }
    }
    for (volume in ordered.volumes) {
        if (volume.id !in groups) continue
        emit(ShelfBlock.VOLUME, volume.title)
        chaptersIn(volume.id)
    }
    chaptersIn(null)
}

private fun escapeDoc(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

private fun encodeShelfBook(book: BookDraft, format: ShelfExportFormat, output: OutputStream) {
    when (format) {
        ShelfExportFormat.TXT -> output.bufferedWriter().use { writer ->
            book.shelfBlocks { kind, text -> writer.append(text).append(if (kind == ShelfBlock.CHAPTER) "\n" else "\n\n") }
        }
        // Like Android's ExportUtil, .doc is a UTF-8 HTML document understood by Word and WPS.
        ShelfExportFormat.WORD -> output.bufferedWriter().use { writer ->
            val title = escapeDoc(book.title)
            writer.append("""<html xmlns:w="urn:schemas-microsoft-com:office:word"><head><meta http-equiv="Content-Type" content="text/html; charset=utf-8"><title>$title</title></head><body><h1>$title</h1>""")
            for (chapter in book.canonical().chapters) {
                writer.append("<h2>").append(escapeDoc(chapter.title)).append("</h2>\n")
                for (line in chapter.content.lineSequence()) {
                    writer.append("<p style=\"text-indent:2em;line-height:1.5;white-space:pre-wrap\">")
                        .append(if (line.isEmpty()) "&nbsp;" else escapeDoc(line)).append("</p>\n")
                }
            }
            writer.append("</body></html>")
        }
        ShelfExportFormat.PDF -> writeShelfPdf(book, output)
        ShelfExportFormat.OUTLINES, ShelfExportFormat.BY_TAG -> writeWorldBook(book, output, format == ShelfExportFormat.BY_TAG)
    }
}

@Serializable
private data class WorldItem(
    val id: Long, val category: String, val tag: String, val title: String, val content: String,
    val sortOrder: Int, val updatable: Boolean, val pinned: Boolean
)

@Serializable
private data class WorldBook(val bookId: Long, val bookTitle: String, val bookIntro: String, val items: List<WorldItem>)

private val worldJson = Json { prettyPrint = true; encodeDefaults = true }

@OptIn(ExperimentalSerializationApi::class)
private fun writeWorldBook(book: BookDraft, output: OutputStream, byTag: Boolean) {
    // Room keys stay on the phone. Assign stable positive numeric IDs once, before splitting the export by tag.
    val digest = MessageDigest.getInstance("SHA-256")
    val used = hashSetOf<Long>()
    fun numericId(uuid: String): Long {
        var id = ByteBuffer.wrap(digest.digest(uuid.toByteArray())).long ushr 11
        while (id == 0L || !used.add(id)) id++
        return id
    }
    val bookId = numericId(book.id)
    val items = book.outlines.sortedBy(DraftOutline::id).map {
        // content remains the exact stored string, including the JSON array of {n, v} fields or legacy free text.
        WorldItem(numericId(it.id), it.category, it.tag, it.title, it.content, it.order, it.updatable, it.pinned)
    }.sortedWith(compareBy({ it.category }, { it.sortOrder }, { it.id }))
    fun document(group: List<WorldItem>) = WorldBook(bookId, book.title, book.intro, group)
    if (!byTag) return worldJson.encodeToStream(document(items), output)
    val groups = items.groupBy { it.tag.trim().ifBlank { "未分类" } }.toSortedMap()
    if (groups.isEmpty()) groups["未分类"] = emptyList()
    val stems = groups.keys.map(::safeStem)
    val reserved = stems.mapTo(hashSetOf()) { it.uppercase(Locale.ROOT) }
    val usedNames = hashSetOf<String>()
    val nextSuffix = hashMapOf<String, Int>()
    ZipOutputStream(output).use { zip ->
        groups.values.forEachIndexed { index, group ->
            val stem = stems[index]
            val key = stem.uppercase(Locale.ROOT)
            var name = stem
            if (!usedNames.add(key)) {
                var serial = nextSuffix[key] ?: 2
                do {
                    val suffix = "_${serial++}"
                    name = stem.takeStem(60 - suffix.length) + suffix
                    val candidate = name.uppercase(Locale.ROOT)
                } while (candidate in reserved || !usedNames.add(candidate))
                nextSuffix[key] = serial
            }
            zip.putNextEntry(ZipEntry("$name.json"))
            worldJson.encodeToStream(document(group), zip)
            zip.closeEntry()
        }
    }
}
