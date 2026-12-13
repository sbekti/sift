package com.bekti.sift.ui.viewer

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaDetailsTest {
    @Test
    fun writesShutterSpeedsAsPhotographersDo() {
        assertEquals("1/250 s", shutter(0.004))
        assertEquals("1/3 s", shutter(0.3333))
        assertEquals("2 s", shutter(2.0))
        assertEquals("1.5 s", shutter(1.5))
    }
}
