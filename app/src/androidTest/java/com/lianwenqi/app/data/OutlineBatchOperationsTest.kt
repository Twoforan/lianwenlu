package com.lianwenqi.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.entity.OutlineItem
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OutlineBatchOperationsTest {
    private lateinit var db: AppDatabase
    private lateinit var outlines: OutlineRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        outlines = OutlineRepository(db)
    }

    @After
    fun tearDown() = db.close()

    private suspend fun add(bookId: Long = 1, category: String = "CHARACTER"): Long =
        outlines.insertOutline(OutlineItem(bookId = bookId, category = category, title = "条目", content = "旧正文"))

    @Test
    fun movingReadsLatestValuesAndLeavesUnselectedItemsUntouched() = runBlocking {
        val first = add()
        val second = add()
        val untouched = add(category = "WORLD")
        val edited = outlines.getById(first)!!.copy(content = "选中后修改的正文", pinned = true, updatable = true, sortOrder = 7)
        outlines.updateOutline(edited)

        outlines.moveOutlines(1, listOf(first, second, first), "WORLD")

        val moved = outlines.getById(first)!!
        assertEquals("WORLD", moved.category)
        assertEquals(edited.content, moved.content)
        assertTrue(moved.pinned)
        assertTrue(moved.updatable)
        assertEquals(7, moved.sortOrder)
        assertEquals("WORLD", outlines.getById(second)!!.category)
        assertEquals("旧正文", outlines.getById(untouched)!!.content)
    }

    @Test
    fun deletingDeduplicatesAndOnlyRemovesTheRequestedItems() = runBlocking {
        val first = add()
        val second = add()
        val untouched = add()
        outlines.deleteOutlines(1, listOf(first, second, first))
        assertNull(outlines.getById(first))
        assertNull(outlines.getById(second))
        assertNotNull(outlines.getById(untouched))
    }

    @Test
    fun allSelectionBeyondSqliteBindingLimitCanMoveAndDelete() = runBlocking {
        val ids = outlines.inTransaction { (1..1_005).map { add() } }
        outlines.moveOutlines(1, ids, "WORLD")
        assertEquals(1_005, outlines.getByIds(ids).count { it.category == "WORLD" })
        outlines.deleteOutlines(1, ids)
        assertTrue(outlines.getOutline(1).isEmpty())
    }

    @Test
    fun crossBookItemsRejectTheWholeMoveAndDelete() = runBlocking {
        val own = add()
        val other = add(bookId = 2)
        try {
            outlines.moveOutlines(1, listOf(own, other), "WORLD")
            fail("跨书籍移动应失败")
        } catch (_: IllegalArgumentException) { }
        assertEquals("CHARACTER", outlines.getById(own)!!.category)
        assertEquals("CHARACTER", outlines.getById(other)!!.category)
        try {
            outlines.deleteOutlines(1, listOf(own, other))
            fail("跨书籍删除应失败")
        } catch (_: IllegalArgumentException) { }
        assertNotNull(outlines.getById(own))
        assertNotNull(outlines.getById(other))
    }
}
