package com.bekti.sift.source

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * [root]'s subfolders, and the photos and videos of [root] and every folder under it, listing up to [parallel] folders at a
 * time with [list]. Subfolders are read ahead in parallel but added in name order, depth first, so each
 * listing only adds to the end of the one before. A partial listing goes out at most every [emitEveryMs].
 *
 * A subfolder that can't be listed is left out and counted in [Listing.unreadable]. If [root] can't be listed,
 * the flow fails.
 */
fun walkFolders(
    root: Location,
    parallel: Int = 4,
    emitEveryMs: Long = 250,
    now: () -> Long = System::currentTimeMillis,
    list: suspend (Location) -> Listing
): Flow<Listing> = channelFlow {
    val found = mutableListOf<Media>()
    var folders = emptyList<Folder>()
    val reads = Semaphore(parallel)
    var sent: Long? = null
    val unreadable = AtomicInteger()

    fun read(folder: Location): Deferred<Listing?> = async {
        reads.withPermit {
            if (folder == root) {
                list(folder)
            } else {
                try {
                    list(folder)
                } catch (stopped: CancellationException) {
                    throw stopped
                } catch (_: Exception) {
                    unreadable.incrementAndGet()
                    null
                }
            }
        }
    }

    suspend fun visit(folder: Deferred<Listing?>) {
        val listing = folder.await() ?: return
        val subfolders = listing.folders.map { read(it.location) }
        found += listing.media
        if (sent.let { it == null || now() - it >= emitEveryMs }) {
            send(Listing(folders, found.toList(), complete = false, unreadable = unreadable.get()))
            sent = now()
        }
        subfolders.forEach { visit(it) }
    }

    val top = read(root)
    folders = top.await()?.folders.orEmpty()
    visit(top)
    send(Listing(folders, found.toList(), unreadable = unreadable.get()))
}
