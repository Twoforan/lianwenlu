package io.legado.app.feature.reader.core.transition.googlecurl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleCurlGeometryTest {
    @Test fun flatStartAndOffscreenFinishAcrossTheSupportedRadiusRange() {
        val point = FloatArray(2)
        for (radius in listOf(.005f, .08f, .3f)) {
            val geometry = GoogleCurlGeometry(radius)
            geometry.update(0f)
            for (u in listOf(0f, .25f, .5f, .75f, 1f)) {
                assertEquals(255, geometry.project(u, .25f, 400f, 800f, point, 0))
                assertEquals(400 * u, point[0], .001f)
                assertEquals(200f, point[1], .001f)
            }
            geometry.update(1f)
            geometry.project(1f, .5f, 400f, 800f, point, 0)
            assertTrue("last edge must leave the viewport", point[0] <= .001f)
        }
    }

    @Test fun edgeTravelsContinuouslyLeftAndAllVerticesRemainFinite() {
        val point = FloatArray(2)
        for (radius in listOf(.005f, .08f, .3f)) {
            val geometry = GoogleCurlGeometry(radius)
            var previous = 401f
            for (step in 0..100) {
                geometry.update(step / 100f)
                geometry.project(1f, .5f, 400f, 800f, point, 0)
                assertTrue(point[0] < previous)
                previous = point[0]
                for (column in 0..64) {
                    val brightness = geometry.project(column / 64f, .75f, 400f, 800f, point, 0)
                    assertTrue(point.all { it.isFinite() })
                    assertTrue(brightness in 0..255)
                }
            }
        }
    }

    @Test fun waveHasPerspectiveAndLightingWithTheSameProjectionForEveryRow() {
        val geometry = GoogleCurlGeometry(.08f)
        val point = FloatArray(4)
        geometry.update(.5f)
        val topBrightness = geometry.project(.5f, .25f, 400f, 800f, point, 0)
        val bottomBrightness = geometry.project(.5f, .75f, 400f, 800f, point, 2)
        assertEquals(point[0], point[2], 0f)
        assertEquals(topBrightness, bottomBrightness)
        assertTrue(topBrightness < 255)
        assertTrue(point[1] < 200f)
        assertEquals(800f, point[1] + point[3], .001f)
        geometry.update(0f)
        assertEquals(255, geometry.project(.5f, .25f, 400f, 800f, point, 0))
        assertEquals(200f, point[0], .001f)
        assertEquals(200f, point[1], .001f)
    }

    @Test fun diagonalDragRevealsTheTouchedCornerAndKeepsShadowOnTheEdge() {
        val geometry = GoogleCurlGeometry(.08f)
        val point = FloatArray(2)
        for (forward in listOf(true, false)) for (tilt in listOf(-.7f, .7f)) {
            geometry.update(.54f, tilt, forward)
            fun revealedWidth(v: Float): Float {
                geometry.project(1f, v, 400f, 800f, point, 0)
                val shadowX = geometry.edgeX + geometry.edgeTilt * (point[1] / 800.0 - .5)
                assertEquals((shadowX * 400).toFloat(), point[0], .001f)
                return if (forward) 400f - point[0] else point[0]
            }
            val top = revealedWidth(.25f)
            val bottom = revealedWidth(.75f)
            if (tilt > 0f) assertTrue(top > bottom) else assertTrue(bottom > top)
        }
    }

    @Test fun diagonalDragPreservesTheBindingAndFlattensAtBothEndpoints() {
        val geometry = GoogleCurlGeometry(.08f)
        val point = FloatArray(4)
        for (step in 0..100) {
            geometry.update(step / 100f, tilt = 2f)
            assertTrue(geometry.edgeX - geometry.edgeTilt * .5 >= 0.0)
            assertTrue(geometry.edgeX + geometry.edgeTilt * .5 <= 1.0)
            if (step == 0 || step == 100) assertEquals(0.0, geometry.edgeTilt, .00001)
            geometry.project(0f, 0f, 400f, 800f, point, 0)
            geometry.project(0f, 1f, 400f, 800f, point, 2)
            assertEquals(point[0], point[2], 0f)
        }
    }

    @Test fun progressClampsToTheEndpoints() {
        val geometry = GoogleCurlGeometry(.08f)
        val point = FloatArray(2)
        geometry.update(-2f)
        geometry.project(1f, .5f, 400f, 800f, point, 0)
        assertEquals(400f, point[0], .001f)
        geometry.update(2f)
        geometry.project(1f, .5f, 400f, 800f, point, 0)
        assertTrue(point[0] <= .001f)
    }
}
