package com.bekti.sift.thumb

import coil3.disk.DiskCache
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * A disk cache, least recently used first out, whose size limit can change while it is in use. A request that
 * meets it during a [resize] finds nothing cached and saves nothing.
 */
class ResizableDiskCache(private val folder: File, maxBytes: Long) : DiskCache {
    @Volatile
    private var cache = build(maxBytes)

    override val size get() = cache.size
    override val maxSize get() = cache.maxSize
    override val directory get() = cache.directory
    override val fileSystem get() = cache.fileSystem

    override fun openSnapshot(key: String) = open { it.openSnapshot(key) }

    override fun openEditor(key: String) = open { it.openEditor(key) }

    override fun remove(key: String) = open { it.remove(key) } ?: false

    override fun clear() {
        open { it.clear() }
    }

    override fun shutdown() = cache.shutdown()

    /**
     * Applies a new size limit, dropping the least recently used entries over it. The old cache closes before
     * the new one opens, as two must never share the directory.
     */
    @Synchronized
    fun resize(maxBytes: Long) {
        if (maxBytes == cache.maxSize) return
        cache.shutdown()
        cache = build(maxBytes)
    }

    // Null when the cache closed for a resize at that moment.
    private fun <T> open(action: (DiskCache) -> T): T? = try {
        action(cache)
    } catch (_: IllegalStateException) {
        null
    }

    private fun build(maxBytes: Long) =
        DiskCache.Builder().directory(folder.toOkioPath()).maxSizeBytes(maxBytes).build()
}
