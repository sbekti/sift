package com.bekti.sift.ui.browser

import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.bekti.sift.source.Media
import com.bekti.sift.source.SortBy
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * A handle on the right edge for moving through a long grid fast, as in Immich. It shows while the grid scrolls;
 * dragging it moves through [media] in step with the finger, with a label of what is there in the current sort,
 * [by], and a light tick each time the label changes. [firstMediaItem] is the grid index of the first of [media].
 */
@Composable
fun Scrubber(grid: LazyGridState, media: List<Media>, firstMediaItem: Int, by: SortBy, modifier: Modifier = Modifier) {
    val visibleCount by remember { derivedStateOf { grid.layoutInfo.visibleItemsInfo.size } }
    // Only worth it when the grid is several screens long.
    if (visibleCount == 0 || media.size < visibleCount * LONG_GRID_SCREENS) return
    val label = rememberLabel(by)
    val haptics = LocalHapticFeedback.current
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
    val scrolled by remember(media, firstMediaItem) {
        derivedStateOf {
            val last = (media.size - visibleCount).coerceAtLeast(1)
            ((grid.firstVisibleItemIndex - firstMediaItem).toFloat() / last).coerceIn(0f, 1f)
        }
    }
    val fraction = dragging ?: scrolled
    val index = (fraction * (media.size - 1)).roundToInt()
    val text = label(media[index])
    if (dragging != null) {
        LaunchedEffect(index) { grid.scrollToItem(firstMediaItem + index) }
        LaunchedEffect(text) { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    }

    BoxWithConstraints(modifier.fillMaxHeight().width(TRACK_WIDTH)) {
        val trackPx = with(LocalDensity.current) { (maxHeight - THUMB_HEIGHT).toPx() }
        AnimatedVisibility(shown, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .width(TRACK_WIDTH)
                    .pointerInput(media, trackPx) {
                        detectVerticalDragGestures(
                            onDragStart = { dragging = (it.y / trackPx).coerceIn(0f, 1f) },
                            onDragEnd = { dragging = null },
                            onDragCancel = { dragging = null }
                        ) { change, _ ->
                            change.consume()
                            dragging = (change.position.y / trackPx).coerceIn(0f, 1f)
                        }
                    }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset { IntOffset(0, (fraction * trackPx).roundToInt()) }
                ) {
                    if (dragging != null) {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shadowElevation = 3.dp,
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Text(
                                text,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shadowElevation = 3.dp,
                        modifier = Modifier.size(THUMB_WIDTH, THUMB_HEIGHT)
                    ) {}
                }
            }
        }
    }
}

/** What the scrubber says about a photo in each sort: its month, name, size, or type. */
@Composable
private fun rememberLabel(by: SortBy): (Media) -> String {
    val context = LocalContext.current
    return remember(by, context) {
        when (by) {
            SortBy.Taken, SortBy.Modified -> {
                val locale = Locale.getDefault()
                val month = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMyyyy"), locale)
                val zone = ZoneId.systemDefault()
                val format = { seconds: Long -> month.format(Instant.ofEpochSecond(seconds).atZone(zone)) }
                if (by ==
                    SortBy.Taken
                ) {
                    { media -> format(media.taken ?: media.modified) }
                } else {
                    { media -> format(media.modified) }
                }
            }

            SortBy.Name -> { media -> media.name }

            SortBy.Size -> { media -> Formatter.formatShortFileSize(context, media.size) }

            SortBy.Type -> { media -> media.name.substringAfterLast('.', "").uppercase() }
        }
    }
}

private val TRACK_WIDTH = 48.dp
private val THUMB_WIDTH = 8.dp
private val THUMB_HEIGHT = 48.dp
private const val LONG_GRID_SCREENS = 3
private const val HIDE_AFTER_MS = 1500L
