package com.lianwenqi.app.creativepersona.data

import android.database.sqlite.SQLiteDatabase

internal fun personaTestAnalysis(profileId: Long, summary: String) = CreativePersonaAnalysis(
    profileId = profileId, profileSummary = summary, dimensionsJson = "{}",
    motifsJson = "[]", contradictionsJson = "[]", emotionalTone = "", rawResultJson = "{}",
    modelName = "test-model", resultVersion = 2
)

/** Pre-41 fixtures must not retain the current Room-created persona schema. */
internal fun removePersonaTablesForPre41Fixture(db: SQLiteDatabase) {
    val tables = listOf(
        "creative_persona_history", "creative_persona_evidence", "creative_persona_scene", "creative_persona_chapter",
        "creative_persona_analysis", "creative_persona_trait", "creative_persona_rule", "creative_persona_character",
        "creative_persona_checkpoint", "creative_persona_profile"
    )
    // These tests seed only the unrelated legacy module; never discard seeded persona data.
    tables.forEach { table ->
        db.rawQuery("SELECT COUNT(*) FROM `$table`", null).use { cursor ->
            check(cursor.moveToFirst() && cursor.getLong(0) == 0L) { "Legacy fixture unexpectedly contains persona data" }
        }
    }
    tables.forEach { db.execSQL("DROP TABLE `$it`") }
}
