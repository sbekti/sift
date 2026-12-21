package com.bekti.sift.source

import kotlinx.coroutines.flow.Flow

/** Where photos and videos come from: this device, or a network share. */
interface MediaSource {
    /** [location]'s contents. The flow may emit again when they change, and throws when it can't list them. */
    fun listing(location: Location): Flow<Listing>

    /**
     * The photos and videos of [location] and all its subfolders, folder by folder in name order. While
     * the scan goes on, each listing adds to the end of the one before, so a grid showing it never jumps.
     * With [cached], folders listed before aren't read again, as when the viewer opens the same scan.
     */
    fun walk(location: Location, cached: Boolean = false): Flow<Listing>
}

/** Why a folder couldn't be listed, in terms of what the person can do about it. */
enum class SourceError {
    WrongLogin,
    ShareNotFound,
    FolderNotFound,
    AccessDenied,
    EncryptionUnavailable,
    Unreachable,
    Unknown
}

/** A failure that already knows its [SourceError]. */
class SourceException(val error: SourceError, cause: Throwable? = null) : Exception(error.name, cause)

/** What a photo or video file name says it is: true for video, false for photo, null for neither. */
fun mediaKind(name: String): Boolean? = when (extensionOf(name)) {
    in PHOTO_EXTENSIONS -> false
    in VIDEO_EXTENSIONS -> true
    else -> null
}

/** The extension of a file [name], in lowercase, or an empty text without one. */
fun extensionOf(name: String): String = name.substringAfterLast('.', "").lowercase()

private val PHOTO_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "avif", "gif", "bmp")
private val VIDEO_EXTENSIONS = setOf("mp4", "mov", "m4v", "mkv", "webm", "3gp")
