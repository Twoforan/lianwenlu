package com.lianwenqi.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.lianwenqi.app.data.entity.*
import com.lianwenqi.app.data.style.*
import com.lianwenqi.sync.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64

internal class LanBookDetails(private val db: AppDatabase, private val covers: File?) {
    private val styles = db.styleProfileDao()

    suspend fun look(book: Book): BookLook {
        val group = book.groupId?.let { id -> db.bookGroupDao().getAll().find { it.id == id }?.name }
        return BookLook(group,book.pinned,BookCover(book.coverColor,book.coverGlyph,book.coverEnglish,
            book.coverTitleMode,encodeCover(book.coverPath)))
    }

    private fun encodeCover(path: String?): String? {
        val file = path?.let { File(it).canonicalFile } ?: return null
        if (covers == null || file.parentFile != covers.canonicalFile || !file.isFile) return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path,options)
        require(options.outWidth > 0 && options.outHeight > 0) { "封面无法读取" }
        val size = maxOf(options.outWidth,options.outHeight)
        val bytes = if (size <= 1600 && options.outMimeType == "image/png" && file.length() <= 12L * 1024 * 1024) {
            file.readBytes()
        } else {
            options.inJustDecodeBounds = false
            while (size > 1600 * options.inSampleSize.coerceAtLeast(1)) {
                options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
            }
            val bitmap = requireNotNull(BitmapFactory.decodeFile(file.path,options)) { "封面解码失败" }
            try {
                ByteArrayOutputStream().apply { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,this)) }.toByteArray()
            } finally { bitmap.recycle() }
        }
        return Base64.getEncoder().encodeToString(bytes)
    }

    private fun saveCover(encoded: String): String {
        val bytes = Base64.getDecoder().decode(encoded)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
        require(bounds.outMimeType == "image/png" && bounds.outWidth in 1..1600 && bounds.outHeight in 1..1600)
        requireNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size)).recycle()
        val dir = requireNotNull(covers)
        dir.mkdirs()
        return File(dir,"lan_${newId()}.png").apply { writeBytes(bytes) }.absolutePath
    }

    // Windows accepts plain instructions. Represent them as editable manual guidelines,
    // with no inferred evidence or generated style characteristics.
    private fun manual(text: String): StyleAnalysis {
        val unknown = listOf("证据不足：手写文风未单独分析此项")
        val rules = text.chunked(380).map { "文风要求： $it" }.toMutableList()
        if (rules.size < 2) rules.add(unknown.first())
        return StyleAnalysis(1,"本书使用在电脑端手写的文风要求",unknown,unknown,unknown,unknown,unknown,
            unknown,unknown,unknown,rules,unknown,listOf(StyleEvidence("narration","insufficient","手写要求，无分析样本")))
    }

    suspend fun style(book: Book): BoundStyle? {
        val profile = styles.getById(book.styleId) ?: return null
        val parsed = StyleAnalysisCodec.parse(profile.analysisJson) as? StyleAnalysisParseResult.Success
            ?: error("绑定的文风「${profile.name}」无法解析，请先修复文风档案")
        val analysis = parsed.analysis
        val plain = analysis.writingGuidelines.filter { it.startsWith("文风要求： ") }
            .joinToString("") { it.removePrefix("文风要求： ") }
        if (plain.isNotEmpty() && manual(plain) == analysis) return BoundStyle(profile.name,plain)
        return BoundStyle(profile.name,StyleConstraintRenderer.render(analysis),profile.analysisJson)
    }

    private suspend fun saveStyle(style: BoundStyle): Long {
        val raw = style.analysis ?: StyleAnalysisCodec.encode(manual(style.text))
        val parsed = StyleAnalysisCodec.parse(raw) as? StyleAnalysisParseResult.Success
            ?: error("文风「${style.name}」超出手机支持的范围，请检查文风内容")
        val old = styles.findByName(style.name)
        if (old?.analysisJson == raw) return old.id
        val profile = StyleProfile(name = style.name,analysisJson = raw,analysisVersion = parsed.analysis.schemaVersion)
        if (old == null) return styles.insert(profile)
        styles.update(old.copy(analysisJson = raw,analysisVersion = profile.analysisVersion,updatedAt = System.currentTimeMillis()))
        return old.id
    }

    suspend fun apply(id: Long, peer: String, scope: Scope, before: ShelfEntry?, next: ShelfEntry) {
        val book = requireNotNull(db.bookDao().getById(id))
        var updated = book
        val look = next.look
        if (scope.books && look != null && look != before?.look) {
            val groupId = look.group?.let { name -> db.bookGroupDao().getAll().first { it.name.equals(name,true) }.id }
            val path = if (look.cover.png == before?.look?.cover?.png) book.coverPath else look.cover.png?.let(::saveCover)
            updated = book.copy(groupId = groupId,pinned = look.pinned,coverPath = path,coverColor = look.cover.color,
                coverGlyph = look.cover.glyph,coverEnglish = look.cover.english,coverTitleMode = look.cover.titleMode)
        }
        if (scope.ai && next.style != before?.style) updated = updated.copy(styleId = next.style?.let { saveStyle(it) } ?: 0)
        if (updated != book) db.bookDao().update(updated)
        db.lanSyncDao().insertBaseline(next.metadataHashes(scope).map { (key,hash) -> LanBaseline(id,peer,key,hash) })
    }
}
