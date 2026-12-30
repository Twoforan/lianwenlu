package com.lianwenqi.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderBookmarkTextCapacityTest {
    private val limit = ReaderBookmarkTextCapacity.MAX_UTF8_BYTES

    @Test
    fun asciiFieldsShareOneInclusiveByteBudget() {
        val note = "a".repeat(limit / 2)
        val content = "b".repeat(limit - note.length)
        ReaderBookmarkTextCapacity.requireFits("", "")
        ReaderBookmarkTextCapacity.requireFits(note, content)
        ReaderBookmarkTextCapacity.requireFits(content, note)
        assertTooLong(note, content + "x")
        assertTooLong("x" + note, content)
    }

    @Test
    fun chineseUsesThreeBytesAndCountsBothFields() {
        val content = "中".repeat((limit - 1) / 3)
        assertEquals(limit - 1, content.toByteArray(Charsets.UTF_8).size)
        ReaderBookmarkTextCapacity.requireFits("a", content)
        ReaderBookmarkTextCapacity.requireFits(content, "a")
        assertTooLong("ab", content)
        assertTooLong(content, "ab")
        // UTF-16 code-unit length remains under the limit; only the actual UTF-8 check catches it.
        assertTooLong("", content + "中")
    }

    @Test
    fun emojiUsesFourBytesInsteadOfItsTwoUtf16CodeUnits() {
        val content = "😀".repeat(limit / 4)
        assertEquals(limit / 2, content.length)
        assertEquals(limit, content.toByteArray(Charsets.UTF_8).size)
        ReaderBookmarkTextCapacity.requireFits("", content)
        ReaderBookmarkTextCapacity.requireFits(content, "")
        assertTooLong("a", content)
        assertTooLong("", content + "😀")
    }

    @Test
    fun mixedTextFitsAtExactBoundaryAndCannotSpendTheBudgetTwice() {
        val note = "转折😀\n" // 6 + 4 + 1 UTF-8 bytes.
        val noteBytes = note.toByteArray(Charsets.UTF_8).size
        assertEquals(11, noteBytes)
        val content = "x".repeat(limit - noteBytes)
        ReaderBookmarkTextCapacity.requireFits(note, content)
        assertTooLong(note + "中", content)
        assertTooLong(note, content + "x")
        assertTooLong("中".repeat(limit / 3), "😀".repeat(limit / 4))
    }

    @Test
    fun textLargerThanThreeMibIsRejectedInEitherFieldWithoutClipping() {
        val pasted = "中".repeat(1_200_000)
        // Each Chinese character needs three bytes, so this is larger than 3 MiB in UTF-8.
        assertTrue(pasted.length.toLong() * 3 > 3L * 1024 * 1024)
        assertTooLong("", pasted)
        assertTooLong(pasted, "")
        assertEquals(1_200_000, pasted.length)
        assertTrue(pasted.all { it == '中' })
    }

    private fun assertTooLong(note: String, content: String) {
        val error = runCatching { ReaderBookmarkTextCapacity.requireFits(note, content) }.exceptionOrNull()
        assertTrue("Expected IllegalArgumentException, got $error", error is IllegalArgumentException)
        assertTrue(error?.message.orEmpty().contains("过长"))
        assertTrue(error?.message.orEmpty().contains("256 KiB"))
        assertTrue(error?.message.orEmpty().contains("缩短"))
    }
}
