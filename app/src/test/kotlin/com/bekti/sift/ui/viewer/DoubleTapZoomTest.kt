package com.bekti.sift.ui.viewer

import org.junit.Assert.assertEquals
import org.junit.Test

class DoubleTapZoomTest {
    @Test
    fun goesFromFitToFillTo100PercentAndBack() {
        // A large landscape photo on a portrait screen.
        assertEquals(0.5f, nextZoomStep(0.2f, fit = 0.2f, fill = 0.5f, maxZoom = 2f))
        assertEquals(1f, nextZoomStep(0.5f, fit = 0.2f, fill = 0.5f, maxZoom = 2f))
        assertEquals(0.2f, nextZoomStep(1f, fit = 0.2f, fill = 0.5f, maxZoom = 2f))
    }

    @Test
    fun skipsStepsThatWouldNotChangeTheZoom() {
        // The photo already fills the screen at fit.
        assertEquals(1f, nextZoomStep(0.4f, fit = 0.4f, fill = 0.4f, maxZoom = 2f))
        // A small photo, shown larger than 100% at fit, which is also as far as it zooms.
        assertEquals(2f, nextZoomStep(2f, fit = 2f, fill = 3f, maxZoom = 2f))
    }

    @Test
    fun goesDownTo100PercentAfterFillWhenFillIsLarger() {
        assertEquals(1.5f, nextZoomStep(0.8f, fit = 0.8f, fill = 1.5f, maxZoom = 2f))
        assertEquals(1f, nextZoomStep(1.5f, fit = 0.8f, fill = 1.5f, maxZoom = 2f))
        assertEquals(0.8f, nextZoomStep(1f, fit = 0.8f, fill = 1.5f, maxZoom = 2f))
    }

    @Test
    fun keepsStepsWithinTheMaximumZoom() {
        assertEquals(2f, nextZoomStep(0.1f, fit = 0.1f, fill = 3f, maxZoom = 2f))
    }

    @Test
    fun aPinchedZoomGoesBackToFit() {
        assertEquals(0.2f, nextZoomStep(0.73f, fit = 0.2f, fill = 0.5f, maxZoom = 2f))
    }
}
