package com.lianwenqi.app.data

import java.io.DataInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class DictionaryEntry(
    val pinyin: List<String>,
    val sources: List<String>,
    val glosses: List<String>,
    val strokes: Int? = null,
    val supplemental: Boolean = false
)

/** 将选区中的繁体词头转成简体，只用于字典查询和显示，不修改阅读正文。 */
internal class ReaderDictionarySimplifier(open: () -> InputStream) {
    // 在 IO 线程构造。只匹配当前码点开头的候选项，长词优先于单字。
    private val mappings = open().bufferedReader(Charsets.UTF_8).useLines { lines ->
        lines.map { line ->
            val split = line.indexOf('\t')
            require(split > 0 && split < line.lastIndex) { "Invalid dictionary conversion row" }
            // 输入框的光标位置按码点对应，转换表不能改变码点数。
            require(line.codePointCount(0, split) == line.codePointCount(split + 1, line.length))
            line.substring(0, split) to line.substring(split + 1)
        }.groupBy { it.first.codePointAt(0) }.mapValues { (_, entries) ->
            entries.sortedByDescending { it.first.length }
        }.also { require(it.isNotEmpty()) }
    }

    fun simplify(text: String): String {
        // 单独查“乾”时保留 qián 义，词组“乾燥”等仍按词表转换。
        if (ReaderDictionary.term(text) == "乾") return text
        var result = text
        repeat(4) {
            val converted = convertOnce(result)
            if (converted == result) return result
            result = converted
        }
        return result
    }

    private fun convertOnce(text: String): String {
        val output = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            val codePoint = text.codePointAt(index)
            val match = mappings[codePoint]?.firstOrNull { text.startsWith(it.first, index) }
            if (match != null) {
                output.append(match.second)
                index += match.first.length
            } else {
                output.appendCodePoint(codePoint)
                index += Character.charCount(codePoint)
            }
        }
        return output.toString()
    }
}

/** 与 scripts/build_reader_dictionary.py 的码点散列和大端偏移表对应。由调用方在 IO 线程打开资源。 */
internal class ReaderDictionary(
    private val open: () -> InputStream,
    private val simplify: (String) -> String = { it }
) {
    fun lookup(word: String): DictionaryEntry? {
        val normalized = simplify(term(word)?.takeIf { it.isNotEmpty() } ?: return null)
        val hash = normalized.codePoints().reduce(0) { acc, cp -> (31 * acc + cp) % BUCKETS }
        val bytes = DataInputStream(open()).use { input ->
            val position = hash * Int.SIZE_BYTES
            check(input.skipBytes(position) == position)
            val start = input.readInt()
            val size = input.readInt() - start
            check(start >= 0 && size in 1..1_048_576)
            val skip = (BUCKETS - 1 - hash) * Int.SIZE_BYTES + start
            check(input.skipBytes(skip) == skip)
            ByteArray(size).also { input.readFully(it) }
        }
        return GZIPInputStream(bytes.inputStream()).bufferedReader().useLines { lines ->
            val prefix = "$normalized\t"
            lines.firstOrNull { it.startsWith(prefix) }?.let { Json.decodeFromString<DictionaryEntry>(it.substring(prefix.length)) }
        }
    }

    companion object {
        const val ASSET = "dictionary/chinese.lwd"
        const val SIMPLIFIED_MAP_ASSET = "dictionary/simplified.map"
        const val MAX_LENGTH = 16
        private const val BUCKETS = 1024

        // 不把整段正文截成一个看似有效的查询，也不拆开补充平面汉字。
        fun term(text: String): String? {
            val word = text.trim { it.isWhitespace() || it in "，。！？：；、…‘’“”《》〈〉（）【】「」『』.,!?:;()[]\"'" }
            return word.takeIf { it.length <= MAX_LENGTH * 2 && it.codePointCount(0, it.length) <= MAX_LENGTH }
        }

        fun characters(term: String): List<String> = term.codePoints().toArray()
            .filter { Character.isIdeographic(it) }.distinct().map { String(Character.toChars(it)) }
            .filter { it != term }
    }
}
