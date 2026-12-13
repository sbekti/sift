package com.bekti.sift.ui.viewer

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.max
import me.saket.telephoto.ExperimentalTelephotoApi
import me.saket.telephoto.zoomable.DoubleClickToZoomListener
import me.saket.telephoto.zoomable.Viewport
import me.saket.telephoto.zoomable.ZoomableState
import me.saket.telephoto.zoomable.spatial.CoordinateSpace

/** A double tap zooms to the [nextZoomStep], around the point tapped. */
@OptIn(ExperimentalTelephotoApi::class)
object StepZoomOnDoubleClick : DoubleClickToZoomListener {
    override suspend fun onDoubleClick(state: ZoomableState, centroid: Offset) {
        val transformation = state.contentTransformation.takeIf { it.isSpecified } ?: return
        val scale = transformation.scale.scaleX
        val shown = with(state.coordinateSystem) {
            contentBounds(clipToViewport = false).rectIn(CoordinateSpace.Viewport).size
        }
        val viewport = state.coordinateSystem.viewportSize
        val fill = scale * max(viewport.width / shown.width, viewport.height / shown.height)
        val fit = transformation.scaleMetadata.initialScale.scaleX
        val next = nextZoomStep(scale, fit, fill, state.zoomSpec.maximum.factor)
        if (next != scale) state.zoomTo(next, centroid)
    }
}

/**
 * The zoom a double tap goes to from [current], in this order: [fit] to the screen, then [fill] it, then
 * 100%, then [fit] again. Steps are kept between [fit] and [maxZoom], those that would not change the zoom are
 * skipped, and a zoom between steps, as a pinch leaves it, goes back to [fit]. Zooms are scales of the
 * photo's own pixels.
 */
fun nextZoomStep(current: Float, fit: Float, fill: Float, maxZoom: Float): Float {
    val steps = listOf(fit, fill, 1f).map { it.coerceIn(fit, max(fit, maxZoom)) }
    fun same(a: Float, b: Float) = abs(a - b) <= b * 0.01f
    val at = steps.indexOfFirst { same(it, current) }
    if (at < 0) return fit
    return (1..steps.size).map { steps[(at + it) % steps.size] }.firstOrNull { !same(it, current) } ?: current
}
