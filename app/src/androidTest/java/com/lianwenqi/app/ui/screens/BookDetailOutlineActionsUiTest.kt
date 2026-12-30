package com.lianwenqi.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BookDetailOutlineActionsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun statusActionsIncludeLabelsAndKeepMinimumTouchWidthWithEdit() {
        compose.setContent {
            MaterialTheme {
                var pinned by remember { mutableStateOf(false) }
                var updatable by remember { mutableStateOf(false) }
                Column(Modifier.width(256.dp).height(64.dp).background(bookDetailColors().page)) {
                    OutlineItemActions(
                        pinned = pinned,
                        updatable = updatable,
                        onTogglePinned = { pinned = !pinned },
                        onToggleUpdatable = { updatable = !updatable },
                        onEdit = {}
                    )
                }
            }
        }
        compose.onNodeWithText("常驻化")
            .assertIsOff().assertWidthIsAtLeast(48.dp).assertHeightIsEqualTo(48.dp).performClick()
        compose.onNodeWithText("常驻化")
            .assertIsOn().assertWidthIsAtLeast(48.dp).assertHeightIsEqualTo(48.dp)
        compose.onNodeWithText("可更新")
            .assertIsOff().assertWidthIsAtLeast(48.dp).assertHeightIsEqualTo(48.dp).performClick()
        compose.onNodeWithText("可更新")
            .assertIsOn().assertWidthIsAtLeast(48.dp).assertHeightIsEqualTo(48.dp)
        compose.onNodeWithText("编辑").assertIsDisplayed()
        compose.onNodeWithContentDescription("编辑大纲条目")
            .assertWidthIsAtLeast(48.dp).assertHeightIsEqualTo(48.dp)
    }
}
