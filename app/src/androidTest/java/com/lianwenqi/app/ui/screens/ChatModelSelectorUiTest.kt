package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatModelSelectorUiTest {
    @get:Rule val rule = createComposeRule()

    private val providers = (1L..36L).map { Provider(id = it, name = "测试厂商 $it", baseUrl = "https://example.invalid") }
    private val models = providers.flatMap { provider ->
        (1L..100L).map { index ->
            AiModel(id = provider.id * 1000 + index, providerId = provider.id,
                name = "model-$index", alias = if (index == 100L) "最后一个超长模型名称用于验证列表边界与省略显示 $index" else "模型 $index")
        }
    }

    private fun saveMenu(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir("model-menu-review"))
        directory.mkdirs()
        rule.waitForIdle()
        File(directory, "$name.png").outputStream().use {
            requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun tapOutsideDirectory() {
        rule.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        val metrics = instrumentation.targetContext.resources.displayMetrics
        // 点击应用右上方留白，避开前一用例可能尚未关闭的软键盘。
        val x = metrics.widthPixels - 2f * metrics.density
        val y = 64f * metrics.density
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(downTime, downTime + 50, MotionEvent.ACTION_UP, x, y, 0)
        try {
            assertTrue("无法注入菜单外点击", instrumentation.uiAutomation.injectInputEvent(down, true))
            assertTrue("无法注入菜单外点击", instrumentation.uiAutomation.injectInputEvent(up, true))
        } finally {
            down.recycle()
            up.recycle()
        }
        rule.waitForIdle()
    }

    @Test
    fun chatMenuExpandsProvidersInlineIndependentlyAndCanReachLastModels() {
        var selected = 1001L
        rule.setContent {
            MaterialTheme {
                var active by remember { mutableStateOf(selected) }
                Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopEnd) {
                    ModelSelectorChip(models, providers, active, onSelect = { selected = it; active = it })
                }
            }
        }
        rule.onNodeWithTag("chat-model-selector").performClick()
        rule.onNodeWithTag("chat-model-provider-1").assertIsSelected()
        rule.onNodeWithTag("chat-model-option-1-1001-0").assertIsSelected()
        rule.onNodeWithText("选择模型").assertDoesNotExist()
        rule.onNodeWithText("先选择厂商，再选择模型").assertDoesNotExist()
        rule.onNodeWithTag("chat-model-search").assertDoesNotExist()
        rule.onNodeWithTag("chat-model-directory").assertIsDisplayed()
        saveMenu("chat-inline-directory")

        // Open a second vendor without navigating away from the first vendor's expanded models.
        rule.onNodeWithTag("chat-model-directory")
            .performScrollToNode(hasTestTag("chat-model-provider-36"))
        rule.onNodeWithTag("chat-model-provider-36").performClick()
        rule.onNodeWithTag("chat-model-directory")
            .performScrollToNode(hasTestTag("chat-model-option-36-36100-99"))
        rule.onNodeWithTag("chat-model-option-36-36100-99").assertIsDisplayed()

        rule.onNodeWithTag("chat-model-directory")
            .performScrollToNode(hasTestTag("chat-model-provider-1"))
        rule.onNodeWithTag("chat-model-option-1-1001-0").assertIsSelected()
        rule.onNodeWithTag("chat-model-directory")
            .performScrollToNode(hasTestTag("chat-model-provider-36"))
        rule.onNodeWithTag("chat-model-provider-36").performClick()
        rule.onNodeWithTag("chat-model-option-36-36100-99").assertDoesNotExist()
        rule.onNodeWithTag("chat-model-provider-36").performClick()
        rule.onNodeWithTag("chat-model-directory")
            .performScrollToNode(hasTestTag("chat-model-option-36-36100-99"))
        rule.onNodeWithTag("chat-model-option-36-36100-99").performClick()
        rule.runOnIdle { assertEquals(36100L, selected) }
        rule.onNodeWithTag("chat-model-menu").assertDoesNotExist()

        // Reopening defaults to the vendor containing the active model and marks that model.
        rule.onNodeWithTag("chat-model-selector").performClick()
        rule.onNodeWithTag("chat-model-directory")
            .performScrollToNode(hasTestTag("chat-model-provider-36"))
        rule.onNodeWithTag("chat-model-provider-36").assertIsSelected()
        rule.onNodeWithTag("chat-model-directory")
            .performScrollToNode(hasTestTag("chat-model-option-36-36100-99"))
        rule.onNodeWithTag("chat-model-option-36-36100-99").assertIsSelected()
    }

    @Test
    fun sidebarMenuFitsNearBottomAndDismissesOnBackOrOutsideTap() {
        var selected = 1001L
        rule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.BottomEnd) {
                    AssistantModelSelector(models, providers, selected, { selected = it }, Modifier.width(220.dp))
                }
            }
        }
        rule.onNodeWithTag("chat-model-selector").performClick()
        val menu = rule.onNodeWithTag("chat-model-menu").fetchSemanticsNode().boundsInWindow
        val activity = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics
        assertTrue("菜单左侧越界", menu.left >= 0)
        assertTrue("菜单顶部越界", menu.top >= 0)
        assertTrue("菜单右侧越界", menu.right <= activity.widthPixels)
        assertTrue("菜单底部越界", menu.bottom <= activity.heightPixels)

        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        rule.waitForIdle()
        rule.onNodeWithTag("chat-model-menu").assertDoesNotExist()
        rule.runOnIdle { assertEquals(1001L, selected) }

        rule.onNodeWithTag("chat-model-selector").performClick()
        tapOutsideDirectory()
        rule.onNodeWithTag("chat-model-menu").assertDoesNotExist()
        rule.runOnIdle { assertEquals(1001L, selected) }
    }

    @Test
    fun emptyModelsHaveAnExplanationAndOutsideTapDismissesMenu() {
        rule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
                    ModelSelectorChip(emptyList(), emptyList(), 0L, onSelect = {})
                }
            }
        }
        rule.onNodeWithTag("chat-model-selector").performClick()
        rule.onNodeWithText("暂无可用模型").assertIsDisplayed()
        rule.onNodeWithText("请先在设置中添加厂商和模型").assertIsDisplayed()
        tapOutsideDirectory()
        rule.onNodeWithTag("chat-model-menu").assertDoesNotExist()
    }
}
