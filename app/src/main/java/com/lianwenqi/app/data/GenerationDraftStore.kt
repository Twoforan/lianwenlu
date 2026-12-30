package com.lianwenqi.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** 生成检查点独立于聊天历史；只有明确恢复后才作为未完成回答进入会话。 */
@Serializable
data class GenerationDraft(
    val id: String,
    val ownerId: String = "",
    val sessionId: Long = 0L,
    val userMessageId: Long = 0L,
    val chapterId: Long = 0L,
    val kind: String = "CHAT",
    val content: String = "",
    val reasoning: String = "",
    val status: String = STATUS_GENERATING,
    val error: String = "",
    val promptLog: String = "",
    val updatedAt: Long = System.currentTimeMillis()
) {
    val hasContent: Boolean get() = content.isNotBlank() || reasoning.isNotBlank()
    val recoverable: Boolean get() = status == STATUS_INTERRUPTED || status == STATUS_STOPPED

    companion object {
        const val STATUS_GENERATING = "GENERATING"
        const val STATUS_INTERRUPTED = "INTERRUPTED"
        const val STATUS_STOPPED = "STOPPED"
    }
}

/** 串行、可观察的本地仓库；备份文件保证替换过程中进程退出也能读到上一份完整快照。 */
class GenerationDraftStore internal constructor(
    private val file: File,
    private val ownerId: String
) {
    constructor(context: Context, ownerId: String) : this(File(context.filesDir, "generation_drafts.json"), ownerId)

    private val mutex = locks.getOrPut(file.canonicalPath) { Mutex() }
    private val backup = File(file.parentFile, "${file.name}.bak")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _drafts = MutableStateFlow<List<GenerationDraft>>(emptyList())
    val drafts = _drafts.asStateFlow()

    suspend fun upsert(draft: GenerationDraft) = update { rows ->
        rows.filterNot { it.id == draft.id } + draft.copy(ownerId = ownerId, updatedAt = System.currentTimeMillis())
    }

    suspend fun recoverGenerating(): List<GenerationDraft> = mutex.withLock {
        withContext(Dispatchers.IO) {
            val rows = readUnsafe()
            val recovered = rows.map { row ->
                if (row.status == GenerationDraft.STATUS_GENERATING && row.ownerId != ownerId) {
                    row.copy(
                        status = GenerationDraft.STATUS_INTERRUPTED,
                        error = "上次生成未完成，已保留已接收内容",
                        updatedAt = System.currentTimeMillis()
                    )
                } else row
            }
            if (recovered != rows) writeUnsafe(recovered)
            _drafts.value = recovered
            recovered.filter { it.recoverable && it.hasContent }
        }
    }

    suspend fun remove(id: String) = update { rows -> rows.filterNot { it.id == id } }

    suspend fun removeSession(sessionId: Long) = update { rows -> rows.filterNot { it.sessionId == sessionId } }

    /** 恢复和移除在同一把锁下执行，多个页面或连续点击不会重复插入回答。 */
    suspend fun consume(id: String, restore: suspend (GenerationDraft) -> Unit) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val rows = readUnsafe()
            val draft = rows.firstOrNull { it.id == id && it.recoverable && it.hasContent } ?: return@withContext
            restore(draft)
            val remaining = rows.filterNot { it.id == id }
            writeUnsafe(remaining)
            _drafts.value = remaining
        }
    }

    suspend fun all(): List<GenerationDraft> = mutex.withLock {
        withContext(Dispatchers.IO) { readUnsafe().also { _drafts.value = it } }
    }

    private suspend fun update(transform: (List<GenerationDraft>) -> List<GenerationDraft>) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val rows = transform(readUnsafe())
            writeUnsafe(rows)
            _drafts.value = rows
        }
    }

    private fun readUnsafe(): List<GenerationDraft> {
        // 备份存在表示上次提交未完成，以备份为准；不能把损坏文件当空仓库后覆盖。
        if (backup.isFile) {
            if (file.exists() && !file.delete()) throw IOException("无法恢复生成草稿")
            if (!backup.renameTo(file)) throw IOException("无法恢复生成草稿备份")
        }
        if (!file.exists()) return emptyList()
        return try {
            json.decodeFromString(ListSerializer(GenerationDraft.serializer()), file.readText(Charsets.UTF_8))
        } catch (e: Exception) {
            throw IOException("生成草稿读取失败，原文件已保留", e)
        }
    }

    private fun writeUnsafe(rows: List<GenerationDraft>) {
        if (file.parentFile?.let { !it.isDirectory && !it.mkdirs() } == true) throw IOException("无法创建生成草稿目录")
        val temp = File(file.parentFile, "${file.name}.tmp")
        val bytes = json.encodeToString(ListSerializer(GenerationDraft.serializer()), rows).toByteArray(Charsets.UTF_8)
        FileOutputStream(temp).use { output ->
            output.write(bytes)
            output.fd.sync()
        }
        if (file.exists() && !file.renameTo(backup)) throw IOException("无法备份生成草稿")
        if (!temp.renameTo(file)) {
            backup.renameTo(file)
            throw IOException("无法保存生成草稿")
        }
        // 先完成提交再删除备份；清理失败时下次仍能恢复旧快照，不会丢掉整个仓库。
        if (backup.exists() && !backup.delete()) throw IOException("无法完成生成草稿提交")
    }

    private companion object {
        val locks = ConcurrentHashMap<String, Mutex>()
    }
}
