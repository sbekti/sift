package com.bekti.sift.data

import com.bekti.sift.source.Location
import com.bekti.sift.source.SortOrder
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Everything Sift saves, except passwords, which live in [SecretStore]. */
@Serializable
data class AppData(
    val settings: Settings = Settings(),
    val servers: List<SmbServer> = emptyList(),
    val bookmarks: List<Bookmark> = emptyList()
)

/** A folder saved in the sidebar, under the [name] it had when it was saved. */
@Serializable
data class Bookmark(val location: Location, val name: String)

@Serializable
data class Settings(
    /** The width of a grid tile, in dp. */
    val tileSize: Int = 112,
    /** How much space thumbnails and full photos from network folders may take on this device, in MB. */
    @SerialName("thumbnailCacheMb") val cacheMb: Int = 1024,
    /** Whether tiles larger than a photo's stored preview load the whole photo for a sharp thumbnail. */
    val sharpen: Boolean = true,
    /** The order of photos and videos, the same in every folder. */
    val sort: SortOrder = SortOrder(),
    /** How long the slideshow shows each photo, in seconds. */
    val slideSeconds: Int = 5,
    /** Whether the slideshow picks photos at random rather than in order. */
    val shuffle: Boolean = false,
    /** Whether the sidebar is hidden on wide windows, where it otherwise stays open beside the grid. */
    val sidebarHidden: Boolean = false
) {
    companion object {
        const val MIN_TILE_SIZE = 64
        const val MAX_TILE_SIZE = 256
        val CACHE_SIZES_MB = listOf(128, 256, 512, 1024, 2048, 4096)
        val SLIDE_SECONDS = listOf(2, 3, 5, 10, 15, 30, 60)
    }
}

/**
 * An SMB share. [folder] is where browsing starts, relative to the share. An empty [user] logs in as
 * a guest. With [requireEncryption], Sift refuses to talk to a server that can't encrypt.
 */
@Serializable
data class SmbServer(
    val id: String,
    val name: String,
    val host: String,
    val port: Int = DEFAULT_PORT,
    val share: String,
    val folder: String = "",
    val domain: String = "",
    val user: String = "",
    val requireEncryption: Boolean = true
) {
    /** Whether [other] is the same share on the same server, so its files, and copies cached of them, match. */
    fun sameShareAs(other: SmbServer) =
        host.equals(other.host, ignoreCase = true) && port == other.port && share.equals(other.share, ignoreCase = true)

    /** Whether [other] logs in to the same server as the same user, so a password saved for one fits the other. */
    fun sameLoginAs(other: SmbServer) = host.equals(other.host, ignoreCase = true) && port == other.port &&
        domain.equals(other.domain, ignoreCase = true) && user.equals(other.user, ignoreCase = true)

    companion object {
        const val DEFAULT_PORT = 445
    }
}
