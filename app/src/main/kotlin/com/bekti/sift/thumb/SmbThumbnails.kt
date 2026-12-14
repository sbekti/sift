package com.bekti.sift.thumb

import android.graphics.ImageDecoder
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import com.bekti.sift.smb.BlockReader
import com.bekti.sift.smb.SmbConnections
import com.bekti.sift.smb.SmbFile
import com.bekti.sift.smb.downloadTo
import com.bekti.sift.smb.openForReading
import com.bekti.sift.smb.readAt
import com.bekti.sift.smb.useThenCloseNoWait
import com.bekti.sift.source.Media
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import okio.Path.Companion.toOkioPath

/**
 * A grid thumbnail of a photo or video on a network share. A quick one is the small preview stored in
 * the photo, read in one small request. A sharp one is the photo itself, read in full and scaled down
 * to [SHARP_PX], for tiles larger than a preview. A video has one kind only: a frame of it, [SHARP_PX]
 * on its long side, kept as the quick one.
 */
data class SmbThumbnail(val media: Media, val sharp: Boolean)

/**
 * The photo stores no preview, so only a sharp thumbnail can show it. The grid asks for one when the
 * tile stays on screen, rather than reading whole photos for tiles that only flash past.
 */
class NoPreviewException : Exception("No stored preview")

/** A photo on a network share at full size, for the viewer. */
data class SmbImage(val media: Media)

/** The long side of a sharp thumbnail, in pixels. */
const val SHARP_PX = 640

/** The largest tile, in pixels, that a quick thumbnail still looks clean in. */
const val QUICK_PX = 256

/** Bumped when the way thumbnails are made changes, so old ones are made again. */
private const val VERSION = 1

/** The file and its version: a changed file has another. */
internal fun Media.version() = "$uri:$size:$modified"

fun thumbnailKey(media: Media, sharp: Boolean) =
    "smb-thumbnail:$VERSION:${if (sharp) "sharp" else "quick"}:${media.version()}"

private fun imageKey(media: Media) = "smb-image:$VERSION:${media.version()}"

/** Runs [block] on the viewer's downloaded copy of a network photo. Null when there is none. */
fun <T> DiskCache.withDownloadedPhoto(media: Media, block: (File) -> T): T? =
    openSnapshot(imageKey(media))?.use { block(it.data.toFile()) }

class SmbThumbnailKeyer : Keyer<SmbThumbnail> {
    override fun key(data: SmbThumbnail, options: Options) = thumbnailKey(data.media, data.sharp)
}

class SmbImageKeyer : Keyer<SmbImage> {
    override fun key(data: SmbImage, options: Options) = imageKey(data.media)
}

/**
 * Thumbnails of network photos on this device, least recently used first out, within a size the
 * person sets. Nothing is ever written to the server.
 */
class ThumbnailCache(private val directory: File, maxBytes: Long) {
    @Volatile
    private var cache = build(maxBytes)

    val size get() = cache.size

    val maxSize get() = cache.maxSize

    /**
     * Applies a new size limit. Thumbnails over it are dropped, least recently used first. The old cache closes
     * before the new one opens, as two must never share the directory; a request meeting the closed one in
     * between finds nothing cached.
     */
    @Synchronized
    fun resize(maxBytes: Long) {
        if (maxBytes == cache.maxSize) return
        cache.shutdown()
        cache = build(maxBytes)
    }

    fun clear() = cache.clear()

    fun remove(key: String) {
        open { cache.remove(key) }
    }

    fun read(key: String): FetchResult? {
        val cache = cache
        val snapshot = open { cache.openSnapshot(key) } ?: return null
        return SourceFetchResult(
            ImageSource(snapshot.data, cache.fileSystem, key, snapshot),
            JPEG,
            DataSource.DISK
        )
    }

    /** Whether a thumbnail is saved under [key]. */
    fun contains(key: String): Boolean {
        val cache = cache
        return open { cache.openSnapshot(key)?.use { true } } ?: false
    }

    /** Saves [jpeg] under [key] and returns it as a fetch result, from the cache when it could be saved. */
    fun write(key: String, jpeg: ByteArray): FetchResult {
        save(key, jpeg)
        return read(key) ?: SourceFetchResult(
            ImageSource(okio.Buffer().write(jpeg), cache.fileSystem),
            JPEG,
            DataSource.NETWORK
        )
    }

    /** Saves [jpeg] under [key], unless the cache can't take it now. */
    fun save(key: String, jpeg: ByteArray) {
        val cache = cache
        val editor = open { cache.openEditor(key) }
        if (editor != null) {
            try {
                cache.fileSystem.write(editor.data) { write(jpeg) }
                editor.commit()
            } catch (_: Exception) {
                // The thumbnail still shows. It just isn't kept.
                editor.abort()
            }
        }
    }

    // Null when the cache closed for a resize at that moment.
    private fun <T> open(action: () -> T): T? = try {
        action()
    } catch (_: IllegalStateException) {
        null
    }

    private fun build(maxBytes: Long) =
        DiskCache.Builder().directory(directory.toOkioPath()).maxSizeBytes(maxBytes).build()

    private companion object {
        const val JPEG = "image/jpeg"
    }
}

/**
 * Makes grid thumbnails of network photos. Quick ones are read up to 16 at a time; more in flight on
 * one connection lowered throughput. Whole-photo reads for sharp ones go four at a time, which fills
 * the link without holding up quick ones.
 */
class SmbThumbnailFetcher(
    private val data: SmbThumbnail,
    private val options: Options,
    private val cache: ThumbnailCache,
    private val photos: DiskCache?,
    private val downloads: File,
    private val connections: SmbConnections
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val media = data.media
        val readCache = options.diskCachePolicy.readEnabled
        if (media.video) {
            if (readCache) cache.read(thumbnailKey(media, sharp = false))?.let { return it }
            return cache.write(thumbnailKey(media, sharp = false), wholeReads.withPermit { frame(media) })
        }
        if (readCache) {
            cache.read(thumbnailKey(media, data.sharp))?.let { return it }
            // A photo without a preview has only a sharp thumbnail, which serves quick requests too.
            if (!data.sharp) cache.read(thumbnailKey(media, sharp = true))?.let { return it }
        }
        if (!data.sharp) {
            val preview = previewReads.withPermit { storedPreview(media, connections) } ?: throw NoPreviewException()
            return cache.write(thumbnailKey(media, sharp = false), preview)
        }
        val sharp = cache.write(thumbnailKey(media, sharp = true), wholeReads.withPermit { sharp(media) })
        // The sharp thumbnail serves quick requests too, so the preview no longer needs its space.
        cache.remove(thumbnailKey(media, sharp = false))
        return sharp
    }

    /**
     * The whole photo, scaled down to [SHARP_PX] on its long side, as JPEG. It is decoded from the viewer's copy
     * when there is one, and otherwise read into a file first, so a large photo never sits whole in memory.
     */
    private suspend fun sharp(media: Media): ByteArray {
        photos?.openSnapshot(imageKey(media))?.use { return sharp(media, it.data.toFile()) }
        val file = SmbFile.of(media.uri)
        val download = File.createTempFile("sharp", null, downloads)
        try {
            connections.withShare(file.serverId) { share ->
                share.openForReading(file.path).use { smb -> smb.downloadTo(download) }
            }
            return sharp(media, download)
        } finally {
            download.delete()
        }
    }

    private fun sharp(media: Media, photo: File) =
        checkNotNull(decode(ImageDecoder.createSource(photo), SHARP_PX)) { "Can't decode ${media.name}" }.toJpeg()

    /**
     * A frame of the video, read through the platform's media reader, which asks only for the parts it
     * needs: the index and a key frame, usually a few hundred KB.
     */
    private suspend fun frame(media: Media): ByteArray {
        val file = SmbFile.of(media.uri)
        val job = currentCoroutineContext().job
        val frame = connections.withShare(file.serverId) { share ->
            share.openForReading(file.path).use { smb ->
                val reader = BlockReader(media.size, FRAME_BLOCK, FRAME_BLOCKS, smb::readAt)
                MediaMetadataRetriever().use { retriever ->
                    retriever.setDataSource(
                        object : MediaDataSource() {
                            // The reader blocks, so a cancelled request ends it by failing its reads.
                            override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int) =
                                if (job.isActive) reader.read(position, buffer, offset, size) else -1

                            override fun getSize() = media.size

                            override fun close() {}
                        }
                    )
                    // A negative time lets the reader pick a frame that represents the video.
                    retriever.getScaledFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, SHARP_PX, SHARP_PX)
                }
            }
        }
        return checkNotNull(frame) { "No frame in ${media.name}" }.toJpeg()
    }

    /** [downloads] holds whole photos while they are made into thumbnails. */
    class Factory(
        private val cache: ThumbnailCache,
        private val downloads: File,
        private val connections: SmbConnections
    ) : Fetcher.Factory<SmbThumbnail> {
        override fun create(data: SmbThumbnail, options: Options, imageLoader: ImageLoader) =
            SmbThumbnailFetcher(data, options, cache, imageLoader.diskCache, downloads, connections)
    }

    private companion object {
        const val FRAME_BLOCK = 256 * 1024
        const val FRAME_BLOCKS = 16
    }
}

private val Media.type get() = name.substringAfterLast('.').lowercase()

/** Whether this is a JPEG or HEIF photo, the kinds that store a preview. */
internal fun Media.mayHaveStoredPreview() = !video && type in setOf("jpg", "jpeg", "heic", "heif")

/** The photo's stored preview, from the start of the file, as JPEG. Null when it has none. */
internal suspend fun storedPreview(media: Media, connections: SmbConnections): ByteArray? {
    if (!media.mayHaveStoredPreview()) return null
    val file = SmbFile.of(media.uri)
    return connections.withShare(file.serverId) { share ->
        share.openForReading(file.path).useThenCloseNoWait { smb ->
            when (media.type) {
                "heic", "heif" -> HeifThumbnail.extract(media.size, smb::readAt)?.let { heif ->
                    decode(ImageDecoder.createSource(ByteBuffer.wrap(heif)), QUICK_PX * 2)?.toJpeg()
                }

                else -> readExifHead(read = smb::readAt)?.let(::exifPreview)
            }
        }
    }
}

// Semaphores rather than limited dispatchers, because the reads switch to the IO dispatcher inside.
internal val previewReads = Semaphore(16)
private val wholeReads = Semaphore(4)

/** Decodes [source] no larger than [longSide] pixels, upright, in memory that can be re-encoded. */
private fun decode(source: ImageDecoder.Source, longSide: Int) = runCatching {
    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val scale = longSide.toFloat() / maxOf(info.size.width, info.size.height)
        if (scale < 1f) {
            decoder.setTargetSize(
                (info.size.width * scale).toInt().coerceAtLeast(1),
                (info.size.height * scale).toInt().coerceAtLeast(1)
            )
        }
    }
}.getOrNull()

/**
 * Reads a network photo in full into the image loader's disk cache, so the viewer can decode tiles of
 * it as it zooms, and the photos beside the current one can load ahead.
 */
class SmbImageFetcher(
    private val data: SmbImage,
    private val imageLoader: ImageLoader,
    private val connections: SmbConnections
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val media = data.media
        val key = imageKey(media)
        val cache = checkNotNull(imageLoader.diskCache)
        cache.openSnapshot(key)?.let { return result(cache, key, it, DataSource.DISK) }
        // A second request for a photo being downloaded waits for that download instead of failing.
        return downloads[Math.floorMod(key.hashCode(), downloads.size)].withLock {
            cache.openSnapshot(key)?.let { return@withLock result(cache, key, it, DataSource.DISK) }
            val editor = checkNotNull(cache.openEditor(key)) { "Already loading ${media.name}" }
            try {
                val file = SmbFile.of(media.uri)
                connections.withShare(file.serverId) { share ->
                    share.openForReading(file.path).use { smb -> smb.downloadTo(editor.data.toFile()) }
                }
            } catch (failure: Throwable) {
                editor.abort()
                throw failure
            }
            val snapshot = checkNotNull(editor.commitAndOpenSnapshot()) { "Cache lost ${media.name}" }
            result(cache, key, snapshot, DataSource.NETWORK)
        }
    }

    private fun result(cache: DiskCache, key: String, snapshot: DiskCache.Snapshot, from: DataSource) =
        SourceFetchResult(ImageSource(snapshot.data, cache.fileSystem, key, snapshot), null, from)

    class Factory(private val connections: SmbConnections) : Fetcher.Factory<SmbImage> {
        override fun create(data: SmbImage, options: Options, imageLoader: ImageLoader) =
            SmbImageFetcher(data, imageLoader, connections)
    }

    private companion object {
        // One download at a time per photo, by its key's stripe; other photos rarely share one.
        val downloads = Array(64) { Mutex() }
    }
}
