package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import android.view.View
import android.view.WindowInsets
import android.view.inspector.WindowInspector
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.OUTLINE_HEAD_LABEL
import com.lianwenqi.app.data.decodeOutlineFields
import com.lianwenqi.app.data.entity.OutlineCategory
import com.lianwenqi.app.data.entity.OutlineItem
import com.lianwenqi.app.ui.theme.AppTypography
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 直接渲染大纲与标签创建弹层；只使用内存模板和回调，不访问书库或模型服务。 */
@RunWith(AndroidJUnit4::class)
class BookDetailOutlineCreationUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun firstFieldIsRequiredAndSavingPreservesColonsAndRealLineBreaks() {
        val fixture = OutlineFixture()
        showOutline(fixture)
        compose.onNodeWithText("保存").assertIsNotEnabled()
        assertPlaceholderMatchesInput(OUTLINE_HEAD_LABEL, "输入条目在列表中显示的标题")
        field("梗概").performScrollTo().assertHeightIsEqualTo(44.dp)
        assertPlaceholderMatchesInput("梗概", "请输入梗概")
        field(OUTLINE_HEAD_LABEL).performScrollTo().performTextReplacement("   ")
        compose.onNodeWithText("保存").assertIsNotEnabled()

        val displayName = "第一卷 · 风起"
        val body = "线索：旧信的署名与师父相同\n人物：少年、守船人\n- 这仍属于同一段正文：不可拆成新的字段。"
        field(OUTLINE_HEAD_LABEL).performScrollTo().performTextReplacement(displayName)
        field("梗概").performScrollTo().performTextReplacement(body)
        compose.onNodeWithText("保存").assertIsEnabled()
        saveDialogImage("filled-light")
        compose.onNodeWithText("保存").performClick()

        compose.runOnIdle {
            val saved = fixture.saved.single()
            val expected = listOf(OUTLINE_HEAD_LABEL to displayName, "梗概" to body)
            assertEquals(expected, saved.map { it.name to it.value })
            assertEquals(expected, decodeOutlineFields(outlineContentOf(saved)))
            assertEquals(expected, parseOutlineFields(outlineContentOf(saved)))
            assertEquals(displayName, outlineTitleOf(saved))
            assertEquals(listOf(OutlineCategory.STORY.name), fixture.loadedCategories)
            assertTrue(fixture.savedTemplates.isEmpty())
            assertEquals(0, fixture.dismissCount)
        }
    }

    @Test
    fun customFieldsCanBeRenamedSavedAsTemplateAndDeletedOnlyAfterConfirmation() {
        val fixture = OutlineFixture()
        showOutline(fixture)
        field(OUTLINE_HEAD_LABEL).performScrollTo().performTextReplacement("江湖初遇")
        field("梗概").performScrollTo().performTextReplacement("少年在渡口得到第一条线索。")
        // 两个字段只有一个改名/删除入口，固定的首项始终没有这两个动作。
        compose.onAllNodesWithContentDescription("修改项名").assertCountEquals(1)
        compose.onAllNodesWithContentDescription("删除该项").assertCountEquals(1)

        compose.onNodeWithText("新增项+").performScrollTo().performClick()
        field("新增项").performScrollTo().assertHeightIsEqualTo(44.dp)
        assertPlaceholderMatchesInput("新增项", "请输入新增项")
        field("新增项").performTextReplacement(
            """
            第一行线索
            第二行人物
            第三行伏笔
            """.trimIndent()
        )
        val layouts = mutableListOf<TextLayoutResult>()
        field("新增项").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals("新增项应显示真实的三行内容", 3, layouts.single().lineCount)
        assertTrue("第三行内容应位于输入框可见高度内", layouts.single().getLineBottom(2) <= layouts.single().size.height)
        saveDialogImage("new-field-multiline-light")
        field("新增项").performTextReplacement("旧信上的印记将在第三卷再次出现。")
        compose.onAllNodesWithContentDescription("修改项名").assertCountEquals(2)
        compose.onAllNodesWithContentDescription("删除该项").assertCountEquals(2)
        compose.onAllNodesWithContentDescription("修改项名")[1].performScrollTo().performClick()
        field("字段名称").performScrollTo().performTextReplacement("伏笔")
        compose.onNodeWithContentDescription("完成").performScrollTo().performClick()
        field("伏笔").performScrollTo().assertTextContains("旧信上的印记将在第三卷再次出现。")
        compose.onNodeWithText("保存当前表").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(listOf(OUTLINE_HEAD_LABEL, "梗概", "伏笔")), fixture.savedTemplates)
            assertTrue(fixture.saved.isEmpty())
        }
        saveDialogImage("custom-fields-light")

        compose.onAllNodesWithContentDescription("删除该项")[1].performScrollTo().performClick()
        compose.onNodeWithText("删除字段").assertIsDisplayed()
        saveDialogImage("field-delete-confirmation")
        compose.onAllNodesWithText("取消").onLast().performClick()
        field("伏笔").performScrollTo().assertTextContains("旧信上的印记将在第三卷再次出现。")
        compose.onAllNodesWithContentDescription("删除该项").assertCountEquals(2)

        compose.onAllNodesWithContentDescription("删除该项")[1].performScrollTo().performClick()
        compose.onNodeWithText("删除").performClick()
        field("伏笔").assertDoesNotExist()
        compose.onAllNodesWithContentDescription("修改项名").assertCountEquals(1)
        compose.onAllNodesWithContentDescription("删除该项").assertCountEquals(1)
        field(OUTLINE_HEAD_LABEL).performScrollTo().assertTextContains("江湖初遇")
        compose.onNodeWithText("保存当前表").performScrollTo().performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            assertEquals(listOf(OUTLINE_HEAD_LABEL, "梗概"), fixture.savedTemplates.last())
            assertEquals(
                listOf(OUTLINE_HEAD_LABEL to "江湖初遇", "梗概" to "少年在渡口得到第一条线索。"),
                fixture.saved.single().map { it.name to it.value }
            )
            assertEquals(0, fixture.dismissCount)
        }
    }

    @Test
    fun labelRejectsBlankInputTrimsSubmissionAndCancelHasNoSaveSideEffect() {
        val visible = mutableStateOf(true)
        val confirmed = mutableListOf<String>()
        var dismissed = 0
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme(), typography = AppTypography) {
                if (visible.value) {
                    AddLabelDialog(
                        onDismiss = { dismissed++; visible.value = false },
                        onConfirm = { confirmed += it; visible.value = false }
                    )
                }
            }
        }
        compose.onNodeWithText("添加").assertIsNotEnabled()
        field("标签名称").performTextReplacement("   ")
        compose.onNodeWithText("添加").assertIsNotEnabled()
        field("标签名称").performTextReplacement("  伏笔  ")
        compose.onNodeWithText("添加").assertIsEnabled()
        saveDialogImage("label-light")
        compose.onNodeWithText("添加").performClick()
        compose.runOnIdle {
            assertEquals(listOf("伏笔"), confirmed)
            assertEquals(0, dismissed)
            visible.value = true
        }
        compose.onNodeWithText("添加").assertIsNotEnabled()
        field("标签名称").performTextReplacement("不会提交的标签")
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle {
            assertEquals(listOf("伏笔"), confirmed)
            assertEquals(1, dismissed)
        }
        field("标签名称").assertDoesNotExist()
    }

    @Test
    fun editingLegacyPlainTextKeepsTheStoredTitleAndWholeBodyInDarkMode() {
        val legacyBody = "- 这一行不是新的标题\n线索：旧信上有两种笔迹。\n人物：守船人没有承认自己的身份。\n\n结尾保留一整段正文。"
        val fixture = OutlineFixture(
            initial = OutlineItem(
                id = 77, bookId = 88, category = OutlineCategory.STORY.name,
                title = "原有条目名称", content = legacyBody
            )
        )
        showOutline(fixture, dark = true)
        field(OUTLINE_HEAD_LABEL).performScrollTo().assertTextContains("原有条目名称")
        field("内容").performScrollTo().assertTextContains(legacyBody)
        compose.onNodeWithText("保存").assertIsEnabled()
        saveDialogImage("legacy-edit-dark")
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            val saved = fixture.saved.single()
            assertEquals(
                listOf(OUTLINE_HEAD_LABEL to "原有条目名称", "内容" to legacyBody),
                decodeOutlineFields(outlineContentOf(saved))
            )
            assertEquals("原有条目名称", outlineTitleOf(saved))
            assertTrue(fixture.loadedCategories.isEmpty())
            assertTrue(fixture.savedTemplates.isEmpty())
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 30)
    fun characterFormKeepsLastFieldAndActionsAboveKeyboard() {
        verifyKeyboardLayout(editing = false, dark = false)
    }

    @Test
    @SdkSuppress(minSdkVersion = 30)
    fun worldFormWithLongCategoryAndBodyKeepsActionsAboveKeyboard() {
        verifyKeyboardLayout(editing = true, dark = true)
    }

    private fun verifyKeyboardLayout(editing: Boolean, dark: Boolean) {
        val names = listOf(OUTLINE_HEAD_LABEL, "基本信息", "外貌", "性格", "经历", "关系", "备注")
        val body = (1..20).joinToString("\n") { "第${it}行：这是用于验证长内容滚动的资料。" }
        val initial = if (editing) OutlineItem(
            id = 91, bookId = 88, category = OutlineCategory.STORY.name,
            title = "世界观资料", content = outlineContentOf(names.mapIndexed { index, name ->
                OutlineField(name, if (index == 0) "世界观资料" else body)
            })
        ) else null
        val fixture = OutlineFixture(initial = initial, template = names)
        showOutline(
            fixture, dark = dark,
            categoryLabel = if (editing) "世界观与历史地理风俗及势力设定".repeat(8) else "人设"
        )
        if (!editing) field(OUTLINE_HEAD_LABEL).performScrollTo().performTextReplacement("人设资料")
        saveDialogImage(if (editing) "world-before-keyboard" else "character-before-keyboard")
        field("备注").performScrollTo().performClick().performTextReplacement(body)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var dialogView: View? = null
        compose.waitUntil(timeoutMillis = 10_000) {
            var visible = false
            instrumentation.runOnMainSync {
                dialogView = WindowInspector.getGlobalWindowViews().lastOrNull { it.hasWindowFocus() }
                val insets = dialogView?.rootWindowInsets
                visible = insets?.isVisible(WindowInsets.Type.ime()) == true &&
                    insets.getInsets(WindowInsets.Type.ime()).bottom > 0
            }
            visible
        }
        compose.waitForIdle()
        field("备注").assertIsDisplayed().assertTextContains(body)
        compose.onNodeWithText("保存").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("取消").assertIsDisplayed()

        val bounds = compose.onNodeWithTag("outline-creation-dialog").fetchSemanticsNode().boundsInWindow
        val fieldBounds = field("备注").fetchSemanticsNode().boundsInWindow
        val saveBounds = compose.onNodeWithText("保存").fetchSemanticsNode().boundsInWindow
        instrumentation.runOnMainSync {
            val view = requireNotNull(dialogView)
            val insets = requireNotNull(view.rootWindowInsets)
            val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val ime = insets.getInsets(WindowInsets.Type.ime())
            val bottom = view.height - maxOf(safe.bottom, ime.bottom)
            assertTrue("IME must be visible", ime.bottom > 0)
            assertTrue("Dialog must stay below system bars", bounds.top >= safe.top)
            assertTrue("Dialog must stay inside screen width", bounds.left >= safe.left && bounds.right <= view.width - safe.right)
            assertTrue("Dialog must stay above keyboard", bounds.bottom <= bottom + 1)
            assertTrue("Last field must have a visible viewport", fieldBounds.height > 0 && fieldBounds.bottom <= bottom + 1)
            assertTrue("Save action must stay above keyboard", saveBounds.bottom <= bottom + 1)
        }
        val configuration = instrumentation.targetContext.resources.configuration
        val suffix = "${if (editing) "world" else "character"}-${configuration.screenWidthDp}x${configuration.screenHeightDp}-${configuration.fontScale}"
        val directory = requireNotNull(instrumentation.targetContext.getExternalFilesDir("ui-test-screenshots"))
        check(directory.isDirectory || directory.mkdirs())
        requireNotNull(instrumentation.uiAutomation.takeScreenshot()).let { bitmap ->
            File(directory, "book-outline-keyboard-$suffix.png").outputStream().use {
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            bitmap.recycle()
        }
        compose.onNodeWithText("新增项+").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("保存当前表").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            assertEquals(body, fixture.saved.single().last().value)
        }
    }

    private fun showOutline(fixture: OutlineFixture, dark: Boolean = false, categoryLabel: String = "故事") {
        compose.setContent {
            MaterialTheme(
                colorScheme = if (dark) darkColorScheme() else lightColorScheme(),
                typography = AppTypography
            ) {
                OutlineEditorDialog(
                    categoryKey = OutlineCategory.STORY.name,
                    categoryLabel = categoryLabel,
                    initial = fixture.initial,
                    loadFields = { category ->
                        fixture.loadedCategories += category
                        fixture.template
                    },
                    onSaveFields = { fixture.savedTemplates += it.toList() },
                    onDismiss = { fixture.dismissCount++ },
                    onSave = { fixture.saved += it.toList() }
                )
            }
        }
    }

    private fun assertPlaceholderMatchesInput(label: String, placeholder: String) {
        val inputLayouts = mutableListOf<TextLayoutResult>()
        val hintLayouts = mutableListOf<TextLayoutResult>()
        field(label).performScrollTo()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(inputLayouts) }
        compose.onNodeWithText(placeholder, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(hintLayouts) }
        assertEquals("占位文字与光标应使用相同字号", inputLayouts.single().layoutInput.style.fontSize,
            hintLayouts.single().layoutInput.style.fontSize)
        assertEquals("占位文字与光标应使用相同行高", inputLayouts.single().layoutInput.style.lineHeight,
            hintLayouts.single().layoutInput.style.lineHeight)
        val inputBounds = compose.onNodeWithTag("outline-input-text-$label", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val hintBounds = compose.onNodeWithText(placeholder, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertEquals("占位文字与输入首行基线应对齐", inputBounds.top + inputLayouts.single().firstBaseline,
            hintBounds.top + hintLayouts.single().firstBaseline, 1f)
    }

    // 字段卡片标题可能与输入框标签同名，只定位可输入节点，避免文本同名歧义。
    private fun field(label: String): SemanticsNodeInteraction =
        compose.onNode(hasSetTextAction() and (hasText(label) or hasContentDescription(label)))

    private fun saveDialogImage(name: String) {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir("ui-test-screenshots"))
        check(directory.isDirectory || directory.mkdirs())
        val bitmap = compose.onAllNodes(isDialog()).onLast().captureToImage().asAndroidBitmap()
        File(directory, "book-outline-create-$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private class OutlineFixture(
        val initial: OutlineItem? = null,
        val template: List<String> = listOf(OUTLINE_HEAD_LABEL, "梗概")
    ) {
        val loadedCategories = mutableListOf<String>()
        val savedTemplates = mutableListOf<List<String>>()
        val saved = mutableListOf<List<OutlineField>>()
        var dismissCount = 0
    }
}
