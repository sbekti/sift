package com.bekti.sift.source

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CancellableTest {
    @Test
    fun cancellingStopsABlockingCallThatListens() = runBlocking {
        val stop = CountDownLatch(1)
        var cancelled = false
        val call = async(start = CoroutineStart.UNDISPATCHED) {
            runCancellable(onCancel = {
                cancelled = true
                stop.countDown()
            }) {
                // A blocking call that only returns early when told to.
                stop.await(30, TimeUnit.SECONDS)
            }
        }
        delay(100)
        withTimeout(5_000) {
            call.cancel()
            call.join()
        }
        assertTrue(cancelled)
    }

    @Test
    fun aCallThatFinishesIsNotCancelled() = runBlocking {
        var cancelled = false
        assertEquals(42, runCancellable(onCancel = { cancelled = true }) { 42 })
        assertFalse(cancelled)
    }
}
