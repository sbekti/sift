package com.bekti.sift.thumb

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExifDateTest {
    @Test
    fun readsExifDates() {
        assertEquals(LocalDateTime.of(2024, 5, 1, 12, 34, 56), exifDateTime("2024:05:01 12:34:56"))
        assertEquals(
            LocalDateTime.of(2024, 5, 1, 12, 34, 56),
            exifDateTime(" 2024:05:01 12:34:56\u0000".trimEnd('\u0000'))
        )
    }

    @Test
    fun oddDatesAreNone() {
        assertNull(exifDateTime("    :  :     :  :  "))
        assertNull(exifDateTime("0000:00:00 00:00:00"))
        assertNull(exifDateTime(""))
    }
}
