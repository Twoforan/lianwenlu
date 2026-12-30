package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.ApiType
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.ProviderKey
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 纯内存组件测试；凭证为虚构字符串，不初始化 ViewModel、数据库或网络。 */
@RunWith(AndroidJUnit4::class)
class ProviderKeyDialogUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val provider = Provider(
        id = 601L,
        name = "接口选择演示供应商",
        baseUrl = "https://key-dialog.invalid/v1",
        apiType = ApiType.ANTHROPIC_MESSAGES,
        createdAt = 11L
    )

    @Test
    fun newKeyDefaultsToChatOffersThreeChoicesAndSavesSelectedProtocol() {
        var saved: ProviderKey? = null
        showDialog(initial = null) { saved = it }
        composeRule.onNodeWithText("API备注名称").assertIsDisplayed()
        composeRule.onNodeWithText("API接口").assertIsDisplayed()
        composeRule.onNodeWithText(ApiType.CHAT_COMPLETIONS.label).assertIsDisplayed()
        composeRule.onNodeWithText(ApiType.ANTHROPIC_MESSAGES.label).assertDoesNotExist()
        saveScreenshot("closed")

        composeRule.onNodeWithText(ApiType.CHAT_COMPLETIONS.label).performClick()
        composeRule.onAllNodesWithText(ApiType.CHAT_COMPLETIONS.label).assertCountEquals(2)
        composeRule.onAllNodesWithText(ApiType.RESPONSES.label).assertCountEquals(1)
        composeRule.onAllNodesWithText(ApiType.ANTHROPIC_MESSAGES.label).assertCountEquals(1)
        composeRule.onNodeWithContentDescription("已选择").assertIsDisplayed()
        saveScreenshot("open")

        composeRule.onNodeWithText(ApiType.RESPONSES.label).performScrollTo().performClick()
        composeRule.onAllNodesWithText(ApiType.RESPONSES.label).assertCountEquals(1)
        composeRule.onNodeWithText(ApiType.CHAT_COMPLETIONS.label).assertDoesNotExist()
        composeRule.onNodeWithText(ApiType.ANTHROPIC_MESSAGES.label).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("已选择").assertDoesNotExist()
        saveScreenshot("selected")

        val fields = composeRule.onAllNodes(hasSetTextAction(), useUnmergedTree = true)
        fields.assertCountEquals(2)
        fields[0].performScrollTo().performTextReplacement("响应接口备注")
        fields[1].performScrollTo().performTextReplacement("fixture-only-dialog-new")
        composeRule.onNodeWithText("添加秘钥").performClick()
        composeRule.runOnIdle {
            assertNotNull(saved)
            assertEquals(ApiType.RESPONSES, saved!!.apiType)
            assertEquals(provider.id, saved!!.providerId)
            assertEquals("响应接口备注", saved!!.name)
            assertEquals("fixture-only-dialog-new", saved!!.apiKey)
            assertTrue(saved!!.enabled)
        }
    }

    @Test
    fun editingShowsStoredProtocolAndChangingOnlyProtocolPreservesOtherFields() {
        val original = ProviderKey(
            id = 611L,
            providerId = provider.id,
            name = "原有备注",
            apiKey = "fixture-only-dialog-existing",
            enabled = false,
            createdAt = 123L,
            updatedAt = 456L,
            apiType = ApiType.RESPONSES
        )
        var saved: ProviderKey? = null
        showDialog(original) { saved = it }
        composeRule.onNodeWithText("编辑API秘钥").assertIsDisplayed()
        composeRule.onAllNodes(hasSetTextAction(), useUnmergedTree = true)[0].assertTextEquals(original.name)
        composeRule.onNodeWithText(ApiType.RESPONSES.label).assertIsDisplayed().performClick()
        composeRule.onNodeWithText(ApiType.ANTHROPIC_MESSAGES.label)
            .performScrollTo().performClick()
        composeRule.onNodeWithText(ApiType.RESPONSES.label).assertDoesNotExist()
        composeRule.onNodeWithText("保存").performClick()
        composeRule.runOnIdle {
            assertEquals(original.copy(apiType = ApiType.ANTHROPIC_MESSAGES), saved)
        }
    }

    @Test
    fun providerSummaryShowsWebsiteWithoutAnyProtocolName() {
        val key = ProviderKey(
            id = 621L,
            providerId = provider.id,
            name = "演示密钥",
            apiKey = "fixture-only-summary",
            apiType = ApiType.RESPONSES
        )
        val model = AiModel(
            id = 631L,
            providerId = provider.id,
            providerKeyId = key.id,
            name = "fixture-model"
        )
        composeRule.setContent {
            LianWenQiTheme(darkTheme = false) {
                ProvidersTab(
                    providers = listOf(provider),
                    providerKeys = listOf(key),
                    models = listOf(model),
                    activeModelId = model.id,
                    expandedProviderIds = setOf(provider.id),
                    onToggleProvider = { _, _ -> },
                    onAddProvider = {},
                    onEditProvider = {},
                    onDeleteProvider = {},
                    onAddKey = {},
                    onEditKey = {},
                    onDeleteKey = {},
                    onToggleKey = { _, _ -> },
                    onAddModel = { _, _ -> },
                    onEditModel = {},
                    onDeleteModel = {},
                    onSetActive = {},
                    onFetchModels = { _, _, _ -> },
                    onTestChat = { _, _, _, _ -> }
                )
            }
        }
        composeRule.onNodeWithText(provider.baseUrl).assertIsDisplayed()
        ApiType.entries.forEach { type ->
            composeRule.onNodeWithText(type.label).assertDoesNotExist()
        }
    }

    private fun showDialog(initial: ProviderKey?, onSave: (ProviderKey) -> Unit) {
        composeRule.setContent {
            LianWenQiTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize().testTag(FIXTURE_TAG)) {
                    KeyDialog(
                        provider = provider,
                        initial = initial,
                        onDismiss = {},
                        onSave = { key, _ -> onSave(key) }
                    )
                }
            }
        }
    }

    private fun saveScreenshot(state: String) {
        composeRule.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir(null))
        check(directory.isDirectory || directory.mkdirs())
        val output = File(directory, "provider-key-dialog-$state.png")
        val bitmap = composeRule.onNodeWithTag(FIXTURE_TAG).captureToImage().asAndroidBitmap()
        output.outputStream().use { stream ->
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
        }
        assertTrue(output.length() > 0L)
        Log.i("ProviderKeyDialogUiTest", "Saved ${output.absolutePath}")
    }

    private companion object {
        const val FIXTURE_TAG = "provider-key-dialog-fixture"
    }
}
