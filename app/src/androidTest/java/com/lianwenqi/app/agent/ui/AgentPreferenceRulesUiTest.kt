package com.lianwenqi.app.agent.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.view.WindowInsets
import android.view.inspector.WindowInspector
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.agent.rules.AgentPreferenceRule
import com.lianwenqi.app.agent.rules.AgentPreferenceRuleLimits
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 渲染真实规则弹窗；只用内存状态模拟 VM 回调，不读写用户规则或启动 Agent。 */
@RunWith(AndroidJUnit4::class)
class AgentPreferenceRulesUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun settingsWithoutModelsStillOpensGlobalRuleManagement() {
        val fixture = Fixture(listOf(rule(1, true), rule(2, false)))
        var managing by mutableStateOf(false)
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                if (managing) {
                    AgentPreferenceRulesDialog(
                        state = fixture.state,
                        onCreate = fixture::create,
                        onUpdate = fixture::update,
                        onSetEnabled = fixture::setEnabled,
                        onDelete = fixture::delete,
                        onClearError = { fixture.state = fixture.state.copy(error = null) },
                        onRetry = {},
                        onDismiss = { managing = false }
                    )
                } else {
                    AgentModelSettingsDialog(
                        models = emptyList(), providers = emptyList(), taskModelId = 0L, contentModelId = 0L,
                        onSelectTaskModel = {}, onSelectContentModel = {},
                        preferenceRulesState = fixture.state,
                        onManagePreferenceRules = { managing = true }, onDismiss = {}
                    )
                }
            }
        }
        compose.onNodeWithText("2/${AgentPreferenceRuleLimits.MAX_RULES} 条规则 · 已启用 1 条")
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(AGENT_PREFERENCE_RULE_EXPLANATION).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("管理规则偏好").performScrollTo().assertIsDisplayed()
        screenshot("rules-settings-light")
        compose.onNodeWithText("管理规则偏好").performClick()
        compose.onNodeWithText("2/${AgentPreferenceRuleLimits.MAX_RULES} 条 · 已启用 1 条").assertIsDisplayed()
        scrollTo(hasText("长按规则可批量编辑"))
        compose.onNodeWithText("长按规则可批量编辑").assertIsDisplayed()
        assertNormalMode()
        compose.onNodeWithTag(CREATE).assertTextContains("新建").assertIsEnabled()
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithText("管理规则偏好").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(1L, 2L), fixture.state.rules.map { it.id }) }
    }

    @Test
    fun createAcceptsNamedTextButRejectsEmptyWhitespaceAndOverlongContentAndDefaultsOff() {
        val fixture = showDialog()
        openCreate()
        compose.onNodeWithText("添加规则").assertIsNotEnabled()
        compose.onNodeWithTag(NAME).performTextInput("  人物语气  ")
        compose.onNodeWithText("添加规则").assertIsNotEnabled()
        compose.onNodeWithTag(CONTENT).performTextInput("  ")
        compose.onNodeWithText("添加规则").assertIsNotEnabled()
        compose.onNodeWithTag(CONTENT).performTextReplacement("规".repeat(AgentPreferenceRuleLimits.MAX_CONTENT_CHARS + 1))
        compose.onNodeWithText("添加规则").assertIsNotEnabled()
        compose.runOnIdle { assertTrue(fixture.created.isEmpty()) }

        val content = "对话保持人物原有语气，不省略因果转场。"
        compose.onNodeWithTag(CONTENT).performTextReplacement(content)
        compose.onNodeWithTag(ENABLE).performScrollTo().assertTextContains("启用该规则")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).assertIsOff()
        compose.onNodeWithText("添加规则").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf(CreateCall("人物语气", content, false)), fixture.created)
            assertEquals("人物语气", fixture.state.rules.single().name)
            assertEquals(content, fixture.state.rules.single().content)
            assertFalse(fixture.state.rules.single().enabled)
        }
        scrollTo(hasText("人物语气"))
        compose.onNode(hasText("人物语气") and hasAnyAncestor(hasTestTag(ruleTag(1L))), useUnmergedTree = true).assertIsDisplayed()
        scrollTo(hasText(content))
        compose.onNodeWithText(content, useUnmergedTree = true).assertIsDisplayed()
        assertRuleToggle(1, enabled = false)
    }

    @Test
    fun createRejectsBlankAndOverlongNamesAndAcceptsExactlySixtyCharacters() {
        val fixture = showDialog()
        val content = "正文合法时也必须校验规则名称。"
        openCreate()
        compose.onNodeWithTag(CONTENT).performTextInput(content)
        compose.onNodeWithText("添加规则").assertIsNotEnabled()
        compose.onNodeWithTag(NAME).performTextReplacement("  \u3000  ")
        compose.onNodeWithText("添加规则").assertIsNotEnabled()
        compose.onNodeWithTag(NAME).performTextReplacement("名".repeat(61))
        compose.onNodeWithText("添加规则").assertIsNotEnabled()
        compose.onNodeWithTag(CONTENT).assertTextContains(content)
        compose.runOnIdle { assertTrue(fixture.created.isEmpty()); assertTrue(fixture.state.rules.isEmpty()) }

        val name = "名".repeat(60)
        compose.onNodeWithTag(NAME).performTextReplacement(name)
        compose.onNodeWithText("添加规则").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf(CreateCall(name, content, false)), fixture.created)
            assertEquals(name, fixture.state.rules.single().name)
        }
    }

    @Test
    fun createCanBeExplicitlyEnabledByTheUser() {
        val fixture = showDialog()
        openCreate()
        compose.onNodeWithTag(NAME).performTextInput("叙事视角")
        compose.onNodeWithTag(CONTENT).performScrollTo().performClick()
        waitForKeyboard()
        compose.onNodeWithTag(CONTENT).performTextInput("正文使用第三人称有限视角。")
        // 键盘重排后仍能操作编辑页内的开关，且不会提前提交或关闭弹窗。
        compose.onNodeWithTag(ENABLE).performScrollTo().assertIsDisplayed().assertTextContains("启用该规则")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assertIsOff().performClick().assertIsOn()
        compose.runOnIdle { assertEquals(0, fixture.dismissed); assertTrue(fixture.created.isEmpty()) }
        compose.onNodeWithText("添加规则").assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf(CreateCall("叙事视角", "正文使用第三人称有限视角。", true)), fixture.created)
            assertEquals("叙事视角", fixture.state.rules.single().name)
            assertTrue(fixture.state.rules.single().enabled)
        }
    }

    @Test
    fun normalModeShowsCreateAndDoneWithoutSelectionAndCardClickDoesNotWrite() {
        val originals = listOf(rule(41, false), rule(7, true))
        val fixture = showDialog(originals)
        assertNormalMode()
        compose.onNodeWithText("全选").assertDoesNotExist()
        compose.onNodeWithText("取消全选").assertDoesNotExist()
        scrollTo(hasTestTag(ruleTag(41)))
        compose.onNodeWithTag(ruleTag(41)).performClick()
        compose.onNodeWithTag(expandTag(41)).assertTextContains("收起内容")
        assertNormalMode()
        listOf("编辑", "复制", "删除").forEach { label ->
            val action = hasText(label) and hasAnyAncestor(hasTestTag(ruleTag(41)))
            scrollTo(action)
            compose.onNode(action).assertIsDisplayed().assertIsEnabled()
        }
        compose.runOnIdle {
            assertEquals(originals, fixture.state.rules)
            fixture.assertNoWrites()
        }
        compose.onNodeWithText("完成").performClick()
        compose.runOnIdle { assertEquals(1, fixture.dismissed) }
    }

    @Test
    fun longPressEntersBatchWithCurrentRuleAndCardsAndCheckboxesChangeSelection() {
        val originals = listOf(rule(41, false), rule(7, true), rule(93, false))
        val fixture = showDialog(originals)
        screenshot("rules-list-light")
        longPressRule(41)
        assertBatchMode(1)
        assertRuleSelection(41, selected = true)
        assertBatchExitBeforeSelectAll()
        screenshot("rules-batch-light")
        assertRuleSelection(7, selected = false)
        scrollTo(hasTestTag(ruleTag(7)))
        compose.onNodeWithTag(ruleTag(7)).performClick()
        assertBatchMode(2)
        assertRuleSelection(7, selected = true)
        selectRule(93)
        assertBatchMode(3)
        assertRuleSelection(93, selected = true)
        selectRule(41)
        assertBatchMode(2)
        assertRuleSelection(41, selected = false)
        compose.onNodeWithTag(BATCH_EXIT).assertTextContains("退出多选").performClick()
        assertNormalMode()
        compose.runOnIdle {
            assertEquals(originals, fixture.state.rules)
            assertEquals(0, fixture.dismissed)
            fixture.assertNoWrites()
        }
        longPressRule(93)
        assertBatchMode(1)
        assertRuleSelection(41, selected = false)
        assertRuleSelection(7, selected = false)
        assertRuleSelection(93, selected = true)
    }

    @Test
    fun selectAllAndCancelAllDisableWritesButExitRemainsAvailableForEmptySelectionAndLoading() {
        val originals = listOf(rule(41, false), rule(7, true), rule(93, false))
        val fixture = showDialog(originals)
        longPressRule(7)
        compose.onNodeWithText("全选").performClick()
        assertBatchMode(3)
        listOf(41L, 7L, 93L).forEach { assertRuleSelection(it, selected = true) }
        compose.onNodeWithText("取消全选").performClick()
        assertBatchMode(0)
        compose.onNodeWithTag(BATCH_DELETE).assertIsNotEnabled()
        compose.onNodeWithTag(BATCH_ENABLE).assertTextContains("启用").assertIsNotEnabled()
        compose.onNodeWithTag(BATCH_CLOSE).assertTextContains("关闭").assertIsNotEnabled()
        listOf(41L, 7L, 93L).forEach { assertRuleSelection(it, selected = false) }
        compose.onNodeWithTag(BATCH_EXIT).assertIsEnabled().performClick()
        assertNormalMode()
        compose.runOnIdle {
            assertEquals(originals, fixture.state.rules)
            fixture.assertNoWrites()
            assertEquals(0, fixture.dismissed)
        }

        longPressRule(93)
        assertBatchMode(1)
        assertRuleSelection(41, selected = false)
        assertRuleSelection(7, selected = false)
        assertRuleSelection(93, selected = true)
        compose.onNodeWithTag(BATCH_ENABLE).assertIsEnabled()
        compose.onNodeWithTag(BATCH_CLOSE).assertIsEnabled()
        compose.runOnIdle { fixture.state = fixture.state.copy(loading = true) }
        compose.onNodeWithTag(BATCH_DELETE).assertIsNotEnabled()
        compose.onNodeWithTag(BATCH_ENABLE).assertIsNotEnabled()
        compose.onNodeWithTag(BATCH_CLOSE).assertIsNotEnabled()
        compose.onNodeWithTag(BATCH_EXIT).assertIsEnabled().performClick()
        assertNormalMode()
        compose.runOnIdle {
            assertEquals(originals, fixture.state.rules)
            fixture.assertNoWrites()
            assertEquals(0, fixture.dismissed)
            fixture.state = fixture.state.copy(loading = false)
        }
        longPressRule(7)
        assertBatchMode(1)
        assertRuleSelection(41, selected = false)
        assertRuleSelection(7, selected = true)
        assertRuleSelection(93, selected = false)
        compose.onNodeWithTag(BATCH_EXIT).performClick()
        assertNormalMode()
        compose.runOnIdle { fixture.assertNoWrites(); assertEquals(0, fixture.dismissed) }
    }

    @Test
    fun batchEnableStaysEnabledForAllEnabledSelectionAndCloseDisablesOnlyExactIdsWithoutConfirmation() {
        val originals = listOf(rule(41, false), rule(7, true), rule(93, true))
        val fixture = showDialog(originals)
        longPressRule(41)
        selectRule(7)
        compose.onNodeWithTag(BATCH_ENABLE).assertTextContains("启用").assertIsEnabled().performClick()
        assertNoEnableConfirmation()
        assertNormalMode()
        compose.runOnIdle {
            assertEquals(listOf(listOf(7L, 41L) to true), fixture.enabledChanges)
            assertEquals(listOf(originals[0].copy(enabled = true), originals[1], originals[2]), fixture.state.rules)
        }
        longPressRule(7)
        selectRule(41)
        compose.onNodeWithTag(BATCH_ENABLE).assertTextContains("启用").assertIsEnabled().performClick()
        assertNoEnableConfirmation()
        assertNormalMode()
        compose.runOnIdle {
            assertEquals(List(2) { listOf(7L, 41L) to true }, fixture.enabledChanges)
            assertEquals(listOf(originals[0].copy(enabled = true), originals[1], originals[2]), fixture.state.rules)
        }
        longPressRule(41)
        selectRule(7)
        compose.onNodeWithTag(BATCH_CLOSE).assertTextContains("关闭").assertIsEnabled().performClick()
        assertNoEnableConfirmation()
        assertNormalMode()
        compose.runOnIdle {
            assertEquals(List(2) { listOf(7L, 41L) to true } + (listOf(7L, 41L) to false), fixture.enabledChanges)
            assertEquals(listOf(originals[0], originals[1].copy(enabled = false), originals[2]), fixture.state.rules)
            assertTrue(fixture.created.isEmpty())
            assertTrue(fixture.updated.isEmpty())
            assertTrue(fixture.deleted.isEmpty())
            assertEquals(0, fixture.dismissed)
        }
        longPressRule(93)
        assertBatchMode(1)
        assertRuleSelection(7, selected = false)
        assertRuleSelection(41, selected = false)
        assertRuleSelection(93, selected = true)
    }

    @Test
    fun ruleSwitchHasAccessibleStateAndTogglesOnlyItsIdWithoutConfirmation() {
        val originals = listOf(rule(41, false), rule(7, true))
        val fixture = showDialog(originals)
        assertRuleToggle(41, enabled = false)
        assertRuleToggle(7, enabled = true)
        scrollTo(hasTestTag(toggleTag(41)))
        compose.onNodeWithTag(toggleTag(41)).performClick()
        assertNoEnableConfirmation()
        assertNormalMode()
        assertRuleToggle(41, enabled = true)
        compose.runOnIdle {
            assertEquals(listOf(listOf(41L) to true), fixture.enabledChanges)
            assertEquals(originals[1], fixture.state.rules.single { it.id == 7L })
        }
        compose.onNodeWithTag(toggleTag(41)).performClick()
        assertNoEnableConfirmation()
        assertRuleToggle(41, enabled = false)
        compose.runOnIdle {
            assertEquals(listOf(listOf(41L) to true, listOf(41L) to false), fixture.enabledChanges)
            assertEquals(originals, fixture.state.rules)
            assertTrue(fixture.created.isEmpty())
            assertTrue(fixture.updated.isEmpty())
            assertTrue(fixture.deleted.isEmpty())
        }
    }

    @Test
    fun savingRuleSwitchDisablesActionsAndFailedToggleCanRetryWithoutLosingState() {
        val originals = listOf(rule(41, false), rule(7, true))
        val fixture = showDialog(originals)
        compose.runOnIdle { fixture.holdEnabled = true; fixture.failEnabled = true }
        scrollTo(hasTestTag(toggleTag(41)))
        compose.onNodeWithTag(toggleTag(41)).performClick()
        assertNoEnableConfirmation()
        compose.onNodeWithTag(toggleTag(41)).assertIsOff().assertIsNotEnabled()
        scrollTo(hasTestTag(toggleTag(7)))
        compose.onNodeWithTag(toggleTag(7)).assertIsOn().assertIsNotEnabled()
        compose.onNodeWithTag(CREATE).assertIsNotEnabled()
        compose.onNodeWithText("完成").assertIsNotEnabled()
        listOf("编辑", "复制", "删除").forEach { label ->
            val action = hasText(label) and hasAnyAncestor(hasTestTag(ruleTag(41)))
            scrollTo(action)
            compose.onNode(action).assertIsNotEnabled()
        }
        longPressRule(41)
        assertNormalMode()
        compose.runOnIdle {
            assertTrue(fixture.state.saving)
            assertEquals(originals, fixture.state.rules)
            assertEquals(listOf(listOf(41L) to true), fixture.enabledChanges)
            fixture.completeEnabled()
        }
        scrollTo(hasText(TOGGLE_ERROR))
        compose.onNodeWithText(TOGGLE_ERROR).assertIsDisplayed()
        compose.onNodeWithTag(CREATE).assertIsEnabled()
        compose.onNodeWithText("完成").assertIsEnabled()
        assertRuleToggle(41, enabled = false)
        compose.runOnIdle { fixture.failEnabled = false }
        compose.onNodeWithTag(toggleTag(41)).assertIsEnabled().performClick()
        compose.onNodeWithTag(toggleTag(41)).assertIsNotEnabled()
        compose.runOnIdle { fixture.completeEnabled() }
        assertRuleToggle(41, enabled = true)
        assertNormalMode()
        compose.onNodeWithText(TOGGLE_ERROR).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(List(2) { listOf(41L) to true }, fixture.enabledChanges)
            assertEquals(originals[1], fixture.state.rules.single { it.id == 7L })
            assertFalse(fixture.state.saving)
            assertEquals(null, fixture.state.error)
        }
    }

    @Test
    fun batchCloseFailureKeepsMixedSelectionAndSavingDisablesExitUntilRetrySucceeds() {
        val originals = listOf(rule(41, true), rule(7, true), rule(93, false))
        val fixture = showDialog(originals)
        compose.runOnIdle { fixture.holdEnabled = true; fixture.failEnabled = true }
        longPressRule(93)
        selectRule(7)
        compose.onNodeWithTag(BATCH_CLOSE).assertTextContains("关闭").performClick()
        assertNoEnableConfirmation()
        compose.onNodeWithTag(BATCH_ENABLE).assertTextContains("保存中…").assertIsNotEnabled()
        compose.onNodeWithTag(BATCH_DELETE).assertIsNotEnabled()
        compose.onNodeWithTag(BATCH_CLOSE).assertIsNotEnabled()
        compose.onNodeWithTag(BATCH_EXIT).assertIsNotEnabled()
        compose.onNodeWithText("全选").assertIsNotEnabled()
        scrollTo(hasTestTag(ruleTag(93)))
        compose.onNodeWithContentDescription("选择规则 #93").assertIsOn().assertIsNotEnabled()
        compose.onNodeWithTag(toggleTag(93)).assertIsNotEnabled()
        compose.runOnIdle {
            assertEquals(listOf(listOf(7L, 93L) to false), fixture.enabledChanges)
            assertEquals(originals, fixture.state.rules)
            assertEquals(0, fixture.dismissed)
            fixture.completeEnabled()
        }
        assertBatchMode(2)
        assertRuleSelection(41, selected = false)
        assertRuleSelection(7, selected = true)
        assertRuleSelection(93, selected = true)
        scrollTo(hasText(TOGGLE_ERROR))
        compose.onNodeWithText(TOGGLE_ERROR).assertIsDisplayed()
        compose.onNodeWithTag(BATCH_ENABLE).assertTextContains("启用").assertIsEnabled()
        compose.onNodeWithTag(BATCH_DELETE).assertIsEnabled()
        compose.onNodeWithTag(BATCH_CLOSE).assertTextContains("关闭").assertIsEnabled()
        compose.onNodeWithTag(BATCH_EXIT).assertIsEnabled()
        compose.runOnIdle {
            assertEquals(originals, fixture.state.rules)
            fixture.failEnabled = false
        }
        compose.onNodeWithTag(BATCH_CLOSE).performClick()
        compose.onNodeWithTag(BATCH_EXIT).assertIsNotEnabled()
        compose.runOnIdle { fixture.completeEnabled() }
        assertNoEnableConfirmation()
        assertNormalMode()
        compose.onNodeWithText(TOGGLE_ERROR).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(List(2) { listOf(7L, 93L) to false }, fixture.enabledChanges)
            assertEquals(listOf(originals[0], originals[1].copy(enabled = false), originals[2]), fixture.state.rules)
            assertFalse(fixture.state.saving)
            assertEquals(null, fixture.state.error)
            assertTrue(fixture.created.isEmpty())
            assertTrue(fixture.updated.isEmpty())
            assertTrue(fixture.deleted.isEmpty())
            assertEquals(0, fixture.dismissed)
        }
    }

    @Test
    fun editReturnsOnlyIdAndNewNameAndContentAfterSaveConfirmation() {
        val fixture = showDialog(listOf(rule(1, true)))
        clickRuleAction(1, "编辑")
        compose.onNodeWithText("编辑规则").assertIsDisplayed()
        compose.onNodeWithTag(NAME).assertTextContains("规则名称 1")
        compose.onNodeWithTag(CONTENT).assertTextContains("规则内容 1")
        compose.onNodeWithTag(ENABLE).assertDoesNotExist()
        compose.onNodeWithText("确认保存").assertIsNotEnabled()
        compose.onNodeWithTag(NAME).performTextReplacement("修改后的规则名称")
        compose.onNodeWithTag(CONTENT).performTextReplacement("修改后的规则内容")
        compose.runOnIdle { assertTrue(fixture.updated.isEmpty()) }
        compose.onNodeWithText("确认保存").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf(UpdateCall(1L, "修改后的规则名称", "修改后的规则内容")), fixture.updated)
            assertEquals("修改后的规则名称", fixture.state.rules.single().name)
            assertTrue(fixture.state.rules.single().enabled)
        }
        scrollTo(hasText("修改后的规则名称"))
        compose.onNodeWithText("修改后的规则名称", useUnmergedTree = true).assertIsDisplayed()
        scrollTo(hasText("修改后的规则内容"))
        compose.onNodeWithText("修改后的规则内容", useUnmergedTree = true).assertIsDisplayed()
        assertRuleToggle(1, enabled = true)
    }

    @Test
    fun editRejectsBlankAndOverlongNamesEvenWhenContentChanged() {
        val original = rule(1, true)
        val fixture = showDialog(listOf(original))
        clickRuleAction(1, "编辑")
        compose.onNodeWithTag(CONTENT).performTextReplacement("修改过但还不能保存的正文")
        compose.onNodeWithTag(NAME).performTextReplacement("")
        compose.onNodeWithText("确认保存").assertIsNotEnabled()
        compose.onNodeWithTag(NAME).performTextReplacement("  \u3000  ")
        compose.onNodeWithText("确认保存").assertIsNotEnabled()
        compose.onNodeWithTag(NAME).performTextReplacement("名".repeat(61))
        compose.onNodeWithText("确认保存").assertIsNotEnabled()
        compose.runOnIdle {
            assertTrue(fixture.updated.isEmpty())
            assertEquals(listOf(original), fixture.state.rules)
        }
        compose.onNodeWithTag(NAME).performTextReplacement("合法的新名称")
        compose.onNodeWithText("确认保存").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf(UpdateCall(1L, "合法的新名称", "修改过但还不能保存的正文")), fixture.updated)
        }
    }

    @Test
    fun changingOnlyNameCanSaveAndKeepsContentAndEnabledState() {
        val originals = listOf(rule(1, true), rule(2, false))
        val fixture = showDialog(originals)
        originals.forEach { original ->
            clickRuleAction(original.id, "编辑")
            compose.onNodeWithText("确认保存").assertIsNotEnabled()
            val renamed = "自定义名称 ${original.id}"
            compose.onNodeWithTag(NAME).performTextReplacement(renamed)
            compose.onNodeWithTag(CONTENT).assertTextContains(original.content)
            compose.onNodeWithText("确认保存").assertIsEnabled().performClick()
            compose.runOnIdle {
                assertEquals(original.copy(name = renamed), fixture.state.rules.single { it.id == original.id })
                assertEquals(UpdateCall(original.id, renamed, original.content), fixture.updated.last())
                assertTrue(fixture.enabledChanges.isEmpty())
            }
            scrollTo(hasText(renamed))
            compose.onNode(hasText(renamed) and hasAnyAncestor(hasTestTag(ruleTag(original.id))), useUnmergedTree = true).assertIsDisplayed()
        }
        compose.runOnIdle { assertEquals(2, fixture.updated.size) }
    }

    @Test
    fun cancellingCreateAndEditDoesNotWriteNamesContentOrEnabledState() {
        val original = rule(1, true)
        val fixture = showDialog(listOf(original))
        openCreate()
        compose.onNodeWithTag(NAME).performTextInput("不应新增的名称")
        compose.onNodeWithTag(CONTENT).performTextInput("不应新增的正文")
        compose.onNodeWithTag(ENABLE).performScrollTo().performClick().assertIsOn()
        compose.onNodeWithText("添加规则").assertIsEnabled()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle {
            assertTrue(fixture.created.isEmpty())
            assertEquals(listOf(original), fixture.state.rules)
        }
        openCreate()
        compose.onNodeWithTag(NAME).assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        compose.onNodeWithTag(CONTENT).assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
        compose.onNodeWithTag(ENABLE).performScrollTo().assertIsOff()
        compose.onNodeWithText("取消").performClick()

        clickRuleAction(1, "编辑")
        compose.onNodeWithTag(NAME).performTextReplacement("不应保存的改名")
        compose.onNodeWithTag(CONTENT).performTextReplacement("不应保存的改文")
        compose.onNodeWithText("确认保存").assertIsEnabled()
        compose.onNodeWithText("取消").performClick()
        clickRuleAction(1, "编辑")
        compose.onNodeWithTag(NAME).assertTextContains(original.name)
        compose.onNodeWithTag(CONTENT).assertTextContains(original.content)
        compose.onNodeWithText("确认保存").assertIsNotEnabled()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle {
            assertTrue(fixture.created.isEmpty())
            assertTrue(fixture.updated.isEmpty())
            assertTrue(fixture.enabledChanges.isEmpty())
            assertEquals(listOf(original), fixture.state.rules)
            assertEquals(0, fixture.dismissed)
        }
    }

    @Test
    fun deleteCanBeCancelledAndOnlyConfirmedIdsReachTheCallback() {
        val fixture = showDialog(listOf(rule(1, false), rule(2, true)))
        clickRuleAction(1, "删除")
        compose.onNodeWithText("确认删除规则").assertIsDisplayed()
        compose.runOnIdle { assertTrue(fixture.deleted.isEmpty()) }
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle {
            assertTrue(fixture.deleted.isEmpty())
            assertEquals(2, fixture.state.rules.size)
        }
        clickRuleAction(1, "删除")
        compose.onNodeWithText("删除规则").performClick()
        compose.runOnIdle {
            assertEquals(listOf(listOf(1L)), fixture.deleted)
            assertEquals(listOf(2L), fixture.state.rules.map { it.id })
        }
        compose.onNodeWithTag(ruleTag(1L)).assertDoesNotExist()
        assertNormalMode()
    }

    @Test
    fun batchDeleteKeepsConfirmationAndCancelPreservesOnlyTheSelectedIds() {
        val originals = listOf(rule(41, false), rule(7, true), rule(93, false))
        val fixture = showDialog(originals)
        longPressRule(93)
        selectRule(7)
        compose.onNodeWithTag(BATCH_DELETE).assertTextContains("删除").performClick()
        compose.onNodeWithText("确认删除规则").assertIsDisplayed()
        compose.onNodeWithTag(confirmationTag(7)).assertTextEquals("规则名称 7 · 已启用\n规则内容 7")
        compose.onNodeWithTag(confirmationTag(93)).assertTextEquals("规则名称 93 · 已关闭\n规则内容 93")
        compose.onNodeWithTag(confirmationTag(41)).assertDoesNotExist()
        compose.runOnIdle { fixture.assertNoWrites() }
        compose.onNodeWithText("取消").performClick()
        assertBatchMode(2)
        assertRuleSelection(41, selected = false)
        assertRuleSelection(7, selected = true)
        assertRuleSelection(93, selected = true)
        compose.runOnIdle { assertEquals(originals, fixture.state.rules); fixture.assertNoWrites() }
        compose.onNodeWithTag(BATCH_DELETE).performClick()
        compose.onNodeWithText("删除规则").performClick()
        assertNormalMode()
        compose.runOnIdle {
            assertEquals(listOf(listOf(7L, 93L)), fixture.deleted)
            assertEquals(listOf(originals[0]), fixture.state.rules)
            assertTrue(fixture.enabledChanges.isEmpty())
        }
        compose.onNodeWithTag(ruleTag(7)).assertDoesNotExist()
        compose.onNodeWithTag(ruleTag(93)).assertDoesNotExist()
    }

    @Test
    fun removedConfirmationTargetReturnsToListAndNextDeleteUsesOnlyRemainingSelection() {
        val originals = listOf(rule(41, false), rule(7, true), rule(93, false))
        val fixture = showDialog(originals)
        longPressRule(93)
        selectRule(7)
        compose.onNodeWithTag(BATCH_DELETE).performClick()
        compose.onNodeWithText("确认删除规则").assertIsDisplayed()
        compose.runOnIdle {
            fixture.state = fixture.state.copy(rules = fixture.state.rules.filterNot { it.id == 93L })
        }
        compose.onNodeWithText("确认删除规则").assertDoesNotExist()
        assertBatchMode(1)
        assertRuleSelection(7, selected = true)
        compose.runOnIdle { fixture.assertNoWrites() }
        compose.onNodeWithTag(BATCH_DELETE).performClick()
        compose.onNodeWithTag(confirmationTag(7)).assertIsDisplayed()
        compose.onNodeWithTag(confirmationTag(93)).assertDoesNotExist()
        compose.onNodeWithText("删除规则").performClick()
        assertNormalMode()
        compose.runOnIdle {
            assertEquals(listOf(listOf(7L)), fixture.deleted)
            assertEquals(listOf(originals[0]), fixture.state.rules)
        }
    }

    @Test
    fun copyWritesOnlyVerbatimContentToClipboardAndNeverWritesRules() {
        val original = rule(41, true).copy(name = "只作标题，不能混入剪贴板", content = "  第一行保留空格。\n第二行保留换行。\n  ")
        val originals = listOf(original, rule(7, false))
        val fixture = showDialog(originals)
        val clipboard = InstrumentationRegistry.getInstrumentation().targetContext
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val previousClip = compose.runOnIdle { clipboard.primaryClip }
        try {
            compose.runOnIdle { clipboard.setPrimaryClip(ClipData.newPlainText("测试前占位", "原剪贴板")) }
            clickRuleAction(41, "复制")
            compose.onNode(hasText("已复制") and hasAnyAncestor(hasTestTag(ruleTag(41)))).assertIsDisplayed()
            assertNormalMode()
            compose.onNodeWithTag("agent-preference-rule-editor").assertDoesNotExist()
            compose.runOnIdle {
                assertEquals(1, clipboard.primaryClip?.itemCount)
                assertEquals(original.content, clipboard.primaryClip?.getItemAt(0)?.text?.toString())
                assertEquals(originals, fixture.state.rules)
                fixture.assertNoWrites()
            }
        } finally {
            compose.runOnIdle {
                if (previousClip != null) clipboard.setPrimaryClip(previousClip)
                else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) clipboard.clearPrimaryClip()
            }
        }
    }

    @Test
    fun expandedContentIsScrollableWithin160DpAndCollapseRestoresPreviewWithoutWriting() {
        val content = (1..80).joinToString("\n") { "第 $it 行：保持角色语气，补全事件的因果关系。" }
        val original = rule(41, false).copy(content = content)
        val fixture = showDialog(listOf(original))
        scrollTo(hasTestTag(ruleTag(41)))
        val preview = compose.onNodeWithTag(previewTag(41), useUnmergedTree = true)
        val collapsedHeight = preview.getUnclippedBoundsInRoot().height
        preview.assertTextEquals(content)
        compose.onNodeWithTag(expandTag(41)).assertTextContains("展开内容").performClick()
        compose.onNodeWithTag(expandTag(41)).performScrollTo().assertTextContains("收起内容").assertIsDisplayed()
        preview.performScrollTo().assertIsDisplayed()
        // dp 到物理像素会取整，允许不超过半个 dp 的测量误差。
        assertTrue("展开正文高度不能超过 160dp", preview.getUnclippedBoundsInRoot().height <= 160.5.dp)
        assertTrue(preview.getUnclippedBoundsInRoot().height > collapsedHeight)
        preview.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        val range = preview.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue("展开正文应超出 160dp 的可视区", range.maxValue() > 0f)
        val before = range.value()
        preview.performTouchInput { swipeUp() }
        assertTrue(
            "手势应滚动正文自己的 ScrollState",
            preview.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() > before
        )
        compose.onNodeWithTag(FOOTER).assertIsDisplayed()
        compose.onNodeWithTag(CREATE).assertIsDisplayed()
        compose.onNodeWithText("完成").assertIsDisplayed()
        compose.onNodeWithTag(expandTag(41)).performClick().assertTextContains("展开内容")
        assertEquals(collapsedHeight, preview.getUnclippedBoundsInRoot().height)
        assertNormalMode()
        compose.runOnIdle { assertEquals(listOf(original), fixture.state.rules); fixture.assertNoWrites() }
    }

    @Test
    fun failedCreateShowsErrorAndPreservesNameContentAndEnabledDraftUntilRetrySucceeds() {
        val fixture = showDialog()
        compose.runOnIdle { fixture.failCreate = true }
        openCreate()
        val name = "失败后仍保留的名称"
        val content = "失败后仍保留的规则草稿"
        compose.onNodeWithTag(NAME).performTextInput(name)
        compose.onNodeWithTag(CONTENT).performTextInput(content)
        compose.onNodeWithTag(ENABLE).performScrollTo().performClick().assertIsOn()
        compose.onNodeWithText("添加规则").performClick()
        compose.onNodeWithText("测试保存失败，请重试").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(NAME).performScrollTo().assertTextContains(name)
        compose.onNodeWithTag(CONTENT).assertTextContains(content)
        compose.onNodeWithTag(ENABLE).performScrollTo().assertIsOn()
        compose.runOnIdle {
            assertEquals(listOf(CreateCall(name, content, true)), fixture.created)
            assertTrue(fixture.state.rules.isEmpty())
            fixture.failCreate = false
        }
        compose.onNodeWithText("添加规则").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(List(2) { CreateCall(name, content, true) }, fixture.created)
            assertEquals(name, fixture.state.rules.single().name)
            assertEquals(content, fixture.state.rules.single().content)
            assertTrue(fixture.state.rules.single().enabled)
            assertEquals(null, fixture.state.error)
        }
    }

    @Test
    fun failedUpdateKeepsRenamedDraftAndOriginalStateUntilRetrySucceeds() {
        val original = rule(1, true)
        val fixture = showDialog(listOf(original))
        compose.runOnIdle { fixture.failUpdate = true }
        clickRuleAction(1, "编辑")
        val name = "重试后保存的新名称"
        val content = "重试后保存的新正文"
        compose.onNodeWithTag(NAME).performTextReplacement(name)
        compose.onNodeWithTag(CONTENT).performTextReplacement(content)
        compose.onNodeWithText("确认保存").performClick()
        compose.onNodeWithText("测试保存失败，请重试").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(NAME).performScrollTo().assertTextContains(name)
        compose.onNodeWithTag(CONTENT).assertTextContains(content)
        compose.runOnIdle {
            assertEquals(listOf(UpdateCall(1L, name, content)), fixture.updated)
            assertEquals(listOf(original), fixture.state.rules)
            fixture.failUpdate = false
        }
        compose.onNodeWithText("确认保存").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(List(2) { UpdateCall(1L, name, content) }, fixture.updated)
            assertEquals(original.copy(name = name, content = content), fixture.state.rules.single())
            assertEquals(null, fixture.state.error)
        }
    }

    @Test
    fun narrowLargeFontDialogScrollsToLastRuleAndKeepsBatchAndEditorButtonsReachableWithKeyboard() {
        val many = (1L..40L).map { id -> rule(id, false).copy(content = "规则 $id：" + "保持角色语气与叙事节奏，补全事件间的因果关系。".repeat(4)) }
        val fixture = showDialog(many, narrow = true)
        assertNormalMode()
        val normalFooter = compose.onNodeWithTag(FOOTER).getUnclippedBoundsInRoot()
        longPressRule(40)
        compose.onNodeWithContentDescription("选择规则 #40").assertIsDisplayed().assertIsOn()
        assertBatchMode(1)
        val batchFooter = compose.onNodeWithTag(FOOTER).getUnclippedBoundsInRoot()
        scrollTo(hasTestTag(ruleTag(1)))
        assertEquals(batchFooter, compose.onNodeWithTag(FOOTER).getUnclippedBoundsInRoot())
        scrollTo(hasTestTag(ruleTag(40)))
        assertEquals(batchFooter, compose.onNodeWithTag(FOOTER).getUnclippedBoundsInRoot())
        compose.onNodeWithTag(BATCH_ENABLE).assertTextContains("启用").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithTag(BATCH_DELETE).assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithTag(BATCH_CLOSE).assertTextContains("关闭").assertIsDisplayed().assertIsEnabled()
        assertBatchExitBeforeSelectAll()
        compose.onNodeWithTag(BATCH_EXIT).assertIsDisplayed().assertIsEnabled().performClick()
        assertNormalMode()
        assertEquals(normalFooter, compose.onNodeWithTag(FOOTER).getUnclippedBoundsInRoot())
        compose.runOnIdle { fixture.assertNoWrites() }

        clickRuleAction(40, "编辑")
        compose.onNodeWithTag(NAME).performScrollTo().performTextReplacement("小屏编辑的规则名称")
        compose.onNodeWithTag(CONTENT).performScrollTo().performClick().assertIsFocused()
        waitForKeyboard()
        compose.onNodeWithTag(CONTENT).performTextReplacement("小屏编辑的规则内容")
        compose.onNodeWithText("确认保存").assertIsDisplayed().assertIsEnabled()
        screenshot("rules-editor-dark-large-font-keyboard")
        compose.onNodeWithText("取消").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(many, fixture.state.rules)
            assertTrue(fixture.updated.isEmpty())
        }

        openCreate()
        compose.onNodeWithTag(NAME).performScrollTo().performClick().assertIsFocused()
        waitForKeyboard()
        compose.onNodeWithTag(NAME).performTextInput("小屏新增的规则名称")
        compose.onNodeWithTag(CONTENT).performScrollTo().performClick().assertIsFocused()
        waitForKeyboard()
        compose.onNodeWithTag(CONTENT).performTextInput("小屏新增的规则内容")
        compose.onNodeWithTag(ENABLE).performScrollTo().assertIsDisplayed().assertIsOff()
        compose.onNodeWithText("取消").assertIsDisplayed()
        compose.onNodeWithText("添加规则").assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf(CreateCall("小屏新增的规则名称", "小屏新增的规则内容", false)), fixture.created)
            assertTrue(fixture.updated.isEmpty())
        }
        compose.onNodeWithText("完成").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, fixture.dismissed) }
    }

    @Test
    fun fourThousandCharacterRuleKeepsSelectionActionsAndFullEditorAndConfirmationReachable() {
        val content = "规则开头\n" + "规".repeat(AgentPreferenceRuleLimits.MAX_CONTENT_CHARS - 10) + "\n规则结尾"
        assertEquals(4000, content.length)
        val fixture = showDialog(listOf(rule(1, false).copy(content = content)), narrow = true)
        longPressRule(1)
        compose.onNodeWithContentDescription("选择规则 #1").assertIsDisplayed().assertIsOn()
        assertBatchMode(1)
        val edit = hasText("编辑") and hasAnyAncestor(hasTestTag(ruleTag(1)))
        scrollTo(edit)
        compose.onNode(edit).assertIsDisplayed()
        screenshot("rules-list-dark-large-font")
        compose.onNodeWithTag(BATCH_EXIT).performClick()
        clickRuleAction(1, "编辑")
        compose.onNodeWithTag(CONTENT).assertTextContains(content)
        compose.onNodeWithText("确认保存").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithText("取消").assertIsDisplayed()
        screenshot("rules-editor-dark-large-font")
        compose.onNodeWithText("取消").performClick()

        clickRuleAction(1, "删除")
        compose.onNodeWithTag(confirmationTag(1)).assertTextEquals("规则名称 1 · 已关闭\n$content")
        compose.onNodeWithText("删除规则").assertIsDisplayed()
        compose.onNodeWithText("取消").assertIsDisplayed().performClick()
        assertNormalMode()
        compose.runOnIdle { fixture.assertNoWrites() }
    }

    @Test
    fun confirmationSeparatesCustomNameStatusAndMultilineContentWithRealLineBreaks() {
        val content = "第一行保持人物语气。\n第二行补全因果关系。"
        val fixture = showDialog(listOf(rule(7, false).copy(name = "人物与因果规则", content = content)))
        scrollTo(hasText("人物与因果规则"))
        compose.onNode(hasText("人物与因果规则") and hasAnyAncestor(hasTestTag(ruleTag(7))), useUnmergedTree = true).assertIsDisplayed()
        clickRuleAction(7, "删除")
        compose.onNodeWithTag(confirmationTag(7))
            .assertTextEquals("人物与因果规则 · 已关闭\n$content")
            .assertIsDisplayed()
        screenshot("rules-confirmation-light")
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { fixture.assertNoWrites() }
    }

    @Test
    fun unnamedLegacyRuleUsesStableFallbackInListEditorAndConfirmation() {
        val original = rule(9, false).copy(name = "")
        val fixture = showDialog(listOf(original))
        scrollTo(hasText("规则 #9"))
        compose.onNode(hasText("规则 #9") and hasAnyAncestor(hasTestTag(ruleTag(9))), useUnmergedTree = true).assertIsDisplayed()
        clickRuleAction(9, "编辑")
        compose.onNodeWithTag(NAME).assertTextContains("规则 #9")
        compose.onNodeWithTag(CONTENT).assertTextContains(original.content)
        compose.onNodeWithText("确认保存").assertIsNotEnabled()
        compose.onNodeWithText("取消").performClick()
        clickRuleAction(9, "删除")
        compose.onNodeWithTag(confirmationTag(9))
            .assertTextEquals("规则 #9 · 已关闭\n${original.content}")
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle {
            assertEquals(listOf(original), fixture.state.rules)
            fixture.assertNoWrites()
        }
    }

    private fun waitForKeyboard() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        compose.waitUntil(5_000) {
            var visible = false
            compose.runOnIdle {
                visible = WindowInspector.getGlobalWindowViews().any { view ->
                    view.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true
                }
            }
            visible
        }
        compose.waitForIdle()
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val outputRoot = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
            ?.takeIf { it.isNotBlank() }?.let(::File)
            ?: requireNotNull(instrumentation.targetContext.getExternalFilesDir(null))
        val directory = File(outputRoot, "preference-rules-screenshots").apply { mkdirs() }
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
    }

    private fun openCreate() {
        compose.onNodeWithTag(CREATE).assertIsDisplayed().assertTextContains("新建").performClick()
    }

    private fun longPressRule(id: Long) {
        scrollTo(hasTestTag(ruleTag(id)))
        compose.onNodeWithTag(titleTag(id), useUnmergedTree = true).performScrollTo()
            .performTouchInput { longClick() }
    }

    private fun selectRule(id: Long) {
        scrollTo(hasTestTag(ruleTag(id)))
        compose.onNodeWithContentDescription("选择规则 #$id").performClick()
    }

    private fun assertNormalMode() {
        compose.onNodeWithTag(FOOTER).assertIsDisplayed()
        compose.onNodeWithTag(CREATE).assertIsDisplayed().assertTextContains("新建")
        compose.onNodeWithText("完成").assertIsDisplayed()
        compose.onNodeWithTag(BATCH_DELETE).assertDoesNotExist()
        compose.onNodeWithTag(BATCH_CLOSE).assertDoesNotExist()
        compose.onNodeWithTag(BATCH_ENABLE).assertDoesNotExist()
        compose.onNodeWithTag(BATCH_EXIT).assertDoesNotExist()
        compose.onAllNodes(
            SemanticsMatcher("批量选择框") { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith("选择规则 #") } == true
            },
            useUnmergedTree = true
        ).assertCountEquals(0)
    }

    private fun assertBatchMode(selectedCount: Int) {
        compose.onNodeWithTag(FOOTER).assertIsDisplayed()
        compose.onNodeWithTag(CREATE).assertDoesNotExist()
        compose.onNodeWithText("完成").assertDoesNotExist()
        compose.onNodeWithTag(BATCH_DELETE).assertIsDisplayed().assertTextContains("删除")
        compose.onNodeWithTag(BATCH_CLOSE).assertIsDisplayed().assertTextContains("关闭")
        compose.onNodeWithTag(BATCH_ENABLE).assertIsDisplayed()
        compose.onNodeWithTag(BATCH_EXIT).assertIsDisplayed().assertTextContains("退出多选")
        compose.onNodeWithText("已选择 $selectedCount 条").assertIsDisplayed()
    }

    private fun assertBatchExitBeforeSelectAll() {
        val exitBounds = compose.onNodeWithTag(BATCH_EXIT).assertIsDisplayed().getUnclippedBoundsInRoot()
        val selectAllBounds = compose.onNodeWithText("全选").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("退出多选应位于全选左侧，且两者不可重叠", exitBounds.right <= selectAllBounds.left)
        assertTrue("退出多选应与全选处于同一行", exitBounds.top < selectAllBounds.bottom && exitBounds.bottom > selectAllBounds.top)
    }

    private fun assertRuleSelection(id: Long, selected: Boolean) {
        scrollTo(hasTestTag(ruleTag(id)))
        val checkbox = compose.onNodeWithContentDescription("选择规则 #$id")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
        if (selected) checkbox.assertIsOn() else checkbox.assertIsOff()
    }

    private fun assertRuleToggle(id: Long, enabled: Boolean) {
        scrollTo(hasTestTag(toggleTag(id)))
        val toggle = compose.onNodeWithTag(toggleTag(id)).assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assert(hasContentDescription("${if (enabled) "停用" else "启用"}规则 #$id"))
        if (enabled) toggle.assertIsOn() else toggle.assertIsOff()
    }

    private fun assertNoEnableConfirmation() {
        compose.onNodeWithText("确认启用规则").assertDoesNotExist()
        compose.onNodeWithText("确认关闭规则").assertDoesNotExist()
        compose.onNodeWithText("确认停用规则").assertDoesNotExist()
        compose.onNodeWithText("启用规则").assertDoesNotExist()
        compose.onNodeWithText("关闭规则").assertDoesNotExist()
    }

    private fun clickRuleAction(id: Long, label: String) {
        val matcher = hasText(label) and hasAnyAncestor(hasTestTag(ruleTag(id)))
        scrollTo(matcher)
        compose.onNode(matcher).performClick()
    }

    private fun scrollTo(matcher: SemanticsMatcher) {
        compose.onNodeWithTag(LIST, useUnmergedTree = true).performScrollToNode(matcher)
    }

    private fun showDialog(rules: List<AgentPreferenceRule> = emptyList(), narrow: Boolean = false): Fixture {
        val fixture = Fixture(rules)
        compose.setContent {
            val deviceDensity = LocalDensity.current.density
            // Dialog 是独立窗口；限制父 Box 不能缩小它。提升局部 density 把可用宽度压到约 320dp，
            // 同时放大字体，真实走现有弹窗的有界 LazyColumn 和编辑区滚动布局。
            val density = if (narrow) LocalConfiguration.current.screenWidthDp * deviceDensity / 320f else deviceDensity
            CompositionLocalProvider(LocalDensity provides Density(density, if (narrow) 1.3f else 1f)) {
                MaterialTheme(colorScheme = if (narrow) darkColorScheme() else lightColorScheme()) {
                    if (fixture.visible) {
                        AgentPreferenceRulesDialog(
                            state = fixture.state,
                            onCreate = fixture::create,
                            onUpdate = fixture::update,
                            onSetEnabled = fixture::setEnabled,
                            onDelete = fixture::delete,
                            onClearError = { fixture.state = fixture.state.copy(error = null) },
                            onRetry = { fixture.state = fixture.state.copy(loading = false, error = null) },
                            onDismiss = { fixture.dismissed++; fixture.visible = false }
                        )
                    }
                }
            }
        }
        return fixture
    }

    private data class CreateCall(val name: String, val content: String, val enabled: Boolean)
    private data class UpdateCall(val id: Long, val name: String, val content: String)

    private class Fixture(rules: List<AgentPreferenceRule>) {
        var state by mutableStateOf(AgentPreferenceRulesUiState(rules = rules, loading = false))
        var visible by mutableStateOf(true)
        var dismissed = 0
        var failCreate = false
        var failUpdate = false
        var failEnabled = false
        var holdEnabled = false
        private var pendingEnabled: (() -> Unit)? = null
        val created = mutableListOf<CreateCall>()
        val updated = mutableListOf<UpdateCall>()
        val enabledChanges = mutableListOf<Pair<List<Long>, Boolean>>()
        val deleted = mutableListOf<List<Long>>()

        fun create(name: String, content: String, enabled: Boolean, onSuccess: () -> Unit) {
            created += CreateCall(name, content, enabled)
            if (failCreate) {
                state = state.copy(error = "测试保存失败，请重试")
                return
            }
            val id = (state.rules.maxOfOrNull { it.id } ?: 0L) + 1L
            state = state.copy(
                rules = state.rules + AgentPreferenceRule(id = id, name = name, content = content, enabled = enabled),
                error = null
            )
            onSuccess()
        }

        fun update(id: Long, name: String, content: String, onSuccess: () -> Unit) {
            updated += UpdateCall(id, name, content)
            if (failUpdate) {
                state = state.copy(error = "测试保存失败，请重试")
                return
            }
            state = state.copy(
                rules = state.rules.map { if (it.id == id) it.copy(name = name, content = content) else it },
                error = null
            )
            onSuccess()
        }

        fun setEnabled(ids: List<Long>, enabled: Boolean, onSuccess: () -> Unit) {
            check(!state.saving) { "保存中不应重复调用启停" }
            check(pendingEnabled == null) { "上次启停还没有完成" }
            val requestedIds = ids.toList()
            enabledChanges += requestedIds to enabled
            state = state.copy(saving = true, error = null)
            val complete = {
                if (failEnabled) {
                    state = state.copy(saving = false, error = TOGGLE_ERROR)
                } else {
                    state = state.copy(
                        rules = state.rules.map { if (it.id in requestedIds) it.copy(enabled = enabled) else it },
                        saving = false, error = null
                    )
                    onSuccess()
                }
            }
            if (holdEnabled) pendingEnabled = complete else complete()
        }

        fun completeEnabled() {
            val complete = checkNotNull(pendingEnabled) { "没有等待完成的启停" }
            pendingEnabled = null
            complete()
        }

        fun assertNoWrites() {
            assertTrue(created.isEmpty())
            assertTrue(updated.isEmpty())
            assertTrue(enabledChanges.isEmpty())
            assertTrue(deleted.isEmpty())
        }

        fun delete(ids: List<Long>, onSuccess: () -> Unit) {
            deleted += ids.toList()
            state = state.copy(rules = state.rules.filterNot { it.id in ids })
            onSuccess()
        }
    }

    private fun rule(id: Long, enabled: Boolean) =
        AgentPreferenceRule(id = id, name = "规则名称 $id", content = "规则内容 $id", enabled = enabled)
    private fun ruleTag(id: Long) = "agent-preference-rule-$id"
    private fun titleTag(id: Long) = "agent-preference-rule-title-$id"
    private fun toggleTag(id: Long) = "agent-preference-rule-toggle-$id"
    private fun expandTag(id: Long) = "agent-preference-rule-expand-$id"
    private fun previewTag(id: Long) = "agent-preference-rule-preview-$id"
    private fun confirmationTag(id: Long) = "agent-preference-rule-confirmation-$id"

    private companion object {
        const val LIST = "agent-preference-rules-list"
        const val FOOTER = "agent-preference-rules-footer"
        const val CREATE = "agent-preference-rules-create"
        const val BATCH_DELETE = "agent-preference-rules-batch-delete"
        const val BATCH_CLOSE = "agent-preference-rules-batch-close"
        const val BATCH_ENABLE = "agent-preference-rules-batch-enable"
        const val BATCH_EXIT = "agent-preference-rules-batch-exit"
        const val NAME = "agent-preference-rule-name"
        const val CONTENT = "agent-preference-rule-content"
        const val ENABLE = "agent-preference-rule-enable"
        const val TOGGLE_ERROR = "测试启停失败，请重试"
    }
}
