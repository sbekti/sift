package com.bekti.sift

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import coil3.ImageLoader
import coil3.SingletonImageLoader
import com.bekti.sift.data.Settings
import com.bekti.sift.data.Vault
import com.bekti.sift.smb.SmbConnections
import com.bekti.sift.smb.SmbSource
import com.bekti.sift.source.DeviceSource
import com.bekti.sift.source.Location
import com.bekti.sift.source.MediaSource
import com.bekti.sift.thumb.DeviceThumbnailFetcher
import com.bekti.sift.thumb.DeviceThumbnailKeyer
import com.bekti.sift.thumb.ResizableDiskCache
import com.bekti.sift.thumb.SmbImageFetcher
import com.bekti.sift.thumb.SmbImageKeyer
import com.bekti.sift.thumb.SmbThumbnailFetcher
import com.bekti.sift.thumb.SmbThumbnailKeyer
import com.bekti.sift.thumb.TakenDates
import com.bekti.sift.thumb.ThumbnailCache
import com.bekti.sift.thumb.ThumbnailWarmer
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext

class SiftApplication :
    Application(),
    SingletonImageLoader.Factory {
    val vault by lazy { Vault(this) }
    val deviceSource by lazy { DeviceSource(contentResolver) }
    val smbConnections by lazy { SmbConnections(vault) }
    private val smbSourceLazy = lazy { SmbSource(smbConnections) }
    val smbSource by smbSourceLazy

    // The cache size set in Settings, a quarter for full photos and the rest for thumbnails, which are many times
    // more in number and slower to load again a folder at a time. They open at the largest size, so nothing is
    // dropped before the saved size, read in onCreate, applies.
    private val thumbnailCache by lazy {
        ResizableDiskCache(File(cacheDir, "thumbnails"), thumbnailShare(Settings.CACHE_SIZES_MB.last()))
    }
    private val photoCache by lazy {
        ResizableDiskCache(File(cacheDir, "images"), photoShare(Settings.CACHE_SIZES_MB.last()))
    }
    val thumbnails by lazy { ThumbnailCache(thumbnailCache) }
    val takenDates by lazy { TakenDates(this, File(cacheDir, "taken.db"), smbConnections) }
    val warmer by lazy {
        ThumbnailWarmer(thumbnails, smbConnections, getSystemService(ConnectivityManager::class.java))
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Whole photos being made into thumbnails. Emptied at start, in case the app stopped mid-read.
    private val downloads by lazy {
        File(cacheDir, "downloads").apply {
            deleteRecursively()
            mkdirs()
        }
    }

    override fun onCreate() {
        super.onCreate()
        vault.settings.map { it.cacheMb }.distinctUntilChanged()
            .onEach {
                thumbnailCache.resize(thumbnailShare(it))
                photoCache.resize(photoShare(it))
            }
            .launchIn(scope)
    }

    // Under memory pressure the folder listings go; they are read again when needed. Coil trims its own cache.
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND && smbSourceLazy.isInitialized()) smbSource.forgetAll()
    }

    /** Empties every cache: thumbnails, full photos, images in memory, and folder listings. */
    suspend fun clearCaches() = withContext(Dispatchers.IO) {
        thumbnailCache.clear()
        photoCache.clear()
        takenDates.clear()
        SingletonImageLoader.get(this@SiftApplication).memoryCache?.clear()
        smbSource.forgetAll()
    }

    /** Space the thumbnails and the full photos take on this device together, in bytes. */
    suspend fun cacheUsage(): Long = withContext(Dispatchers.IO) { thumbnailCache.size + photoCache.size }

    /** Drops what Sift keeps open or remembers for a share, after its settings changed or it was deleted. */
    suspend fun forgetServer(id: String) {
        smbConnections.forget(id)
        smbSource.forget(id)
    }

    fun source(location: Location): MediaSource =
        if (location.source.startsWith(SmbSource.PREFIX)) smbSource else deviceSource

    override fun newImageLoader(context: Context): ImageLoader = ImageLoader.Builder(context)
        // Full-size network photos for the viewer.
        .diskCache { photoCache }
        .components {
            add(DeviceThumbnailKeyer())
            add(DeviceThumbnailFetcher.Factory(contentResolver))
            add(SmbThumbnailKeyer())
            add(SmbThumbnailFetcher.Factory(thumbnails, downloads, smbConnections))
            add(SmbImageKeyer())
            add(SmbImageFetcher.Factory(smbConnections))
        }
        .build()

    private companion object {
        const val MB = 1024L * 1024

        fun photoShare(cacheMb: Int) = cacheMb * MB / 4

        fun thumbnailShare(cacheMb: Int) = cacheMb * MB - photoShare(cacheMb)
    }
}
