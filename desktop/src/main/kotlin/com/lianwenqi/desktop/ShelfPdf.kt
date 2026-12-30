package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import java.awt.Font
import java.awt.font.FontRenderContext
import java.awt.geom.AffineTransform
import java.awt.geom.PathIterator
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.text.BreakIterator
import java.util.Locale
import java.util.zip.DeflaterOutputStream
import kotlin.math.roundToInt

/** A4, in points. Only the current page and a lookup table for the used glyphs stay in memory. */
internal fun writeShelfPdf(book: BookDraft, output: OutputStream) {
    val pdf = PdfObjects(output)
    val pages = pdf.reserve()
    val fonts = PdfGlyphs(pdf)
    val pageIds = mutableListOf<Int>()
    val content = StringBuilder()
    val resources = linkedSetOf<Int>()
    var top = 48

    fun line(text: String, size: Int, x: Int, baseline: Int) {
        content.append("BT 1 0 0 1 $x $baseline Tm ")
        var selected = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val glyph = fonts.get(cp)
            if (glyph.font != selected) {
                if (selected != 0) content.append("> Tj ")
                selected = glyph.font
                resources.add(selected)
                content.append("/F$selected $size Tf <")
            }
            content.append(glyph.code)
            i += Character.charCount(cp)
        }
        content.append("> Tj ET\n")
    }

    fun finishPage() {
        val number = (pageIds.size + 1).toString()
        content.append("0.45 g\n")
        line(number, 9, 298 - number.length * 3, 28)
        val stream = pdf.stream(content.toString())
        val refs = resources.joinToString(" ") { "/F$it $it 0 R" }
        val page = pdf.reserve()
        pdf.put(page, "<< /Type /Page /Parent $pages 0 R /MediaBox [0 0 595 842] " +
            "/Resources << /Font << $refs >> >> /Contents $stream 0 R >>")
        pageIds.add(page)
        resources.clear()
        content.setLength(0)
        top = 48
    }

    val breaks = BreakIterator.getLineInstance(Locale.CHINA)
    book.shelfBlocks { kind, text ->
        val size = when (kind) {
            ShelfBlock.TITLE -> 21
            ShelfBlock.VOLUME -> 17
            ShelfBlock.CHAPTER -> 15
            else -> 11
        }
        val height = size + 8
        for (raw in text.lineSequence()) {
            if (raw.isBlank()) {
                top = (top + 15).coerceAtMost(780)
                continue
            }
            val paragraph = raw.replace("\t", "    ")
            breaks.setText(paragraph)
            var nextBreak = breaks.next()
            var start = 0
            while (start < paragraph.length) {
                // Walk break opportunities once, including for a whole chapter without spaces or punctuation.
                var end = start
                var boundary = start
                var width = 0
                while (end < paragraph.length) {
                    val cp = paragraph.codePointAt(end)
                    width += fonts.get(cp).width * size
                    if (end > start && width > 499_000) break
                    end += Character.charCount(cp)
                    while (nextBreak != BreakIterator.DONE && nextBreak <= end) {
                        if (nextBreak == end) boundary = end
                        nextBreak = breaks.next()
                    }
                }
                if (end < paragraph.length && boundary > start) end = boundary
                val reserve = if (size > 11 && end == paragraph.length) 34 else 0
                if (top + height + reserve > 780 && content.isNotEmpty()) finishPage()
                content.append(if (size > 11) "0.05 g\n" else "0.14 g\n")
                line(paragraph.substring(start, end), size, 48, 842 - top - size)
                top += height
                start = end
            }
            top += 4
        }
        top += if (kind == ShelfBlock.CHAPTER) 4 else 10
    }
    finishPage()
    fonts.finish()
    val kids = pageIds.joinToString(" ") { "$it 0 R" }
    pdf.put(pages, "<< /Type /Pages /Kids [$kids] /Count ${pageIds.size} >>")
    pdf.finish(pages)
}

/** Self-contained Type 3 subsets: one outline per distinct Unicode scalar, with explicit ToUnicode for copy/search. */
private class PdfGlyphs(private val pdf: PdfObjects) {
    data class Glyph(val font: Int, val code: String, val width: Int, val unicode: String, val drawing: Int)
    private val primary = EditorUi.font(1000)
    private val fallback = Font(Font.DIALOG, Font.PLAIN, 1000)
    private val frc = FontRenderContext(null, true, true)
    private val glyphs = hashMapOf<Int, Glyph>()
    private val subset = mutableListOf<Glyph>()
    private val bounds = java.awt.Rectangle()
    private var fontId = 0

    fun get(cp: Int): Glyph = glyphs.getOrPut(cp) {
        if (subset.size == 255) finish()
        if (subset.isEmpty()) fontId = pdf.reserve()
        val chars = String(Character.toChars(cp))
        val font = if (primary.canDisplay(cp)) primary else fallback
        val vector = font.createGlyphVector(frc, chars)
        val width = vector.getGlyphPosition(vector.numGlyphs).x.roundToInt()
        val outline = vector.outline
        bounds.add(outline.bounds)
        val drawing = pdf.stream(glyphPath(outline.getPathIterator(AffineTransform.getScaleInstance(1.0, -1.0)), width))
        val unicode = chars.map { it.code.toString(16).padStart(4, '0') }.joinToString("")
        Glyph(fontId, (subset.size + 1).toString(16).padStart(2, '0'), width, unicode, drawing).also { subset.add(it) }
    }

    fun finish() {
        val cmap = buildString {
            append("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n")
            append("/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n")
            append("/CMapName /Shelf$fontId def\n/CMapType 2 def\n1 begincodespacerange\n<00> <ff>\nendcodespacerange\n")
            for (group in subset.chunked(100)) {
                append("${group.size} beginbfchar\n")
                for (glyph in group) append("<${glyph.code}> <${glyph.unicode}>\n")
                append("endbfchar\n")
            }
            append("endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n")
        }
        val mapping = pdf.stream(cmap, compress = false)
        val names = subset.joinToString(" ") { "/g${it.code}" }
        val widths = subset.joinToString(" ") { it.width.toString() }
        val procedures = subset.joinToString(" ") { "/g${it.code} ${it.drawing} 0 R" }
        val box = with(bounds) { "$x ${-y - height} ${x + width} ${-y}" }
        bounds.setBounds(0, 0, 0, 0)
        pdf.put(fontId, "<< /Type /Font /Subtype /Type3 /FontBBox [$box] " +
            "/FontMatrix [0.001 0 0 0.001 0 0] /FirstChar 1 /LastChar ${subset.size} /Widths [$widths] " +
            "/Encoding << /Type /Encoding /Differences [1 $names] >> /CharProcs << $procedures >> " +
            "/Resources << >> /ToUnicode $mapping 0 R >>")
        subset.clear()
    }
}

/** Java fonts can use quadratic curves. PDF paths use cubic Béziers. */
private fun glyphPath(path: PathIterator, width: Int) = buildString {
    append("$width 0 d0\n")
    val p = DoubleArray(6)
    var x = 0.0
    var y = 0.0
    fun point(a: Double, b: Double) { append(a.roundToInt()).append(' ').append(b.roundToInt()).append(' ') }
    while (!path.isDone) {
        val segment = path.currentSegment(p)
        when (segment) {
            PathIterator.SEG_MOVETO -> { point(p[0], p[1]); append("m\n") }
            PathIterator.SEG_LINETO -> { point(p[0], p[1]); append("l\n") }
            PathIterator.SEG_QUADTO -> {
                point((x + 2 * p[0]) / 3, (y + 2 * p[1]) / 3)
                point((p[2] + 2 * p[0]) / 3, (p[3] + 2 * p[1]) / 3)
                point(p[2], p[3]); append("c\n")
            }
            PathIterator.SEG_CUBICTO -> { point(p[0], p[1]); point(p[2], p[3]); point(p[4], p[5]); append("c\n") }
            PathIterator.SEG_CLOSE -> append("h\n")
        }
        val last = when (segment) { PathIterator.SEG_CUBICTO -> 4; PathIterator.SEG_QUADTO -> 2; else -> 0 }
        x = p[last]
        y = p[last + 1]
        path.next()
    }
    append("f\n")
}

/** Stream indirect objects as soon as possible. Offsets count bytes, including compressed streams. */
private class PdfObjects(private val out: OutputStream) {
    private val offsets = mutableListOf(0L)
    private var offset = 0L
    init { text("%PDF-1.4\n%âãÏÓ\n") }
    fun reserve(): Int { offsets.add(0L); return offsets.lastIndex }
    private fun bytes(data: ByteArray) { out.write(data); offset += data.size }
    private fun text(value: String) = bytes(value.toByteArray(Charsets.ISO_8859_1))

    fun put(id: Int, value: String, data: ByteArray? = null) {
        offsets[id] = offset
        text("$id 0 obj\n$value\n")
        if (data != null) {
            text("stream\n")
            bytes(data)
            text("\nendstream\n")
        }
        text("endobj\n")
    }

    fun stream(value: String, compress: Boolean = true): Int {
        val id = reserve()
        val raw = value.toByteArray(Charsets.US_ASCII)
        val data = if (!compress) raw else ByteArrayOutputStream().also { buffer ->
            DeflaterOutputStream(buffer).use { it.write(raw) }
        }.toByteArray()
        val filter = if (compress) " /Filter /FlateDecode" else ""
        put(id, "<< /Length ${data.size}$filter >>", data)
        return id
    }

    fun finish(pages: Int) {
        val catalog = reserve()
        put(catalog, "<< /Type /Catalog /Pages $pages 0 R >>")
        val xref = offset
        text("xref\n0 ${offsets.size}\n0000000000 65535 f \n")
        for (i in 1..offsets.lastIndex) {
            check(offsets[i] in 1L..9_999_999_999L) { "PDF 文件过大或不完整。" }
            text("${offsets[i].toString().padStart(10, '0')} 00000 n \n")
        }
        text("trailer\n<< /Size ${offsets.size} /Root $catalog 0 R >>\nstartxref\n$xref\n%%EOF\n")
    }
}
