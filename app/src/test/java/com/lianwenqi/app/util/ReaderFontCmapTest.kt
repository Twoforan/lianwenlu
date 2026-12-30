package com.lianwenqi.app.util

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderFontCmapTest {
    @Test
    fun recognizesUnicodeCmapAndRejectsLegacyGbFormat2() {
        withFontFile("unicode-cmap.ttf", minimalFont(cmapFormat = 4)) { unicode ->
            withFontFile(
                "legacy-gb-windows-cmap.ttf",
                minimalFont(cmapFormat = 2, platform = 3, encoding = 3)
            ) { legacyWindows ->
                withFontFile(
                    "legacy-gb-mac-cmap.ttf",
                    minimalFont(cmapFormat = 2, platform = 1, encoding = 25)
                ) { legacyMac ->
                    assertTrue(hasAndroidCompatibleCmap(unicode))
                    assertFalse(hasAndroidCompatibleCmap(legacyWindows))
                    assertFalse(hasAndroidCompatibleCmap(legacyMac))
                }
            }
        }
    }

    @Test
    fun readsUnicodeCmapFromFirstFaceOfTtc() {
        val sfnt = minimalFont(cmapFormat = 4)
        // The TTC header is 16 bytes; its first face starts immediately after it.
        ByteBuffer.wrap(sfnt).order(ByteOrder.BIG_ENDIAN).putInt(20, 44)
        val ttc = ByteBuffer.allocate(16 + sfnt.size).order(ByteOrder.BIG_ENDIAN)
            .put("ttcf".toByteArray(Charsets.US_ASCII))
            .putInt(0x00010000)
            .putInt(1)
            .putInt(16)
            .put(sfnt)
            .array()

        withFontFile("unicode-cmap.ttc", ttc) { file ->
            assertTrue(hasAndroidCompatibleCmap(file))
        }
    }

    @Test
    fun rejectsFormat4WithOnlyTerminatingSegment() {
        withFontFile("terminator-only-cmap.ttf", minimalFont(cmapFormat = 4, includeMappedSegment = false)) { file ->
            assertFalse(hasAndroidCompatibleCmap(file))
        }
    }

    @Test
    fun rejectsFormat4WithTruncatedSegmentArrays() {
        val bytes = minimalFont(cmapFormat = 4)
        // sfnt header/directory (28) + cmap header/record (12) + length field (2).
        ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN).putShort(42, 26.toShort())
        withFontFile("truncated-format4-cmap.ttf", bytes) { file ->
            assertFalse(hasAndroidCompatibleCmap(file))
        }
    }

    private fun withFontFile(name: String, bytes: ByteArray, block: (File) -> Unit) {
        val file = File.createTempFile(name.substringBefore('.'), ".${name.substringAfterLast('.')}")
        try {
            file.writeBytes(bytes)
            block(file)
        } finally {
            file.delete()
        }
    }

    private fun minimalFont(
        cmapFormat: Int,
        platform: Int = 3,
        encoding: Int = 1,
        includeMappedSegment: Boolean = true
    ): ByteArray {
        val cmap = ByteArrayOutputStream().also { buffer ->
            DataOutputStream(buffer).use { out ->
                out.writeShort(0) // cmap version
                out.writeShort(1) // encoding records
                out.writeShort(platform) // platform id
                out.writeShort(encoding) // encoding id
                out.writeInt(12)  // subtable offset relative to cmap
                out.writeShort(cmapFormat)
                if (cmapFormat == 4) {
                    val segmentCount = if (includeMappedSegment) 2 else 1
                    out.writeShort(16 + segmentCount * 8) // full header + segment arrays
                    out.writeShort(0) // language
                    out.writeShort(segmentCount * 2) // segCountX2
                    out.writeShort(segmentCount * 2) // searchRange: fixtures use 1 or 2 segments
                    out.writeShort(if (segmentCount == 2) 1 else 0) // entrySelector
                    out.writeShort(0) // rangeShift
                    if (includeMappedSegment) out.writeShort(0x4E2D) // endCode: 中
                    out.writeShort(0xFFFF)
                    out.writeShort(0) // reservedPad
                    if (includeMappedSegment) out.writeShort(0x4E2D) // startCode: 中
                    out.writeShort(0xFFFF)
                    if (includeMappedSegment) out.writeShort(1) // idDelta
                    out.writeShort(1)
                    repeat(segmentCount) { out.writeShort(0) } // idRangeOffset
                }
            }
        }.toByteArray()
        return ByteArrayOutputStream().also { buffer ->
            DataOutputStream(buffer).use { out ->
                out.writeInt(0x00010000) // sfnt version
                out.writeShort(1) // one table
                out.writeShort(0)
                out.writeShort(0)
                out.writeShort(0)
                out.write("cmap".toByteArray(Charsets.US_ASCII))
                out.writeInt(0) // checksum
                out.writeInt(28) // table offset after sfnt header + table directory
                out.writeInt(cmap.size)
                out.write(cmap)
            }
        }.toByteArray()
    }
}
