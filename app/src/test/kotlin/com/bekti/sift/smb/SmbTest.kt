package com.bekti.sift.smb

import com.bekti.sift.source.Location
import com.bekti.sift.source.SourceError
import com.bekti.sift.source.SourceException
import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMB2MessageCommandCode
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.protocol.transport.TransportException
import java.net.ConnectException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmbTest {
    private fun status(status: NtStatus) =
        SMBApiException(status.value, SMB2MessageCommandCode.SMB2_SESSION_SETUP, null)

    @Test
    fun mapsServerAnswersToWhatThePersonCanDo() {
        assertEquals(SourceError.WrongLogin, sourceError(status(NtStatus.STATUS_LOGON_FAILURE)))
        assertEquals(SourceError.ShareNotFound, sourceError(status(NtStatus.STATUS_BAD_NETWORK_NAME)))
        assertEquals(SourceError.FolderNotFound, sourceError(status(NtStatus.STATUS_OBJECT_PATH_NOT_FOUND)))
        assertEquals(SourceError.AccessDenied, sourceError(status(NtStatus.STATUS_ACCESS_DENIED)))
    }

    @Test
    fun findsNetworkFailuresInsideSmbjsWrappers() {
        assertEquals(SourceError.Unreachable, sourceError(TransportException(ConnectException("refused"))))
        assertEquals(SourceError.EncryptionUnavailable, sourceError(SourceException(SourceError.EncryptionUnavailable)))
        assertEquals(SourceError.Unknown, sourceError(IllegalStateException()))
    }

    @Test
    fun recognizesAnEndedSession() {
        assertTrue(isSessionExpired(TransportException(status(NtStatus.STATUS_NETWORK_SESSION_EXPIRED))))
        assertTrue(isSessionExpired(status(NtStatus.STATUS_USER_SESSION_DELETED)))
        assertFalse(isSessionExpired(status(NtStatus.STATUS_ACCESS_DENIED)))
        assertFalse(isSessionExpired(IllegalStateException()))
    }

    @Test
    fun takesTheDomainFromDomainBackslashUser() {
        assertEquals("CORP" to "alice", splitUser("", "CORP\\alice"))
        assertEquals("CORP" to "alice", splitUser("OTHER", " CORP\\alice "))
        assertEquals("HOME" to "bob", splitUser(" HOME ", "bob"))
        assertEquals("" to "", splitUser("", ""))
    }

    @Test
    fun listsFoldersAndMediaButSkipsHiddenThumbnailAndOtherFiles() {
        val here = SmbSource.location("nas", "Photos/")
        val listing = smbListingOf(
            here,
            listing(
                "IMG_10.HEIC" to false,
                "IMG_2.jpg" to false,
                "clip.MOV" to false,
                "notes.txt" to false,
                "._IMG_2.jpg" to false,
                ".zfs" to true,
                "2024" to true,
                "Thumbs" to true,
                "@eaDir" to true
            ) + SmbEntry("secret", directory = true, hidden = true, size = 0, modified = 0)
        )
        assertEquals(listOf("2024"), listing.folders.map { it.name })
        assertEquals(Location("smb:nas", "Photos/2024/"), listing.folders[0].location)
        assertEquals(listOf("clip.MOV", "IMG_2.jpg", "IMG_10.HEIC"), listing.media.map { it.name })
        assertEquals(listOf(true, false, false), listing.media.map { it.video })
        assertEquals("smb://nas/Photos/IMG_2.jpg", listing.media[1].uri)
    }

    @Test
    fun normalizesTypedFolders() {
        assertEquals("", folderPath(""))
        assertEquals("", folderPath(" / "))
        assertEquals("Photos/2024/", folderPath("Photos\\2024"))
        assertEquals("Photos/2024/", folderPath("/Photos/2024/"))
    }

    private fun listing(vararg entries: Pair<String, Boolean>) =
        entries.map { (name, directory) -> SmbEntry(name, directory, hidden = false, size = 1, modified = 1) }
}
