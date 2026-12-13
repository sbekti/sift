package com.bekti.sift.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmbServerTest {
    private val saved = SmbServer(
        id = "a",
        name = "Photos",
        host = "nas.local",
        share = "photos",
        domain = "CORP",
        user = "alice"
    )

    @Test
    fun aRenameOrAnotherStartFolderIsTheSameShareAndLogin() {
        val edited = saved.copy(name = "Pictures", folder = "2024", requireEncryption = false)
        assertTrue(edited.sameShareAs(saved))
        assertTrue(edited.sameLoginAs(saved))
    }

    @Test
    fun caseInHostShareDomainAndUserDoesNotMatter() {
        val edited = saved.copy(host = "NAS.local", share = "Photos", domain = "corp", user = "Alice")
        assertTrue(edited.sameShareAs(saved))
        assertTrue(edited.sameLoginAs(saved))
    }

    @Test
    fun anotherServerOrPortIsAnotherShareAndLogin() {
        for (edited in listOf(saved.copy(host = "other.local"), saved.copy(port = 1445))) {
            assertFalse(edited.sameShareAs(saved))
            assertFalse(edited.sameLoginAs(saved))
        }
    }

    @Test
    fun anotherShareOnTheSameServerKeepsTheLogin() {
        val edited = saved.copy(share = "videos")
        assertFalse(edited.sameShareAs(saved))
        assertTrue(edited.sameLoginAs(saved))
    }

    @Test
    fun anotherUserOrDomainIsAnotherLoginToTheSameShare() {
        for (edited in listOf(saved.copy(user = "bob"), saved.copy(domain = "OTHER"), saved.copy(user = ""))) {
            assertTrue(edited.sameShareAs(saved))
            assertFalse(edited.sameLoginAs(saved))
        }
    }
}
