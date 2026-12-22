package com.lianwenqi.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class CurlSettingsTest {
    @Test fun timingAndLegacyPreferences() {
        assertEquals(listOf(240, 300, 360, 540), PageTurnSpeed.entries.map { it.millis })
        assertEquals(PageTurnSpeed.MODERATE, ReaderSettings().pageTurnSpeed)
        assertEquals(PageTurnSpeed.MODERATE, PageTurnSpeed.restore(null))
        assertEquals(PageTurnSpeed.MODERATE, PageTurnSpeed.restore("NORMAL"))
        assertEquals(PageTurnSpeed.FASTEST, PageTurnSpeed.restore("VERY_FAST"))
        assertEquals(PageTurnSpeed.ELEGANT, PageTurnSpeed.restore("SLOW"))
        assertEquals(PageTurnSpeed.ELEGANT, PageTurnSpeed.restore("VERY_SLOW"))
        PageTurnSpeed.entries.forEach { assertEquals(it, PageTurnSpeed.restore(it.name)) }
    }

    @Test fun styleRoundTripAndFallback() {
        assertEquals(CurlStyle.CLASSIC, CurlStyle.restore(null))
        assertEquals(CurlStyle.CLASSIC, CurlStyle.restore("unknown"))
        CurlStyle.entries.forEach { assertEquals(it, CurlStyle.restore(it.name)) }
    }
}
