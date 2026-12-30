package com.lianwenqi.app.ui.screens

import com.lianwenqi.app.ui.screens.ReaderSystemBarsMode.HIDDEN
import com.lianwenqi.app.ui.screens.ReaderSystemBarsMode.STATUS_ONLY
import com.lianwenqi.app.ui.screens.ReaderSystemBarsMode.VISIBLE
import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderSystemBarsSynchronizerTest {
    @Test
    fun resumeAndRegainedWindowFocusReapplyLatestMenuAndImmersionState() {
        val applied = mutableListOf<ReaderSystemBarsMode>()
        val synchronizer = ReaderSystemBarsSynchronizer(applied::add)

        // Lifecycle notifications before preferences are loaded must not invent a default.
        synchronizer.onResume()
        synchronizer.onWindowFocusChanged(true)
        assertEquals(emptyList<ReaderSystemBarsMode>(), applied)

        synchronizer.setDesired(immersive = true, menuVisible = true)
        synchronizer.onResume()
        synchronizer.onWindowFocusChanged(false)
        synchronizer.onWindowFocusChanged(true)
        synchronizer.setDesired(immersive = true, menuVisible = false)
        synchronizer.onResume()
        synchronizer.onWindowFocusChanged(true)
        synchronizer.setDesired(immersive = false, menuVisible = false)
        synchronizer.onResume()
        synchronizer.onWindowFocusChanged(true)

        assertEquals(listOf(STATUS_ONLY, STATUS_ONLY, STATUS_ONLY, HIDDEN, HIDDEN, HIDDEN, VISIBLE, VISIBLE, VISIBLE), applied)
    }

    @Test
    fun menuTogglesOnlyTheStatusBarInImmersiveModeAndSkipsUnchangedStates() {
        val applied = mutableListOf<ReaderSystemBarsMode>()
        val synchronizer = ReaderSystemBarsSynchronizer(applied::add)

        synchronizer.setDesired(immersive = false, menuVisible = false)
        synchronizer.setDesired(immersive = false, menuVisible = true)
        synchronizer.setDesired(immersive = true, menuVisible = true)
        synchronizer.setDesired(immersive = true, menuVisible = true)
        synchronizer.setDesired(immersive = true, menuVisible = false)
        synchronizer.setDesired(immersive = true, menuVisible = false)
        synchronizer.setDesired(immersive = true, menuVisible = true)
        synchronizer.setDesired(immersive = false, menuVisible = true)
        synchronizer.setDesired(immersive = false, menuVisible = false)

        assertEquals(listOf(VISIBLE, STATUS_ONLY, HIDDEN, STATUS_ONLY, VISIBLE), applied)
    }
}
