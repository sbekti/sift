package com.bekti.sift.thumb

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * The small JPEG preview that cameras and phones store in a photo's EXIF data, read from the start of
 * the file in [head]. The preview carries no orientation of its own, so it is turned upright here as
 * the photo says. Null when the photo has no preview.
 */
fun exifPreview(head: ByteArray): ByteArray? {
    val exif = try {
        ExifInterface(ByteArrayInputStream(head), ExifInterface.STREAM_TYPE_FULL_IMAGE_DATA)
    } catch (_: IOException) {
        return null
    }
    val preview = exif.thumbnailBytes?.takeIf { exif.isThumbnailCompressed } ?: return null
    // A preview that doesn't decode counts as none, so the photo gets a sharp thumbnail instead of a blank tile.
    val bitmap = BitmapFactory.decodeByteArray(preview, 0, preview.size) ?: return null
    if (exif.rotationDegrees == 0 && !exif.isFlipped) return preview
    val matrix = Matrix().apply {
        if (exif.isFlipped) postScale(-1f, 1f)
        postRotate(exif.rotationDegrees.toFloat())
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).toJpeg()
}

/**
 * The start of a JPEG up to the end of its EXIF segment, which holds the stored preview, read with [read]
 * (offset, length; fewer bytes at the end of the file). One [firstRead] usually covers it; a segment running past
 * it takes one more read of just the rest. Null when there is no EXIF segment before the image data.
 */
fun readExifHead(firstRead: Int = EXIF_FIRST_READ, read: (offset: Long, length: Int) -> ByteArray): ByteArray? {
    var head = read(0, firstRead)
    var ended = head.size < firstRead

    // Whether the first [count] bytes are at hand, reading more when needed.
    fun has(count: Int): Boolean {
        if (count > head.size && !ended && count <= MAX_EXIF_HEAD) {
            val want = maxOf(count - head.size, MIN_MORE)
            val more = read(head.size.toLong(), want)
            ended = more.size < want
            head += more
        }
        return count <= head.size
    }

    fun u8(at: Int) = head[at].toInt() and 0xFF
    if (!has(2) || u8(0) != 0xFF || u8(1) != SOI) return null
    var at = 2
    while (has(at + 4)) {
        if (u8(at) != 0xFF) return null
        val marker = u8(at + 1)
        if (marker == 0xFF) {
            at++ // A fill byte before the marker.
            continue
        }
        if (marker == SOS || marker == EOI) return null
        val end = at + 2 + (u8(at + 2) shl 8 or u8(at + 3))
        if (marker == APP1 && has(at + 4 + EXIF_ID.size) && EXIF_ID.indices.all { head[at + 4 + it] == EXIF_ID[it] }) {
            return if (has(end)) head.copyOf(end) else null
        }
        at = end
    }
    return null
}

// Phone and camera JPEGs measured end their EXIF segment within 20 KB.
private const val EXIF_FIRST_READ = 24 * 1024
private const val MIN_MORE = 4 * 1024

// EXIF fits one segment of at most 64 KB; this leaves room for the few segments that may come before it.
private const val MAX_EXIF_HEAD = 256 * 1024
private const val SOI = 0xD8
private const val SOS = 0xDA
private const val EOI = 0xD9
private const val APP1 = 0xE1
private val EXIF_ID = "Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1)

/** Encodes as JPEG at a quality that looks clean at thumbnail sizes. */
fun Bitmap.toJpeg(): ByteArray = ByteArrayOutputStream().also {
    compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it)
}.toByteArray()

private const val JPEG_QUALITY = 85
