package com.animation.libelulart.data.brush

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushSizeTuningTest {

    @Test
    fun sliderMapping_coversProfessionalRangeWithFineLowEndControl() {
        assertEquals(MIN_BRUSH_SIZE, brushSizeFromSlider(0f), 0.0001f)
        assertEquals(MAX_BRUSH_SIZE_PRO, brushSizeFromSlider(1f), 0.0001f)

        val quarter = brushSizeFromSlider(0.25f)
        val half = brushSizeFromSlider(0.5f)
        val threeQuarter = brushSizeFromSlider(0.75f)

        assertTrue(quarter in 3f..15f)
        assertTrue(half in 35f..60f)
        assertTrue(threeQuarter in 95f..120f)
        assertTrue(quarter < half)
        assertTrue(half < threeQuarter)
    }

    @Test
    fun sliderInverse_roundTripsWithinReasonableTolerance() {
        val samples = listOf(1f, 6f, 18f, 50f, 100f, 160f, 200f)
        samples.forEach { size ->
            val roundTrip = brushSizeFromSlider(brushSizeToSlider(size))
            assertEquals(size, roundTrip, 0.001f)
        }
    }

    @Test
    fun largeBrushProgress_startsAfterLegacyRangeAndReachesOneAtProMax() {
        assertEquals(0f, largeBrushProgress(LEGACY_MAX_BRUSH_SIZE), 0.0001f)
        assertTrue(largeBrushProgress(120f) > 0.35f)
        assertEquals(1f, largeBrushProgress(MAX_BRUSH_SIZE_PRO), 0.0001f)
    }
}
