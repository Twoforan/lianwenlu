package ptq.mpga.ptqbookpageview.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageCurlMeshTest {
    @Test fun referenceScreenKeepsExistingDetail() {
        assertEquals(28 to 64, pageCurlMeshCount(720f, 1600f, 25))
    }

    @Test fun doublingResolutionOnlyQuadruplesMeshWork() {
        val small = pageCurlMeshCount(720f, 1600f, 25)
        val large = pageCurlMeshCount(1440f, 3200f, 25)
        val smallVertices = (small.first + 1) * (small.second + 1)
        val largeVertices = (large.first + 1) * (large.second + 1)
        assertTrue("A 2x screen must not create 16x as many vertices", largeVertices <= smallVertices * 4)
        assertTrue("Keep cells at least 25 pixels wide", large.first <= 1440 / 25)
        assertTrue("Keep cells at least 25 pixels high", large.second <= 3200 / 25)
    }

    @Test fun smallOrUnmeasuredBoundsNeverCreateZeroCellMeshes() {
        assertEquals(1 to 1, pageCurlMeshCount(0f, 0f, 25))
        assertEquals(1 to 1, pageCurlMeshCount(10f, 12f, 25))
        val invalidInterval = pageCurlMeshCount(10f, 12f, 0)
        assertTrue(invalidInterval.first > 0 && invalidInterval.second > 0)
    }
}
