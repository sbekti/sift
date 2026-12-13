package com.bekti.sift.source

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class QuietFlowTest {
    @Test
    fun theFirstValuePassesAtOnceAndABurstOnceItIsQuiet() = runTest {
        val changes = flow {
            emit("first")
            delay(10)
            emit("a")
            delay(100)
            emit("b")
            delay(1_000)
        }
        val seen = changes.firstAtOnceThenQuiet(300).map { it to currentTime }.toList()
        assertEquals(listOf("first" to 0L, "b" to 410L), seen)
    }
}
