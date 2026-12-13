package com.bekti.sift.smb

import com.hierynomus.security.Cipher.CryptMode
import com.hierynomus.security.bc.BCSecurityProvider
import com.hierynomus.security.jce.JceAEADCipher
import javax.crypto.spec.GCMParameterSpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmbSecurityProviderTest {
    private val key = ByteArray(16) { it.toByte() }
    private val nonce = ByteArray(12) { 3 }
    private val aad = ByteArray(32) { 7 }

    @Test
    fun decryptsAesGcmSealedByBouncyCastleTheWaySmbjCallsIt() {
        val message = ByteArray(100_000) { (it * 31).toByte() }
        val seal = BCSecurityProvider().getAEADBlockCipher(GCM)
        seal.init(CryptMode.ENCRYPT, key, GCMParameterSpec(128, nonce))
        seal.updateAAD(aad, 0, aad.size)
        val sealed = seal.doFinal(message, 0, message.size)

        val open = SmbSecurityProvider().getAEADBlockCipher(GCM)
        assertTrue(open is JceAEADCipher)
        open.init(CryptMode.DECRYPT, key, GCMParameterSpec(128, nonce))
        open.updateAAD(aad, 0, aad.size)
        val first = open.update(sealed, 0, message.size) ?: ByteArray(0)
        val rest = open.doFinal(sealed, message.size, sealed.size - message.size)
        assertArrayEquals(message, first + rest)
    }

    @Test
    fun aesCcmStillComesFromBouncyCastle() {
        assertFalse(SmbSecurityProvider().getAEADBlockCipher("AES/CCM/NoPadding") is JceAEADCipher)
    }

    private companion object {
        const val GCM = "AES/GCM/NoPadding"
    }
}
