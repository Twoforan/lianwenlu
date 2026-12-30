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

/** 同步 UUID 在全库唯一，Room 自增 id 只在本机、当前实体类型内有意义。 */
@Entity(
    tableName = "lan_identity",
    foreignKeys = [
        ForeignKey(entity = Book::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index(value = ["bookId", "kind", "localId"], unique = true)]
)
data class LanIdentity(
    @PrimaryKey val syncId: String,
    val bookId: Long,
    val kind: String,
    val localId: Long
)

/** 按条目存上次共同版本的指纹，避免大书的全部基线挤在一个 CursorWindow 行里。 */
@Entity(
    tableName = "lan_baseline",
    primaryKeys = ["bookId", "desktopId", "syncId"],
    foreignKeys = [
        ForeignKey(entity = Book::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)
    ]
)
data class LanBaseline(val bookId: Long, val desktopId: String, val syncId: String, val fingerprint: String)

@Dao
interface LanSyncDao {
    @Query("SELECT * FROM lan_identity WHERE bookId = :bookId")
    suspend fun identities(bookId: Long): List<LanIdentity>

    @Query("SELECT EXISTS(SELECT 1 FROM lan_identity WHERE syncId IN (:ids))")
    suspend fun containsAny(ids: List<String>): Boolean

    @Insert
    suspend fun insertIdentities(rows: List<LanIdentity>)

    // 旧版删除/导入路径只认识本地实体。下次同步时回收已删子项的映射，让另一端的
    // 原稿可按同一 UUID 补回。本地仍存在的孤儿章节也保留映射，防止错误复用。
    @Query(
        "DELETE FROM lan_identity WHERE bookId = :bookId AND (" +
            "(kind = 'session' AND localId NOT IN (SELECT id FROM chat_session)) OR " +
            "(kind = 'turn' AND localId NOT IN (SELECT id FROM chat_message)) OR " +
            "(kind = 'volume' AND localId NOT IN (SELECT id FROM volume WHERE bookId = :bookId)) OR " +
            "(kind = 'chapter' AND localId NOT IN (SELECT id FROM chapter WHERE bookId = :bookId)) OR " +
            "(kind = 'outline' AND localId NOT IN (SELECT id FROM outline_item WHERE bookId = :bookId)))"
    )
    suspend fun pruneDeletedItems(bookId: Long)

    @Query("SELECT * FROM lan_baseline WHERE bookId = :bookId AND desktopId = :desktopId")
    suspend fun baseline(bookId: Long, desktopId: String): List<LanBaseline>

    @Query("DELETE FROM lan_baseline WHERE bookId = :bookId AND desktopId = :desktopId")
    suspend fun clearBaseline(bookId: Long, desktopId: String)

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun insertBaseline(rows: List<LanBaseline>)
}

/** 只新增同步元数据。旧书第一次被选中时再分配 UUID。 */
internal object LanMigration45To46 : Migration(45, 46) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS lan_identity (" +
                "syncId TEXT NOT NULL PRIMARY KEY, bookId INTEGER NOT NULL, kind TEXT NOT NULL, localId INTEGER NOT NULL, " +
                "FOREIGN KEY(bookId) REFERENCES book(id) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_lan_identity_bookId_kind_localId " +
                "ON lan_identity (bookId, kind, localId)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS lan_baseline (" +
                "bookId INTEGER NOT NULL, desktopId TEXT NOT NULL, syncId TEXT NOT NULL, fingerprint TEXT NOT NULL, " +
                "PRIMARY KEY(bookId, desktopId, syncId), " +
                "FOREIGN KEY(bookId) REFERENCES book(id) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
    }
}
