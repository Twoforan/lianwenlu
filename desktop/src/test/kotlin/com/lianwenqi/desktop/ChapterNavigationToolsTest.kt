package com.lianwenqi.desktop

import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import java.awt.Component
import java.awt.Container
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.swing.JButton
import javax.swing.JList
import javax.swing.JTextField
import javax.swing.SwingUtilities
import org.junit.Assert.*
import org.junit.Test

class ChapterNavigationToolsTest {
    @Test fun summarySegmentsPreserveOffsetsAndThreeSentenceGroups() {
        val summary = "  雨落。风起！？  客人到了；\n船还没来……灯亮了。钟响了！\n有人敲门。  "
        val clean = summary.trim()
        val segments = summaryTagSegments(summary)
        assertEquals(3, segments.size)
        assertEquals("雨落。风起！？  客人到了；", segments[0].text)
        assertEquals("船还没来……灯亮了。钟响了！", segments[1].text)
        assertEquals("有人敲门。", segments[2].text)
        segments.forEachIndexed { index, segment ->
            assertEquals(index, segment.index)
            assertEquals(segment.text, clean.substring(segment.start, segment.end))
        }
        assertTrue(summaryTagSegments("\n 。！？\n").isEmpty())
    }

    @Test fun tagSelectionReplacementAndClearingPreserveOtherChaptersAndInvalidateChangedSummary() {
        val summary = "甲。乙。丙。丁。"
        val segments = summaryTagSegments(summary)
        var entries = replaceSummaryTagSelection("a", summary, emptyList(), segments[0], listOf("  重逢 ", "伏笔", "重逢", ""))
        assertEquals(listOf("重逢", "伏笔"), entries.single().tags)
        assertTrue(entries.single().matches(summary, segments[0]))
        assertFalse(entries.single().matches("甲改。乙。丙。丁。", segments[0]))
        assertEquals(summaryTagHash(summary), summaryTagHash("  $summary \n"))
        val otherChapter = entries.single().copy(chapterId = "b")
        entries = replaceSummaryTagSelection("a", summary, entries + otherChapter, segments[1], listOf("归来"))
        entries = replaceSummaryTagSelection("a", summary, entries, segments[0], listOf("紧张"))
        assertEquals(3, entries.size)
        assertEquals(listOf("紧张"), entries.single { it.chapterId == "a" && it.segmentIndex == 0 }.tags)
        entries = replaceSummaryTagSelection("a", summary, entries, segments[0], emptyList())
        assertEquals(listOf(otherChapter, entries.single { it.chapterId == "a" }), entries)
        assertEquals(1, entries.single { it.chapterId == "a" }.segmentIndex)
        assertThrows(IllegalArgumentException::class.java) {
            replaceSummaryTagSelection("a", "梗概已变", entries, segments[0], listOf("旧段"))
        }
    }

    @Test fun wholeBookSearchCountsLiteralBodyMatchesAndOptionalTitlesWithoutSearchingSummary() {
        val first = DraftChapter(title = "月下", summary = "月月月", content = "前文。月月和月。")
        val titleOnly = DraftChapter(title = "明月", summary = "月", content = "渡口。")
        val book = BookDraft(title = "月", chapters = listOf(first, titleOnly))
        val body = chapterSearchHits(book, "月", false)
        assertEquals(1, body.size)
        assertEquals(3, body.single().count)
        assertEquals(3, body.single().offset)
        assertEquals(first.id, body.single().chapterId)
        val all = chapterSearchHits(book, "月", true)
        assertEquals(listOf(4, 1), all.map { it.count })
        assertEquals(0, all.last().offset)
        assertEquals(titleOnly.id, all.last().chapterId)
        assertTrue(chapterSearchHits(book, "  ", true).isEmpty())
        assertTrue(chapterSearchHits(book, "月月月", false).isEmpty())
        assertEquals(1, chapterSearchHits(book, "月月", false).single().count)
    }

    @Test fun wholeBookResultOpenUsesSelectedChapterAndBodyOffset() {
        val first = DraftChapter(title = "第一章", content = "长街之后有渡口。")
        val second = DraftChapter(title = "第二章", content = "渡口。")
        val book = BookDraft(title = "归乡", chapters = listOf(first, second))
        val ready = CountDownLatch(1)
        val opened = mutableListOf<Pair<String, Int>>()
        lateinit var search: ChapterBookSearch
        SwingUtilities.invokeAndWait {
            setupUi()
            search = ChapterBookSearch(book) { id, offset -> opened += id to offset }
            search.named<JList<*>>("editor.bookSearch.results").addListSelectionListener {
                if (search.named<JList<*>>("editor.bookSearch.results").selectedIndex >= 0) ready.countDown()
            }
            search.named<JTextField>("editor.bookSearch.query").text = "渡口"
        }
        try {
            assertTrue("搜索结果未返回", ready.await(8, TimeUnit.SECONDS))
            SwingUtilities.invokeAndWait {
                search.button("打开章节").doClick(0)
                search.button("下一章").doClick(0)
                search.button("打开章节").doClick(0)
                assertEquals(listOf(first.id to 5, second.id to 0), opened)
                assertFalse(search.button("下一章").isEnabled)
                search.button("上一章").doClick(0)
                assertFalse(search.button("上一章").isEnabled)
            }
        } finally { SwingUtilities.invokeAndWait { search.stop() } }
    }

    private fun Container.tree(): Sequence<Component> = sequence {
        for (child in components) { yield(child); if (child is Container) yieldAll(child.tree()) }
    }
    private inline fun <reified T> Container.named(name: String): T = tree().filterIsInstance<T>().first { (it as Component).name == name }
    private fun Container.button(text: String) = tree().filterIsInstance<JButton>().first { it.text == text }
}
