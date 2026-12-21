package ptq.mpga.ptqbookpageview.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PaperReflectionTest {
    @Test
    fun horizontalAndDiagonalTurnsReflectAboutFold() {
        for (y in listOf(0f, 200f)) {
            for (hy in listOf(y, 100f)) {
                val m = requireNotNull(paperReflection(100f, y, 20f, hy))
                fun checkPoint(x: Float, v: Float, expectedX: Float, expectedY: Float) {
                    assertEquals(expectedX, m[0] * x + m[1] * v + m[2], 0.001f)
                    assertEquals(expectedY, m[3] * x + m[4] * v + m[5], 0.001f)
                }
                checkPoint(100f, y, 20f, hy)
                checkPoint(20f, hy, 100f, y)
                val mid = (y + hy) / 2
                checkPoint(60f, mid, 60f, mid)
                assertEquals(-1f, m[0] * m[4] - m[1] * m[3], 0.001f)
            }
        }
        assertNull(paperReflection(1f, 1f, 1f, 1f))
    }
}
