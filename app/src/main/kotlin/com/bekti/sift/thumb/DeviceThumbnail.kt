package com.bekti.sift.thumb

import android.content.ContentResolver
import android.os.CancellationSignal
import android.util.Size
import androidx.core.net.toUri
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import coil3.size.pxOrElse
import com.bekti.sift.source.Media
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job

/** A grid thumbnail of a photo or video on this device. */
data class DeviceThumbnail(val media: Media)

/**
 * Gets thumbnails from MediaStore, which keeps its own cache of them, so Sift keeps no disk cache
 * for this device's files.
 */
class DeviceThumbnailFetcher(
    private val resolver: ContentResolver,
    private val data: DeviceThumbnail,
    private val options: Options
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val width = options.size.width.pxOrElse { FALLBACK_PX }
        val height = options.size.height.pxOrElse { width }
        val signal = CancellationSignal()
        val cancel = currentCoroutineContext().job.invokeOnCompletion { signal.cancel() }
        val bitmap = try {
            resolver.loadThumbnail(data.media.uri.toUri(), Size(width, height), signal)
        } finally {
            cancel.dispose()
        }
        return ImageFetchResult(bitmap.asImage(), isSampled = true, dataSource = DataSource.DISK)
    }

    class Factory(private val resolver: ContentResolver) : Fetcher.Factory<DeviceThumbnail> {
        override fun create(data: DeviceThumbnail, options: Options, imageLoader: ImageLoader) =
            DeviceThumbnailFetcher(resolver, data, options)
    }

    private companion object {
        const val FALLBACK_PX = 256
    }
}

/** A changed file gets a new key, so an old thumbnail never shows for it. */
class DeviceThumbnailKeyer : Keyer<DeviceThumbnail> {
    override fun key(data: DeviceThumbnail, options: Options) =
        "${data.media.uri}@${data.media.modified}:${data.media.size}"
}
