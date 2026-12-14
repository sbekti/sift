package com.bekti.sift.thumb

import coil3.fetch.SourceFetchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ThumbnailCacheTest {
    @get:Rule val folder = TemporaryFolder()

    private fun ThumbnailCache.bytes(key: String) =
        (read(key) as SourceFetchResult?)?.source?.use { it.source().readByteArray() }?.toList()

    @Test
    fun aResizeKeepsTheThumbnails() {
        val disk = ResizableDiskCache(folder.root, 8L shl 20)
        val cache = ThumbnailCache(disk)
        cache.write("a", byteArrayOf(1, 2, 3)).let { (it as SourceFetchResult).source.close() }
        disk.resize(16L shl 20)
        assertEquals(listOf<Byte>(1, 2, 3), cache.bytes("a"))
        cache.write("b", byteArrayOf(4)).let { (it as SourceFetchResult).source.close() }
        assertEquals(listOf<Byte>(4), cache.bytes("b"))
    }

    @Test
    fun aRemovedThumbnailIsGone() {
        val cache = ThumbnailCache(ResizableDiskCache(folder.root, 8L shl 20))
        cache.write("a", byteArrayOf(1)).let { (it as SourceFetchResult).source.close() }
        cache.remove("a")
        assertNull(cache.read("a"))
    }
}
