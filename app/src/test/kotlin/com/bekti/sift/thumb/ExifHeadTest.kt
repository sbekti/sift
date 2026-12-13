package com.bekti.sift.thumb

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExifHeadTest {
    private fun segment(marker: Int, body: ByteArray): ByteArray {
        val length = body.size + 2
        return byteArrayOf(0xFF.toByte(), marker.toByte(), (length shr 8).toByte(), length.toByte()) + body
    }

    private fun exif(size: Int) = "Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1) + ByteArray(size)

    private val soi = byteArrayOf(0xFF.toByte(), 0xD8.toByte())
    private val app0 = segment(0xE0, "JFIF\u0000".toByteArray(Charsets.ISO_8859_1) + ByteArray(9))
    private val imageData = segment(0xDA, ByteArray(10)) + ByteArray(200_000)

    /** Reads from [file], recording each read's length. */
    private class Reader(private val file: ByteArray) {
        val reads = mutableListOf<Int>()
        fun read(offset: Long, length: Int): ByteArray {
            val end = minOf(file.size.toLong(), offset + length).toInt()
            return file.copyOfRange(offset.toInt(), end).also { reads += it.size }
        }
    }

    @Test
    fun aShortExifSegmentTakesOneRead() {
        val head = soi + app0 + segment(0xE1, exif(10_000))
        val reader = Reader(head + imageData)
        assertArrayEquals(head, readExifHead(32 * 1024, reader::read))
        assertEquals(1, reader.reads.size)
    }

    @Test
    fun aLongExifSegmentTakesOneMoreReadOfJustTheRest() {
        val head = soi + app0 + segment(0xE1, exif(60_000))
        val reader = Reader(head + imageData)
        assertArrayEquals(head, readExifHead(32 * 1024, reader::read))
        assertEquals(listOf(32 * 1024, head.size - 32 * 1024), reader.reads)
    }

    @Test
    fun skipsAnXmpSegmentBeforeTheExifOne() {
        val xmp = segment(0xE1, "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.ISO_8859_1) + ByteArray(500))
        val head = soi + xmp + segment(0xE1, exif(1_000))
        assertArrayEquals(head, readExifHead(32 * 1024, Reader(head + imageData)::read))
    }

    @Test
    fun noExifBeforeTheImageDataMeansNoPreview() {
        val reader = Reader(soi + app0 + imageData)
        assertNull(readExifHead(32 * 1024, reader::read))
        assertEquals(1, reader.reads.size)
    }

    @Test
    fun otherFilesAndCutOffSegmentsHaveNoPreview() {
        assertNull(readExifHead(32 * 1024, Reader(ByteArray(1_000) { 1 })::read))
        val cutOff = (soi + segment(0xE1, exif(60_000))).copyOf(40_000)
        assertNull(readExifHead(32 * 1024, Reader(cutOff)::read))
    }
}
