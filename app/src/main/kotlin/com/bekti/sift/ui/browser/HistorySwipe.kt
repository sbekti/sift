package com.bekti.sift.ui.browser

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.bekti.sift.R
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Swiping sideways across [content] goes [onBack] to the right and [onForward] to the left, as in Chrome and
 * iOS, where there is somewhere to go. The folder follows at [FRICTION] of the finger, as a photo does past the
 * first or last one, with an arrow in the gap. Letting go after the finger went [DISTANCE] goes there, with a
 * tick as it passes that point; less springs back. The screen's edges stay the system's Back gesture.
 */
@Composable
fun HistorySwipe(onBack: (() -> Unit)?, onForward: (() -> Unit)?, content: @Composable () -> Unit) {
    val back by rememberUpdatedState(onBack)
    val forward by rememberUpdatedState(onForward)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val distance = with(LocalDensity.current) { DISTANCE.toPx() }
    var travel by remember { mutableFloatStateOf(0f) }
    var springBack by remember { mutableStateOf<Job?>(null) }

    fun release() {
        val go = when {
            travel >= distance -> back
            travel <= -distance -> forward
            else -> null
        }
        if (go != null) {
            travel = 0f
            go()
        } else {
            springBack = scope.launch { animate(travel, 0f) { value, _ -> travel = value } }
        }
    }

    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragStart = { springBack?.cancel() },
                onDragEnd = ::release,
                onDragCancel = ::release
            ) { change, amount ->
                // Only towards a folder there is to go to.
                val next = (travel + amount).coerceIn(
                    if (forward != null) -Float.MAX_VALUE else 0f,
                    if (back != null) Float.MAX_VALUE else 0f
                )
                if (next == travel) return@detectHorizontalDragGestures
                change.consume()
                if ((abs(travel) >= distance) != (abs(next) >= distance)) {
                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                }
                travel = next
            }
        }
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationX = travel * FRICTION }) { content() }
        if (travel != 0f) {
            val armed = abs(travel) >= distance
            val colors = MaterialTheme.colorScheme
            Surface(
                shape = CircleShape,
                color = if (armed) colors.primary else colors.secondaryContainer,
                modifier = Modifier
                    .align(if (travel > 0) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 8.dp)
                    .offset {
                        // Centred in the gap the folder leaves, once the gap is wide enough for it.
                        val gap = abs(travel) * FRICTION
                        val inset = ((gap - ARROW_SIZE.toPx()) / 2 - 8.dp.toPx()).coerceAtLeast(0f)
                        IntOffset(if (travel > 0) inset.roundToInt() else -inset.roundToInt(), 0)
                    }
                    .size(ARROW_SIZE)
                    .graphicsLayer { alpha = (abs(travel) / distance).coerceAtMost(1f) }
            ) {
                Icon(
                    painterResource(R.drawable.ic_arrow_back),
                    contentDescription = null,
                    tint = if (armed) colors.onPrimary else colors.onSecondaryContainer,
                    modifier = Modifier.padding(8.dp).graphicsLayer { if (travel < 0) scaleX = -1f }
                )
            }
        }
    }
}

/** As the viewer's swipe past its first or last photo, so the two feel alike. */
private const val FRICTION = 0.5f
private val DISTANCE = 150.dp
private val ARROW_SIZE = 40.dp
