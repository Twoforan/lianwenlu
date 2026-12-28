package com.lianwenqi.app.data

import com.lianwenqi.app.data.entity.OutlineItem
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OutlineSnapshotTest {
    private val item = OutlineItem(
        id = 11, bookId = 1, category = "人物", title = "江云", content = "在渡口等船",
        tag = "明线", updatedAt = 20, updatable = true, pinned = true
    )
    private val snapshot = OutlineSnapshot(
        items = listOf(item), categories = listOf("人物", "地名"), pinned = setOf("人物"),
        fields = mapOf("人物" to listOf(OUTLINE_HEAD_LABEL, "经历")),
        volumeIds = listOf(3), chapterIds = listOf(8, 9)
    )

    @Test
    fun timestampAndChapterChangesDoNotCreateADifferentOutline() {
        val next = snapshot.copy(
            items = listOf(item.copy(updatedAt = 99)),
            volumeIds = listOf(3, 4), chapterIds = listOf(8, 9, 10)
        )
        assertTrue(snapshot.sameOutline(next))
    }

    @Test
    fun identityContentFlagsAndSettingsArePartOfTheOutline() {
        listOf(
            item.copy(id = 12), item.copy(title = "江雨"), item.copy(content = "已登船"),
            item.copy(category = "地名"), item.copy(tag = "暗线"), item.copy(sortOrder = 2),
            item.copy(updatable = false), item.copy(pinned = false)
        ).forEach { changed ->
            assertFalse(snapshot.sameOutline(snapshot.copy(items = listOf(changed))))
        }
        assertFalse(snapshot.sameOutline(snapshot.copy(items = emptyList())))
        assertFalse(snapshot.sameOutline(snapshot.copy(categories = snapshot.categories.reversed())))
        assertFalse(snapshot.sameOutline(snapshot.copy(pinned = emptySet())))
        assertFalse(snapshot.sameOutline(snapshot.copy(fields = emptyMap())))
    }

    @Test
    fun blankFieldTemplatesDoNotCountAsTheFirstOutline() {
        fun hasContent(title: String, content: String) =
            snapshot.copy(items = listOf(item.copy(title = title, content = content))).hasContent()
        val blank = encodeOutlineFields(listOf(OUTLINE_HEAD_LABEL to "", "经历" to " \n"))
        assertFalse(snapshot.copy(items = emptyList()).hasContent())
        assertFalse(hasContent("", "  "))
        assertFalse(hasContent("…", blank))
        assertFalse(hasContent(OUTLINE_HEAD_LABEL, blank))
        assertTrue(hasContent("江云", blank))
        assertTrue(hasContent("", "旧版纯文本"))
        assertTrue(hasContent("", encodeOutlineFields(listOf(OUTLINE_HEAD_LABEL to "", "经历" to "已登船"))))
    }

    @Test
    fun largeCompressedSnapshotSurvivesArbitraryChunkBoundaries() {
        val random = Random(901)
        val content = buildString {
            append("长江🌊\r\n渡口\u0000\"船票\"\\")
            repeat(180_000) { append(random.nextInt(0x4e00, 0x9fff).toChar()) }
        }
        val source = snapshot.copy(items = listOf(item.copy(content = content), item.copy(id = 14)))
        val bytes = OutlineSnapshotCodec.encode(source)
        assertTrue(bytes.size > 256 * 1024)
        val chunks = (bytes.indices step 8191).mapIndexed { index, offset ->
            OutlineVersionChunk(7, index, bytes.copyOfRange(offset, minOf(bytes.size, offset + 8191)))
        }
        assertEquals(source, OutlineSnapshotCodec.decode(chunks))
    }

    @Test
    fun missingOrMisorderedChunksAreRejected() {
        val bytes = OutlineSnapshotCodec.encode(snapshot)
        val first = OutlineVersionChunk(7, 0, bytes.copyOfRange(0, 10))
        val last = OutlineVersionChunk(7, 1, bytes.copyOfRange(10, bytes.size))
        assertEquals(snapshot, OutlineSnapshotCodec.decode(listOf(first, last)))
        listOf(emptyList(), listOf(last), listOf(last, first), listOf(first, first, last)).forEach { chunks ->
            assertThrows(IllegalStateException::class.java) { OutlineSnapshotCodec.decode(chunks) }
        }
    }
}
