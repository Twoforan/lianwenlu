package com.lianwenqi.desktop

import java.nio.file.AccessDeniedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystemException
import java.nio.file.InvalidPathException
import java.nio.file.Path

/** A packaged copy owns exactly one library next to its executable, including after a move. */
internal class LibraryStartup(
    private val launcher: String? = System.getProperty("jpackage.app-path"),
    private val developmentRoot: String? = if (launcher == null) System.getenv("LIANWENLU_HOME") else null
) {
    val portable get() = launcher != null
    private var attempted: Path? = null

    fun open(): Library {
        val root = if (launcher != null) {
            val exe = Path.of(launcher)
            check(exe.isAbsolute && exe.parent != null) { "无法确定程序位置，请完整解压后启动。" }
            exe.parent.resolve("LianwenluData")
        } else {
            // Gradle/IDE runs keep a separate development library; no user-profile fallback.
            Path.of(developmentRoot?.takeIf { it.isNotBlank() } ?: "LianwenluData").toAbsolutePath()
        }.normalize()
        attempted = root
        return Library.open(root)
    }

    fun failureMessage(error: Throwable): String {
        val explanation = when (error) {
            is InvalidPathException -> if (portable) "程序路径无效，请完整解压后启动。" else "书库路径无效，请检查 LIANWENLU_HOME 的值。"
            is AccessDeniedException -> "没有权限读写书库。请将整个程序文件夹连同 LianwenluData 放到可写的本地目录。"
            is FileAlreadyExistsException -> "书库目录的位置已被同名文件占用。请检查路径，保留原文件。"
            is FileSystemException -> error.reason ?: "系统无法读写书库，请检查磁盘空间与文件夹权限。"
            is IllegalArgumentException -> "书库标识无效。请保留原目录，检查 desktop.id 和书库备份。"
            else -> error.message ?: "请检查书库路径和读写权限。"
        }
        val location = (error as? FileSystemException)?.file ?: attempted?.toString()
        return if (location == null) explanation else "$explanation\n\n$location"
    }
}
