package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.data.entity.VolumeCompressionPhase
import com.lianwenqi.app.data.entity.VolumeCompressionSession
import com.lianwenqi.app.data.entity.VolumeCompressionStatus
import com.lianwenqi.app.data.entity.VolumeSummary
import com.lianwenqi.app.data.entity.VolumeSummarySourceType
import com.lianwenqi.app.ui.theme.AppTypography
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Production candidate dialog, in-memory fixture only: no book writes or provider calls. */
@RunWith(AndroidJUnit4::class)
class CompressionCandidatePreviewTest {
    @get:Rule val compose = createComposeRule()

    @Test fun editCompletionNeedsExplicitConfirmAndPreservesTheEditedText() {
        val fixture = Fixture()
        show(fixture)
        compose.onNodeWithText("确认").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("编辑").assertIsDisplayed()
        compose.onNodeWithText("重试").assertIsDisplayed()
        compose.onNodeWithText("放弃").assertIsDisplayed()
        compose.onNodeWithText(fixture.summary.effectiveContent).performScrollTo().assertIsDisplayed()
        screenshot("candidate-dialog-light.png")
        compose.onNodeWithText("编辑").performClick()
        val edited = "少年在藏书楼找到师父留下的笔记，决定先返回渡口。\n同伴认出了信中提到的船主，两人准备次日再访山城。"
        editor().performScrollTo().performTextReplacement(edited)
        compose.onNodeWithText("确认").assertDoesNotExist()
        compose.onNodeWithText("完成").assertIsDisplayed().performClick()
        compose.onNodeWithText(edited).performScrollTo().assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(fixture.confirmed.isEmpty())
            assertTrue(fixture.discarded.isEmpty())
            assertTrue(fixture.retried.isEmpty())
        }
        compose.onNodeWithText("确认").performClick()
        compose.runOnIdle { assertEquals(listOf(fixture.session.id to edited), fixture.confirmed) }
    }

    @Test fun cancellingAnEditOnlyResetsDraftAndPreviewActionsKeepTheirCallbacks() {
        val fixture = Fixture()
        show(fixture, dark = true)
        compose.onNodeWithText(fixture.summary.effectiveContent).performScrollTo().assertIsDisplayed()
        screenshot("candidate-dialog-dark.png")
        compose.onNodeWithText("编辑").performClick()
        editor().performScrollTo().performTextReplacement("不应确认或持久化的临时修改")
        compose.onNodeWithText("放弃").performClick()
        compose.runOnIdle { assertTrue(fixture.discarded.isEmpty()); assertTrue(fixture.confirmed.isEmpty()) }
        compose.onNodeWithText(fixture.summary.effectiveContent).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("重试").performClick()
        compose.onNodeWithText("放弃").performClick()
        compose.onNodeWithContentDescription("关闭压缩完成 · 待确认").performClick()
        compose.runOnIdle {
            assertEquals(listOf(fixture.session.id), fixture.retried)
            assertEquals(listOf(fixture.session.id), fixture.discarded)
            assertTrue(fixture.confirmed.isEmpty())
            assertEquals(1, fixture.closed)
        }
    }

    @Test fun longCandidateKeepsFooterReachableAndUsageOutsideThePreviewText() {
        val fixture = Fixture(long = true)
        show(fixture)
        compose.onNodeWithText("确认").assertIsDisplayed()
        compose.onNodeWithText("编辑").assertIsDisplayed()
        compose.onNodeWithText("重试").assertIsDisplayed()
        compose.onNodeWithText("放弃").assertIsDisplayed()
        compose.onNodeWithText("真实用量").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("其中 1 次未返回用量，未虚报 Token").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("确认").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭压缩完成 · 待确认").assertIsDisplayed()
        compose.runOnIdle { assertTrue(fixture.confirmed.isEmpty()); assertTrue(fixture.discarded.isEmpty()) }
    }

    private fun show(fixture: Fixture, dark: Boolean = false) {
        compose.setContent {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme(), typography = AppTypography) {
                CompressionCandidateDialog(
                    volumeTitle = "第一卷 · 山海来信",
                    session = fixture.session,
                    loadSession = { fixture.session },
                    loadSummary = { fixture.summary },
                    onDismiss = { fixture.closed++ },
                    onConfirm = { id, text -> fixture.confirmed += id to text },
                    onDiscard = { fixture.discarded += it },
                    onRecompress = { fixture.retried += it }
                )
            }
        }
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithText("编辑").assertIsEnabled() }.isSuccess }
    }

    private fun editor(): SemanticsNodeInteraction = compose.onNode(hasSetTextAction())

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(requireNotNull(context.getExternalFilesDir(null)), name)
        val bitmap = compose.onAllNodes(isDialog()).onLast().captureToImage().asAndroidBitmap()
        file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    private class Fixture(long: Boolean = false) {
        private val content = if (long) (1..70).joinToString("\n\n") { "第${it}段前情：少年循着旧信抵达山城，与同伴追查师父的下落，逐步拼起地图中失落的线索。" }
            else "山城少年收到一封旧信，循着信中的地址来到临江渡口，结识了同样在寻找失踪亲人的旅伴。\n\n夜航途中，追兵试图夺走旧信。少年在船舱里发现残缺地图，地图上的藏书楼与师父失踪前提过的地点相同。\n\n天明时，他们抵达雾中的山城，准备向城门守卫打听信上印记的来历。"
        val summary = VolumeSummary(
            id = 101, bookId = 1, volumeId = 11,
            modelContent = content, modelName = "演示模型",
            sourceChapterCount = 9, processedChapterCount = 8,
            compressionSessionId = 501, createdAt = 1_730_000_000_000L
        )
        val session = VolumeCompressionSession(
            id = 501, bookId = 1, volumeId = 11, sourceType = VolumeSummarySourceType.SYNOPSIS,
            status = VolumeCompressionStatus.AWAITING_CONFIRMATION,
            phase = VolumeCompressionPhase.AWAITING_CONFIRMATION,
            candidateSummaryId = summary.id, promptTokens = 1280, completionTokens = 240,
            cachedTokens = 640, actualRequestCount = 3, requestsWithUsage = 2
        )
        val confirmed = mutableListOf<Pair<Long, String>>()
        val discarded = mutableListOf<Long>()
        val retried = mutableListOf<Long>()
        var closed = 0
    }
}
