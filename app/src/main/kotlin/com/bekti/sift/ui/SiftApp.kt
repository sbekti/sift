package com.bekti.sift.ui

import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.MediaStore
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.bekti.sift.R
import com.bekti.sift.SiftApplication
import com.bekti.sift.smb.SmbSource
import com.bekti.sift.smb.folderPath
import com.bekti.sift.source.DeviceVolume
import com.bekti.sift.source.Location
import com.bekti.sift.source.deviceVolumes
import com.bekti.sift.ui.browser.BrowserScreen
import com.bekti.sift.ui.browser.SourceEntry
import com.bekti.sift.ui.settings.AboutScreen
import com.bekti.sift.ui.settings.SettingsCategory
import com.bekti.sift.ui.settings.SettingsPlaceholder
import com.bekti.sift.ui.settings.SettingsScreen
import com.bekti.sift.ui.settings.SharesScreen
import com.bekti.sift.ui.settings.SlideshowScreen
import com.bekti.sift.ui.settings.ThumbnailsScreen
import com.bekti.sift.ui.viewer.ViewerScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data class BrowseRoute(val location: Location) : NavKey

@Serializable
data class ViewerRoute(val location: Location, val subfolders: Boolean, val uri: String) : NavKey

@Serializable
data object SettingsRoute : NavKey

@Serializable
data class SettingsDetailRoute(val category: SettingsCategory) : NavKey

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun SiftApp() {
    val context = LocalContext.current
    val app = context.applicationContext as SiftApplication
    val vault = app.vault
    val settings by vault.settings.collectAsStateWithLifecycle(null)
    val servers by vault.servers.collectAsStateWithLifecycle(emptyList())
    val bookmarks by vault.bookmarks.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    val volumes = rememberDeviceVolumes()
    val sources = remember(volumes, servers) {
        volumes.map {
            SourceEntry(
                it.location,
                it.label,
                if (it.removable) R.drawable.ic_sd_card else R.drawable.ic_smartphone,
                false
            )
        } +
            servers.map {
                SourceEntry(SmbSource.location(it.id, folderPath(it.folder)), it.name, R.drawable.ic_dns, true)
            }
    }
    // Where Include subfolders was turned on, kept as source and path. It stays on in
    // that folder and below, and turns itself off when browsing leaves that part of the tree.
    var subfoldersSource by rememberSaveable { mutableStateOf<String?>(null) }
    var subfoldersPath by rememberSaveable { mutableStateOf("") }
    fun includesSubfolders(location: Location) =
        location.source == subfoldersSource && location.path.startsWith(subfoldersPath)

    // The photo the viewer showed last, so the grid can bring it into view when the viewer closes.
    var lastViewed by rememberSaveable { mutableStateOf<String?>(null) }
    // Internal storage is always there in practice. The fallback only covers a moment when it isn't mounted.
    val start = volumes.firstOrNull()?.location ?: Location("device:${MediaStore.VOLUME_EXTERNAL_PRIMARY}")
    val backStack = rememberNavBackStack(BrowseRoute(start))

    // Folders gone back from, most recent last, for going forward again as in a browser.
    val forward = rememberNavBackStack()

    // The first folder always stays, so Back from it leaves the app.
    fun pop() {
        if (backStack.size == 1) return
        val top = backStack.removeAt(backStack.lastIndex)
        if (top is BrowseRoute && backStack.last() is BrowseRoute) forward.add(top)
    }

    fun goForward() {
        forward.removeLastOrNull()?.let(backStack::add)
    }

    // Settings shows its category list and the chosen page side by side when the window is wide enough.
    val windowInfo = currentWindowAdaptiveInfoV2()
    val directive = remember(windowInfo) {
        calculatePaneScaffoldDirective(windowInfo).copy(horizontalPartitionSpacerSize = 0.dp)
    }
    val twoPane = directive.maxHorizontalPartitions > 1
    val listDetail = rememberListDetailSceneStrategy<NavKey>(directive = directive)

    fun openSettings() {
        backStack.add(SettingsRoute)
        if (twoPane) backStack.add(SettingsDetailRoute(SettingsCategory.entries.first()))
    }

    fun openCategory(category: SettingsCategory) {
        if (backStack.lastOrNull() is SettingsDetailRoute) {
            backStack[backStack.lastIndex] = SettingsDetailRoute(category)
        } else {
            backStack.add(SettingsDetailRoute(category))
        }
    }

    /** The back arrow. Side by side, the category list and its page are one screen, so it leaves both. */
    fun back() {
        if (twoPane && backStack.lastOrNull() is SettingsDetailRoute) pop()
        pop()
    }

    /** Goes back to [location] if it is on the way here, so Back keeps working as expected, or else forward to it. */
    fun open(location: Location) {
        forward.clear()
        val index = backStack.indexOfLast { it == BrowseRoute(location) }
        if (index >= 0) {
            while (backStack.size > index + 1) backStack.removeAt(backStack.lastIndex)
        } else {
            backStack.add(BrowseRoute(location))
        }
    }

    /** After a share is deleted, its screens close. Settings, where it was deleted, stays. */
    fun closeServer(id: String) {
        val source = SmbSource.location(id).source
        backStack.removeAll {
            (it as? BrowseRoute)?.location?.source == source ||
                (it as? ViewerRoute)?.location?.source == source
        }
        forward.removeAll { (it as? BrowseRoute)?.location?.source == source }
        if (backStack.none { it is BrowseRoute }) backStack.add(0, BrowseRoute(start))
    }

    val top = (backStack.lastOrNull() as? BrowseRoute)?.location
    LaunchedEffect(top) {
        if (top != null && !includesSubfolders(top)) subfoldersSource = null
    }

    // Wait for the saved tile size, so the grid doesn't jump from the default.
    val current = settings ?: return

    NavDisplay(
        backStack = backStack,
        // Screens change at once, without sliding. The predictive back gesture keeps its preview.
        transitionSpec = { INSTANT },
        popTransitionSpec = { INSTANT },
        onBack = ::pop,
        sceneStrategies = listOf(listDetail),
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator()
        ),
        entryProvider = entryProvider {
            entry<BrowseRoute> { route ->
                BrowserScreen(
                    location = route.location,
                    sources = sources,
                    bookmarks = bookmarks,
                    onBookmark = { bookmark, on ->
                        scope.launch {
                            if (on) vault.addBookmark(bookmark) else vault.removeBookmarks(bookmark.location)
                        }
                    },
                    tileSize = current.tileSize,
                    sort = current.sort,
                    onSort = { sort ->
                        // A new order starts at the top, not at the photo viewed last.
                        lastViewed = null
                        scope.launch { vault.updateSettings { it.copy(sort = sort) } }
                    },
                    sharpen = current.sharpen,
                    subfolders = includesSubfolders(route.location),
                    onSubfolders = { on ->
                        subfoldersSource = if (on) route.location.source else null
                        subfoldersPath = route.location.path
                    },
                    onTileSize = { size -> scope.launch { vault.updateSettings { it.copy(tileSize = size) } } },
                    onOpen = ::open,
                    onOpenMedia = { media ->
                        backStack.add(ViewerRoute(route.location, includesSubfolders(route.location), media.uri))
                    },
                    lastViewed = lastViewed,
                    onOpenSource = { location ->
                        forward.clear()
                        backStack.clear()
                        backStack.add(BrowseRoute(location))
                    },
                    onBack = ::pop.takeIf { backStack.getOrNull(backStack.lastIndex - 1) is BrowseRoute },
                    onForward = ::goForward.takeIf { forward.isNotEmpty() },
                    sidebarHidden = current.sidebarHidden,
                    onSidebarHidden = { hidden ->
                        scope.launch { vault.updateSettings { it.copy(sidebarHidden = hidden) } }
                    },
                    onSettings = ::openSettings
                )
            }
            entry<ViewerRoute> { route ->
                ViewerScreen(
                    location = route.location,
                    subfolders = route.subfolders,
                    startUri = route.uri,
                    slideSeconds = current.slideSeconds,
                    shuffle = current.shuffle,
                    onShowing = { lastViewed = it },
                    onClose = ::pop
                )
            }
            entry<SettingsRoute>(
                metadata = ListDetailSceneStrategy.listPane(detailPlaceholder = { SettingsPlaceholder() })
            ) {
                SettingsScreen(
                    selected = (backStack.lastOrNull() as? SettingsDetailRoute)?.category?.takeIf { twoPane },
                    onSelect = ::openCategory,
                    onBack = ::back
                )
            }
            entry<SettingsDetailRoute>(metadata = ListDetailSceneStrategy.detailPane()) { route ->
                // Pages show a back arrow only when they fill the window.
                val onBack = if (twoPane) null else ::back
                when (route.category) {
                    SettingsCategory.NetworkShares -> SharesScreen(servers, onDeleted = ::closeServer, onBack = onBack)

                    SettingsCategory.Thumbnails -> ThumbnailsScreen(
                        settings = current,
                        onSettings = { change -> scope.launch { vault.updateSettings(change) } },
                        onBack = onBack
                    )

                    SettingsCategory.Slideshow -> SlideshowScreen(
                        settings = current,
                        onSettings = { change -> scope.launch { vault.updateSettings(change) } },
                        onBack = onBack
                    )

                    SettingsCategory.About -> AboutScreen(onBack)
                }
            }
        }
    )
}

private val INSTANT = EnterTransition.None togetherWith ExitTransition.None

/** The device's volumes, read again whenever a card or drive is added, removed, or changes state. */
@Composable
private fun rememberDeviceVolumes(): List<DeviceVolume> {
    val context = LocalContext.current
    var volumes by remember { mutableStateOf(deviceVolumes(context)) }
    DisposableEffect(context) {
        val storage = context.getSystemService(StorageManager::class.java)
        val callback = object : StorageManager.StorageVolumeCallback() {
            override fun onStateChanged(volume: StorageVolume) {
                volumes = deviceVolumes(context)
            }
        }
        storage.registerStorageVolumeCallback(context.mainExecutor, callback)
        onDispose { storage.unregisterStorageVolumeCallback(callback) }
    }
    return volumes
}
