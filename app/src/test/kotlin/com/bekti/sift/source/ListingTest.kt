package com.bekti.sift.source

import org.junit.Assert.assertEquals
import org.junit.Test

class ListingTest {
    private val root = Location("device:external_primary")

    private fun row(folder: String, name: String) =
        Row(folder, Media(name, uri = "content://$folder$name", video = false, size = 1, modified = 1))

    @Test
    fun ordersNamesNaturallyIgnoringCase() {
        val names = listOf("IMG_10.jpg", "img_2.jpg", "IMG_1.jpg", "a.jpg", "IMG_002.jpg", "B.jpg")
        assertEquals(
            listOf("a.jpg", "B.jpg", "IMG_1.jpg", "IMG_002.jpg", "img_2.jpg", "IMG_10.jpg"),
            names.sortedWith(NaturalOrder)
        )
    }

    @Test
    fun splitsDirectMediaFromSubfolders() {
        val rows = listOf(
            row("DCIM/", "top.jpg"),
            row("DCIM/Camera/", "a.jpg"),
            row("DCIM/Camera/", "b.jpg"),
            row("DCIM/Screenshots/2024/", "c.png")
        )
        val listing = listingOf(root.copy(path = "DCIM/"), rows)
        assertEquals(listOf("top.jpg"), listing.media.map { it.name })
        assertEquals(listOf("Camera", "Screenshots"), listing.folders.map { it.name })
        assertEquals("DCIM/Screenshots/", listing.folders[1].location.path)
    }

    @Test
    fun ignoresPathsThatMatchedOnlyBecauseLikeIgnoresCase() {
        val listing = listingOf(root.copy(path = "DCIM/"), listOf(row("dcim/Camera/", "a.jpg")))
        assertEquals(Listing(), listing)
    }

    @Test
    fun rootListsTopLevelFolders() {
        val listing = listingOf(root, listOf(row("DCIM/Camera/", "a.jpg"), row("Pictures/", "b.jpg")))
        assertEquals(listOf("DCIM", "Pictures"), listing.folders.map { it.name })
        assertEquals(emptyList<Media>(), listing.media)
    }

    @Test
    fun escapesLikeWildcards() {
        assertEquals("100\\%\\_done\\\\/%", likePrefix("100%_done\\/"))
        assertEquals("%", likePrefix(""))
    }

    private fun media(name: String, size: Long, modified: Long) =
        Media(name, uri = "content://$name", video = false, size = size, modified = modified)

    private val sample = Listing(
        folders = listOf(Folder("a", root.copy(path = "a/")), Folder("b", root.copy(path = "b/"))),
        media = listOf(media("1.png", 30, 200), media("2.jpg", 10, 100), media("3.jpg", 20, 100))
    )

    private fun Listing.names(order: SortOrder) = sorted(order).media.map { it.name }

    @Test
    fun keepsListedOrderAsNameOrder() {
        assertEquals(listOf("1.png", "2.jpg", "3.jpg"), sample.names(SortOrder()))
        val descending = sample.sorted(SortOrder(SortBy.Name, descending = true))
        assertEquals(listOf("3.jpg", "2.jpg", "1.png"), descending.media.map { it.name })
        assertEquals(listOf("b", "a"), descending.folders.map { it.name })
    }

    @Test
    fun breaksTiesByName() {
        assertEquals(listOf("2.jpg", "3.jpg", "1.png"), sample.names(SortOrder(SortBy.Modified)))
        assertEquals(listOf("1.png", "3.jpg", "2.jpg"), sample.names(SortOrder(SortBy.Modified, descending = true)))
        assertEquals(listOf("2.jpg", "3.jpg", "1.png"), sample.names(SortOrder(SortBy.Type)))
    }

    @Test
    fun ordersByDateTakenAndElseByDateModified() {
        val listing = Listing(
            media = listOf(
                media("a.jpg", 1, 300).copy(taken = 50),
                media("b.png", 1, 100),
                media("c.jpg", 1, 10).copy(taken = 200)
            )
        )
        assertEquals(listOf("a.jpg", "b.png", "c.jpg"), listing.names(SortOrder(SortBy.Taken)))
        assertEquals(listOf("c.jpg", "b.png", "a.jpg"), listing.names(SortOrder(SortBy.Taken, descending = true)))
    }

    @Test
    fun ordersBySizeAndKeepsFoldersByName() {
        val sorted = sample.sorted(SortOrder(SortBy.Size, descending = true))
        assertEquals(listOf("1.png", "3.jpg", "2.jpg"), sorted.media.map { it.name })
        assertEquals(listOf("a", "b"), sorted.folders.map { it.name })
    }

    @Test
    fun findsTheParentFolder() {
        assertEquals(root.copy(path = "DCIM/"), root.copy(path = "DCIM/Camera/").parent)
        assertEquals(root, root.copy(path = "DCIM/").parent)
        assertEquals(null, root.parent)
    }
}
