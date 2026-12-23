package com.lianwenqi.app.creativepersona.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import com.lianwenqi.app.creativepersona.service.PersonaAnalysisDocument
import com.lianwenqi.app.creativepersona.service.PersonaCoverage
import com.lianwenqi.app.creativepersona.service.PersonaDocuments
import com.lianwenqi.app.creativepersona.service.CreativePersonaWritingPersona
import com.lianwenqi.app.creativepersona.service.PersonaWritingPersona
import com.lianwenqi.app.creativepersona.data.*
import com.lianwenqi.app.creativepersona.service.PersonaEvidenceLink
import com.lianwenqi.app.creativepersona.service.PersonaInsight
import com.lianwenqi.app.data.PersonaPreferences
import com.lianwenqi.app.data.entity.AiModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Safe synthetic fixtures only: no app repository, provider, memory or network is constructed. */
@RunWith(AndroidJUnit4::class)
class CreativePersonaV3UiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun globalScopesKeepTheirChoicesWhenDisabledAt320dpAndDoubleFontScale() {
        val preferences = mutableStateOf(PersonaPreferences(enabled = false, summary = true, body = true, chat = true))
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Box(Modifier.width(320.dp).fillMaxHeight()) {
                        PersonaGlobalSettingsContent(preferences.value, emptyList(), emptyList(), false,
                            onEnabled = { preferences.value = preferences.value.copy(enabled = it) }, onScope = { _, _ -> },
                            onTarget = {}, onReview = {}, onOpenProfile = {})
                    }
                }
            }
        }
        capture("11-global-dark-320-large", compose.onNodeWithTag("persona-global-settings"))
        lazyNode("persona-global-settings", "persona-global-enabled").assertIsOff().performClick()
        compose.runOnIdle { assertTrue(preferences.value.enabled); assertTrue(preferences.value.summary); assertTrue(preferences.value.body); assertTrue(preferences.value.chat); assertFalse(preferences.value.agentChat) }
        lazyNode("persona-global-settings", "persona-scope-SUMMARY").assertIsOn()
        lazyNode("persona-global-settings", "persona-scope-BODY").assertIsOn()
        lazyNode("persona-global-settings", "persona-scope-AGENT_CHAT").assertIsOff()
        lazyNode("persona-global-settings", "persona-scope-CHAT").assertIsOn()
        compose.runOnIdle { preferences.value = preferences.value.copy(summary = false, body = false, chat = false) }
        lazyNode("persona-global-settings", "persona-scope-summary")
        compose.onNodeWithText("当前没有场景使用人格").assertIsDisplayed()
    }

    @Test fun fourAnalysisTabsAndInsightActionsRemainReachableAt360dpWithLargeText() {
        val document = PersonaAnalysisDocument(originalReport = "人格同时关注独立成长与被需要的愿望。", insights = listOf(
            PersonaInsight("core", category = "CORE", title = "独立与联结", originalText = "人物希望被需要，也害怕失去独立。"),
            PersonaInsight("psych", category = "PSYCHOLOGY", title = "对不可替代性的探索性假设", originalText = "可能将独立成长与被需要的愿望放在同一关系中检验。", enabled = false, hypothesis = true),
            PersonaInsight("value", category = "HUMANITY", title = "承认人物立场的差别", originalText = "人物可以拒绝创作者偏好的选择。")), coverage = PersonaCoverage(total = 3, complete = 2, restricted = 1), roleSourceRevision = 1)
        val raw = PersonaDocuments.put(CreativePersonaWritingPersona.put("{}", PersonaWritingPersona("你关注独立与联结之间的矛盾。")), document)
        val details = CreativePersonaDetails(profile = CreativePersonaProfile(id = 1, name = "合成画像", workTitle = "合成作品", status = "COMPLETED"),
            analysis = CreativePersonaAnalysis(profileId = 1, profileSummary = document.report, dimensionsJson = "{}", motifsJson = "[]", contradictionsJson = "[]", emotionalTone = "", rawResultJson = raw))
        var changed: String? = null
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                MaterialTheme {
                    Box(Modifier.width(360.dp).fillMaxHeight()) {
                        CreativePersonaDetailContent(details, false, onStart = {}, onPause = {}, onResume = {}, onCancel = {},
                            onEditInsight = { id, _, enabled, _ -> if (enabled == true) changed = id })
                    }
                }
            }
        }
        for (tab in PersonaTab.entries) {
            compose.onNodeWithTag("persona-tab-${tab.name}").assertIsDisplayed().performClick()
            compose.onNodeWithTag("persona-detail-${tab.name}").assertIsDisplayed()
            capture("12-analysis-${tab.name}-360-large", compose.onNodeWithTag("persona-detail-${tab.name}"))
            if (tab == PersonaTab.Psychology) {
                lazyNode("persona-detail-Psychology", "persona-insight-expand-psych").performClick()
                lazyNode("persona-detail-Psychology", "persona-insight-toggle-psych").performClick()
                compose.runOnIdle { assertEquals("psych", changed) }
                lazyNode("persona-detail-Psychology", "persona-insight-edit-psych").assertIsEnabled()
            }
        }
    }

    private fun lazyNode(listTag: String, tag: String): SemanticsNodeInteraction {
        // Locate a lazy item before scrolling its actual control into the viewport.
        compose.onNodeWithTag(listTag).performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
    }

    private fun capture(name: String, node: SemanticsNodeInteraction) {
        if (InstrumentationRegistry.getArguments().getString("personaScreenshots") != "true") return
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir("persona-ui-review"))
        directory.mkdirs()
        File(directory, "$name.png").outputStream().use { stream ->
            node.captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
    }

    @Test fun replacingAnotherProfileBindingRequiresOldToNewConfirmation() {
        val target = CreativePersonaProfile(id = 2, name = "新人格", workTitle = "作品乙")
        val old = CreativePersonaProfile(id = 1, name = "旧人格", workTitle = "作品甲")
        val models = listOf(AiModel(id = 8, providerId = 1, name = "文本模型", creativePersonaProfileId = old.id))
        var selected: Set<Long>? = null
        compose.setContent { MaterialTheme { PersonaBindingDialog(target, models, listOf(old, target), false, {}, { selected = it }) } }
        val selectionDialog = isDialog() and hasAnyDescendant(hasTestTag("persona-check-bindings"))
        compose.onNode(hasTestTag("persona-scope-binding-8") and hasAnyAncestor(selectionDialog))
            .performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertNull(selected) }
        compose.onNodeWithTag("persona-check-bindings").assertIsDisplayed().assertIsEnabled().performClick()
        val confirmationDialog = isDialog() and hasAnyDescendant(hasTestTag("persona-confirm-bindings"))
        compose.onNode(hasText("确认模型绑定变更") and hasAnyAncestor(confirmationDialog)).assertIsDisplayed()
        compose.onNode(hasText("旧人格 → 新人格") and hasAnyAncestor(confirmationDialog))
            .performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertNull(selected); assertEquals(1L, models.single().creativePersonaProfileId) }
        compose.onNode(hasTestTag("persona-confirm-bindings") and hasAnyAncestor(confirmationDialog))
            .assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(setOf(8L), selected) }
    }

    @Test fun comparisonConfirmsTwoRequestsAndRetriesOnlyTheChosenBranch() {
        val state = mutableStateOf(PersonaTrialState(modelId = 3, comparison = true, input = "禁止爱情线，写师徒关系"))
        var sends = 0
        var retry: Pair<Long, Boolean>? = null
        compose.setContent {
            MaterialTheme {
                PersonaTrialContent("临时人格", state.value, listOf(AiModel(id = 3, providerId = 1, name = "基础模型", creativePersonaProfileId = 99)), emptyList(),
                    onInput = {}, onModel = {}, onComparison = {}, onSend = { sends++ }, onCancel = {}, onClear = {},
                    onRetry = { id, branch -> retry = id to branch }, onContinue = { _, _ -> }, onClose = {})
            }
        }
        lazyNode("persona-trial", "persona-trial-send").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(0, sends) }
        val costDialog = isDialog() and hasAnyDescendant(hasText("确认对照试演费用"))
        compose.onNode(hasText("确认对照试演费用") and hasAnyAncestor(costDialog)).assertIsDisplayed()
        compose.onNode(hasText("共两次模型请求", substring = true) and hasAnyAncestor(costDialog))
            .performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("确认两次请求") and hasClickAction() and hasAnyAncestor(costDialog))
            .assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(1, sends)
            state.value = state.value.copy(input = "", rounds = listOf(PersonaTrialRound(1, 3, "约束", "当前人格", emptyList(), true,
                baseline = PersonaTrialBranch(error = "网络暂不可用"), withPersona = PersonaTrialBranch(text = "完整人格回答"))))
        }
        lazyNode("persona-trial", "persona-trial-retry-1-baseline").assertIsEnabled().performClick()
        compose.runOnIdle { assertNull(retry) }
        val retryDialog = isDialog() and hasAnyDescendant(hasText("确认重试") and hasClickAction())
        compose.onNode(hasText("只重试无人格分支", substring = true) and hasAnyAncestor(retryDialog))
            .performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("确认重试") and hasClickAction() and hasAnyAncestor(retryDialog))
            .assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1L to false, retry) }
    }

    @Test fun unfinishedRoleCandidateIsReadableButCannotBeAdopted() {
        var adopted = false
        compose.setContent {
            MaterialTheme { PersonaRoleCandidateDialog(PersonaRoleCandidateSnapshot("snapshot", "人工保留正文", "未完成候选草稿", isDraft = true), false, {}, { _, _ -> adopted = true }) }
        }
        compose.onNodeWithTag("persona-candidate-new").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("未完成草稿，暂不能采用", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("persona-candidate-accept").performScrollTo().assertIsNotEnabled()
        compose.runOnIdle { assertFalse(adopted) }
    }

    @Test fun missingAnalysisModelsDisableStart() {
        compose.setContent {
            MaterialTheme {
                PersonaStartDialog(CreativePersonaProfile(id = 1, name = "档案", workTitle = "作品"), emptyList(), emptyList(),
                    false, false, {}) { _, _ -> error("缺少配置时不能启动") }
            }
        }
        compose.onNodeWithTag("persona-confirm-start").assertIsNotEnabled()
        compose.onNodeWithText("请返回创作人格首页配置有效的分析模型。").assertIsDisplayed()
    }
}
