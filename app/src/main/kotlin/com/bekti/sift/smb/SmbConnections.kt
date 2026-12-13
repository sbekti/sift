package com.bekti.sift.smb

import com.bekti.sift.data.SmbServer
import com.bekti.sift.data.Vault
import com.bekti.sift.diag.Logger
import com.bekti.sift.source.SourceError
import com.bekti.sift.source.SourceException
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * One logged-in share per server, kept open and shared by every request to it. A request that finds
 * the connection gone, as after a Wi-Fi or VPN change, connects again and retries once.
 */
class SmbConnections(private val vault: Vault) {
    private val log = Logger("smb")
    private val client = SMBClient(
        SmbConfig.builder()
            .withSecurityProvider(SmbSecurityProvider())
            // Encrypt whenever the server can. A server set to require encryption refuses clients that don't.
            .withEncryptData(true)
            .withTimeout(CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
            .withSoTimeout(READ_TIMEOUT_S, TimeUnit.SECONDS)
            .build()
    )
    private val shares = ConcurrentHashMap<String, DiskShare>()

    // One per server, so logging in to a slow or unreachable server holds up only the requests to it.
    private val logins = ConcurrentHashMap<String, Mutex>()

    /** Runs [block] on [serverId]'s share, on the IO dispatcher. */
    suspend fun <T> withShare(serverId: String, block: suspend (DiskShare) -> T): T = withContext(Dispatchers.IO) {
        val share = share(serverId)
        try {
            block(share)
        } catch (failure: Exception) {
            // Only a connection that is really gone is worth a new one. Closing a live one would break
            // every other request using it.
            if (share.isConnected && !isSessionExpired(failure)) throw failure
            log.info("connection to $serverId lost (${failure.javaClass.simpleName}), connecting again")
            // Only this share: another request may already have put a new one in its place.
            if (shares.remove(serverId, share)) logOff(serverId, share)
            block(share(serverId))
        }
    }

    /**
     * Logs in to [server] with [password], opens its share, and checks its start folder, to check the settings
     * before saving them.
     */
    suspend fun test(server: SmbServer, password: String) = withContext(Dispatchers.IO) {
        val share = open(server, password)
        try {
            val folder = server.folder.trim('/', '\\')
            if (folder.isNotEmpty() && !share.folderExists(folder)) throw SourceException(SourceError.FolderNotFound)
        } finally {
            logOff(server.id, share)
        }
    }

    /** Drops the open share of [serverId], after its settings changed or it was deleted. */
    suspend fun forget(serverId: String) {
        shares.remove(serverId)?.let { logOff(serverId, it) }
    }

    // Ends the login session, which also closes its share.
    private suspend fun logOff(serverId: String, share: DiskShare) {
        try {
            withContext(Dispatchers.IO) { share.treeConnect.session.close() }
        } catch (failure: Exception) {
            log.info("closing $serverId: ${failure.javaClass.simpleName}")
        }
    }

    private suspend fun share(serverId: String): DiskShare {
        shares[serverId]?.takeIf { it.isConnected }?.let { return it }
        return logins.getOrPut(serverId) { Mutex() }.withLock {
            shares[serverId]?.takeIf { it.isConnected }?.let { return@withLock it }
            val server = vault.server(serverId) ?: throw SourceException(SourceError.ShareNotFound)
            open(server, vault.password(serverId)).also { shares[serverId] = it }
        }
    }

    private fun open(server: SmbServer, password: String): DiskShare {
        val session = client.connect(server.host, server.port).authenticate(login(server, password))
        try {
            if (server.requireEncryption && !session.shouldEncryptData()) {
                throw SourceException(SourceError.EncryptionUnavailable)
            }
            return session.connectShare(server.share) as? DiskShare
                ?: throw SourceException(SourceError.ShareNotFound)
        } catch (failure: Exception) {
            // Nothing else uses this session yet, so it ends here rather than staying logged in.
            runCatching { session.close() }
            throw failure
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_S = 15L
        const val READ_TIMEOUT_S = 30L
    }
}

/** Logs in as [SmbServer.user], which may also be written DOMAIN\user, or as a guest without one. */
internal fun login(server: SmbServer, password: String): AuthenticationContext {
    val (domain, user) = splitUser(server.domain, server.user)
    return if (user.isEmpty()) {
        AuthenticationContext.guest()
    } else {
        AuthenticationContext(
            user,
            password.toCharArray(),
            domain
        )
    }
}

/** A user typed as DOMAIN\user names its own domain, which wins over the separate domain field. */
internal fun splitUser(domain: String, user: String): Pair<String, String> {
    val trimmed = user.trim()
    val slash = trimmed.indexOf('\\')
    return if (slash >= 0) trimmed.substring(0, slash) to trimmed.substring(slash + 1) else domain.trim() to trimmed
}
