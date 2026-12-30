package com.lianwenqi.app.data

import java.io.ByteArrayInputStream
import org.junit.Assert.*
import org.junit.Test

class LongTextAttachmentReaderTest {
    @Test fun readsAllShortReadsPastOld200kByteLimit() {
        val text = "长篇😀正文\r\n".repeat(25_000) + "尾章线索"
        val bytes = text.toByteArray(Charsets.UTF_8)
        val stream = object : ByteArrayInputStream(bytes) {
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                super.read(buffer, offset, minOf(length, 7))
        }
        assertTrue(bytes.size > 200 * 1024)
        assertEquals(text, LongTextAttachmentReader.read(stream))
    }

    @Test fun byteLimitFailsInsteadOfReturningPrefix() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            LongTextAttachmentReader.read(ByteArrayInputStream("12345".toByteArray()), maxBytes = 4)
        }
        assertTrue(error.message.orEmpty().contains("分次上传"))
    }

    @Test fun utf8BomAndUtf16BomAreDecodedWithoutDataLoss() {
        val text = "第1章\r\n人物😀"
        val utf8 = byteArrayOf(0xef.toByte(), 0xbb.toByte(), 0xbf.toByte()) + text.toByteArray(Charsets.UTF_8)
        assertEquals(text, LongTextAttachmentReader.read(ByteArrayInputStream(utf8)))
        val utf16 = byteArrayOf(0xff.toByte(), 0xfe.toByte()) + text.toByteArray(Charsets.UTF_16LE)
        assertEquals(text, LongTextAttachmentReader.read(ByteArrayInputStream(utf16)))
    }

    @Test fun malformedBinaryAndBlankFilesAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { LongTextAttachmentReader.read(ByteArrayInputStream(byteArrayOf(0xe4.toByte(), 0xb8.toByte()))) }
        assertThrows(IllegalArgumentException::class.java) { LongTextAttachmentReader.read(ByteArrayInputStream(byteArrayOf(0, 1, 2))) }
        assertThrows(IllegalArgumentException::class.java) { LongTextAttachmentReader.read(ByteArrayInputStream(" \r\n".toByteArray())) }
    }
}
