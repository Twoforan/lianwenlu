package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.creativepersona.data.CreativePersonaScene
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaExplorationPrompt
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaScenePrompt
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/** Safe scene notes -> chapter notes -> saved exploration -> enabled claims -> published role. */
class CreativePersonaAnalysisService(
    private val store: CreativePersonaProcessingStore,
    private val model: CreativePersonaModelService,
    private val modelName: suspend (Long) -> String = { it.toString() },
    private val targetChars: suspend () -> Int? = { 2250 }
) {
    suspend fun run(profileId: Long, generation: Long) {
        try {
            store.assertCurrent(profileId, generation)
            if (store.checkpoint(profileId, PERSONA_WRITING_TASK_KEY) != null) composeExisting(profileId, generation)
            else analyze(profileId, generation, store.checkpoint(profileId, PERSONA_REBUILD_TASK_KEY)?.isNotBlank() == true)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (paused: PauseAnalysis) {
            val writingFailure = store.checkpoint(profileId, PERSONA_WRITING_TASK_KEY) != null ||
                store.snapshot(profileId)?.analysis?.let { PersonaDocuments.read(it.rawResultJson)?.roleInvalidated } == true
            store.stage(profileId, generation, "PAUSED", if (writingFailure) "创作人格提炼未完成，可单独重新提炼" else "分析已暂停，已保留成功素材", progress(profileId), paused.reason.message.orEmpty())
        } catch (failure: PersonaModelFailure) {
            val paused = failure.pauseImmediately || failure.kind == PersonaModelErrorKind.NETWORK
            val writingFailure = store.checkpoint(profileId, PERSONA_WRITING_TASK_KEY) != null ||
                store.snapshot(profileId)?.analysis?.let { PersonaDocuments.read(it.rawResultJson)?.roleInvalidated } == true
            store.stage(profileId, generation, if (paused) "PAUSED" else "FAILED",
                if (writingFailure) "创作人格提炼未完成，可单独重新提炼" else if (paused) "分析已暂停，请检查模型或稍后继续" else "生成中断，可从已完成阶段继续", progress(profileId), failure.message.orEmpty())
        } catch (_: Exception) {
            // Storage/parser exception messages may contain source paths or supplier bodies.
            val writingFailure = store.checkpoint(profileId, PERSONA_WRITING_TASK_KEY) != null ||
                store.snapshot(profileId)?.analysis?.let { PersonaDocuments.read(it.rawResultJson)?.roleInvalidated } == true
            store.stage(profileId, generation, "FAILED",
                if (writingFailure) "创作人格提炼未完成，可单独重新提炼" else "生成中断，可从已完成阶段继续",
                progress(profileId), "本次处理或保存未完成，请检查本机存储与作品索引；已保存报告和成功素材仍保留")
        }
    }

    private suspend fun progress(id: Long): Int = store.snapshot(id)?.profile?.progress ?: 0

    private suspend fun composeExisting(id: Long, generation: Long) {
        val details = requireNotNull(store.snapshot(id)) { "档案已不存在" }
        val profile = requireNotNull(details.profile)
        val report = requireNotNull(details.analysis) { "请先完成作品分析" }
        val workModel = requireNotNull(profile.analysisModelId)
        val settings = PersonaAnalysisInputs.decode(store.checkpoint(id, PersonaAnalysisInputs.KEY))
        val document = PersonaDocuments.read(report.rawResultJson)
        if (settings.mode == PersonaAnalysisInputMode.CONFIRMED_SUMMARY) {
            val stamp = store.checkpoint(id, PersonaAnalysisInputs.REPORT_STAMP_KEY)
            val allowed = "${settings.mode.name}\n${PersonaAnalysisInputs.settingsHash(settings)}\n${PersonaDocuments.hash(document?.originalReport.orEmpty())}"
            if (document == null || stamp != allowed) {
                store.stage(id, generation, "PAUSED", "请先用已确认摘要重新分析", 96,
                    "仅确认摘要模式不会重新发送旧笔记、旧报告或旧人格素材；请补充概要并补做分析")
                return
            }
        }
        val approvedMaterial = document?.compilationMaterial() ?: CreativePersonaWritingPersona.material(details)
        val material = stripMetadata(PersonaAnalysisInputs.safeNotes(approvedMaterial), details)
        if (material.isBlank()) {
            store.stage(id, generation, "PAUSED", "报告已保留，请采纳观点或补充安全概要", 96,
                "当前没有可编译的已启用安全观点")
            return
        }
        compileAndPublish(id, generation, workModel, material, document, report.rawResultJson)
    }

    private suspend fun analyze(id: Long, generation: Long, rebuildExisting: Boolean = false) {
        val initial = requireNotNull(store.snapshot(id)) { "档案已不存在" }
        val profile = requireNotNull(initial.profile)
        val workModel = requireNotNull(profile.analysisModelId)
        val sceneModel = if (rebuildExisting) profile.sceneAnalysisModelId ?: workModel else requireNotNull(profile.sceneAnalysisModelId)
        val settings = PersonaAnalysisInputs.decode(store.checkpoint(id, PersonaAnalysisInputs.KEY))
        // Summary-only mode does not even load the source file for a request.
        val source = if (rebuildExisting || settings.mode == PersonaAnalysisInputMode.CONFIRMED_SUMMARY) "" else store.source(id)
        val scenes = initial.scenes.sortedBy { it.sceneIndex }
        require(scenes.isNotEmpty()) { "作品没有可分析场景" }
        val sceneNotes = linkedMapOf<Long, String>()
        val processedScenes = mutableListOf<CreativePersonaScene>()
        val summary = CreativePersonaSummary(store, model)
        val circuit = NetworkCircuit()
        for ((index, scene) in scenes.withIndex()) {
            store.assertCurrent(id, generation)
            store.stage(id, generation, "ANALYZING_SCENES", "整理场景 ${index + 1}/${scenes.size}", 65 * index / scenes.size)
            if (rebuildExisting) {
                val metadata = runCatching { json.decodeFromString<PersonaSceneProcessing>(scene.analysisJson) }.getOrNull()
                val confirmedPreview = if (settings.mode == PersonaAnalysisInputMode.CONFIRMED_SUMMARY)
                    PersonaAnalysisInputs.preview(scene, "", settings) else null
                val permitted = confirmedPreview == null || (metadata != null && metadata.mode == settings.mode && metadata.inputHash == confirmedPreview.inputHash)
                val safe = if (permitted) stripMetadata(PersonaAnalysisInputs.safeNotes(scene.summary), initial) else ""
                val retained = if (safe.isBlank()) scene.copy(summary = "", status = if (!permitted) "WAITING_INPUT" else scene.status)
                    else scene.copy(summary = safe, status = if (scene.status == "COMPLETED") "COMPLETED" else "PARTIAL")
                processedScenes += retained
                if (safe.isNotBlank()) sceneNotes[scene.id] = "[S${scene.id}]\n$safe"
                continue
            }
            val preview = try { PersonaAnalysisInputs.preview(scene, source, settings) } catch (_: IllegalArgumentException) {
                val failed = scene.copy(status = "FAILED", errorMessage = "场景原文位置无效，未发送；请检查导入索引", summary = "", analysisJson = "")
                store.saveScene(id, generation, failed); processedScenes += failed
                continue
            }
            if (preview.waitingForSummary) {
                val waiting = scene.copy(summary = "", status = "WAITING_INPUT", errorMessage = "没有可发送的安全素材，请补充非露骨概要",
                    analysisJson = json.encodeToString(PersonaSceneProcessing(inputHash = preview.inputHash, mode = settings.mode,
                        omittedParagraphs = preview.omittedParagraphs, sourceSpans = preview.spans)))
                store.saveScene(id, generation, waiting); processedScenes += waiting
                continue
            }
            val result = processScene(id, generation, sceneModel, workModel, scene, preview, summary, circuit)
            processedScenes += result
            if (result.summary.isNotBlank()) sceneNotes[scene.id] = "[S${scene.id}]\n${result.summary}"
        }
        val coverage = PersonaCoverage.from(processedScenes)
        if (sceneNotes.isEmpty()) {
            store.stage(id, generation, if (coverage.failed > 0) "FAILED" else "PAUSED", "没有可用素材，旧报告与正文已保留", 65,
                "${coverage.label}。请补充非露骨概要、检查模型配置或稍后补做；不会凭空生成画像")
            return
        }
        val chapterNotes = mutableListOf<String>()
        val chapters = initial.chapters.sortedBy { it.chapterIndex }
        for ((index, chapter) in chapters.withIndex()) {
            store.assertCurrent(id, generation)
            store.stage(id, generation, "ANALYZING_WORK", "整理章节 ${index + 1}/${chapters.size}", 66 + 22 * index / chapters.size.coerceAtLeast(1))
            val notes = scenes.filter { it.chapterId == chapter.id }.mapNotNull { sceneNotes[it.id] }
            if (notes.isEmpty()) {
                store.saveChapter(id, generation, chapter.copy(summary = null, status = "FAILED"))
                continue
            }
            val note = try {
                summary.summarize(id, generation, workModel, "chapter:${chapter.id}", notes)
            } catch (failure: PersonaModelFailure) {
                if (failure.pauseImmediately) throw PauseAnalysis(failure)
                if (failure.kind == PersonaModelErrorKind.NETWORK) circuit.failure(failure)
                // No second request with refused input. Preserve the actual safe scene notes.
                store.saveChapter(id, generation, chapter.copy(summary = notes.joinToString("\n\n"), status = "PARTIAL"))
                chapterNotes += notes
                continue
            }
            circuit.success()
            val partial = processedScenes.any { it.chapterId == chapter.id && it.status != "COMPLETED" }
            store.saveChapter(id, generation, chapter.copy(summary = note, status = if (partial) "PARTIAL" else "COMPLETED"))
            chapterNotes += "[C${chapter.id}]\n$note"
        }
        val notes = chapterNotes.ifEmpty { sceneNotes.values.toList() }
        store.stage(id, generation, "ANALYZING_WORK", "探索创作人格（${coverage.usable}/${coverage.total} 个场景可用）", 90)
        val system = CreativePersonaExplorationPrompt.SYSTEM
        val budget = model.contextBudget(workModel)
        val prefix = "${if (coverage.hasGaps) "这是局部画像，只解释已提供素材。" else "以下为本部作品已整理素材。"}\n${coverage.label}\n\n"
        var material = notes.joinToString("\n\n---\n\n")
        if (budget.shouldCompress(system, prefix + material)) material = summary.summarize(id, generation, workModel, "exploration-material", notes)
        repeat(2) { attempt ->
            if (!budget.fits(system, prefix + material)) material = summary.summarize(id, generation, workModel,
                "exploration-material:compact:$attempt", listOf(material))
        }
        val key = "exploration:v1"
        val content = prefix + material
        val fingerprint = model.checkpointFingerprint(workModel, system, key, listOf(content), settings.mode.name,
            PersonaDocuments.hash(sceneNotes.values.joinToString("\u0000")))
        val report = personaTextCheckpoint(store, id, generation, key, fingerprint,
            refusalIdentity = PersonaDocuments.hash(content)) { model.explore(workModel, content) }
        val previousDocument = PersonaDocuments.read(initial.analysis?.rawResultJson.orEmpty())
        val document = PersonaAnalysisDocument(revision = (previousDocument?.revision ?: 0) + 1, originalReport = report,
            insights = PersonaDocuments.parse(report, processedScenes.filter { it.summary.isNotBlank() }), coverage = coverage,
            roleInvalidated = true, roleSourceRevision = previousDocument?.roleSourceRevision ?: 0)
        val reportStamp = if (settings.mode == PersonaAnalysisInputMode.CONFIRMED_SUMMARY)
            "${settings.mode.name}\n${PersonaAnalysisInputs.settingsHash(settings)}\n${PersonaDocuments.hash(report)}" else null
        val raw = store.saveReport(id, generation, document, initial.analysis?.rawResultJson, reportStamp)
        // saveReport persists report, provenance and any low-coverage terminal state atomically.
        if (coverage.usable * 2 < coverage.total && CreativePersonaWritingPersona.currentText(initial.analysis?.rawResultJson.orEmpty()) != null) {
            return
        }
        store.saveCheckpoint(id, generation, PERSONA_WRITING_TASK_KEY, "compose-report")
        val enabled = stripMetadata(PersonaAnalysisInputs.safeNotes(document.compilationMaterial()), initial)
        if (enabled.isBlank()) {
            store.stage(id, generation, "COMPLETED", "报告已保存，请先采纳或补写观点", 100)
            return
        }
        compileAndPublish(id, generation, workModel, enabled, document, raw)
    }

    private suspend fun processScene(
        id: Long, generation: Long, sceneModel: Long, workModel: Long, scene: CreativePersonaScene,
        preview: PersonaAnalysisInputPreview, summary: CreativePersonaSummary, circuit: NetworkCircuit
    ): CreativePersonaScene {
        val parts = mutableListOf<PersonaScenePart>()
        val notes = mutableListOf<String>()
        val prefix = "[S${scene.id} C${scene.chapterId}] 以下是本场景已许可的安全资料：\n\n"
        val budget = model.contextBudget(sceneModel)
        val pieces = budget.split(preview.text, CreativePersonaScenePrompt.SYSTEM, prefix + "[P000000]\n")
        var offset = 0
        suspend fun extract(piece: String, key: String, partLabel: String, start: Int, depth: Int) {
            store.assertCurrent(id, generation)
            val content = prefix + "[$partLabel]\n" + piece
            val fingerprint = model.checkpointFingerprint(sceneModel, CreativePersonaScenePrompt.SYSTEM, key,
                listOf(content, start.toString(), (start + piece.length).toString()), preview.mode.name, preview.inputHash)
            val outcome = personaNoteCheckpoint(store, id, generation, key, fingerprint,
                refusalIdentity = PersonaDocuments.hash("${preview.mode.name}\u0000$content")) { model.analyzeScene(sceneModel, content) }
            if (outcome.errorKind == PersonaModelErrorKind.CONTEXT.name && depth < 2 && piece.length >= 256) {
                val middle = personaSafeMiddle(piece)
                extract(piece.substring(0, middle), "$key:smaller:0", "$partLabel.0", start, depth + 1)
                extract(piece.substring(middle), "$key:smaller:1", "$partLabel.1", start + middle, depth + 1)
                return
            }
            val exactSource = preview.mode == PersonaAnalysisInputMode.AUTO_ABSTRACT && preview.omittedParagraphs == 0 && !preview.hasSupplement
            parts += PersonaScenePart(key, if (exactSource) scene.startOffset + start else -1,
                if (exactSource) scene.startOffset + start + piece.length else -1, fingerprint,
                outcome.status, outcome.errorKind, outcome.retryable)
            if (outcome.text.isNotBlank()) notes += outcome.text
            val kind = runCatching { PersonaModelErrorKind.valueOf(outcome.errorKind) }.getOrNull()
            if (kind == PersonaModelErrorKind.NETWORK) circuit.failure(PersonaModelFailure(kind, outcome.attempts))
            else {
                circuit.success()
                if (kind == PersonaModelErrorKind.CONFIGURATION || kind == PersonaModelErrorKind.RATE_LIMIT)
                    throw PauseAnalysis(PersonaModelFailure(kind, outcome.attempts))
            }
        }
        fun sceneResult(merged: String = notes.joinToString("\n\n")): CreativePersonaScene {
            val status = when {
                merged.isNotBlank() && parts.all { it.status == "COMPLETED" } && parts.size >= pieces.size && preview.omittedParagraphs == 0 -> "COMPLETED"
                merged.isNotBlank() -> "PARTIAL"
                parts.any { it.retryable } -> "FAILED"
                parts.any { it.status == "RESTRICTED" } -> "RESTRICTED"
                else -> "FAILED"
            }
            val message = when (status) {
                "COMPLETED" -> ""
                "PARTIAL" -> "部分素材可用，已保留安全笔记与缺口；明确拒绝部分不会原样重发"
                "RESTRICTED" -> "本场景受限，未原样重发；可补充非露骨概要"
                else -> "本场景暂未取得可用素材，可稍后补做"
            }
            return scene.copy(summary = merged, status = status, errorMessage = message,
                analysisJson = json.encodeToString(PersonaSceneProcessing(inputHash = preview.inputHash, mode = preview.mode,
                    omittedParagraphs = preview.omittedParagraphs, parts = parts, sourceSpans = preview.spans)))
        }
        try {
            store.saveScene(id, generation, scene.copy(status = "ANALYZING", summary = "", errorMessage = ""))
            for ((index, piece) in pieces.withIndex()) {
                extract(piece, "scene:${scene.id}:part:$index", "P$index", offset, 0)
                offset += piece.length
                // Preserve partial coverage as soon as each logical fragment is resolved.
                store.saveScene(id, generation, sceneResult())
            }
            val merged = if (notes.size > 1) try {
                summary.summarize(id, generation, workModel, "scene:${scene.id}:merge", notes)
            } catch (failure: PersonaModelFailure) {
                if (failure.pauseImmediately) throw PauseAnalysis(failure)
                if (failure.kind == PersonaModelErrorKind.NETWORK) circuit.failure(failure)
                notes.joinToString("\n\n")
            } else notes.singleOrNull().orEmpty()
            return sceneResult(merged).also { store.saveScene(id, generation, it) }
        } catch (paused: PauseAnalysis) {
            store.saveScene(id, generation, sceneResult())
            throw paused
        }
    }

    private suspend fun compileAndPublish(
        id: Long, generation: Long, modelId: Long, material: String, document: PersonaAnalysisDocument?, expectedRaw: String
    ) {
        try {
            val value = CreativePersonaWritingCompiler(store, model).compile(id, generation, modelId, listOf(material), targetChars())
                .copy(sourceRevision = document?.revision ?: 0, enabledFingerprint = document?.enabledFingerprint().orEmpty())
            store.publish(id, generation, value, modelName(modelId), expectedRaw, completionNote = if (document?.coverage?.hasGaps == true)
                "局部画像与最终创作人格已完成；${document.coverage.label}" else "探索报告与最终创作人格已完成")
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: PersonaModelFailure) {
            store.recordRoleFailure(id, generation, expectedRaw, failure.message.orEmpty(), failure.partialText.takeIf(String::isNotBlank))
            throw failure
        } catch (error: Exception) {
            store.recordRoleFailure(id, generation, expectedRaw, "最终创作人格未完成保存，报告与旧正文已保留，可单独重新提炼")
            throw error
        }
    }

    private fun stripMetadata(text: String, details: com.lianwenqi.app.creativepersona.data.CreativePersonaDetails): String {
        val profile = details.profile ?: return text
        return (listOf(profile.workTitle, profile.sourceFileName.orEmpty(), profile.name) + details.chapters.map { it.title })
            .filter(String::isNotBlank).distinct().fold(text) { value, title -> value.replace(title, "〔本机名称〕") }
    }

    private class PauseAnalysis(val reason: PersonaModelFailure) : IllegalStateException()
    private class NetworkCircuit {
        private var failures = 0
        fun success() { failures = 0 }
        fun failure(reason: PersonaModelFailure) { if (++failures >= 2) throw PauseAnalysis(reason) }
    }
    companion object { private val json = Json { encodeDefaults = true } }
}
