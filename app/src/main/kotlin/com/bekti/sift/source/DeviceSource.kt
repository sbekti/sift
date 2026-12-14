package com.bekti.sift.source

import android.content.ContentResolver
import android.content.ContentUris
import android.database.ContentObserver
import android.os.CancellationSignal
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns
import com.bekti.sift.diag.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.withIndex

/** Photos and videos on this device, read through MediaStore. Folders are MediaStore relative paths. */
class DeviceSource(private val resolver: ContentResolver) : MediaSource {
    private val log = Logger("device")

    override fun listing(location: Location): Flow<Listing> = rowsUnder(location).map { listingOf(location, it) }

    override fun walk(location: Location, cached: Boolean): Flow<Listing> = rowsUnder(location).map {
        walkOf(location, it)
    }

    /** Every photo and video under [location], read at once and again whenever MediaStore changes. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun rowsUnder(location: Location): Flow<List<Row>> {
        val volume = location.source.removePrefix(PREFIX)
        return changes()
            .firstAtOnceThenQuiet(CHANGE_QUIET_MS)
            .mapLatest { withCancellationSignal { signal -> query(volume, location, signal) } }
            .flowOn(Dispatchers.IO)
    }

    /** MediaStore announces changes under its own collections, such as images and videos, so watch all of it. */
    private fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        resolver.registerContentObserver(MediaStore.AUTHORITY_URI, true, observer)
        send(Unit)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }

    private fun query(volume: String, location: Location, signal: CancellationSignal): List<Row> {
        val rows = mutableListOf<Row>()
        try {
            resolver.query(
                MediaStore.Files.getContentUri(volume),
                arrayOf(
                    FileColumns._ID,
                    FileColumns.RELATIVE_PATH,
                    FileColumns.DISPLAY_NAME,
                    FileColumns.SIZE,
                    FileColumns.DATE_MODIFIED,
                    FileColumns.MEDIA_TYPE,
                    FileColumns.DATE_TAKEN
                ),
                "${FileColumns.MEDIA_TYPE} IN (?, ?) AND ${FileColumns.RELATIVE_PATH} LIKE ? ESCAPE '\\'",
                arrayOf(
                    FileColumns.MEDIA_TYPE_IMAGE.toString(),
                    FileColumns.MEDIA_TYPE_VIDEO.toString(),
                    likePrefix(location.path)
                ),
                null,
                signal
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    signal.throwIfCanceled()
                    val video = cursor.getInt(5) == FileColumns.MEDIA_TYPE_VIDEO
                    val collection = if (video) {
                        MediaStore.Video.Media.getContentUri(volume)
                    } else {
                        MediaStore.Images.Media.getContentUri(volume)
                    }
                    rows += Row(
                        folder = cursor.getString(1) ?: continue,
                        media = Media(
                            name = cursor.getString(2) ?: continue,
                            uri = ContentUris.withAppendedId(collection, cursor.getLong(0)).toString(),
                            video = video,
                            size = cursor.getLong(3),
                            modified = cursor.getLong(4),
                            // In milliseconds, unlike the date modified.
                            taken = cursor.getLong(6).takeIf { it > 0 }?.div(1000)
                        )
                    )
                }
            }
        } catch (e: SecurityException) {
            // Access was taken away. The screen asks for it again.
            log.warn("no access to $volume", e)
        }
        return rows
    }

    companion object {
        const val PREFIX = "device:"
        private const val CHANGE_QUIET_MS = 300L
    }
}

/** One photo or video and the MediaStore relative path of its folder, such as "DCIM/Camera/". */
internal data class Row(val folder: String, val media: Media)

/** Splits [rows] found under [location] into its own photos and videos and its direct subfolders. */
internal fun listingOf(location: Location, rows: List<Row>): Listing {
    val media = mutableListOf<Media>()
    val folders = sortedSetOf(NaturalOrder)
    for (row in rows) {
        // SQL LIKE ignores case, so check the prefix exactly here.
        if (!row.folder.startsWith(location.path)) continue
        val rest = row.folder.substring(location.path.length)
        if (rest.isEmpty()) media += row.media else folders += rest.substringBefore('/')
    }
    return Listing(
        folders = folders.map { Folder(it, location.copy(path = "${location.path}$it/")) },
        media = media.sortedWith(compareBy(NaturalOrder) { it.name })
    )
}

/**
 * [location]'s subfolders, and all photos and videos under it, folder by folder in name order, the
 * folder's own first.
 */
internal fun walkOf(location: Location, rows: List<Row>): Listing {
    val folderOrder = compareBy<Row, String>(PathOrder) { it.folder }.thenBy(NaturalOrder) { it.media.name }
    return Listing(
        folders = listingOf(location, rows).folders,
        media = rows.filter { it.folder.startsWith(location.path) }.sortedWith(folderOrder).map { it.media }
    )
}

/** A LIKE pattern matching every relative path under [path], with LIKE's wildcards escaped. */
internal fun likePrefix(path: String): String = path.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"

/**
 * Passes the first value at once, and each later one once [quietMs] pass without another, since changes come in
 * bursts.
 */
@OptIn(FlowPreview::class)
internal fun <T> Flow<T>.firstAtOnceThenQuiet(quietMs: Long): Flow<T> =
    withIndex().debounce { if (it.index == 0) 0L else quietMs }.map { it.value }
