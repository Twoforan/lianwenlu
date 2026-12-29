package com.lianwenqi.app.ui.screens

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ResolveInfo
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 查真实离线词库，截获明确点击后的外部请求，避免打开其他应用。 */
@RunWith(AndroidJUnit4::class)
class ReaderDictionaryDialogTest {
    @get:Rule val compose = createComposeRule()
    private val requests = mutableListOf<Intent>()
    private var left = 0

    @Test
    fun startsWithSelectedWordThenSwitchesToCharacterAndBackBeforeEditing() {
        show("晨曦")
        awaitHeadword("晨曦")
        tab("整词").assertIsSelected()

        tab("曦").performClick().assertIsSelected()
        awaitHeadword("曦")
        tab("整词").performClick().assertIsSelected()
        awaitHeadword("晨曦")

        input().performTextReplacement("斑驳")
        awaitHeadword("斑驳")
        tab("整词").assertIsSelected()
        assertOnlyLocalQueries()
    }

    @Test
    fun traditionalSelectionIsShownAndQueriedAsSimplified() {
        show("閱讀")
        awaitHeadword("阅读")
        input().assertTextEquals("阅读")
        assertOnlyLocalQueries()
    }

    @Test
    fun typingNameInPartsAndLookingUpFirstCharacterKeepsTheCorrectReading() {
        show("晨曦", listOf(dictionaryHandler("local.dict", "本地词典")))
        awaitHeadword("晨曦")
        compose.onNodeWithContentDescription("清空查询").performClick()
        input().performTextInput("乾")
        awaitHeadword("乾")
        input().performTextInput("清")
        input().performTextInput("宮")
        awaitHeadword("乾清宫")
        input().assertTextEquals("乾清宫")
        tab("乾").performClick()
        awaitHeadword("乾")
        compose.onNodeWithText("11 画").assertIsDisplayed()
        compose.onNodeWithText("qián").assertIsDisplayed()
        input().performTextReplacement(" 《乾》 ")
        input().assertTextEquals(" 《乾》 ")
        awaitHeadword("乾")
        assertOnlyLocalQueries()
        compose.onNodeWithText("系统字典").performClick()
        awaitText("本地词典")
        assertOnlyLocalQueries()
        compose.onNodeWithText("本地词典").performClick()
        compose.onNodeWithTag(DIALOG).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, left)
            val request = requests.single()
            assertEquals("local.dict", request.component?.packageName)
            assertEquals("乾", request.getStringExtra(Intent.EXTRA_TEXT))
        }
    }

    @Test
    fun googleSearchAloneLeavesOfflineResultAndSelectionInPlace() {
        show("晨曦", listOf(dictionaryHandler("com.google.android.googlequicksearchbox", "Google")))
        awaitHeadword("晨曦")
        tab("曦").performClick()
        awaitHeadword("曦")
        compose.onNodeWithText("系统字典").performClick()
        awaitText("未找到支持查词的字典应用。你可以继续使用离线字典。")
        compose.onNodeWithText("Google").assertDoesNotExist()
        compose.onNodeWithText("返回离线字典").performClick()
        tab("曦").assertIsSelected()
        awaitHeadword("曦")
        assertOnlyLocalQueries()
    }

    @Test
    fun cancellingOrLosingChosenDictionaryNeverFallsBackToSearch() {
        show("晨曦", listOf(dictionaryHandler("first.dict", "甲词典"), dictionaryHandler("second.dict", "乙词典")),
            failLaunch = true)
        awaitHeadword("晨曦")
        compose.onNodeWithText("系统字典").performClick()
        awaitText("甲词典")
        compose.onNodeWithText("返回离线字典").performClick()
        assertOnlyLocalQueries()
        compose.onNodeWithText("系统字典").performClick()
        awaitText("乙词典")
        compose.onNodeWithText("乙词典").performClick()
        compose.onNodeWithText("选择字典应用").assertDoesNotExist()
        awaitHeadword("晨曦")
        compose.runOnIdle {
            assertEquals(0, left)
            assertEquals("second.dict", requests.single().component?.packageName)
        }
    }

    @Test
    fun longSelectionCanBeReplacedAndSupplementIsIdentified() {
        show("阅读".repeat(100))
        awaitText("最多查 16 个字，请输入短一些的字词。")
        compose.onNodeWithText("网页搜索").assertIsNotEnabled()
        input().performTextReplacement("明月")
        awaitHeadword("明月")
        compose.onNodeWithText("明亮的月亮。").assertIsDisplayed()
        compose.onNodeWithContentDescription("词库来源").performClick()
        compose.onNodeWithText("这条释义由炼文炉补充。").assertIsDisplayed()
        compose.onNodeWithText("知道了").performClick()
        input().performTextReplacement("㐀")
        awaitText("暂未收录中文释义。")
        compose.onNodeWithText("qiū").assertIsDisplayed()
        assertOnlyLocalQueries()
    }

    @Test
    fun invalidLengthAndMissingWordDoNotShowStaleResultsAndClearResetsQuery() {
        show("晨曦")
        awaitHeadword("晨曦")
        input().performTextReplacement("山".repeat(17))
        compose.onNodeWithText("最多查 16 个字", substring = true).assertIsDisplayed()
        compose.onNodeWithTag(RESULT).assertDoesNotExist()
        compose.onNodeWithText("系统字典").assertIsNotEnabled()
        compose.onNodeWithText("网页搜索").assertIsNotEnabled()

        input().performTextReplacement("晨曦斑驳甲乙丙丁")
        awaitText("未收录这个词，点上方的单字可分别查询。")
        compose.onNodeWithTag(RESULT).assertDoesNotExist()

        compose.onNodeWithContentDescription("清空查询").performClick()
        compose.onNodeWithText("请输入要查的字词。").assertIsDisplayed()
        compose.onNodeWithTag(RESULT).assertDoesNotExist()
        compose.onNodeWithText("系统字典").assertIsNotEnabled()
        compose.onNodeWithText("网页搜索").assertIsNotEnabled()
        assertOnlyLocalQueries()
    }

    @Test
    fun webSearchSendsOnlyCurrentEditedQueryAfterExplicitClick() {
        show("晨曦")
        awaitHeadword("晨曦")
        input().performTextReplacement("  斑驳。 ")
        awaitHeadword("斑驳")
        assertOnlyLocalQueries()

        compose.onNodeWithText("网页搜索").performClick()
        compose.onNodeWithTag(DIALOG).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, left)
            val request = requests.single()
            assertEquals(Intent.ACTION_WEB_SEARCH, request.action)
            assertEquals(setOf(SearchManager.QUERY), request.extras?.keySet())
            assertEquals("斑驳", request.getStringExtra(SearchManager.QUERY))
        }
    }

    @Test
    fun closingSourcesKeepsCurrentLookupOpen() {
        show("晨曦")
        awaitHeadword("晨曦")
        compose.onNodeWithContentDescription("词库来源").performClick()
        compose.onNodeWithText("词库来源").assertIsDisplayed()
        compose.onNodeWithText("知道了").performClick()
        compose.onNodeWithText("知道了").assertDoesNotExist()

        compose.onNodeWithTag(DIALOG).assertIsDisplayed()
        awaitHeadword("晨曦")
        assertOnlyLocalQueries()
    }

    private fun show(selection: String, handlers: List<ResolveInfo> = emptyList(), failLaunch: Boolean = false) {
        compose.setContent {
            var showing by remember { mutableStateOf(true) }
            val context = LocalContext.current
            val actions = remember(context) {
                ReaderExcerptActions(object : ContextWrapper(context) {
                    override fun startActivity(intent: Intent) {
                        requests.add(intent)
                        if (failLaunch) throw ActivityNotFoundException()
                    }
                }) { intent -> if (intent.action == "android.intent.action.DEFINE") handlers else emptyList() }
            }
            if (showing) MaterialTheme {
                ReaderDictionaryDialog(selection, actions, onDismiss = { showing = false },
                    onLeaveReader = { left++; showing = false })
            }
        }
        compose.onNodeWithTag(DIALOG).assertIsDisplayed()
    }

    private fun input() = compose.onNodeWithTag("reader-dictionary-input")

    private fun tab(text: String) = compose.onNode(hasText(text) and hasClickAction())

    private fun awaitHeadword(word: String) {
        val headword = hasText(word) and hasAnyAncestor(hasTestTag(RESULT))
        compose.waitUntil(TIMEOUT) {
            compose.onAllNodes(headword, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun awaitText(text: String) {
        compose.waitUntil(TIMEOUT) {
            compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun assertOnlyLocalQueries() = compose.runOnIdle {
        assertTrue(requests.isEmpty())
        assertEquals(0, left)
    }

    private companion object {
        const val DIALOG = "reader-dictionary"
        const val RESULT = "reader-dictionary-result"
        const val TIMEOUT = 20_000L
    }
}
