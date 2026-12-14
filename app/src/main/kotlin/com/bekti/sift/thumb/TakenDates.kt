package com.bekti.sift.thumb

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction
import androidx.exifinterface.media.ExifInterface
import com.bekti.sift.smb.SmbConnections
import com.bekti.sift.smb.SmbFile
import com.bekti.sift.smb.openForReading
import com.bekti.sift.smb.readAt
import com.bekti.sift.smb.useThenCloseNoWait
import com.bekti.sift.source.Media
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * When network photos were taken, read from their EXIF data and kept on this device, so a folder is read only
 * once. Each file is known by its path, size, and date modified, so a changed file is read again. Videos and
 * photos that don't record the date are kept as read, without one.
 */
class TakenDates(context: Context, file: File, private val connections: SmbConnections) {
    private val database = object : SQLiteOpenHelper(context, file.path, null, READER_VERSION) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE taken (file TEXT PRIMARY KEY, seconds INTEGER)")
        }

        // Dates read the old way are read again.
        override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
            db.execSQL("DROP TABLE taken")
            onCreate(db)
        }

        override fun onDowngrade(db: SQLiteDatabase, old: Int, new: Int) = onUpgrade(db, old, new)
    }

    /** [media] with the dates taken known so far, and how many of them are not read yet. */
    suspend fun known(media: List<Media>): Pair<List<Media>, Int> = withContext(Dispatchers.IO) {
        val saved = lookUp(media)
        var missing = 0
        val dated = media.map { item ->
            val key = item.version()
            if (key in saved) item.copy(taken = saved[key]) else item.also { missing++ }
        }
        dated to missing
    }

    /** Reads the dates of [media] not known yet, [IN_FLIGHT] at a time, calling [progress] with how many are done. */
    suspend fun read(media: List<Media>, progress: suspend (Int) -> Unit) = withContext(Dispatchers.IO) {
        val saved = lookUp(media)
        val todo = media.filter { it.version() !in saved }
        val done = AtomicInteger()
        val results = ConcurrentLinkedQueue<Pair<String, Long?>>()
        val slots = Semaphore(IN_FLIGHT)
        coroutineScope {
            for (item in todo) {
                slots.acquire()
                launch {
                    try {
                        results += item.version() to taken(item)
                        done.incrementAndGet()
                    } finally {
                        slots.release()
                    }
                }
                if (results.size >= SAVE_EVERY) {
                    save(results)
                    progress(done.get())
                }
            }
        }
        save(results)
        progress(done.get())
    }

    fun clear() {
        database.writableDatabase.delete("taken", null, null)
    }

    // The saved dates of [media], by file: null for a file read without one.
    private fun lookUp(media: List<Media>): Map<String, Long?> {
        val saved = HashMap<String, Long?>()
        val db = database.readableDatabase
        for (chunk in media.chunked(QUERY_CHUNK)) {
            val keys = chunk.map { it.version() }
            db.rawQuery(
                "SELECT file, seconds FROM taken WHERE file IN (${keys.joinToString(",") { "?" }})",
                keys.toTypedArray()
            ).use { rows ->
                while (rows.moveToNext()) saved[rows.getString(0)] = if (rows.isNull(1)) null else rows.getLong(1)
            }
        }
        return saved
    }

    private fun save(results: ConcurrentLinkedQueue<Pair<String, Long?>>) {
        database.writableDatabase.transaction {
            while (true) {
                val (file, seconds) = results.poll() ?: break
                insertWithOnConflict(
                    "taken",
                    null,
                    ContentValues().apply {
                        put("file", file)
                        put("seconds", seconds)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
        }
    }

    private suspend fun taken(media: Media): Long? {
        if (!media.mayHaveStoredPreview()) return null
        val file = SmbFile.of(media.uri)
        return connections.withShare(file.serverId) { share ->
            share.openForReading(file.path).useThenCloseNoWait { smb -> takenFrom(media, smb::readAt) }
        }
    }

    private companion object {
        // Bumped when the way dates are read changes, so dates read before are read again.
        const val READER_VERSION = 2
        const val IN_FLIGHT = 16
        const val SAVE_EVERY = 100
        const val QUERY_CHUNK = 500
    }
}

/** When [media] was taken, in seconds since 1970, from the EXIF data at the start of its file. */
internal fun takenFrom(media: Media, read: (offset: Long, length: Int) -> ByteArray): Long? {
    val exif = try {
        when (media.name.substringAfterLast('.').lowercase()) {
            // ExifInterface takes EXIF on its own only after the "Exif" marker a JPEG would have.
            "heic", "heif" -> HeifThumbnail.exif(media.size, read)?.let {
                ExifInterface(ByteArrayInputStream(EXIF_MARKER + it), ExifInterface.STREAM_TYPE_EXIF_DATA_ONLY)
            }

            else -> readExifHead(read = read)?.let {
                ExifInterface(ByteArrayInputStream(it), ExifInterface.STREAM_TYPE_FULL_IMAGE_DATA)
            }
        }
    } catch (_: IOException) {
        null
    }
    val taken = exif?.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.let(::exifDateTime) ?: return null
    // EXIF's date has no time zone; newer cameras record its offset separately.
    val offset = exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL)?.let {
        try {
            ZoneOffset.of(it.trim())
        } catch (_: DateTimeException) {
            null
        }
    }
    return taken.atZone(offset ?: ZoneId.systemDefault()).toEpochSecond()
}

/** EXIF's date and time, written "2024:05:01 12:34:56". Null when written otherwise. */
internal fun exifDateTime(text: String): LocalDateTime? = try {
    LocalDateTime.parse(text.trim(), EXIF_DATE)
} catch (_: DateTimeException) {
    null
}

private val EXIF_DATE = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")

private val EXIF_MARKER = "Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1)
