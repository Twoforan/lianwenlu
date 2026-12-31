package com.lianwenqi.app.agent.revision

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.lianwenqi.app.agent.data.entity.AgentTask
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Chapter
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream

/** Keep large values out of Room cursor rows. Task cleanup must never remove a book's undo record. */
@Entity(tableName = "agent_revision_part", primaryKeys = ["taskId", "slot", "part"],
    foreignKeys = [ForeignKey(entity = AgentTask::class, parentColumns = ["id"], childColumns = ["taskId"], onDelete = ForeignKey.CASCADE)])
data class RevisionPart(val taskId: Long, val slot: String, val part: Int, val payload: ByteArray)

@Entity(tableName = "outline_revision_journal", primaryKeys = ["bookId", "commitKey", "part"],
    foreignKeys = [ForeignKey(entity = Book::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)])
data class RevisionJournal(val bookId: Long, val commitKey: String, val part: Int, val payload: ByteArray)

@Dao
interface RevisionDao {
    @Query("SELECT c.* FROM chapter c LEFT JOIN volume v ON v.id = c.volumeId " +
        "WHERE c.bookId = :bookId AND c.id IN (:ids) AND (c.volumeId IS NULL OR v.bookId = c.bookId)")
    suspend fun revisionChapters(bookId: Long, ids: List<Long>): List<Chapter>

    @Insert suspend fun insert(row: RevisionPart)
    @Insert suspend fun insertJournal(row: RevisionJournal)
    @Query("DELETE FROM agent_revision_part WHERE taskId = :id AND slot = :slot")
    suspend fun clear(id: Long, slot: String)
    @Query("SELECT * FROM agent_revision_part WHERE taskId = :id AND slot = :slot ORDER BY part")
    suspend fun parts(id: Long, slot: String): List<RevisionPart>
    @Query("SELECT payload FROM agent_revision_part WHERE taskId = :id AND slot = 'progress' AND part = 0")
    fun progress(id: Long): Flow<ByteArray?>
    @Query("SELECT * FROM outline_revision_journal WHERE bookId = :book AND commitKey = :key ORDER BY part")
    suspend fun journal(book: Long, key: String): List<RevisionJournal>
    @Query("SELECT commitKey FROM outline_revision_journal WHERE bookId = :book AND part = 0 ORDER BY rowid DESC")
    suspend fun keys(book: Long): List<String>
}

internal object RevisionMigration : Migration(48, 49) {
    override fun migrate(db: SupportSQLiteDatabase) {
        fun column(table: String, name: String, type: String) {
            val exists = db.query("PRAGMA table_info($table)").use { rows ->
                val index = rows.getColumnIndexOrThrow("name")
                generateSequence { if (rows.moveToNext()) rows.getString(index) else null }.any { it == name }
            }
            if (!exists) db.execSQL("ALTER TABLE $table ADD COLUMN $name $type")
        }
        column("agent_session", "revisionMode", "INTEGER NOT NULL DEFAULT 0")
        column("agent_task", "taskKind", "TEXT NOT NULL DEFAULT 'GENERAL'")
        column("outline_item", "archivedTo", "INTEGER")
        db.execSQL("""CREATE TABLE IF NOT EXISTS agent_revision_part (
            taskId INTEGER NOT NULL, slot TEXT NOT NULL, part INTEGER NOT NULL, payload BLOB NOT NULL,
            PRIMARY KEY(taskId, slot, part), FOREIGN KEY(taskId) REFERENCES agent_task(id) ON DELETE CASCADE)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS outline_revision_journal (
            bookId INTEGER NOT NULL, commitKey TEXT NOT NULL, part INTEGER NOT NULL, payload BLOB NOT NULL,
            PRIMARY KEY(bookId, commitKey, part), FOREIGN KEY(bookId) REFERENCES book(id) ON DELETE CASCADE)""")
    }
}

// OutlineItem.updatedAt 的默认值是当前时间。同一毫秒序列化时省略它会破坏重开与撤销校验。
internal val revisionStorageJson = Json { encodeDefaults = true }
internal const val PART_SIZE = 128 * 1024
internal suspend inline fun <reified T> RevisionDao.save(id: Long, slot: String, value: T) {
    val bytes = revisionStorageJson.encodeToString(value).encodeToByteArray()
    clear(id, slot)
    for (i in bytes.indices step PART_SIZE) {
        insert(RevisionPart(id, slot, i / PART_SIZE, bytes.copyOfRange(i, minOf(bytes.size, i + PART_SIZE))))
    }
}

internal fun joinParts(parts: List<ByteArray>): String = ByteArrayOutputStream().apply {
    parts.forEach { write(it) }
}.toByteArray().decodeToString(throwOnInvalidSequence = true)

internal suspend inline fun <reified T> RevisionDao.read(id: Long, slot: String): T? {
    val stored = parts(id, slot)
    if (stored.isEmpty()) return null
    check(stored.indices.all { it == stored[it].part }) { "计划数据不完整" }
    return Json.decodeFromString<T>(joinParts(stored.map { it.payload }))
}
