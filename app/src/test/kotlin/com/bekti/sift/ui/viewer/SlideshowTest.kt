package com.bekti.sift.ui.viewer

import com.bekti.sift.source.Media
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SlideshowTest {
    private fun item(video: Boolean) = Media("x", uri = "u", video = video, size = 1, modified = 1)

    // Photos at 0, 2, and 3; a video at 1.
    private val media = listOf(item(false), item(true), item(false), item(false))

    @Test
    fun goesInOrderSkippingVideosAndStartsOver() {
        assertEquals(2, nextSlide(media, 0, shuffle = false))
        assertEquals(3, nextSlide(media, 2, shuffle = false))
        assertEquals(0, nextSlide(media, 3, shuffle = false))
        assertEquals(2, nextSlide(media, 1, shuffle = false))
    }

    @Test
    fun shufflesToAnotherPhoto() {
        val random = Random(1)
        repeat(20) {
            val next = nextSlide(media, 2, shuffle = true, random = random)
            assertNotEquals(2, next)
            assertNotEquals(1, next)
        }
    }

    @Test
    fun stopsWithoutAnotherPhoto() {
        assertNull(nextSlide(listOf(item(false), item(true)), 0, shuffle = false))
    }
}
