package com.lianwenqi.app.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.lianwenqi.app.data.entity.ReaderBookmark
import kotlinx.coroutines.flow.Flow

@Dao
interface ReaderBookmarkDao {
    /** 隐藏已失效分卷中的历史孤儿章节，口径与 ChapterDao 的有效章节查询一致。 */
    @Query(
        "SELECT b.* FROM reader_bookmark b " +
            "INNER JOIN book ON book.id = b.bookId " +
            "INNER JOIN chapter c ON c.id = b.chapterId AND c.bookId = b.bookId " +
            "LEFT JOIN volume v ON v.id = c.volumeId " +
            "WHERE b.bookId = :bookId AND (c.volumeId IS NULL OR (v.id IS NOT NULL AND v.bookId = c.bookId)) " +
            "ORDER BY b.createdAt DESC, b.id DESC"
    )
    fun observeByBook(bookId: Long): Flow<List<ReaderBookmark>>

    @Query("SELECT * FROM reader_bookmark WHERE id = :id")
    suspend fun getById(id: Long): ReaderBookmark?

    @Query(
        "SELECT * FROM reader_bookmark " +
            "WHERE bookId = :bookId AND chapterId = :chapterId AND characterOffset = :characterOffset"
    )
    suspend fun getByPosition(bookId: Long, chapterId: Long, characterOffset: Int): ReaderBookmark?

    /** 只读取归属信息，不为保存书签把整章正文载入 CursorWindow。 */
    @Query(
        "SELECT EXISTS(SELECT 1 FROM chapter c " +
            "INNER JOIN book ON book.id = c.bookId " +
            "LEFT JOIN volume v ON v.id = c.volumeId " +
            "WHERE c.id = :chapterId AND c.bookId = :bookId " +
            "AND (c.volumeId IS NULL OR (v.id IS NOT NULL AND v.bookId = c.bookId)))"
    )
    suspend fun isValidChapter(bookId: Long, chapterId: Long): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(bookmark: ReaderBookmark): Long

    @Update
    suspend fun update(bookmark: ReaderBookmark)

    @Delete
    suspend fun delete(bookmark: ReaderBookmark)

    @Query("DELETE FROM reader_bookmark WHERE bookId = :bookId AND id = :id")
    suspend fun deleteById(bookId: Long, id: Long)
}
