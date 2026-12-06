package com.lianwenqi.app.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.text.LineBreaker
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.Volume
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 工具箱：分享 / 导出章节与整本 */
object ExportUtil {

    private fun exportDir(context: Context): File =
        File(context.cacheDir, "exports").apply {
            com.lianwenqi.app.data.storage.StorageFileSafety.retainDirectoryForProcess(this)
            mkdirs()
        }

    private fun safeName(name: String): String = ExportFileNames.safeName(name)

    fun chapterToTxt(context: Context, book: Book, chapter: Chapter): File {
        val sb = StringBuilder()
        sb.append(book.title).append('\n')
        sb.append(chapter.title).append('\n')
        if (chapter.summary.isNotBlank()) {
            sb.append("【梗概】").append(chapter.summary).append("\n\n")
        }
        sb.append(chapter.content)
        val file = File(exportDir(context), "${safeName(chapter.title)}.txt")
        file.writeText(sb.toString())
        return file
    }

    /** Export one chapter as a paginated A4 PDF in the FileProvider exports directory. */
    fun chapterToPdf(context: Context, book: Book, chapter: Chapter): File {
        val pageWidth = 595
        val pageHeight = 842
        val margin = 48f
        val contentWidth = pageWidth - margin.toInt() * 2
        val contentBottom = pageHeight - margin - 28f
        val document = PdfDocument()
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
        }
        val chapterPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
        }
        val summaryPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(35, 35, 35)
            textSize = 11f
            typeface = Typeface.DEFAULT
        }
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            textSize = 9f
            textAlign = Paint.Align.CENTER
        }
        var currentPage: PdfDocument.Page? = null
        var currentPageNumber = 0
        var pageCanvas: Canvas? = null
        var y = margin

        fun finishPage() {
            val page = currentPage ?: return
            page.canvas.drawText(
                currentPageNumber.toString(),
                pageWidth / 2f,
                pageHeight - margin / 2f,
                footerPaint
            )
            document.finishPage(page)
            currentPage = null
            pageCanvas = null
        }

        fun startPage() {
            finishPage()
            currentPageNumber++
            val info = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, currentPageNumber).create()
            val page = document.startPage(info)
            currentPage = page
            pageCanvas = page.canvas
            page.canvas.drawColor(Color.WHITE)
            y = margin
        }

        fun addLayout(layout: StaticLayout) {
            var firstLine = 0
            while (firstLine < layout.lineCount) {
                if (pageCanvas == null) startPage()
                val availableHeight = (contentBottom - y).toInt()
                var endLine = firstLine
                while (endLine < layout.lineCount &&
                    layout.getLineBottom(endLine) - layout.getLineTop(firstLine) <= availableHeight
                ) {
                    endLine++
                }
                if (endLine == firstLine) {
                    startPage()
                    continue
                }
                val top = layout.getLineTop(firstLine)
                val bottom = layout.getLineBottom(endLine - 1)
                val blockHeight = bottom - top
                val canvas = pageCanvas ?: error("PDF page was not started")
                canvas.save()
                canvas.clipRect(margin, y, pageWidth - margin, y + blockHeight)
                canvas.translate(margin, y - top)
                layout.draw(canvas)
                canvas.restore()
                y += blockHeight
                firstLine = endLine
                if (firstLine < layout.lineCount) startPage()
            }
        }

        fun addText(text: String, paint: TextPaint, gapAfter: Float) {
            if (text.isNotEmpty()) {
                val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setIncludePad(false)
                    .setBreakStrategy(LineBreaker.BREAK_STRATEGY_HIGH_QUALITY)
                    .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                    .build()
                addLayout(layout)
            }
            if (gapAfter > 0f) {
                // Do not open a trailing blank page just to consume spacing after the last block.
                y = (y + gapAfter).coerceAtMost(contentBottom)
            }
        }

        val file = File(exportDir(context), "${safeName(chapter.title)}.pdf")
        try {
            startPage()
            addText(book.title, titlePaint, 12f)
            addText(chapter.title, chapterPaint, 16f)
            if (chapter.summary.isNotBlank()) {
                addText("【梗概】${chapter.summary}", summaryPaint, 14f)
            }
            val paragraphs = chapter.content.replace("\r\n", "\n").replace('\r', '\n').split('\n')
            paragraphs.forEach { paragraph ->
                if (paragraph.isEmpty()) {
                    val blankLineHeight = bodyPaint.textSize * 1.4f
                    y = (y + blankLineHeight).coerceAtMost(contentBottom)
                } else {
                    addText(paragraph, bodyPaint, bodyPaint.textSize * 0.65f)
                }
            }
            finishPage()
            FileOutputStream(file).use { output -> document.writeTo(output) }
            return file
        } finally {
            // Close any page left open by an I/O/layout failure before closing the document.
            runCatching { finishPage() }
            runCatching { document.close() }
        }
    }

    /** 以 HTML 形式写入 .doc，Word / WPS 可直接打开 */
    fun chapterToWord(context: Context, book: Book, chapter: Chapter): File {
        val html = buildDocHtml(book.title, listOf(chapter), includeSummary = true)
        val file = File(exportDir(context), "${safeName(chapter.title)}.doc")
        file.writeText(html)
        return file
    }

    /**
     * 整本导出 txt。
     * 单文件：按分卷顺序输出，每卷先一行分卷标题，再依次输出章节（未分卷章节排在最后，不加卷标题）。
     * 多文件：每个分卷一个子文件夹（卷名做目录名），章节 txt 放入对应卷目录；未分卷章节放根目录。
     */
    fun bookToTxt(
        context: Context,
        book: Book,
        volumes: List<Volume>,
        chapters: List<Chapter>,
        singleFile: Boolean
    ): File {
        val dir = exportDir(context)
        // 卷 id → 卷标题；章节按 sortOrder 已排好序
        val grouped: List<Pair<Volume?, List<Chapter>>> = buildList {
            volumes.forEach { v -> add(v to chapters.filter { it.volumeId == v.id }) }
            val loose = chapters.filter { it.volumeId == null }
            if (loose.isNotEmpty()) add(null to loose)
        }
        return if (singleFile) {
            val sb = StringBuilder()
            sb.append(book.title).append("\n\n")
            if (book.intro.isNotBlank()) sb.append(book.intro).append("\n\n")
            grouped.forEach { (volume, list) ->
                if (list.isEmpty()) return@forEach
                // 整本导出包含分卷标题，但不包含章节梗概
                if (volume != null) sb.append(volume.title).append("\n\n")
                list.forEach { c ->
                    sb.append(c.title).append('\n')
                    sb.append(c.content).append("\n\n")
                }
            }
            val f = File(dir, "${safeName(book.title)}.txt")
            f.writeText(sb.toString())
            f
        } else {
            val folder = File(dir, safeName(book.title)).apply { mkdirs() }
            var index = 0
            grouped.forEach { (volume, list) ->
                if (list.isEmpty()) return@forEach
                // 有分卷时建子目录，卷名作为目录名
                val targetDir = if (volume == null) folder
                else File(folder, safeName(volume.title)).apply { mkdirs() }
                list.forEach { c ->
                    index++
                    File(targetDir, "%03d_%s.txt".format(index, safeName(c.title))).writeText(
                        c.title + "\n\n" + c.content
                    )
                }
            }
            folder
        }
    }

    /** 把选中的若干章节合并导出为单个 txt（不含分卷标题，章节标题作为分隔） */
    fun chaptersToTxt(context: Context, book: Book, chapters: List<Chapter>): File {
        val sb = StringBuilder()
        sb.append(book.title).append("\n\n")
        chapters.forEach { c ->
            sb.append(c.title).append('\n')
            sb.append(c.content).append("\n\n")
        }
        val file = File(exportDir(context), "${safeName(book.title)}.txt")
        file.writeText(sb.toString())
        return file
    }

    /** Export the whole book as one paginated A4 PDF. */
    fun bookToPdf(context: Context, book: Book, volumes: List<Volume>, chapters: List<Chapter>): File {
        val pageWidth = 595
        val pageHeight = 842
        val margin = 48f
        val contentWidth = pageWidth - margin.toInt() * 2
        val contentBottom = pageHeight - margin - 28f
        val document = PdfDocument()
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = 20f; typeface = Typeface.DEFAULT_BOLD
        }
        val volumePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY; textSize = 15f; typeface = Typeface.DEFAULT_BOLD
        }
        val chapterPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = 14f; typeface = Typeface.DEFAULT_BOLD
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(35, 35, 35); textSize = 11f; typeface = Typeface.DEFAULT
        }
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY; textSize = 9f; textAlign = Paint.Align.CENTER
        }
        var page: PdfDocument.Page? = null
        var canvas: Canvas? = null
        var pageNumber = 0
        var y = margin

        fun finishPage() {
            val current = page ?: return
            current.canvas.drawText(pageNumber.toString(), pageWidth / 2f, pageHeight - margin / 2f, footerPaint)
            document.finishPage(current)
            page = null; canvas = null
        }
        fun startPage() {
            finishPage()
            pageNumber++
            page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            canvas = page!!.canvas
            page!!.canvas.drawColor(Color.WHITE)
            y = margin
        }
        fun addLayout(layout: StaticLayout) {
            var firstLine = 0
            while (firstLine < layout.lineCount) {
                if (canvas == null) startPage()
                val available = (contentBottom - y).toInt()
                var endLine = firstLine
                while (endLine < layout.lineCount && layout.getLineBottom(endLine) - layout.getLineTop(firstLine) <= available) endLine++
                if (endLine == firstLine) { startPage(); continue }
                val top = layout.getLineTop(firstLine)
                val bottom = layout.getLineBottom(endLine - 1)
                val blockHeight = bottom - top
                val target = canvas ?: error("PDF page was not started")
                target.save()
                target.clipRect(margin, y, pageWidth - margin, y + blockHeight)
                target.translate(margin, y - top)
                layout.draw(target)
                target.restore()
                y += blockHeight
                firstLine = endLine
                if (firstLine < layout.lineCount) startPage()
            }
        }
        fun addText(text: String, paint: TextPaint, gap: Float = 0f) {
            if (text.isNotEmpty()) {
                val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false)
                    .setBreakStrategy(LineBreaker.BREAK_STRATEGY_HIGH_QUALITY)
                    .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE).build()
                addLayout(layout)
            }
            y = (y + gap).coerceAtMost(contentBottom)
        }

        val volumeById = volumes.associateBy { it.id }
        val file = File(exportDir(context), "${safeName(book.title)}.pdf")
        try {
            startPage()
            addText(book.title, titlePaint, 12f)
            if (book.intro.isNotBlank()) addText(book.intro, bodyPaint, 16f)
            chapters.forEach { chapter ->
                volumeById[chapter.volumeId]?.let { volume -> addText(volume.title, volumePaint, 10f) }
                addText(chapter.title, chapterPaint, 8f)
                chapter.content.replace("\r\n", "\n").replace('\r', '\n').split('\n').forEach { paragraph ->
                    if (paragraph.isBlank()) y = (y + bodyPaint.textSize * 1.4f).coerceAtMost(contentBottom)
                    else addText(paragraph, bodyPaint, bodyPaint.textSize * 0.65f)
                }
                y = (y + 12f).coerceAtMost(contentBottom)
            }
            finishPage()
            FileOutputStream(file).use { document.writeTo(it) }
            return file
        } finally {
            runCatching { finishPage() }
            runCatching { document.close() }
        }
    }

    @Serializable
    private data class OutlineExportEntry(
        val id: Long,
        val category: String,
        val tag: String,
        val title: String,
        val content: String,
        val sortOrder: Int,
        val updatable: Boolean,
        val pinned: Boolean
    )

    @Serializable
    private data class OutlineExportDocument(
        val bookId: Long,
        val bookTitle: String,
        val bookIntro: String,
        val items: List<OutlineExportEntry>
    )

    private val outlineExportJson = Json { prettyPrint = true; encodeDefaults = true }

    /** Export all world-book outline items as one JSON file. */
    fun bookOutlinesToJson(context: Context, book: Book, items: List<OutlineItem>): File {
        val file = File(exportDir(context), "${safeName(book.title)}_世界书.json")
        file.writeText(outlineExportJson.encodeToString(outlineDocument(book, items)))
        return file
    }

    /** Export outline items grouped by their tag as a ZIP of JSON files. */
    fun bookOutlinesByTagToZip(context: Context, book: Book, items: List<OutlineItem>): File {
        val file = File(exportDir(context), "${safeName(book.title)}_世界书_按标签.zip")
        val groups = items.groupBy { it.tag.trim().ifBlank { "未分类" } }.toSortedMap().entries.toList()
        val names = ExportFileNames.outlineTagJsonNames(groups.map { it.key })
        ZipOutputStream(file.outputStream()).use { zip ->
            groups.forEachIndexed { index, group ->
                zip.putNextEntry(ZipEntry(names[index]))
                val json = outlineExportJson.encodeToString(outlineDocument(book, group.value))
                zip.write(json.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            if (groups.isEmpty()) {
                zip.putNextEntry(ZipEntry("未分类.json"))
                zip.write(outlineExportJson.encodeToString(outlineDocument(book, emptyList())).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return file
    }

    private fun outlineDocument(book: Book, items: List<OutlineItem>): OutlineExportDocument =
        OutlineExportDocument(
            bookId = book.id,
            bookTitle = book.title,
            bookIntro = book.intro,
            items = items.sortedWith(compareBy<OutlineItem> { it.category }.thenBy { it.sortOrder }.thenBy { it.id }).map {
                OutlineExportEntry(it.id, it.category, it.tag, it.title, it.content, it.sortOrder, it.updatable, it.pinned)
            }
        )

    fun bookToWord(context: Context, book: Book, chapters: List<Chapter>, singleFile: Boolean): File {
        val dir = exportDir(context)
        return if (singleFile) {
            val f = File(dir, "${safeName(book.title)}.doc")
            f.writeText(buildDocHtml(book.title, chapters, includeSummary = false))
            f
        } else {
            val folder = File(dir, safeName(book.title)).apply { mkdirs() }
            chapters.forEachIndexed { i, c ->
                File(folder, "%03d_%s.doc".format(i + 1, safeName(c.title)))
                    .writeText(buildDocHtml(c.title, listOf(c), includeSummary = false))
            }
            folder
        }
    }

    private fun buildDocHtml(title: String, chapters: List<Chapter>, includeSummary: Boolean): String {
        val body = StringBuilder()
        chapters.forEach { c ->
            body.append("<h2>").append(escape(c.title)).append("</h2>\n")
            if (includeSummary && c.summary.isNotBlank()) {
                body.append("<p><i>【梗概】").append(escape(c.summary)).append("</i></p>\n")
            }
            c.content.split("\n").forEach { line ->
                body.append("<p style=\"text-indent:2em;line-height:1.5\">")
                    .append(escape(line)).append("</p>\n")
            }
        }
        return """
            <html xmlns:o="urn:schemas-microsoft-com:office:office"
                  xmlns:w="urn:schemas-microsoft-com:office:word"
                  xmlns="http://www.w3.org/TR/REC-html40">
            <head><meta charset="utf-8"><title>${escape(title)}</title></head>
            <body><h1>${escape(title)}</h1>$body</body></html>
        """.trimIndent()
    }

    private fun escape(s: String): String = s
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** 分享章节为长图 */
    fun chapterToImage(
        context: Context,
        book: Book,
        chapter: Chapter,
        width: Int = 1080
    ): File {
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = 56f; isFakeBoldText = true
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#222222"); textSize = 40f
        }
        val padding = 60f
        val availWidth = width - padding * 2

        val bodyText = chapter.content
        val bodyLines = wrap(bodyText, bodyPaint, availWidth)

        val titleLines = wrap(book.title + "\n" + chapter.title, titlePaint, availWidth)
        val lineHeight = 64f
        val bodyLineHeight = 58f
        val height = (padding * 2 + titleLines.size * 76f + bodyLines.size * bodyLineHeight)
            .toInt().coerceAtLeast(600)

        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)

        var y = padding + 56f
        titleLines.forEach { line ->
            canvas.drawText(line, padding, y, titlePaint); y += 76f
        }
        y += 30f
        bodyLines.forEach { line ->
            canvas.drawText(line, padding, y, bodyPaint); y += bodyLineHeight
        }

        val file = File(exportDir(context), "${safeName(chapter.title)}.png")
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        return file
    }

    private fun wrap(text: String, paint: TextPaint, maxWidth: Float): List<String> {
        val out = mutableListOf<String>()
        text.split("\n").forEach { raw ->
            if (raw.isEmpty()) {
                out.add("")
                return@forEach
            }
            var start = 0
            while (start < raw.length) {
                val count = paint.breakText(raw, start, raw.length, true, maxWidth, null)
                if (count <= 0) break
                out.add(raw.substring(start, start + count))
                start += count
            }
        }
        return out
    }

    fun shareFile(context: Context, file: File, mime: String, chooserTitle: String = "分享") {
        val real = if (file.isDirectory) zipFolder(file) else file
        val realMime = if (file.isDirectory) "application/zip" else mime
        val uri: Uri = FileProvider.getUriForFile(
            context, "${context.packageName}.fileprovider", real
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = realMime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }

    /** 目录打包为 zip，便于分享「所有章节」导出结果 */
    fun zipFolder(folder: File): File {
        val zip = File(folder.parentFile, "${folder.name}.zip")
        java.util.zip.ZipOutputStream(zip.outputStream()).use { zos ->
            folder.walkTopDown().filter { it.isFile }.forEach { f ->
                val entryName = f.relativeTo(folder).path.replace('\\', '/')
                zos.putNextEntry(java.util.zip.ZipEntry(entryName))
                f.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
        return zip
    }
}