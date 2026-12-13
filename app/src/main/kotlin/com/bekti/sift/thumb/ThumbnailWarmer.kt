package com.bekti.sift.thumb

import android.net.ConnectivityManager
import com.bekti.sift.diag.Logger
import com.bekti.sift.smb.SmbConnections
import com.bekti.sift.source.Media
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Saves the stored previews of a folder's network photos before they scroll into view, so the grid rarely waits.
 * Runs only on unmetered networks, uses at most [IN_FLIGHT] of the preview reads so tiles on screen get the rest,
 * and fills at most a quarter of the cache. Photos without a stored preview and videos load once on screen.
 */
class ThumbnailWarmer(
    private val cache: ThumbnailCache,
    private val connections: SmbConnections,
    private val network: ConnectivityManager
) {
    private val log = Logger("warm")

    /** Saves the previews of [media] in its order. Stops at the first failure; the next call starts over. */
    suspend fun warm(media: List<Media>) {
        if (network.isActiveNetworkMetered) return
        val budget = AtomicLong(cache.maxSize / 4)
        try {
            withContext(Dispatchers.IO) {
                val slots = Semaphore(IN_FLIGHT)
                for (item in media) {
                    if (budget.get() <= 0) break
                    if (item.video || item.name.substringAfterLast('.').lowercase() !in PREVIEW_TYPES) continue
                    val key = thumbnailKey(item, sharp = false)
                    if (cache.contains(key) || cache.contains(thumbnailKey(item, sharp = true))) continue
                    slots.acquire()
                    launch {
                        try {
                            val preview = previewReads.withPermit { storedPreview(item, connections) } ?: return@launch
                            budget.addAndGet(-preview.size.toLong())
                            cache.save(key, preview)
                        } finally {
                            slots.release()
                        }
                    }
                }
            }
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            log.info("warm-up stopped: ${failure.javaClass.simpleName}")
        }
    }

    private companion object {
        const val IN_FLIGHT = 4
        val PREVIEW_TYPES = setOf("jpg", "jpeg", "heic", "heif")
    }
}

/**
 * The positions of [count] items, nearest to the visible [first]..[last] first, ahead and behind in turn,
 * leaving out the visible ones, which load anyway.
 */
fun nearestFirst(count: Int, first: Int, last: Int): List<Int> {
    val ahead = (last + 1 until count).iterator()
    val behind = (first - 1 downTo 0).iterator()
    return buildList {
        while (ahead.hasNext() || behind.hasNext()) {
            if (ahead.hasNext()) add(ahead.next())
            if (behind.hasNext()) add(behind.next())
        }
    }
}
