package com.lianwenqi.desktop

import com.lianwenqi.sync.requireId
import java.nio.file.AccessDeniedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class LibraryLocation(val path: String, val desktopId: String)

internal fun desktopSettingsDirectory(): Path = Path.of(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"))
    .resolve("LianwenluSettings")

/** Keep each packaged copy independent, even when its program folder is read-only. */
internal class LibraryStartup(
    private val launcher: String? = System.getProperty("jpackage.app-path"),
    private val developmentRoot: String? = if (launcher == null) System.getenv("LIANWENLU_HOME") else null,
    private val settingsDirectory: Path? = null
) {
    val packaged get() = launcher != null
    val defaultRoot: Path by lazy {
        if (launcher != null) {
            val exe = Path.of(launcher).normalize()
            check(exe.isAbsolute && exe.parent != null) { "无法确定程序位置，请完整解压后启动。" }
            exe.parent.resolve("LianwenluData")
        } else {
            Path.of(developmentRoot?.takeIf { it.isNotBlank() } ?: "LianwenluData").toAbsolutePath().normalize()
        }
    }
    private val locationFile by lazy {
        val base = settingsDirectory ?: desktopSettingsDirectory().resolve("libraries")
        val key = UUID.nameUUIDFromBytes(defaultRoot.parent.toString().lowercase().toByteArray())
        base.resolve("$key.json")
    }
    private var attempted: Path? = null
    var pendingRoot: Path? = null
        private set

    /** Null means the first launch needs a choice. A missing remembered library is an error. */
    fun open(): Library? {
        attempted = defaultRoot
        if (!packaged) return Library.open(defaultRoot)
        if (Files.notExists(locationFile, NOFOLLOW_LINKS)) {
            if (isNew(defaultRoot)) return null
            return rememberOpened(openExisting(defaultRoot))
        }
        attempted = locationFile
        val saved = try {
            Json.decodeFromString<LibraryLocation>(Files.readString(locationFile)).also {
                require(Path.of(it.path).isAbsolute)
                requireId(it.desktopId)
            }
        } catch (e: IllegalArgumentException) {
            throw IllegalStateException("保存的书库位置无效，请重新选择书库。", e)
        }
        val root = Path.of(saved.path).normalize()
        attempted = root
        return openExisting(root, saved.desktopId)
    }

    private fun isNew(root: Path): Boolean {
        if (Files.notExists(root, NOFOLLOW_LINKS)) return true
        if (Files.isRegularFile(root)) throw FileAlreadyExistsException(root.toString())
        return Files.newDirectoryStream(root).use { !it.iterator().hasNext() }
    }

    private fun openExisting(root: Path, expected: String? = null): Library {
        val identity = root.resolve("desktop.id")
        check(Files.isRegularFile(identity, NOFOLLOW_LINKS)) {
            "找不到书库标识。请检查磁盘是否已连接，并选择包含 desktop.id 和 books 的书库文件夹。"
        }
        val id = requireId(Files.readString(identity).trim())
        check(expected == null || id == expected) { "这个位置的书库与上次不同，请核对后重新选择。" }
        check(Files.isDirectory(root.resolve("books"), NOFOLLOW_LINKS)) {
            "书库缺少 books 文件夹，请检查书库位置和备份。"
        }
        return Library.open(root, id)
    }

    /** Persist only after the target actually opens and its exclusive lock is held. */
    fun openSelected(path: Path): Library {
        check(packaged)
        val root = path.normalize()
        attempted = root
        check(root.isAbsolute && root.parent != null) { "请填写书库文件夹的完整路径。" }
        check(!root.startsWith(defaultRoot.parent.resolve("app")) && !root.startsWith(defaultRoot.parent.resolve("runtime"))) {
            "请在程序的 app 和 runtime 文件夹之外选择书库。"
        }
        val library = if (isNew(root)) {
            check(generateSequence(root.parent) { it.parent }.none { Files.exists(it.resolve("desktop.id")) }) {
                "不能在书库内新建另一份书库。请直接选择包含 desktop.id 的文件夹。"
            }
            Library.open(root)
        } else openExisting(root)
        return rememberOpened(library)
    }

    private fun rememberOpened(library: Library): Library {
        try {
            remember(library)
            return library
        } catch (e: Exception) {
            library.close()
            throw e
        }
    }

    private fun remember(library: Library) {
        val location = LibraryLocation(library.root.toString(), library.desktopId)
        Files.createDirectories(locationFile.parent)
        atomicWrite(locationFile, Json.encodeToString(location).toByteArray())
    }

    fun selectForNextLaunch(current: Library, target: Path) {
        check(packaged)
        current.requireOpen()
        if (target.normalize() == current.root || (Files.exists(target) && Files.isSameFile(target, current.root))) {
            if (pendingRoot != null) remember(current)
            pendingRoot = null
        } else {
            openSelected(target).use { pendingRoot = it.root }
        }
    }

    fun failureMessage(error: Throwable): String {
        val explanation = when (error) {
            is InvalidPathException -> if (packaged) "路径无效，请检查程序和书库位置。" else "书库路径无效，请检查 LIANWENLU_HOME 的值。"
            is AccessDeniedException -> "没有权限读写该位置，请检查文件夹权限或选择可写的本地目录。"
            is FileAlreadyExistsException -> "书库目录的位置已被同名文件占用。请检查路径，保留原文件。"
            is FileSystemException -> error.reason ?: "系统无法读写书库，请检查磁盘空间与文件夹权限。"
            is IllegalArgumentException -> "书库标识无效。请保留原目录，检查 desktop.id 和书库备份。"
            else -> error.message ?: "请检查书库路径和读写权限。"
        }
        val location = (error as? FileSystemException)?.file ?: attempted?.toString()
        return if (location == null) explanation else "$explanation\n\n$location"
    }
}
