package com.bekti.sift.smb

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import com.hierynomus.smbj.common.SMBRuntimeException
import com.hierynomus.smbj.share.File
import java.io.IOException
import kotlinx.coroutines.runBlocking

/**
 * Lets the video player read a video on a network share. It reads ahead in large blocks, since
 * players ask for small pieces and each request over the network costs a round trip.
 */
@UnstableApi
class SmbDataSource(private val connections: SmbConnections) : BaseDataSource(true) {
    private var uri: Uri? = null
    private var file: File? = null
    private var reader: BlockReader? = null
    private var position = 0L
    private var remaining = 0L

    override fun open(dataSpec: DataSpec): Long = retryable {
        transferInitializing(dataSpec)
        val smb = SmbFile.of(dataSpec.uri.toString())
        // The player calls this on its own loading thread, which may block.
        val opened = runBlocking { connections.withShare(smb.serverId) { it.openForReading(smb.path) } }
        val length = opened.fileInformation.standardInformation.endOfFile
        if (dataSpec.position > length) {
            opened.closeNoWait()
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }
        uri = dataSpec.uri
        file = opened
        reader = BlockReader(length, BLOCK, BLOCKS, opened::readAt)
        position = dataSpec.position
        remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) length - position else dataSpec.length
        transferStarted(dataSpec)
        remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val read = retryable {
            checkNotNull(reader).read(position, buffer, offset, minOf(length.toLong(), remaining).toInt())
        }
        if (read < 0) return C.RESULT_END_OF_INPUT
        position += read
        remaining -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        reader = null
        file?.let {
            file = null
            try {
                it.closeNoWait()
            } catch (_: SMBRuntimeException) {
                // On a dropped connection there is nothing left to close.
            }
            transferEnded()
        }
    }

    // The player tries again only after an IOException, and smbj reports a dropped connection as a RuntimeException.
    private inline fun <T> retryable(block: () -> T): T = try {
        block()
    } catch (failure: IOException) {
        throw failure
    } catch (failure: Exception) {
        throw IOException(failure)
    }

    private companion object {
        const val BLOCK = 1 shl 20
        const val BLOCKS = 4
    }
}
