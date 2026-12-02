package com.lianwenqi.app.data

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** 拆书附件完整读取；超过容量或编码无效时明确失败，不能静默保留文件开头。 */
internal object LongTextAttachmentReader {
    const val MAX_BYTES = 32 * 1024 * 1024

    fun read(input: InputStream, maxBytes: Int = MAX_BYTES): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            require(total.toLong() + count <= maxBytes) { "文本文件超过 ${maxBytes / 1024 / 1024} MB，请分次上传" }
            output.write(buffer, 0, count)
            total += count
        }
        val bytes = output.toByteArray()
        val charset = if (bytes.size >= 2 && bytes[0] == 0xff.toByte() && bytes[1] == 0xfe.toByte()) {
            Charsets.UTF_16LE
        } else if (bytes.size >= 2 && bytes[0] == 0xfe.toByte() && bytes[1] == 0xff.toByte()) {
            Charsets.UTF_16BE
        } else Charsets.UTF_8
        val text = runCatching {
            charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
        }.getOrElse { throw IllegalArgumentException("文本编码无法识别，请转换为 UTF-8 或带 BOM 的 UTF-16 后上传", it) }
            .removePrefix("\uFEFF")
        require('\u0000' !in text) { "文件不是可读取的纯文本，请上传 TXT 等文本文件" }
        require(text.isNotBlank()) { "文本文件内容不能为空" }
        return text
    }
}
