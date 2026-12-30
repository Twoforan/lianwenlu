package com.lianwenqi.app.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.lianwenqi.app.data.entity.ReaderNote
import kotlinx.coroutines.flow.Flow

@Dao
interface ReaderNoteDao {
    /** 列表保留已关闭显示的笔记，过滤历史遗留的孤立章节和跨书分卷。 */
    @Query(
        "SELECT n.* FROM reader_note n " +
            "INNER JOIN book b ON b.id = n.bookId " +
            "INNER JOIN chapter c ON c.id = n.chapterId AND c.bookId = n.bookId " +
            "LEFT JOIN volume v ON v.id = c.volumeId " +
            "WHERE n.bookId = :bookId AND (c.volumeId IS NULL OR v.bookId = c.bookId) " +
            "ORDER BY n.updatedAt DESC, n.id DESC"
    )
    fun observeByBook(bookId: Long): Flow<List<ReaderNote>>

    @Query("SELECT * FROM reader_note WHERE id = :id")
    suspend fun getById(id: Long): ReaderNote?

    @Query(
        "SELECT * FROM reader_note WHERE bookId = :bookId AND chapterId = :chapterId " +
            "AND characterOffset = :characterOffset AND content = :content"
    )
    suspend fun getBySelection(bookId: Long, chapterId: Long, characterOffset: Int, content: String): ReaderNote?

    /** 只校验归属，避免将可能超出 CursorWindow 的整章正文载入内存。 */
    @Query(
        "SELECT EXISTS(SELECT 1 FROM chapter c INNER JOIN book b ON b.id = c.bookId " +
            "LEFT JOIN volume v ON v.id = c.volumeId " +
            "WHERE c.id = :chapterId AND c.bookId = :bookId AND (c.volumeId IS NULL OR v.bookId = c.bookId))"
    )
    suspend fun isValidChapter(bookId: Long, chapterId: Long): Boolean

    @Insert
    suspend fun insert(note: ReaderNote): Long

    @Update
    suspend fun update(note: ReaderNote)

    @Query("DELETE FROM reader_note WHERE bookId = :bookId AND id = :id")
    suspend fun deleteById(bookId: Long, id: Long)
}
