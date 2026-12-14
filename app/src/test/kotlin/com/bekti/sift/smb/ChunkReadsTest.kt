package com.bekti.sift.smb

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ChunkReadsTest {
    private val twentyChunks = 20L shl 20

    @Test(timeout = 10_000)
    fun readsEveryChunk() = runBlocking {
        val read = AtomicInteger()
        inChunks(twentyChunks) { read.incrementAndGet() }
        assertEquals(20, read.get())
        assertEquals(8, chunkReads.availablePermits)
    }

    @Test(timeout = 10_000)
    fun aCancelledDownloadGivesBackItsChunkReads() = runBlocking {
        launch {
            coroutineContext.job.cancel()
            inChunks(twentyChunks) {}
        }.join()
        assertEquals(8, chunkReads.availablePermits)
    }

    @Test(timeout = 10_000)
    fun aFailedChunkGivesBackItsChunkReads() {
        assertThrows(IllegalStateException::class.java) {
            runBlocking { inChunks(twentyChunks) { offset -> check(offset != 0L) } }
        }
        assertEquals(8, chunkReads.availablePermits)
    }
}
