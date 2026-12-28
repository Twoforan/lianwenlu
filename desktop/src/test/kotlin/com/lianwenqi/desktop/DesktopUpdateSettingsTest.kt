package com.lianwenqi.desktop

import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopUpdateSettingsTest {
    @get:Rule val temp = TemporaryFolder()
    private val directory get() = temp.root.toPath().resolve("本机 设置")
    private fun settings() = DesktopUpdateSettings(directory)

    @Test fun firstReadDoesNotCreateFilesAndDifferentUsersAreIndependent() {
        val first = settings()
        assertEquals(UpdatePreferences(automaticCheck = true, automaticDownload = false), first.read())
        assertEquals(directory.resolve("updates"), first.downloads)
        assertFalse(Files.exists(directory))
        first.save(UpdatePreferences(automaticCheck = false))
        assertFalse(settings().read().automaticCheck)
        assertFalse(Files.exists(first.downloads))
        val other = DesktopUpdateSettings(temp.root.toPath().resolve("另一用户"))
        assertEquals(UpdatePreferences(), other.read())
    }

    @Test fun announcesOnlyNewHighsEvenWhenAlternatingInstalledAndPortableCopies() {
        val installed = settings()
        val portable = settings()
        assertFalse(installed.recordLaunch("1.9.0"))
        assertFalse(portable.recordLaunch("1.9.0"))
        assertTrue(portable.recordLaunch("1.10.0"))
        assertFalse(installed.recordLaunch("1.9.9"))
        assertFalse(installed.recordLaunch("1.10.0"))
        assertFalse(portable.recordLaunch("bad"))
        assertEquals("1.10.0", settings().read().lastVersion)
        assertTrue(installed.recordLaunch("2.0.0"))
        assertFalse(settings().recordLaunch("2.0.0"))
    }

    @Test fun stalePreferencesCannotUndoLaunchAndRecordingPreservesBothOptions() {
        val window = settings()
        window.recordLaunch("1.0.1")
        val stale = window.read()
        assertTrue(settings().recordLaunch("1.0.2"))
        window.save(stale.copy(automaticDownload = true))
        assertEquals(UpdatePreferences(true, true, "1.0.2"), settings().read())
        window.save(UpdatePreferences(automaticCheck = false))
        assertTrue(settings().recordLaunch("1.0.3"))
        assertEquals(UpdatePreferences(false, false, "1.0.3"), window.read())
        assertFalse(Files.list(directory).use { stream -> stream.anyMatch { it.toString().endsWith(".tmp") } })
    }

    @Test fun brokenPreferencesDisableAutomaticNetworkAndRemainUntilExplicitSave() {
        Files.createDirectories(directory)
        val path = directory.resolve("updates.json")
        for (bad in listOf("broken", "{}", """{"automaticCheck":true,"lastVersion":"unreadable"}""")) {
            Files.writeString(path, bad)
            assertFalse(settings().recordLaunch("1.0.2"))
            assertEquals(UpdatePreferences(automaticCheck = false), settings().read())
            assertEquals(bad, Files.readString(path))
        }
        settings().save(UpdatePreferences())
        assertEquals(UpdatePreferences(), settings().read())
        assertFalse(settings().recordLaunch("1.0.2"))
    }

    @Test fun unreadableSettingsDoNotBlockLaunchOrReenableChecks() {
        val path = Files.createDirectories(directory.resolve("updates.json"))
        assertFalse(settings().recordLaunch("1.0.2"))
        assertEquals(UpdatePreferences(automaticCheck = false), settings().read())
        assertTrue(Files.isDirectory(path))
    }
}
