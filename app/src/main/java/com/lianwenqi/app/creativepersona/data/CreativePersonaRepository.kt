package com.lianwenqi.app.creativepersona.data

import androidx.room.withTransaction
import com.lianwenqi.app.creativepersona.service.CreativePersonaWritingPersona
import com.lianwenqi.app.creativepersona.service.PersonaDocuments
import com.lianwenqi.app.creativepersona.service.PersonaAnalysisDocument
import com.lianwenqi.app.creativepersona.service.PersonaInsight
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
    fun observeDetails(id: Long): Flow<CreativePersonaDetails> = combine(dao.observeDetailsSnapshot(id), dao.observeHistory(id)) { snapshot, history ->
        detailsFrom(snapshot, id).also { it.history = if (it.profile == null) emptyList() else history }
    }

    suspend fun snapshot(id: Long): CreativePersonaDetails? = db.withTransaction {
        dao.getDetailsSnapshot(id)?.let { detailsFrom(it, id) }
    }

    private suspend fun detailsFrom(snapshot: CreativePersonaDetailsSnapshot?, id: Long): CreativePersonaDetails =
        if (snapshot == null) CreativePersonaDetails() else CreativePersonaDetails(
            profile = snapshot.profile,
            chapters = snapshot.chapters.sortedWith(compareBy({ it.chapterIndex }, { it.id })),
            scenes = snapshot.scenes.sortedWith(compareBy({ it.sceneIndex }, { it.id })),
            analysis = readAnalysis(id), traits = snapshot.traits.sortedBy { it.id }, rules = snapshot.rules.sortedBy { it.id },
            evidence = snapshot.evidence.sortedWith(compareBy({ it.startOffset }, { it.id })),
            characters = snapshot.characters.sortedBy { it.id }
        )

    suspend fun readAnalysis(profileId: Long): CreativePersonaAnalysis? = db.withTransaction {
        val metadata = dao.getAnalysisMetadata(profileId) ?: return@withTransaction null
        val sql = db.openHelper.writableDatabase
        fun text(column: String) = CreativePersonaHistoryStorage.readText(sql, "creative_persona_analysis", column, "id", metadata.id)
        metadata.copy(profileSummary = text("profileSummary"), dimensionsJson = text("dimensionsJson"),
            motifsJson = text("motifsJson"), contradictionsJson = text("contradictionsJson"), emotionalTone = text("emotionalTone"),
            limitationsJson = text("limitationsJson"), uncertaintiesJson = text("uncertaintiesJson"), rawResultJson = text("rawResultJson"))
    }

    suspend fun readCheckpoint(profileId: Long, key: String): String? = db.withTransaction {
        val sql = db.openHelper.writableDatabase
        val rowId = sql.query("SELECT rowid FROM creative_persona_checkpoint WHERE profileId = ? AND `key` = ?",
            arrayOf(profileId, key)).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }
            ?: return@withTransaction null
        CreativePersonaHistoryStorage.readText(sql, "creative_persona_checkpoint", "contentJson", "rowid", rowId)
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
            db.aiModelDao().getAll().filter { it.creativePersonaProfileId == id }.forEach {
                db.aiModelDao().update(it.copy(creativePersonaProfileId = null))
            }
            db.aiModelDao().clearCreativePersona(id)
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
        val analysis = requireNotNull(readAnalysis(profileId)) { "当前没有人格正文" }
        require(analysis.rawResultJson == expectedRawResult) { "报告已更新，请重新打开编辑，当前修改不会覆盖新报告" }
        val value = requireNotNull(CreativePersonaWritingPersona.read(analysis.rawResultJson)) { "请先提炼创作人格" }
        archiveCurrent(profileId)
        val document = PersonaDocuments.read(analysis.rawResultJson)
        val role = value.copy(editedText = text.trim(), draft = false,
            sourceRevision = document?.revision ?: value.sourceRevision,
            enabledFingerprint = document?.enabledFingerprint() ?: value.enabledFingerprint)
        var raw = CreativePersonaWritingPersona.put(analysis.rawResultJson, role)
        if (document != null) raw = PersonaDocuments.put(raw, document.copy(
            roleInvalidated = false, roleSourceRevision = document.revision, roleCandidate = null, roleCandidateIsDraft = false, roleError = ""))
        dao.updateAnalysis(analysis.copy(rawResultJson = raw))
    }

    suspend fun restoreWritingPersona(profileId: Long, expectedRawResult: String) = db.withTransaction {
        requireEditable(profileId)
        val analysis = requireNotNull(readAnalysis(profileId)) { "当前没有人格正文" }
        require(analysis.rawResultJson == expectedRawResult) { "报告已更新，请重新打开后恢复" }
        val value = requireNotNull(CreativePersonaWritingPersona.read(analysis.rawResultJson)) { "人格原稿不存在" }
        val document = PersonaDocuments.read(analysis.rawResultJson)
        if (value.editedText == null && document?.roleInvalidated != true) return@withTransaction
        archiveCurrent(profileId)
        var raw = CreativePersonaWritingPersona.put(analysis.rawResultJson, value.copy(editedText = null, draft = false,
            sourceRevision = document?.revision ?: value.sourceRevision,
            enabledFingerprint = document?.enabledFingerprint() ?: value.enabledFingerprint))
        if (document != null) raw = PersonaDocuments.put(raw, document.copy(
            roleInvalidated = false, roleSourceRevision = document.revision, roleCandidate = null, roleCandidateIsDraft = false, roleError = ""))
        dao.updateAnalysis(analysis.copy(rawResultJson = raw))
    }

    /** Edits compare the exact revision seen by the editor. Late model responses cannot replace it. */
    suspend fun editInsight(
        profileId: Long, insightId: String, text: String? = null,
        enabled: Boolean? = null, removed: Boolean? = null, expectedRawResult: String
    ) = changeDocument(profileId, expectedRawResult) { document ->
        require(document.insights.any { it.id == insightId }) { "观点已不存在，请重新打开" }
        require(text == null || text.isNotBlank()) { "观点内容不能为空" }
        document.copy(insights = document.insights.map {
            if (it.id == insightId) it.copy(editedText = text?.trim() ?: it.editedText,
                enabled = enabled ?: it.enabled, removed = removed ?: it.removed) else it
        })
    }

    suspend fun addInsight(profileId: Long, category: String, title: String, text: String, expectedRawResult: String) =
        changeDocument(profileId, expectedRawResult) { document ->
            require(title.isNotBlank() && text.isNotBlank()) { "请填写观点标题和内容" }
            document.copy(insights = document.insights + PersonaInsight(
                id = java.util.UUID.randomUUID().toString(),
                category = category.takeIf { it in PersonaDocuments.categoryNames } ?: "OTHER",
                title = title.trim(), originalText = "", editedText = text.trim(), enabled = true))
        }

    suspend fun restoreInsight(profileId: Long, insightId: String, expectedRawResult: String) =
        changeDocument(profileId, expectedRawResult) { document ->
            require(document.insights.any { it.id == insightId }) { "观点已不存在" }
            document.copy(insights = document.insights.map {
                if (it.id == insightId) it.copy(editedText = null, removed = false,
                    enabled = !it.hypothesis) else it
            })
        }

    suspend fun editAnalysisReport(profileId: Long, text: String, expectedRawResult: String) =
        changeDocument(profileId, expectedRawResult) { document ->
            require(text.isNotBlank()) { "分析报告不能为空" }
            // The previous document is archived by changeDocument before saving this replacement.
            val revised = PersonaDocuments.parse(text.trim()).map { section ->
                section.copy(id = java.util.UUID.randomUUID().toString(), originalText = "", editedText = section.text)
            }
            document.copy(editedReport = text.trim(), insights = revised)
        }

    private suspend fun changeDocument(
        profileId: Long, expectedRawResult: String, change: (PersonaAnalysisDocument) -> PersonaAnalysisDocument
    ) = db.withTransaction {
        requireEditable(profileId)
        val analysis = requireNotNull(readAnalysis(profileId)) { "请先完成作品分析" }
        require(analysis.rawResultJson == expectedRawResult) { "报告已更新，请重新打开；当前编辑未覆盖新版本" }
        val document = PersonaDocuments.read(analysis.rawResultJson) ?: PersonaAnalysisDocument(
            originalReport = analysis.profileSummary,
            insights = PersonaDocuments.parse(analysis.profileSummary),
            coverage = com.lianwenqi.app.creativepersona.service.PersonaCoverage.from(dao.getScenes(profileId)))
        val updated = change(document).copy(revision = document.revision + 1, roleInvalidated = true,
            roleCandidate = null, roleCandidateIsDraft = false, roleError = "观点已变更，请从已启用观点更新最终创作人格，或直接修订正文后保存")
        archiveCurrent(profileId)
        dao.updateAnalysis(analysis.copy(rawResultJson = PersonaDocuments.put(analysis.rawResultJson, updated)))
    }

    /** Updates only the binding column; concurrent key/preset changes are retained. */
    suspend fun bindModels(profileId: Long, modelIds: Set<Long>) = db.withTransaction {
        requireNotNull(dao.getProfile(profileId)) { "档案已被删除" }
        val models = db.aiModelDao().getAll()
        require(modelIds.all { id -> models.any { it.id == id } }) { "所选模型已被删除，请重新选择" }
        models.forEach { model ->
            when {
                model.id in modelIds && model.creativePersonaProfileId != profileId ->
                    db.aiModelDao().setCreativePersona(model.id, profileId)
                model.id !in modelIds && model.creativePersonaProfileId == profileId ->
                    db.aiModelDao().setCreativePersona(model.id, null)
            }
        }
    }

    suspend fun resolveRoleCandidate(profileId: Long, expectedRawResult: String, accept: Boolean) = db.withTransaction {
        requireEditable(profileId)
        val analysis = requireNotNull(readAnalysis(profileId)) { "档案报告已不存在" }
        require(analysis.rawResultJson == expectedRawResult) { "报告已更新，请重新查看候选" }
        val document = requireNotNull(PersonaDocuments.read(analysis.rawResultJson)) { "当前没有候选版本" }
        val candidate = requireNotNull(document.roleCandidate).takeIf(String::isNotBlank) ?: error("候选正文为空")
        archiveCurrent(profileId)
        var raw = analysis.rawResultJson
        if (accept) {
            require(!document.roleCandidateIsDraft) { "候选正文尚未完整，不能直接采用；请重新编译或人工补全正文" }
            require(com.lianwenqi.app.creativepersona.service.PersonaAnalysisInputs.safeNotes(candidate) == candidate) { "候选含需要省略的内容，请人工修订后保存" }
            raw = CreativePersonaWritingPersona.put(raw, com.lianwenqi.app.creativepersona.service.PersonaWritingPersona(
                text = candidate, sourceRevision = document.revision, enabledFingerprint = document.enabledFingerprint()))
        }
        raw = PersonaDocuments.put(raw, document.copy(roleCandidate = null, roleCandidateIsDraft = false,
            roleInvalidated = if (accept) false else document.roleInvalidated,
            roleSourceRevision = if (accept) document.revision else document.roleSourceRevision, roleError = ""))
        dao.updateAnalysis(analysis.copy(rawResultJson = raw))
    }

    suspend fun restoreHistory(profileId: Long, historyId: Long, expectedRawResult: String) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val profile = requireNotNull(dao.getProfile(profileId)) { "档案已被删除" }
            val current = readAnalysis(profileId)
            require(current?.rawResultJson.orEmpty() == expectedRawResult) { "报告已更新，请重新查看后恢复" }
            val history = requireNotNull(getHistory(historyId)) { "历史记录已不存在" }
            require(history.profileId == profileId) { "这条历史记录不属于当前档案" }
            val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            val root = json.parseToJsonElement(history.payloadJson) as? kotlinx.serialization.json.JsonObject
                ?: error("历史记录无法读取，当前内容已保留")
            val rows = root["creative_persona_analysis"] as? kotlinx.serialization.json.JsonArray
            val row = rows?.singleOrNull() as? kotlinx.serialization.json.JsonObject
                ?: error("该版本没有可恢复的报告，当前内容已保留")
            val restored = json.decodeFromJsonElement(CreativePersonaAnalysis.serializer(), row)
            archiveCurrent(profileId)
            dao.deleteAnalysis(profileId)
            dao.insertAnalysis(restored.copy(id = 0, profileId = profileId))
            // Source offsets, checkpoints and model ids are never restored from historical IDs.
            dao.deleteCheckpoint(profileId, "v${com.lianwenqi.app.creativepersona.service.PERSONA_PROMPT_VERSION}:${com.lianwenqi.app.creativepersona.service.PersonaAnalysisInputs.REPORT_STAMP_KEY}")
            dao.deleteCheckpoint(profileId, com.lianwenqi.app.creativepersona.service.PersonaAnalysisInputs.REPORT_STAMP_KEY)
            dao.deleteCheckpoint(profileId, com.lianwenqi.app.creativepersona.service.PERSONA_WRITING_TASK_KEY)
            dao.deleteCheckpoint(profileId, com.lianwenqi.app.creativepersona.service.PERSONA_REBUILD_TASK_KEY)
            dao.updateProfile(profile.copy(generation = profile.generation + 1, status = "COMPLETED",
                analysisStage = "已恢复历史报告与扮演版本", progress = 100, errorMessage = "",
                updatedAt = System.currentTimeMillis()))
        }
    }

    private suspend fun requireEditable(profileId: Long) {
        requireNotNull(dao.getProfile(profileId)) { "档案已被删除" }
    }

    companion object {
        private const val PENDING_DELETE_PREFIX = ".pending-delete-"
    }
}
