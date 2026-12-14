package com.bekti.sift.ui.browser

import android.text.format.DateFormat
import android.text.format.Formatter
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.bekti.sift.source.Media
import com.bekti.sift.source.SortBy
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * A handle on the right edge for moving through the grid fast, after Immich's timeline scrubber. It slides in while
 * the grid scrolls; dragging it moves through [media] in step with the finger, with a label of what is there in the
 * current sort, [by], and a tick each time the label changes. In a date sort, the years show along the track while
 * dragging. [firstMediaItem] is the grid index of the first of [media].
 */
@Composable
fun Scrubber(grid: LazyGridState, media: List<Media>, firstMediaItem: Int, by: SortBy, modifier: Modifier = Modifier) {
    val rows by remember(media.size, firstMediaItem) {
        derivedStateOf { grid.layoutInfo.mediaRows(media.size, firstMediaItem) }
    }
    val layout = rows ?: return
    val label = rememberLabel(by)
    val view = LocalView.current
    var dragging by remember { mutableStateOf<Float?>(null) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(grid.isScrollInProgress, dragging) {
        if (grid.isScrollInProgress || dragging != null) {
            shown = true
        } else {
            delay(HIDE_AFTER_MS)
            shown = false
        }
    }
    val scrolled by remember(layout) {
        derivedStateOf {
            if (!grid.canScrollForward) {
                1f
            } else {
                layout.fraction(
                    grid.firstVisibleItemIndex - firstMediaItem,
                    grid.firstVisibleItemScrollOffset
                )
            }
        }
    }
    val fraction = dragging ?: scrolled
    val text = label(media[(fraction * (media.size - 1)).roundToInt()])
    if (dragging != null) {
        LaunchedEffect(text) { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    }
    val currentLayout by rememberUpdatedState(layout)
    val currentFraction by rememberUpdatedState(fraction)

    BoxWithConstraints(modifier.fillMaxSize()) {
        val trackPx = with(LocalDensity.current) { (maxHeight - THUMB_HEIGHT).toPx() }
        val currentTrackPx by rememberUpdatedState(trackPx)
        val date = dateOf(by)
        if (dragging != null && date != null) {
            YearMarkers(media, date, layout, trackPx)
        }
        AnimatedVisibility(
            shown,
            enter = ThumbIn,
            exit = ThumbOut,
            modifier = Modifier.align(Alignment.TopEnd).offset { IntOffset(0, (fraction * trackPx).roundToInt()) }
        ) {
            val color = scrubberColor()
            Row(verticalAlignment = Alignment.CenterVertically) {
                AnimatedVisibility(dragging != null, enter = LabelIn, exit = LabelOut) {
                    Pill(color, shadow = true, modifier = Modifier.padding(end = 12.dp)) {
                        Text(
                            text,
                            color = Color.White,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = LABEL_MAX_WIDTH)
                        )
                    }
                }
                Thumb(
                    color,
                    Modifier.pointerInput(firstMediaItem) {
                        detectVerticalDragGestures(
                            onDragStart = { dragging = currentFraction },
                            onDragEnd = { dragging = null },
                            onDragCancel = { dragging = null }
                        ) { change, amount ->
                            change.consume()
                            val from = dragging ?: return@detectVerticalDragGestures
                            val to = (from + amount / currentTrackPx).coerceIn(0f, 1f)
                            dragging = to
                            val (row, offset) = currentLayout.target(to)
                            grid.requestScrollToItem(firstMediaItem + row * currentLayout.columns, offset)
                        }
                    }
                )
            }
        }
    }
}

/** The handle: rounded on the left, nearly square against the edge, with arrows up and down. */
@Composable
private fun Thumb(color: Color, modifier: Modifier) {
    Surface(
        shape = RoundedCornerShape(
            topStart = THUMB_HEIGHT / 2,
            bottomStart = THUMB_HEIGHT / 2,
            topEnd = 4.dp,
            bottomEnd = 4.dp
        ),
        color = color,
        shadowElevation = 4.dp,
        modifier = modifier
            .size(THUMB_HEIGHT * 0.6f, THUMB_HEIGHT)
            .drawWithContent {
                drawContent()
                val width = 12.dp.toPx()
                val height = 8.dp.toPx()
                val gap = 2.dp.toPx()
                fun arrow(baseY: Float, apexY: Float) = Path().apply {
                    moveTo(center.x, baseY)
                    lineTo(center.x + width, baseY)
                    lineTo(center.x + width / 2, apexY)
                    close()
                }
                drawPath(arrow(center.y - gap, center.y - gap - height), Color.White)
                drawPath(arrow(center.y + gap, center.y + gap + height), Color.White)
            }
    ) {}
}

/** A 28 dp pill with a short line of text, as the label and the year markers are. */
@Composable
private fun Pill(color: Color, shadow: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = color,
        shadowElevation = if (shadow) 4.dp else 0.dp,
        modifier = modifier.height(28.dp)
    ) {
        Box(Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) { content() }
    }
}

/** The years along the track, each where its first photo sits, leaving out any too close to the one above it. */
@Composable
private fun YearMarkers(media: List<Media>, dateOf: (Media) -> Long, layout: MediaRows, trackPx: Float) {
    val minGapPx = with(LocalDensity.current) { MARKER_MIN_GAP.toPx() }
    val markers = remember(media, dateOf, layout, trackPx) {
        val zone = ZoneId.systemDefault()
        buildList {
            var lastYear: Int? = null
            var lastPx = -minGapPx
            media.forEachIndexed { index, item ->
                val year = Instant.ofEpochSecond(dateOf(item)).atZone(zone).year
                if (year != lastYear) {
                    val px = layout.position(index) * trackPx
                    if (px >= lastPx + minGapPx) {
                        add(year to px)
                        lastPx = px
                    }
                }
                lastYear = year
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        for ((year, px) in markers) {
            Pill(
                MaterialTheme.colorScheme.surface,
                shadow = false,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(-MARKER_END.roundToPx(), px.roundToInt()) }
            ) {
                Text(
                    year.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/** The primary color, half darkened in the dark theme as Immich does. */
@Composable
private fun scrubberColor(): Color {
    val primary = MaterialTheme.colorScheme.primary
    return if (isSystemInDarkTheme()) Color.Black.copy(alpha = 0.5f).compositeOver(primary) else primary
}

/** The date a date sort orders by, or null for the other sorts. */
private fun dateOf(by: SortBy): ((Media) -> Long)? = when (by) {
    SortBy.Taken -> TakenOrModified
    SortBy.Modified -> Modified
    SortBy.Name, SortBy.Size, SortBy.Type -> null
}

private val TakenOrModified: (Media) -> Long = { it.taken ?: it.modified }
private val Modified: (Media) -> Long = { it.modified }

/** What the scrubber says about a photo in each sort: its month, name, size, or type. */
@Composable
private fun rememberLabel(by: SortBy): (Media) -> String {
    val context = LocalContext.current
    return remember(by, context) {
        when (by) {
            SortBy.Taken -> monthOf(TakenOrModified)
            SortBy.Modified -> monthOf(Modified)
            SortBy.Name -> { media -> media.name }
            SortBy.Size -> { media -> Formatter.formatShortFileSize(context, media.size) }
            SortBy.Type -> { media -> media.name.substringAfterLast('.', "").uppercase() }
        }
    }
}

private fun monthOf(date: (Media) -> Long): (Media) -> String {
    val locale = Locale.getDefault()
    val month = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMyyyy"), locale)
    val zone = ZoneId.systemDefault()
    return { media -> month.format(Instant.ofEpochSecond(date(media)).atZone(zone)) }
}

/**
 * The rows of [count] photos in [columns] columns, [rowPx] apart, seen through a viewport [viewportPx] high, and
 * how the scrubber's track maps onto them: 0 with the first row at the top, 1 with the last row at the bottom.
 */
internal data class MediaRows(
    private val count: Int,
    val columns: Int,
    private val rowPx: Float,
    private val spacingPx: Float,
    private val viewportPx: Float
) {
    private val rows = ceil(count / columns.toDouble()).toInt()
    val scrollPx = (rows * rowPx - spacingPx - viewportPx).coerceAtLeast(0f)

    /** Where the grid is with photo [item] first on screen, scrolled [offsetPx] past its top. */
    fun fraction(item: Int, offsetPx: Int): Float =
        if (item < 0 || scrollPx == 0f) 0f else (((item / columns) * rowPx + offsetPx) / scrollPx).coerceIn(0f, 1f)

    /** The row to put first on screen at [fraction], and how far past its top to scroll. */
    fun target(fraction: Float): Pair<Int, Int> {
        val y = fraction * scrollPx
        val row = (y / rowPx).toInt().coerceAtMost(rows - 1)
        return row to (y - row * rowPx).roundToInt()
    }

    /** Where photo [index] sits on the track, by its row among all of them, as Immich places its months. */
    fun position(index: Int): Float = (index / columns).toFloat() / rows
}

/** The photo rows of a laid-out grid, or null while it has none or they fit on the screen. */
private fun LazyGridLayoutInfo.mediaRows(count: Int, firstMediaItem: Int): MediaRows? {
    if (count == 0 || visibleItemsInfo.isEmpty()) return null
    val columns = maxSpan
    // Tiles are square, so before any photo is on screen their width gives the row height.
    val tile = visibleItemsInfo.firstOrNull { it.index >= firstMediaItem }?.size?.height
        ?: ((viewportSize.width - (columns - 1) * mainAxisItemSpacing) / columns)
    val viewport = viewportSize.height - beforeContentPadding - afterContentPadding
    val rows =
        MediaRows(
            count,
            columns,
            (tile + mainAxisItemSpacing).toFloat(),
            mainAxisItemSpacing.toFloat(),
            viewport.toFloat()
        )
    return rows.takeIf { it.scrollPx > 0f }
}

/** Material's emphasized easing, which Flutter's fastEaseInToSlowEaseOut that Immich uses closely follows. */
private val EmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private const val FADE_MS = 300
private const val SLIDE_FRACTION = 0.3f
private val ThumbIn =
    slideInHorizontally(tween(FADE_MS, easing = EmphasizedEasing)) { (it * SLIDE_FRACTION).roundToInt() } +
        fadeIn(tween(FADE_MS, easing = EmphasizedEasing))
private val ThumbOut =
    slideOutHorizontally(tween(FADE_MS, easing = EmphasizedEasing)) { (it * SLIDE_FRACTION).roundToInt() } +
        fadeOut(tween(FADE_MS, easing = EmphasizedEasing))
private val LabelIn = fadeIn(tween(FADE_MS, easing = FastOutSlowInEasing))
private val LabelOut = fadeOut(tween(FADE_MS, easing = FastOutSlowInEasing))

private val THUMB_HEIGHT = 48.dp
private val LABEL_MAX_WIDTH = 240.dp
private val MARKER_END = 136.dp
private val MARKER_MIN_GAP = 40.dp
private const val HIDE_AFTER_MS = 800L
