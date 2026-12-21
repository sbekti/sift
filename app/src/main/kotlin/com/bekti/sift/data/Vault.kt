package com.bekti.sift.data

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import com.bekti.sift.diag.Logger
import com.bekti.sift.source.Location
import com.bekti.sift.source.SortOrder
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** The single source of truth for saved data, with server passwords encrypted in a [SecretStore]. */
class Vault(context: Context) {
    private val store: DataStore<AppData> = DataStoreFactory.create(
        serializer = AppDataSerializer,
        // Starting over beats failing on every launch. The unreadable file is kept for a look later.
        corruptionHandler = ReplaceFileCorruptionHandler { failure ->
            val kept = runCatching {
                context.dataStoreFile(APP_DATA).copyTo(context.dataStoreFile(UNREADABLE_APP_DATA), overwrite = true)
            }
            Logger("data").warn(
                "app data unreadable (${failure.cause?.javaClass?.simpleName}), starting over, copy kept=${kept.isSuccess}"
            )
            AppData()
        },
        produceFile = { context.dataStoreFile(APP_DATA) }
    )

    private val secrets = SecretStore(context)

    val settings: Flow<Settings> = store.data.map { it.settings }.distinctUntilChanged()
    val servers: Flow<List<SmbServer>> = store.data.map { it.servers }.distinctUntilChanged()
    val sort: Flow<SortOrder> = settings.map { it.sort }.distinctUntilChanged()
    val bookmarks: Flow<List<Bookmark>> = store.data.map { it.bookmarks }.distinctUntilChanged()

    suspend fun updateSettings(change: (Settings) -> Settings) {
        store.updateData { it.copy(settings = change(it.settings)) }
    }

    suspend fun server(id: String): SmbServer? = servers.first().firstOrNull { it.id == id }

    /** Saves [server] with [password], empty for none, in place of the share [replaces] or of its own id. */
    suspend fun saveServer(server: SmbServer, password: String, replaces: String = server.id) {
        withContext(Dispatchers.IO) {
            if (password.isEmpty()) {
                secrets.delete(passwordName(server.id))
            } else {
                secrets.put(passwordName(server.id), password.toByteArray())
            }
            if (replaces != server.id) secrets.delete(passwordName(replaces))
        }
        store.updateData { data ->
            val servers = if (data.servers.any { it.id == replaces }) {
                data.servers.map { if (it.id == replaces) server else it }
            } else {
                data.servers + server
            }
            data.copy(servers = servers)
        }
    }

    suspend fun deleteServer(id: String) {
        store.updateData { data -> data.copy(servers = data.servers.filterNot { it.id == id }) }
        withContext(Dispatchers.IO) { secrets.delete(passwordName(id)) }
    }

    suspend fun addBookmark(bookmark: Bookmark) {
        store.updateData { data ->
            val saved = data.bookmarks.any { it.location == bookmark.location }
            if (saved) data else data.copy(bookmarks = data.bookmarks + bookmark)
        }
    }

    /** Removes the bookmarks of [location], or with [below] also those of every folder under it. */
    suspend fun removeBookmarks(location: Location, below: Boolean = false) {
        store.updateData { data ->
            data.copy(
                bookmarks = data.bookmarks.filterNot {
                    it.location == location ||
                        (below && it.location.source == location.source && it.location.path.startsWith(location.path))
                }
            )
        }
    }

    suspend fun password(serverId: String): String = withContext(Dispatchers.IO) {
        secrets.get(passwordName(serverId))?.decodeToString().orEmpty()
    }

    private fun passwordName(serverId: String) = "server-$serverId"
}

private val json = Json {
    ignoreUnknownKeys = true
    // A value this version doesn't know, as from a newer version, reads as the default rather than failing.
    coerceInputValues = true
}

internal object AppDataSerializer : Serializer<AppData> {
    override val defaultValue = AppData()

    override suspend fun readFrom(input: InputStream): AppData = try {
        json.decodeFromString(AppData.serializer(), input.readBytes().decodeToString())
    } catch (failure: SerializationException) {
        throw CorruptionException("Unreadable app data", failure)
    }

    override suspend fun writeTo(t: AppData, output: OutputStream) {
        output.write(json.encodeToString(AppData.serializer(), t).encodeToByteArray())
    }
}

private const val APP_DATA = "app-data.json"
private const val UNREADABLE_APP_DATA = "app-data.unreadable.json"
