package com.bekti.sift.smb

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File
import java.io.OutputStream
import java.util.EnumSet
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

/** The server and the path in its share of an smb://<server id>/<path> media URI. */
data class SmbFile(val serverId: String, val path: String) {
    companion object {
        fun of(uri: String): SmbFile {
            val rest = uri.removePrefix("smb://")
            return SmbFile(rest.substringBefore('/'), rest.substringAfter('/'))
        }
    }
}

/** Opens [path] for reading only. Sift never opens a file on a share any other way. */
fun DiskShare.openForReading(path: String): File = openFile(
    path,
    EnumSet.of(AccessMask.GENERIC_READ),
    EnumSet.of(FileAttributes.FILE_ATTRIBUTE_NORMAL),
    SMB2ShareAccess.ALL,
    SMB2CreateDisposition.FILE_OPEN,
    null
)

/**
 * Runs [block] on this file, then closes it without waiting for the server's reply, which saves a round trip.
 * Only for files opened for reading, where the close has nothing to confirm.
 */
inline fun <T> File.useThenCloseNoWait(block: (File) -> T): T = try {
    block(this)
} finally {
    closeNoWait()
}

/** Reads up to [length] bytes from [offset]. Fewer at the end of the file. */
fun File.readAt(offset: Long, length: Int): ByteArray {
    val buffer = ByteArray(length)
    var done = 0
    while (done < length) {
        val read = read(buffer, offset + done, done, length - done)
        if (read <= 0) break
        done += read
    }
    return if (done == length) buffer else buffer.copyOf(done)
}

/**
 * Copies the whole file to [output] in chunks, stopping between chunks when the coroutine is cancelled,
 * because a blocking smbj read can't be interrupted.
 */
suspend fun File.copyTo(output: OutputStream) {
    val buffer = ByteArray(CHUNK)
    var offset = 0L
    while (true) {
        coroutineContext.ensureActive()
        val read = read(buffer, offset)
        if (read <= 0) break
        output.write(buffer, 0, read)
        offset += read
    }
}

private const val CHUNK = 1 shl 20
