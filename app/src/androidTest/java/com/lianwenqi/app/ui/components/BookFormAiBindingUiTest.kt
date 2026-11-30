package com.lianwenqi.app.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Book
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.data.entity.ProviderKey
import com.lianwenqi.app.ui.theme.AppTypography
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 仅渲染书籍表单并使用内存 AI 配置，验证绑定选择与提交结果。 */
@RunWith(AndroidJUnit4::class)
class BookFormAiBindingUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val provider = Provider(id = 2L, name = "测试供应商", baseUrl = "https://example.invalid/v1")
    private val key = ProviderKey(id = 10L, providerId = provider.id, name = "测试密钥", apiKey = "fixture-key")
    private val model = AiModel(
        id = 21L,
        providerId = provider.id,
        providerKeyId = key.id,
        name = "fixture-model",
        alias = "表单测试模型"
    )
    private var submitted: BookFormResult? = null

    private fun showForm(initial: Book? = null) {
        compose.setContent {
            MaterialTheme(typography = AppTypography) {
                BookFormDialog(
                    dialogTitle = if (initial == null) "新建书籍" else "编辑书籍",
                    initial = initial,
                    groups = emptyList(),
                    aiModels = listOf(model),
                    aiProviders = listOf(provider),
                    aiProviderKeys = listOf(key),
                    onPickCover = { _, callback -> callback(null) },
                    onCreateGroup = { 0L },
                    onConfirm = { submitted = it },
                    onDismiss = {}
                )
            }
        }
    }

    @Test
    fun createFormExpandsModelOptionsAndSubmitsSelectedModelId() {
        showForm()
        compose.onNodeWithText("绑定 AI").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("不绑定").performScrollTo().performClick()
        compose.onNodeWithText("表单测试模型").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("测试供应商 · 测试密钥 · fixture-model").assertIsDisplayed()
        compose.onNodeWithText("表单测试模型").performClick()
        compose.onAllNodes(hasSetTextAction(), useUnmergedTree = true)[0]
            .performScrollTo().performTextReplacement("新建绑定书籍")
        compose.onNodeWithText("添加书籍").performClick()
        compose.runOnIdle {
            assertEquals("新建绑定书籍", submitted?.title)
            assertEquals(model.id, submitted?.aiModelId)
        }
    }

    @Test
    fun editFormShowsExistingModelAndCanUnbindIt() {
        showForm(Book(id = 99L, title = "已有书籍", aiModelId = model.id))
        compose.onNodeWithText("表单测试模型").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("表单测试模型").performClick()
        compose.onAllNodesWithText("不绑定")[0].performScrollTo().performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            assertEquals("已有书籍", submitted?.title)
            assertEquals(0L, submitted?.aiModelId)
        }
    }
}
