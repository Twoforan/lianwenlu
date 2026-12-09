package com.lianwenqi.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderSystemBarsSynchronizerTest {
    @Test
    fun resumeAndRegainedWindowFocusReapplyLatestSavedImmersiveChoice() {
        val applied = mutableListOf<Boolean>()
        val synchronizer = ReaderSystemBarsSynchronizer(applied::add)

        // Lifecycle notifications before preferences are loaded must not invent a default.
        synchronizer.onResume()
        synchronizer.onWindowFocusChanged(true)
        assertEquals(emptyList<Boolean>(), applied)

        synchronizer.setDesired(true)
        synchronizer.onResume()
        synchronizer.onWindowFocusChanged(false)
        synchronizer.onWindowFocusChanged(true)
        synchronizer.setDesired(false)
        synchronizer.onResume()
        synchronizer.onWindowFocusChanged(true)

        assertEquals(listOf(true, true, true, false, false, false), applied)
    }

    @Test
    fun repeatedRecompositionDoesNotRepeatedlyApplyUnchangedPreference() {
        val applied = mutableListOf<Boolean>()
        val synchronizer = ReaderSystemBarsSynchronizer(applied::add)

        synchronizer.setDesired(false)
        synchronizer.setDesired(false)
        synchronizer.setDesired(true)
        synchronizer.setDesired(true)

        assertEquals(listOf(false, true), applied)
    }
}
