package io.legado.app.feature.reader.core.transition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageCurlGeometryTest {
    @Test fun curlShadowColorsSoftenTheLegacyGradientDrawables() {
        // 刻意偏离原版峰值（0xFF/0x80/0xB0）：折缝全不透明黑边观感偏重，
        // 峰值 alpha 按约六成调轻，色相与渐变结构不变。
        assertEquals(0x99111111.toInt(), ReaderCurlVisualPolicy.backShadowDarkArgb)
        assertEquals(0x4D111111.toInt(), ReaderCurlVisualPolicy.frontShadowDarkArgb)
        assertEquals(0x73333333.toInt(), ReaderCurlVisualPolicy.folderShadowDarkArgb)
    }

    @Test fun choosesTouchedCornerAndProducesFiniteBezierFrame() {
        val frame = PageCurlGeometry.calculate(1080f, 1920f, 800f, 1400f)
        assertNotNull(frame)
        frame!!
        assertEquals(CurlPoint(1080f, 1920f), frame.corner)
        assertTrue(frame.isValid)
        assertTrue(frame.touchToCornerDistance > 0f)
    }

    @Test fun mirrorLinearPartIsAReflection() {
        val frame = PageCurlGeometry.calculate(1080f, 1920f, 700f, 1300f)
        assertNotNull(frame)
        val mirror = frame!!.mirror
        val determinant = mirror.scaleX * mirror.scaleY - mirror.skewX * mirror.skewY
        assertEquals(-1f, determinant, .001f)
    }

    @Test fun invalidViewportHasNoFrame() {
        assertEquals(null, PageCurlGeometry.calculate(0f, 1920f, 1f, 1f))
    }

    @Test fun legacyMiddleZonesChooseStableCurlCorners() {
        val height = 900f
        for (direction in ReaderTurnDirection.entries) for (downY in listOf(350f, 450f, 500f)) {
            val corner = ReaderCurlTouchPolicy.corner(direction, downY, 500f, height, automatic = false)
            val y = ReaderCurlTouchPolicy.dragY(corner, downY, 250f, 430f, 500f, height)
            assertEquals(500f, corner.x)
            assertEquals(ReaderCurlTouchPolicy.settledY(corner.y, height), y)
        }
    }

    @Test fun steepDragsFromAllFourCornersKeepTheGripAndFollowTheFinger() {
        val width = 1080f
        val height = 2400f
        for (direction in ReaderTurnDirection.entries) for (top in listOf(true, false)) {
            val left = direction == ReaderTurnDirection.PREVIOUS
            val downY = if (top) 80f else height - 80f
            val corner = ReaderCurlTouchPolicy.corner(direction, downY, width, height, automatic = false)
            assertEquals(CurlPoint(if (left) 0f else width, if (top) 0f else height), corner)
            val x = if (left) 300f else width - 300f
            for (dy in listOf(200f, 300f, 1900f)) {
                val rawY = if (top) dy else height - dy
                val y = ReaderCurlTouchPolicy.dragY(corner, downY, x, rawY, width, height)
                if (dy <= 300f) assertEquals(rawY, y)
                val frame = PageCurlGeometry.calculate(width, height, x, y, corner)!!
                assertEquals(CurlPoint(x, y), frame.touch)
                assertTrue(frame.start1.x in 0f..width)
                if (dy == 300f) assertEquals(x, frame.end1.x, .001f)
            }
        }
    }

    @Test fun leftCornerBackTurnCommitsOffTheRightEdgeOrReturnsToItsOrigin() {
        val direction = ReaderTurnDirection.PREVIOUS
        val width = 1080f
        val height = 1920f
        for (y in listOf(50f, height - 50f)) {
            val corner = ReaderCurlTouchPolicy.corner(direction, y, width, height, automatic = false)
            val target = ReaderCurlTouchPolicy.settledX(direction, true, width, corner.x)
            assertEquals(2f * width, target)
            val frame = PageCurlGeometry.calculate(width, height, target,
                ReaderCurlTouchPolicy.settledY(corner.y, height), corner)!!
            assertTrue(frame.start1.x > width)
            assertEquals(0f, ReaderCurlTouchPolicy.settledX(direction, false, width, corner.x))
        }
    }

    @Test fun automaticTurnsLiftTheSheetBetweenTwoFlatEndpoints() {
        for (corner in listOf(0f, 900f)) {
            fun y(t: Float) = ReaderCurlTouchPolicy.automaticY(corner, 500f, 900f, t)
            assertEquals(corner, y(0f))
            assertEquals(corner, y(1f))
            assertEquals(y(.25f), y(.75f))
            assertEquals(if (corner == 0f) 90f else 810f, y(.5f))
        }
    }

    @Test fun simulationSettleCrossesTheLegacyHorizontalViewportBoundary() {
        assertEquals(1000f, ReaderCurlTouchPolicy.settledX(ReaderTurnDirection.PREVIOUS, true, 1000f))
        assertEquals(-1000f, ReaderCurlTouchPolicy.settledX(ReaderTurnDirection.PREVIOUS, false, 1000f))
        assertEquals(-1000f, ReaderCurlTouchPolicy.settledX(ReaderTurnDirection.NEXT, true, 1000f))
        assertEquals(1000f, ReaderCurlTouchPolicy.settledX(ReaderTurnDirection.NEXT, false, 1000f))
    }

    @Test fun curlGeometryFollowsTouchBeyondTheLeftEdgeUntilTheFoldLeavesThePage() {
        val corner = CurlPoint(1080f, 1920f)
        val near = PageCurlGeometry.calculate(1080f, 1920f, -270f, 1919f, corner)!!
        val beyond = PageCurlGeometry.calculate(1080f, 1920f, -540f, 1919f, corner)!!
        // 收尾动画把触点送出页外后，几何必须继续跟随原始触点滑动，
        // 折页边缘随之滑出左缘，而不是收敛在页内冻结到结束帧。
        assertEquals(-540f, beyond.touch.x, .001f)
        assertTrue(beyond.isValid)
        assertTrue(beyond.start1.x < near.start1.x)
        assertTrue(beyond.start1.x < 0f)
    }

    @Test fun curlGeometryKeepsTheInPageTouchGuardWhileReleasingOffPageTouches() {
        assertEquals(.1f, PageCurlGeometry.calculate(1080f, 1920f, 0f, 1919f, CurlPoint(1080f, 1920f))!!.touch.x, .001f)
        val topExit = PageCurlGeometry.calculate(1080f, 1920f, -540f, 1f, CurlPoint(1080f, 0f))!!
        assertTrue(topExit.isValid)
        assertTrue(topExit.start1.x < 0f)
    }

    @Test fun simulationSettleDurationUsesItsFullLegacyCurlTravel() {
        // 基准已统一为 360（= 适中挡）：整段折页走满 360，1.9 屏折页距离按比例放大。
        assertEquals(684, ReaderCurlTouchPolicy.settleDurationMillis(900f, -1000f, 1000f))
        assertEquals(360, ReaderCurlTouchPolicy.settleDurationMillis(0f, 1000f, 1000f))
        assertEquals(0, ReaderCurlTouchPolicy.settleDurationMillis(1000f, 1000f, 1000f))
    }

    @Test
    fun simulationCurlSnapsAwayFromTheDegenerateCornerAndKeepsAVisibleFinalFrame() {
        assertEquals(960f, ReaderCurlTouchPolicy.dragX(ReaderTurnDirection.NEXT, 999f, 1000f))
        assertEquals(40f, ReaderCurlTouchPolicy.dragX(ReaderTurnDirection.PREVIOUS, 1f, 1000f))
        assertEquals(90, ReaderCurlTouchPolicy.settleDurationMillis(999f, 1000f, 1000f))
    }

    @Test
    fun simulationSettleFloorScalesWithTheTierBase() {
        // 下限取基准的 25%：默认 360 → 90（与改造前一致），换挡后同步缩小/放大。
        // 写死 90ms 会让快速挡的短距离收尾慢得不成比例（90 / 240 = 37%）。
        assertEquals(90, ReaderCurlTouchPolicy.settleDurationMillis(999f, 1000f, 1000f))
        assertEquals(
            60,
            ReaderCurlTouchPolicy.settleDurationMillis(
                999f,
                1000f,
                1000f,
                baseDurationMillis = 240
            ),
        )
        assertEquals(
            135,
            ReaderCurlTouchPolicy.settleDurationMillis(
                999f,
                1000f,
                1000f,
                baseDurationMillis = 540
            ),
        )
    }

    @Test
    fun automaticBackTurnStartsWithTheIncomingFoldEntirelyOffscreen() {
        val direction = ReaderTurnDirection.PREVIOUS
        val corner = ReaderCurlTouchPolicy.corner(direction, 20f, 500f, 900f, automatic = true)
        val startX = ReaderCurlTouchPolicy.settledX(direction, false, 500f, corner.x)
        val frame = PageCurlGeometry.calculate(500f, 900f, startX, corner.y, corner)!!
        assertTrue(frame.vertex1.x < 0f)
        assertTrue(frame.start1.x < 0f)
    }

    @Test
    fun cancelledPreviousCurlReturnsPastTheLeftEdge() {
        assertEquals(
            -1000f, ReaderCurlTouchPolicy.settledX(
                ReaderTurnDirection.PREVIOUS,
                committed = false,
                pageWidth = 1000f,
            )
        )
    }

    @Test fun simulationCornerStaysLockedWhileTouchCrossesTheViewportMidpoint() {
        val corner = CurlPoint(1080f, 0f)
        val first = PageCurlGeometry.calculate(1080f, 1920f, 900f, 300f, corner)!!
        val crossed = PageCurlGeometry.calculate(1080f, 1920f, 300f, 100f, corner)!!
        assertEquals(corner, first.corner)
        assertEquals(corner, crossed.corner)
    }

    @Test fun curlSettleAnchorMatchesTheCapturedLegacyCorner() {
        assertEquals(CurlPoint(500f, 900f), ReaderCurlTouchPolicy.corner(
            ReaderTurnDirection.PREVIOUS, 200f, 500f, 900f, automatic = true))
        assertEquals(1f, ReaderCurlTouchPolicy.settledY(0f, 900f))
        assertEquals(900f, ReaderCurlTouchPolicy.settledY(900f, 900f))
    }
}
