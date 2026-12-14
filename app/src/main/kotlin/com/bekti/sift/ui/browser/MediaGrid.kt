package com.bekti.sift.ui.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import com.bekti.sift.R
import com.bekti.sift.SiftApplication
import com.bekti.sift.source.Folder
import com.bekti.sift.source.Listing
import com.bekti.sift.source.Media
import com.bekti.sift.source.SortBy
import com.bekti.sift.thumb.DeviceThumbnail
import com.bekti.sift.thumb.NoPreviewException
import com.bekti.sift.thumb.QUICK_PX
import com.bekti.sift.thumb.SmbThumbnail
import com.bekti.sift.thumb.nearestFirst
import kotlin.math.ceil
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

/**
 * Subfolders as compact tiles, then photos and videos as square tiles about [tileSize] dp wide.
 * Pinching with two fingers scales the tiles through [onZoom]. With a keyboard, the arrow keys move
 * between tiles and Enter or Space opens one. A grid that scrolls has a [Scrubber] for moving through it fast.
 * Each [scrollToTop] takes it back to its top.
 */
@Composable
fun MediaGrid(
    listing: Listing,
    tileSize: Float,
    contentPadding: PaddingValues,
    onOpenFolder: (Folder) -> Unit,
    onOpenMedia: (Media) -> Unit,
    lastViewed: String?,
    sharpen: Boolean,
    sortBy: SortBy,
    onZoom: (Float) -> Unit,
    onZoomEnd: () -> Unit,
    scrollToTop: Flow<Unit>
) {
    val grid = rememberLazyGridState()
    LaunchedEffect(grid, scrollToTop) { scrollToTop.collect { grid.scrollToTop() } }
    val inputMode = LocalInputModeManager.current
    val lastViewedFocus = remember { FocusRequester() }
    // Back from the viewer, the photo it showed last comes into view, once, and with a keyboard it
    // takes focus, so the arrow keys go on from there.
    var shown by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(lastViewed, listing) {
        if (lastViewed == null || lastViewed == shown) return@LaunchedEffect
        val index = listing.media.indexOfFirst { it.uri == lastViewed }.takeIf { it >= 0 } ?: return@LaunchedEffect
        shown = lastViewed
        val item = listing.firstMediaItem + index
        if (grid.layoutInfo.visibleItemsInfo.none { it.index == item }) grid.scrollToItem(item)
        if (inputMode.inputMode == InputMode.Keyboard) {
            withFrameNanos {}
            lastViewedFocus.requestFocus()
        }
    }
    // Previews of a network folder's photos load in the background while the grid rests, nearest to the screen first.
    if (listing.media.firstOrNull()?.uri?.startsWith("smb://") == true) {
        val app = LocalContext.current.applicationContext as SiftApplication
        LaunchedEffect(listing, grid) {
            snapshotFlow { grid.isScrollInProgress }.collectLatest { scrolling ->
                if (scrolling) return@collectLatest
                delay(WARM_AFTER_MS)
                val visible = grid.layoutInfo.visibleItemsInfo
                val first = (visible.firstOrNull()?.index ?: 0) - listing.firstMediaItem
                val last = (visible.lastOrNull()?.index ?: -1) - listing.firstMediaItem
                app.warmer.warm(nearestFirst(listing.media.size, first, last).map { listing.media[it] })
            }
        }
    }
    val tilePx = with(LocalDensity.current) { tileSize.dp.toPx() }
    val zoom by rememberUpdatedState(onZoom)
    val zoomEnd by rememberUpdatedState(onZoomEnd)
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(tileSize.dp),
            state = grid,
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(TILE_GAP),
            verticalArrangement = Arrangement.spacedBy(TILE_GAP),
            modifier = Modifier.fillMaxSize().pinchToZoom({ zoom(it) }, { zoomEnd() })
        ) {
            // Folder tiles are as many columns wide as it takes for a short name to fit.
            val folderSpan = ceil(FOLDER_WIDTH / tileSize).toInt()
            items(
                listing.folders,
                key = { "folder:${it.location.path}" },
                span = { GridItemSpan(folderSpan.coerceAtMost(maxLineSpan)) },
                contentType = { "folder" }
            ) { folder ->
                FolderTile(folder, onClick = { onOpenFolder(folder) })
            }
            if (listing.folders.isNotEmpty()) {
                // Starts the photos on a line of their own.
                item(key = "gap", span = { GridItemSpan(maxLineSpan) }, contentType = "gap") {}
            }
            items(listing.media, key = { it.uri }, contentType = { "media" }) { media ->
                Tile(
                    media,
                    sharpen = sharpen && tilePx > QUICK_PX,
                    focus = if (media.uri == lastViewed) lastViewedFocus else null,
                    onClick = { onOpenMedia(media) }
                )
            }
        }
        Scrubber(
            grid,
            listing.media,
            listing.firstMediaItem,
            sortBy,
            Modifier.padding(
                top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding()
            )
        )
    }
}

/** The grid's index of the first photo or video: after the folders and the gap that ends them. */
private val Listing.firstMediaItem get() = if (folders.isEmpty()) 0 else folders.size + 1

@Composable
private fun FolderTile(folder: Folder, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.padding(4.dp).height(56.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            Icon(painterResource(R.drawable.ic_folder), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                folder.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun Tile(media: Media, sharpen: Boolean, focus: FocusRequester?, onClick: () -> Unit) {
    // Photos would hide the usual faint focus highlight, so a focused tile gets a border.
    var focused by remember { mutableStateOf(false) }
    val description = if (media.video) stringResource(R.string.video_named, media.name) else media.name
    Box(
        Modifier
            .aspectRatio(1f)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
    ) {
        if (media.uri.startsWith("smb://")) {
            // A video's frame is its only thumbnail.
            NetworkThumbnail(media, description, sharpen && !media.video)
        } else {
            AsyncImage(
                model = rememberThumbnailRequest(DeviceThumbnail(media)),
                contentDescription = description,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (media.video) {
            Icon(
                painterResource(R.drawable.ic_play_circle),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).size(20.dp)
            )
        }
        if (focused) Box(Modifier.matchParentSize().border(3.dp, MaterialTheme.colorScheme.primary))
    }
}

/**
 * The photo's stored preview at once, then, for tiles larger than it, a sharp thumbnail over it. A
 * photo without a stored preview gets only the sharp one. Sharp ones load only for tiles that stay on
 * screen for a moment, so fast scrolling never reads whole photos.
 */
@Composable
private fun NetworkThumbnail(media: Media, description: String, sharpen: Boolean) {
    var noPreview by remember(media.uri) { mutableStateOf(false) }
    var sharp by remember(media.uri) { mutableStateOf(false) }
    val wantSharp = sharpen || noPreview
    LaunchedEffect(media.uri, wantSharp) {
        if (wantSharp) {
            delay(SHARPEN_AFTER_MS)
            sharp = true
        }
    }
    AsyncImage(
        model = rememberThumbnailRequest(SmbThumbnail(media, sharp = false)),
        contentDescription = description,
        contentScale = ContentScale.Crop,
        onError = { if (it.result.throwable is NoPreviewException) noPreview = true },
        modifier = Modifier.fillMaxSize()
    )
    if (sharp && wantSharp) {
        AsyncImage(
            model = rememberThumbnailRequest(SmbThumbnail(media, sharp = true)),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Scrolls to the top in one smooth move over the exact distance. From farther than the first item, it jumps to
 * one screen from the top first. animateScrollToItem guesses the distance from the average row, which the short
 * folder rows throw off, so it stops and starts again on the way.
 */
private suspend fun LazyGridState.scrollToTop() {
    val distance = layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }?.let { -it.offset.y }
        ?: layoutInfo.viewportSize.height.also {
            scrollToItem(0, it)
            // The frame after the jump lays out a screen of new tiles. The animation starts its clock after it,
            // or that long frame would use up most of the animation at once.
            withFrameNanos {}
        }
    animateScrollBy(-distance.toFloat())
}

/**
 * A grid thumbnail as a plain bitmap rather than Coil's default hardware one. Each hardware bitmap holds a graphics
 * buffer, and a scroll through a folder makes and drops hundreds; the render thread freed them while drawing, up to
 * 90 ms in one frame. Plain bitmaps become textures the render thread keeps and drops cheaply.
 */
@Composable
private fun rememberThumbnailRequest(data: Any): ImageRequest {
    val context = LocalContext.current
    return remember(data, context) { ImageRequest.Builder(context).data(data).allowHardware(false).build() }
}

private const val SHARPEN_AFTER_MS = 300L

// Long enough for the tiles on screen to ask for their thumbnails first.
private const val WARM_AFTER_MS = 500L

/** Two-finger pinches go to [onZoom] before the grid scrolls. One finger still scrolls. */
private fun Modifier.pinchToZoom(onZoom: (Float) -> Unit, onZoomEnd: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var zoomed = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } >= 2) {
                val change = event.calculateZoom()
                if (change != 1f) {
                    onZoom(change)
                    zoomed = true
                }
                event.changes.forEach { it.consume() }
            }
        } while (event.changes.any { it.pressed })
        if (zoomed) onZoomEnd()
    }
}

private val TILE_GAP = 2.dp

private const val FOLDER_WIDTH = 176f
