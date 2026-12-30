package com.lianwenqi.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Execute in the dedicated test application; restore both values and originally absent keys. */
@RunWith(AndroidJUnit4::class)
class GenerationTailPrefsTest {
    private lateinit var context: Context
    private lateinit var prefs: Prefs
    private lateinit var store: DataStore<Preferences>
    private var previousEnabled: Boolean? = null
    private var previousParagraphs: Int? = null
    private val enabledKey = booleanPreferencesKey("gen_content_tail_enabled")
    private val paragraphsKey = intPreferencesKey("gen_content_tail_paragraphs")

    @Before
    fun setUp() = runBlocking {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        prefs = Prefs(context)
        // Reuse the production delegate, never open a competing DataStore for the same file.
        // Access is fixture-only: it allows testing missing keys and restoring their absence
        // without adding a reset/delete API to production Prefs.
        val getter = Class.forName("com.lianwenqi.app.data.PrefsKt")
            .getDeclaredMethod("getDataStore", Context::class.java).apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val productionStore = getter.invoke(null, context) as DataStore<Preferences>
        store = productionStore
        val original = store.data.first()
        previousEnabled = original[enabledKey]
        previousParagraphs = original[paragraphsKey]
    }

    @After
    fun tearDown() = runBlocking {
        if (::store.isInitialized) store.edit {
            val enabled = previousEnabled
            val paragraphs = previousParagraphs
            if (enabled == null) it.remove(enabledKey) else it[enabledKey] = enabled
            if (paragraphs == null) it.remove(paragraphsKey) else it[paragraphsKey] = paragraphs
        }
    }

    @Test
    fun missingKeysDefaultToOffAndTwoAndPersistIndependentChanges() = runBlocking {
        store.edit { it.remove(enabledKey); it.remove(paragraphsKey) }
        assertFalse(prefs.genContentTailEnabled.first())
        assertEquals(2, prefs.genContentTailParagraphs.first())
        prefs.setGenContentTailEnabled(true)
        assertEquals(2, Prefs(context).genContentTailParagraphs.first())
        prefs.setGenContentTailParagraphs(6)
        assertTrue(Prefs(context).genContentTailEnabled.first())
        assertEquals(6, Prefs(context).genContentTailParagraphs.first())
        prefs.setGenContentTailEnabled(false)
        assertFalse(Prefs(context).genContentTailEnabled.first())
        assertEquals(6, Prefs(context).genContentTailParagraphs.first())
    }

    @Test
    fun concurrentArrowStepsAreAtomicAndDoNotLoseTheEnabledFlag() = runBlocking {
        prefs.setGenContentTailParagraphs(2)
        prefs.setGenContentTailEnabled(false)
        coroutineScope {
            repeat(12) { launch(Dispatchers.Default) { prefs.adjustGenContentTailParagraphs(1) } }
            launch(Dispatchers.Default) { prefs.setGenContentTailEnabled(true) }
        }
        assertEquals("All twelve rapid right-arrow actions must be saved", 14,
            Prefs(context).genContentTailParagraphs.first())
        assertTrue(prefs.genContentTailEnabled.first())
        coroutineScope {
            repeat(9) { launch(Dispatchers.Default) { prefs.adjustGenContentTailParagraphs(-1) } }
        }
        assertEquals(5, Prefs(context).genContentTailParagraphs.first())
        prefs.adjustGenContentTailParagraphs(Int.MIN_VALUE)
        assertEquals(1, prefs.genContentTailParagraphs.first())
        prefs.adjustGenContentTailParagraphs(Int.MAX_VALUE)
        assertEquals(20, prefs.genContentTailParagraphs.first())
        assertTrue(prefs.genContentTailEnabled.first())
    }

    @Test
    fun backupRoundTripKeepsTailSettingsAndClampsOutOfRangeImportedCounts() = runBlocking {
        prefs.setGenContentTailEnabled(true)
        prefs.setGenContentTailParagraphs(8)
        val exported = prefs.exportSettings().filter { it.key in setOf(enabledKey.name, paragraphsKey.name) }
        assertEquals(setOf(BackupPreference(enabledKey.name, "bool", "true"),
            BackupPreference(paragraphsKey.name, "int", "8")), exported.toSet())
        prefs.setGenContentTailEnabled(false)
        prefs.setGenContentTailParagraphs(2)
        prefs.importSettings(exported)
        assertTrue(prefs.genContentTailEnabled.first())
        assertEquals(8, prefs.genContentTailParagraphs.first())

        prefs.importSettings(listOf(BackupPreference(paragraphsKey.name, "int", Int.MIN_VALUE.toString())))
        assertEquals(1, Prefs(context).genContentTailParagraphs.first())
        prefs.adjustGenContentTailParagraphs(1)
        assertEquals("An arrow after a legacy import must step from the displayed clamped value", 2,
            prefs.genContentTailParagraphs.first())
        prefs.importSettings(listOf(BackupPreference(paragraphsKey.name, "int", Int.MAX_VALUE.toString())))
        assertEquals(20, Prefs(context).genContentTailParagraphs.first())
        prefs.adjustGenContentTailParagraphs(-1)
        assertEquals(19, prefs.genContentTailParagraphs.first())
        assertTrue(prefs.genContentTailEnabled.first())
    }
}
