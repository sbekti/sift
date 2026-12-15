package com.bekti.sift.thumb

import org.junit.Assert.assertEquals
import org.junit.Test

class NearestFirstTest {
    @Test
    fun goesAheadAndBehindInTurnLeavingOutTheVisibleItems() {
        assertEquals(listOf(6, 2, 7, 1, 8, 0, 9), nearestFirst(count = 10, first = 3, last = 5))
    }

    @Test
    fun atTheTopItOnlyGoesAhead() {
        assertEquals(listOf(3, 4), nearestFirst(count = 5, first = 0, last = 2))
    }

    @Test
    fun withOnlyFoldersVisibleItStartsAtTheFirstItem() {
        assertEquals(listOf(0, 1), nearestFirst(count = 2, first = -20, last = -2))
    }

    @Test
    fun everythingVisibleLeavesNothing() {
        assertEquals(emptyList<Int>(), nearestFirst(count = 3, first = 0, last = 2))
    }
}
