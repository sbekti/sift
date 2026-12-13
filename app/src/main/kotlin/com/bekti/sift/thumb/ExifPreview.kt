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
    if (exif.rotationDegrees == 0 && !exif.isFlipped) return preview
    val bitmap = BitmapFactory.decodeByteArray(preview, 0, preview.size) ?: return null
    val matrix = Matrix().apply {
        if (exif.isFlipped) postScale(-1f, 1f)
        postRotate(exif.rotationDegrees.toFloat())
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).toJpeg()
}

/** Encodes as JPEG at a quality that looks clean at thumbnail sizes. */
fun Bitmap.toJpeg(): ByteArray = ByteArrayOutputStream().also {
    compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it)
}.toByteArray()

private const val JPEG_QUALITY = 85
