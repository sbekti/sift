package com.bekti.sift.thumb

import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeifThumbnailTest {
    private fun box(type: String, body: ByteArray, size: Int = 8 + body.size): ByteArray =
        ByteBuffer.allocate(8).putInt(size).put(type.toByteArray(Charsets.ISO_8859_1)).array() + body

    private val ftyp = box("ftyp", "heic".toByteArray() + ByteArray(4) + "mif1heic".toByteArray())

    private fun extract(file: ByteArray, reads: MutableList<Int> = mutableListOf()) =
        HeifThumbnail.extract(file.size.toLong()) { offset, length ->
            val end = minOf(file.size.toLong(), offset + length).toInt()
            file.copyOfRange(offset.toInt(), end).also { reads += it.size }
        }

    @Test
    fun otherFilesHaveNoThumbnail() {
        assertNull(extract(ByteArray(5_000) { (it * 7).toByte() }))
    }

    @Test
    fun boxesClaimingMoreThanTheFileHoldsMeanNoThumbnail() {
        // A meta box whose handler box claims to run far past the meta box and the file.
        val meta = box("meta", ByteArray(4) + box("hdlr", ByteArray(20), size = 50_000) + box("pitm", ByteArray(6)))
        assertNull(extract(ftyp + meta + ByteArray(1_000)))
    }

    @Test
    fun oversizedMetadataIsNotRead() {
        val meta = box("meta", ByteArray(4) + ByteArray(100), size = 4_000_000)
        val reads = mutableListOf<Int>()
        assertNull(extract(ftyp + meta + ByteArray(5_000_000), reads))
        assertEquals(1, reads.size)
    }

    @Test
    fun fieldSizesOutsideTheFormatMeanNoExif() {
        val exif = byteArrayOf(2, 0, 0, 0, 0, 1, 0, 0) + "Exif".toByteArray()
        val items = box("iinf", byteArrayOf(0, 0, 0, 0, 0, 1) + box("infe", exif))
        // One item whose offset and length take three bytes each, where the format has none, four, or eight.
        val places = box("iloc", byteArrayOf(0, 0, 0, 0, 0x33, 0, 0, 1, 0, 1, 0, 0, 0, 1) + ByteArray(6))
        val file = ftyp + box("meta", ByteArray(4) + items + places) + ByteArray(1_000)
        assertNull(
            HeifThumbnail.exif(file.size.toLong()) { offset, length ->
                file.copyOfRange(offset.toInt(), minOf(file.size, offset.toInt() + length))
            }
        )
    }
}
