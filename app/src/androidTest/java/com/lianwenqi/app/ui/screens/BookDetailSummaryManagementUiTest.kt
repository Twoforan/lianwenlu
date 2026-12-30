package com.lianwenqi.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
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
import com.lianwenqi.app.data.VolumeSummaryFreshness
import com.lianwenqi.app.data.entity.Volume
import com.lianwenqi.app.data.entity.VolumeCompressionPhase
import com.lianwenqi.app.data.entity.VolumeCompressionSession
import com.lianwenqi.app.data.entity.VolumeCompressionStatus
import com.lianwenqi.app.data.entity.VolumeSummary
import com.lianwenqi.app.data.entity.VolumeSummarySourceType
import com.lianwenqi.app.data.entity.VolumeSummaryStatus
import com.lianwenqi.app.ui.theme.AppTypography
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 直接渲染梗概管理弹层，只使用内存版本和回调，不访问书库或模型服务。 */
@RunWith(AndroidJUnit4::class)
class BookDetailSummaryManagementUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun editingCompletesWithActualTextAndReturnsToReading() {
        val fixture = SummaryFixture()
        showSummary(fixture)
        compose.onNodeWithText("整卷梗概").assertIsDisplayed()
        compose.onNodeWithText("模型：隔离测试模型").assertIsDisplayed()
        saveDialogImage("reading-light")

        compose.onNodeWithText("编辑").performClick()
        val edited = "渡口一别后，少年找到了旧信中的藏书楼。\n他决定带着同伴继续追查师父的下落。"
        editor().performScrollTo().performTextReplacement(edited)
        compose.onNodeWithText("完成").assertIsDisplayed().performClick()

        compose.runOnIdle {
            assertEquals(listOf(fixture.active.id to edited), fixture.saved)
            assertEquals(edited, fixture.summaries.getValue(fixture.active.id).effectiveContent)
        }
        editor().assertDoesNotExist()
        compose.onNodeWithText("确认").assertIsDisplayed()
        compose.onNodeWithText(edited).performScrollTo().assertIsDisplayed()
        saveDialogImage("reading-after-save")
        // 供应商未返回用量的说明也必须能够读到，不能在长正文下被截掉。
        compose.onNodeWithText("其中 1 次未返回用量，未虚报 Token")
            .performScrollTo().assertIsDisplayed()
    }

    @Test
    fun dirtyCloseOffersContinueAndPreservesTheDraftInDarkMode() {
        val fixture = SummaryFixture()
        showSummary(fixture, dark = true)
        compose.onNodeWithText("编辑").performClick()
        val draft = "尚未保存的草稿：旧信的署名与师父留下的印记完全相同。"
        editor().performScrollTo().performTextReplacement(draft)
        compose.onNodeWithContentDescription("关闭").performClick()

        compose.onNodeWithText("有未保存的编辑").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(0, fixture.dismissCount)
            assertTrue(fixture.saved.isEmpty())
        }
        saveDialogImage("unsaved-dark")
        compose.onNodeWithText("继续编辑").assertIsDisplayed().performClick()
        compose.onNodeWithText("有未保存的编辑").assertDoesNotExist()
        editor().performScrollTo().assertTextContains(draft)
        compose.onNodeWithText("完成").assertIsDisplayed()
        saveDialogImage("editing-dark")

        compose.onNodeWithText("放弃").performClick()
        editor().assertDoesNotExist()
        compose.onNodeWithText(fixture.active.effectiveContent).performScrollTo().assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(fixture.saved.isEmpty())
            assertEquals(0, fixture.dismissCount)
        }
    }

    @Test
    fun restoringHistoryKeepsItsVersionAndSessionForConfirmAndRetry() {
        val fixture = SummaryFixture()
        showSummary(fixture)
        compose.onNodeWithText("历史").performClick()
        compose.onNodeWithText("历史版本").assertIsDisplayed()
        compose.onNodeWithText("归档版本").performScrollTo().assertIsDisplayed()
        saveDialogImage("history-light")
        compose.onNodeWithText("恢复").performScrollTo().performClick()
        compose.onNodeWithText("恢复这个历史版本？").assertIsDisplayed()
        saveDialogImage("restore-confirm-light")
        compose.onNodeWithText("恢复").performClick()

        compose.runOnIdle {
            assertEquals(listOf(fixture.archived.id), fixture.restored)
            assertEquals(VolumeSummaryStatus.ACTIVE, fixture.summaries.getValue(fixture.archived.id).status)
            assertEquals(VolumeSummaryStatus.ARCHIVED, fixture.summaries.getValue(fixture.active.id).status)
        }
        compose.onNodeWithText(fixture.archived.effectiveContent).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("确认").assertIsDisplayed().performClick()
        compose.onNodeWithText("重试").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(listOf(fixture.archived.compressionSessionId), fixture.confirmed)
            assertEquals(listOf(fixture.archived.compressionSessionId), fixture.retried)
            assertTrue(fixture.saved.isEmpty())
        }
    }

    private fun showSummary(fixture: SummaryFixture, dark: Boolean = false) {
        compose.setContent {
            MaterialTheme(
                colorScheme = if (dark) darkColorScheme() else lightColorScheme(),
                typography = AppTypography
            ) {
                CompressionSummaryDialog(
                    summaryId = fixture.active.id,
                    volume = fixture.volume,
                    loadSummary = { fixture.summaries[it] },
                    loadFreshness = {
                        VolumeSummaryFreshness(
                            stale = false, currentRevision = "fixture-revision",
                            currentChapterCount = 9, missingChapterCount = 0
                        )
                    },
                    loadVersions = { volumeId -> fixture.summaries.values.filter { it.volumeId == volumeId } },
                    loadSession = { id -> id?.let { fixture.session.copy(id = it) } },
                    onDismiss = { fixture.dismissCount++ },
                    onConfirmed = { fixture.confirmed += it },
                    onSave = { id, text -> fixture.save(id, text) },
                    onRestore = { fixture.restore(it) },
                    onRecompress = { fixture.retried += it }
                )
            }
        }
    }

    private fun editor(): SemanticsNodeInteraction = compose.onNode(hasSetTextAction())

    private fun saveDialogImage(name: String) {
        val directory = requireNotNull(
            InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("ui-test-screenshots")
        )
        check(directory.isDirectory || directory.mkdirs())
        // 未保存和恢复确认会叠在阅读弹层上；始终截取最晚弹出的 Dialog。
        val bitmap = compose.onAllNodes(isDialog()).onLast().captureToImage().asAndroidBitmap()
        File(directory, "book-summary-$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private class SummaryFixture {
        val volume = Volume(id = 11, bookId = 1, title = "第一卷 · 山海来信", createdAt = 1_730_000_000_000L)
        val active = VolumeSummary(
            id = 101, bookId = volume.bookId, volumeId = volume.id,
            status = VolumeSummaryStatus.ACTIVE, isCurrent = true,
            sourceType = VolumeSummarySourceType.SYNOPSIS,
            modelContent = "山城少年收到一封旧信，循着信中的地址来到临江渡口。他结识了同样在寻找失踪亲人的旅伴，二人决定同行。\n\n" +
                "夜航途中，追兵试图夺走旧信。少年在船舱里发现一张残缺的地图，地图上的藏书楼与师父失踪前提过的地点相同。\n\n" +
                "天明时，他们抵达雾中的山城。城门守卫认出了旧信上的印记，却拒绝解释印记的来历。",
            modelName = "隔离测试模型", sourceChapterCount = 9, processedChapterCount = 8,
            compressionSessionId = 501, createdAt = 1_730_000_000_000L, updatedAt = 1_730_000_000_000L
        )
        val archived = active.copy(
            id = 102, status = VolumeSummaryStatus.ARCHIVED, isCurrent = null,
            modelContent = "历史版本：少年在故乡发现旧信，决定独自前往渡口寻找失踪的师父。",
            compressionSessionId = 502, createdAt = 1_729_000_000_000L, updatedAt = 1_729_000_000_000L
        )
        val summaries = linkedMapOf(active.id to active, archived.id to archived)
        val session = VolumeCompressionSession(
            id = 501, bookId = volume.bookId, volumeId = volume.id,
            sourceType = VolumeSummarySourceType.SYNOPSIS,
            status = VolumeCompressionStatus.COMPLETED, phase = VolumeCompressionPhase.DONE,
            promptTokens = 1280, completionTokens = 240, cachedTokens = 640,
            actualRequestCount = 3, requestsWithUsage = 2
        )
        val saved = mutableListOf<Pair<Long, String>>()
        val restored = mutableListOf<Long>()
        val confirmed = mutableListOf<Long?>()
        val retried = mutableListOf<Long?>()
        var dismissCount = 0

        fun save(id: Long, text: String): Boolean {
            val summary = summaries[id] ?: return false
            saved += id to text
            summaries[id] = summary.copy(userContent = text)
            return true
        }

        fun restore(id: Long): Boolean {
            if (id !in summaries) return false
            restored += id
            summaries.keys.toList().forEach { key ->
                summaries[key] = summaries.getValue(key).copy(
                    status = if (key == id) VolumeSummaryStatus.ACTIVE else VolumeSummaryStatus.ARCHIVED,
                    isCurrent = if (key == id) true else null
                )
            }
            return true
        }
    }
}
