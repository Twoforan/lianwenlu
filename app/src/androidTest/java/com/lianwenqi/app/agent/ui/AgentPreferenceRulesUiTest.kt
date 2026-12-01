package com.lianwenqi.app.agent.ui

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
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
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
        compose.onNodeWithText("管理规则偏好").performScrollTo().assertIsDisplayed()
        screenshot("rules-settings-light")
        compose.onNodeWithText("管理规则偏好").performClick()
        compose.onNodeWithText("2/${AgentPreferenceRuleLimits.MAX_RULES} 条 · 已启用 1 条").assertIsDisplayed()
        scrollTo(hasText(AGENT_PREFERENCE_RULE_EXPLANATION))
        compose.onNodeWithText(AGENT_PREFERENCE_RULE_EXPLANATION).assertIsDisplayed()
        compose.onNodeWithText("新增规则（默认关闭）").assertIsEnabled()
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithText("管理规则偏好").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(1L, 2L), fixture.state.rules.map { it.id }) }
    }

    @Test
    fun createAcceptsTextButRejectsEmptyWhitespaceAndOverlongContentAndDefaultsOff() {
        val fixture = showDialog()
        scrollTo(hasText("新增规则（默认关闭）"))
        compose.onNodeWithText("新增规则（默认关闭）").performClick()
        compose.onNodeWithText("确认新增").assertIsNotEnabled()
        compose.onNodeWithTag(CONTENT).performTextInput("  ")
        compose.onNodeWithText("确认新增").assertIsNotEnabled()
        compose.onNodeWithTag(CONTENT).performTextReplacement("规".repeat(AgentPreferenceRuleLimits.MAX_CONTENT_CHARS + 1))
        compose.onNodeWithText("确认新增").assertIsNotEnabled()
        compose.runOnIdle { assertTrue(fixture.created.isEmpty()) }

        val content = "对话保持人物原有语气，不省略因果转场。"
        compose.onNodeWithTag(CONTENT).performTextReplacement(content)
        compose.onNodeWithText("确认新增").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf(content to false), fixture.created)
            assertFalse(fixture.state.rules.single().enabled)
        }
        scrollTo(hasText(content))
        compose.onNodeWithText(content).assertIsDisplayed()
        compose.onNode(hasText("已关闭") and hasAnyAncestor(hasTestTag(ruleTag(1L)))).assertIsDisplayed()
    }

    @Test
    fun createCanBeExplicitlyEnabledByTheUser() {
        val fixture = showDialog()
        scrollTo(hasText("新增规则（默认关闭）"))
        compose.onNodeWithText("新增规则（默认关闭）").performClick()
        compose.onNodeWithTag(CONTENT).performClick()
        waitForKeyboard()
        compose.onNodeWithTag(CONTENT).performTextInput("正文使用第三人称有限视角。")
        // 先让键盘和卡片完成重排，再点击仍处于编辑页内的启用开关。
        compose.onNodeWithText("创建后立即启用")
            .performScrollTo().assertIsDisplayed().assertIsOff().performClick().assertIsOn()
        compose.runOnIdle { assertEquals(0, fixture.dismissed); assertTrue(fixture.created.isEmpty()) }
        compose.onNodeWithText("确认新增").assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf("正文使用第三人称有限视角。" to true), fixture.created)
            assertTrue(fixture.state.rules.single().enabled)
        }
    }

    @Test
    fun selectingMultipleRulesEnablesAndDisablesOnlyAfterConfirmation() {
        val fixture = showDialog(
            listOf(rule(1, false), rule(2, false), rule(3, true))
        )
        screenshot("rules-list-light")
        selectRule(1)
        selectRule(2)
        scrollTo(hasText("批量启用"))
        compose.onNodeWithText("批量启用").performClick()
        compose.onNodeWithText("确认启用规则").assertIsDisplayed()
        compose.runOnIdle { assertTrue(fixture.enabledChanges.isEmpty()) }
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertTrue(fixture.enabledChanges.isEmpty()) }
        scrollTo(hasText("批量启用"))
        compose.onNodeWithText("批量启用").performClick()
        compose.onNodeWithText("启用规则").performClick()
        compose.runOnIdle {
            assertEquals(listOf(listOf(1L, 2L) to true), fixture.enabledChanges)
            assertTrue(fixture.state.rules.all { it.enabled })
        }

        selectRule(1)
        selectRule(2)
        scrollTo(hasText("批量关闭"))
        compose.onNodeWithText("批量关闭").performClick()
        compose.onNodeWithText("确认关闭规则").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, fixture.enabledChanges.size) }
        compose.onNodeWithText("关闭规则").performClick()
        compose.runOnIdle {
            assertEquals(listOf(1L, 2L) to false, fixture.enabledChanges.last())
            assertFalse(fixture.state.rules.first { it.id == 1L }.enabled)
            assertFalse(fixture.state.rules.first { it.id == 2L }.enabled)
            assertTrue(fixture.state.rules.first { it.id == 3L }.enabled)
        }
    }

    @Test
    fun editReturnsOnlyIdAndNewContentAfterSaveConfirmation() {
        val fixture = showDialog(listOf(rule(1, true)))
        clickRuleAction(1, "编辑")
        compose.onNodeWithText("编辑规则 #1").assertIsDisplayed()
        compose.onNodeWithTag(CONTENT).assertTextContains("规则内容 1")
        compose.onNodeWithText("确认保存").assertIsNotEnabled()
        compose.onNodeWithTag(CONTENT).performTextReplacement("修改后的规则内容")
        compose.runOnIdle { assertTrue(fixture.updated.isEmpty()) }
        compose.onNodeWithText("确认保存").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf(1L to "修改后的规则内容"), fixture.updated)
            assertTrue(fixture.state.rules.single().enabled)
        }
        scrollTo(hasText("修改后的规则内容"))
        compose.onNodeWithText("修改后的规则内容").assertIsDisplayed()
        compose.onNode(hasText("已启用") and hasAnyAncestor(hasTestTag(ruleTag(1L)))).assertIsDisplayed()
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
    }

    @Test
    fun failedCreateShowsErrorAndPreservesDraftUntilRetrySucceeds() {
        val fixture = showDialog()
        fixture.failCreate = true
        scrollTo(hasText("新增规则（默认关闭）"))
        compose.onNodeWithText("新增规则（默认关闭）").performClick()
        compose.onNodeWithTag(CONTENT).performTextInput("失败后仍保留的规则草稿")
        compose.onNodeWithText("确认新增").performClick()
        compose.onNodeWithText("测试保存失败，请重试").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(CONTENT).assertTextContains("失败后仍保留的规则草稿")
        compose.runOnIdle {
            assertTrue(fixture.state.rules.isEmpty())
            fixture.failCreate = false
        }
        compose.onNodeWithText("确认新增").performClick()
        compose.runOnIdle { assertEquals("失败后仍保留的规则草稿", fixture.state.rules.single().content) }
    }

    @Test
    fun narrowLargeFontDialogScrollsToLastRuleAndKeepsBatchAndEditorButtonsReachable() {
        val many = (1L..40L).map { id -> rule(id, false).copy(content = "规则 $id：" + "保持角色语气与叙事节奏，补全事件间的因果关系。".repeat(4)) }
        val fixture = showDialog(many, narrow = true)
        selectRule(40)
        compose.onNodeWithContentDescription("选择规则 #40").assertIsDisplayed()
        compose.onNodeWithText("完成").assertIsDisplayed()
        val lastAction = hasText("编辑") and hasAnyAncestor(hasTestTag(ruleTag(40)))
        scrollTo(lastAction)
        compose.onNode(lastAction).assertIsDisplayed()
        scrollTo(hasText("批量启用"))
        compose.onNodeWithText("批量启用").assertIsDisplayed().performClick()
        compose.onNodeWithText("启用规则").assertIsDisplayed()
        compose.onNodeWithText("取消").assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue(fixture.enabledChanges.isEmpty()) }

        clickRuleAction(40, "编辑")
        compose.onNodeWithTag(CONTENT).performTextReplacement("小屏编辑的规则内容")
        compose.onNodeWithText("确认保存").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("取消").assertIsDisplayed().performClick()
        compose.onNodeWithText("完成").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, fixture.dismissed)
            assertTrue(fixture.updated.isEmpty())
        }
    }

    @Test
    fun fourThousandCharacterRuleKeepsSelectionActionsAndFullEditorAndConfirmationReachable() {
        val content = "规则开头\n" + "规".repeat(AgentPreferenceRuleLimits.MAX_CONTENT_CHARS - 10) + "\n规则结尾"
        assertEquals(4000, content.length)
        val fixture = showDialog(listOf(rule(1, false).copy(content = content)), narrow = true)
        selectRule(1)
        compose.onNodeWithContentDescription("选择规则 #1").assertIsDisplayed()
        val edit = hasText("编辑") and hasAnyAncestor(hasTestTag(ruleTag(1)))
        scrollTo(edit)
        compose.onNode(edit).assertIsDisplayed()
        compose.onNodeWithText("完成").assertIsDisplayed()
        screenshot("rules-list-dark-large-font")
        compose.onNode(edit).performClick()
        compose.onNodeWithTag(CONTENT).assertTextContains(content)
        compose.onNodeWithText("确认保存").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithText("取消").assertIsDisplayed()
        screenshot("rules-editor-dark-large-font")
        compose.onNodeWithText("取消").performClick()

        clickRuleAction(1, "启用")
        compose.onNodeWithTag("agent-preference-rule-confirmation-1").assertTextEquals("#1 · 已关闭\n$content")
        compose.onNodeWithText("启用规则").assertIsDisplayed()
        compose.onNodeWithText("取消").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertTrue(fixture.updated.isEmpty())
            assertTrue(fixture.enabledChanges.isEmpty())
        }
    }

    @Test
    fun confirmationSeparatesRuleStatusAndMultilineContentWithRealLineBreaks() {
        val content = "第一行保持人物语气。\n第二行补全因果关系。"
        val fixture = showDialog(listOf(rule(7, false).copy(content = content)))
        clickRuleAction(7, "启用")
        compose.onNodeWithTag("agent-preference-rule-confirmation-7")
            .assertTextEquals("#7 · 已关闭\n$content")
            .assertIsDisplayed()
        screenshot("rules-confirmation-light")
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertTrue(fixture.enabledChanges.isEmpty()) }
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

    private fun selectRule(id: Long) {
        scrollTo(hasContentDescription("选择规则 #$id"))
        compose.onNodeWithContentDescription("选择规则 #$id").performClick()
    }

    private fun clickRuleAction(id: Long, label: String) {
        val matcher = hasText(label) and hasAnyAncestor(hasTestTag(ruleTag(id)))
        scrollTo(matcher)
        compose.onNode(matcher).performClick()
    }

    private fun scrollTo(matcher: SemanticsMatcher) {
        compose.onNodeWithTag(LIST).performScrollToNode(matcher)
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

    private class Fixture(rules: List<AgentPreferenceRule>) {
        var state by mutableStateOf(AgentPreferenceRulesUiState(rules = rules, loading = false))
        var visible by mutableStateOf(true)
        var dismissed = 0
        var failCreate = false
        val created = mutableListOf<Pair<String, Boolean>>()
        val updated = mutableListOf<Pair<Long, String>>()
        val enabledChanges = mutableListOf<Pair<List<Long>, Boolean>>()
        val deleted = mutableListOf<List<Long>>()

        fun create(content: String, enabled: Boolean, onSuccess: () -> Unit) {
            if (failCreate) {
                state = state.copy(error = "测试保存失败，请重试")
                return
            }
            created += content to enabled
            val id = (state.rules.maxOfOrNull { it.id } ?: 0L) + 1L
            state = state.copy(rules = state.rules + AgentPreferenceRule(id = id, content = content, enabled = enabled), error = null)
            onSuccess()
        }

        fun update(id: Long, content: String, onSuccess: () -> Unit) {
            updated += id to content
            state = state.copy(rules = state.rules.map { if (it.id == id) it.copy(content = content) else it })
            onSuccess()
        }

        fun setEnabled(ids: List<Long>, enabled: Boolean, onSuccess: () -> Unit) {
            enabledChanges += ids.toList() to enabled
            state = state.copy(rules = state.rules.map { if (it.id in ids) it.copy(enabled = enabled) else it })
            onSuccess()
        }

        fun delete(ids: List<Long>, onSuccess: () -> Unit) {
            deleted += ids.toList()
            state = state.copy(rules = state.rules.filterNot { it.id in ids })
            onSuccess()
        }
    }

    private fun rule(id: Long, enabled: Boolean) = AgentPreferenceRule(id = id, content = "规则内容 $id", enabled = enabled)
    private fun ruleTag(id: Long) = "agent-preference-rule-$id"

    private companion object {
        const val LIST = "agent-preference-rules-list"
        const val CONTENT = "agent-preference-rule-content"
    }
}
