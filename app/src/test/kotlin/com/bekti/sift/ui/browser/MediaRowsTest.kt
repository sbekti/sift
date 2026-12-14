package com.bekti.sift.ui.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaRowsTest {
    // 100 photos in 4 columns: 25 rows 102 px apart (100 px tiles, 2 px gaps), 2,548 px in all, 1,000 px on screen.
    private val rows = MediaRows(count = 100, columns = 4, rowPx = 102f, spacingPx = 2f, viewportPx = 1000f)

    @Test
    fun scrollsThroughAllRowsButTheLastScreen() {
        assertEquals(1548f, rows.scrollPx)
    }

    @Test
    fun theTrackFollowsTheScrollInPixels() {
        assertEquals(0f, rows.fraction(item = 0, offsetPx = 0))
        assertEquals((5 * 102f + 51) / 1548f, rows.fraction(item = 21, offsetPx = 51), 1e-6f)
        assertEquals(1f, rows.fraction(item = 96, offsetPx = 0))
    }

    @Test
    fun aPlaceOnTheTrackComesBackAsTheSameScroll() {
        val (row, offset) = rows.target(0.5f)
        assertEquals(7, row)
        assertEquals(60, offset)
        assertEquals(0.5f, rows.fraction(row * 4, offset), 1e-3f)
    }

    @Test
    fun foldersAboveThePhotosKeepTheHandleAtTheTop() {
        assertEquals(0f, rows.fraction(item = -3, offsetPx = 40))
    }

    @Test
    fun photosSitOnTheTrackByTheirRow() {
        assertEquals(0f, rows.position(3))
        assertEquals(0.4f, rows.position(40))
    }
}
