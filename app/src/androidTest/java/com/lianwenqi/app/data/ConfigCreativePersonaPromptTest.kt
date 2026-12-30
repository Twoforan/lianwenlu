package com.lianwenqi.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.creativepersona.data.CreativePersonaAnalysis
import com.lianwenqi.app.creativepersona.data.CreativePersonaProfile
import com.lianwenqi.app.creativepersona.prompt.CreativePersonaPromptProfile
import com.lianwenqi.app.creativepersona.service.CreativePersonaWritingPersona
import com.lianwenqi.app.creativepersona.service.PersonaWritingPersona
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.ProviderKey
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Real Room configuration queries only: no model calls, private files or preference writes. */
@RunWith(AndroidJUnit4::class)
class ConfigCreativePersonaPromptTest {
    private lateinit var db: AppDatabase
    private lateinit var config: ConfigRepository
    private var providerId = 0L
    private var providerKeyId = 0L

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        config = ConfigRepository(db, prefs = Prefs(context), personaPreferences = { PersonaPreferences() })
        providerId = db.providerDao().insert(Provider(name = "人格测试供应商", baseUrl = "https://provider.invalid/v1"))
        providerKeyId = db.providerKeyDao().insert(ProviderKey(providerId = providerId, apiKey = "fixture-only-no-requests"))
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun configuredPresetAppendsOnlyTheCurrentManuallyRevisedPersona() = runBlocking {
        val original = "AI原稿不应注入"
        val revised = "你关注选择的代价。\n\n**情节**\n让隐瞒先奏效，再产生损失。🌙"
        val personaId = insertProfile("修订人格", personaJson(original, revised))
        val modelId = insertModel("writer", "保留我的预设\n第二行", personaId)

        val resolved = chatSystemPrompt(modelId, "不应覆盖预设的fallback")
        assertTrue(resolved.startsWith("保留我的预设\n第二行\n\n"))
        assertPersona(resolved, "修订人格", revised)
        assertFalse(resolved.contains(original))
        assertFalse(resolved.contains("不应覆盖预设的fallback"))
        assertFalse(resolved.contains("原始素材只供再次提炼"))
        assertFalse(resolved.contains("writing_persona"))
        assertFalse(resolved.contains("editedText"))
        val endpoint = requireNotNull(chatEndpoint(modelId))
        assertEquals(resolved, endpoint.systemPrompt)
        assertNull(endpoint.blockedReason)
        assertEquals("writer", endpoint.modelName)
        assertEquals("保留我的预设\n第二行", config.getModel(modelId)!!.systemPrompt)
        assertEquals(personaId, config.getModel(modelId)!!.creativePersonaProfileId)
    }

    @Test
    fun blankPresetUsesTheRequestFallbackBeforeAppendingPersonaAndWorksWithoutFallback() = runBlocking {
        val personaId = insertProfile("空预设人格", personaJson("原始人格正文"))
        val modelId = insertModel("fallback-writer", " \t\n", personaId)
        val fallback = "本次请求的系统指令"

        val resolved = chatSystemPrompt(modelId, fallback)
        assertTrue(resolved.startsWith(fallback + "\n\n"))
        assertPersona(resolved, "空预设人格", "原始人格正文")
        assertEquals(resolved, chatEndpoint(modelId, fallbackSystemPrompt = fallback)!!.systemPrompt)
        val personaOnly = chatSystemPrompt(modelId, "")
        assertTrue(personaOnly.startsWith(PERSONA_HEADER))
        assertPersona(personaOnly, "空预设人格", "原始人格正文")
        assertEquals(personaOnly, chatEndpoint(modelId)!!.systemPrompt)
        assertEquals(fallback, chatSystemPrompt(Long.MAX_VALUE, fallback))
        assertNull(chatEndpoint(Long.MAX_VALUE))
    }

    @Test
    fun missingLegacyAndMalformedReportsNeverBecomePersonaInstructions() = runBlocking {
        val invalidReports = listOf<String?>(
            null,
            "{}",
            "{\"profileSummary\":\"旧版分析摘要不应注入\",\"dimensions\":[{\"name\":\"旧维度\"}]}",
            "非JSON旧报告",
            "{\"writing_persona\":null}",
            "{\"writing_persona\":{\"text\":\" \"}}"
        )
        val ids = invalidReports.mapIndexed { index, raw ->
            val personaId = insertProfile("不可用人格$index", raw)
            val modelId = insertModel("unavailable-$index", "仅使用预设$index", personaId)
            assertEquals("仅使用预设$index", chatSystemPrompt(modelId, "fallback"))
            assertEquals("仅使用预设$index", chatEndpoint(modelId)!!.systemPrompt)
            val current = config.getModel(modelId)!!
            db.aiModelDao().update(current.copy(systemPrompt = ""))
            assertEquals("仅fallback$index", chatSystemPrompt(modelId, "仅fallback$index"))
            assertEquals("仅fallback$index", chatEndpoint(modelId, fallbackSystemPrompt = "仅fallback$index")!!.systemPrompt)
            personaId
        }
        val rows = config.observeCreativePersonaProfiles().first()
        assertEquals(ids.toSet(), rows.map { it.id }.toSet())
        assertTrue(rows.all { !it.text.contains("旧版分析摘要") && it.text.length < 100 })
    }

    @Test
    fun deletedAndDanglingProfileBindingsFallBackWithoutReusingOldPersonaText() = runBlocking {
        val personaId = insertProfile("稍后删除", personaJson("删除前的人格正文"))
        val modelId = insertModel("delete-bound", "始终保留预设", personaId)
        assertPersona(chatSystemPrompt(modelId, ""), "稍后删除", "删除前的人格正文")

        db.creativePersonaDao().deleteProfile(personaId)
        assertEquals("始终保留预设", chatSystemPrompt(modelId, "fallback"))
        assertEquals("始终保留预设", chatEndpoint(modelId)!!.systemPrompt)
        assertTrue(config.observeCreativePersonaProfiles().first().isEmpty())
        val danglingModel = insertModel("missing-bound", "", Long.MAX_VALUE)
        assertEquals("回退指令", chatSystemPrompt(danglingModel, "回退指令"))
        assertEquals("回退指令", chatEndpoint(danglingModel, fallbackSystemPrompt = "回退指令")!!.systemPrompt)
    }

    @Test
    fun differentModelsKeepTheirOwnPresetAndPersonaWhenAnotherBindingChanges() = runBlocking {
        val firstPersona = insertProfile("人格一", personaJson("第一份独立人格正文"))
        val secondPersona = insertProfile("人格二", personaJson("第二份独立人格正文"))
        val firstModel = insertModel("first-writer", "第一预设", firstPersona)
        val secondModel = insertModel("second-writer", "第二预设", secondPersona)
        val unboundModel = insertModel("unbound-writer", "未绑定模型预设", null)
        val firstBefore = chatSystemPrompt(firstModel, "")
        val secondBefore = chatSystemPrompt(secondModel, "")
        assertPersona(firstBefore, "人格一", "第一份独立人格正文")
        assertFalse(firstBefore.contains("第二份独立人格正文"))
        assertPersona(secondBefore, "人格二", "第二份独立人格正文")
        assertFalse(secondBefore.contains("第一份独立人格正文"))
        assertEquals("未绑定模型预设", chatEndpoint(unboundModel)!!.systemPrompt)

        db.aiModelDao().update(config.getModel(firstModel)!!.copy(creativePersonaProfileId = secondPersona))
        val rebound = chatSystemPrompt(firstModel, "")
        assertTrue(rebound.startsWith("第一预设\n\n"))
        assertPersona(rebound, "人格二", "第二份独立人格正文")
        assertFalse(rebound.contains("第一份独立人格正文"))
        assertEquals(secondBefore, chatEndpoint(secondModel)!!.systemPrompt)
        assertEquals("未绑定模型预设", chatSystemPrompt(unboundModel, ""))
    }

    @Test
    fun observingProfilesEmitsPublishedProseEditsRenamesAndDeletionWithoutRestarting() = runBlocking {
        val personaId = insertProfile("原名称")
        val modelId = insertModel("live-writer", "稳定预设", personaId)
        val snapshots = Channel<List<CreativePersonaPromptProfile>>(Channel.UNLIMITED)
        val observer = launch { config.observeCreativePersonaProfiles().collect { snapshots.send(it) } }
        try {
            val initial = awaitProfiles(snapshots) { rows -> rows.singleOrNull()?.id == personaId }
            assertFalse(initial.single().available)
            insertReport(personaId, personaJson("AI原稿", "首次修订正文"))
            val published = awaitProfiles(snapshots) { rows -> rows.singleOrNull()?.available == true }
            assertTrue(published.single().available)
            assertPersona(chatSystemPrompt(modelId, ""), "原名称", "首次修订正文")

            val report = requireNotNull(db.creativePersonaDao().getAnalysis(personaId))
            db.creativePersonaDao().updateAnalysis(report.copy(rawResultJson = personaJson("AI原稿", "再次编辑\n\n保留格式")))
            val edited = awaitProfiles(snapshots) { rows -> rows.singleOrNull()?.available == true }
            assertEquals("原名称", edited.single().name)
            val afterEdit = chatEndpoint(modelId)!!.systemPrompt
            assertPersona(afterEdit, "原名称", "再次编辑\n\n保留格式")
            assertFalse(afterEdit.contains("首次修订正文"))

            db.creativePersonaDao().renameProfile(personaId, "新名称", System.currentTimeMillis() + 1)
            val renamed = awaitProfiles(snapshots) { rows -> rows.singleOrNull()?.name == "新名称" }
            assertEquals(personaId, renamed.single().id)
            assertTrue(renamed.single().available)
            assertTrue(renamed.single().text.length < 100)
            val afterRename = chatSystemPrompt(modelId, "")
            assertPersona(afterRename, "新名称", "再次编辑\n\n保留格式")
            assertFalse(afterRename.contains("档案名称：原名称"))

            db.creativePersonaDao().deleteProfile(personaId)
            assertTrue(awaitProfiles(snapshots) { it.isEmpty() }.isEmpty())
            assertEquals("稳定预设", chatEndpoint(modelId)!!.systemPrompt)
        } finally {
            observer.cancelAndJoin()
            snapshots.close()
        }
    }

    @Test
    fun resolvedSnapshotIsUsedExactlyOnceEvenAfterPresetPersonaAndProfileChanges() = runBlocking {
        val personaId = insertProfile("旧名称", personaJson("原稿", "冻结的人格正文"))
        val modelId = insertModel("snapshot-writer", "冻结的预设", personaId)
        val frozen = chatSystemPrompt(modelId, "")
        assertPersona(frozen, "旧名称", "冻结的人格正文")

        db.aiModelDao().update(config.getModel(modelId)!!.copy(systemPrompt = "最新预设"))
        val report = requireNotNull(db.creativePersonaDao().getAnalysis(personaId))
        db.creativePersonaDao().updateAnalysis(report.copy(rawResultJson = personaJson("原稿", "最新的人格正文")))
        db.creativePersonaDao().renameProfile(personaId, "最新名称", System.currentTimeMillis() + 1)
        val live = chatEndpoint(modelId)!!.systemPrompt
        assertTrue(live.startsWith("最新预设\n\n"))
        assertPersona(live, "最新名称", "最新的人格正文")
        val prepared = chatEndpoint(modelId, fallbackSystemPrompt = "不得进入快照的fallback", resolvedSystemPrompt = frozen)!!
        assertEquals(frozen, prepared.systemPrompt)
        assertEquals(1, Regex(Regex.escape(PERSONA_HEADER)).findAll(prepared.systemPrompt).count())
        assertFalse(prepared.systemPrompt.contains("最新预设"))
        assertFalse(prepared.systemPrompt.contains("最新的人格正文"))
        assertFalse(prepared.systemPrompt.contains("不得进入快照的fallback"))
        assertEquals("", chatEndpoint(modelId, resolvedSystemPrompt = "")!!.systemPrompt)

        db.creativePersonaDao().deleteProfile(personaId)
        assertEquals("最新预设", chatSystemPrompt(modelId, ""))
        assertEquals(frozen, chatEndpoint(modelId, resolvedSystemPrompt = frozen)!!.systemPrompt)
    }

    @Test
    fun oversizedPublishedReportLoadsMetadataAndExactEditedPersonaWithoutInjectingMaterial() = runBlocking {
        val profileName = "超大报告人格🌙"
        val original = "AI原稿不应代替人工正文"
        val revised = "人工修订第一段\u0000🌙\n\n保留换行与补充字符🧭，只注入这份正文。"
        val material = "仅供提炼的超大原材料\u0000🌙" + "中".repeat(800_000) + "\u0000🧭末尾材料不得注入"
        val raw = CreativePersonaWritingPersona.put("{}", PersonaWritingPersona(
            text = original, editedText = revised, material = material
        ))
        assertTrue("The stored report must exceed a 2 MiB CursorWindow", raw.toByteArray(Charsets.UTF_8).size > 2 * 1024 * 1024)
        val personaId = insertProfile(profileName)
        // Bind the large value directly; never retrieve the whole analysis row through getAnalysis.
        db.creativePersonaDao().insertAnalysis(CreativePersonaAnalysis(
            profileId = personaId, profileSummary = "大报告摘要不是人格正文", dimensionsJson = "{}",
            motifsJson = "[]", contradictionsJson = "[]", emotionalTone = "", rawResultJson = raw
        ))
        val preset = "大报告模型预设"
        val modelId = insertModel("large-report-writer", preset, personaId)

        val metadata = db.creativePersonaDao().observeProfiles().first().single()
        assertEquals(personaId, metadata.id)
        assertEquals(profileName, metadata.name)
        val projected = withTimeout(15_000) { config.observeCreativePersonaProfiles().first() }.single()
        assertEquals(personaId, projected.id)
        assertEquals(profileName, projected.name)
        assertTrue(projected.available)
        assertTrue(projected.text.length < 100)
        assertFalse(projected.text.contains(revised))
        val expected = preset + "\n\n" + PERSONA_HEADER + "\n档案名称：" + profileName +
            "\n" + com.lianwenqi.app.ai.PersonaRoutePrompt.BOUNDARY + "\n\n" +
            revised + "\n【人格档案结束】"
        val resolved = chatSystemPrompt(modelId, "不应覆盖预设")
        assertEquals(expected, resolved)
        assertPersona(resolved, profileName, revised)
        assertFalse(resolved.contains(original))
        assertFalse(resolved.contains("仅供提炼的超大原材料"))
        assertFalse(resolved.contains("末尾材料不得注入"))
        assertFalse(resolved.contains("中".repeat(100)))
        val endpoint = requireNotNull(chatEndpoint(modelId))
        assertEquals(expected, endpoint.systemPrompt)
        assertNull(endpoint.blockedReason)
    }

    @Test
    fun unavailableBindingFailsPreparationAndSendBeforeTransport() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var transportCalls = 0
        val fake = com.lianwenqi.app.ai.AiClient(okhttp3.OkHttpClient.Builder().addInterceptor {
            transportCalls++
            error("Transport must not run for an unavailable persona")
        }.build())
        val checked = ConfigRepository(db, ai = fake, prefs = Prefs(context),
            personaPreferences = { PersonaPreferences() })
        val personaId = insertProfile("尚未编译", "{}")
        val modelId = insertModel("unavailable", "保留预设", personaId)
        val request = com.lianwenqi.app.ai.AiRequest(
            turns = listOf(com.lianwenqi.app.ai.ChatTurn(com.lianwenqi.app.data.entity.ChatRole.USER, "合成测试")),
            model = "", temperature = 0f, maxTokens = 0, personaPurpose = com.lianwenqi.app.ai.PersonaPurpose.CHAT
        )
        val failure = runCatching { checked.prepareRequest(modelId, request) }.exceptionOrNull()
        assertTrue(failure is com.lianwenqi.app.ai.AiException)
        val sent = checked.sendToModel(modelId, request)
        assertFalse(sent.success)
        assertTrue(sent.error is com.lianwenqi.app.ai.AiError.InvalidConfig)
        assertTrue(sent.error!!.userMessage.contains("解除绑定后继续"))
        assertEquals(0, transportCalls)
    }

    @Test
    fun endpointWithoutPurposeAndUnspecifiedEffectivePromptNeverInjectPersona() = runBlocking {
        val personaId = insertProfile("内部排除", personaJson("不得进入内部请求的人格"))
        val modelId = insertModel("internal", "内部请求的原始预设", personaId)
        assertEquals("内部请求的原始预设", config.endpointFor(modelId)!!.systemPrompt)
        assertEquals("内部请求的原始预设", config.effectiveSystemPrompt(modelId, "fallback"))
        assertEquals(com.lianwenqi.app.ai.PersonaRouteStatus.INTERNAL, config.resolvePersona(modelId).info.status)
        assertPersona(chatSystemPrompt(modelId, ""), "内部排除", "不得进入内部请求的人格")
    }

    private suspend fun chatSystemPrompt(modelId: Long, fallback: String) =
        config.effectiveSystemPrompt(modelId, fallback, com.lianwenqi.app.ai.PersonaPurpose.CHAT)

    private suspend fun chatEndpoint(
        modelId: Long,
        fallbackSystemPrompt: String = "",
        resolvedSystemPrompt: String? = null
    ) = config.endpointFor(modelId, fallbackSystemPrompt, resolvedSystemPrompt,
        purpose = com.lianwenqi.app.ai.PersonaPurpose.CHAT)

    private suspend fun insertModel(name: String, preset: String, profileId: Long?): Long =
        db.aiModelDao().insert(AiModel(providerId = providerId, providerKeyId = providerKeyId,
            name = name, systemPrompt = preset, creativePersonaProfileId = profileId))

    private suspend fun insertProfile(name: String, rawResultJson: String? = null): Long {
        val id = db.creativePersonaDao().insertProfile(CreativePersonaProfile(name = name, workTitle = "测试作品"))
        if (rawResultJson != null) insertReport(id, rawResultJson)
        return id
    }

    private suspend fun insertReport(profileId: Long, rawResultJson: String) {
        db.creativePersonaDao().insertAnalysis(CreativePersonaAnalysis(profileId = profileId,
            profileSummary = "分析摘要不是人格正文", dimensionsJson = "{}", motifsJson = "[]",
            contradictionsJson = "[]", emotionalTone = "", rawResultJson = rawResultJson))
    }

    private fun personaJson(original: String, edited: String? = null): String =
        CreativePersonaWritingPersona.put("{}", PersonaWritingPersona(text = original,
            editedText = edited, material = "原始素材只供再次提炼"))

    private fun assertPersona(prompt: String, profileName: String, text: String) {
        assertEquals(1, Regex(Regex.escape(PERSONA_HEADER)).findAll(prompt).count())
        assertTrue(prompt.contains("档案名称：$profileName\n"))
        assertTrue(prompt.contains("\n\n$text\n【人格档案结束】"))
        assertTrue(prompt.endsWith("【人格档案结束】"))
    }

    private suspend fun awaitProfiles(
        snapshots: Channel<List<CreativePersonaPromptProfile>>,
        predicate: (List<CreativePersonaPromptProfile>) -> Boolean
    ): List<CreativePersonaPromptProfile> = withTimeout(5_000) {
        snapshots.receiveAsFlow().first { predicate(it) }
    }

    companion object {
        private const val PERSONA_HEADER = "【你将扮演的人格档案】"
    }
}
