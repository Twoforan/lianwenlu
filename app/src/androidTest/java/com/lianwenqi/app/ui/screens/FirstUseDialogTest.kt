package com.lianwenqi.app.ui.screens

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.about.FirstUseConsent
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(AndroidJUnit4::class)
class FirstUseDialogTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temp = TemporaryFolder(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)

    private val accepted = AtomicBoolean()
    private val declined = AtomicBoolean()

    private fun show(store: FirstUseConsent) {
        compose.setContent {
            LianWenQiTheme {
                FirstUseDialog(store, onDecline = { declined.set(true) }, onAccepted = { accepted.set(true) })
            }
        }
    }

    @Test fun readingReturningAndDecliningDoNotRecordConsent() {
        val store = FirstUseConsent(temp.root)
        show(store)
        compose.onNodeWithText("查看用户隐私与协议").performScrollTo().performClick()
        compose.onNodeWithText("本机数据").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("查看免责声明").performScrollTo().performClick()
        compose.onNodeWithText("开发者的责任范围").performScrollTo().assertIsDisplayed()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.onNodeWithText("使用协议与风险提示").assertIsDisplayed()
        assertFalse(declined.get())
        compose.onNodeWithText("不同意并退出").performClick()
        assertTrue(declined.get())
        assertFalse(accepted.get())
        assertFalse(store.isAccepted())
    }

    @Test fun acceptanceIsSavedBeforeContinuing() {
        show(FirstUseConsent(temp.root))
        compose.onNodeWithText("同意并继续").performClick()
        compose.waitUntil(5_000) { accepted.get() }
        assertTrue(FirstUseConsent(temp.root).isAccepted())
        assertFalse(declined.get())
    }

    @Test fun failedSaveKeepsTheChoiceOpen() {
        show(FirstUseConsent(temp.newFile()))
        compose.onNodeWithText("同意并继续").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodes(androidx.compose.ui.test.hasText("无法保存同意记录", substring = true))
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertFalse(accepted.get())
        compose.onNodeWithText("不同意并退出").performClick()
        assertTrue(declined.get())
    }
}
