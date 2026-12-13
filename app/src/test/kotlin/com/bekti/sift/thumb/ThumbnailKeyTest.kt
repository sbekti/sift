package com.bekti.sift.thumb

import com.bekti.sift.source.Media
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ThumbnailKeyTest {
    private val photo =
        Media("IMG_1.HEIC", "smb://nas/Photos/IMG_1.HEIC", video = false, size = 2_000_000, modified = 100)

    @Test
    fun changesWhenTheFileChanges() {
        val key = thumbnailKey(photo, sharp = false)
        assertEquals(key, thumbnailKey(photo.copy(), sharp = false))
        assertNotEquals(key, thumbnailKey(photo.copy(size = 2_000_001), sharp = false))
        assertNotEquals(key, thumbnailKey(photo.copy(modified = 101), sharp = false))
    }

    @Test
    fun keepsQuickAndSharpApart() {
        assertNotEquals(thumbnailKey(photo, sharp = false), thumbnailKey(photo, sharp = true))
    }
}
