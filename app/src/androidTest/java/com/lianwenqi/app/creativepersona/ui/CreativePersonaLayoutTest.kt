package com.lianwenqi.app.creativepersona.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.creativepersona.data.CreativePersonaAnalysis
import com.lianwenqi.app.creativepersona.data.CreativePersonaChapter
import com.lianwenqi.app.creativepersona.data.CreativePersonaDetails
import com.lianwenqi.app.creativepersona.data.CreativePersonaHistory
import com.lianwenqi.app.creativepersona.data.CreativePersonaProfile
import com.lianwenqi.app.creativepersona.data.CreativePersonaScene
import com.lianwenqi.app.creativepersona.service.CreativePersonaWritingPersona
import com.lianwenqi.app.creativepersona.service.PersonaWritingPersona
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Layout regressions use synthetic data and never issue model requests or edit the user's database. */
@RunWith(AndroidJUnit4::class)
class CreativePersonaLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun libraryAndDetailKeepNavigationReachableAcrossThemesAndLargeFonts() {
        val dark = mutableStateOf(false)
        val showLibrary = mutableStateOf(true)
        val scale = mutableStateOf(1f)
        compose.setContent {
            ReviewTheme(dark.value, scale.value) {
                if (showLibrary.value) CreativePersonaListContent(
                    profiles = listOf(profile, profile.copy(id = 2, name = "山海之间", workTitle = "山海之间", status = "PAUSED", progress = 46)),
                    busy = false, onCreate = {}, onOpen = {}, onRename = {}, onDelete = {}
                ) else CreativePersonaDetailContent(
                    details = details, busy = false, onStart = {}, onPause = {}, onResume = {}, onCancel = {}, onSource = { _, _, _ -> }
                )
            }
        }
        compose.onNodeWithTag("persona-create").assertIsDisplayed()
        capture("01-library-light", compose.onNodeWithTag("persona-library"))
        compose.runOnIdle { dark.value = true; scale.value = 1.5f }
        compose.onNodeWithTag("persona-create").assertIsDisplayed()
        capture("02-library-dark-large", compose.onNodeWithTag("persona-library"))
        compose.runOnIdle { showLibrary.value = false; dark.value = false; scale.value = 1f }
        compose.onNodeWithTag("persona-copy-writing").assertIsDisplayed()
        capture("03-persona-light", compose.onNodeWithTag("persona-detail-Overview"))
        compose.onNodeWithTag("persona-tab-Work").performClick()
        compose.onNodeWithTag("persona-detail-Work").performScrollToNode(hasTestTag("persona-chapter-source-1"))
        compose.onNodeWithTag("persona-chapter-source-1").assertIsDisplayed()
        capture("04-work-light", compose.onNodeWithTag("persona-detail-Work"))
        compose.runOnIdle { dark.value = true; scale.value = 1.5f }
        compose.onNodeWithTag("persona-tab-History").assertIsDisplayed().performClick()
        compose.onNodeWithTag("persona-detail-History").performScrollToNode(hasTestTag("persona-history-open-1"))
        compose.onNodeWithTag("persona-history-open-1").assertIsDisplayed()
        capture("05-history-dark-large", compose.onNodeWithTag("persona-detail-History"))
    }

    @Test
    fun createFooterStaysVisibleAndReplacementPreservesOnlyUserEditedNames() {
        val imported = mutableStateOf<PersonaImportedWork?>(PersonaImportedWork("春山来信.txt", "第一章 雨后的书店\n\n" + source))
        compose.setContent { ReviewTheme(dark = true, scale = 1.5f) { PersonaCreateDialog(imported.value, false, {}, {}) { _, _, _ -> } } }
        compose.onNodeWithTag("persona-confirm-create").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithTag("persona-new-name").performScrollTo().performTextReplacement("手动命名的创作档案")
        compose.runOnIdle { imported.value = PersonaImportedWork("山海之间.epub", source) }
        compose.onNodeWithTag("persona-new-name").performScrollTo().assertTextEquals("档案名称", "手动命名的创作档案")
        compose.onNodeWithTag("persona-new-title").performScrollTo().assertTextEquals("作品名称", "山海之间")
        compose.onNodeWithTag("persona-confirm-create").assertIsDisplayed().assertIsEnabled()
        capture("06-create-dark-large", compose.onNode(isDialog()))
    }

    @Test
    fun changedWritingNeedsExplicitDiscardAndSavingRetainsExactDraft() {
        var closed = 0
        var saved: String? = null
        compose.setContent { ReviewTheme { PersonaWritingEditor("原稿", false, { closed++ }) { saved = it } } }
        val draft = "  你让人物为自己的选择付出代价。\n\n保留矛盾，也保留转变的可能。😀"
        compose.onNodeWithTag("persona-writing-editor").performClick().performTextReplacement(draft)
        compose.onNodeWithTag("persona-save-writing").assertIsDisplayed().assertIsEnabled()
        capture("07-editor-light", compose.onNode(isDialog()))
        compose.onNodeWithTag("persona-dialog-close").performClick()
        compose.onNodeWithText("放弃未保存的修改").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, closed) }
        compose.onAllNodesWithText("取消").onLast().performClick()
        compose.onNodeWithTag("persona-save-writing").performClick()
        compose.runOnIdle { assertEquals(draft, saved); assertEquals(0, closed) }
    }

    @Test
    fun historyPagingResetsTheReadingPositionAndSourcePreservesHighlight() {
        val showHistory = mutableStateOf(true)
        val history = CreativePersonaHistory(id = 1, profileId = 1, version = 2,
            payloadJson = """{"creative_persona_analysis":[{"text":"${"旧稿中，人物不断作出选择。".repeat(900)}"}]}""")
        compose.setContent {
            ReviewTheme {
                if (showHistory.value) PersonaHistoryDialog(history, {})
                else PersonaSourceDialog(PersonaSourceLocation("第一章 · 原文", "第一章 雨后的书店", source, 0, 0, 28), {})
            }
        }
        compose.onNodeWithTag("persona-history-reader").performTouchInput { swipeUp() }
        val before = compose.onNodeWithTag("persona-history-reader").fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue(before.value() > 0f)
        compose.onNodeWithTag("persona-history-next").performClick()
        val after = compose.onNodeWithTag("persona-history-reader").fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertEquals(0f, after.value(), .5f)
        capture("08-history-reader-light", compose.onNode(isDialog()))
        compose.runOnIdle { showHistory.value = false }
        compose.onNodeWithTag("persona-source-highlight").assertIsDisplayed()
        val text = compose.onNodeWithTag("persona-source-highlight").fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertTrue(text.spanStyles.any { it.start == 0 && it.end == 28 })
        capture("09-source-light", compose.onNode(isDialog()))
    }

    @Test
    fun modelSelectionAndConfirmationStayVisibleWithLongNames() {
        val models = listOf(AiModel(id = 1, providerId = 1, name = "fiction", alias = "用于长篇小说素材与人物关系分析的模型"))
        val providers = listOf(Provider(id = 1, name = "创作模型供应商", baseUrl = "https://example.invalid", apiKey = ""))
        compose.setContent { ReviewTheme { PersonaStartDialog(profile, models, providers, false, false, {}) { _, _ -> } } }
        compose.onNodeWithTag("persona-model-scene").performScrollTo().performClick()
        compose.onNodeWithTag("persona-model-scene-1").performClick()
        compose.onNodeWithTag("persona-model-work").performScrollTo().performClick()
        compose.onNodeWithTag("persona-model-work-1").performClick()
        compose.onNodeWithTag("persona-confirm-start").assertIsDisplayed().assertIsEnabled()
        capture("10-models-light", compose.onNode(isDialog()))
    }

    @Composable
    private fun ReviewTheme(dark: Boolean = false, scale: Float = 1f, content: @Composable () -> Unit) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
            MaterialTheme(colorScheme = if (dark) darkColorScheme(background = Color(0xFF17161C)) else lightColorScheme()) {
                Surface(Modifier.fillMaxSize(), color = if (dark) Color(0xFF17161C) else Color(0xFFF5F6FA), content = content)
            }
        }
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

    private val source = "雨停以后，她推开了旧书店的门。那些没能寄出的信，依旧夹在书页之间。\n\n他没有替她作出决定，只把钥匙留在了窗台上。\n\n".repeat(8)
    private val profile = CreativePersonaProfile(id = 1, name = "春山来信 · 创作人格", workTitle = "春山来信", wordCount = 128640,
        chapterCount = 24, status = "COMPLETED", progress = 100, sourceContentRef = "fixture.txt")
    private val report = CreativePersonaAnalysis(profileId = 1, profileSummary = "", dimensionsJson = "{}", motifsJson = "[]", contradictionsJson = "[]", emotionalTone = "",
        rawResultJson = CreativePersonaWritingPersona.put("{}", PersonaWritingPersona(text = "你以克制而敏锐的目光，写人与人之间尚未说出口的情感。\n\n人物与选择\n让人物的愿望与责任发生碰撞。他们不必总能做出正确选择，但每一次选择都应留下真实的代价。\n\n情节与节奏\n从日常细节中埋下变化，让冲突随着人物关系逐层展开。重要的转折来自人物的行动，而不只是偶然。\n\n表达与气息\n用具体的动作、物件和场景传递情绪，为读者保留感受与理解的空间。")))
    private val details = CreativePersonaDetails(profile = profile, analysis = report,
        chapters = listOf(CreativePersonaChapter(id = 1, profileId = 1, chapterIndex = 0, title = "第一章 雨后的书店", startOffset = 0, endOffset = source.length, wordCount = source.length,
            summary = "一封迟到的信，让两位故人在旧书店重新相遇。")),
        scenes = listOf(CreativePersonaScene(id = 1, profileId = 1, chapterId = 1, sceneIndex = 0, startOffset = 0, endOffset = source.length, wordCount = source.length, status = "COMPLETED", summary = "重逢之后，两人选择面对过去。")))
        .also { it.history = listOf(CreativePersonaHistory(id = 1, profileId = 1, version = 2)) }
}
