package com.bekti.sift.ui.viewer

import android.app.Activity
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.bekti.sift.R
import com.bekti.sift.SiftApplication
import com.bekti.sift.smb.SmbSource
import com.bekti.sift.source.Location
import com.bekti.sift.source.Media
import com.bekti.sift.thumb.DeviceThumbnail
import com.bekti.sift.thumb.SmbImage
import com.bekti.sift.thumb.SmbThumbnail
import com.bekti.sift.ui.browser.FolderState
import com.bekti.sift.ui.browser.FolderViewModel
import com.bekti.sift.ui.browser.message
import com.bekti.sift.ui.components.TooltipIconButton
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sign
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.saket.telephoto.ExperimentalTelephotoApi
import me.saket.telephoto.zoomable.Viewport
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.ZoomableState
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState
import me.saket.telephoto.zoomable.spatial.CoordinateSpace

/**
 * The photos and videos of [location], with [subfolders] those of its subfolders too, full screen,
 * starting at [startUri]. Swipe sideways or use the arrow keys to move. Swipe down, Space, Escape, or
 * Back closes it, and swiping up shows the info. + and - zoom, 0 zooms back out, F hides the bars, and K
 * plays or pauses a video. A video plays at once when the viewer opened on it. S starts or stops a
 * slideshow, which shows each photo for [slideSeconds], in order or with [shuffle] at random. [onShowing]
 * follows the photo shown.
 */
@Composable
fun ViewerScreen(
    location: Location,
    subfolders: Boolean,
    startUri: String,
    slideSeconds: Int,
    shuffle: Boolean,
    onShowing: (String) -> Unit,
    onClose: () -> Unit
) {
    val app = LocalContext.current.applicationContext as SiftApplication
    // The grid just listed these folders, so the viewer reuses those listings instead of reading them again.
    val viewModel =
        viewModel {
            val network = location.source.startsWith(SmbSource.PREFIX)
            FolderViewModel(
                app.source(location),
                location,
                subfolders,
                app.vault.sort,
                cached = true,
                dates = app.takenDates.takeIf { network }
            )
        }
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Kept across rotation, so the viewer stays on the photo it shows rather than the one it opened with.
    var current by rememberSaveable { mutableStateOf(startUri) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val listing = when (val shown = state) {
            FolderState.Loading -> null

            is FolderState.Failed -> {
                Waiting(onClose) { Problem(shown.error.message, viewModel::retry, onClose) }
                return@Box
            }

            // While dates taken are read, the order isn't final, and a later sort would move the photo shown.
            is FolderState.Loaded -> shown.listing.takeIf { shown.dating == null }
        }
        val media = listing?.media.orEmpty()
        val start = media.indexOfFirst { it.uri == current }
        // During a scan of subfolders, the photo may simply not be listed yet.
        if (listing == null || (start < 0 && !listing.complete)) {
            Waiting(onClose) { DelayedProgress() }
            return@Box
        }
        if (start < 0) {
            // The photo is gone, for example deleted by another app.
            LaunchedEffect(Unit) { onClose() }
            return@Box
        }
        val pager = rememberPagerState(initialPage = start) { media.size }
        LaunchedEffect(pager, media) {
            snapshotFlow { pager.currentPage }.collect { page ->
                media.getOrNull(page)?.let {
                    current = it.uri
                    onShowing(it.uri)
                }
            }
        }
        Viewer(media, pager, startUri, slideSeconds, shuffle, onClose)
    }
}

/** A screen in place of the photos while they load or after they failed to. Escape and Space close the viewer. */
@Composable
private fun Waiting(onClose: () -> Unit, content: @Composable () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { event ->
                val close = event.type == KeyEventType.KeyDown && (event.key == Key.Escape || event.key == Key.Spacebar)
                if (close) onClose()
                close
            },
        contentAlignment = Alignment.Center
    ) { content() }
}

/** A spinner, once loading takes long enough to notice. */
@Composable
private fun DelayedProgress() {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(PROGRESS_AFTER_MS)
        show = true
    }
    if (show) CircularProgressIndicator(color = Color.White)
}

/** What went wrong, with a way to try again or leave. */
@Composable
private fun Problem(message: Int, onRetry: () -> Unit, onClose: () -> Unit) {
    Column(
        Modifier.padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            stringResource(message),
            color = Color.White,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            OutlinedButton(onClick = onClose) { Text(stringResource(R.string.close)) }
            Button(onClick = onRetry) { Text(stringResource(R.string.try_again)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Viewer(
    media: List<Media>,
    pager: PagerState,
    startUri: String,
    slideSeconds: Int,
    shuffle: Boolean,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var chrome by rememberSaveable { mutableStateOf(true) }
    var info by rememberSaveable { mutableStateOf(false) }
    var slideshow by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    // The zoom of each page that is composed, so the keys can zoom the one shown.
    val zooms = remember { mutableStateMapOf<String, ZoomableState>() }
    // Zoomed in, a swipe pans the photo; past its edge, swipePastEdge moves the pager.
    val zoomed by remember(media) {
        derivedStateOf { zooms[media.getOrNull(pager.currentPage)?.uri]?.atFit == false }
    }
    val dragDown = remember { DragDown() }
    val touch = remember { TouchDistance() }
    ImmersiveMode(hidden = !chrome)
    // Zooming in hides the bars, and they come back at fit unless they were shown or hidden since.
    var hiddenByZoom by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(zoomed) {
        if (zoomed && chrome) {
            chrome = false
            hiddenByZoom = true
        } else if (!zoomed && hiddenByZoom) {
            chrome = true
            hiddenByZoom = false
        }
    }

    fun showChrome(show: Boolean) {
        chrome = show
        hiddenByZoom = false
    }

    // The keys need focus, also after the info sheet took it.
    LaunchedEffect(info) { if (!info) focus.requestFocus() }
    // A photo left behind goes back to fit, so it is not still zoomed when the viewer comes back to it.
    LaunchedEffect(pager.settledPage) {
        val shown = media.getOrNull(pager.settledPage)?.uri
        zooms.forEach { (uri, zoom) -> if (uri != shown) launch { zoom.resetZoom(snap()) } }
    }

    // One player, for the video the pager has settled on.
    val shown = media.getOrNull(pager.settledPage)
    val player = shown?.takeIf {
        it.video
    }?.let { key(it.uri) { rememberVideoPlayer(it, autoplay = it.uri == startUri) } }

    fun toggleSlideshow() {
        slideshow = !slideshow
        showChrome(!slideshow)
    }

    // A tap during a slideshow stops it and shows the bars.
    fun onTap() {
        if (touch.moved) return
        if (slideshow) toggleSlideshow() else showChrome(!chrome)
    }

    // The listing grows during a scan of subfolders, so the slideshow reads the latest.
    val latest by rememberUpdatedState(media)
    KeepScreenOn(slideshow || player.isPlaying())
    if (slideshow) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        // Starts over whenever the page changes, also by hand, so each photo gets its full time. It waits
        // while the app is out of sight, and the photo shown then gets its full time again on return.
        LaunchedEffect(pager.settledPage) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                delay(slideSeconds * 1000L)
                val next = nextSlide(latest, pager.settledPage, shuffle)
                when {
                    next == null -> toggleSlideshow()
                    next == pager.settledPage + 1 -> pager.animateScrollToPage(next)
                    else -> pager.scrollToPage(next)
                }
            }
        }
    }

    fun go(step: Int) = scope.launch {
        pager.scrollToPage((pager.currentPage + step).coerceIn(0, media.lastIndex))
    }

    fun zoom(change: suspend ZoomableState.() -> Unit) {
        val shown = zooms[media.getOrNull(pager.currentPage)?.uri] ?: return
        scope.launch { shown.change() }
    }

    Box(
        Modifier
            .fillMaxSize()
            .trackTouchDistance(touch)
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                // Held down, moving and zooming go on, but a toggle acts once.
                if (event.nativeKeyEvent.repeatCount > 0 && event.key in TOGGLES) return@onKeyEvent true
                when (event.key) {
                    Key.DirectionRight, Key.PageDown -> go(1)
                    Key.DirectionLeft, Key.PageUp -> go(-1)
                    Key.Spacebar, Key.Escape -> onClose()
                    Key.Equals, Key.Plus, Key.NumPadAdd -> zoom { zoomBy(ZOOM_STEP) }
                    Key.Minus, Key.NumPadSubtract -> zoom { zoomBy(1 / ZOOM_STEP) }
                    Key.Zero, Key.NumPad0 -> zoom { resetZoom() }
                    Key.F -> showChrome(!chrome)
                    Key.K -> player?.togglePlay()
                    Key.S -> toggleSlideshow()
                    else -> return@onKeyEvent false
                }
                true
            }
    ) {
        // The pager waits for a longer drag than the photos, so a pinch, which starts with one finger, can
        // land its second finger before the pager takes the drag for a swipe.
        val config = LocalViewConfiguration.current
        CompositionLocalProvider(LocalViewConfiguration provides pagingViewConfiguration()) {
            HorizontalPager(
                state = pager,
                userScrollEnabled = !zoomed,
                // The pages beside the current one load ahead, so swiping shows them at once.
                beyondViewportPageCount = 1,
                key = { media[it].uri },
                modifier = Modifier.fillMaxSize()
            ) { page ->
                CompositionLocalProvider(LocalViewConfiguration provides config) {
                    val item = media[page]
                    val zoom = rememberZoomableState(ZoomSpec(maxZoomFactor = MAX_ZOOM))
                    DisposableEffect(item.uri, zoom) {
                        zooms[item.uri] = zoom
                        onDispose { zooms.remove(item.uri) }
                    }
                    Box(
                        Modifier
                            .fillMaxSize()
                            // Checked as each touch starts. Switching the gesture off mid-touch would end a pinch.
                            .verticalDrags(
                                dragDown,
                                page,
                                canStart = { zoom.atFit },
                                onClose,
                                onInfo = { info = true }
                            )
                            .swipePastEdge(zoom, pager)
                            .pullPastTop(zoom, dragDown, page, onClose)
                            .graphicsLayer {
                                if (dragDown.page == page) {
                                    translationX = dragDown.offset.x
                                    translationY = dragDown.offset.y
                                    scaleX = dragDown.scale
                                    scaleY = dragDown.scale
                                }
                            }
                    ) {
                        Page(item, zoom, player.takeIf { item == shown }, chrome, onTap = ::onTap)
                    }
                }
            }
        }
        if (chrome) {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.viewer_position, pager.currentPage + 1, media.size),
                        maxLines = 1
                    )
                },
                navigationIcon = {
                    TooltipIconButton(R.drawable.ic_arrow_back, stringResource(R.string.back), onClose)
                },
                actions = {
                    TooltipIconButton(
                        R.drawable.ic_slideshow,
                        stringResource(if (slideshow) R.string.stop_slideshow else R.string.start_slideshow),
                        ::toggleSlideshow
                    )
                    TooltipIconButton(R.drawable.ic_info, stringResource(R.string.info), { info = true })
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black.copy(alpha = 0.5f),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                // The bars fade as the photo is dragged down.
                modifier = Modifier.graphicsLayer { alpha = 1f - dragDown.progress }
            )
        }
    }
    if (info) media.getOrNull(pager.currentPage)?.let { InfoSheet(it) { info = false } }
}

@Composable
private fun Page(media: Media, zoom: ZoomableState, player: Player?, chrome: Boolean, onTap: () -> Unit) {
    if (media.video) {
        VideoPage(media, zoom, player, controls = chrome, onTap = onTap)
    } else if (media.uri.startsWith("smb://")) {
        val image = rememberZoomableImageState(zoom)
        // The grid's thumbnail shows until the full photo arrives over the network.
        if (!image.isImageDisplayed) {
            AsyncImage(
                model = SmbThumbnail(media, sharp = false),
                contentDescription = null,
                modifier = Modifier.fillMaxSize()
            )
        }
        ZoomableAsyncImage(
            model = SmbImage(media),
            contentDescription = media.name,
            state = image,
            onClick = { onTap() },
            onDoubleClick = StepZoomOnDoubleClick,
            modifier = Modifier.fillMaxSize()
        )
    } else {
        ZoomableAsyncImage(
            model = media.uri,
            contentDescription = media.name,
            state = rememberZoomableImageState(zoom),
            onClick = { onTap() },
            onDoubleClick = StepZoomOnDoubleClick,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Drag down to close: the photo follows the finger and shrinks by up to [MAX_SHRINK]. Letting go
 * more than [DRAG_DISTANCE] below where the drag started closes the viewer; otherwise the photo springs back.
 */
@Stable
private class DragDown {
    /** The page being dragged. */
    var page by mutableIntStateOf(-1)
    var offset by mutableStateOf(Offset.Zero)
    var height = 1f

    /** 0 at rest, 1 once the photo has shrunk as far as it goes. */
    val progress get() = (abs(offset.y) / (height / 2) / MAX_SHRINK).coerceIn(0f, 1f)
    val scale get() = 1f - MAX_SHRINK * progress
}

/**
 * Starts a [DragDown] on [page] when a single finger first moves downward and [canStart] allows it. From then
 * on the drag takes every touch before the page sees it, so a second finger does not start a pinch. A drag
 * upward calls [onInfo] once it is [DRAG_DISTANCE] long.
 */
private fun Modifier.verticalDrags(
    state: DragDown,
    page: Int,
    canStart: () -> Boolean,
    onClose: () -> Unit,
    onInfo: () -> Unit
) = pointerInput(state, page) {
    coroutineScope {
        var settle: Job? = null
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!canStart()) return@awaitEachGesture
            val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                ?: return@awaitEachGesture
            val upward = start.position.y < down.position.y
            if (!upward) {
                settle?.cancel()
                state.page = page
                state.height = size.height.toFloat()
            }
            var finger = start
            while (finger.pressed) {
                val travel = finger.position - down.position
                if (!upward) {
                    state.offset = travel
                } else if (-travel.y > DRAG_DISTANCE.toPx()) {
                    onInfo()
                    return@awaitEachGesture
                }
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
                finger = event.changes.firstOrNull { it.id == start.id } ?: break
            }
            if (upward) return@awaitEachGesture
            if (state.offset.y > DRAG_DISTANCE.toPx()) {
                onClose()
            } else {
                settle = launch {
                    animate(Offset.VectorConverter, state.offset, Offset.Zero) { value, _ -> state.offset = value }
                }
            }
        }
    }
}

/**
 * Whether the last touch moved farther than the touch slop. Telephoto takes a drag that nothing else took, such
 * as a swipe at the edge of a zoomed photo, for a tap. Android's GestureDetector does not.
 */
private class TouchDistance {
    var moved = false
}

private fun Modifier.trackTouchDistance(state: TouchDistance) = pointerInput(state) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        state.moved = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val finger = event.changes.firstOrNull { it.id == down.id } ?: break
            if ((finger.position - down.position).getDistance() > viewConfiguration.touchSlop) state.moved = true
        } while (finger.pressed)
    }
}

/**
 * Moves a zoomed photo's pager once the photo is panned to its edge and the finger keeps going, in the same
 * swipe or a new one. The page follows at [EDGE_FRICTION] of the finger's speed. Letting go after the finger
 * went [EDGE_DISTANCE] past the edge shows the photo beside; otherwise the page springs back. From the edge on,
 * the swipe takes every touch before the photo sees it, so the photo stops panning.
 */
private fun Modifier.swipePastEdge(zoom: ZoomableState, pager: PagerState) = pointerInput(zoom, pager) {
    coroutineScope {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val page = pager.currentPage
            var taken = false
            var past = 0f
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val finger = event.changes.firstOrNull { it.id == down.id } ?: break
                val dx = finger.position.x - finger.previousPosition.x
                if (!taken) {
                    val travel = finger.position - down.position
                    // A tap, a pinch, or a mostly vertical pan is the photo's.
                    val sideways = abs(travel.x) > viewConfiguration.touchSlop && abs(travel.x) > abs(travel.y)
                    val single = event.changes.count { it.pressed } == 1
                    if (!sideways || !single || zoom.atFit || !zoom.isAtEdge(dx)) continue
                    taken = true
                }
                event.changes.forEach { it.consume() }
                // Only past the edge it started from, so moving back never turns into a swipe the other way.
                val next = if (past == 0f || sign(past + dx) == sign(past)) past + dx else 0f
                pager.dispatchRawDelta((past - next) * EDGE_FRICTION)
                past = next
            } while (finger.pressed)
            if (taken) {
                val target = if (abs(past) >= EDGE_DISTANCE.toPx()) page - sign(past).toInt() else page
                launch { pager.animateScrollToPage(target) }
            }
        }
    }
}

/**
 * Zoomed in, a swipe down pans the photo. Once its top edge shows and the finger keeps going, in the same swipe or a
 * new one, the photo follows at [EDGE_FRICTION] of the finger, as when dragging it down to close. Letting go
 * [EDGE_DISTANCE] past the edge closes the viewer; less springs back.
 */
private fun Modifier.pullPastTop(zoom: ZoomableState, state: DragDown, page: Int, onClose: () -> Unit) =
    pointerInput(zoom, state, page) {
        coroutineScope {
            var settle: Job? = null
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var taken = false
                var past = 0f
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val finger = event.changes.firstOrNull { it.id == down.id } ?: break
                    val dy = finger.position.y - finger.previousPosition.y
                    if (!taken) {
                        val travel = finger.position - down.position
                        // A tap, a pinch, or a mostly sideways or upward pan is the photo's.
                        val downward = travel.y > viewConfiguration.touchSlop && travel.y > abs(travel.x)
                        val single = event.changes.count { it.pressed } == 1
                        if (!downward || !single || dy <= 0f || zoom.atFit || !zoom.isAtTop()) continue
                        taken = true
                        settle?.cancel()
                        state.page = page
                        state.height = size.height.toFloat()
                    }
                    event.changes.forEach { it.consume() }
                    // Only past the top edge: moving back up stops at it.
                    past = max(0f, past + dy)
                    state.offset = Offset(0f, past * EDGE_FRICTION)
                } while (finger.pressed)
                if (!taken) return@awaitEachGesture
                if (past >= EDGE_DISTANCE.toPx()) {
                    onClose()
                } else {
                    settle = launch {
                        animate(Offset.VectorConverter, state.offset, Offset.Zero) { value, _ -> state.offset = value }
                    }
                }
            }
        }
    }

/** Whether the photo is at its fitted size, or so close to it that a double tap back to fit counts. */
private val ZoomableState.atFit get() = (zoomFraction ?: 0f) < FIT_TOLERANCE

/** Whether the top edge of the photo shows, so it can't pan down any further. */
@OptIn(ExperimentalTelephotoApi::class)
private fun ZoomableState.isAtTop(): Boolean =
    with(coordinateSystem) { contentBounds(clipToViewport = false).rectIn(CoordinateSpace.Viewport) }.top >= -1f

/** Whether a move of [dx] would push the photo past its left or right edge, so it cannot pan that way. */
@OptIn(ExperimentalTelephotoApi::class)
private fun ZoomableState.isAtEdge(dx: Float): Boolean {
    val bounds = with(coordinateSystem) { contentBounds(clipToViewport = false).rectIn(CoordinateSpace.Viewport) }
    return when {
        dx < 0 -> bounds.right <= coordinateSystem.viewportSize.width + 1f
        dx > 0 -> bounds.left >= -1f
        else -> false
    }
}

// Past a zoomed photo's edge, the page follows at this share of the finger, and pages or closes this far past it.
private const val EDGE_FRICTION = 0.5f
private val EDGE_DISTANCE = 150.dp

private const val MAX_SHRINK = 0.2f

/** How far a drag down closes the viewer, or a drag up opens the info. */
private val DRAG_DISTANCE = 75.dp

/** The view configuration with Android's paging touch slop, which paging views such as RecyclerView use. */
@Composable
private fun pagingViewConfiguration(): ViewConfiguration {
    val config = LocalViewConfiguration.current
    val slop = android.view.ViewConfiguration.get(LocalContext.current).scaledPagingTouchSlop.toFloat()
    return remember(config, slop) {
        object : ViewConfiguration by config {
            override val touchSlop = slop
        }
    }
}

private val TOGGLES = setOf(Key.F, Key.K, Key.S)

private const val ZOOM_STEP = 1.5f

// A hundredth of the way from fit to the largest zoom; an animated zoom back to fit can stop that close.
private const val FIT_TOLERANCE = 0.01f

private const val PROGRESS_AFTER_MS = 500L

// 400% of the photo's own pixels, or of its size on screen when it is shown larger. A 12 MP photo fits a
// 2560 x 1600 screen at about 53%, so it zooms to about 7.5 times its fitted size.
private const val MAX_ZOOM = 4f

/** Keeps the screen on while [on]: during a slideshow or while a video plays. The viewer is its only owner. */
@Composable
private fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, on) {
        view.keepScreenOn = on
        onDispose { view.keepScreenOn = false }
    }
}

/** Hides the status and navigation bars while [hidden]. A swipe from the edge shows them for a moment. */
@Composable
private fun ImmersiveMode(hidden: Boolean) {
    val activity = LocalActivity.current ?: return
    DisposableEffect(activity, hidden) {
        val controller = activity.insetsController()
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hidden) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

private fun Activity.insetsController() = WindowCompat.getInsetsController(window, window.decorView)
