package com.bekti.sift.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bekti.sift.R
import com.bekti.sift.SiftApplication
import com.bekti.sift.data.SmbServer
import com.bekti.sift.smb.SmbSource
import com.bekti.sift.smb.sourceError
import com.bekti.sift.source.SourceError
import com.bekti.sift.ui.browser.RequestLocalNetworkAccess
import com.bekti.sift.ui.browser.message
import com.bekti.sift.ui.components.ConfirmDialog
import com.bekti.sift.ui.components.FormDialog
import com.bekti.sift.ui.components.MenuItem
import com.bekti.sift.ui.components.TooltipIconButton
import java.util.UUID
import kotlinx.coroutines.launch

/** The network shares Sift knows, to add, edit, and delete. [onDeleted] closes a deleted share's screens. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharesScreen(servers: List<SmbServer>, onDeleted: (String) -> Unit, onBack: (() -> Unit)?) {
    val app = LocalContext.current.applicationContext as SiftApplication
    val scope = rememberCoroutineScope()
    // The share being edited: its id, NEW for a new one, or null when the form is closed.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.network_shares)) },
                navigationIcon = {
                    onBack?.let { TooltipIconButton(R.drawable.ic_arrow_back, stringResource(R.string.back), it) }
                },
                actions = {
                    TooltipIconButton(R.drawable.ic_add, stringResource(R.string.add_server), { editing = NEW })
                }
            )
        }
    ) { padding ->
        LazyColumn(contentPadding = padding) {
            if (servers.isEmpty()) {
                item(contentType = "empty") {
                    Text(
                        stringResource(R.string.shares_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)
                    )
                }
            }
            items(servers, key = { it.id }, contentType = { "share" }) { server ->
                ShareRow(server, onEdit = { editing = server.id }, onDelete = { deleting = server.id })
            }
        }
    }

    editing?.let { id ->
        ShareFormDialog(
            saved = servers.firstOrNull { it.id == id },
            onReplaced = onDeleted,
            onDismiss = { editing = null }
        )
    }
    deleting?.let { id ->
        val server = servers.firstOrNull { it.id == id } ?: return@let
        ConfirmDialog(
            title = stringResource(R.string.delete_server_title, server.name),
            text = stringResource(R.string.delete_server_text),
            confirmLabel = stringResource(R.string.delete),
            onConfirm = {
                scope.launch {
                    app.vault.deleteServer(id)
                    app.vault.removeBookmarks(SmbSource.location(id), below = true)
                    app.forgetServer(id)
                    onDeleted(id)
                }
            },
            onDismiss = { deleting = null }
        )
    }
}

private const val NEW = "new"

@Composable
private fun ShareRow(server: SmbServer, onEdit: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    ListItem(
        onClick = onEdit,
        onLongClick = { menu = true },
        onLongClickLabel = stringResource(R.string.more_options),
        supportingContent = {
            Text("${server.host}/${server.share}", maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_dns), contentDescription = null)
                }
            }
        },
        trailingContent = {
            Box {
                TooltipIconButton(R.drawable.ic_more_vert, stringResource(R.string.more_options), { menu = true })
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    val close = { menu = false }
                    MenuItem(R.string.edit, R.drawable.ic_edit, close, onClick = onEdit)
                    MenuItem(R.string.delete, R.drawable.ic_delete, close, onClick = onDelete)
                }
            }
        }
    ) {
        Text(server.name)
    }
}

private sealed interface TestState {
    data object Testing : TestState

    data object Passed : TestState

    data class Failed(val error: SourceError) : TestState
}

/**
 * The form for [saved], or for a new share when it is null. Pointing [saved] at another server or share makes
 * it a new share, with nothing kept from the old one; [onReplaced] then closes the old one's screens.
 */
@Composable
private fun ShareFormDialog(saved: SmbServer?, onReplaced: (String) -> Unit, onDismiss: () -> Unit) {
    val app = LocalContext.current.applicationContext as SiftApplication
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(saved?.name.orEmpty()) }
    var host by rememberSaveable { mutableStateOf(saved?.host.orEmpty()) }
    var port by rememberSaveable { mutableStateOf((saved?.port ?: SmbServer.DEFAULT_PORT).toString()) }
    var share by rememberSaveable { mutableStateOf(saved?.share.orEmpty()) }
    var folder by rememberSaveable { mutableStateOf(saved?.folder.orEmpty()) }
    var domain by rememberSaveable { mutableStateOf(saved?.domain.orEmpty()) }
    var user by rememberSaveable { mutableStateOf(saved?.user.orEmpty()) }
    // Not saveable on purpose, so the password never lands in the saved instance state.
    val passwordField = remember { TextFieldState() }
    val password = passwordField.text.toString()
    var requireEncryption by rememberSaveable { mutableStateOf(saved?.requireEncryption ?: true) }
    var test by remember { mutableStateOf<TestState?>(null) }
    var saving by remember { mutableStateOf(false) }
    // A blank port means the usual one; anything else must be a real port.
    val portNumber = port.trim().ifEmpty { SmbServer.DEFAULT_PORT.toString() }.toIntOrNull()?.takeIf { it in 1..65535 }
    val shareName = share.trim().trim('/', '\\')
    val complete = host.isNotBlank() && shareName.isNotEmpty() && portNumber != null
    RequestLocalNetworkAccess {}

    fun edited() = SmbServer(
        id = saved?.id.orEmpty(),
        name = name.trim().ifEmpty { shareName },
        host = host.trim(),
        port = portNumber ?: SmbServer.DEFAULT_PORT,
        share = shareName,
        folder = folder.trim(),
        domain = domain.trim(),
        user = user.trim(),
        requireEncryption = requireEncryption
    )

    // An empty password field keeps the saved password, but only for the server and user it was saved for.
    val passwordKeptFrom = saved?.takeIf { it.user.isNotEmpty() && edited().sameLoginAs(it) }

    suspend fun passwordToUse() =
        if (password.isEmpty() && passwordKeptFrom != null) app.vault.password(passwordKeptFrom.id) else password

    // A test result belongs to the details it tested, so an edit clears it.
    val details = edited() to password
    LaunchedEffect(details) { if (test != TestState.Testing) test = null }

    FormDialog(
        title = stringResource(if (saved == null) R.string.add_server else R.string.edit_server),
        confirmLabel = stringResource(R.string.save),
        confirmEnabled = complete && !saving,
        onConfirm = {
            // Once per tap, so a quick second tap can't save the share twice.
            if (saving) return@FormDialog
            saving = true
            scope.launch {
                val edited = edited()
                val server = if (saved != null && edited.sameShareAs(saved)) {
                    edited
                } else {
                    edited.copy(id = UUID.randomUUID().toString())
                }
                // A guest has no password.
                app.vault.saveServer(server, if (server.user.isEmpty()) "" else passwordToUse(), saved?.id ?: server.id)
                if (saved != null && saved.id != server.id) {
                    app.vault.removeBookmarks(SmbSource.location(saved.id), below = true)
                    app.forgetServer(saved.id)
                    onReplaced(saved.id)
                }
                app.forgetServer(server.id)
                onDismiss()
            }
        },
        onDismiss = onDismiss
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(R.string.server_name, name, hint = R.string.server_name_hint) { name = it }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(R.string.server_host, host, Modifier.weight(3f), KeyboardType.Uri) { host = it }
                Field(
                    R.string.server_port,
                    port,
                    Modifier.weight(1f),
                    KeyboardType.Number,
                    error = R.string.server_port_invalid.takeIf { portNumber == null }
                ) { port = it }
            }
            Field(R.string.server_share, share) { share = it }
            Field(R.string.server_folder, folder, hint = R.string.server_folder_hint) { folder = it }
            Field(R.string.server_domain, domain) { domain = it }
            Field(R.string.server_user, user, hint = R.string.server_user_hint) { user = it }
            OutlinedSecureTextField(
                state = passwordField,
                label = { Text(stringResource(R.string.server_password)) },
                placeholder = if (passwordKeptFrom != null) {
                    { Text(stringResource(R.string.server_password_saved)) }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth()
            )
            SwitchRow(
                stringResource(R.string.require_encryption),
                stringResource(R.string.require_encryption_summary),
                requireEncryption
            ) { requireEncryption = it }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedButton(
                    enabled = complete && test != TestState.Testing,
                    onClick = {
                        test = TestState.Testing
                        scope.launch {
                            val tested = details
                            val result = runCatching { app.smbConnections.test(edited(), passwordToUse()) }
                                .fold({ TestState.Passed }, { TestState.Failed(sourceError(it)) })
                            // Details edited meanwhile were not what was tested.
                            test = if (edited() to passwordField.text.toString() == tested) result else null
                        }
                    }
                ) { Text(stringResource(R.string.test_connection)) }
                when (val result = test) {
                    TestState.Testing -> Text(stringResource(R.string.testing))

                    TestState.Passed -> Text(
                        stringResource(R.string.test_passed),
                        color = MaterialTheme.colorScheme.primary
                    )

                    is TestState.Failed -> Text(
                        stringResource(result.error.message),
                        color = MaterialTheme.colorScheme.error
                    )

                    null -> {}
                }
            }
        }
    }
}

@Composable
private fun Field(
    label: Int,
    value: String,
    modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text,
    hint: Int? = null,
    error: Int? = null,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        supportingText = (error ?: hint)?.let { { Text(stringResource(it)) } },
        isError = error != null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = modifier.fillMaxWidth()
    )
}
