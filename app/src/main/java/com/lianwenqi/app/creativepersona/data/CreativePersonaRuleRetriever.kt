package com.lianwenqi.app.creativepersona.data

import com.lianwenqi.app.creativepersona.service.CreativePersonaWritingPersona
import com.lianwenqi.app.data.AppDatabase

/** Only an explicitly stored writing persona is supplied to novel generation. */
class CreativePersonaRuleRetriever(private val dao: CreativePersonaDao) {
    constructor(db: AppDatabase) : this(db.creativePersonaDao())

    suspend fun getWritingPersona(profileId: Long): String? {
        val analysis = dao.getAnalysis(profileId) ?: return null
        val value = CreativePersonaWritingPersona.read(analysis.rawResultJson) ?: return null
        return CreativePersonaWritingPersona.text(value)
    }
}
