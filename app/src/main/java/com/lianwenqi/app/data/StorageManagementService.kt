package com.lianwenqi.app.data

import androidx.room.withTransaction
import com.lianwenqi.app.AppContainer
import com.lianwenqi.app.ai.LocalModelStore
import com.lianwenqi.app.data.storage.StorageCleanupResult
import com.lianwenqi.app.data.storage.StorageRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

/** 设置页的存储操作入口。预览只读；执行时重新扫描，绝不信任旧的候选清单。 */
class StorageManagementService(private val container: AppContainer) {
    private val repository = StorageRepository(container.context, container.database)
    private val mutationMutex = Mutex()

    suspend fun scan() = repository.scan()
    suspend fun previewTemporaryCleanup() = repository.previewTemporaryCleanup()
    suspend fun previewOrphanAttachmentCleanup() = repository.previewOrphanAttachmentCleanup()
    suspend fun cleanTemporaryFiles() = exclusive { repository.cleanTemporaryFiles() }
    suspend fun cleanOrphanAttachments() = exclusive { repository.cleanOrphanAttachments() }

    suspend fun previewLocalModelRemoval(): StorageCleanupResult = withContext(Dispatchers.IO) {
        val files = modelFiles()
        result(true, files.size, files.sumOf { it.length() })
    }

    suspend fun removeLocalModels(): StorageCleanupResult = exclusive {
        container.memoryRepository.withIdleIndexMaintenance {
            container.localModelStore.withIdleFileMaintenance {
                container.localEngineHolder.withUnloadedEngine {
                    val files = modelFiles()
                    val bytes = files.sumOf { it.length() }
                    if (files.isNotEmpty() && container.prefs.memoryToolMode.first() == MemoryToolMode.LOCAL) {
                        container.prefs.setMemoryToolMode(MemoryToolMode.OFF)
                    }
                    var deleted = 0
                    var freed = 0L
                    var failed = 0
                    for (file in files) {
                        val size = file.length()
                        if (file.delete()) { deleted++; freed += size } else failed++
                    }
                    result(false, files.size, bytes, deleted, freed, failed,
                        listOf("已移除 $deleted/${files.size} 个本地模型或下载残留文件；重新下载模型后可再次启用本地工具。已有索引和创作数据保留。"))
                }
            }
        }
    }

    suspend fun previewSearchIndexCleanup(): StorageCleanupResult = withContext(Dispatchers.IO) {
        val (count, bytes) = indexUsage()
        result(true, count, bytes, warnings = listOf("索引大小为内容估算，清理后数据库可能保留空间供复用。"))
    }

    suspend fun clearSearchIndex(): StorageCleanupResult = exclusive {
        container.memoryRepository.withIdleIndexMaintenance {
            container.database.withTransaction {
                val (count, bytes) = indexUsage()
                // 只删除可从章节正文重新生成的向量块，不触碰正文、聊天与 Agent 回滚快照。
                container.database.openHelper.writableDatabase.execSQL("DELETE FROM memory_chunk")
                result(false, count, bytes, deleted = count, warnings = listOf(
                    "已清理 $count 个检索区块；数据库保留空间供复用，不等于立即释放同等文件空间。",
                    "重新使用记忆检索前需重建索引；厂商 API 模式可能产生调用费用。"
                ))
            }
        }
    }

    suspend fun rebuildSearchIndex(onProgress: (String) -> Unit = {}): StorageCleanupResult = exclusive {
        check(container.prefs.memoryToolMode.first() != MemoryToolMode.OFF) { "请先在长期记忆设置中配置并启用向量化工具" }
        val bookIds = mutableListOf<Long>()
        container.database.openHelper.readableDatabase.query(
            """SELECT DISTINCT b.id FROM book b JOIN chapter c ON c.bookId = b.id
                LEFT JOIN volume v ON v.id = c.volumeId AND v.bookId = b.id
                WHERE length(trim(c.content)) > 0 AND (c.volumeId IS NULL OR v.id IS NOT NULL)
                ORDER BY b.id""".trimIndent()
        ).use { cursor -> while (cursor.moveToNext()) bookIds += cursor.getLong(0) }
        var bookNumber = 0
        var currentBook: Long? = null
        val reports = container.memoryRepository.rebuildSearchIndexes(bookIds) { progress ->
            if (currentBook != progress.bookId) { currentBook = progress.bookId; bookNumber++ }
            onProgress("第 $bookNumber/${bookIds.size} 本 · ${progress.done}/${progress.total} 章")
        }
        val failures = reports.mapNotNull { it.error }
        val completed = reports.count { it.error == null }
        result(false, bookIds.size, 0, failed = failures.size, warnings =
            listOf("已重建 $completed/${bookIds.size} 本书的索引；失败或取消时未完成章节的旧索引保留。") +
                failures.map { "索引重建未全部完成：$it" })
    }

    /** 不遍历模型目录：只识别内置清单的模型及其断点文件，拒绝链接和未知文件。 */
    private fun modelFiles(): List<File> {
        val external = container.context.getExternalFilesDir(null)
            ?: error("应用专属外部存储暂不可用，请稍后重试")
        check(!Files.isSymbolicLink(external.toPath())) { "模型目录无法安全确认，已停止操作" }
        val root = File(external, "models")
        if (!root.exists()) return emptyList()
        check(!Files.isSymbolicLink(root.toPath()) && root.isDirectory &&
            root.canonicalFile.parentFile == external.canonicalFile) { "模型目录无法安全确认，已停止操作" }
        return LocalModelStore.SPECS.flatMap { spec -> listOf(spec.fileName, "${spec.fileName}.part") }
            .map { File(root, it) }
            .filter { file ->
                check(!Files.isSymbolicLink(file.toPath()) && file.canonicalFile.parentFile == root.canonicalFile) {
                    "模型文件无法安全确认，已停止操作"
                }
                Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)
            }
    }

    private fun indexUsage(): Pair<Int, Long> = container.database.openHelper.readableDatabase.query(
        "SELECT COUNT(*), COALESCE(SUM(length(CAST(text AS BLOB)) + length(vector) + length(CAST(hash AS BLOB))), 0) FROM memory_chunk"
    ).use { cursor ->
        check(cursor.moveToFirst()) { "无法读取索引占用，已停止操作" }
        check(cursor.getLong(0) <= Int.MAX_VALUE) { "索引数量超出本次维护范围" }
        cursor.getInt(0) to cursor.getLong(1)
    }

    private suspend fun <T> exclusive(block: suspend () -> T): T {
        check(mutationMutex.tryLock()) { "另一项存储操作正在执行，请完成后再试" }
        return try { withContext(Dispatchers.IO) { block() } } finally { mutationMutex.unlock() }
    }

    private fun result(
        preview: Boolean, count: Int, bytes: Long, deleted: Int = 0,
        freed: Long = 0, failed: Int = 0, warnings: List<String> = emptyList()
    ) = StorageCleanupResult(preview, count, bytes, deleted, freed, failed, warnings)
}
