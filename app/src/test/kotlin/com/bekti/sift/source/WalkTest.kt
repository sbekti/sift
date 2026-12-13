package com.bekti.sift.source

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WalkTest {
    private val root = Location("smb:nas", "Photos/")

    private fun media(name: String) = Media(name, "smb://nas/$name", video = false, size = 1, modified = 1)

    /** A tree of folders: each path's subfolder names and photo names. */
    private val tree = mapOf(
        "Photos/" to (listOf("B", "A") to listOf("top.jpg")),
        "Photos/A/" to (listOf("A2") to listOf("a.jpg")),
        "Photos/A/A2/" to (emptyList<String>() to listOf("a2.jpg")),
        "Photos/B/" to (emptyList<String>() to listOf("b.jpg"))
    )

    private suspend fun list(folder: Location): Listing {
        val (folders, photos) = tree[folder.path] ?: error("no such folder ${folder.path}")
        // Later folders answer sooner, so the order can't come from when answers arrive.
        delay((10 - folder.path.length % 10).toLong())
        return Listing(
            folders = folders.sortedWith(NaturalOrder).map { Folder(it, folder.copy(path = "${folder.path}$it/")) },
            media = photos.map(::media)
        )
    }

    @Test
    fun addsFoldersDepthFirstInNameOrderWhateverOrderTheyAnswerIn() = runTest {
        val listings = walkFolders(root, emitEveryMs = 0) { list(it) }.toList()
        assertEquals(listOf("top.jpg", "a.jpg", "a2.jpg", "b.jpg"), listings.last().media.map { it.name })
        assertTrue(listings.last().complete)
        // The folder's own subfolders stay, so its deeper folders can still be opened.
        listings.forEach { assertEquals(listOf("A", "B"), it.folders.map { folder -> folder.name }) }
        // Each listing extends the one before, so a grid showing them never jumps.
        listings.zipWithNext().forEach { (before, after) ->
            assertEquals(before.media, after.media.take(before.media.size))
        }
    }

    @Test
    fun leavesOutSubfoldersThatCantBeRead() = runTest {
        val last = walkFolders(root) {
            if (it.path ==
                "Photos/A/"
            ) {
                error("access denied")
            } else {
                list(it)
            }
        }.toList().last()
        assertEquals(listOf("top.jpg", "b.jpg"), last.media.map { it.name })
        assertEquals(1, last.unreadable)
    }

    @Test(expected = IllegalStateException::class)
    fun failsWhenTheFolderItselfCantBeRead() = runTest {
        walkFolders(root) { error("unreachable") }.toList()
    }

    @Test
    fun stopsReadingWhenNoLongerWanted() = runTest {
        // Ten folders of ten folders each: 111 in all.
        val listed = mutableListOf<String>()
        walkFolders(root, emitEveryMs = 0) { folder ->
            listed += folder.path
            delay(10)
            val depth = folder.path.count { it == '/' } - 1
            Listing(
                folders = if (depth <
                    2
                ) {
                    (1..10).map { Folder("$it", folder.copy(path = "${folder.path}$it/")) }
                } else {
                    emptyList()
                },
                media = listOf(media("${folder.path}x.jpg"))
            )
        }.first()
        assertTrue("read ${listed.size} of 111 folders", listed.size <= 21)
    }

    @Test
    fun ordersFolderPathsLikeATree() {
        val paths = listOf("DCIM/Camera/", "DCIM/", "DCIM/Camera/2/", "Pictures/", "DCIM/10/", "DCIM/9/")
        assertEquals(
            listOf("DCIM/", "DCIM/9/", "DCIM/10/", "DCIM/Camera/", "DCIM/Camera/2/", "Pictures/"),
            paths.sortedWith(PathOrder)
        )
    }
}
