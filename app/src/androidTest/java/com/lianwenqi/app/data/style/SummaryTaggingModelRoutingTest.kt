package com.lianwenqi.app.data.style

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.ai.AiResult
import com.lianwenqi.app.ai.ChapterGenerationService
import com.lianwenqi.app.ai.ModelEndpoint
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.BackupPreference
import com.lianwenqi.app.data.Prefs
import com.lianwenqi.app.data.StyleTagRepository
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.StyleProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 只用内存 Room、真实偏好和注入的模型响应，不连接任何供应商。 */
@RunWith(AndroidJUnit4::class)
class SummaryTaggingModelRoutingTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: StyleTagRepository
    private lateinit var prefs: Prefs
    private lateinit var store: DataStore<Preferences>
    private var oldSelected: Long? = null
    private var oldActive: Long? = null
    private val selectedKey = longPreferencesKey("summary_tagging_model_id")
    private val activeKey = longPreferencesKey("active_model_id")
    private val summary = "他在雨夜等候。故人迟迟不来。灯火渐渐暗下。"
    private val writingModel = AiModel(id = 11, providerId = 1, name = "writing-fixture")
    private val taggingModel = AiModel(id = 22, providerId = 2, name = "tagging-fixture")
    private val endpointIds = mutableListOf<Long>()
    private val sentModels = mutableListOf<String>()
    private var tagId = 0L
    private var missingModel = false
    private var missingEndpoint = false
    private var blockedEndpoint = false
    private var cancelResponse = false

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repository = StyleTagRepository(db)
        tagId = repository.addUserTag("情绪氛围", "等待")
        prefs = Prefs(context)
        val getter = Class.forName("com.lianwenqi.app.data.PrefsKt")
            .getDeclaredMethod("getDataStore", Context::class.java).apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val shared = getter.invoke(null, context) as DataStore<Preferences>
        store = shared
        oldSelected = store.data.first()[selectedKey]
        oldActive = store.data.first()[activeKey]
        store.edit { it.remove(selectedKey); it[activeKey] = writingModel.id }
        Unit
    }

    @After
    fun tearDown() = runBlocking {
        if (::store.isInitialized) store.edit {
            val selected = oldSelected
            val active = oldActive
            if (selected == null) it.remove(selectedKey) else it[selectedKey] = selected
            if (active == null) it.remove(activeKey) else it[activeKey] = active
        }
        if (::db.isInitialized) db.close()
    }

    private fun service() = StyleTaggingService(
        repository = repository,
        modelLoader = { id -> if (missingModel) null else listOf(writingModel, taggingModel).find { it.id == id } },
        endpointLoader = { id ->
            endpointIds += id
            if (missingEndpoint) null else {
                val model = listOf(writingModel, taggingModel).first { it.id == id }
                ModelEndpoint(provider = Provider(id = model.providerId, name = "fixture-${model.providerId}",
                    baseUrl = "https://example.invalid"), modelName = model.name,
                    blockedReason = if (blockedEndpoint) "fixture-disabled-key" else null)
            }
        },
        chat = { endpoint, turns ->
            if (cancelResponse) throw CancellationException("fixture-cancel")
            sentModels += endpoint.modelName
            if (endpoint.systemPrompt == SummarySentenceTagPrompt.SYSTEM) {
                assertTrue(turns.single().content.contains(summary))
                AiResult.ok("""{"sentences":[{"text":"$summary","tags":[{"id":$tagId}]}]}""")
            } else AiResult.ok("""{"chunks":[],"newTags":[]}""")
        },
        summaryModelId = { prefs.summaryTaggingModelId.first() }
    )

    @Test
    fun missingPreferenceFollowsTheWritingModelAndKeepsSentenceProtocol() = runBlocking {
        assertEquals(0L, prefs.summaryTaggingModelId.first())
        val result = service().analyzeSummary(writingModel.id, summary, 0) as SummaryTaggingOutcome.Success
        assertEquals(listOf(writingModel.id), endpointIds)
        assertEquals(listOf(writingModel.name), sentModels)
        val tag = result.tags.single()
        assertEquals(tagId, tag.tagId)
        assertEquals(summary, tag.sentenceText)
        assertTrue(SummaryTagValidity.isValidSegmentTag(tag, result.summaryHash, setOf(tagId),
            SummarySentenceSegmenter.segment(summary, SummarySentenceSplitter.split(summary))))
    }

    @Test
    fun explicitModelHandlesTaggingWhileContentStillUsesTheWritingModel() = runBlocking {
        prefs.setSummaryTaggingModelId(taggingModel.id)
        val result = service().analyzeSummary(writingModel.id, summary, 0)
        assertTrue(result is SummaryTaggingOutcome.Success)
        assertEquals(listOf(taggingModel.id), endpointIds)
        assertEquals(listOf(taggingModel.name), sentModels)
        val contentModels = mutableListOf<Long>()
        val content = ChapterGenerationService { id, _, _ ->
            contentModels += id
            AiResult.ok("示例正文")
        }.generateContent(writingModel.id, "本章", "", summary, "", "", null)
        assertTrue(content.success)
        assertEquals(listOf(writingModel.id), contentModels)
        assertEquals(writingModel.id, prefs.activeModelId.first())
        assertEquals(taggingModel.id, Prefs(ApplicationProvider.getApplicationContext()).summaryTaggingModelId.first())
        prefs.setSummaryTaggingModelId(0)
        service().analyzeSummary(writingModel.id, summary, 0)
        assertEquals(listOf(taggingModel.id, writingModel.id), endpointIds)
    }

    @Test
    fun deletedOrUnconfiguredSelectionNeverRetriesWithTheWritingModel() = runBlocking {
        prefs.setSummaryTaggingModelId(taggingModel.id)
        missingModel = true
        assertTrue(service().analyzeSummary(writingModel.id, summary, 0) is SummaryTaggingOutcome.Failed)
        assertTrue(endpointIds.isEmpty())
        assertTrue(sentModels.isEmpty())
        missingModel = false
        missingEndpoint = true
        assertTrue(service().analyzeSummary(writingModel.id, summary, 0) is SummaryTaggingOutcome.Failed)
        assertEquals(listOf(taggingModel.id), endpointIds)
        assertTrue(sentModels.isEmpty())
        missingEndpoint = false
        blockedEndpoint = true
        assertTrue(service().analyzeSummary(writingModel.id, summary, 0) is SummaryTaggingOutcome.Failed)
        assertEquals(listOf(taggingModel.id, taggingModel.id), endpointIds)
        assertTrue(sentModels.isEmpty())
        assertEquals(taggingModel.id, prefs.summaryTaggingModelId.first())
        assertEquals(writingModel.id, prefs.activeModelId.first())
    }

    @Test
    fun emptyTagLibrarySkipsBothModelSelectionAndNetwork() = runBlocking {
        repository.deleteUserTag(tagId)
        prefs.setSummaryTaggingModelId(999)
        missingModel = true
        val result = service().analyzeSummary(writingModel.id, summary, 0) as SummaryTaggingOutcome.Success
        assertTrue(result.tags.isEmpty())
        assertTrue(endpointIds.isEmpty())
        assertTrue(sentModels.isEmpty())
    }

    @Test
    fun cancellationPropagatesWithoutRetryingAnotherModel() = runBlocking {
        prefs.setSummaryTaggingModelId(taggingModel.id)
        cancelResponse = true
        try {
            service().analyzeSummary(writingModel.id, summary, 0)
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            assertEquals(listOf(taggingModel.id), endpointIds)
            assertTrue(sentModels.isEmpty())
        }
    }

    @Test
    fun sampleAnalysisStillUsesItsExplicitModel() = runBlocking {
        prefs.setSummaryTaggingModelId(taggingModel.id)
        val profileId = db.styleProfileDao().insert(StyleProfile(name = "fixture-profile", analysisJson = "{}"))
        val sampleId = repository.importSample(profileId, "fixture.txt", "TXT", summary)
        assertTrue(service().analyzeSample(writingModel.id, sampleId) is StyleTaggingOutcome.Success)
        assertEquals(listOf(writingModel.id), endpointIds)
        assertEquals(listOf(writingModel.name), sentModels)
    }

    @Test
    fun modelChoiceIsLocalAndCannotBeReboundBySettingsBackup() = runBlocking {
        prefs.setSummaryTaggingModelId(taggingModel.id)
        assertFalse(prefs.exportSettings().any { it.key == selectedKey.name })
        prefs.importSettings(listOf(BackupPreference(selectedKey.name, "long", "999")))
        assertEquals(taggingModel.id, prefs.summaryTaggingModelId.first())
        prefs.setSummaryTaggingModelId(-9)
        assertEquals(0L, prefs.summaryTaggingModelId.first())
        assertEquals(writingModel.id, prefs.activeModelId.first())
    }
}
