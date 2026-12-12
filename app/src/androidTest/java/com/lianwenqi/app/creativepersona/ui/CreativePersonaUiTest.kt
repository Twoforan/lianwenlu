package com.lianwenqi.app.creativepersona.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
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
    fun startUsesSavedSceneAndWorkModels() {
        var requested: Pair<Long, Long>? = null
        val models = listOf(AiModel(id = 1, providerId = 1, name = "scene-model"), AiModel(id = 2, providerId = 1, name = "work-model"))
        compose.setContent {
            MaterialTheme { PersonaStartDialog(profile.copy(sceneAnalysisModelId = 1, analysisModelId = 2), models, emptyList(), false, false, {}) { scene, work -> requested = scene to work } }
        }
        compose.onNodeWithTag("persona-model-scene").assertDoesNotExist()
        compose.onNodeWithTag("persona-model-work").assertDoesNotExist()
        compose.onNodeWithTag("confirmed-summary").assertDoesNotExist()
        compose.onNodeWithTag("persona-confirm-start").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1L to 2L, requested) }
    }

    @Test
    fun fourTabsKeepHistoryOnOverview() {
        var source: Pair<Int, Int>? = null
        var openedHistory: Long? = null
        val metadata = CreativePersonaHistory(id = 9, profileId = 1, version = 1)
        val details = CreativePersonaDetails(profile = profile.copy(status = "COMPLETED"), analysis = writingReport(), chapters = listOf(chapter), scenes = listOf(scene))
        compose.setContent {
            MaterialTheme {
                CreativePersonaDetailContent(initialTab = PersonaTab.Overview,
                    details = details, busy = false, onStart = {}, onPause = {}, onResume = {}, onCancel = {},
                    onOpenHistory = { openedHistory = it }, historyEntries = listOf(metadata)
                )
            }
        }
        listOf("Overview", "Portrait", "Psychology", "Values").forEach { compose.onNodeWithTag("persona-tab-$it").performScrollTo().assertIsDisplayed() }
        compose.onNodeWithTag("persona-tab-History").assertDoesNotExist()
        listOf("Dimensions", "Hypotheses", "Motifs", "Rules", "Characters", "Evidence").forEach { compose.onNodeWithTag("persona-tab-$it").assertDoesNotExist() }
        compose.onNodeWithTag("persona-analysis-toggle").assertDoesNotExist()
        compose.onNodeWithTag("persona-chapters").assertDoesNotExist()
        compose.onNodeWithTag("persona-tab-Work").assertDoesNotExist()
        compose.onNodeWithTag("persona-tab-Role").assertDoesNotExist()
        lazyNode("persona-detail-Overview", "persona-show-history").assertIsEnabled().performClick()
        lazyNode("persona-detail-Overview", "persona-history-open-9").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(9L, openedHistory) }
    }

    @Test
    fun oldReportCanComposeWithoutCopyingOrDisplayingItsAnalysis() {
        var requested = 0
        compose.setContent {
            MaterialTheme {
                CreativePersonaDetailContent(initialTab = PersonaTab.Overview,
                    details = CreativePersonaDetails(profile = profile.copy(status = "COMPLETED"), analysis = analysis.copy(resultVersion = 1)),
                    busy = false, onStart = {}, onPause = {}, onResume = {}, onCancel = {},
                    onComposePersona = { requested++ }
                )
            }
        }
        roleNode("persona-compose-writing").assertIsEnabled()
        compose.onNodeWithText("从现有分析提炼").assertIsDisplayed()
        compose.onNodeWithTag("persona-copy-writing").assertDoesNotExist()
        compose.onNodeWithText(analysis.profileSummary).assertDoesNotExist()
        roleNode("persona-compose-writing").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, requested) }
    }

    @Test
    fun workWithoutAnalysisOffersModelStartButNoCopyOrStandaloneComposition() {
        var started: Boolean? = null
        compose.setContent {
            MaterialTheme {
                CreativePersonaDetailContent(initialTab = PersonaTab.Overview,
                    details = CreativePersonaDetails(profile = profile, scenes = listOf(scene)), busy = false,
                    onStart = { started = it }, onPause = {}, onResume = {}, onCancel = {}
                )
            }
        }
        roleNode("persona-start").assertIsEnabled()
        compose.onNodeWithTag("persona-copy-writing").assertDoesNotExist()
        compose.onNodeWithTag("persona-compose-writing").assertDoesNotExist()
        roleNode("persona-start").performClick()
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
                CreativePersonaDetailContent(initialTab = PersonaTab.Overview,
                    details = CreativePersonaDetails(profile = profile.copy(status = "COMPLETED"), analysis = report), busy = false,
                    onStart = {}, onPause = {}, onResume = {}, onCancel = {},
                    onEditWritingPersona = { text, raw -> edited = text to raw }, onCopyWritingPersona = { copied = it }
                )
            }
        }
        roleNode("persona-copy-writing").assertIsEnabled().performClick()
        roleNode("persona-edit-writing").assertIsEnabled().performClick()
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
                CreativePersonaDetailContent(initialTab = PersonaTab.Overview,
                    details = details.value, busy = false, onStart = {}, onPause = {}, onResume = {}, onCancel = {},
                    onRestoreWritingPersona = { restoredRaw = it }
                )
            }
        }
        roleNode("persona-writing-edited").assertIsDisplayed()
        roleNode("persona-restore-writing").assertIsEnabled().performClick()
        compose.onNode(hasText("恢复 AI 人格原稿") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        compose.onNode(hasText("此更改影响绑定模型后续请求", substring = true) and hasAnyAncestor(isDialog()))
            .performScrollTo().assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(null, restoredRaw)
            details.value = details.value.copy(analysis = writingReport(editedText = "并发更新"))
        }
        compose.onNode(hasText("恢复原稿") and hasClickAction() and hasAnyAncestor(isDialog()))
            .assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(report.rawResultJson, restoredRaw) }
    }

    @Test
    fun savedReportCanComposeWhileTheSourceTaskIsUnfinished() {
        val details = mutableStateOf(CreativePersonaDetails(profile = profile.copy(status = "PAUSED", analysisStage = "作品素材未完成"), analysis = writingReport()))
        var requested = 0
        compose.setContent {
            MaterialTheme {
                CreativePersonaDetailContent(initialTab = PersonaTab.Overview,
                    details = details.value, busy = false, onStart = {}, onPause = {}, onResume = {}, onCancel = {},
                    onComposePersona = { requested++ }
                )
            }
        }
        listOf("PAUSED", "FAILED", "CANCELLED").forEach { status ->
            compose.runOnIdle { details.value = details.value.copy(profile = profile.copy(status = status, analysisStage = "作品素材未完成")) }
            // V3 saves exploration independently: an existing report can compile without rerunning source extraction.
            roleNode("persona-compose-writing").assertIsEnabled().performClick()
            compose.onNodeWithTag("persona-compose-blocked").assertDoesNotExist()
            roleNode("persona-copy-writing").assertIsEnabled()
            roleNode("persona-edit-writing").assertIsEnabled()
        }
        compose.runOnIdle { assertEquals(3, requested) }
    }

    @Test
    fun standaloneCompositionMayRetryWhileRunningDisablesMutationsButKeepsCopy() {
        val details = mutableStateOf(CreativePersonaDetails(profile = profile.copy(status = "PAUSED", analysisStage = "创作人格提炼：已暂停"), analysis = writingReport(editedText = "当前人工正文")))
        var requested = 0
        var pauses = 0
        compose.setContent {
            MaterialTheme {
                CreativePersonaDetailContent(initialTab = PersonaTab.Overview,
                    details = details.value, busy = false, onStart = {}, onPause = { pauses++ }, onResume = {}, onCancel = {},
                    onComposePersona = { requested++ }
                )
            }
        }
        listOf("PAUSED", "FAILED", "CANCELLED").forEach { status ->
            compose.runOnIdle { details.value = details.value.copy(profile = profile.copy(status = status, analysisStage = "创作人格提炼：可继续")) }
            roleNode("persona-compose-writing").assertIsEnabled()
            compose.onNodeWithTag("persona-compose-blocked").assertDoesNotExist()
            roleNode("persona-compose-writing").performClick()
        }
        compose.runOnIdle {
            assertEquals(3, requested)
            details.value = details.value.copy(profile = profile.copy(status = "COMPOSING_PERSONA", analysisStage = "创作人格提炼：生成中"))
        }
        roleNode("persona-copy-writing").assertIsEnabled()
        roleNode("persona-edit-writing").assertIsNotEnabled()
        roleNode("persona-restore-writing").assertIsNotEnabled()
        roleNode("persona-compose-writing").assertIsNotEnabled()
        roleNode("persona-pause").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, pauses) }
    }

    @Test
    fun compositionDialogSelectsConfiguredModelAndExplainsCostsAndReplacement() {
        var requested: Long? = null
        val models = listOf(AiModel(id = 2, providerId = 1, name = "writing-model"))
        compose.setContent { MaterialTheme { PersonaComposeDialog(profile.copy(analysisModelId = 2), models, emptyList(), true, false, {}, { requested = it }) } }
        val dialog = isDialog() and hasAnyDescendant(hasTestTag("persona-confirm-compose"))
        compose.onNode(hasText("消耗模型额度", substring = true) and hasAnyAncestor(dialog)).performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("当前人工修订会保留", substring = true) and hasAnyAncestor(dialog)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("persona-model-scene").assertDoesNotExist()
        compose.onNodeWithTag("persona-model-compose").assertDoesNotExist()
        compose.onNodeWithTag("persona-confirm-compose").assertIsDisplayed().assertIsEnabled().performClick()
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

    private fun roleNode(tag: String): SemanticsNodeInteraction = lazyNode("persona-detail-Overview", tag)

    private fun lazyNode(listTag: String, tag: String): SemanticsNodeInteraction {
        // First compose the target item, then bring the actual control into view inside a tall card.
        compose.onNodeWithTag(listTag).performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
    }

    private fun writingReport(text: String = "你让人物面对自己选择的后果。", editedText: String? = null): CreativePersonaAnalysis =
        analysis.copy(rawResultJson = CreativePersonaWritingPersona.put("{}", PersonaWritingPersona(text = text, editedText = editedText, material = "内部素材")))

    private val profile = CreativePersonaProfile(id = 1, name = "测试档案", workTitle = "测试作品", sourceContentRef = "source.txt", wordCount = 20, chapterCount = 1)
    private val chapter = CreativePersonaChapter(id = 1, profileId = 1, chapterIndex = 0, title = "第一章", startOffset = 0, endOffset = 20, wordCount = 20)
    private val scene = CreativePersonaScene(id = 1, profileId = 1, chapterId = 1, sceneIndex = 0, startOffset = 0, endOffset = 20, wordCount = 20)
    private val analysis = CreativePersonaAnalysis(profileId = 1, profileSummary = "旧分析总结", dimensionsJson = "{}", motifsJson = "[]", contradictionsJson = "[]", emotionalTone = "", rawResultJson = "{}")
}
