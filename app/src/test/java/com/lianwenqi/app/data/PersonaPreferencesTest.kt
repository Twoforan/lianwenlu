package com.lianwenqi.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.lianwenqi.app.ai.PersonaPurpose
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PersonaPreferencesTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test fun newInstallationAndExistingUserKeepTheOldCreativePathsAndReviewOnlyOnce() {
        for (existing in listOf(false, true)) {
            val values = mutablePreferencesOf()
            PersonaPreferenceStorage.initialize(values, existing)
            val settings = PersonaPreferenceStorage.read(values)
            assertTrue(settings.initialized)
            assertTrue(settings.enabled)
            assertTrue(settings.summary)
            assertTrue(settings.body)
            assertTrue(settings.chat)
            assertFalse(settings.agentChat)
            assertEquals(existing, settings.reviewRequired)
            assertEquals(2250, settings.compileTargetChars)

            values[PersonaPreferenceStorage.enabled] = false
            values[PersonaPreferenceStorage.summary] = false
            values[PersonaPreferenceStorage.agentChat] = true
            values[PersonaPreferenceStorage.reviewRequired] = false
            PersonaPreferenceStorage.initialize(values, true)
            assertEquals(settings.copy(enabled = false, summary = false, agentChat = true, reviewRequired = false),
                PersonaPreferenceStorage.read(values))
        }
    }

    @Test fun masterSwitchRetainsAllScopesAndNoSelectionHasNoFallback() {
        val selected = PersonaPreferences(summary = false, body = true, agentChat = true, chat = false)
        assertEquals(selected.copy(enabled = false).copy(enabled = true), selected)
        assertTrue(PersonaPurpose.entries.none { selected.copy(enabled = false).allows(it) })
        val empty = PersonaPreferences(summary = false, body = false, agentChat = false, chat = false)
        assertTrue(PersonaPurpose.entries.none { empty.allows(it) })
        assertNull(PersonaPreferenceStorage.scopeKey(PersonaPurpose.INTERNAL))
        assertEquals(PersonaPurpose.INTERNAL, PersonaPurpose.fromStorage("unknown-future-task"))
        assertEquals(PersonaPurpose.INTERNAL, PersonaPurpose.fromStorage(null))
    }

    @Test fun nullCompileTargetAndChoicesSurviveAnActualDataStoreRestart() = runBlocking {
        val file = File(temporaryFolder.root, "persona.preferences_pb")
        val firstJob = SupervisorJob()
        val first = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + firstJob)) { file }
        first.edit { values ->
            PersonaPreferenceStorage.initialize(values, existingUser = true)
            values[PersonaPreferenceStorage.enabled] = false
            values[PersonaPreferenceStorage.summary] = false
            values[PersonaPreferenceStorage.body] = true
            values[PersonaPreferenceStorage.agentChat] = true
            values[PersonaPreferenceStorage.chat] = false
            values[PersonaPreferenceStorage.sceneModelId] = 42L
            values[PersonaPreferenceStorage.workModelId] = 65L
            values[PersonaPreferenceStorage.compileTargetChars] = 0
            values[PersonaPreferenceStorage.reviewRequired] = false
        }
        val saved = PersonaPreferenceStorage.read(first.data.first())
        firstJob.cancel()
        firstJob.join()

        val secondJob = SupervisorJob()
        try {
            val second = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + secondJob)) { file }
            val restored = PersonaPreferenceStorage.read(second.data.first())
            assertEquals(saved, restored)
            assertEquals(42L, restored.sceneModelId)
            assertEquals(65L, restored.workModelId)
            assertNull(restored.compileTargetChars)
            assertFalse(restored.enabled)
            assertTrue(restored.body)
            assertTrue(restored.agentChat)
            assertFalse(restored.summary)
            assertFalse(restored.chat)
            assertFalse(restored.reviewRequired)
        } finally {
            secondJob.cancel()
            secondJob.join()
        }
    }
}
