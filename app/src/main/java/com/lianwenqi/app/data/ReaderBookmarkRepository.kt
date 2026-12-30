package com.lianwenqi.app.data

import androidx.room.withTransaction
import com.lianwenqi.app.data.entity.ReaderBookmark
import kotlinx.coroutines.flow.Flow

/** 书签只影响阅读元数据，不修改章节正文、编辑光标或书籍修改时间。 */
class ReaderBookmarkRepository(private val db: AppDatabase) {
    private val dao = db.readerBookmarkDao()

    /** 最近创建的书签在前；同一时间按 id 倒序，保证稳定顺序。 */
    fun observeBookmarks(bookId: Long): Flow<List<ReaderBookmark>> = dao.observeByBook(bookId)

    /**
     * 同一书籍 / 章节 / 字符位置再次保存时更新比例、备注与摘录，保留原 id 和创建时间。
     * 字符偏移不得为负，比例必须有限（超出 0..1 时夹取）；无效或跨书章节抛出 IllegalArgumentException。
     * 不对备注、摘录做 trim 或从正文重新生成，允许用户编辑及清空。
     * 备注与摘录合计最多 256 KiB UTF-8；超限时拒绝整次保存，不截断或覆盖已有内容。
     */
    suspend fun saveBookmark(
        bookId: Long,
        chapterId: Long,
        characterOffset: Int,
        fraction: Float,
        note: String,
        content: String
    ): ReaderBookmark = db.withTransaction {
        ReaderBookmarkTextCapacity.requireFits(note, content)
        require(characterOffset >= 0) { "书签字符位置不能为负数" }
        require(fraction.isFinite()) { "书签阅读比例必须是有限数值" }
        require(dao.isValidChapter(bookId, chapterId)) { "书签章节不存在、已删除或不属于这本书" }

        val bookmark = ReaderBookmark(
            bookId = bookId,
            chapterId = chapterId,
            characterOffset = characterOffset,
            fraction = fraction.coerceIn(0f, 1f),
            note = note,
            content = content,
            createdAt = System.currentTimeMillis()
        )
        val id = dao.insert(bookmark)
        if (id != -1L) {
            bookmark.copy(id = id)
        } else {
            val existing = checkNotNull(dao.getByPosition(bookId, chapterId, characterOffset)) {
                "书签保存失败，未找到冲突位置的原书签"
            }
            existing.copy(fraction = bookmark.fraction, note = note, content = content).also { dao.update(it) }
        }
    }

    /** 仅删除指定书籍的书签；不存在或不属于该书时不做操作。 */
    suspend fun deleteBookmark(bookId: Long, id: Long) {
        dao.deleteById(bookId, id)
    }
}
