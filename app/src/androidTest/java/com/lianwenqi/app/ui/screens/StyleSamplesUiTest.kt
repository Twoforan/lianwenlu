package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.StyleSampleStyleStats
import com.lianwenqi.app.data.entity.StyleProfile
import com.lianwenqi.app.data.entity.StyleSampleRecord
import com.lianwenqi.app.ui.theme.AppTypography
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Pure Compose fixtures and callbacks only: never opens the user's database or imports real files. */
@RunWith(AndroidJUnit4::class)
class StyleSamplesUiTest {
    @get:Rule val compose = createComposeRule()

    private val profiles = listOf(
        StyleProfile(id = 11L, name = "冷峻叙事"),
        StyleProfile(id = 22L, name = "明快对白")
    )
    private val samples = listOf(
        StyleSampleRecord(id = 101L, styleProfileId = 11L, fileName = "雨夜片段.txt", format = "TXT", charCount = 624),
        StyleSampleRecord(id = 102L, fileName = "午后对白.docx", format = "DOCX", charCount = 238)
    )
    private val stats = mapOf(
        101L to StyleSampleStyleStats(chunkCount = 4, markedChunkCount = 3, tagCount = 5),
        102L to StyleSampleStyleStats(chunkCount = 2, markedChunkCount = 0, tagCount = 0)
    )

    @Test
    fun emptySamplesOfferBothImportEntrypointsAndProfileManagement() {
        var imports = 0
        var managementCalls = 0
        var selectedProfile: Long? = null
        var showManage by mutableStateOf(false)
        compose.setContent {
            TestTheme {
                SamplesPage(
                    rows = emptyList(), onImport = { imports++ },
                    onManage = { managementCalls++; showManage = true }
                )
                if (showManage) {
                    StyleProfileActionDialog(
                        title = "管理档案样本", subtitle = "导入、绑定 / 解绑、标签分析与片段预览",
                        profiles = profiles, onPick = { selectedProfile = it; showManage = false },
                        onDismiss = { showManage = false }
                    )
                }
            }
        }
        compose.onNodeWithText("0 个样本").assertIsDisplayed()
        compose.onNodeWithTag("style-samples-empty").performScrollTo().assertIsDisplayed()
        saveScreenshot("style-samples-light-empty.png")
        compose.onNodeWithText("导入第一个样本").performScrollTo().performClick()
        compose.onNodeWithTag("style-samples-import").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(2, imports) }
        compose.onNodeWithTag("style-samples-manage").performScrollTo().performClick()
        compose.onNodeWithTag("style-sample-manage-dialog").assertIsDisplayed()
        compose.onNodeWithText(profiles[1].name).performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(1, managementCalls)
            assertEquals(22L, selectedProfile)
        }
        compose.onNodeWithTag("style-sample-manage-dialog").assertDoesNotExist()
    }

    @Test
    fun sampleCountsComeFromRowsAndNestedBindingDoesNotOpenDetails() {
        val opened = mutableListOf<Long>()
        val bound = mutableListOf<StyleSampleRecord>()
        compose.setContent {
            TestTheme {
                SamplesPage(onOpen = { opened += it }, onBind = { bound += it })
            }
        }
        compose.onNodeWithText("2 个样本").assertIsDisplayed()
        compose.onNodeWithText("已绑定 1 · 未绑定 1").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(samples[0].fileName, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("TXT · 624 字符 · 4 个片段", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("已标记 3 / 4 段", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("5 个标签", useUnmergedTree = true).assertIsDisplayed()
        saveScreenshot("style-samples-light-data.png")
        compose.onNodeWithTag("style-sample-bind-101").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(samples[0]), bound)
            assertTrue("绑定徽标不能透传为详情点击", opened.isEmpty())
        }
        compose.onNodeWithText(samples[0].fileName, useUnmergedTree = true).performScrollTo().performClick()
        compose.onNodeWithText(samples[1].fileName, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("DOCX · 238 字符 · 2 个片段", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("尚未分析标签", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("style-sample-bind-102").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(101L), opened)
            assertEquals(samples, bound)
        }
    }

    @Test
    fun importRejectsWhitespaceAndReturnsExactNameAndBodyBeforeDismissal() {
        var fileRequests = 0
        var pasted: Pair<String, String>? = null
        val events = mutableListOf<String>()
        val name = "  雨夜摘录  "
        val body = "他推开门，雨声一下子涌了进来。\n\n她没有抬头，只把杯子往前推了推。"
        compose.setContent {
            TestTheme {
                ImportSampleDialog(
                    busy = false, onPickFile = { fileRequests++ },
                    onPaste = { title, text -> pasted = title to text; events += "paste" },
                    onDismiss = { events += "dismiss" }
                )
            }
        }
        compose.onNodeWithTag(SUBMIT).assertIsNotEnabled()
        compose.onNodeWithTag(BODY).performScrollTo().performTextReplacement(" \n\t ")
        compose.onNodeWithTag(SUBMIT).assertIsNotEnabled()
        compose.onNodeWithTag(PICK_FILE).performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(1, fileRequests)
            assertTrue(events.isEmpty())
        }
        compose.onNodeWithTag(NAME).performScrollTo().performTextReplacement(name)
        compose.onNodeWithTag(BODY).performScrollTo().performTextReplacement(body)
        compose.onNodeWithText("${body.length} 字符", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(SUBMIT).assertIsDisplayed().assertIsEnabled()
        saveScreenshot("style-samples-light-import.png", IMPORT_DIALOG)
        compose.onNodeWithTag(SUBMIT).performClick()
        compose.runOnIdle {
            assertEquals(name to body, pasted)
            assertEquals(listOf("paste", "dismiss"), events)
        }
    }

    @Test
    fun busyImportLocksFileFieldsCloseAndSubmitWithoutLosingDraft() {
        var busy by mutableStateOf(false)
        var fileRequests = 0
        var submissions = 0
        var dismissals = 0
        compose.setContent {
            TestTheme {
                ImportSampleDialog(
                    busy = busy, onPickFile = { fileRequests++ },
                    onPaste = { _, _ -> submissions++ }, onDismiss = { dismissals++ }
                )
            }
        }
        compose.onNodeWithTag(NAME).performScrollTo().performTextReplacement("正在导入的摘录")
        compose.onNodeWithTag(BODY).performScrollTo().performTextReplacement("需要保留的样本文字。")
        compose.onNodeWithTag(SUBMIT).assertIsEnabled()
        compose.runOnIdle { busy = true }
        compose.onNodeWithTag(NAME).performScrollTo().assertIsNotEnabled().assertTextContains("正在导入的摘录")
        compose.onNodeWithTag(BODY).performScrollTo().assertIsNotEnabled().assertTextContains("需要保留的样本文字。")
        compose.onNodeWithTag(PICK_FILE).performScrollTo().assertIsNotEnabled().performTouchInput { click() }
        compose.onNodeWithContentDescription("关闭导入文风样本").assertIsNotEnabled().performTouchInput { click() }
        compose.onNodeWithTag(SUBMIT).assertIsNotEnabled().performTouchInput { click() }
        compose.onNodeWithText("正在解析样本并生成片段向量，请稍候…").assertIsDisplayed()
        saveScreenshot("style-samples-import-busy.png", IMPORT_DIALOG)
        compose.runOnIdle {
            assertEquals(0, fileRequests)
            assertEquals(0, submissions)
            assertEquals(0, dismissals)
            busy = false
        }
        compose.onNodeWithTag(NAME).performScrollTo().assertIsEnabled().assertTextContains("正在导入的摘录")
        compose.onNodeWithTag(SUBMIT).assertIsEnabled()
        compose.onNodeWithContentDescription("关闭导入文风样本").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, dismissals) }
    }

    @Test
    fun bindingShowsCurrentProfileAndReturnsProfileOrNullWithoutImplicitDismissal() {
        var currentProfile by mutableStateOf<Long?>(11L)
        val picks = mutableListOf<Long?>()
        var dismissals = 0
        compose.setContent {
            TestTheme {
                StyleBindProfileDialog(
                    profiles = profiles, currentProfileId = currentProfile,
                    onPick = { picks += it; currentProfile = it }, onDismiss = { dismissals++ }
                )
            }
        }
        compose.onNode(hasText(profiles[0].name) and hasContentDescription("当前所属档案")).assertIsDisplayed()
        compose.onNodeWithText(profiles[1].name).performScrollTo().performClick()
        compose.onNode(hasText(profiles[1].name) and hasContentDescription("当前所属档案")).assertIsDisplayed()
        saveScreenshot("style-samples-light-bind.png", "style-sample-bind-dialog")
        compose.onNodeWithText("未绑定").performScrollTo().performClick()
        compose.onNode(hasText("未绑定") and hasContentDescription("当前所属档案")).assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(listOf<Long?>(22L, null), picks)
            assertEquals(0, dismissals)
        }
        compose.onNodeWithContentDescription("关闭选择所属档案").performClick()
        compose.runOnIdle { assertEquals(1, dismissals) }
    }

    @Test
    fun emptyProfileDialogsExplainNextStepAndStillAllowUnbindingAndClosing() {
        var bindingVisible by mutableStateOf(true)
        var managementVisible by mutableStateOf(true)
        var unbindCalls = 0
        var managementPicks = 0
        compose.setContent {
            TestTheme {
                if (bindingVisible) {
                    StyleBindProfileDialog(
                        profiles = emptyList(), currentProfileId = null,
                        onPick = { assertEquals(null, it); unbindCalls++ },
                        onDismiss = { bindingVisible = false }
                    )
                } else if (managementVisible) {
                    StyleProfileActionDialog(
                        title = "管理档案样本", subtitle = "按档案管理样本",
                        profiles = emptyList(), onPick = { managementPicks++ },
                        onDismiss = { managementVisible = false }
                    )
                }
            }
        }
        compose.onNodeWithText("还没有文风档案，请先在「档案」页签新建。").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("未绑定").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, unbindCalls) }
        compose.onNodeWithContentDescription("关闭选择所属档案").performClick()
        compose.onNodeWithText("还没有文风档案").assertIsDisplayed()
        compose.onNodeWithText("请先在「档案」页签新建，再为档案添加样本。").assertIsDisplayed()
        saveScreenshot("style-samples-manage-empty.png", "style-sample-manage-dialog")
        compose.onNodeWithContentDescription("关闭管理档案样本").performClick()
        compose.onNodeWithTag("style-sample-manage-dialog").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, managementPicks) }
    }

    @Test
    fun darkDoubleFontKeepsPageImportFooterAndLongProfileListReachable() {
        val manyProfiles = profiles + (1L..18L).map {
            StyleProfile(id = 100L + it, name = "第 ${it} 份文风档案：人物对白与长篇叙事节奏".repeat(3))
        }
        val longSampleName = "很长的样本标题：雨夜人物对白与细腻心理描写".repeat(4) + ".txt"
        val longTitleRows = samples.mapIndexed { index, sample ->
            if (index == 0) sample.copy(fileName = longSampleName) else sample
        }
        var showImport by mutableStateOf(false)
        var showBind by mutableStateOf(false)
        var selectedProfile: Long? = null
        compose.setContent {
            TestTheme(dark = true, fontScale = 2f) {
                SamplesPage(
                    rows = longTitleRows, profileRows = manyProfiles, onImport = { showImport = true },
                    onBind = { showBind = true }
                )
                if (showImport) {
                    ImportSampleDialog(
                        busy = false, onPickFile = {}, onPaste = { _, _ -> },
                        onDismiss = { showImport = false }
                    )
                }
                if (showBind) {
                    StyleBindProfileDialog(
                        profiles = manyProfiles, currentProfileId = 11L,
                        onPick = { selectedProfile = it; showBind = false },
                        onDismiss = { showBind = false }
                    )
                }
            }
        }
        compose.onNodeWithText("我的文风样本").assertIsDisplayed()
        compose.onNodeWithTag("style-samples-manage").performScrollTo().assertIsDisplayed()
        saveScreenshot("style-samples-dark-double-font-page.png")
        compose.onNodeWithTag("style-sample-101").performScrollTo().assertIsDisplayed()
        assertAtMostTwoLines(longSampleName)
        compose.onNodeWithTag("style-sample-bind-101").assertIsDisplayed()
        assertInside("style-sample-101", compose.onNodeWithTag("style-sample-bind-101"))
        saveScreenshot("style-samples-dark-double-font-long-title.png")
        compose.onNodeWithTag("style-samples-import").performScrollTo().performClick()
        compose.onNodeWithTag(PICK_FILE).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(NAME).performScrollTo().assertIsDisplayed().performTextReplacement("大字体样本")
        compose.onNodeWithTag(BODY).performScrollTo().assertIsDisplayed()
            .performTextReplacement("窄屏和大字体下仍可粘贴和检查正文。")
        compose.onNodeWithTag(SUBMIT).assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithContentDescription("关闭导入文风样本").assertIsDisplayed()
        assertInside(IMPORT_DIALOG, compose.onNodeWithTag(SUBMIT))
        assertInside(IMPORT_DIALOG, compose.onNodeWithContentDescription("关闭导入文风样本"))
        val footerTop = compose.onNodeWithTag(SUBMIT).fetchSemanticsNode().boundsInRoot.top
        val closeBottom = compose.onNodeWithContentDescription("关闭导入文风样本").fetchSemanticsNode().boundsInRoot.bottom
        assertTrue("固定标题和底部提交按钮不能重叠", closeBottom <= footerTop)
        saveScreenshot("style-samples-dark-double-font-import.png", IMPORT_DIALOG)
        compose.onNodeWithContentDescription("关闭导入文风样本").performClick()
        compose.onNodeWithTag("style-sample-bind-101").performScrollTo().performClick()
        compose.onNodeWithText(manyProfiles.last().name).performScrollTo().assertIsDisplayed()
        assertAtMostTwoLines(manyProfiles.last().name)
        compose.onNodeWithContentDescription("关闭选择所属档案").assertIsDisplayed()
        assertInside("style-sample-bind-dialog", compose.onNodeWithContentDescription("关闭选择所属档案"))
        assertInside("style-sample-bind-dialog", compose.onNodeWithText(manyProfiles.last().name))
        saveScreenshot("style-samples-dark-double-font-bind.png", "style-sample-bind-dialog")
        compose.onNodeWithText(manyProfiles.last().name).performClick()
        compose.runOnIdle { assertEquals(manyProfiles.last().id, selectedProfile) }
        compose.onNodeWithTag("style-sample-bind-dialog").assertDoesNotExist()
    }

    @Test
    fun savedDraftRestoresAndProfileImportExplainsAutomaticBinding() {
        val restoration = StateRestorationTester(compose)
        val name = "重建后保留的摘录"
        val body = "第一段需要原样保留。\n\n第二段也不能因重建丢失。"
        var pasted: Pair<String, String>? = null
        restoration.setContent {
            TestTheme {
                ImportSampleDialog(
                    busy = false, onPickFile = {}, onPaste = { title, text -> pasted = title to text },
                    onDismiss = {}, targetProfileName = profiles[0].name
                )
            }
        }
        compose.onNodeWithTag(NAME).performScrollTo().performTextReplacement(name)
        compose.onNodeWithTag(BODY).performScrollTo().performTextReplacement(body)
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag(NAME).performScrollTo().assertTextContains(name)
        compose.onNodeWithTag(BODY).performScrollTo().assertTextContains(body)
        compose.onNodeWithText("导入后自动绑定「${profiles[0].name}」，标签可稍后分析。", substring = true)
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("导入后为「未绑定 / 未分析」", substring = true).assertDoesNotExist()
        compose.onNodeWithTag(SUBMIT).assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(name to body, pasted) }
    }

    @Composable
    private fun TestTheme(dark: Boolean = false, fontScale: Float = 1f, content: @Composable () -> Unit) {
        val density = LocalDensity.current.density
        CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme(), typography = AppTypography) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.TopCenter) {
                    content()
                }
            }
        }
    }

    @Composable
    private fun SamplesPage(
        rows: List<StyleSampleRecord> = samples,
        profileRows: List<StyleProfile> = profiles,
        onImport: () -> Unit = {}, onManage: () -> Unit = {},
        onOpen: (Long) -> Unit = {}, onBind: (StyleSampleRecord) -> Unit = {}
    ) {
        val palette = rememberStyleSettingsPalette()
        Column(
            Modifier.width(320.dp).fillMaxHeight().background(palette.page).testTag(PAGE)
                .verticalScroll(rememberScrollState()).padding(16.dp)
        ) {
            StyleSamplesTab(
                profiles = profileRows, samples = rows, sampleStats = stats, palette = palette,
                onImport = onImport, onManage = onManage, onOpenSampleStyle = onOpen, onBindSample = onBind
            )
        }
    }

    private fun assertAtMostTwoLines(text: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue("长标题必须提供可检查的文本布局", layouts.isNotEmpty())
        layouts.forEach { layout ->
            assertTrue("长标题不能挤占操作区，实际 ${layout.lineCount} 行", layout.lineCount in 1..2)
        }
    }

    private fun assertInside(containerTag: String, child: SemanticsNodeInteraction) {
        val container = compose.onNodeWithTag(containerTag).fetchSemanticsNode().boundsInRoot
        val bounds = child.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("操作或标题必须完整位于 $containerTag 内", bounds.width > 0f && bounds.height > 0f &&
            bounds.left >= container.left - 1f && bounds.right <= container.right + 1f &&
            bounds.top >= container.top - 1f && bounds.bottom <= container.bottom + 1f)
    }

    private fun saveScreenshot(name: String, tag: String = PAGE) {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir("ui-test-screenshots"))
        check(directory.isDirectory || directory.mkdirs())
        val bitmap = compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        File(directory, name).outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private companion object {
        const val PAGE = "style-samples-test-page"
        const val IMPORT_DIALOG = "style-sample-import-dialog"
        const val NAME = "style-sample-name"
        const val BODY = "style-sample-text"
        const val PICK_FILE = "style-sample-pick-file"
        const val SUBMIT = "style-sample-paste-submit"
    }
}
