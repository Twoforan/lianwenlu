package com.lianwenqi.app.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpdateAnnouncementDialogUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun announcementShowsOriginalContactAndCanBeAcknowledged() {
        var visible by mutableStateOf(true)
        compose.setContent {
            LianWenQiTheme {
                if (visible) UpdateAnnouncementDialog { visible = false }
            }
        }
        compose.onNodeWithText("更新公告").assertIsDisplayed()
        val clipboard = InstrumentationRegistry.getInstrumentation().targetContext
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val originalClip = clipboard.primaryClip
        try {
            compose.onNodeWithText("1983845064").performClick()
            compose.runOnIdle {
                assertEquals("1983845064", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
            }
        } finally {
            compose.runOnIdle {
                if (originalClip != null) {
                    clipboard.setPrimaryClip(originalClip)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    clipboard.clearPrimaryClip()
                }
            }
        }
        compose.onNodeWithText("我知道了").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("更新公告").assertDoesNotExist()
    }
}
