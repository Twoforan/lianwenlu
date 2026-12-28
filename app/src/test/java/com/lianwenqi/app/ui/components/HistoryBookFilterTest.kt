package com.lianwenqi.app.ui.components

import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.BookGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class HistoryBookFilterTest {
    private val groups = listOf(BookGroup(id = 1, name = "连载"), BookGroup(id = 2, name = "新建分组"))
    private val books = listOf(
        Book(id = 11, title = "同名", groupId = 1),
        Book(id = 12, title = "续作", groupId = 1),
        Book(id = 13, title = "同名")
    )
    private val sessionBooks = listOf(11L, 12L, 13L, null, 99L)

    private fun matches(group: Long?, book: Long?) =
        sessionBooks.filter(HistoryBookFilter(groups, books, group, book)::matches)

    @Test
    fun allIncludesMissingBooksButUngroupedAndUnboundStayDistinct() {
        assertEquals(sessionBooks, matches(null, null))
        assertEquals(listOf(13L), matches(-1, null))
        assertEquals(listOf(null), matches(null, -1))
        assertEquals(listOf(11L), matches(null, 11))
    }

    @Test
    fun groupLimitsBothMenuAndResultsEvenWhenBookIsNoLongerInGroup() {
        val filter = HistoryBookFilter(groups, books, 1, 13)
        assertEquals(listOf(null, 11L, 12L), filter.bookOptions.map { it.first })
        assertNull(filter.boundBookId)
        assertEquals(listOf(11L, 12L), sessionBooks.filter(filter::matches))
        assertEquals(listOf(12L), matches(1, 12))
        assertEquals(emptyList<Long?>(), matches(2, null))
    }

    @Test
    fun missingSelectionsFallBackToVisibleDefaults() {
        val filter = HistoryBookFilter(groups, books, 42, 99)
        assertFalse(filter.active)
        assertEquals(sessionBooks, sessionBooks.filter(filter::matches))
    }
}
