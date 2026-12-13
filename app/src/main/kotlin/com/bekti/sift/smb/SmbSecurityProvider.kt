package com.bekti.sift.smb

import com.hierynomus.security.AEADBlockCipher
import com.hierynomus.security.SecurityProvider
import com.hierynomus.security.bc.BCSecurityProvider
import com.hierynomus.security.jce.JceSecurityProvider

/**
 * The cryptography smbj uses. SMB 3.1.1 encryption, AES-GCM, comes from Android's own provider, which uses the
 * CPU's AES instructions and decrypts about ten times faster than BouncyCastle. BouncyCastle serves the rest,
 * which Android lacks: MD4, RC4 and DES for NTLM logins, and AES-CCM for SMB 3.0 encryption.
 */
class SmbSecurityProvider(private val fallback: SecurityProvider = BCSecurityProvider()) :
    SecurityProvider by fallback {
    private val platform = JceSecurityProvider()

    override fun getAEADBlockCipher(name: String): AEADBlockCipher =
        if (name == AES_GCM) platform.getAEADBlockCipher(name) else fallback.getAEADBlockCipher(name)

    private companion object {
        const val AES_GCM = "AES/GCM/NoPadding"
    }
}
