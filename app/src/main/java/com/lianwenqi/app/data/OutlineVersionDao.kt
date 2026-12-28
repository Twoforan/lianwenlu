package com.lianwenqi.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.lianwenqi.app.data.entity.Book
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/** 版本属于书籍。卷被改名、删除或梗概归档被裁剪时仍保留当时的卷名和大纲。 */
@Serializable
@Entity(
    tableName = "outline_version",
    foreignKeys = [ForeignKey(
        entity = Book::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE
    )],
    indices = [Index(value = ["bookId", "isOriginal", "createdAt"])]
)
data class OutlineVersionInfo(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val isOriginal: Boolean,
    val volumeId: Long?,
    val name: String,
    val createdAt: Long,
    val itemCount: Int
)

/** 列表只查元数据；整本书的大纲超过 CursorWindow 上限时逐块读取。 */
@Entity(
    tableName = "outline_version_chunk",
    primaryKeys = ["versionId", "position"],
    foreignKeys = [ForeignKey(
        entity = OutlineVersionInfo::class, parentColumns = ["id"], childColumns = ["versionId"],
        onDelete = ForeignKey.CASCADE
    )]
)
class OutlineVersionChunk(val versionId: Long, val position: Int, val payload: ByteArray)

/** 仅为新建书籍登记。首次写正文时用掉资格，老书和恢复的书籍都不会自动补造原始设定。 */
@Entity(
    tableName = "outline_version_start",
    foreignKeys = [ForeignKey(
        entity = Book::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE
    )]
)
data class OutlineVersionStart(@PrimaryKey val bookId: Long)

@Dao
interface OutlineVersionDao {
    @Query("SELECT * FROM outline_version WHERE bookId = :bookId ORDER BY isOriginal DESC, createdAt DESC, id DESC")
    fun observe(bookId: Long): Flow<List<OutlineVersionInfo>>

    @Query("SELECT * FROM outline_version WHERE bookId = :bookId ORDER BY isOriginal DESC, createdAt DESC, id DESC")
    suspend fun list(bookId: Long): List<OutlineVersionInfo>

    @Query("SELECT * FROM outline_version WHERE bookId = :bookId AND id = :versionId")
    suspend fun get(bookId: Long, versionId: Long): OutlineVersionInfo?

    @Query("SELECT id FROM outline_version WHERE bookId = :bookId AND isOriginal = 1 LIMIT 1")
    suspend fun originalId(bookId: Long): Long?

    @Query("SELECT * FROM outline_version WHERE bookId = :bookId ORDER BY isOriginal ASC, createdAt DESC, id DESC LIMIT 1")
    suspend fun latestHistoryOrOriginal(bookId: Long): OutlineVersionInfo?

    @Insert
    suspend fun insert(info: OutlineVersionInfo): Long

    @Insert
    suspend fun insertChunk(chunk: OutlineVersionChunk)

    @Query("SELECT * FROM outline_version_chunk WHERE versionId = :versionId ORDER BY position ASC")
    suspend fun chunks(versionId: Long): List<OutlineVersionChunk>

    @Query("DELETE FROM outline_version WHERE bookId = :bookId AND id = :versionId AND isOriginal = :original")
    suspend fun delete(bookId: Long, versionId: Long, original: Boolean): Int

    @Query("DELETE FROM outline_version WHERE bookId = :bookId")
    suspend fun deleteByBook(bookId: Long)

    @Insert
    suspend fun registerBook(start: OutlineVersionStart)

    @Query(
        "SELECT s.bookId FROM outline_version_start s JOIN chapter c ON c.bookId = s.bookId " +
            "WHERE c.id = :chapterId"
    )
    suspend fun startingBook(chapterId: Long): Long?

    @Query("DELETE FROM outline_version_start WHERE bookId = :bookId")
    suspend fun finishStart(bookId: Long)

    /** 与目录同一有效章节口径；截取分卷范围时排除未分卷章节，不加载梗概和正文。 */
    @Query(
        "SELECT c.id FROM chapter c LEFT JOIN volume v ON v.id = c.volumeId AND v.bookId = c.bookId " +
            "WHERE c.bookId = :bookId AND ((:throughVolumeId IS NULL AND c.volumeId IS NULL) OR " +
            "(v.id IS NOT NULL AND (:throughVolumeId IS NULL OR v.sortOrder < :throughOrder OR " +
            "(v.sortOrder = :throughOrder AND v.id <= :throughVolumeId)))) ORDER BY c.sortOrder, c.id"
    )
    suspend fun chapterIds(bookId: Long, throughVolumeId: Long?, throughOrder: Int?): List<Long>
}

internal object OutlineVersionMigration47To48 : Migration(47, 48) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS outline_version (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                bookId INTEGER NOT NULL,
                isOriginal INTEGER NOT NULL,
                volumeId INTEGER,
                name TEXT NOT NULL,
                createdAt INTEGER NOT NULL,
                itemCount INTEGER NOT NULL,
                FOREIGN KEY(bookId) REFERENCES book(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )"""
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_outline_version_bookId_isOriginal_createdAt " +
                "ON outline_version (bookId, isOriginal, createdAt)"
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS outline_version_chunk (
                versionId INTEGER NOT NULL,
                position INTEGER NOT NULL,
                payload BLOB NOT NULL,
                PRIMARY KEY(versionId, position),
                FOREIGN KEY(versionId) REFERENCES outline_version(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )"""
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS outline_version_start (
                bookId INTEGER NOT NULL PRIMARY KEY,
                FOREIGN KEY(bookId) REFERENCES book(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )"""
        )
    }
}
