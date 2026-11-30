package com.lianwenqi.app.ui.screens

import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.lianwenqi.app.data.entity.AiModel
import com.lianwenqi.app.data.entity.Provider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatModelMenuTest {
    @Test
    fun groupingPreservesSettingsOrderAndSeparatesSameNames() {
        val providers = listOf(
            Provider(id = 2, name = "同名厂商", baseUrl = ""),
            Provider(id = 1, name = "同名厂商", baseUrl = ""),
            Provider(id = 3, name = "空厂商", baseUrl = "")
        )
        val models = listOf(
            AiModel(id = 11, providerId = 1, name = "同名模型"),
            AiModel(id = 12, providerId = 1, name = "同名模型"),
            AiModel(id = 21, providerId = 2, name = "同名模型"),
            AiModel(id = 41, providerId = 4, name = "旧数据模型")
        )
        val groups = chatModelGroups(models, providers)
        assertEquals(listOf(2L, 1L, 4L), groups.map { it.providerId })
        assertEquals(listOf(11L, 12L), groups[1].models.map { it.id })
        assertEquals("其他厂商", groups.last().name)
        assertEquals(4, groups.sumOf { it.models.size })
    }

    @Test
    fun popupRemainsWithinScreenForEveryEdgeAndLayoutDirection() {
        val position = ChatModelMenuPositionProvider(margin = 8, topInset = 24, bottomInset = 24)
        val window = IntSize(360, 640)
        val popup = IntSize(320, 480)
        for (direction in listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)) {
            for (anchor in listOf(IntRect(0, 24, 80, 60), IntRect(280, 24, 360, 60),
                IntRect(0, 570, 80, 616), IntRect(280, 570, 360, 616), IntRect(140, 300, 220, 340))) {
                val result = position.calculatePosition(anchor, window, direction, popup)
                assertTrue(result.x >= 8)
                assertTrue(result.x + popup.width <= window.width - 8)
                assertTrue(result.y >= 32)
                assertTrue(result.y + popup.height <= window.height - 32)
            }
        }
    }

    @Test
    fun bottomAnchorOpensAboveAndTopAnchorOpensBelow() {
        val position = ChatModelMenuPositionProvider(8)
        val popup = IntSize(250, 200)
        val window = IntSize(360, 640)
        assertEquals(52, position.calculatePosition(IntRect(100, 8, 200, 44), window, LayoutDirection.Ltr, popup).y)
        assertEquals(352, position.calculatePosition(IntRect(100, 560, 200, 604), window, LayoutDirection.Ltr, popup).y)
    }
}
