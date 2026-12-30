package com.lianwenqi.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateDownloadStateTest {
    @Test fun defaultStateIsIdleWithoutProgress() {
        assertEquals(UpdateDownloadState(null, UpdateDownloadPhase.IDLE, 0L, 0L, null), UpdateDownloadState())
        assertFalse(UpdateDownloadState().isActive)
    }

    @Test fun onlyQueuedAndDownloadingAreActive() {
        UpdateDownloadPhase.entries.forEach { phase ->
            val state = UpdateDownloadState(phase = phase)
            if (phase == UpdateDownloadPhase.QUEUED || phase == UpdateDownloadPhase.DOWNLOADING) {
                assertTrue(state.isActive)
            } else assertFalse(state.isActive)
        }
    }
}
