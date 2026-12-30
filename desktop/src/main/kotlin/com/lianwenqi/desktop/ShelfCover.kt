package com.lianwenqi.desktop

import com.lianwenqi.desktop.EditorUi.font
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.nio.file.Path
import javax.imageio.ImageIO
import javax.swing.JComponent
import javax.swing.SwingWorker
import kotlin.math.max

internal val coverColors = listOf(0x3E446D, 0xB17D6B, 0xD9D3C6, 0x8699B6, 0xC5A461, 0xA68FBC, 0x5A8178)
internal val coverGlyphs = listOf("✦", "❖", "✵", "♛", "❀", "◇", "☯", "⌘", "☾")
internal fun glyphFont(size: Int, symbol: String): Font = sequenceOf("Segoe UI Symbol", "Wingdings", Font.DIALOG)
    .map { Font(it, Font.PLAIN, size) }.firstOrNull { it.canDisplayUpTo(symbol) == -1 } ?: font(size)

/** File names are immutable in a library. Decode visible images only, away from Swing's event thread. */
internal class ShelfImages {
    private data class Key(val path: Path, val maxSide: Int)
    private val images = object : LinkedHashMap<Key, BufferedImage?>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, BufferedImage?>?) = size > 64
    }
    private val loading = mutableMapOf<Key, MutableSet<JComponent>>()

    fun get(path: Path?, owner: JComponent, maxSide: Int = 420): BufferedImage? {
        if (path == null) return null
        val key = Key(path, maxSide)
        if (images.containsKey(key)) return images[key]
        loading[key]?.let { it.add(owner); return null }
        loading[key] = mutableSetOf(owner)
        object : SwingWorker<BufferedImage?, Unit>() {
            override fun doInBackground() = runCatching {
                ImageIO.createImageInputStream(path.toFile())?.use { input ->
                    val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: return@use null
                    try {
                        reader.input = input
                        val step = (max(reader.getWidth(0), reader.getHeight(0)) / maxSide).coerceAtLeast(1)
                        reader.read(0, reader.defaultReadParam.apply { setSourceSubsampling(step, step, 0, 0) })
                    } finally { reader.dispose() }
                }
            }.getOrNull()
            override fun done() {
                images[key] = get()
                loading.remove(key)?.forEach { it.repaint() }
            }
        }.execute()
        return null
    }
}

internal fun Graphics2D.crop(image: BufferedImage, w: Int, h: Int) {
    val scale = max(w.toDouble() / image.width, h.toDouble() / image.height)
    val dw = (image.width * scale).toInt()
    val dh = (image.height * scale).toInt()
    drawImage(image, (w - dw) / 2, (h - dh) / 2, dw, dh, null)
}

internal fun Graphics2D.ellipsize(text: String, width: Int): String {
    if (fontMetrics.stringWidth(text) <= width) return text
    val remaining = width - fontMetrics.stringWidth("…")
    var index = 0
    var length = 0
    while (index < text.length) {
        val cp = text.codePointAt(index)
        length += fontMetrics.charWidth(cp)
        if (length > remaining) break
        index += Character.charCount(cp)
    }
    return text.take(index) + "…"
}

/** The same diagonal highlight, spine, inset rule and typography as Android BookCover. */
internal fun Graphics.paintCover(x: Int, y: Int, w: Int, h: Int, title: String, meta: ShelfMeta, image: BufferedImage?) = drawSmooth {
    if (w <= 0 || h <= 0) return@drawSmooth
    translate(x, y)
    for (i in 1..4) {
        color = Color(26, 23, 49, 10)
        fillRoundRect(-i, 2, w + i * 2, h + i, 16, 16)
    }
    clip(RoundRectangle2D.Double(0.0, 0.0, w.toDouble(), h.toDouble(), 15.0, 15.0))
    val base = Color(meta.coverColor)
    fun tint(f: Double, a: Int = 0) = Color((base.red * f).toInt() + a, (base.green * f).toInt() + a, (base.blue * f).toInt() + a)
    paint = GradientPaint(0f, 0f, tint(0.72, 71), w.toFloat(), h.toFloat(), tint(0.58))
    fillRect(0, 0, w, h)
    if (image != null) crop(image, w, h) else {
        val size = (w / 7).coerceIn(11, 19)
        val text = title.replace('\n', ' ').take(160)
        var rest = if (meta.coverTitleMode == 1) text.take(4) else text
        font = Font(Font.SERIF, Font.BOLD, size)
        val rows = buildList {
            while (rest.isNotEmpty() && this.size < 3) {
                val fit = ellipsize(rest, w - 16)
                val row = if (this.size < 2 && fit != rest) fit.dropLast(1) else fit
                if (row.isEmpty()) break
                add(row)
                rest = rest.drop(row.length)
            }
        }
        fun centered(value: String, line: Int) = drawString(value, (w - fontMetrics.stringWidth(value)) / 2, line)
        val cream = Color(0xFFF4DC)
        val top = h / 2 - (rows.size - 1) * (size + 4) / 2
        val glyph = meta.coverGlyph ?: "✦"
        font = glyphFont(size + 8, glyph)
        color = cream
        centered(glyph, top - size)
        font = Font(Font.SERIF, Font.BOLD, size)
        rows.forEachIndexed { i, row ->
            val line = top + 8 + i * (size + 4)
            color = Color(0, 0, 0, 45)
            centered(row, line + 1)
            color = cream
            centered(row, line)
        }
        font = font((size * 0.54).toInt().coerceAtLeast(7))
        color = Color(255, 247, 227, 198)
        centered(ellipsize(meta.coverEnglish.take(64), w - 16), top + rows.size * (size + 4) + 8)
    }
    val clear = Color(255, 255, 255, 0)
    paint = LinearGradientPaint(0f, 0f, w.toFloat(), h * 0.45f,
        floatArrayOf(0f, 0.28f, 0.49f, 0.72f, 1f), arrayOf(Color(255, 255, 255, 54), clear, Color(255, 255, 255, 38), clear, Color(0, 0, 0, 20)))
    fillRect(0, 0, w, h)
    paint = LinearGradientPaint(0f, 0f, w * 0.09f, 0f, floatArrayOf(0f, 0.45f, 1f), arrayOf(Color(0, 0, 0, 64), Color(255, 255, 255, 32), clear))
    fillRect(0, 0, w, h)
    color = Color(255, 255, 255, 95)
    drawRect(5, 5, w - 10, h - 10)
}
