package com.bekti.sift.smb

/**
 * Random reads of a file of [length] bytes in blocks of [blockSize], keeping the last [blocks] blocks.
 * Video readers ask for many small, scattered pieces, and over the network each request costs a round
 * trip, so they are served from whole blocks. [read] returns up to the asked number of bytes from an offset.
 */
class BlockReader(
    private val length: Long,
    private val blockSize: Int,
    private val blocks: Int,
    private val read: (offset: Long, length: Int) -> ByteArray
) {
    private val recent = object : LinkedHashMap<Long, ByteArray>(blocks, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ByteArray>) = size > blocks
    }

    /** Copies up to [count] bytes from [position] into [buffer]. Returns how many, or -1 at the end of the file. */
    @Synchronized
    fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int {
        if (position >= length) return -1
        val index = position / blockSize
        val block = recent.getOrPut(index) { read(index * blockSize, blockSize) }
        val start = (position - index * blockSize).toInt()
        val copied = minOf(count, block.size - start)
        if (copied <= 0) return -1
        System.arraycopy(block, start, buffer, offset, copied)
        return copied
    }
}
