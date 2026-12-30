package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import java.awt.Color
import java.awt.Component
import java.awt.RenderingHints
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.image.BufferedImage
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.OutputStream
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.BasicFileAttributes
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream
import javax.swing.JFileChooser
import javax.swing.JOptionPane
import javax.swing.SwingWorker
import javax.swing.filechooser.FileNameExtensionFilter

internal enum class ChapterExportFormat(val extension: String, val title: String) {
    IMAGE("png", "生成图片"), TXT("txt", "TXT"), WORD("doc", "Word"), PDF("pdf", "PDF")
}

private fun String.chapterStem() = replace(Regex("""[\\/:*?"<>|\x00-\x1f]"""), "_")
    .trim().trim('.').take(60).dropLastWhile { it.isHighSurrogate() }.ifBlank { "未命名章节" }

internal fun exportChapter(parent: Component, root: Path, book: BookDraft, chapter: DraftChapter, format: ChapterExportFormat) {
    shelfAction(parent) {
        val directory = root.resolve("exports")
        Files.createDirectories(directory)
        val chooser = JFileChooser(directory.toFile()).apply {
            dialogTitle = "导出本章 · ${format.title}"
            fileFilter = FileNameExtensionFilter("${format.title} (*.${format.extension})", format.extension)
            isAcceptAllFileFilterUsed = false
            selectedFile = directory.resolve(chapter.title.chapterStem() + "." + format.extension).toFile()
            approveButtonText = "保存"
        }
        if (chooser.showSaveDialog(dialogOwner(parent)) != JFileChooser.APPROVE_OPTION) return@shelfAction
        val requested = chooser.selectedFile.toPath()
        var overwrite = false
        val target = chapterDestination(root, requested, format)
        if (Files.exists(target, NOFOLLOW_LINKS)) {
            overwrite = JOptionPane.showOptionDialog(dialogOwner(parent), "文件已存在，确认覆盖吗？\n$target", "覆盖文件",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE, null, arrayOf("覆盖", "取消"), "取消") == 0
            if (!overwrite) return@shelfAction
        }
        object : SwingWorker<Path?, Unit>() {
            override fun doInBackground() = saveChapterExport(root, requested, book, chapter, format) { overwrite }
            override fun done() = shelfAction(parent) {
                val path = get() ?: return@shelfAction
                if (JOptionPane.showOptionDialog(dialogOwner(parent), "已保存本章到\n$path\n可复制文件后粘贴到聊天窗口或文件夹。", "导出完成",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE, null, arrayOf("复制文件", "完成"), "完成") == 0) {
                    Toolkit.getDefaultToolkit().systemClipboard.setContents(chapterFileTransfer(path), null)
                }
            }
        }.execute()
    }
}

private val deviceFile = Regex("""(?i)(CON|PRN|AUX|NUL|CONIN\$|CONOUT\$|CLOCK\$|(?:COM|LPT)[0-9¹²³])(?:\..*)?""")

private fun chapterDestination(root: Path, requested: Path, format: ChapterExportFormat): Path {
    val file = requested.toAbsolutePath().normalize()
    val name = requireNotNull(file.fileName).toString()
    require(name.isNotBlank() && !deviceFile.matches(name) && !name.endsWith('.') && !name.endsWith(' ') &&
        !Regex("""[\\/:*?"<>|\x00-\x1f]""").containsMatchIn(name)) { "请使用有效的 Windows 文件名。" }
    val library = root.toAbsolutePath().normalize()
    val realRoot = library.toRealPath()
    val directory = file.parent.toRealPath()
    if (file.parent.startsWith(library) || directory.startsWith(realRoot)) {
        require(directory == realRoot.resolve("exports") && (!file.parent.startsWith(library) || file.parent == library.resolve("exports"))) {
            "请保存到书库的 exports 文件夹或书库之外。"
        }
    }
    val extension = ".${format.extension}"
    return directory.resolve(if (name.endsWith(extension, true)) name else name + extension)
}

private fun chapterFileState(path: Path): BasicFileAttributes? {
    if (Files.notExists(path, NOFOLLOW_LINKS)) return null
    return Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS).also {
        require(it.isRegularFile && !it.isSymbolicLink) { "不能覆盖目录或链接。" }
    }
}

/** Publish only a completed chapter snapshot. Manuscripts and backups are never valid export destinations. */
internal fun saveChapterExport(root: Path, requested: Path, book: BookDraft, chapter: DraftChapter,
    format: ChapterExportFormat, confirmReplace: (Path) -> Boolean = { false }): Path? {
    require(book.chapters.any { it.id == chapter.id }) { "章节已变化，请重新导出。" }
    val target = chapterDestination(root, requested, format)
    val previous = chapterFileState(target)
    if (previous != null && !confirmReplace(target)) return null
    val temp = Files.createTempFile(target.parent, ".lwl-chapter-", ".tmp")
    try {
        FileChannel.open(temp, WRITE, NOFOLLOW_LINKS).use { file ->
            val stream = object : BufferedOutputStream(Channels.newOutputStream(file)) {
                override fun close() = flush()
            }
            stream.use { encodeChapterExport(book, chapter, format, it) }
            file.force(true)
        }
        require(chapterDestination(root, requested, format) == target) { "保存位置发生变化。" }
        val current = chapterFileState(target)
        check(previous?.fileKey() == current?.fileKey() && previous?.size() == current?.size() &&
            previous?.lastModifiedTime() == current?.lastModifiedTime() && previous?.creationTime() == current?.creationTime()) {
            "目标文件已改变，未覆盖。"
        }
        if (previous == null) {
            try { Files.createLink(target, temp); return target }
            catch (_: UnsupportedOperationException) { }
            catch (error: java.nio.file.FileSystemException) { if (Files.exists(target, NOFOLLOW_LINKS)) throw error }
        }
        Files.move(temp, target, ATOMIC_MOVE, REPLACE_EXISTING)
        return target
    } finally { Files.deleteIfExists(temp) }
}

internal fun encodeChapterExport(book: BookDraft, chapter: DraftChapter, format: ChapterExportFormat, output: OutputStream) {
    fun escape(value: String) = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    when (format) {
        ChapterExportFormat.TXT -> output.bufferedWriter().use { writer ->
            writer.append(book.title).append('\n').append(chapter.title).append('\n')
            if (chapter.summary.isNotBlank()) writer.append("【梗概】").append(chapter.summary).append("\n\n")
            writer.append(chapter.content)
        }
        ChapterExportFormat.WORD -> output.bufferedWriter().use { writer ->
            writer.append("<html><head><meta charset=\"utf-8\"></head><body><h1>")
                .append(escape(book.title)).append("</h1><h2>").append(escape(chapter.title)).append("</h2>")
            if (chapter.summary.isNotBlank()) writer.append("<p style=\"white-space:pre-wrap\">【梗概】").append(escape(chapter.summary)).append("</p>")
            for (line in chapter.content.lineSequence()) writer.append("<p style=\"white-space:pre-wrap;line-height:1.5\">")
                .append(if (line.isEmpty()) "&nbsp;" else escape(line)).append("</p>")
            writer.append("</body></html>")
        }
        ChapterExportFormat.PDF -> writeShelfPdf(book.copy(intro = "", volumes = emptyList(), outlines = emptyList(),
            chapters = listOf(chapter.copy(volumeId = null, content = if (chapter.summary.isBlank()) chapter.content
                else "【梗概】${chapter.summary}\n\n${chapter.content}"))), output)
        ChapterExportFormat.IMAGE -> writeChapterPng(book.title, chapter.title, chapter.content, output)
    }
}

internal fun chapterFileTransfer(path: Path) = object : Transferable {
    override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor)
    override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.javaFileListFlavor
    override fun getTransferData(flavor: DataFlavor): Any {
        if (!isDataFlavorSupported(flavor)) throw UnsupportedFlavorException(flavor)
        return listOf(path.toFile())
    }
}

/** Write a full-length image one text line at a time, keeping even long chapters within a small working buffer. */
private fun writeChapterPng(book: String, title: String, content: String, output: OutputStream) {
    val width = 1080
    val image = BufferedImage(width, 76, BufferedImage.TYPE_INT_RGB)
    val graphics = image.createGraphics().apply {
        setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    }
    fun lines(text: String, size: Int, bold: Boolean): List<String> {
        graphics.font = EditorUi.font(size, bold)
        val metrics = graphics.fontMetrics
        return buildList {
            for (raw in text.replace("\t", "    ").lineSequence()) {
                if (raw.isEmpty()) { add(""); continue }
                var start = 0
                while (start < raw.length) {
                    var end = start
                    var measured = 0
                    while (end < raw.length) {
                        val cp = raw.codePointAt(end)
                        val next = measured + metrics.charWidth(cp)
                        if (next > 960 && end > start) break
                        measured = next
                        end += Character.charCount(cp)
                    }
                    add(raw.substring(start, end)); start = end
                }
            }
        }
    }
    val headers = lines("$book\n$title", 56, true)
    val body = lines(content, 40, false)
    val height = maxOf(600, 120 + headers.size * 76 + 30 + body.size * 58)
    val png = DataOutputStream(output)
    fun chunk(type: String, data: ByteArray) {
        val tag = type.toByteArray(Charsets.US_ASCII)
        png.writeInt(data.size); png.write(tag); png.write(data)
        png.writeInt(CRC32().apply { update(tag); update(data) }.value.toInt())
    }
    png.write(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
    val ihdr = java.io.ByteArrayOutputStream().apply {
        DataOutputStream(this).apply { writeInt(width); writeInt(height); write(byteArrayOf(8, 2, 0, 0, 0)) }
    }
    chunk("IHDR", ihdr.toByteArray())
    val compressed = object : OutputStream() {
        private val buffer = ByteArray(65536)
        private var used = 0
        override fun write(value: Int) { buffer[used++] = value.toByte(); if (used == buffer.size) flush() }
        override fun write(bytes: ByteArray, offset: Int, count: Int) {
            var at = offset; var left = count
            while (left > 0) {
                val size = minOf(left, buffer.size - used)
                bytes.copyInto(buffer, used, at, at + size)
                used += size; at += size; left -= size
                if (used == buffer.size) flush()
            }
        }
        override fun flush() { if (used > 0) { chunk("IDAT", buffer.copyOf(used)); used = 0 } }
        override fun close() = flush()
    }
    val raw = ByteArray(width * 3 + 1)
    val pixels = IntArray(width)
    var emitted = 0
    DeflaterOutputStream(compressed).use { deflated ->
        fun band(text: String?, rows: Int, size: Int = 40, bold: Boolean = false) {
            graphics.color = Color.WHITE; graphics.fillRect(0, 0, width, 76)
            if (text != null) {
                graphics.color = Color(0x222222); graphics.font = EditorUi.font(size, bold)
                graphics.drawString(text, 60, if (bold) 56 else 44)
            }
            for (row in 0 until rows) {
                image.getRGB(0, row, width, 1, pixels, 0, width)
                var index = 1
                for (pixel in pixels) {
                    raw[index++] = (pixel shr 16).toByte(); raw[index++] = (pixel shr 8).toByte(); raw[index++] = pixel.toByte()
                }
                deflated.write(raw); emitted++
            }
        }
        band(null, 60)
        headers.forEach { band(it, 76, 56, true) }
        band(null, 30)
        body.forEach { band(it, 58) }
        while (emitted < height) band(null, minOf(76, height - emitted))
    }
    graphics.dispose()
    chunk("IEND", byteArrayOf())
    png.flush()
}
