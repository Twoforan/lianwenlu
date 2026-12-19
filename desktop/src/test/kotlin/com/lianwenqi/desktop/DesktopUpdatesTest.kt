package com.lianwenqi.desktop

import org.junit.Assert.*
import org.junit.Test

class DesktopUpdatesTest {
    @Test fun ignoresAndroidTagAndChecksums() {
        val body = """{"tag_name":"v5.1.0","assets":[{"name":"app.apk"},
            {"name":"Lianwenlu-9.9.9-Windows.zip.sha256"},{"name":"Lianwenlu-1.9.0-Windows.zip"},
            {"name":"Lianwenlu-1.10.0-Windows.exe"}]}"""
        assertEquals("1.10.0", DesktopUpdates.latest(body))
        assertTrue(DesktopUpdates.newer("1.10.0", "1.9.9"))
        assertFalse(DesktopUpdates.newer(DesktopUpdates.current))
        assertFalse(DesktopUpdates.newer("1.0.9", "1.1.0"))
    }

    @Test(expected = IllegalStateException::class)
    fun missingWindowsPackageIsNotSuccess() {
        DesktopUpdates.latest("""{"assets":[{"name":"android.apk"}]}""")
    }
}
