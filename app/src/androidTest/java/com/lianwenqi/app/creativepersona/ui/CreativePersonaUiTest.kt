package com.lianwenqi.app.creativepersona.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.creativepersona.data.CreativePersonaAnalysis
import com.lianwenqi.app.creativepersona.data.CreativePersonaChapter
import com.lianwenqi.app.creativepersona.data.CreativePersonaDetails
import com.lianwenqi.app.creativepersona.data.CreativePersonaHistory
import com.lianwenqi.app.creativepersona.data.CreativePersonaProfile
import com.lianwenqi.app.creativepersona.data.CreativePersonaScene
import com.lianwenqi.app.creativepersona.service.CreativePersonaWritingPersona
import com.lianwenqi.app.creativepersona.service.PersonaWritingPersona
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.ui.screens.GeneralSettingsTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Stateless fixtures: no user database, model requests or connected-device setup. */
@RunWith(AndroidJUnit4::class)
class CreativePersonaUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun generalSettingsOpensCreativePersona() {
        var opened = 0
        compose.setContent {
            MaterialTheme { GeneralSettingsTab(false, {}, {}, {}, {}, {}, {}, {}, {}, {}, onOpenCreativePersona = { opened++ }) }
        }
        compose.onNodeWithText("创作人格分析").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, opened) }
    }

    @Test
    fun createNeedsBothNamesAndAnImportedWork() {
        val imported = mutableStateOf<PersonaImportedWork?>(null)
        var created: Triple<String, String, String>? = null
        compose.setContent {
            MaterialTheme { PersonaCreateDialog(imported.value, false, {}, {}) { name, title, type -> created = Triple(name, title, type) } }
        }
        compose.onNodeWithTag("persona-confirm-create").assertIsNotEnabled()
        compose.onNodeWithTag("persona-new-name").performTextReplacement("测试档案")
        compose.onNodeWithTag("persona-new-title").performTextReplacement("测试作品")
        compose.onNodeWithTag("persona-confirm-create").assertIsNotEnabled()
        compose.runOnIdle { imported.value = PersonaImportedWork("测试.txt", "第一章\n原文") }
        compose.onNodeWithTag("persona-confirm-create").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(Triple("测试档案", "测试作品", "NOVEL"), created) }
    }

    @Test
    fun sceneAndWorkModelAreSelectedIndependently() {
        var requested: Pair<Long, Long>? = null
        val models = listOf(AiModel(id = 1, providerId = 1, name = "scene-model"), AiModel(id = 2, providerId = 1, name = "work-model"))
        compose.setContent {
            MaterialTheme { PersonaStartDialog(profile, models, emptyList(), false, false, {}) { scene, work -> requested = scene to work } }
        }
        compose.onNodeWithTag("persona-confirm-start").assertIsNotEnabled()
        compose.onNodeWithTag("persona-model-scene").performScrollTo().performClick()
        compose.onNodeWithTag("persona-model-scene-1").performClick()
        compose.onNodeWithTag("persona-confirm-start").assertIsNotEnabled()
        compose.onNodeWithTag("persona-model-work").performScrollTo().performClick()
        compose.onNodeWithTag("persona-model-work-2").performClick()
        compose.onNodeWithTag("persona-confirm-start").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1L to 2L, requested) }
    }

    @Test
    fun navigationContainsOnlyPersonaWorkAndHistoryAndWorkCanOpenSource() {
        var source: Pair<Int, Int>? = null
        var openedHistory: Long? = null
        val metadata = CreativePersonaHistory(id = 9, profileId = 1, version = 1)
        val details = CreativePersonaDetails(profile = profile.copy(status = "COMPLETED"), analysis = writingReport(), chapters = listOf(chapter), scenes = listOf(scene))
        compose.setContent {
            MaterialTheme {
                CreativePersonaDetailContent(
                    details = details, busy = false, onStart = {}, onPause = {}, onResume = {}, onCancel = {},
                    onSource = { start, end, _ -> source = start to end }, onOpenHistory = { openedHistory = it }, historyEntries = listOf(metadata)
                )
            }
        }
        listOf("Overview", "Work", "History").forEach { compose.onNodeWithTag("persona-tab-$it").assertIsDisplayed() }
        listOf("Dimensions", "Hypotheses", "Motifs", "Rules", "Characters", "Evidence").forEach { compose.onNodeWithTag("persona-tab-$it").assertDoesNotExist() }
        compose.onNodeWithTag("persona-analysis-toggle").assertDoesNotExist()
        compose.onNodeWithTag("persona-chapters").assertDoesNotExist()
        compose.onNodeWithTag("persona-tab-Work").performClick()
        compose.onNodeWithTag("persona-detail-Work").performScrollToNode(hasTestTag("persona-chapter-source-1"))
        compose.onNodeWithTag("persona-chapter-source-1").performClick()
        compose.runOnIdle { assertEquals(0 to 20, source) }
        compose.onNodeWithTag("persona-tab-History").performClick()
        compose.onNodeWithTag("persona-detail-History").performScrollToNode(hasTestTag("persona-history-open-9"))
        compose.onNodeWithTag("persona-history-open-9").performClick()
        compose.runOnIdle { assertEquals(9L, openedHistory) }
    }

    @Test
    fun oldReportCanComposeWithoutCopyingOrDisplayingItsAnalysis() {
        var requested = 0
        compose.setContent {
            MaterialTheme {
                CreativePersonaDetailContent(
                    details = CreativePersonaDetails(profile = profile.copy(status = "COMPLETED"), analysis = analysis.copy(resultVersion = 1)),
                    busy = false, onStart = {}, onPause = {}, onResume = {}, onCancel = {}, onSource = { _, _, _ -> },
                    onComposePersona = { requested++ }
                )
            }
        }
        compose.onNodeWithText("从现有分析提炼").assertIsDisplayed()
        compose.onNodeWithTag("persona-copy-writing").assertDoesNotExist()
        compose.onNodeWithText(analysis.profileSummary).assertDoesNotExist()
        compose.onNodeWithTag("persona-compose-writing").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, requested) }
    }

    @Test
    fun workWithoutAnalysisOffersModelStartButNoCopyOrStandaloneComposition() {
        var started: Boolean? = null
        compose.setContent {
            MaterialTheme {
                CreativePersonaDetailContent(
                    details = CreativePersonaDetails(profile = profile, scenes = listOf(scene)), busy = false,
                    onStart = { started = it }, onPause = {}, onResume = {}, onCancel = {}, onSource = { _, _, _ -> }
                )
            }
        }
        compose.onNodeWithTag("persona-copy-writing").assertDoesNotExist()
        compose.onNodeWithTag("persona-compose-writing").assertDoesNotExist()
        compose.onNodeWithTag("persona-start").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(false, started) }
    }

    @Test
    fun copyPreservesFreeBodyAndEditorCapturesRawSnapshot() {
        val body = "自定标题\n\n  你根据人物愿意承担的损失判断改变😀。\n下一段。"
        val report = writingReport(body)
        var copied: String? = null
        var edited: Pair<String, String>? = null
        compose.setContent {
            MaterialTheme {
                CreativePersonaDetailContent(
                    details = CreativePersonaDetails(profile = profile.copy(status = "COMPLETED"), analysis = report), busy = false,
                    onStart = {}, onPause = {}, onResume = {}, onCancel = {}, onSource = { _, _, _ -> },
                    onEditWritingPersona = { text, raw -> edited = text to raw }, onCopyWritingPersona = { copied = it }
                )
            }
        }
        compose.onNodeWithTag("persona-copy-writing").assertIsEnabled().performClick()
        compose.onNodeWithTag("persona-edit-writing").performClick()
        compose.onNodeWithText(analysis.profileSummary).assertDoesNotExist()
        compose.onNodeWithText("置信度", substring = true).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(body, copied)
            assertEquals(body to report.rawResultJson, edited)
            assertTrue(!requireNotNull(copied).contains("内部素材"))
        }
    }

    @Test
    fun restoreRequiresConfirmationAndUsesSnapshotFromBeforeConcurrentUpdate() {
        val report = writingReport(editedText = "人工正文😀")
        val details = mutableStateOf(CreativePersonaDetails(profile = profile.copy(status = "COMPLETED"), analysis = report))
        var restoredRaw: String? = null
        compose.setContent {
            MaterialTheme {
                CreativePersonaDetailContent(
                    details = details.value, busy = false, onStart = {}, onPause = {}, onResume = {}, onCancel = {},
                    onSource = { _, _, _ -> }, onRestoreWritingPersona = { restoredRaw = it }
                )
            }
        }
        compose.onNodeWithTag("persona-writing-edited").assertIsDisplayed()
        compose.onNodeWithTag("persona-restore-writing").performClick()
        compose.runOnIdle {
            assertEquals(null, restoredRaw)
            details.value = details.value.copy(analysis = writingReport(editedText = "并发更新"))
        }
        compose.onNodeWithText("恢复原稿").performClick()
        compose.runOnIdle { assertEquals(report.rawResultJson, restoredRaw) }
    }

    @Test
    fun unfinishedFullTaskCannotBeReplacedByStandaloneComposition() {
        val details = mutableStateOf(CreativePersonaDetails(profile = profile.copy(status = "PAUSED", analysisStage = "作品素材未完成"), analysis = writingReport()))
        var requested = 0
        compose.setContent {
            MaterialTheme {
                CreativePersonaDetailContent(
                    details = details.value, busy = false, onStart = {}, onPause = {}, onResume = {}, onCancel = {}, onSource = { _, _, _ -> },
                    onComposePersona = { requested++ }
                )
            }
        }
        listOf("PAUSED", "FAILED", "CANCELLED").forEach { status ->
            compose.runOnIdle { details.value = details.value.copy(profile = profile.copy(status = status, analysisStage = "作品素材未完成")) }
            showWritingCard()
            compose.onNodeWithTag("persona-compose-writing").assertIsNotEnabled()
            compose.onNodeWithTag("persona-compose-blocked").assertIsDisplayed()
            compose.onNodeWithTag("persona-copy-writing").assertIsEnabled()
            compose.onNodeWithTag("persona-edit-writing").assertIsEnabled()
        }
        compose.runOnIdle { assertEquals(0, requested) }
    }

    @Test
    fun standaloneCompositionMayRetryWhileRunningDisablesMutationsButKeepsCopy() {
        val details = mutableStateOf(CreativePersonaDetails(profile = profile.copy(status = "PAUSED", analysisStage = "创作人格提炼：已暂停"), analysis = writingReport(editedText = "当前人工正文")))
        var requested = 0
        var pauses = 0
        compose.setContent {
            MaterialTheme {
                CreativePersonaDetailContent(
                    details = details.value, busy = false, onStart = {}, onPause = { pauses++ }, onResume = {}, onCancel = {},
                    onSource = { _, _, _ -> }, onComposePersona = { requested++ }
                )
            }
        }
        listOf("PAUSED", "FAILED", "CANCELLED").forEach { status ->
            compose.runOnIdle { details.value = details.value.copy(profile = profile.copy(status = status, analysisStage = "创作人格提炼：可继续")) }
            showWritingCard()
            compose.onNodeWithTag("persona-compose-blocked").assertDoesNotExist()
            compose.onNodeWithTag("persona-compose-writing").assertIsEnabled().performClick()
        }
        compose.runOnIdle {
            assertEquals(3, requested)
            details.value = details.value.copy(profile = profile.copy(status = "COMPOSING_PERSONA", analysisStage = "创作人格提炼：生成中"))
        }
        showWritingCard()
        compose.onNodeWithTag("persona-copy-writing").assertIsEnabled()
        compose.onNodeWithTag("persona-edit-writing").assertIsNotEnabled()
        compose.onNodeWithTag("persona-restore-writing").assertIsNotEnabled()
        compose.onNodeWithTag("persona-compose-writing").assertIsNotEnabled()
        compose.onNodeWithTag("persona-detail-Overview").performScrollToNode(hasTestTag("persona-progress"))
        compose.onNodeWithTag("persona-pause").performClick()
        compose.runOnIdle { assertEquals(1, pauses) }
    }

    @Test
    fun compositionDialogSelectsConfiguredModelAndExplainsCostsAndReplacement() {
        var requested: Long? = null
        val models = listOf(AiModel(id = 2, providerId = 1, name = "writing-model"))
        compose.setContent { MaterialTheme { PersonaComposeDialog(profile, models, emptyList(), true, false, {}, { requested = it }) } }
        compose.onNodeWithTag("persona-confirm-compose").assertIsNotEnabled()
        compose.onNodeWithText("消耗模型额度", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("包括人工修订", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("persona-model-scene").assertDoesNotExist()
        compose.onNodeWithTag("persona-model-compose").performScrollTo().performClick()
        compose.onNodeWithTag("persona-model-compose-2").performClick()
        compose.onNodeWithTag("persona-confirm-compose").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(2L, requested) }
    }

    @Test
    fun writingEditorRejectsBlankTextAndPreservesMultilineEdits() {
        var saved: String? = null
        compose.setContent { MaterialTheme { PersonaWritingEditor("原稿", false, {}, { saved = it }) } }
        compose.onNodeWithTag("persona-writing-editor").performTextReplacement(" \n ")
        compose.onNodeWithTag("persona-save-writing").assertIsNotEnabled()
        val text = "修改后的立场\n\n保留人物矛盾😀"
        compose.onNodeWithTag("persona-writing-editor").performTextReplacement(text)
        compose.onNodeWithTag("persona-save-writing").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(text, saved) }
    }

    @Test
    fun sourceDialogHighlightsTheStoredHalfOpenRange() {
        val source = "上下文甲。人物作出选择。上下文乙。"
        val start = source.indexOf("人物作出选择")
        val location = PersonaSourceLocation("场景", "第一章", source, 100, 100 + start, 100 + start + 6)
        compose.setContent { MaterialTheme { PersonaSourceDialog(location, {}) } }
        val text = compose.onNodeWithTag("persona-source-highlight").fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertEquals(source, text.text)
        assertTrue(text.spanStyles.any { it.start == start && it.end == start + 6 })
    }

    @Test
    fun historicalSnapshotCanStillBeBrowsedAsGenericText() {
        val snapshot = CreativePersonaHistory(id = 9, profileId = 1, version = 1, payloadJson = """{"creative_persona_trait":[{"name":"旧名称","hypothesis":"旧报告正文"}]}""")
        compose.setContent { MaterialTheme { PersonaHistoryDialog(snapshot, {}) } }
        compose.onNodeWithTag("persona-history-content").assertIsDisplayed()
        val text = compose.onNodeWithTag("persona-history-content").fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        assertTrue(text.contains("旧名称"))
        assertTrue(text.contains("旧报告正文"))
    }

    private fun showWritingCard() {
        compose.onNodeWithTag("persona-detail-Overview").performScrollToNode(hasTestTag("persona-writing-report"))
    }

    private fun writingReport(text: String = "你让人物面对自己选择的后果。", editedText: String? = null): CreativePersonaAnalysis =
        analysis.copy(rawResultJson = CreativePersonaWritingPersona.put("{}", PersonaWritingPersona(text = text, editedText = editedText, material = "内部素材")))

    private val profile = CreativePersonaProfile(id = 1, name = "测试档案", workTitle = "测试作品", sourceContentRef = "source.txt", wordCount = 20, chapterCount = 1)
    private val chapter = CreativePersonaChapter(id = 1, profileId = 1, chapterIndex = 0, title = "第一章", startOffset = 0, endOffset = 20, wordCount = 20)
    private val scene = CreativePersonaScene(id = 1, profileId = 1, chapterId = 1, sceneIndex = 0, startOffset = 0, endOffset = 20, wordCount = 20)
    private val analysis = CreativePersonaAnalysis(profileId = 1, profileSummary = "旧分析总结", dimensionsJson = "{}", motifsJson = "[]", contradictionsJson = "[]", emotionalTone = "", rawResultJson = "{}")
}
