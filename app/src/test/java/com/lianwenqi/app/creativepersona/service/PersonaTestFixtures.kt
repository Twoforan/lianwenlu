package com.lianwenqi.app.creativepersona.service

import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ModelEndpoint
import com.lianwenqi.app.creativepersona.data.*
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaExplorationPrompt
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaScenePrompt
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaWorkPrompt
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaWritingPrompt
import com.lianwenqi.app.data.entity.Provider

internal object PersonaFixtures {
    val pieces = listOf("甲选择隐瞒，乙因此离开。", "乙公开真相，却失去职位。", "甲承担损失，乙重新考虑信任。😀")
    val source = "第一章\n${pieces[0]}\n第二章\n${pieces[1]}\n${pieces[2]}"
    val scenes = pieces.mapIndexed { index, text ->
        CreativePersonaScene(id = index + 1L, profileId = 1, chapterId = if (index == 0) 1 else 2,
            sceneIndex = index, startOffset = source.indexOf(text), endOffset = source.indexOf(text) + text.length, wordCount = text.length)
    }
    val endpoint = ModelEndpoint(Provider(name = "fixture", baseUrl = "https://example.invalid"), modelName = "fixture", contextWindow = 131_072)
    const val report = "人格核心\n创作者关注在关系中自保与信任的矛盾。[S1] [S2] [S3]\n\n创作本能\n让短期收益留下可见代价。"
    const val persona = "你关注人在关系中为了自保而隐瞒的选择。你让短期有效的办法逐步损伤信任，转变要经过承担损失才能成立。"
    fun oldReport() = CreativePersonaAnalysis(profileId = 1, profileSummary = "旧报告保留", dimensionsJson = "{}", motifsJson = "[]",
        contradictionsJson = "[]", emotionalTone = "克制", rawResultJson = "{\"legacy\":true}", resultVersion = 2)
}

internal class MemoryPersonaStore : CreativePersonaProcessingStore {
    var profile = CreativePersonaProfile(id = 1, name = "档案", workTitle = "作品", status = "ANALYZING_SCENES",
        generation = 1, sceneAnalysisModelId = 1, analysisModelId = 2, promptVersion = PERSONA_PROMPT_VERSION)
    var sourceText = PersonaFixtures.source
    val scenes = PersonaFixtures.scenes.toMutableList()
    val chapters = mutableListOf(
        CreativePersonaChapter(id = 1, profileId = 1, chapterIndex = 0, title = "第一章", startOffset = 0, endOffset = scenes.first().endOffset, wordCount = 20),
        CreativePersonaChapter(id = 2, profileId = 1, chapterIndex = 1, title = "第二章", startOffset = scenes[1].startOffset, endOffset = sourceText.length, wordCount = 40))
    val checkpoints = linkedMapOf<String, String>()
    val stages = mutableListOf<String>()
    var analysis: CreativePersonaAnalysis? = PersonaFixtures.oldReport()
    var value: PersonaWritingPersona? = null
    var failPublication = false
    var reportSaves = 0
    override suspend fun saveReport(id: Long, generation: Long, document: PersonaAnalysisDocument, expectedRawResult: String?, reportStamp: String?): String {
        assertCurrent(id, generation)
        require(analysis?.rawResultJson == expectedRawResult)
        val raw = PersonaDocuments.put(expectedRawResult ?: "{}", document.copy(roleInvalidated = true))
        analysis = (analysis ?: PersonaFixtures.oldReport()).copy(profileSummary = document.report,
            rawResultJson = raw, resultVersion = PERSONA_PROMPT_VERSION)
        checkpoints[PERSONA_WRITING_TASK_KEY] = "compose-report"
        checkpoints.remove(PERSONA_REBUILD_TASK_KEY)
        reportSaves++
        return raw
    }
    override suspend fun recordRoleFailure(id: Long, generation: Long, expectedRawResult: String, error: String, candidate: String?) {
        assertCurrent(id, generation)
        if (analysis?.rawResultJson != expectedRawResult) return
        val document = PersonaDocuments.read(expectedRawResult) ?: return
        analysis = analysis!!.copy(rawResultJson = PersonaDocuments.put(expectedRawResult,
            document.copy(roleInvalidated = true, roleError = error, roleCandidate = candidate,
                roleCandidateIsDraft = candidate != null)))
    }
    override suspend fun snapshot(id: Long) = CreativePersonaDetails(profile, chapters.toList(), scenes.toList(), analysis = analysis)
    override suspend fun source(id: Long) = sourceText
    override suspend fun assertCurrent(id: Long, generation: Long) {
        if (generation != profile.generation || profile.status !in PERSONA_RUNNING_STATES || profile.promptVersion != PERSONA_PROMPT_VERSION) throw PersonaRunSuperseded()
    }
    override suspend fun stage(id: Long, generation: Long, status: String, stage: String, progress: Int, error: String) {
        assertCurrent(id, generation); stages += status
        profile = profile.copy(status = status, analysisStage = stage, progress = progress, errorMessage = error)
    }
    override suspend fun saveScene(id: Long, generation: Long, scene: CreativePersonaScene) {
        assertCurrent(id, generation); scenes[scenes.indexOfFirst { it.id == scene.id }] = scene
    }
    override suspend fun saveChapter(id: Long, generation: Long, chapter: CreativePersonaChapter) {
        assertCurrent(id, generation); chapters[chapters.indexOfFirst { it.id == chapter.id }] = chapter
    }
    override suspend fun checkpoint(id: Long, key: String) = checkpoints[key]
    override suspend fun saveCheckpoint(id: Long, generation: Long, key: String, text: String) {
        assertCurrent(id, generation); checkpoints[key] = text
    }
    override suspend fun publish(id: Long, generation: Long, value: PersonaWritingPersona, modelName: String, expectedRawResult: String?, finalStatus: String, completionNote: String) {
        assertCurrent(id, generation)
        require(analysis?.rawResultJson == expectedRawResult)
        check(!failPublication) { "模拟保存中断" }
        val document = PersonaDocuments.read(expectedRawResult.orEmpty())
        this.value = if (document == null) value else value.copy(sourceRevision = document.revision, enabledFingerprint = document.enabledFingerprint())
        var raw = CreativePersonaWritingPersona.put(expectedRawResult ?: "{}", this.value!!)
        if (document != null) raw = PersonaDocuments.put(raw, document.copy(roleInvalidated = false,
            roleSourceRevision = document.revision, roleCandidate = null, roleCandidateIsDraft = false, roleError = ""))
        analysis = (analysis ?: PersonaFixtures.oldReport()).copy(profileSummary = document?.report ?: value.text,
            rawResultJson = raw, resultVersion = PERSONA_PROMPT_VERSION, modelName = modelName)
        checkpoints.remove(PERSONA_WRITING_TASK_KEY)
        profile = profile.copy(status = finalStatus, progress = 100, analysisStage = completionNote.ifBlank { "创作人格已完成" })
    }
    fun resume() { profile = profile.copy(status = "ANALYZING_SCENES", generation = profile.generation + 1) }
}

internal class PersonaFakeModel {
    val calls = mutableListOf<Pair<String, String>>()
    var failedScene = -1
    var failWriting = false
    var beforeWriting: (() -> Unit)? = null
    var sceneReply: (String) -> String = { "素材：$it" }
    var sceneResult: ((String) -> AiResult)? = null
    var summaryResult: ((String) -> AiResult)? = null
    var explorationResult: ((String) -> AiResult)? = null
    var summaryReply: (String) -> String = { it }
    var writingText = PersonaFixtures.persona
    var endpoint = PersonaFixtures.endpoint
    val service = CreativePersonaModelService({ endpoint }, { request, turns ->
        val content = turns.first().content
        calls += request.systemPrompt to content
        when (request.systemPrompt) {
            CreativePersonaScenePrompt.SYSTEM -> {
                sceneResult?.invoke(content) ?: if (failedScene in PersonaFixtures.pieces.indices && content.contains(PersonaFixtures.pieces[failedScene])) AiResult.fail("模拟场景失败")
                else AiResult.ok(sceneReply(content))
            }
            CreativePersonaWorkPrompt.DIGEST -> summaryResult?.invoke(content) ?: AiResult.ok(summaryReply(content))
            CreativePersonaExplorationPrompt.SYSTEM -> explorationResult?.invoke(content) ?: AiResult.ok(PersonaFixtures.report)
            CreativePersonaWritingPrompt.SYSTEM -> {
                beforeWriting?.invoke()
                if (failWriting) AiResult.fail("模拟提炼失败") else AiResult.ok(writingText)
            }
            else -> error("Unexpected stage")
        }
    }, retryDelayMillis = 0)
    fun count(system: String) = calls.count { it.first == system }
}
