package com.bekti.sift.smb

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class BlockReaderTest {
    private val file = ByteArray(10) { it.toByte() }
    private val requests = mutableListOf<Long>()
    private val reader = BlockReader(file.size.toLong(), blockSize = 4, blocks = 2) { offset, length ->
        requests += offset
        file.copyOfRange(offset.toInt(), minOf(file.size, offset.toInt() + length))
    }

    @Test
    fun readsWithinOneBlockAtATime() {
        val buffer = ByteArray(6)
        assertEquals(2, reader.read(2, buffer, 0, 6))
        assertEquals(4, reader.read(4, buffer, 2, 4))
        assertArrayEquals(byteArrayOf(2, 3, 4, 5, 6, 7), buffer)
    }

    @Test
    fun keepsRecentBlocksAndStopsAtTheEnd() {
        val buffer = ByteArray(4)
        reader.read(0, buffer, 0, 1)
        reader.read(1, buffer, 0, 1)
        assertEquals(2, reader.read(8, buffer, 0, 4))
        assertEquals(-1, reader.read(10, buffer, 0, 4))
        assertEquals(listOf(0L, 8L), requests)
    }
}
