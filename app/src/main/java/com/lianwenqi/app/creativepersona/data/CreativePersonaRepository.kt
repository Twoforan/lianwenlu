package com.lianwenqi.app.creativepersona.data

import androidx.room.withTransaction
import com.lianwenqi.app.creativepersona.service.CreativePersonaWritingPersona
import com.lianwenqi.app.creativepersona.service.PERSONA_RUNNING_STATES
import com.lianwenqi.app.creativepersona.text.CreativePersonaTextParser
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.storage.StorageFileSafety
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

/** Source files are private app files; all persisted offsets address their first normalized text. */
class CreativePersonaRepository(
    private val db: AppDatabase,
    private val sourceDir: File
) {
    private val dao = db.creativePersonaDao()
    private val parser = CreativePersonaTextParser()

    fun observeProfiles(): Flow<List<CreativePersonaProfile>> = dao.observeProfiles()
    fun observeProfile(id: Long): Flow<CreativePersonaProfile?> = dao.observeProfile(id)
    fun observeHistory(profileId: Long): Flow<List<CreativePersonaHistory>> = dao.observeHistory(profileId)
    fun observeDetails(id: Long): Flow<CreativePersonaDetails> = combine(dao.observeDetails(id), dao.observeHistory(id)) { details, history ->
        (details?.copy(
            chapters = details.chapters.sortedWith(compareBy({ it.chapterIndex }, { it.id })),
            scenes = details.scenes.sortedWith(compareBy({ it.sceneIndex }, { it.id })),
            traits = details.traits.sortedBy { it.id }, rules = details.rules.sortedBy { it.id },
            evidence = details.evidence.sortedWith(compareBy({ it.startOffset }, { it.id })),
            characters = details.characters.sortedBy { it.id }
        ) ?: CreativePersonaDetails()).also { it.history = if (it.profile == null) emptyList() else history }
    }

    suspend fun getHistory(historyId: Long): CreativePersonaHistory? = withContext(Dispatchers.IO) {
        db.withTransaction {
            val metadata = dao.getHistoryMetadata(historyId) ?: return@withTransaction null
            metadata.copy(payloadJson = CreativePersonaHistoryStorage.readText(
                db.openHelper.writableDatabase, "creative_persona_history", "payloadJson", "id", historyId
            ))
        }
    }

    /** Archive and any reset/publication compose in one transaction; an archive failure aborts both. */
    suspend fun archiveCurrent(profileId: Long): Long = db.withTransaction {
        val profile = requireNotNull(dao.getProfile(profileId)) { "档案已被删除" }
        val version = dao.getAnalysisResultVersion(profileId) ?: profile.promptVersion
        CreativePersonaHistoryStorage.archive(db.openHelper.writableDatabase, profileId, version)
    }

    suspend fun createProfile(
        name: String,
        workTitle: String,
        workType: String,
        sourceFileName: String?,
        text: String
    ): Long = withContext(Dispatchers.IO) {
        require(name.isNotBlank()) { "档案名称不能为空" }
        require(workTitle.isNotBlank()) { "作品标题不能为空" }
        val source = CreativePersonaTextParser.normalize(text)
        require(source.isNotBlank()) { "作品正文不能为空" }
        val chapters = parser.parse(source)
        // Keep the short file/DB publication interval indivisible by caller cancellation. A file
        // is deleted on rollback; it is never deleted after its profile transaction committed.
        withContext(NonCancellable) {
            if (!sourceDir.isDirectory && !sourceDir.mkdirs()) throw IOException("无法创建原文目录")
            val file = File.createTempFile("persona-", ".txt", sourceDir)
            try {
                StorageFileSafety.retainForProcess(file)
                file.writeText(source, Charsets.UTF_8)
                db.withTransaction {
                    val id = dao.insertProfile(CreativePersonaProfile(
                        name = name.trim(), workTitle = workTitle.trim(), workType = workType,
                        sourceFileName = sourceFileName, sourceContentRef = file.name,
                        wordCount = CreativePersonaTextParser.countContent(source), chapterCount = chapters.size
                    ))
                    var sceneIndex = 0
                    for (chapter in chapters) {
                        val chapterId = dao.insertChapter(CreativePersonaChapter(
                            profileId = id, chapterIndex = chapter.chapterIndex, title = chapter.title,
                            startOffset = chapter.startOffset, endOffset = chapter.endOffset,
                            wordCount = chapter.wordCount
                        ))
                        dao.insertScenes(chapter.scenes.map { range ->
                            CreativePersonaScene(
                                profileId = id, chapterId = chapterId, sceneIndex = sceneIndex++,
                                startOffset = range.startOffset, endOffset = range.endOffset,
                                wordCount = range.wordCount
                            )
                        })
                    }
                    id
                }
            } catch (failure: Throwable) {
                file.delete()
                throw failure
            }
        }
    }

    suspend fun renameProfile(id: Long, name: String) {
        require(name.isNotBlank()) { "档案名称不能为空" }
        // Update only the name: a concurrent analysis must not lose its generation/progress.
        dao.renameProfile(id, name.trim(), System.currentTimeMillis())
    }

    suspend fun deleteProfile(id: Long) = withContext(Dispatchers.IO + NonCancellable) {
        db.withTransaction {
            val profile = dao.getProfile(id) ?: return@withTransaction
            profile.sourceContentRef?.let { ref ->
                if (!sourceDir.isDirectory && !sourceDir.mkdirs()) throw IOException("无法创建原文待删记录目录")
                val file = sourceFile(ref)
                val marker = sourceFile("$PENDING_DELETE_PREFIX${file.name}")
                // Persist the only source reference before its owning row can disappear.
                StorageFileSafety.retainForProcess(marker)
                java.io.FileOutputStream(marker).use { output ->
                    output.write(ref.toByteArray(Charsets.UTF_8))
                    output.fd.sync()
                }
            }
            dao.deleteProfile(id)
        }
        // A caller may wrap deletion in a larger transaction which can still roll back.
        if (!db.inTransaction()) cleanupPendingSourceDeletes()
    }

    /** Retry only recorded deletions; ordinary unreferenced files are never scanned/deleted. */
    suspend fun cleanupPendingSourceDeletes(): Unit = withContext(Dispatchers.IO + NonCancellable) {
        if (!sourceDir.exists() || db.inTransaction()) return@withContext
        val markers = sourceDir.listFiles { _, name -> name.startsWith(PENDING_DELETE_PREFIX) }
            ?: throw IOException("无法读取待删原文记录")
        var failure: IOException? = null
        for (candidate in markers) {
            try {
                db.withTransaction {
                    val marker = sourceFile(candidate.name)
                    if (!marker.exists()) return@withTransaction
                    val ref = marker.readText(Charsets.UTF_8)
                    val file = sourceFile(ref)
                    if (marker.name != "$PENDING_DELETE_PREFIX${file.name}") throw IOException("待删原文记录无效")
                    // A marker can outlive a rolled-back delete. Never remove a live source.
                    if (dao.getProfiles().any { it.sourceContentRef == ref }) return@withTransaction
                    if (file.exists() && !file.delete()) throw IOException("档案已删除，但原文文件清理失败，将在下次启动时重试")
                    if (!marker.delete() && marker.exists()) throw IOException("待删原文记录清理失败")
                }
            } catch (error: IOException) {
                if (failure == null) failure = error
            }
        }
        failure?.let { throw it }
    }

    /** Reads the exact stored string; never re-normalizes or re-parses it. */
    suspend fun readSource(profileId: Long): String = withContext(Dispatchers.IO) {
        val profile = dao.getProfile(profileId) ?: throw IOException("档案不存在")
        readSource(profile)
    }

    private fun readSource(profile: CreativePersonaProfile): String {
        val ref = profile.sourceContentRef ?: throw IOException("档案未保存原文")
        val file = sourceFile(ref)
        if (!file.isFile) throw IOException("原文文件不存在，请重新导入作品")
        return file.readText(Charsets.UTF_8)
    }

    private fun sourceFile(ref: String): File {
        val root = sourceDir.canonicalFile
        val file = File(root, ref).canonicalFile
        if (ref.isBlank() || File(ref).name != ref || file.parentFile != root) {
            throw IOException("原文文件引用无效")
        }
        return file
    }

    suspend fun editWritingPersona(profileId: Long, text: String, expectedRawResult: String) = db.withTransaction {
        require(text.isNotBlank()) { "人格正文不能为空" }
        requireEditable(profileId)
        val analysis = requireNotNull(dao.getAnalysis(profileId)) { "当前没有人格正文" }
        require(analysis.rawResultJson == expectedRawResult) { "报告已更新，请重新打开编辑，当前修改不会覆盖新报告" }
        val value = requireNotNull(CreativePersonaWritingPersona.read(analysis.rawResultJson)) { "请先提炼创作人格" }
        archiveCurrent(profileId)
        dao.updateAnalysis(analysis.copy(rawResultJson = CreativePersonaWritingPersona.put(
            analysis.rawResultJson, value.copy(editedText = text.trim()))))
    }

    suspend fun restoreWritingPersona(profileId: Long, expectedRawResult: String) = db.withTransaction {
        requireEditable(profileId)
        val analysis = requireNotNull(dao.getAnalysis(profileId)) { "当前没有人格正文" }
        require(analysis.rawResultJson == expectedRawResult) { "报告已更新，请重新打开后恢复" }
        val value = requireNotNull(CreativePersonaWritingPersona.read(analysis.rawResultJson)) { "人格原稿不存在" }
        if (value.editedText == null) return@withTransaction
        archiveCurrent(profileId)
        dao.updateAnalysis(analysis.copy(rawResultJson = CreativePersonaWritingPersona.put(
            analysis.rawResultJson, value.copy(editedText = null))))
    }

    private suspend fun requireEditable(profileId: Long) {
        val profile = requireNotNull(dao.getProfile(profileId)) { "档案已被删除" }
        require(profile.status !in PERSONA_RUNNING_STATES) { "任务正在进行，请先暂停再编辑人格" }
    }

    companion object {
        private const val PENDING_DELETE_PREFIX = ".pending-delete-"
    }
}
