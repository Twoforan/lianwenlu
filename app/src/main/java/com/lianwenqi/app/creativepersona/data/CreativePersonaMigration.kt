package com.lianwenqi.app.creativepersona.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Adds only isolated persona tables; all existing books, models and conversations are untouched. */
object CreativePersonaMigration40To41 : Migration(40, 41) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS creative_persona_profile (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                name TEXT NOT NULL, description TEXT NOT NULL, workTitle TEXT NOT NULL,
                workType TEXT NOT NULL, sourceFileName TEXT, sourceContentRef TEXT,
                wordCount INTEGER NOT NULL, chapterCount INTEGER NOT NULL, status TEXT NOT NULL,
                analysisStage TEXT NOT NULL, progress INTEGER NOT NULL, analysisModelId INTEGER,
                sceneAnalysisModelId INTEGER, generation INTEGER NOT NULL, errorMessage TEXT NOT NULL,
                promptVersion INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS creative_persona_chapter (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, profileId INTEGER NOT NULL,
                chapterIndex INTEGER NOT NULL, title TEXT NOT NULL, startOffset INTEGER NOT NULL,
                endOffset INTEGER NOT NULL, wordCount INTEGER NOT NULL, summary TEXT, status TEXT NOT NULL,
                FOREIGN KEY(profileId) REFERENCES creative_persona_profile(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        index(db, "creative_persona_chapter", "profileId")
        index(db, "creative_persona_chapter", "profileId", "chapterIndex")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS creative_persona_scene (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, profileId INTEGER NOT NULL,
                chapterId INTEGER NOT NULL, sceneIndex INTEGER NOT NULL, startOffset INTEGER NOT NULL,
                endOffset INTEGER NOT NULL, wordCount INTEGER NOT NULL, summary TEXT NOT NULL,
                charactersJson TEXT NOT NULL, eventsJson TEXT NOT NULL, conflictsJson TEXT NOT NULL,
                emotionsJson TEXT NOT NULL, relationshipsJson TEXT NOT NULL, isTurningPoint INTEGER NOT NULL,
                status TEXT NOT NULL, analysisJson TEXT NOT NULL, errorMessage TEXT NOT NULL,
                FOREIGN KEY(profileId) REFERENCES creative_persona_profile(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(chapterId) REFERENCES creative_persona_chapter(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        index(db, "creative_persona_scene", "profileId")
        index(db, "creative_persona_scene", "chapterId")
        index(db, "creative_persona_scene", "profileId", "sceneIndex")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS creative_persona_analysis (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, profileId INTEGER NOT NULL,
                profileSummary TEXT NOT NULL, valueSystemJson TEXT NOT NULL, characterPreferencesJson TEXT NOT NULL,
                emotionPatternsJson TEXT NOT NULL, conflictPatternsJson TEXT NOT NULL, plotPreferencesJson TEXT NOT NULL,
                characterArcsJson TEXT NOT NULL, narrativeJudgmentsJson TEXT NOT NULL, limitationsJson TEXT NOT NULL,
                confidence REAL NOT NULL, rawResultJson TEXT NOT NULL, modelName TEXT NOT NULL, createdAt INTEGER NOT NULL,
                FOREIGN KEY(profileId) REFERENCES creative_persona_profile(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_creative_persona_analysis_profileId ON creative_persona_analysis (profileId)")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS creative_persona_trait (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, profileId INTEGER NOT NULL,
                category TEXT NOT NULL, name TEXT NOT NULL, description TEXT NOT NULL, tendency TEXT NOT NULL,
                scope TEXT NOT NULL, applicability TEXT NOT NULL, limitations TEXT NOT NULL, confidence REAL NOT NULL,
                evidenceCount INTEGER NOT NULL, status TEXT NOT NULL, originalJson TEXT NOT NULL,
                FOREIGN KEY(profileId) REFERENCES creative_persona_profile(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        index(db, "creative_persona_trait", "profileId")
        index(db, "creative_persona_trait", "profileId", "category")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS creative_persona_rule (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, profileId INTEGER NOT NULL,
                category TEXT NOT NULL, name TEXT NOT NULL, triggerCondition TEXT NOT NULL, decisionLogic TEXT NOT NULL,
                characterImpact TEXT NOT NULL, plotImpact TEXT NOT NULL, emotionalImpact TEXT NOT NULL,
                consequencePattern TEXT NOT NULL, applicability TEXT NOT NULL, limitations TEXT NOT NULL,
                confidence REAL NOT NULL, status TEXT NOT NULL, originalJson TEXT NOT NULL,
                FOREIGN KEY(profileId) REFERENCES creative_persona_profile(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        index(db, "creative_persona_rule", "profileId")
        index(db, "creative_persona_rule", "profileId", "category")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS creative_persona_evidence (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, profileId INTEGER NOT NULL,
                sceneId INTEGER, traitId INTEGER, ruleId INTEGER, evidenceType TEXT NOT NULL,
                originalText TEXT NOT NULL, explanation TEXT NOT NULL, startOffset INTEGER NOT NULL,
                endOffset INTEGER NOT NULL, createdAt INTEGER NOT NULL,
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
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS creative_persona_character (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, profileId INTEGER NOT NULL, name TEXT NOT NULL,
                aliasesJson TEXT NOT NULL, role TEXT NOT NULL, goalsJson TEXT NOT NULL, desiresJson TEXT NOT NULL,
                fearsJson TEXT NOT NULL, beliefsJson TEXT NOT NULL, flawsJson TEXT NOT NULL, motivationsJson TEXT NOT NULL,
                characterArc TEXT NOT NULL, finalFate TEXT NOT NULL, confidence REAL NOT NULL,
                FOREIGN KEY(profileId) REFERENCES creative_persona_profile(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        index(db, "creative_persona_character", "profileId")
        index(db, "creative_persona_character", "profileId", "name")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS creative_persona_checkpoint (
                profileId INTEGER NOT NULL, `key` TEXT NOT NULL, contentJson TEXT NOT NULL,
                PRIMARY KEY(profileId, `key`),
                FOREIGN KEY(profileId) REFERENCES creative_persona_profile(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        index(db, "creative_persona_checkpoint", "profileId")
    }

    private fun index(db: SupportSQLiteDatabase, table: String, vararg columns: String) {
        db.execSQL("CREATE INDEX IF NOT EXISTS index_${table}_${columns.joinToString("_")} ON $table (${columns.joinToString(", ")})")
    }
}
