package com.lianwenqi.app.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lianwenqi.app.data.OutlineVersionInfo
import com.lianwenqi.app.data.entity.Book
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OutlineVersionCopyUiTest {
    @get:Rule val compose = createComposeRule()
    private val original = OutlineVersionInfo(1, 42, true, null, "原始大纲", 1000, 1)
    private val history = OutlineVersionInfo(2, 42, false, 17, "初遇", 2000, 3)
    private var versions by mutableStateOf(listOf(original, history))
    private var selected by mutableStateOf<Long?>(history.id)
    private var copied: Triple<Boolean, Boolean, Boolean>? = null

    private fun show() {
        compose.setContent {
            MaterialTheme {
                ShelfCopyBookDialog(
                    book = Book(id = 42, title = "山海之间"), night = false, onDismiss = {},
                    versions = versions, selectedVersionId = selected, onSelectVersion = { selected = it },
                    onCopy = { outline, summaries, content -> copied = Triple(outline, summaries, content) }
                )
            }
        }
    }

    @Test fun historyStartsWithBlankStoryAndDoesNotExpandToFullBookWhenSwitchingVersion() {
        show()
        compose.onNodeWithTag("shelf-copy-outline-only").assertIsSelected()
        compose.onNodeWithTag("shelf-copy-confirm").performClick()
        compose.runOnIdle { assertEquals(Triple(true, false, false), copied) }
        compose.onNodeWithTag("shelf-copy-through-volume").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithTag("shelf-copy-confirm").performClick()
        compose.runOnIdle { assertEquals(Triple(true, true, true), copied) }
        compose.onNodeWithTag("shelf-copy-version").performScrollTo().performClick()
        compose.onNodeWithTag("shelf-copy-version-1").performClick()
        compose.onNodeWithTag("shelf-copy-confirm").performClick()
        compose.runOnIdle {
            assertEquals(original.id, selected)
            assertEquals(Triple(true, false, false), copied)
        }
        compose.onNodeWithTag("shelf-copy-summaries").performScrollTo().performClick()
        compose.onNodeWithTag("shelf-copy-confirm").performClick()
        compose.runOnIdle { assertEquals(Triple(true, true, false), copied) }
    }

    @Test fun deletedSelectionBlocksCopyUntilTheUserChoosesAnotherSource() {
        show()
        compose.runOnIdle { versions = emptyList() }
        compose.onNodeWithText("所选版本已删除，请重新选择大纲。").assertExists()
        compose.onNodeWithTag("shelf-copy-confirm").assertIsNotEnabled()
        compose.onNodeWithTag("shelf-copy-version").performScrollTo().performClick()
        compose.onNodeWithTag("shelf-copy-version-current").performClick()
        compose.onNodeWithTag("shelf-copy-confirm").assertIsEnabled()
    }

    @Test fun missingVolumeDoesNotOfferStoryButManualVersionKeepsIndependentChoices() {
        val manual = history.copy(id = 3, volumeId = null, name = "旧稿")
        versions = listOf(history.copy(volumeId = -1), manual)
        show()
        compose.onNodeWithTag("shelf-copy-through-volume").assertDoesNotExist()
        compose.onNodeWithTag("shelf-copy-summaries").assertDoesNotExist()
        compose.onNodeWithTag("shelf-copy-confirm").performClick()
        compose.runOnIdle { assertEquals(Triple(true, false, false), copied) }
        compose.onNodeWithTag("shelf-copy-version").performScrollTo().performClick()
        compose.onNodeWithTag("shelf-copy-version-3").performClick()
        compose.onNodeWithText("旧稿 · 手动保存").assertExists()
        compose.onNodeWithTag("shelf-copy-content").performScrollTo().performClick()
        compose.onNodeWithTag("shelf-copy-confirm").performClick()
        compose.runOnIdle { assertEquals(Triple(true, false, true), copied) }
    }
}
