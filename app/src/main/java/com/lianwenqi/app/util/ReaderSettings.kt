package com.lianwenqi.app.util

import io.legado.app.feature.reader.core.transition.ReaderPageTurnSpeed

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Typeface
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.provider.OpenableColumns
import android.view.KeyEvent
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.lianwenqi.app.R
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** 阅读器翻页动画：与阅读布局一起决定正文的滚动 / 分页方式 */
object ReaderPageStyle {
    /** 连续纵向滚动（不分页） */
    const val SCROLL = "scroll"

    /** 纵向滑动分页：上下滑动在相邻页之间切换 */
    const val SLIDE = "slide"

    /** 仿真：横向分页 + 3D 纸张翻页效果 */
    const val SIMULATION = "simulation"

    /** 无动画：横向分页，切换时直接显示目标页 */
    const val NONE = "none"

    /** 覆盖：横向分页，新页面滑入并覆盖旧页面 */
    const val COVER = "cover"

    val options = listOf(
        SCROLL to "滚动",
        SLIDE to "滑动",
        SIMULATION to "仿真",
        NONE to "无动画",
        COVER to "覆盖"
    )

    fun labelOf(style: String): String =
        options.firstOrNull { it.first == style }?.second ?: "滚动"

    /** 是否为横向分页（仿真 / 无动画 / 覆盖） */
    fun isHorizontal(style: String): Boolean =
        style == SIMULATION || style == NONE || style == COVER

    fun isPaged(style: String): Boolean = style != SCROLL
}

object ReaderBackgroundType {
    const val COLOR = "color"
    const val IMAGE = "image"
}

/** 两页共用图库，分别记住纸面类型和上次选中的图片。纯色仍由 StyleSettings 保存。 */
data class ReadingBackground(
    val type: String = ReaderBackgroundType.COLOR,
    val image: String = "",
    val importedImages: Set<String> = emptySet()
)

enum class CurlStyle(val label: String) {
    CLASSIC("普通"), IOS("iOS"), GOOGLE("Google");

    companion object {
        fun restore(key: String?) = entries.find { it.name == key } ?: CLASSIC
    }
}

enum class PageTurnSpeed(val label: String, val timing: ReaderPageTurnSpeed) {
    FASTEST("极速", ReaderPageTurnSpeed.FASTEST),
    FAST("快速", ReaderPageTurnSpeed.FAST),
    MODERATE("适中", ReaderPageTurnSpeed.MODERATE),
    ELEGANT("优雅", ReaderPageTurnSpeed.ELEGANT);

    val millis get() = timing.baseDurationMillis

    companion object {
        fun restore(key: String?) = when (key) {
            "VERY_FAST" -> FASTEST
            "VERY_SLOW", "SLOW" -> ELEGANT
            else -> entries.find { it.name == key } ?: MODERATE
        }
    }
}

/** 阅读器行为类设置：翻页动画、音量键、背景、导入资源 */
data class ReaderSettings(
    val pageStyle: String = ReaderPageStyle.SCROLL,
    val volumeKeys: Boolean = false,
    val backgroundType: String = ReaderBackgroundType.COLOR,
    /** 当前背景图片：预设 key（parchment/landscape/green/grid）或 "import:名称" */
    val backgroundImage: String = "",
    /** 已导入字体，元素格式 "显示名|绝对路径" */
    val importedFonts: Set<String> = emptySet(),
    /** 已导入背景图，元素格式 "显示名|绝对路径" */
    val importedImages: Set<String> = emptySet(),
    val pageTurnSpeed: PageTurnSpeed = PageTurnSpeed.MODERATE,
    val paperInkPercent: Int = 20,
    val curlStyle: CurlStyle = CurlStyle.CLASSIC,
    val tapGrid: ReaderTapGrid = ReaderTapGrid.Default,
    val twoPageSpreads: Boolean = true
) {
    val background get() = ReadingBackground(backgroundType, backgroundImage, importedImages)
}

/**
 * 音量键 → 翻页方向：+1 下一页、-1 上一页，非音量键返回 null。
 * 产品口径（已确认）：音量加键上一页、音量减键下一页。
 * UI 文案「上一页 / 下一页」与返回值一一对应，不依赖任何可能反直觉的内部枚举名。
 */
fun volumeKeyNavDirection(keyCode: Int): Int? = when (keyCode) {
    KeyEvent.KEYCODE_VOLUME_UP -> -1
    KeyEvent.KEYCODE_VOLUME_DOWN -> 1
    else -> null
}

/** 预设背景图片（与 res/drawable-nodpi 中的文件一一对应） */
data class ReaderBackgroundPreset(val key: String, val label: String, val resId: Int)

val ReaderBackgroundPresets = listOf(
    ReaderBackgroundPreset("parchment", "羊皮纸", R.drawable.reader_bg_parchment),
    ReaderBackgroundPreset("landscape", "山水画", R.drawable.reader_bg_landscape),
    ReaderBackgroundPreset("green", "护眼蔓绿", R.drawable.reader_bg_green),
    ReaderBackgroundPreset("grid", "草稿纸", R.drawable.reader_bg_grid)
)

/** 字体显示名：导入字体统一使用「导入：名称」，与内置字体区分 */
const val IMPORTED_FONT_PREFIX = "导入："

/** 背景图片：导入图片统一使用 "import:名称" */
const val IMPORTED_IMAGE_PREFIX = "import:"

/** 解析 "显示名|绝对路径" 形式的导入记录 */
fun importedName(spec: String): String = spec.substringBefore('|')

fun importedPath(spec: String): String = spec.substringAfter('|', "")

fun importedSpec(name: String, path: String): String = "$name|$path"

private val importedFontFamilies = ConcurrentHashMap<String, FontFamily>()
private val importedFontCompatibility = ConcurrentHashMap<String, Boolean>()

private fun RandomAccessFile.readU32(): Long = readInt().toLong() and 0xFFFF_FFFFL

/**
 * Android/Skia 只用 Unicode cmap 覆盖字符。老式 GB/Big5 字体常只有 cmap format 2；
 * 这类文件虽是合法 sfnt，却无法给 Android 提供 Unicode 字形映射，预览中再临时回退
 * 可能进入 Compose/原生排版的异常路径。导入和读取旧记录时都先拒绝这类字体。
 * TTC 按系统默认使用的首个字体面检查；文件随机读取，不把整份字体载入内存。
 */
internal fun hasAndroidCompatibleCmap(file: File): Boolean {
    if (!file.isFile || file.length() <= 0L) return false
    val cacheKey = "${file.absolutePath}|${file.length()}|${file.lastModified()}"
    importedFontCompatibility[cacheKey]?.let { return it }
    val compatible = runCatching {
        RandomAccessFile(file, "r").use { input ->
            val fileLength = input.length()
            if (fileLength < 12L) return@use false
            val signatureBytes = ByteArray(4)
            input.readFully(signatureBytes)
            val signature = String(signatureBytes, Charsets.US_ASCII)
            var sfntOffset = 0L
            if (signature == "ttcf") {
                if (fileLength < 16L) return@use false
                input.seek(8L)
                val faceCount = input.readU32()
                if (faceCount == 0L || faceCount > (fileLength - 12L) / 4L) return@use false
                sfntOffset = input.readU32()
            } else if (
                signature != "OTTO" && signature != "true" &&
                !(signatureBytes[0] == 0.toByte() && signatureBytes[1] == 1.toByte() &&
                    signatureBytes[2] == 0.toByte() && signatureBytes[3] == 0.toByte())
            ) {
                return@use false
            }
            if (sfntOffset < 0L || sfntOffset > fileLength - 12L) return@use false

            input.seek(sfntOffset + 4L)
            val tableCount = input.readUnsignedShort()
            val directoryEnd = sfntOffset + 12L + tableCount * 16L
            if (tableCount == 0 || directoryEnd > fileLength) return@use false
            var cmapOffset = -1L
            var cmapLength = -1L
            repeat(tableCount) { index ->
                input.seek(sfntOffset + 12L + index * 16L)
                val tableTagBytes = ByteArray(4)
                input.readFully(tableTagBytes)
                if (String(tableTagBytes, Charsets.US_ASCII) == "cmap") {
                    input.skipBytes(4) // checksum
                    cmapOffset = input.readU32()
                    cmapLength = input.readU32()
                }
            }
            if (cmapOffset < 0L || cmapLength < 4L || cmapOffset > fileLength - cmapLength) {
                return@use false
            }
            input.seek(cmapOffset + 2L)
            val recordCount = input.readUnsignedShort()
            if (recordCount == 0 || 4L + recordCount * 8L > cmapLength) return@use false
            repeat(recordCount) { index ->
                input.seek(cmapOffset + 4L + index * 8L)
                val platform = input.readUnsignedShort()
                val encoding = input.readUnsignedShort()
                val subtableOffset = input.readU32()
                val isUnicodeEncoding = platform == 0 ||
                    (platform == 3 && (encoding == 1 || encoding == 10))
                if (!isUnicodeEncoding || subtableOffset > cmapLength - 2L) return@repeat

                val subtable = cmapOffset + subtableOffset
                input.seek(subtable)
                when (input.readUnsignedShort()) {
                    4 -> {
                        if (subtableOffset > cmapLength - 14L) return@repeat
                        val subtableLength = input.readUnsignedShort().toLong()
                        val segmentCountX2 = run {
                            input.seek(subtable + 6L)
                            input.readUnsignedShort()
                        }
                        val segmentCount = segmentCountX2 / 2
                        if (segmentCountX2 == 0 || segmentCountX2 % 2 != 0 || segmentCount > 8192) return@repeat
                        if (subtableLength < 16L + segmentCount * 8L ||
                            subtableLength > cmapLength - subtableOffset
                        ) return@repeat
                        val endCodes = subtable + 14L
                        val startCodes = subtable + 16L + segmentCount * 2L
                        repeat(segmentCount) { segment ->
                            input.seek(endCodes + segment * 2L)
                            val end = input.readUnsignedShort()
                            input.seek(startCodes + segment * 2L)
                            val start = input.readUnsignedShort()
                            if (start <= end && start < 0xFFFF) return@runCatching true
                        }
                    }

                    12 -> {
                        if (subtableOffset > cmapLength - 16L) return@repeat
                        val subtableLength = run {
                            input.seek(subtable + 4L)
                            input.readU32()
                        }
                        val groupCount = run {
                            input.seek(subtable + 12L)
                            input.readU32()
                        }
                        if (subtableLength < 16L || subtableLength > cmapLength - subtableOffset ||
                            groupCount == 0L || groupCount > (subtableLength - 16L) / 12L
                        ) return@repeat
                        var hasCodePointGroup = false
                        repeat(groupCount.toInt()) { group ->
                            input.seek(subtable + 16L + group * 12L)
                            val start = input.readU32()
                            val end = input.readU32()
                            if (start <= end && start <= 0x10FFFFL) hasCodePointGroup = true
                        }
                        if (hasCodePointGroup) return@runCatching true
                    }
                }
            }
            false
        }
    }.getOrDefault(false)
    importedFontCompatibility[cacheKey] = compatible
    return compatible
}

/**
 * 同时缓存 Android 已成功解析的 Typeface：FontFamily(Font(file)) 是延迟解码的，
 * 对只有正确文件头但内部表损坏 / 平台不支持的字体，错误会被推迟到预览排版时才出现。
 */
private fun importedFontFamily(file: File): FontFamily? {
    if (!hasAndroidCompatibleCmap(file)) return null
    val cacheKey = "${file.absolutePath}|${file.length()}|${file.lastModified()}"
    importedFontFamilies[cacheKey]?.let { return it }
    runCatching { Typeface.Builder(file).build() }
        .getOrNull()
        ?.takeUnless { it === Typeface.DEFAULT }
        ?: return null
    return runCatching {
        // 保留 Compose Font 列表，让 FontWeight / FontStyle 继续按字体元数据合成；
        // 上面的同步 Builder 只负责把不可加载字体挡在预览之前。
        val family = FontFamily(Font(file = file))
        importedFontFamilies.putIfAbsent(cacheKey, family) ?: family
    }.getOrNull()
}

/** 内置字体 + 导入字体统一解析为 FontFamily；解析失败安全回退默认字体 */
fun readerFontFamily(label: String, importedFonts: Set<String>): FontFamily = when {
    label == "楷体" -> FontFamily(Font(R.font.reader_kaiti))
    label == "宋体" -> FontFamily(Font(R.font.reader_songti))
    label == "衬线" -> FontFamily.Serif
    label.startsWith(IMPORTED_FONT_PREFIX) -> {
        val name = label.removePrefix(IMPORTED_FONT_PREFIX)
        val spec = importedFonts.firstOrNull { importedName(it) == name }
        val path = spec?.let(::importedPath).orEmpty()
        val file = path.takeIf { it.isNotBlank() }?.let(::File)
        file?.let(::importedFontFamily) ?: FontFamily.Default
    }
    else -> FontFamily.Default
}

/** 背景图片模型：预设返回 drawable 资源 id，导入图片返回本地文件 */
fun readerBackgroundModel(key: String, importedImages: Set<String>): Any? {
    if (key.isBlank()) return null
    if (key.startsWith(IMPORTED_IMAGE_PREFIX)) {
        val name = key.removePrefix(IMPORTED_IMAGE_PREFIX)
        val path = importedImages.firstOrNull { importedName(it) == name }
            ?.let(::importedPath).orEmpty()
        val file = path.takeIf { it.isNotBlank() }?.let(::File)
        return file?.takeIf { it.exists() && it.length() > 0 }
    }
    return ReaderBackgroundPresets.firstOrNull { it.key == key }?.resId
}

/** 导入结果：成功时 [entry] 为 "显示名|绝对路径" */
data class ReaderImportResult(val entry: String?, val message: String) {
    val ok: Boolean get() = entry != null
}

object ReaderImport {

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String {
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx).orEmpty()
                }
            }
        }
        return uri.lastPathSegment.orEmpty()
    }

    /** TTF/OTF/TTC 文件头校验，避免无效文件被当作字体加载 */
    private fun isFontFile(file: File): Boolean {
        if (!file.exists() || file.length() < 12) return false
        return runCatching {
            file.inputStream().use { input ->
                val head = ByteArray(4)
                if (input.read(head) != 4) return@runCatching false
                val tag = String(head, Charsets.US_ASCII)
                tag == "OTTO" || tag == "true" || tag == "ttcf" ||
                    (head[0].toInt() == 0 && head[1].toInt() == 1 && head[2].toInt() == 0 && head[3].toInt() == 0)
            }
        }.getOrDefault(false)
    }

    /** 复制字体到应用私有目录并校验；失败时返回中文提示，绝不抛出异常 */
    fun importFont(context: Context, uri: Uri): ReaderImportResult {
        return runCatching {
            val display = queryDisplayName(context.contentResolver, uri).ifBlank { "字体" }
            val base = display.substringBeforeLast('.').ifBlank { "字体" }.take(24)
            val dir = File(context.filesDir, "reader_fonts").apply { mkdirs() }
            val target = File(dir, "${UUID.randomUUID().toString().take(8)}_$base.ttf")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            } ?: return ReaderImportResult(null, "无法读取所选字体文件")
            if (!isFontFile(target)) {
                target.delete()
                return ReaderImportResult(null, "字体文件无效或格式不受支持")
            }
            // 文件签名不足以证明字体能被系统实际解析；在导入阶段提前验证，避免到预览排版时才失败。
            if (importedFontFamily(target) == null) {
                target.delete()
                return ReaderImportResult(null, "字体结构损坏或与当前 Android 设备不兼容")
            }
            ReaderImportResult(importedSpec(base, target.absolutePath), "字体「$base」导入成功")
        }.getOrElse { ReaderImportResult(null, "字体导入失败：${it.message ?: "未知错误"}") }
    }

    /** 复制并压缩背景图片到应用私有目录，最长边限制在 1600px 内，避免超大图反复解码 */
    fun importImage(context: Context, uri: Uri): ReaderImportResult {
        return runCatching {
            val display = queryDisplayName(context.contentResolver, uri).ifBlank { "图片" }
            val base = display.substringBeforeLast('.').replace('|', '｜').ifBlank { "图片" }.take(24)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            // inJustDecodeBounds 时 decodeStream 固定返回 null，这里只校验能否打开输入流
            val stream = context.contentResolver.openInputStream(uri)
                ?: return ReaderImportResult(null, "无法读取所选图片")
            stream.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return ReaderImportResult(null, "图片文件无效或格式不受支持")
            }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return ReaderImportResult(null, "图片解码失败")
            // 透明区域统一铺白底，避免 JPEG 压缩后出现黑块
            val white = Bitmap.createBitmap(decoded.width, decoded.height, Bitmap.Config.ARGB_8888)
            Canvas(white).apply {
                drawColor(AndroidColor.WHITE)
                drawBitmap(decoded, 0f, 0f, null)
            }
            decoded.recycle()
            val dir = File(context.filesDir, "reader_bg").apply { mkdirs() }
            val target = File(dir, "${UUID.randomUUID()}.jpg")
            FileOutputStream(target).use { out ->
                white.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            white.recycle()
            ReaderImportResult(importedSpec(base, target.absolutePath), "背景图片「$base」导入成功")
        }.getOrElse { ReaderImportResult(null, "图片导入失败：${it.message ?: "未知错误"}") }
    }
}
