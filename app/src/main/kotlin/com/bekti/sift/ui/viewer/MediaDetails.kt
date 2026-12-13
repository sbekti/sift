package com.bekti.sift.ui.viewer

import android.content.Context
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import coil3.SingletonImageLoader
import com.bekti.sift.source.Media
import com.bekti.sift.thumb.withDownloadedPhoto

/** What the info sheet shows beyond the file itself. Fields the photo doesn't record are null. */
data class MediaDetails(
    val width: Int? = null,
    val height: Int? = null,
    val taken: String? = null,
    val camera: String? = null,
    val exposure: String? = null
)

/**
 * Reads [media]'s EXIF data, for a network photo from the copy the viewer downloaded. Returns empty details for
 * videos, for photos without EXIF, and for a network photo not downloaded yet.
 */
fun readDetails(context: Context, media: Media): MediaDetails {
    if (media.video) return MediaDetails()
    val exif = runCatching {
        if (media.uri.startsWith("smb://")) {
            SingletonImageLoader.get(context).diskCache?.withDownloadedPhoto(media) { ExifInterface(it) }
        } else {
            context.contentResolver.openInputStream(media.uri.toUri())?.use { ExifInterface(it) }
        }
    }.getOrNull() ?: return MediaDetails()
    val camera = listOfNotNull(exif.getAttribute(ExifInterface.TAG_MAKE), exif.getAttribute(ExifInterface.TAG_MODEL))
        .map { it.trim() }
        .distinct()
        .joinToString(" ")
        .ifEmpty { null }
    val exposure = listOfNotNull(
        exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0).takeIf { it > 0 }?.let { "f/%.1f".format(it) },
        exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0).takeIf { it > 0 }?.let(::shutter),
        exif.getAttributeInt(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, 0).takeIf { it > 0 }?.let { "ISO $it" },
        exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0).takeIf { it > 0 }?.let { "%.0f mm".format(it) }
    ).joinToString("  ").ifEmpty { null }
    return MediaDetails(
        width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0).takeIf { it > 0 },
        height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0).takeIf { it > 0 },
        taken = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL),
        camera = camera,
        exposure = exposure
    )
}

/** An exposure time as photographers write it: "1/250 s" below a second, "2 s" above. */
internal fun shutter(seconds: Double): String =
    if (seconds < 1) "1/${Math.round(1 / seconds)} s" else "${"%.1f".format(seconds).removeSuffix(".0")} s"
