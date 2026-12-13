package com.bekti.sift.ui.viewer

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaDetailsTest {
    @Test
    fun writesShutterSpeedsAsPhotographersDo() {
        assertEquals("1/250 s", shutter(0.004))
        assertEquals("1/3 s", shutter(0.3333))
        assertEquals("2 s", shutter(2.0))
        assertEquals("1.5 s", shutter(1.5))
        assertEquals("0.8 s", shutter(0.8))
        assertEquals("0.3 s", shutter(0.3))
        assertEquals("1 s", shutter(1.0))
    }

    @Test
    fun writesTheDateTakenInTheDevicesFormat() {
        val default = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals("May 1, 2024, 12:34:56\u202fPM", taken("2024:05:01 12:34:56"))
            Locale.setDefault(Locale.GERMANY)
            assertEquals("01.05.2024, 12:34:56", taken("2024:05:01 12:34:56"))
            assertEquals("0.8 s".replace('.', ','), shutter(0.8))
        } finally {
            Locale.setDefault(default)
        }
    }

    @Test
    fun keepsAnOddDateAsWritten() {
        assertEquals("    :  :     :  :  ", taken("    :  :     :  :  "))
    }
}
