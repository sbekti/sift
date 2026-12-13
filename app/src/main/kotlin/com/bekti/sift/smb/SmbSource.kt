package com.bekti.sift.smb

import com.bekti.sift.source.Folder
import com.bekti.sift.source.Listing
import com.bekti.sift.source.Location
import com.bekti.sift.source.Media
import com.bekti.sift.source.MediaSource
import com.bekti.sift.source.NaturalOrder
import com.bekti.sift.source.mediaKind
import com.bekti.sift.source.walkFolders
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import java.util.EnumSet
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Folders on SMB shares. A folder seen before shows its last listing at once while the fresh one loads.
 * Media URIs are smb://<server id>/<path in the share>.
 */
class SmbSource(private val connections: SmbConnections) : MediaSource {
    private val cache = ConcurrentHashMap<Location, Listing>()

    override fun listing(location: Location): Flow<Listing> = flow {
        cache[location]?.let { emit(it) }
        emit(list(location))
    }

    override fun walk(location: Location, cached: Boolean): Flow<Listing> = walkFolders(location) { folder ->
        (if (cached) cache[folder] else null) ?: list(folder)
    }

    private suspend fun list(location: Location): Listing {
        val fresh = connections.withShare(serverId(location)) { share ->
            val entries = share.openDirectory(
                location.path.trimEnd('/'),
                EnumSet.of(AccessMask.FILE_LIST_DIRECTORY, AccessMask.FILE_READ_ATTRIBUTES),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null
            ).use { directory ->
                directory.iterator(FileIdBothDirectoryInformation::class.java).asSequence().map {
                    it.toEntry()
                }.toList()
            }
            smbListingOf(location, entries)
        }
        cache[location] = fresh
        return fresh
    }

    /** Forgets the listings of [serverId], after its settings changed or it was deleted. */
    fun forget(serverId: String) {
        cache.keys.removeAll { serverId(it) == serverId }
    }

    fun forgetAll() = cache.clear()

    companion object {
        const val PREFIX = "smb:"

        fun serverId(location: Location) = location.source.removePrefix(PREFIX)

        fun location(serverId: String, path: String = "") = Location("$PREFIX$serverId", path)
    }
}

/** One directory entry, as far as listing needs it. [modified] is in seconds since 1970. */
internal data class SmbEntry(
    val name: String,
    val directory: Boolean,
    val hidden: Boolean,
    val size: Long,
    val modified: Long
)

private fun FileIdBothDirectoryInformation.toEntry() = SmbEntry(
    name = fileName,
    directory = fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value != 0L,
    hidden = fileAttributes and FileAttributes.FILE_ATTRIBUTE_HIDDEN.value != 0L,
    size = endOfFile,
    modified = lastWriteTime.toEpochMillis() / 1000
)

/**
 * Turns [location]'s directory entries into its subfolders and photos and videos. Leaves out hidden
 * entries, names starting with a dot (including ZFS .zfs snapshot folders and AppleDouble ._ files), folders
 * of other apps' thumbnails and of deleted files, and files that aren't photos or videos.
 */
internal fun smbListingOf(location: Location, entries: List<SmbEntry>): Listing {
    val folders = mutableListOf<Folder>()
    val media = mutableListOf<Media>()
    for (entry in entries) {
        if (entry.hidden || entry.name.startsWith(".") || entry.name.lowercase() in SKIPPED_FOLDERS) continue
        if (entry.directory) {
            folders += Folder(entry.name, location.copy(path = "${location.path}${entry.name}/"))
        } else {
            val video = mediaKind(entry.name) ?: continue
            val uri = "smb://${SmbSource.serverId(location)}/${location.path}${entry.name}"
            media += Media(entry.name, uri, video, entry.size, entry.modified)
        }
    }
    return Listing(
        folders.sortedWith(
            compareBy(NaturalOrder) {
                it.name
            }
        ),
        media.sortedWith(compareBy(NaturalOrder) { it.name })
    )
}

/** Thumbnail folders of Windows (Thumbs) and NAS photo indexers (@eaDir), and Samba's recycle bin. */
private val SKIPPED_FOLDERS = setOf("thumbs", "@eadir", "#recycle")

/** A folder typed by a person, such as "Photos\2024" or "/Photos/2024/", as a [Location] path: "Photos/2024/". */
fun folderPath(folder: String): String {
    val parts = folder.replace('\\', '/').split('/').filter { it.isNotBlank() }
    return if (parts.isEmpty()) "" else parts.joinToString("/", postfix = "/")
}
