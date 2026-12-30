package com.lianwenqi.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import com.lianwenqi.app.data.entity.MemoryChunk
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.data.entity.ReaderBookmark
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.sync.BookDraft
import com.lianwenqi.sync.DraftChapter
import com.lianwenqi.sync.DraftOutline
import com.lianwenqi.sync.DraftVolume
import com.lianwenqi.sync.MergePlan
import com.lianwenqi.sync.newId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LanBookStoreTest {
    private lateinit var db: AppDatabase
    private lateinit var store: LanBookStore
    private val desktop = newId()

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).build()
        store = LanBookStore(db)
    }

    @After
    fun close() = db.close()

    @Test
    fun firstReadAssignsStableIdsAndFiltersOrphansWithoutTruncatingText() = runBlocking {
        val id = db.bookDao().insert(Book(title = "同名", intro = "前言"))
        val other = db.bookDao().insert(Book(title = "同名"))
        val volume = db.volumeDao().insert(Volume(bookId = id, title = "卷"))
        val foreign = db.volumeDao().insert(Volume(bookId = other, title = "外卷"))
        val content = "光".repeat(199_998) + "🌙"
        db.chapterDao().insert(Chapter(bookId = id, volumeId = volume, title = "章", content = content))
        db.chapterDao().insert(Chapter(bookId = id, volumeId = foreign, title = "错书"))
        db.chapterDao().insert(Chapter(bookId = id, volumeId = 999, title = "孤儿"))
        db.outlineDao().insert(OutlineItem(bookId = id, category = "异闻录", title = "雪", pinned = true))

        val first = store.snapshot(id, desktop)
        val draft = requireNotNull(first.draft)
        assertTrue(first.baseline.isEmpty())
        assertEquals(content, draft.chapters.single().content)
        assertEquals(draft.volumes.single().id, draft.chapters.single().volumeId)
        assertEquals("异闻录", draft.outlines.single().category)
        assertTrue(draft.outlines.single().pinned)
        assertEquals(4, draft.fingerprints().size)
        assertEquals(draft, LanBookStore(db).snapshot(id, newId()).draft)
        assertNotEquals(draft.id, store.snapshot(other, desktop).draft!!.id)
        assertEquals(id, store.apply(first, desktop, draft))
        assertEquals(3, db.chapterDao().countByBook(id))
        assertEquals(draft.fingerprints(), store.snapshot(id, desktop).baseline)
        assertTrue(store.snapshot(other, desktop).baseline.isEmpty())
        assertTrue(store.snapshot(id, newId()).baseline.isEmpty())
        val long = db.chapterDao().insert(Chapter(bookId = id, title = "超长", content = content + "尾"))
        rejected("超过") { store.snapshot(id, desktop) }
        assertEquals(content + "尾", db.chapterDao().getById(long)!!.content)
        assertEquals(4, db.lanSyncDao().identities(id).size)
    }

    @Test
    fun receiveNewBookRoundTripsWithCustomOutlinesNullableVolumeAndIndependentBaselines() = runBlocking {
        val volume = DraftVolume(title = "甲卷")
        val draft = BookDraft(
            title = "同名", intro = "完整简介", volumePrefix = "卷%N", chapterPrefix = "%n.",
            volumes = listOf(volume),
            chapters = listOf(
                DraftChapter(volumeId = volume.id, title = "同一标题", summary = "梗概", content = "正文", order = 1),
                DraftChapter(title = "同一标题", content = "未分卷")
            ),
            outlines = listOf(DraftOutline(category = "风俗", tag = "旧闻", title = "节日", content = "元月", updatable = true))
        )
        val otherId = db.bookDao().insert(Book(title = "同名"))
        val empty = store.snapshot(null, desktop)
        assertNull(empty.bookId)
        assertNull(empty.draft)
        assertTrue(empty.baseline.isEmpty())
        val id = store.apply(empty, desktop, draft)
        assertNotEquals(otherId, id)
        assertEquals(2, db.bookDao().getAll().size)
        assertNull(db.chapterDao().getValidByBook(id).first().volumeId)
        assertEquals("风俗", db.outlineDao().observeByBook(id).first().single().category)
        val received = store.snapshot(id, desktop)
        assertEquals(draft.canonical(), received.draft)
        assertEquals(draft.fingerprints(), received.baseline)
        rejected("已有此书") { store.apply(empty, desktop, draft) }
        val second = newId()
        val otherPeer = store.snapshot(id, second)
        val edited = draft.copy(title = "改名", outlines = draft.outlines.map { it.copy(content = "新年", pinned = true) })
        assertEquals(id, store.apply(otherPeer, second, edited))
        assertEquals(edited.canonical(), store.snapshot(id, desktop).draft)
        assertEquals(received.baseline, store.snapshot(id, desktop).baseline)
        assertEquals(edited.fingerprints(), store.snapshot(id, second).baseline)
        assertEquals(2, db.bookDao().getAll().size)
    }

    @Test
    fun updateInPlacePreservesBindingsBookmarksAndCursorAndInvalidatesOnlyChangedVectors() = runBlocking {
        val id = db.bookDao().insert(Book(title = "云", styleId = 17, aiModelId = 9, groupId = 4, pinned = true))
        val oldVolume = db.volumeDao().insert(Volume(bookId = id, title = "第一卷"))
        val first = db.chapterDao().insert(Chapter(bookId = id, volumeId = oldVolume, title = "旧章", content = "月亮升起", lastCursor = 4))
        val second = db.chapterDao().insert(Chapter(bookId = id, title = "不改", content = "太阳落下", sortOrder = 1, lastCursor = 2))
        db.bookDao().touch(id, 4, first, "旧章")
        val bookmark = ReaderBookmark(bookId = id, chapterId = first, characterOffset = 1, fraction = .25f, note = "书签", content = "月", createdAt = 1)
        val bookmarkId = db.readerBookmarkDao().insert(bookmark)
        db.memoryChunkDao().insertAll(listOf(first, second).map { chapterId ->
            MemoryChunk(bookId = id, chapterId = chapterId, chunkIndex = 0, text = "旧文本", hash = "h", chapterUpdatedAt = 1, dim = 1, vector = ByteArray(4))
        })
        val expected = store.snapshot(id, desktop)
        val original = requireNotNull(expected.draft)
        // 此时仅本机的封面和光标改变，提交应使用最新行，不能用预览时的旧本地属性覆盖。
        val book = db.bookDao().getById(id)!!.copy(coverPath = "local-only", coverColor = 99, coverGlyph = "月")
        db.bookDao().update(book)
        val unchanged = db.chapterDao().getById(second)!!.copy(lastCursor = 3)
        db.chapterDao().update(unchanged)
        val newVolume = DraftVolume(title = "第二卷", order = 1)
        val updated = original.copy(
            title = "云外", volumes = listOf(original.volumes.single().copy(title = "初卷"), newVolume),
            chapters = listOf(
                original.chapters.first().copy(title = "新章", volumeId = newVolume.id, content = "月", summary = "新梗概"),
                original.chapters.last(), DraftChapter(title = "新章", order = 2)
            )
        )
        assertEquals(id, store.apply(expected, desktop, updated))
        val saved = db.bookDao().getById(id)!!
        assertEquals(book.copy(title = "云外", lastChapterTitle = "新章", updatedAt = saved.updatedAt), saved)
        assertEquals("初卷", db.volumeDao().getById(oldVolume)!!.title)
        val changed = db.chapterDao().getById(first)!!
        assertEquals(1, changed.lastCursor)
        assertEquals("第二卷", db.volumeDao().getById(requireNotNull(changed.volumeId))!!.title)
        assertEquals(unchanged, db.chapterDao().getById(second))
        assertEquals(bookmark.copy(id = bookmarkId), db.readerBookmarkDao().getById(bookmarkId))
        assertEquals(listOf(second), db.memoryChunkDao().vectorizedChapterIds(id))
        val after = store.snapshot(id, desktop)
        assertEquals(updated.canonical(), after.draft)
        assertEquals(updated.fingerprints(), after.baseline)
        store.apply(after, desktop, updated)
        assertEquals(saved, db.bookDao().getById(id))
        assertEquals(changed, db.chapterDao().getById(first))
    }

    @Test
    fun rejectsWrongPeerStaleBaselineAndConcurrentEditsEvenWhenTimestampsDoNotChange() = runBlocking {
        val id = db.bookDao().insert(Book(title = "星空"))
        val chapter = db.chapterDao().insert(Chapter(bookId = id, title = "章", content = "原文"))
        val original = store.snapshot(id, desktop)
        val draft = requireNotNull(original.draft)
        rejected("电脑已改变") { store.apply(original, newId(), draft) }
        store.apply(original, desktop, draft)
        rejected("同步记录已改变") { store.apply(original, desktop, draft.copy(title = "旧预览")) }
        val expected = store.snapshot(id, desktop)
        val changed = db.chapterDao().getById(chapter)!!.copy(content = "本机新稿")
        db.chapterDao().update(changed)
        rejected("预览后") { store.apply(expected, desktop, draft.copy(title = "旧预览")) }
        assertEquals("星空", db.bookDao().getById(id)!!.title)
        assertEquals(changed, db.chapterDao().getById(chapter))
        assertEquals(draft.fingerprints(), store.snapshot(id, desktop).baseline)
    }

    @Test
    fun crossBookIdsMissingEntriesAndManualAreRejectedWithoutCreatingPartialBooks() = runBlocking {
        val a = BookDraft(title = "甲", chapters = listOf(DraftChapter(title = "甲章")))
        val b = BookDraft(title = "乙", outlines = listOf(DraftOutline(title = "乙设定")))
        val empty = store.snapshot(null, desktop)
        val aId = store.apply(empty, desktop, a)
        val bId = store.apply(empty, desktop, b)
        val original = store.snapshot(aId, desktop)
        rejected("书稿不匹配") { store.apply(original, desktop, b) }
        rejected("缺少") { store.apply(original, desktop, a.copy(chapters = emptyList())) }
        rejected("其他书稿") { store.apply(original, desktop, a.copy(outlines = b.outlines)) }
        rejected("其他书稿") { store.apply(empty, desktop, a.copy(id = newId())) }
        rejected("内置说明书") { store.apply(empty, desktop, a.copy(id = newId(), title = ManualSeeder.TITLE)) }
        assertEquals(original, store.snapshot(aId, desktop))
        assertEquals(b, store.snapshot(bId, desktop).draft)
        assertEquals(2, db.bookDao().getAll().size)
        val manual = db.bookDao().insert(Book(title = ManualSeeder.TITLE))
        rejected("说明书") { store.snapshot(manual, desktop) }
        db.manualBookId = flowOf(manual)
        db.bookDao().update(db.bookDao().getById(manual)!!.copy(title = "改名后仍是说明书"))
        rejected("说明书") { store.snapshot(manual, desktop) }
        assertTrue(db.lanSyncDao().identities(manual).isEmpty())
    }

    @Test
    fun desktopCopyCanRestoreLocallyDeletedEntryUnderSameUuid() = runBlocking {
        val draft = BookDraft(title = "回收", chapters = listOf(DraftChapter(title = "保留", content = "原文")))
        val id = store.apply(store.snapshot(null, desktop), desktop, draft)
        val old = db.chapterDao().getByBook(id).single().id
        db.chapterDao().deleteById(old)
        val deleted = store.snapshot(id, desktop)
        assertTrue(deleted.draft!!.chapters.isEmpty())
        val merged = MergePlan(deleted.draft, draft, deleted.baseline).resolve()
        store.apply(deleted, desktop, merged)
        assertEquals(draft, store.snapshot(id, desktop).draft)
        assertNotEquals(old, db.chapterDao().getByBook(id).single().id)
    }

    @Test
    fun baselineWriteFailureRollsBackDraftIdentityAndPreviousBaselineTogether() = runBlocking {
        val draft = BookDraft(title = "事务", chapters = listOf(DraftChapter(title = "第一章", content = "旧内容")))
        val id = store.apply(store.snapshot(null, desktop), desktop, draft)
        val original = store.snapshot(id, desktop)
        val changed = draft.copy(title = "新标题", chapters = listOf(draft.chapters.single().copy(content = "新内容"), DraftChapter(title = "第二章")))
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_lan BEFORE INSERT ON lan_baseline BEGIN SELECT RAISE(ABORT, 'reject_lan'); END"
        )
        rejected("reject_lan") { store.apply(original, desktop, changed) }
        assertEquals(original, store.snapshot(id, desktop))
        assertEquals(2, db.lanSyncDao().identities(id).size)
        assertEquals(1, db.chapterDao().countByBook(id))
    }

    private suspend fun rejected(reason: String, block: suspend () -> Unit) {
        val error = runCatching { block() }.exceptionOrNull()
        assertTrue("Expected $reason, got $error", error?.message?.contains(reason) == true)
    }
}
