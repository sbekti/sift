package com.bekti.sift.thumb

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/**
 * Finds the small thumbnail image that HEIF files from phones carry next to the full photo (an item
 * that references the primary one with type 'thmb'), and wraps it in a one-item HEIF file that
 * ImageDecoder can decode. Reads only the start of the file, and the thumbnail's own bytes when they lie
 * beyond it, instead of the whole photo.
 *
 * [read] returns up to the asked number of bytes from an offset. Returns null when the file has no
 * thumbnail item or a layout this doesn't handle.
 */
object HeifThumbnail {
    // Phones put the metadata and then the thumbnail at the start: in 3,010 HEIC photos measured, both ended
    // within 35 KB, so this one read usually holds both.
    private const val HEAD = 40 * 1024

    // Far above what phones write: their metadata takes a few KB and their thumbnails tens of KB.
    private const val MAX_META = 1024 * 1024
    private const val MAX_THUMBNAIL = 4 * 1024 * 1024

    private class Box(val type: String, val start: Int, val bodyStart: Int, val end: Int)

    fun extract(fileSize: Long, read: (offset: Long, length: Int) -> ByteArray): ByteArray? =
        orNull { thumbnail(fileSize, read) }

    /**
     * The file's EXIF data, from its Exif item, starting at its TIFF header. Null when it has none or a layout
     * this doesn't handle. Reads like [extract].
     */
    fun exif(fileSize: Long, read: (offset: Long, length: Int) -> ByteArray): ByteArray? =
        orNull { exifData(fileSize, read) }

    // Boxes that claim more than the file holds, or fields of a size the format doesn't have, fail in these ways.
    private inline fun orNull(block: () -> ByteArray?): ByteArray? = try {
        block()
    } catch (_: IndexOutOfBoundsException) {
        null
    } catch (_: NegativeArraySizeException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private class Metadata(val head: ByteArray, val ftyp: Box, val parts: Map<String, Box>)

    // The ftyp box and the parts of the meta box, from the start of the file.
    private fun metadata(fileSize: Long, read: (offset: Long, length: Int) -> ByteArray): Metadata? {
        var head = read(0, minOf(fileSize, HEAD.toLong()).toInt())
        val top = boxes(head, 0, head.size)
        val ftyp = top.firstOrNull { it.type == "ftyp" } ?: return null
        var meta = top.firstOrNull { it.type == "meta" } ?: return null
        if (meta.end > head.size) {
            if (meta.end > fileSize || meta.end > MAX_META) return null
            head = read(0, meta.end)
            meta = boxes(head, 0, head.size).firstOrNull { it.type == "meta" } ?: return null
        }
        return Metadata(head, ftyp, boxes(head, meta.bodyStart + 4, meta.end).associateBy { it.type })
    }

    // An item's bytes: from the head when the first read already holds them, otherwise read.
    private fun gather(
        head: ByteArray,
        extents: List<Pair<Long, Long>>,
        fileSize: Long,
        read: (offset: Long, length: Int) -> ByteArray
    ): ByteArray? {
        if (extents.sumOf { it.second } > MAX_THUMBNAIL) return null
        val data = ByteArrayOutputStream()
        for ((offset, length) in extents) {
            if (length > Int.MAX_VALUE || offset + length > fileSize) return null
            val end = offset + length
            val held = end <= head.size
            data.write(if (held) head.copyOfRange(offset.toInt(), end.toInt()) else read(offset, length.toInt()))
        }
        return data.toByteArray()
    }

    private fun thumbnail(fileSize: Long, read: (offset: Long, length: Int) -> ByteArray): ByteArray? {
        val metadata = metadata(fileSize, read) ?: return null
        val head = metadata.head
        val parts = metadata.parts
        val hdlr = parts["hdlr"] ?: return null
        val pitm = parts["pitm"] ?: return null
        val primary = if (head.u8(pitm.bodyStart) == 0) head.u16(pitm.bodyStart + 4) else head.u32(pitm.bodyStart + 4)
        val thumb = thumbnailOf(head, parts["iref"] ?: return null, primary) ?: return null
        if (thumb > 0xffff) return null
        val infe = infeOf(head, parts["iinf"] ?: return null, thumb) ?: return null
        val extents = extentsOf(head, parts["iloc"] ?: return null, thumb) ?: return null
        val properties = propertiesOf(head, parts["iprp"] ?: return null, thumb)
        val data = gather(head, extents, fileSize, read) ?: return null
        return assemble(head, metadata.ftyp, hdlr, infe, properties, thumb.toInt(), data)
    }

    private fun exifData(fileSize: Long, read: (offset: Long, length: Int) -> ByteArray): ByteArray? {
        val metadata = metadata(fileSize, read) ?: return null
        val head = metadata.head
        val id = exifItemOf(head, metadata.parts["iinf"] ?: return null) ?: return null
        val extents = extentsOf(head, metadata.parts["iloc"] ?: return null, id) ?: return null
        val data = gather(head, extents, fileSize, read) ?: return null
        // The item starts with where its TIFF header begins, after these four bytes.
        val start = 4 + data.u32(0)
        return if (start < data.size) data.copyOfRange(start.toInt(), data.size) else null
    }

    // The id of the item of type Exif.
    private fun exifItemOf(b: ByteArray, iinf: Box): Long? {
        val first = iinf.bodyStart + 4 + if (b.u8(iinf.bodyStart) == 0) 2 else 4
        for (infe in boxes(b, first, iinf.end)) {
            val version = b.u8(infe.bodyStart)
            if (infe.type != "infe" || version < 2) continue
            val idSize = if (version < 3) 2 else 4
            val id = if (version < 3) b.u16(infe.bodyStart + 4) else b.u32(infe.bodyStart + 4)
            // After the id comes a protection index of two bytes, then the item type.
            if (String(b, infe.bodyStart + 4 + idSize + 2, 4, Charsets.ISO_8859_1) == "Exif") return id
        }
        return null
    }

    /** A HEIF file holding only the thumbnail item, its properties, and its data. */
    private fun assemble(
        head: ByteArray,
        ftyp: Box,
        hdlr: Box,
        infe: Box,
        properties: List<Pair<Box, Boolean>>,
        id: Int,
        data: ByteArray
    ): ByteArray {
        fun DataOutputStream.copy(box: Box) = write(head, box.start, box.end - box.start)
        val iprp = box("iprp") {
            write(box("ipco") { properties.forEach { (property, _) -> copy(property) } })
            write(
                fullBox("ipma") {
                    writeInt(1)
                    writeShort(id)
                    writeByte(properties.size)
                    properties.forEachIndexed { i, (_, essential) ->
                        writeByte((if (essential) 0x80 else 0) or (i + 1))
                    }
                }
            )
        }
        val before = bytes {
            copy(hdlr)
            write(fullBox("pitm") { writeShort(id) })
            write(
                fullBox("iinf") {
                    writeShort(1)
                    copy(infe)
                }
            )
        }
        // The item's data offset counts from the file start, so it depends on the size of the meta box,
        // which holds it: a version 0 iloc with 4-byte offsets and lengths and one extent is 30 bytes.
        val metaSize = 12 + before.size + ILOC_SIZE + iprp.size
        val dataOffset = (ftyp.end - ftyp.start) + metaSize + 8
        val iloc = fullBox("iloc") {
            writeByte(0x44)
            writeByte(0)
            writeShort(1)
            writeShort(id)
            writeShort(0)
            writeShort(1)
            writeInt(dataOffset)
            writeInt(data.size)
        }
        check(iloc.size == ILOC_SIZE)
        return ByteArrayOutputStream().apply {
            write(head, ftyp.start, ftyp.end - ftyp.start)
            write(
                fullBox("meta") {
                    write(before)
                    write(iloc)
                    write(iprp)
                }
            )
            write(box("mdat") { write(data) })
        }.toByteArray()
    }

    private const val ILOC_SIZE = 30

    private fun thumbnailOf(b: ByteArray, iref: Box, primary: Long): Long? {
        val wide = b.u8(iref.bodyStart) != 0
        for (reference in boxes(b, iref.bodyStart + 4, iref.end)) {
            if (reference.type != "thmb") continue
            var i = reference.bodyStart
            val from = if (wide) b.u32(i).also { i += 4 } else b.u16(i).also { i += 2 }
            val count = b.u16(i).toInt().also { i += 2 }
            repeat(count) {
                val to = if (wide) b.u32(i).also { i += 4 } else b.u16(i).also { i += 2 }
                if (to == primary) return from
            }
        }
        return null
    }

    private fun infeOf(b: ByteArray, iinf: Box, id: Long): Box? {
        val first = iinf.bodyStart + 4 + if (b.u8(iinf.bodyStart) == 0) 2 else 4
        return boxes(b, first, iinf.end).firstOrNull { infe ->
            val version = b.u8(infe.bodyStart)
            val itemId = if (version < 3) b.u16(infe.bodyStart + 4) else b.u32(infe.bodyStart + 4)
            infe.type == "infe" && version >= 2 && itemId == id
        }
    }

    /** The thumbnail's (offset, length) extents in the file, or null if its data isn't stored as plain file ranges. */
    private fun extentsOf(b: ByteArray, iloc: Box, id: Long): List<Pair<Long, Long>>? {
        var i = iloc.bodyStart
        val version = b.u8(i)
        i += 4
        val offsetSize = b.u8(i) shr 4
        val lengthSize = b.u8(i) and 0xf
        val baseOffsetSize = b.u8(i + 1) shr 4
        val indexSize = if (version >= 1) b.u8(i + 1) and 0xf else 0
        i += 2
        val count = if (version < 2) b.u16(i).also { i += 2 } else b.u32(i).also { i += 4 }
        repeat(count.toInt()) {
            val itemId = if (version < 2) b.u16(i).also { i += 2 } else b.u32(i).also { i += 4 }
            val method = if (version >= 1) (b.u16(i).toInt() and 0xf).also { i += 2 } else 0
            i += 2
            val base = b.sized(i, baseOffsetSize).also { i += baseOffsetSize }
            val extents = List(b.u16(i).toInt().also { i += 2 }) {
                i += indexSize
                val offset = b.sized(i, offsetSize).also { i += offsetSize }
                val length = b.sized(i, lengthSize).also { i += lengthSize }
                base + offset to length
            }
            if (itemId == id) return if (method == 0 && extents.isNotEmpty()) extents else null
        }
        return null
    }

    /** The thumbnail's properties, such as its codec configuration and size, with whether each is essential. */
    private fun propertiesOf(b: ByteArray, iprp: Box, id: Long): List<Pair<Box, Boolean>> {
        val parts = boxes(b, iprp.bodyStart, iprp.end).associateBy { it.type }
        val ipco = parts["ipco"]?.let { boxes(b, it.bodyStart, it.end) } ?: return emptyList()
        val ipma = parts["ipma"] ?: return emptyList()
        val version = b.u8(ipma.bodyStart)
        val wide = b.u8(ipma.bodyStart + 3) and 1 == 1
        var i = ipma.bodyStart + 4
        repeat(b.u32(i).toInt().also { i += 4 }) {
            val itemId = if (version < 1) b.u16(i).also { i += 2 } else b.u32(i).also { i += 4 }
            val associations = List(b.u8(i).also { i += 1 }) {
                if (wide) {
                    val value = b.u16(i).toInt().also { i += 2 }
                    (value and 0x7fff) to (value and 0x8000 != 0)
                } else {
                    val value = b.u8(i).also { i += 1 }
                    (value and 0x7f) to (value and 0x80 != 0)
                }
            }
            if (itemId == id) {
                return associations.filter { it.first in 1..ipco.size }.map { (index, essential) ->
                    ipco[index - 1] to
                        essential
                }
            }
        }
        return emptyList()
    }

    private fun boxes(b: ByteArray, from: Int, to: Int): List<Box> {
        val found = mutableListOf<Box>()
        var i = from
        while (i + 8 <= to) {
            var size = b.u32(i)
            var header = 8
            when (size) {
                1L -> {
                    if (i + 16 > to) break
                    size = b.sized(i + 8, 8)
                    header = 16
                }

                0L -> size = (to - i).toLong()
            }
            if (size < header || i + size > Int.MAX_VALUE) break
            found += Box(String(b, i + 4, 4, Charsets.ISO_8859_1), i, i + header, (i + size).toInt())
            i += size.toInt()
        }
        return found
    }

    private fun ByteArray.u8(i: Int) = this[i].toInt() and 0xff

    private fun ByteArray.u16(i: Int) = ((u8(i) shl 8) or u8(i + 1)).toLong()

    private fun ByteArray.u32(i: Int) = (u16(i) shl 16) or u16(i + 2)

    private fun ByteArray.sized(i: Int, bytes: Int): Long = when (bytes) {
        0 -> 0
        4 -> u32(i)
        8 -> (u32(i) shl 32) or u32(i + 4)
        else -> throw IllegalArgumentException("Unsupported field size $bytes")
    }

    private fun bytes(body: DataOutputStream.() -> Unit): ByteArray =
        ByteArrayOutputStream().also { DataOutputStream(it).body() }.toByteArray()

    private fun box(type: String, body: DataOutputStream.() -> Unit): ByteArray {
        val content = bytes(body)
        return bytes {
            writeInt(8 + content.size)
            writeBytes(type)
            write(content)
        }
    }

    private fun fullBox(type: String, body: DataOutputStream.() -> Unit) = box(type) {
        writeInt(0)
        body()
    }
}
