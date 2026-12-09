package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.entity.StyleProfile
import com.lianwenqi.app.data.style.StyleLibraryState
import com.lianwenqi.app.data.style.StyleProfileRow
import com.lianwenqi.app.data.style.StyleProfileSummaryReader
import com.lianwenqi.app.ui.theme.AppTypography
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Production Compose components with isolated sample data; never opens the user's database. */
@RunWith(AndroidJUnit4::class)
class StyleProfilesManagementUiTest {
    @get:Rule val compose = createComposeRule()
    private val profiles = listOf(
        StyleProfile(id = 11L, name = "冷峻叙事", updatedAt = 1733817600000L),
        StyleProfile(id = 22L, name = "明快对白", updatedAt = 1733644800000L),
        StyleProfile(id = 33L, name = "温柔细腻", updatedAt = 1733731200000L)
    )
    private fun library(items: List<StyleProfile> = profiles) = StyleLibraryState(
        loading = false,
        rows = items.map {
            val overview = when (it.id) {
                11L -> "以克制的短句推动叙事，借环境细节呈现人物情绪，保留适度的留白。"
                22L -> "对白自然明快，句式简洁灵活，在人物互动中推动情节与情绪变化。"
                else -> "用细腻的感官描写勾勒日常，让情绪在舒缓的叙事节奏中自然流露。"
            }
            StyleProfileRow(it, StyleProfileSummaryReader.read(it).copy(overview = overview, recognizable = true))
        }
    )

    @Test
    fun allFourSortOrdersAndTagLibraryCallback() {
        val details = mutableListOf<Long>()
        val tags = mutableListOf<Long>()
        compose.setContent { Page(library(), onOpen = { details += it }, onTags = { tags += it }) }
        compose.onNodeWithText("我的文风档案").assertDoesNotExist()
        compose.onNodeWithText("3 个档案").assertIsDisplayed()
        assertOrder(11, 33, 22)
        screenshot("01-profiles.png")
        compose.onNodeWithTag("style-profile-sort").performClick()
        compose.onNodeWithText("按时间").assertIsDisplayed()
        compose.onNodeWithText("按名称").assertIsDisplayed()
        compose.onNodeWithText("正序").assertIsDisplayed()
        compose.onNodeWithText("倒序").assertIsDisplayed()
        screenshot("02-sort-menu.png")
        compose.onNodeWithText("正序").performClick()
        assertOrder(22, 33, 11)
        choose("按名称")
        assertOrder(11, 22, 33)
        choose("倒序")
        assertOrder(33, 22, 11)
        choose("按时间")
        assertOrder(11, 33, 22)
        compose.onNodeWithTag("style-profile-tags-11").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(11L), tags)
            assertEquals(emptyList<Long>(), details)
        }
    }

    @Test
    fun longPressSelectCancelAndConfirmDeleteOnlyCheckedProfiles() {
        var current by mutableStateOf(library())
        val deleted = mutableListOf<Set<Long>>()
        compose.setContent {
            Page(current, onDelete = { ids ->
                deleted += ids
                current = library(profiles.filterNot { it.id in ids })
            })
        }
        compose.onNodeWithTag("style-profile-11").performTouchInput { longClick() }
        compose.onNodeWithText("已选 1 个档案").assertIsDisplayed()
        compose.onNodeWithTag("style-profile-sort").assertDoesNotExist()
        compose.onNodeWithTag("style-profile-tags-11").assertDoesNotExist()
        compose.onNodeWithTag("style-profile-33").performScrollTo().performClick()
        compose.onNodeWithText("已选 2 个档案").assertIsDisplayed()
        screenshot("03-multi-select.png")
        compose.onNodeWithTag("style-profile-delete").performScrollTo().performClick()
        compose.onNodeWithText("删除文风档案").assertIsDisplayed()
        compose.onNodeWithText("此操作不可撤销，请谨慎操作").assertIsDisplayed()
        screenshot("04-delete-confirm.png")
        compose.onAllNodesWithText("取消", useUnmergedTree = true).onLast().performClick()
        compose.runOnIdle { assertEquals(emptyList<Set<Long>>(), deleted) }
        compose.onNodeWithText("已选 2 个档案").assertIsDisplayed()
        compose.onNodeWithTag("style-profile-33").performClick()
        compose.onNodeWithTag("style-profile-11").performScrollTo().performClick()
        compose.onNodeWithText("已选 0 个档案").assertIsDisplayed()
        compose.onNodeWithTag("style-profile-delete").assertIsNotEnabled()
        compose.onNodeWithTag("style-profile-11").performClick()
        compose.onNodeWithTag("style-profile-33").performScrollTo().performClick()
        compose.onNodeWithTag("style-profile-delete").performScrollTo().performClick()
        compose.onNodeWithText("删除", useUnmergedTree = true).performClick()
        compose.runOnIdle { assertEquals(listOf(setOf(11L, 33L)), deleted) }
        compose.onNodeWithTag("style-profile-11").assertDoesNotExist()
        compose.onNodeWithTag("style-profile-33").assertDoesNotExist()
        compose.onNodeWithText("1 个档案").assertIsDisplayed()
        compose.onNodeWithTag("style-profile-sort").assertIsDisplayed()
    }

    private fun choose(label: String) {
        compose.onNodeWithTag("style-profile-sort").performClick()
        compose.onNodeWithText(label).performClick()
    }

    private fun assertOrder(vararg ids: Long) {
        val positions = ids.map { id ->
            compose.onNodeWithTag("style-profile-$id").fetchSemanticsNode().positionInRoot.y
        }
        assertEquals(positions.sorted(), positions)
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        // Allow the emulator compositor to present popup/dialog windows before the device screenshot.
        android.os.SystemClock.sleep(300)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.cacheDir, "style-management-ui").apply { mkdirs() }
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(directory, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Page(
        state: StyleLibraryState,
        onOpen: (Long) -> Unit = {},
        onTags: (Long) -> Unit = {},
        onDelete: (Set<Long>) -> Unit = {}
    ) {
        MaterialTheme(colorScheme = lightColorScheme(), typography = AppTypography) {
            val palette = rememberStyleSettingsPalette()
            Scaffold(
                containerColor = palette.page,
                topBar = {
                    Column {
                        TopAppBar(
                            title = { Text("文风管理", color = palette.title) },
                            navigationIcon = {
                                IconButton(onClick = {}) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = palette.title)
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.page)
                        )
                        StyleManagementTabBar(0, palette, state.rows.size, 0, {})
                    }
                }
            ) { padding ->
                Column(
                    Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                        .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 24.dp)
                ) {
                    StyleProfilesTab(
                        library = state, palette = palette, onCreate = {}, onRetry = {},
                        onOpenProfile = onOpen, onOpenProfileTags = onTags, onDeleteProfiles = onDelete
                    )
                }
            }
        }
    }
}
