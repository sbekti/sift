package com.bekti.sift.ui.browser

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.window.core.layout.WindowSizeClass
import com.bekti.sift.R
import com.bekti.sift.SiftApplication
import com.bekti.sift.data.Bookmark
import com.bekti.sift.data.Settings
import com.bekti.sift.smb.SmbSource
import com.bekti.sift.source.Listing
import com.bekti.sift.source.Location
import com.bekti.sift.source.Media
import com.bekti.sift.source.SortBy
import com.bekti.sift.source.SortOrder
import com.bekti.sift.source.SourceError
import com.bekti.sift.ui.components.MenuItem
import com.bekti.sift.ui.components.TooltipIconButton
import java.text.NumberFormat
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

/**
 * A folder of photos and videos, with the sources sidebar. The sidebar stays open on wide windows
 * and slides in from the menu button on narrow ones.
 */
@Composable
fun BrowserScreen(
    location: Location,
    sources: List<SourceEntry>,
    bookmarks: List<Bookmark>,
    onBookmark: (Bookmark, Boolean) -> Unit,
    tileSize: Int,
    onTileSize: (Int) -> Unit,
    sort: SortOrder,
    onSort: (SortOrder) -> Unit,
    sharpen: Boolean,
    subfolders: Boolean,
    onSubfolders: (Boolean) -> Unit,
    onOpen: (Location) -> Unit,
    onOpenMedia: (Media) -> Unit,
    lastViewed: String?,
    onOpenSource: (Location) -> Unit,
    onBack: (() -> Unit)?,
    onForward: (() -> Unit)?,
    sidebarHidden: Boolean,
    onSidebarHidden: (Boolean) -> Unit,
    onSettings: () -> Unit
) {
    val wide = currentWindowAdaptiveInfoV2().windowSizeClass
        .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
    // Opening the folder already shown takes its grid back to the top instead, as reselecting a destination does.
    val toTop = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    val openSource: (Location) -> Unit = { if (it == location) toTop.tryEmit(Unit) else onOpenSource(it) }
    val folder: @Composable (menu: SidebarButton?) -> Unit = { menu ->
        Folder(
            location = location,
            sources = sources,
            bookmarked = bookmarks.any { it.location == location },
            onBookmark = onBookmark,
            tileSize = tileSize,
            onTileSize = onTileSize,
            sort = sort,
            onSort = onSort,
            sharpen = sharpen,
            subfolders = subfolders,
            onSubfolders = onSubfolders,
            onOpen = onOpen,
            onOpenMedia = onOpenMedia,
            lastViewed = lastViewed,
            menu = menu,
            onBack = onBack,
            onForward = onForward,
            onSettings = onSettings,
            toTop = toTop
        )
    }

    if (wide) {
        // Beside the grid, as a permanent drawer is, but it can slide away to give the grid the whole width.
        Row(Modifier.fillMaxSize()) {
            AnimatedVisibility(!sidebarHidden, enter = expandHorizontally(), exit = shrinkHorizontally()) {
                PermanentDrawerSheet { SidebarContent(sources, bookmarks, location, openSource) }
            }
            Box(Modifier.weight(1f)) {
                val label = if (sidebarHidden) R.string.show_sidebar else R.string.hide_sidebar
                folder(SidebarButton(label) { onSidebarHidden(!sidebarHidden) })
            }
        }
    } else {
        val drawer = rememberDrawerState(DrawerValue.Closed)
        val scope = rememberCoroutineScope()
        ModalNavigationDrawer(
            drawerState = drawer,
            drawerContent = {
                ModalDrawerSheet(drawerState = drawer) {
                    SidebarContent(sources, bookmarks, location) {
                        scope.launch { drawer.close() }
                        openSource(it)
                    }
                }
            }
        ) {
            folder(SidebarButton(R.string.open_sidebar) { scope.launch { drawer.open() } })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Folder(
    location: Location,
    sources: List<SourceEntry>,
    bookmarked: Boolean,
    onBookmark: (Bookmark, Boolean) -> Unit,
    tileSize: Int,
    onTileSize: (Int) -> Unit,
    sort: SortOrder,
    onSort: (SortOrder) -> Unit,
    sharpen: Boolean,
    subfolders: Boolean,
    onSubfolders: (Boolean) -> Unit,
    onOpen: (Location) -> Unit,
    onOpenMedia: (Media) -> Unit,
    lastViewed: String?,
    menu: SidebarButton?,
    onBack: (() -> Unit)?,
    onForward: (() -> Unit)?,
    onSettings: () -> Unit,
    toTop: MutableSharedFlow<Unit>
) {
    val rootLabel = sources.firstOrNull { it.root.source == location.source }?.label.orEmpty()
    val title = location.path.trimEnd('/').substringAfterLast('/').ifEmpty { rootLabel }
    // The tile size follows the slider and pinches at once, and is saved when they end.
    val range = Settings.MIN_TILE_SIZE.toFloat()..Settings.MAX_TILE_SIZE.toFloat()
    val size = remember(tileSize) { SliderState(tileSize.toFloat(), 0, range) }
    val grid: @Composable (Listing, PaddingValues) -> Unit = { listing, padding ->
        MediaGrid(
            listing = listing,
            tileSize = size.value,
            contentPadding = padding,
            onOpenFolder = { onOpen(it.location) },
            onOpenMedia = onOpenMedia,
            lastViewed = lastViewed,
            sharpen = sharpen,
            sortBy = sort.by,
            onZoom = { size.value = (size.value * it).coerceIn(range) },
            onZoomEnd = { onTileSize(size.value.roundToInt()) },
            scrollToTop = toTop
        )
    }

    Scaffold(
        topBar = {
            // Opaque, so the grid scrolls under it rather than showing through the breadcrumbs.
            Surface {
                Column {
                    TopAppBar(
                        title = { Text(title, maxLines = 1) },
                        subtitle = { if (subfolders) Text(stringResource(R.string.including_subfolders)) },
                        navigationIcon = {
                            if (menu != null) {
                                TooltipIconButton(R.drawable.ic_menu, stringResource(menu.label), menu.onClick)
                            }
                        },
                        actions = {
                            SortButton(sort, onSort)
                            ViewButton(
                                size,
                                onSizeDone = { onTileSize(size.value.roundToInt()) },
                                subfolders = subfolders,
                                // Not at a source's top, so one tap can't scan a whole share or device.
                                canIncludeSubfolders = location.path.isNotEmpty(),
                                onSubfolders = onSubfolders
                            )
                            OverflowMenu(
                                bookmarked = bookmarked,
                                onBookmark = { onBookmark(Bookmark(location, title), !bookmarked) },
                                onSettings = onSettings
                            )
                        }
                    )
                    Breadcrumbs(
                        rootLabel,
                        location,
                        onOpen = { if (it == location) toTop.tryEmit(Unit) else onOpen(it) },
                        Modifier.padding(horizontal = 8.dp)
                    )
                }
            }
        }
    ) { padding ->
        // Holds focus until the first arrow key moves it into the grid, so the keys below work from the start.
        val focus = remember { FocusRequester() }
        val focusManager = LocalFocusManager.current
        var holdsFocus by remember { mutableStateOf(false) }

        fun resize(step: Float): Boolean {
            size.value = (size.value + step).coerceIn(range)
            onTileSize(size.value.roundToInt())
            return true
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
        Box(
            Modifier
                .focusRequester(focus)
                .onFocusChanged { holdsFocus = it.isFocused }
                .focusable()
                .onKeyEvent { event ->
                    event.type == KeyEventType.KeyDown &&
                        when (event.key) {
                            Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight ->
                                holdsFocus && focusManager.moveFocus(FocusDirection.Enter)

                            Key.Backspace ->
                                event.nativeKeyEvent.repeatCount == 0 && location.parent?.also(onOpen) != null

                            Key.Equals, Key.Plus, Key.NumPadAdd -> resize(TILE_STEP)

                            Key.Minus, Key.NumPadSubtract -> resize(-TILE_STEP)

                            else -> false
                        }
                }
        ) {
            HistorySwipe(onBack, onForward) {
                // The two views have their own listings, and each starts at its top.
                key(subfolders) {
                    if (location.source.startsWith(SmbSource.PREFIX)) {
                        NetworkFolder(location, subfolders, padding, grid)
                    } else {
                        DeviceFolder(location, subfolders, padding, grid)
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceFolder(
    location: Location,
    subfolders: Boolean,
    padding: PaddingValues,
    grid: @Composable (Listing, PaddingValues) -> Unit
) {
    val access = rememberMediaAccess()
    if (access.access == MediaAccess.None) {
        AccessPrompt(access, Modifier.padding(padding))
        return
    }
    val app = LocalContext.current.applicationContext as SiftApplication
    val viewModel = viewModel(key = "$subfolders") {
        FolderViewModel(app.deviceSource, location, subfolders, app.vault.sort, access = access.access)
    }
    LaunchedEffect(access.access) { viewModel.onAccessChanged(access.access) }
    // A new selection is the same kind of access, so it lists the folder again by itself.
    LaunchedEffect(access.reselections) { if (access.reselections > 0) viewModel.retry() }
    val state by viewModel.state.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        val selectedOnly = access.access == MediaAccess.Selected
        if (selectedOnly) {
            ListItem(
                trailingContent = { TextButton(onClick = access.request) { Text(stringResource(R.string.change)) } },
                modifier = Modifier.padding(top = padding.calculateTopPadding())
            ) {
                Text(stringResource(R.string.selected_only))
            }
        }
        FolderBody(
            state = state,
            padding = if (selectedOnly) PaddingValues(bottom = padding.calculateBottomPadding()) else padding,
            onRetry = viewModel::retry,
            grid = grid
        )
    }
}

@Composable
private fun NetworkFolder(
    location: Location,
    subfolders: Boolean,
    padding: PaddingValues,
    grid: @Composable (Listing, PaddingValues) -> Unit
) {
    val app = LocalContext.current.applicationContext as SiftApplication
    val viewModel =
        viewModel(key = "$subfolders") {
            FolderViewModel(app.smbSource, location, subfolders, app.vault.sort, dates = app.takenDates)
        }
    RequestLocalNetworkAccess(onResult = viewModel::retry)
    val state by viewModel.state.collectAsStateWithLifecycle()
    FolderBody(state, padding, viewModel::retry, grid)
}

/** The folder's photos, or what went wrong with a way to try again. */
@Composable
private fun FolderBody(
    state: FolderState,
    padding: PaddingValues,
    onRetry: () -> Unit,
    grid: @Composable (Listing, PaddingValues) -> Unit
) {
    when (state) {
        FolderState.Loading -> Box(Modifier.fillMaxSize().padding(padding)) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        is FolderState.Failed -> Column(
            Modifier.fillMaxSize().padding(padding).padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val context = LocalContext.current
            // A refused local network permission looks like an unreachable server, so say which it is.
            val needsAccess = state.error == SourceError.Unreachable && lacksLocalNetworkAccess(context)
            Text(
                stringResource(if (needsAccess) R.string.error_local_network else state.error.message),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (needsAccess) {
                    OutlinedButton(onClick = { openAppSettings(context) }) {
                        Text(stringResource(R.string.open_settings))
                    }
                }
                Button(onClick = onRetry) { Text(stringResource(R.string.try_again)) }
            }
        }

        is FolderState.Loaded -> if (state.listing.isEmpty && state.listing.complete) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.nothing_here),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Box(Modifier.fillMaxSize()) {
                // A new order starts the grid at its top.
                key(state.order) { grid(state.listing, padding) }
                ScanBadge(
                    state.listing,
                    state.dating,
                    Modifier.align(Alignment.BottomCenter).padding(bottom = padding.calculateBottomPadding() + 16.dp)
                )
            }
        }
    }
}

/**
 * Shown over the grid while dates taken are read before sorting by them, and over the grid of a subfolder scan:
 * while it goes on, how many photos and videos were found so far, and after it, how many subfolders couldn't
 * be read, if any.
 */
@Composable
private fun ScanBadge(listing: Listing, dating: Progress?, modifier: Modifier) {
    val count = NumberFormat.getIntegerInstance()
    val text = when {
        dating != null -> stringResource(R.string.reading_dates, count.format(dating.done), count.format(dating.total))

        !listing.complete -> pluralStringResource(
            R.plurals.scanning,
            listing.media.size,
            count.format(listing.media.size)
        )

        listing.unreadable > 0 -> pluralStringResource(
            R.plurals.unreadable_folders,
            listing.unreadable,
            count.format(listing.unreadable)
        )

        else -> return
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        shadowElevation = 3.dp,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            if (!listing.complete || dating != null) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** What to tell the person, and what they can do. */
val SourceError.message
    get() = when (this) {
        SourceError.WrongLogin -> R.string.error_login
        SourceError.ShareNotFound -> R.string.error_share
        SourceError.FolderNotFound -> R.string.error_folder
        SourceError.AccessDenied -> R.string.error_access
        SourceError.EncryptionUnavailable -> R.string.error_encryption
        SourceError.Unreachable -> R.string.error_unreachable
        SourceError.Unknown -> R.string.error_unknown
    }

@Composable
private fun AccessPrompt(access: MediaAccessState, modifier: Modifier) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            stringResource(R.string.access_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Text(
            stringResource(if (access.deniedForGood) R.string.access_in_settings else R.string.access_reason),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Button(onClick = access.request) {
            Text(stringResource(if (access.deniedForGood) R.string.open_settings else R.string.allow_access))
        }
    }
}

/** The menu button at the start of the top bar, which opens, hides, or shows the sidebar. */
private class SidebarButton(@StringRes val label: Int, val onClick: () -> Unit)

/** How much + and - change the tile size, in dp. */
private const val TILE_STEP = 16f

/**
 * What the grid shows: its thumbnail size, as a slider and an alternative to pinching the grid, and whether it
 * includes the photos in subfolders.
 */
@Composable
private fun ViewButton(
    size: SliderState,
    onSizeDone: () -> Unit,
    subfolders: Boolean,
    canIncludeSubfolders: Boolean,
    onSubfolders: (Boolean) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val label = stringResource(R.string.thumbnail_size)
    Box {
        TooltipIconButton(R.drawable.ic_grid_view, stringResource(R.string.view), { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Column(Modifier.width(320.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                // Small and large icons at the ends show which way is bigger, as Material advises for sliders.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(painterResource(R.drawable.ic_image), null, Modifier.size(16.dp))
                    Slider(
                        state = size,
                        onValueChange = { size.value = it },
                        onValueChangeFinished = onSizeDone,
                        modifier = Modifier.weight(1f).semantics { contentDescription = label }
                    )
                    Icon(painterResource(R.drawable.ic_image), null, Modifier.size(28.dp))
                }
            }
            HorizontalDivider()
            MenuItem(
                R.string.include_subfolders,
                R.drawable.ic_folder,
                close = { open = false },
                enabled = canIncludeSubfolders,
                checked = subfolders
            ) { onSubfolders(!subfolders) }
        }
    }
}

@Composable
private fun OverflowMenu(bookmarked: Boolean, onBookmark: () -> Unit, onSettings: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TooltipIconButton(R.drawable.ic_more_vert, stringResource(R.string.more_options), { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val close = { open = false }
            if (bookmarked) {
                MenuItem(R.string.remove_bookmark, R.drawable.ic_bookmark_remove, close, onClick = onBookmark)
            } else {
                MenuItem(R.string.add_bookmark, R.drawable.ic_bookmark_add, close, onClick = onBookmark)
            }
            HorizontalDivider()
            MenuItem(R.string.settings, R.drawable.ic_settings, close, onClick = onSettings)
        }
    }
}

/** The order of photos and videos: what they are ordered by, and which way. */
@Composable
private fun SortButton(sort: SortOrder, onSort: (SortOrder) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TooltipIconButton(R.drawable.ic_sort, stringResource(R.string.sort), { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (by in SortBy.entries) {
                Choice(by.label, selected = sort.by == by) {
                    open = false
                    onSort(sort.copy(by = by))
                }
            }
            HorizontalDivider()
            Choice(sort.by.descendingLabel, selected = sort.descending) {
                open = false
                onSort(sort.copy(descending = !sort.descending))
            }
        }
    }
}

@Composable
private fun Choice(@StringRes label: Int, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        trailingIcon = if (selected) {
            { Icon(painterResource(R.drawable.ic_check), contentDescription = stringResource(R.string.on)) }
        } else {
            null
        },
        onClick = onClick
    )
}

private val SortBy.label
    get() = when (this) {
        SortBy.Name -> R.string.sort_name
        SortBy.Taken -> R.string.sort_taken
        SortBy.Modified -> R.string.sort_modified
        SortBy.Size -> R.string.sort_size
        SortBy.Type -> R.string.sort_type
    }

/** The descending order in words, such as "Newest first", which says more than "Descending". */
private val SortBy.descendingLabel
    get() = when (this) {
        SortBy.Name, SortBy.Type -> R.string.sort_z_to_a
        SortBy.Taken, SortBy.Modified -> R.string.sort_newest_first
        SortBy.Size -> R.string.sort_largest_first
    }
