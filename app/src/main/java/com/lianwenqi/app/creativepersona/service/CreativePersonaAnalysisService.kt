package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.creativepersona.prompt.CreativePersonaScenePrompt
import kotlinx.coroutines.CancellationException

/** Source -> scene notes -> chapter notes -> writing persona, with prose saved after every request. */
class CreativePersonaAnalysisService(
    private val store: CreativePersonaProcessingStore,
    private val model: CreativePersonaModelService,
    private val modelName: suspend (Long) -> String = { it.toString() }
) {
    suspend fun run(profileId: Long, generation: Long) {
        var standalone = false
        try {
            store.assertCurrent(profileId, generation)
            standalone = store.checkpoint(profileId, PERSONA_WRITING_TASK_KEY) != null
            if (standalone) composeExisting(profileId, generation) else analyze(profileId, generation)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            store.stage(profileId, generation, "FAILED",
                if (standalone) "创作人格提炼中断，可继续" else "分析中断，可从已完成素材继续",
                store.snapshot(profileId)?.profile?.progress ?: 0,
                error.message?.take(300) ?: "生成中断，已保留已完成内容")
        }
    }

    private suspend fun composeExisting(id: Long, generation: Long) {
        val details = requireNotNull(store.snapshot(id)) { "档案已不存在" }
        val profile = requireNotNull(details.profile)
        val report = requireNotNull(details.analysis) { "请先完成作品分析" }
        val workModel = requireNotNull(profile.analysisModelId) { "未选择人格提炼模型" }
        val value = CreativePersonaWritingCompiler(store, model).compile(id, generation, workModel,
            listOf(CreativePersonaWritingPersona.material(details)))
        store.publish(id, generation, value, modelName(workModel), report.rawResultJson)
    }

    private suspend fun analyze(id: Long, generation: Long) {
        val initial = requireNotNull(store.snapshot(id)) { "档案已不存在" }
        val profile = requireNotNull(initial.profile)
        val sceneModel = requireNotNull(profile.sceneAnalysisModelId) { "未选择场景分析模型" }
        val workModel = requireNotNull(profile.analysisModelId) { "未选择人格提炼模型" }
        val source = store.source(id)
        val scenes = initial.scenes.sortedBy { it.sceneIndex }
        require(scenes.isNotEmpty()) { "作品没有可分析场景，请重新导入" }
        val sceneNotes = linkedMapOf<Long, String>()
        val failures = mutableListOf<String>()
        val summary = CreativePersonaSummary(store, model)
        for (scene in scenes) {
            store.assertCurrent(id, generation)
            if (scene.status == "COMPLETED" && scene.summary.isNotBlank()) {
                sceneNotes[scene.id] = scene.summary
                continue
            }
            store.stage(id, generation, "ANALYZING_SCENES", "提炼场景素材 ${sceneNotes.size}/${scenes.size}", 65 * sceneNotes.size / scenes.size)
            store.saveScene(id, generation, scene.copy(status = "ANALYZING", errorMessage = ""))
            try {
                require(scene.startOffset >= 0 && scene.endOffset <= source.length && scene.startOffset < scene.endOffset) { "场景原文位置无效" }
                val prefix = "作品：${profile.workTitle}。以下是原文素材：\n\n"
                val pieces = model.contextBudget(sceneModel).split(source.substring(scene.startOffset, scene.endOffset),
                    CreativePersonaScenePrompt.SYSTEM, prefix)
                val notes = pieces.mapIndexed { index, piece ->
                    val key = "scene:${scene.id}:part:$index"
                    val content = prefix + piece
                    val fingerprint = model.checkpointFingerprint(sceneModel, CreativePersonaScenePrompt.SYSTEM, key, listOf(content))
                    personaTextCheckpoint(store, id, generation, key, fingerprint) { model.analyzeScene(sceneModel, content) }
                }
                val note = if (notes.size == 1) notes.single() else summary.summarize(id, generation, workModel, "scene:${scene.id}:merge", notes)
                store.saveScene(id, generation, scene.copy(summary = note, status = "COMPLETED", analysisJson = "", errorMessage = ""))
                sceneNotes[scene.id] = note
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                val message = error.message?.take(250) ?: "本场景素材提炼失败"
                store.saveScene(id, generation, scene.copy(status = "FAILED", errorMessage = message))
                failures += "场景 ${scene.sceneIndex + 1}：$message"
            }
        }
        if (failures.isNotEmpty()) {
            store.stage(id, generation, "FAILED", "场景素材 ${sceneNotes.size}/${scenes.size}", 65 * sceneNotes.size / scenes.size,
                "${failures.size} 个场景未完成；继续时保留成功素材。${failures.first()}")
            return
        }
        val chapters = initial.chapters.sortedBy { it.chapterIndex }
        val chapterNotes = chapters.mapIndexedNotNull { index, chapter ->
            store.stage(id, generation, "ANALYZING_WORK", "整理章节素材 ${index + 1}/${chapters.size}", 66 + 25 * index / chapters.size.coerceAtLeast(1))
            val notes = scenes.filter { it.chapterId == chapter.id }.map { sceneNotes.getValue(it.id) }
            if (notes.isEmpty()) null else {
                val note = summary.summarize(id, generation, workModel, "chapter:${chapter.id}", notes)
                store.saveChapter(id, generation, chapter.copy(summary = note, status = "COMPLETED"))
                "${chapter.title}\n$note"
            }
        }.ifEmpty { sceneNotes.values.toList() }
        val value = CreativePersonaWritingCompiler(store, model).compile(id, generation, workModel, chapterNotes)
        store.publish(id, generation, value, modelName(workModel), initial.analysis?.rawResultJson)
    }
}
