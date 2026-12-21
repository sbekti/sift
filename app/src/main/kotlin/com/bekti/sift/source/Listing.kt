package com.bekti.sift.source

import kotlinx.serialization.Serializable

/**
 * What a folder holds: its subfolders and its photos and videos, each in natural name order. A listing
 * of a folder with its subfolders is not [complete] while the scan goes on, and counts the subfolders that
 * couldn't be read, and so are left out, in [unreadable].
 */
data class Listing(
    val folders: List<Folder> = emptyList(),
    val media: List<Media> = emptyList(),
    val complete: Boolean = true,
    val unreadable: Int = 0
) {
    val isEmpty get() = folders.isEmpty() && media.isEmpty()
}

/** What the photos and videos of a listing are ordered by. */
@Serializable
enum class SortBy { Name, Taken, Modified, Size, Type }

@Serializable
data class SortOrder(val by: SortBy = SortBy.Name, val descending: Boolean = false)

/**
 * This listing in [order]. Sources list in name order, and with subfolders folder by folder, so that
 * order is kept as the name order and as the tie-breaker of the others. Folders are always by name.
 */
fun Listing.sorted(order: SortOrder): Listing {
    val sorted = when (order.by) {
        SortBy.Name -> media

        // A photo that doesn't record when it was taken goes by when it was last changed.
        SortBy.Taken -> media.sortedBy { it.taken ?: it.modified }

        SortBy.Modified -> media.sortedBy { it.modified }

        SortBy.Size -> media.sortedBy { it.size }

        SortBy.Type -> media.sortedBy { it.extension }
    }
    return copy(
        folders = if (order.descending && order.by == SortBy.Name) folders.asReversed() else folders,
        media = if (order.descending) sorted.asReversed() else sorted
    )
}

/** A subfolder. [location] is where it leads. */
data class Folder(val name: String, val location: Location)

/**
 * A photo or video. [uri] identifies it to its source. [modified] and [taken], when it was taken if the file
 * records it, are in seconds since 1970.
 */
data class Media(
    val name: String,
    val uri: String,
    val video: Boolean,
    val size: Long,
    val modified: Long,
    val taken: Long? = null
) {
    val extension get() = extensionOf(name)

    /** Whether it's on a network share rather than on this device. */
    val isNetwork get() = uri.startsWith("smb://")
}

/** Compares names the way people read them: case doesn't matter, and IMG_2 comes before IMG_10. */
object NaturalOrder : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            if (a[i].isDigit() && b[j].isDigit()) {
                val endA = a.indexOfFirst(i) { !it.isDigit() }
                val endB = b.indexOfFirst(j) { !it.isDigit() }
                val numberA = a.substring(i, endA).trimStart('0')
                val numberB = b.substring(j, endB).trimStart('0')
                val byValue = compareValuesBy(numberA, numberB, { it.length }, { it })
                if (byValue != 0) return byValue
                i = endA
                j = endB
            } else {
                val byChar = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
                if (byChar != 0) return byChar
                i++
                j++
            }
        }
        // Equal so far: the shorter name first, then a fixed order for names that differ only in case or zeros.
        val byRest = (a.length - i).compareTo(b.length - j)
        return if (byRest != 0) byRest else a.compareTo(b)
    }

    private inline fun String.indexOfFirst(from: Int, predicate: (Char) -> Boolean): Int {
        for (k in from until length) if (predicate(this[k])) return k
        return length
    }
}

/**
 * Orders folder paths such as "DCIM/" and "DCIM/Camera/" the way a folder tree reads: a folder before
 * its subfolders, and folders at the same level in natural name order.
 */
object PathOrder : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        val partsA = a.split('/').filter { it.isNotEmpty() }
        val partsB = b.split('/').filter { it.isNotEmpty() }
        for (i in 0 until minOf(partsA.size, partsB.size)) {
            val byName = NaturalOrder.compare(partsA[i], partsB[i])
            if (byName != 0) return byName
        }
        return partsA.size.compareTo(partsB.size)
    }
}
