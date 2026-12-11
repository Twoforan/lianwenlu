package com.lianwenqi.app.creativepersona.data

import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.ByteArrayOutputStream
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Raw, versioned snapshots deliberately do not depend on the current entity serializers. */
internal object CreativePersonaHistoryStorage {
    private const val CHUNK_CHARACTERS = 32_768
    private val TABLES = listOf(
        "creative_persona_profile", "creative_persona_chapter", "creative_persona_scene",
        "creative_persona_analysis", "creative_persona_trait", "creative_persona_rule",
        "creative_persona_evidence", "creative_persona_character", "creative_persona_checkpoint"
    )

    /** The caller owns the database transaction, including any subsequent reset/replacement. */
    fun archive(db: SupportSQLiteDatabase, profileId: Long, version: Int): Long {
        val payload = JsonObject(TABLES.associateWith { table -> rows(db, table, profileId) }).toString()
        db.execSQL(
            "INSERT INTO creative_persona_history (profileId, version, payloadJson, createdAt) VALUES (?, ?, ?, ?)",
            arrayOf(profileId, version, payload, System.currentTimeMillis())
        )
        return db.query("SELECT last_insert_rowid()").use { cursor -> cursor.moveToFirst(); cursor.getLong(0) }
    }

    /** Never SELECT a complete legacy row: analysis/checkpoint strings may exceed CursorWindow. */
    private fun rows(db: SupportSQLiteDatabase, table: String, profileId: Long): JsonArray {
        val columns = db.query("PRAGMA table_info(`$table`)").use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("name"))) }
        }
        val owner = if (table == "creative_persona_profile") "id" else "profileId"
        val rowIds = db.query("SELECT rowid FROM `$table` WHERE `$owner` = ? ORDER BY rowid", arrayOf(profileId)).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getLong(0)) }
        }
        return JsonArray(rowIds.map { rowId ->
            JsonObject(columns.associateWith { column -> cell(db, table, rowId, column) })
        })
    }

    private fun cell(db: SupportSQLiteDatabase, table: String, rowId: Long, column: String): JsonElement {
        val type = db.query("SELECT typeof(`$column`) FROM `$table` WHERE rowid = ?", arrayOf(rowId)).use { cursor ->
            check(cursor.moveToFirst()) { "Snapshot row disappeared" }
            cursor.getString(0)
        }
        return when (type) {
            "null" -> JsonNull
            "integer" -> db.query("SELECT `$column` FROM `$table` WHERE rowid = ?", arrayOf(rowId)).use { cursor ->
                check(cursor.moveToFirst()); JsonPrimitive(cursor.getLong(0))
            }
            "real" -> db.query("SELECT `$column` FROM `$table` WHERE rowid = ?", arrayOf(rowId)).use { cursor ->
                check(cursor.moveToFirst()); JsonPrimitive(cursor.getDouble(0))
            }
            "text" -> JsonPrimitive(readText(db, table, column, "rowid", rowId))
            else -> error("Unsupported persona snapshot column type: $type")
        }
    }

    /** Byte chunks preserve embedded NULs and supplementary Unicode without CursorWindow overflow. */
    fun readText(db: SupportSQLiteDatabase, table: String, column: String, key: String, id: Long): String {
        val output = ByteArrayOutputStream()
        var offset = 1L
        while (true) {
            val part = db.query(
                "SELECT substr(CAST(`$column` AS BLOB), ?, ?) FROM `$table` WHERE `$key` = ?",
                arrayOf(offset, CHUNK_CHARACTERS, id)
            ).use { cursor ->
                check(cursor.moveToFirst()) { "Snapshot text disappeared" }
                if (cursor.isNull(0)) byteArrayOf() else cursor.getBlob(0)
            }
            output.write(part)
            if (part.size < CHUNK_CHARACTERS) break
            offset += part.size
        }
        return output.toString(Charsets.UTF_8.name())
    }
}
