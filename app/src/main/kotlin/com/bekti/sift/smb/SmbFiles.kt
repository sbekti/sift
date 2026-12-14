package com.bekti.sift.smb

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.EnumSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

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
 * Copies the whole file into [target], reading several chunks at once, which reads a photo about 1.6 times as
 * fast as one chunk at a time. Cancelling stops it between chunks, because a blocking smbj read can't be
 * interrupted.
 */
suspend fun File.downloadTo(target: java.io.File) {
    val length = fileInformation.standardInformation.endOfFile
    RandomAccessFile(target, "rw").use { out ->
        out.setLength(length)
        inChunks(length) { offset ->
            val chunk = ByteBuffer.wrap(readAt(offset, CHUNK))
            while (chunk.hasRemaining()) out.channel.write(chunk, offset + chunk.position())
        }
    }
}

/** Runs [copy] for the offset of each chunk of a file [length] bytes long, several at once, within [chunkReads]. */
internal suspend fun inChunks(length: Long, copy: (offset: Long) -> Unit) = coroutineScope {
    for (offset in 0 until length step CHUNK.toLong()) {
        // The permit is taken inside the job: a job cancelled before it starts never runs a finally block.
        launch(Dispatchers.IO) { chunkReads.withPermit { copy(offset) } }
    }
}

private const val CHUNK = 1 shl 20

// Chunk reads in flight across all downloads. Each holds its chunk a few times over while smbj decrypts it,
// so this bounds the memory that downloads take together, whatever the number of downloads.
internal val chunkReads = Semaphore(8)
