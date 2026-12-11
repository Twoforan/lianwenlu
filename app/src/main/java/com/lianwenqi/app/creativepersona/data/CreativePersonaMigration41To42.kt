package com.lianwenqi.app.creativepersona.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Archive the exact V1 state before installing the incompatible V2 report schema. */
object CreativePersonaMigration41To42 : Migration(41, 42) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS creative_persona_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, profileId INTEGER NOT NULL,
                version INTEGER NOT NULL, payloadJson TEXT NOT NULL, createdAt INTEGER NOT NULL,
                FOREIGN KEY(profileId) REFERENCES creative_persona_profile(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        index(db, "creative_persona_history", "profileId")
        index(db, "creative_persona_history", "profileId", "createdAt")
        val profiles = db.query("SELECT id FROM creative_persona_profile ORDER BY id").use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getLong(0)) }
        }
        profiles.forEach { CreativePersonaHistoryStorage.archive(db, it, version = 1) }

        // Dropping evidence first avoids cascading through still-live source/chapter/scene rows.
        db.execSQL("DROP TABLE creative_persona_evidence")
        db.execSQL("DROP TABLE creative_persona_trait")
        db.execSQL("DROP TABLE creative_persona_rule")
        db.execSQL("DROP TABLE creative_persona_analysis")
        createCurrentReportTables(db)
        db.execSQL("DELETE FROM creative_persona_character")
        db.execSQL("DELETE FROM creative_persona_checkpoint")
        db.execSQL("UPDATE creative_persona_chapter SET summary = NULL, status = 'PENDING'")
        db.execSQL("""
            UPDATE creative_persona_scene SET summary = '', charactersJson = '[]', eventsJson = '[]',
                conflictsJson = '[]', emotionsJson = '[]', relationshipsJson = '[]',
                isTurningPoint = 0, status = 'PENDING', analysisJson = '', errorMessage = ''
        """.trimIndent())
        // Keep promptVersion unchanged. Explicit user start/resume is the only path to V2 requests.
        db.execSQL("""
            UPDATE creative_persona_profile SET generation = generation + 1, status = 'PAUSED',
                analysisStage = '分析协议已升级，待手动重新分析', progress = 0,
                errorMessage = '旧报告与人工修订已保存到历史；重新分析需手动开始，可能产生模型调用费用',
                updatedAt = ?
        """.trimIndent(), arrayOf(System.currentTimeMillis()))
    }

    private fun createCurrentReportTables(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE creative_persona_analysis (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, profileId INTEGER NOT NULL,
                profileSummary TEXT NOT NULL, dimensionsJson TEXT NOT NULL, motifsJson TEXT NOT NULL,
                contradictionsJson TEXT NOT NULL, emotionalTone TEXT NOT NULL, limitationsJson TEXT NOT NULL,
                uncertaintiesJson TEXT NOT NULL, confidence REAL NOT NULL, rawResultJson TEXT NOT NULL,
                modelName TEXT NOT NULL, resultVersion INTEGER NOT NULL, createdAt INTEGER NOT NULL,
                FOREIGN KEY(profileId) REFERENCES creative_persona_profile(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("CREATE UNIQUE INDEX index_creative_persona_analysis_profileId ON creative_persona_analysis (profileId)")
        db.execSQL("""
            CREATE TABLE creative_persona_trait (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, profileId INTEGER NOT NULL,
                dimensionId TEXT NOT NULL, name TEXT NOT NULL, hypothesis TEXT NOT NULL,
                basisJson TEXT NOT NULL, alternativeExplanationsJson TEXT NOT NULL, testablePredictionsJson TEXT NOT NULL,
                scope TEXT NOT NULL, applicability TEXT NOT NULL, limitations TEXT NOT NULL,
                confidence REAL NOT NULL, evidenceCount INTEGER NOT NULL, status TEXT NOT NULL, originalJson TEXT NOT NULL,
                FOREIGN KEY(profileId) REFERENCES creative_persona_profile(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        index(db, "creative_persona_trait", "profileId")
        index(db, "creative_persona_trait", "profileId", "dimensionId")
        db.execSQL("""
            CREATE TABLE creative_persona_rule (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, profileId INTEGER NOT NULL,
                dimensionId TEXT NOT NULL, name TEXT NOT NULL, triggerCondition TEXT NOT NULL,
                decisionLogic TEXT NOT NULL, narrativeConsequence TEXT NOT NULL, applicability TEXT NOT NULL,
                limitations TEXT NOT NULL, confidence REAL NOT NULL, status TEXT NOT NULL, originalJson TEXT NOT NULL,
                FOREIGN KEY(profileId) REFERENCES creative_persona_profile(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        index(db, "creative_persona_rule", "profileId")
        index(db, "creative_persona_rule", "profileId", "dimensionId")
        db.execSQL("""
            CREATE TABLE creative_persona_evidence (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, profileId INTEGER NOT NULL,
                sceneId INTEGER, traitId INTEGER, ruleId INTEGER, dimensionId TEXT, motifIndex INTEGER,
                evidenceType TEXT NOT NULL, originalText TEXT NOT NULL, explanation TEXT NOT NULL,
                startOffset INTEGER NOT NULL, endOffset INTEGER NOT NULL, createdAt INTEGER NOT NULL,
                FOREIGN KEY(profileId) REFERENCES creative_persona_profile(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(sceneId) REFERENCES creative_persona_scene(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(traitId) REFERENCES creative_persona_trait(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(ruleId) REFERENCES creative_persona_rule(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        index(db, "creative_persona_evidence", "profileId")
        index(db, "creative_persona_evidence", "sceneId")
        index(db, "creative_persona_evidence", "traitId")
        index(db, "creative_persona_evidence", "ruleId")
    }

    private fun index(db: SupportSQLiteDatabase, table: String, vararg columns: String) {
        db.execSQL("CREATE INDEX IF NOT EXISTS index_${table}_${columns.joinToString("_")} ON $table (${columns.joinToString(", ")})")
    }
}
