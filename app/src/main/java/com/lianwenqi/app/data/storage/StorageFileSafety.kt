package com.lianwenqi.app.data.storage

import java.io.File
import java.io.IOException

/**
 * Process-local protection for files that are being written or remain in use.
 *
 * File and directory retention is permanent for this process. A retained directory
 * protects its entire canonical subtree. On process restart the registry resets and
 * database references are checked again before orphan cleanup.
 */
object StorageFileSafety {
    private val monitor = Any()
    private val retainedFiles = HashSet<String>()
    private val retainedDirectories = HashSet<String>()
    private val activeWriters = HashMap<String, Int>()

    /**
     * Permanently retain a file or an existing directory for the current process.
     * Directory inputs protect all descendants. Invoke before opening/writing the file.
     */
    @Throws(IOException::class)
    fun retainForProcess(file: File) {
        val key = canonicalKey(file)
        synchronized(monitor) {
            if (file.isDirectory) retainedDirectories += key else retainedFiles += key
        }
    }

    /** Explicit directory spelling for call sites that retain a not-yet-created path. */
    @Throws(IOException::class)
    fun retainDirectoryForProcess(directory: File) {
        val key = canonicalKey(directory)
        synchronized(monitor) { retainedDirectories += key }
    }

    /** Protect a write interval from a concurrent storage cleanup. Supports nesting. */
    fun <T> withProtectedFile(file: File, block: () -> T): T {
        val key = registerWriter(file)
        return try { block() } finally { releaseWriter(key) }
    }

    /** Same protection across suspensions, including the WorkManager download/result handoff. */
    suspend fun <T> withProtectedFileSuspending(file: File, block: suspend () -> T): T {
        val key = registerWriter(file)
        return try { block() } finally { releaseWriter(key) }
    }

    private fun registerWriter(file: File): String {
        val key = canonicalKey(file)
        synchronized(monitor) { activeWriters[key] = (activeWriters[key] ?: 0) + 1 }
        return key
    }

    private fun releaseWriter(key: String) {
        synchronized(monitor) {
            val count = activeWriters[key] ?: 0
            if (count <= 1) activeWriters.remove(key) else activeWriters[key] = count - 1
        }
    }

    fun isProtectedForProcess(file: File): Boolean {
        val key = runCatching { canonicalKey(file) }.getOrNull() ?: return true
        return synchronized(monitor) { isProtectedLocked(key) }
    }

    /**
     * Atomically checks process protection and executes the final delete action.
     * Retention registration uses the same monitor, so it cannot race between this
     * check and deletion. The caller still rechecks age, identity, references and root.
     */
    fun <T> whileUnprotected(file: File, deleteAction: () -> T): T? {
        val key = runCatching { canonicalKey(file) }.getOrNull() ?: return null
        return synchronized(monitor) {
            if (isProtectedLocked(key)) null else deleteAction()
        }
    }

    internal fun clearForTests() {
        synchronized(monitor) {
            retainedFiles.clear()
            retainedDirectories.clear()
            activeWriters.clear()
        }
    }

    private fun isProtectedLocked(key: String): Boolean =
        key in retainedFiles || activeWriters.containsKey(key) || retainedDirectories.any { root ->
            key == root || key.startsWith(root.trimEnd(File.separatorChar) + File.separator)
        }

    private fun canonicalKey(file: File): String = file.canonicalPath
}
