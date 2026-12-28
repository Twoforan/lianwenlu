package com.lianwenqi.desktop

import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import kotlinx.serialization.Required
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class UpdatePreferences(
    @Required val automaticCheck: Boolean = true,
    val automaticDownload: Boolean = false,
    val lastVersion: String? = null
)

/** All installed and portable copies share this user's preferences, independently of the library. */
internal class DesktopUpdateSettings(
    private val directory: Path = Path.of(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"))
        .resolve("LianwenluSettings")
) {
    val downloads: Path = directory.resolve("updates")
    private val file = directory.resolve("updates.json")

    // Only a genuinely absent file means default opt-in. A failed read must never enable networking.
    fun read(): UpdatePreferences = try {
        load() ?: offline
    } catch (_: IOException) {
        offline
    } catch (_: SecurityException) {
        offline
    }

    private fun load(): UpdatePreferences? {
        if (Files.notExists(file, NOFOLLOW_LINKS)) return UpdatePreferences()
        if (!Files.isRegularFile(file, NOFOLLOW_LINKS) || Files.size(file) > 4096) return null
        return try {
            Json.decodeFromString<UpdatePreferences>(Files.readString(file))
                .takeIf { it.lastVersion == null || validVersion(it.lastVersion) }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun save(value: UpdatePreferences) = locked {
        val seen = load()?.lastVersion
        val supplied = value.lastVersion?.takeIf(::validVersion)
        val latest = if (seen == null || supplied != null && DesktopUpdates.newer(supplied, seen)) supplied else seen
        write(value.copy(lastVersion = latest))
    }

    /** Acknowledge an upgrade only after its new high-water mark is safely on disk. */
    fun recordLaunch(version: String): Boolean = try {
        locked {
            val prefs = load() ?: return@locked false
            val previous = prefs.lastVersion
            if (!validVersion(version) || previous != null && !DesktopUpdates.newer(version, previous)) return@locked false
            write(prefs.copy(lastVersion = version))
            previous != null
        }
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private fun write(value: UpdatePreferences) = atomicWrite(file, Json.encodeToString(value).toByteArray())

    // Serialize read-modify-write across windows and processes. The JSON itself is atomically replaced.
    private fun <T> locked(action: () -> T): T = synchronized(processLock) {
        Files.createDirectories(directory)
        FileChannel.open(directory.resolve("updates.lock"), CREATE, WRITE, NOFOLLOW_LINKS).use { channel ->
            channel.lock().use { action() }
        }
    }

    private companion object {
        val processLock = Any()
        val offline = UpdatePreferences(automaticCheck = false)
        val versionPattern = Regex("""[0-9]+[.][0-9]+[.][0-9]+""")
        fun validVersion(version: String) = versionPattern.matches(version) &&
            version.split('.').all { it.toIntOrNull() != null }
    }
}
