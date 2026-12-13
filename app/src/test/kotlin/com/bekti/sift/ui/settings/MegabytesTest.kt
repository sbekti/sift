package com.bekti.sift.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class MegabytesTest {
    private val mb = 1024L * 1024

    @Test
    fun labelsSizesInTheUnitsOfTheChoices() {
        assertEquals("512 MB", megabytes(512 * mb))
        assertEquals("4 GB", megabytes(4096 * mb))
        assertEquals("1.5 GB", megabytes(1536 * mb))
        assertEquals("5 MB", megabytes(4_800_000))
        assertEquals("0 MB", megabytes(0))
    }
}
