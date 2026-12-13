package com.bekti.sift.source

import android.os.CancellationSignal
import android.os.OperationCanceledException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Runs the blocking [block] on the IO dispatcher. Cancelling the coroutine calls [onCancel] at once, while
 * [block] still runs, so it can make [block] return early.
 */
suspend fun <T> runCancellable(onCancel: () -> Unit, block: () -> T): T = withContext(Dispatchers.IO) {
    val call = coroutineContext.job
    val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            awaitCancellation()
        } finally {
            if (call.isCancelled) onCancel()
        }
    }
    try {
        block()
    } finally {
        watcher.cancel()
    }
}

/** Runs a content provider call with a [CancellationSignal] that cancelling the coroutine cancels. */
suspend fun <T> withCancellationSignal(block: (CancellationSignal) -> T): T {
    val signal = CancellationSignal()
    return runCancellable(signal::cancel) {
        try {
            block(signal)
        } catch (stopped: OperationCanceledException) {
            throw CancellationException("Cancelled", stopped)
        }
    }
}
