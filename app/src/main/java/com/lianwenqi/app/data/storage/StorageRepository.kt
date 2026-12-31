package com.lianwenqi.app.data.storage

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.core.content.pm.PackageInfoCompat
import androidx.sqlite.db.SupportSQLiteDatabase
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.update.UpdateChecker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.util.Locale

/** App-private storage accounting and conservative cleanup. */
class StorageRepository(context: Context, private val database: AppDatabase) {
    private val appContext = context.applicationContext
    private val updateChecker by lazy { UpdateChecker(appContext) }

    /** Only installed versions of this signed app are expendable; unreadable APKs stay intact. */
    @Suppress("DEPRECATION")
    private fun isInstalledUpdateApk(file: File): Boolean = try {
        val installedVersion = updateChecker.currentVersionCode()
        val archive = appContext.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
        if (!StorageFilePolicy.isInstalledUpdateApk(
                appContext.packageName, installedVersion, archive?.packageName,
                archive?.let(PackageInfoCompat::getLongVersionCode)
            )) false
        else {
            updateChecker.verifyInstallableApk(file)
            true
        }
    } catch (_: Exception) {
        false
    }

    suspend fun scan(): StorageSnapshot = withContext(Dispatchers.IO) { scanNow() }
    suspend fun previewTemporaryCleanup(): StorageCleanupResult = withContext(Dispatchers.IO) {
        temporaryCleanup(false)
    }
    suspend fun cleanTemporaryFiles(): StorageCleanupResult = withContext(Dispatchers.IO) {
        temporaryCleanup(true)
    }
    suspend fun previewOrphanAttachmentCleanup(): StorageCleanupResult = withContext(Dispatchers.IO) {
        orphanAttachmentCleanup(false)
    }
    suspend fun cleanOrphanAttachments(): StorageCleanupResult = withContext(Dispatchers.IO) {
        orphanAttachmentCleanup(true)
    }

    private fun scanNow(): StorageSnapshot {
        val warnings = mutableListOf<String>()
        val categoryBytes = StorageCategory.entries.associateWith { 0L }.toMutableMap()
        val categoryKnown = StorageCategory.entries.associateWith { true }.toMutableMap()
        val seen = HashSet<String>()
        var total = 0L
        var totalKnown = true

        val db = runCatching { database.openHelper.writableDatabase }
            .onFailure { warnings += "无法读取数据库占用" }.getOrNull()
        if (db == null) {
            totalKnown = false
            categoryKnown[StorageCategory.OTHER] = false
        }
        val dbFiles = if (db == null) null else databaseFiles(db)
        if (db != null && dbFiles == null) {
            warnings += "无法读取数据库占用"
            totalKnown = false
            categoryKnown[StorageCategory.OTHER] = false
        }
        var dbBytes = 0L
        var dbKnown = db != null && dbFiles != null && dbFiles.isNotEmpty()
        for (file in dbFiles.orEmpty()) {
            val length = measureFile(file, warnings)
            if (length == null) {
                dbKnown = false
                totalKnown = false
                categoryKnown[StorageCategory.OTHER] = false
            } else {
                dbBytes += length
                categoryBytes[StorageCategory.OTHER] =
                    categoryBytes.getValue(StorageCategory.OTHER) + length
                if (seen.add(canonicalOrNull(file) ?: file.absolutePath)) total += length
            }
        }

        val roots = buildList {
            add(ScanRoot(appContext.filesDir, RootKind.FILES))
            add(ScanRoot(appContext.noBackupFilesDir, RootKind.NO_BACKUP))
            add(ScanRoot(appContext.cacheDir, RootKind.CACHE))
            add(ScanRoot(appContext.codeCacheDir, RootKind.CODE_CACHE))
            val externalCache = runCatching { appContext.externalCacheDir }.getOrNull()
            if (externalCache != null) add(ScanRoot(externalCache, RootKind.EXTERNAL_CACHE))
            else {
                warnings += "应用外部缓存不可用，统计可能不完整"
                totalKnown = false
                categoryKnown[StorageCategory.OTHER] = false
            }
            db?.path?.let { path -> File(path).parentFile?.let { add(ScanRoot(it, RootKind.DATABASE_PARENT)) } }
            val external = runCatching { appContext.getExternalFilesDir(null) }.getOrNull()
            if (external == null) {
                warnings += "应用外部私有存储不可用，统计可能不完整"
                totalKnown = false
                StorageCategory.entries.forEach { categoryKnown[it] = false }
            } else {
                add(ScanRoot(external, RootKind.EXTERNAL_FILES))
            }
        }
        val rootKeys = HashSet<String>()
        for (root in roots) {
            val canonicalRoot = canonicalOrNull(root.file)
            if (canonicalRoot == null) {
                warnings += "部分应用私有存储目录无法读取"
                totalKnown = false
                categoryKnown[StorageCategory.OTHER] = false
                continue
            }
            if (!rootKeys.add(canonicalRoot)) continue
            val safe = walk(root.file, canonicalRoot, root.kind, warnings) { file, category ->
                val key = canonicalOrNull(file)
                if (key == null) {
                    totalKnown = false
                    categoryKnown[category] = false
                } else if (seen.add(key)) {
                    val length = measureFile(file, warnings)
                    if (length == null) {
                        totalKnown = false
                        categoryKnown[category] = false
                    } else {
                        total += length
                        categoryBytes[category] = categoryBytes.getValue(category) + length
                    }
                }
            }
            if (!safe) {
                totalKnown = false
                categoryKnown[StorageCategory.OTHER] = false
            }
        }

        val logical = logicalDatabaseBytes(db, warnings)
        val categories = StorageCategory.entries.map { category ->
            StorageCategoryUsage(
                category = category,
                physicalBytes = categoryBytes.getValue(category).takeIf { categoryKnown.getValue(category) },
                logicalBytes = logical[category]
            )
        }
        return StorageSnapshot(
            scannedAtMillis = System.currentTimeMillis(),
            totalPhysicalBytes = total.takeIf { totalKnown },
            databasePhysicalBytes = dbBytes.takeIf { dbKnown },
            categories = categories,
            warnings = warnings.distinct()
        )
    }

    private fun databaseFiles(db: SupportSQLiteDatabase): List<File>? {
        val path = runCatching { db.path }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
        val main = File(path)
        if (!main.isFile || !main.canRead()) return null
        return listOf(main, File(path + "-wal"), File(path + "-shm"))
    }

    /** SQLite computes UTF-8 TEXT/BLOB sizes; no row bodies are loaded into process memory. */
    private fun logicalDatabaseBytes(
        db: SupportSQLiteDatabase?,
        warnings: MutableList<String>
    ): Map<StorageCategory, Long?> {
        val totals = StorageCategory.entries.associateWith { 0L }.toMutableMap()
        val known = StorageCategory.entries.associateWith { true }.toMutableMap()
        if (db == null) return StorageCategory.entries.associateWith { null }
        try {
            db.query("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'")
                .use { tables ->
                    while (tables.moveToNext()) {
                        val table = tables.getString(0) ?: continue
                        val columns = tableColumns(db, table)
                        if (columns == null) {
                            known[tableCategory(table)] = false
                            warnings += "部分数据库逻辑占用无法统计"
                            continue
                        }
                        if (columns.isEmpty()) continue
                        val expr = columns.joinToString(" + ") { column ->
                            "COALESCE(length(CAST(" + ident(column.name) + " AS BLOB)), 0)"
                        }
                        val query = "SELECT COALESCE(SUM(" + expr + "), 0) FROM " + ident(table)
                        db.query(query).use { cursor ->
                            if (cursor.moveToFirst() && !cursor.isNull(0)) {
                                val category = tableCategory(table)
                                totals[category] = totals.getValue(category) + cursor.getLong(0).coerceAtLeast(0L)
                            } else known[tableCategory(table)] = false
                        }
                    }
                }
        } catch (_: Exception) {
            warnings += "部分数据库逻辑占用无法统计"
            StorageCategory.entries.forEach { known[it] = false }
        }
        return StorageCategory.entries.associateWith { category ->
            totals.getValue(category).takeIf { known.getValue(category) }
        }
    }

    /** null means schema inspection failed. */
    private fun tableColumns(db: SupportSQLiteDatabase, table: String): List<ColumnInfo>? =
        try {
            db.query("PRAGMA table_info(" + ident(table) + ")").use { cursor ->
                val nameIndex = cursor.getColumnIndex("name")
                val typeIndex = cursor.getColumnIndex("type")
                if (nameIndex < 0 || typeIndex < 0) return@use null
                buildList {
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(nameIndex) ?: continue
                        val type = cursor.getString(typeIndex).orEmpty()
                        if (type.equals("TEXT", true) || type.equals("BLOB", true)) {
                            add(ColumnInfo(name, type))
                        }
                    }
                }
            }
        } catch (_: Exception) {
            null
        }

    private suspend fun temporaryCleanup(execute: Boolean): StorageCleanupResult {
        val warnings = mutableListOf<String>()
        val roots = listOf(
            ScanRoot(appContext.cacheDir, RootKind.CACHE),
            ScanRoot(File(appContext.filesDir, "updates"), RootKind.UPDATES)
        )
        val candidates = mutableListOf<FileCandidate>()
        for (root in roots) {
            val canonical = canonicalOrNull(root.file) ?: continue
            val scope = if (root.kind == RootKind.UPDATES) StorageFilePolicy.Scope.UPDATES else StorageFilePolicy.Scope.CACHE
            walk(root.file, canonical, root.kind, warnings) { file, _ ->
                if (StorageFileSafety.isProtectedForProcess(file)) return@walk
                val relative = file.relativeTo(root.file).path
                val updateApk = StorageFilePolicy.isUpdateApkCandidate(scope, relative)
                if (updateApk) {
                    if (!isInstalledUpdateApk(file)) return@walk
                } else if (!StorageFilePolicy.isTemporaryCandidate(scope, relative)) return@walk
                val path = canonicalOrNull(file) ?: return@walk
                candidates += FileCandidate(file, path, file.length(), file.lastModified(), canonical,
                    requiresInstalledApk = updateApk)
            }
        }
        return cleanCandidates(candidates.distinctBy { it.canonicalPath }, execute, warnings)
    }

    private suspend fun orphanAttachmentCleanup(execute: Boolean): StorageCleanupResult {
        val warnings = mutableListOf<String>()
        val dir = File(appContext.filesDir, ATTACHMENTS_DIRECTORY)
        val canonicalDir = canonicalOrNull(dir) ?: return blockedAttachmentResult(execute, "附件目录无法安全读取")
        if (!dir.exists()) return emptyResult(execute)
        if (!dir.isDirectory || Files.isSymbolicLink(dir.toPath())) {
            return blockedAttachmentResult(execute, "附件目录无法安全读取")
        }
        val files = mutableListOf<FileCandidate>()
        val traversalSafe = walk(dir, canonicalDir, RootKind.ATTACHMENTS, warnings) { file, _ ->
            if (file.isFile) {
                val canonical = canonicalOrNull(file) ?: return@walk
                if (isDescendant(canonicalDir, canonical)) {
                    files += FileCandidate(file, canonical, file.length(), file.lastModified(), canonicalDir)
                }
            }
        }
        if (!traversalSafe) return blockedAttachmentResult(execute, "附件目录无法完整扫描")
        val references = attachmentReferences(files, warnings)
        if (!references.safe) return blockedAttachmentResult(execute, "附件引用无法安全验证")
        val now = System.currentTimeMillis()
        val candidates = files.filter {
            now - it.modifiedAt >= ATTACHMENT_MIN_AGE_MILLIS &&
                it.canonicalPath !in references.referencedPaths &&
                !StorageFileSafety.isProtectedForProcess(it.file)
        }
        if (!execute) return cleanCandidates(candidates, false, warnings, ATTACHMENT_MIN_AGE_MILLIS)

        // Keep the database transaction while files are deleted. This closes the race
        // where another coroutine stores a reference after our final query.
        val db = runCatching { database.openHelper.writableDatabase }
            .getOrElse { return blockedAttachmentResult(execute, "附件引用无法安全验证") }
        var transactionStarted = false
        var transactionFailed = false
        var outcome: StorageCleanupResult? = null
        try {
            db.beginTransaction()
            transactionStarted = true
            val refreshed = attachmentReferences(candidates, warnings, db)
            if (!refreshed.safe) {
                outcome = blockedAttachmentResult(execute, "附件引用无法安全验证")
            } else {
                val revalidated = candidates.filter { it.canonicalPath !in refreshed.referencedPaths }
                outcome = cleanCandidates(revalidated, true, warnings, ATTACHMENT_MIN_AGE_MILLIS)
                db.setTransactionSuccessful()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            transactionFailed = true
        } finally {
            if (transactionStarted) {
                try { db.endTransaction() } catch (_: Exception) { transactionFailed = true }
            }
        }
        val result = outcome ?: blockedAttachmentResult(execute, "清理未全部完成，请重新扫描")
        return if (transactionFailed) result.copy(
            warnings = (result.warnings + "事务收尾未全部完成；已清理数量按实际文件删除累计，请重新扫描。").distinct()
        ) else result
    }

    /**
     * Check explicit attachment JSON validity and search every SQLite text/blob column
     * using INSTR. SQLite returns only 1/0; potentially large task results never cross
     * the cursor boundary.
     */
    private fun attachmentReferences(
        candidates: List<FileCandidate>,
        warnings: MutableList<String>,
        lockedDatabase: SupportSQLiteDatabase? = null
    ): ReferenceScan {
        val db = lockedDatabase ?: runCatching { database.openHelper.readableDatabase }
            .onFailure { warnings += "附件引用无法安全验证" }.getOrNull()
            ?: return ReferenceScan(false, emptySet())
        return try {
            val tables = tableNames(db)
            if (!allRelevantJsonIsValid(db, tables)) return ReferenceScan(false, emptySet())
            for (table in listOf("chat_message", "agent_message")) {
                if (table !in tables) continue
                val cols = tableColumns(db, table) ?: return ReferenceScan(false, emptySet())
                if (cols.none { it.name == "attachments" }) continue
                val sql = "SELECT 1 FROM " + ident(table) +
                    " WHERE " + ident("attachments") + " IS NOT NULL AND trim(CAST(" +
                    ident("attachments") + " AS TEXT)) != '' AND json_valid(" +
                    ident("attachments") + ") = 0 LIMIT 1"
                db.query(sql).use { if (it.moveToFirst()) return ReferenceScan(false, emptySet()) }
            }
            val textual = tables.associateWith { table ->
                tableColumns(db, table)?.filter { it.type.equals("TEXT", true) || it.type.equals("BLOB", true) }
                    ?: return ReferenceScan(false, emptySet())
            }
            val referenced = HashSet<String>()
            for (candidate in candidates) {
                val rawNeedles = linkedSetOf(candidate.file.absolutePath, candidate.canonicalPath, candidate.file.name)
                val needles = rawNeedles.flatMap { needle ->
                    listOf(needle, needle.replace("\\", "\\\\").replace("/", "\\/"))
                }.toSet()
                if (needles.any { it.isBlank() }) return ReferenceScan(false, emptySet())
                val match = queryContainsAny(db, textual, needles)
                    ?: return ReferenceScan(false, emptySet())
                if (match) referenced += candidate.canonicalPath
            }
            ReferenceScan(true, referenced)
        } catch (_: Exception) {
            warnings += "附件引用无法安全验证"
            ReferenceScan(false, emptySet())
        }
    }

    private fun allRelevantJsonIsValid(db: SupportSQLiteDatabase, tables: Set<String>): Boolean {
        for (table in tables) {
            val columns = tableColumns(db, table) ?: return false
            for (column in columns) {
                val name = column.name.lowercase(Locale.ROOT)
                if (name != "attachments" && !name.endsWith("json")) continue
                val tableId = 34.toChar() + quote(table) + 34.toChar() //"\\\"" + quote(table) + "\\\""
                val columnId = 34.toChar() + quote(column.name) + 34.toChar() //"\\\"" + quote(column.name) + "\\\""
                val value = "CAST($columnId AS TEXT)"
                val invalid = if (name == "attachments") {
                    "trim($value) != '' AND json_valid($value) = 0"
                } else {
                    "trim($value) != '' AND json_valid($value) = 0"
                }
                val sql = "SELECT 1 FROM $tableId WHERE $columnId IS NOT NULL AND ($invalid) LIMIT 1"
                db.query(sql).use { if (it.moveToFirst()) return false }
            }
        }
        return true
    }

    private fun queryContainsAny(
        db: SupportSQLiteDatabase,
        columnsByTable: Map<String, List<ColumnInfo>>,
        needles: Set<String>
    ): Boolean? {
        for ((table, columns) in columnsByTable) {
            if (columns.isEmpty()) continue
            val terms = columns.map {
                "INSTR(CAST(stored." + ident(it.name) + " AS TEXT), ?) > 0"
            }
            // JSON 字符串中的 Unicode/斜线转义必须先解码，不能只匹配序列化原文。
            // 解析留在 SQLite；Kotlin 只接收是否命中的 1/0，不读取大型任务正文。
            val jsonColumns = columns.filter {
                val name = it.name.lowercase(Locale.ROOT)
                name == "attachments" || name.endsWith("json") || name.endsWith("snapshot")
            }
            val decodedTerms = jsonColumns.map {
                val value = "CAST(stored." + ident(it.name) + " AS TEXT)"
                "EXISTS (SELECT 1 FROM json_tree(CASE WHEN json_valid($value) " +
                    "THEN $value ELSE 'null' END) AS decoded WHERE decoded.type = 'text' " +
                    "AND INSTR(CAST(decoded.atom AS TEXT), ?) > 0)"
            }
            val sql = "SELECT 1 FROM " + ident(table) + " AS stored WHERE " +
                (terms + decodedTerms).joinToString(" OR ") + " LIMIT 1"
            for (needle in needles) {
                try {
                    db.query(sql, Array(columns.size + jsonColumns.size) { needle }).use {
                        if (it.moveToFirst()) return true
                    }
                } catch (_: SQLiteException) {
                    return null
                }
            }
        }
        return false
    }

    private fun tableNames(db: SupportSQLiteDatabase): Set<String> =
        db.query("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'")
            .use { cursor ->
                buildSet { while (cursor.moveToNext()) cursor.getString(0)?.let(::add) }
            }

    private suspend fun cleanCandidates(
        candidates: List<FileCandidate>,
        execute: Boolean,
        warnings: MutableList<String>,
        minimumAge: Long? = null
    ): StorageCleanupResult {
        if (!execute) return StorageCleanupResult(
            isPreview = true,
            candidateCount = candidates.size,
            candidateBytes = candidates.sumOf { it.length },
            deletedCount = 0, freedBytes = 0, failedCount = 0,
            warnings = warnings.distinct()
        )
        var deleted = 0
        var freed = 0L
        var failed = 0
        for (candidate in candidates) {
            currentCoroutineContext().ensureActive()
            val result = try {
                StorageFileSafety.whileUnprotected(candidate.file) {
                val canonical = canonicalOrNull(candidate.file)
                val age = System.currentTimeMillis() - candidate.file.lastModified()
                val valid = canonical == candidate.canonicalPath &&
                    isDescendant(candidate.rootCanonicalPath, canonical) &&
                    !Files.isSymbolicLink(candidate.file.toPath()) &&
                    candidate.file.isFile &&
                    candidate.file.length() == candidate.length &&
                    candidate.file.lastModified() == candidate.modifiedAt &&
                    (minimumAge == null || age >= minimumAge) &&
                    (!candidate.requiresInstalledApk || isInstalledUpdateApk(candidate.file))
                if (!valid) DeleteOutcome.Failed
                else if (candidate.file.delete()) DeleteOutcome.Deleted(candidate.length)
                else DeleteOutcome.Failed
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                warnings += "部分文件未能清理"
                null
            }
            when (result) {
                is DeleteOutcome.Deleted -> { deleted++; freed += result.bytes }
                else -> { failed++; warnings += "部分文件未能清理" }
            }
        }
        return StorageCleanupResult(
            isPreview = false,
            candidateCount = candidates.size,
            candidateBytes = candidates.sumOf { it.length },
            deletedCount = deleted, freedBytes = freed, failedCount = failed,
            warnings = warnings.distinct()
        )
    }

    private fun walk(
        root: File,
        canonicalRoot: String,
        kind: RootKind,
        warnings: MutableList<String>,
        visit: (File, StorageCategory) -> Unit
    ): Boolean {
        if (!root.exists()) return true
        if (Files.isSymbolicLink(root.toPath())) {
            warnings += "跳过不安全存储路径"
            return false
        }
        val pending = ArrayDeque<File>()
        pending.addLast(root)
        var safe = true
        while (pending.isNotEmpty()) {
            val file = pending.removeLast()
            val canonical = canonicalOrNull(file)
            if (canonical == null || !isDescendantOrSame(canonicalRoot, canonical)) {
                warnings += "跳过不安全存储路径"; safe = false; continue
            }
            if (Files.isSymbolicLink(file.toPath())) {
                warnings += "跳过不安全存储路径"; safe = false; continue
            }
            if (file.isDirectory) {
                val children = runCatching { file.listFiles() }
                    .onFailure { warnings += "部分存储目录无法读取"; safe = false }
                    .getOrNull()
                if (children == null) {
                    warnings += "部分存储目录无法读取"
                    safe = false
                } else children.forEach(pending::addLast)
            } else if (file.isFile) visit(file, categoryFor(canonical, kind, canonicalRoot))
        }
        return safe
    }

    private fun categoryFor(canonicalPath: String, kind: RootKind, canonicalRoot: String): StorageCategory {
        // Android may spell the same private directory as /data/user/0 or /data/data.
        // Derive the relative path from the same canonical spelling used by traversal.
        val relative = canonicalPath.removePrefix(canonicalRoot).trimStart(File.separatorChar)
        val scope = when (kind) {
            RootKind.CACHE, RootKind.UPDATES -> StorageFilePolicy.Scope.CACHE
            RootKind.NO_BACKUP -> StorageFilePolicy.Scope.NO_BACKUP
            RootKind.EXTERNAL_FILES -> StorageFilePolicy.Scope.EXTERNAL_FILES
            else -> StorageFilePolicy.Scope.APP_FILES
        }
        return StorageFilePolicy.category(relative, scope)
    }

    private fun tableCategory(table: String): StorageCategory = when (table.lowercase(Locale.ROOT)) {
        "book", "book_group", "volume", "chapter", "outline_item", "outline_revision_journal", "prompt",
        "volume_summary", "volume_compression_session", "volume_compression_batch",
        "volume_outline_update", "volume_outline_suggestion" -> StorageCategory.CREATION_DATA
        "chat_session", "chat_message", "agent_session", "agent_message",
        "agent_session_reference", "agent_task", "agent_execution_node", "agent_tool_execution",
        "agent_event", "agent_task_reference", "agent_write_operation", "agent_model_request",
        "agent_revision_part", "agent_recovery_log", "agent_clarification" -> StorageCategory.CHAT_AND_EXECUTION_HISTORY
        "memory_chunk" -> StorageCategory.LOCAL_MODELS_AND_RETRIEVAL_INDEXES
        "style_profile", "style_tag_category", "style_tag", "style_sample", "style_sample_chunk",
        "style_sample_tag", "chapter_summary_tag" -> StorageCategory.ATTACHMENTS_AND_PERSONAL_RESOURCES
        else -> StorageCategory.OTHER
    }

    private fun measureFile(file: File, warnings: MutableList<String>): Long? {
        if (!file.exists() || !file.isFile) return 0L
        if (Files.isSymbolicLink(file.toPath())) return 0L
        return runCatching { file.length().takeIf { it >= 0L } }
            .onFailure { warnings += "部分文件大小无法读取" }.getOrNull()
    }

    private fun blockedAttachmentResult(execute: Boolean, warning: String) =
        StorageCleanupResult(!execute, 0, 0, 0, 0, 0, listOf(warning))

    private fun emptyResult(execute: Boolean) =
        StorageCleanupResult(!execute, 0, 0, 0, 0, 0, emptyList())

    private fun canonicalOrNull(file: File): String? = runCatching { file.canonicalPath }.getOrNull()
    private fun quote(value: String): String = value.replace(34.toChar().toString(), 34.toChar().toString() + 34.toChar())
    private fun ident(value: String): String = 34.toChar() + quote(value) + 34.toChar()
    private fun isDescendant(root: String, child: String): Boolean =
        child.startsWith(root.trimEnd(File.separatorChar) + File.separator)
    private fun isDescendantOrSame(root: String, child: String): Boolean =
        child == root || isDescendant(root, child)

    private data class ScanRoot(val file: File, val kind: RootKind)
    private enum class RootKind { FILES, NO_BACKUP, CACHE, EXTERNAL_FILES, EXTERNAL_CACHE, CODE_CACHE, DATABASE_PARENT, UPDATES, ATTACHMENTS }
    private data class ColumnInfo(val name: String, val type: String)
    private data class FileCandidate(
        val file: File, val canonicalPath: String, val length: Long, val modifiedAt: Long,
        val rootCanonicalPath: String,
        val requiresInstalledApk: Boolean = false
    )
    private data class ReferenceScan(val safe: Boolean, val referencedPaths: Set<String>)
    private sealed interface DeleteOutcome {
        data class Deleted(val bytes: Long) : DeleteOutcome
        data object Failed : DeleteOutcome
    }

    companion object {
        const val ATTACHMENTS_DIRECTORY = "attachments"
        const val ATTACHMENT_MIN_AGE_MILLIS = 24L * 60 * 60 * 1000
    }
}
