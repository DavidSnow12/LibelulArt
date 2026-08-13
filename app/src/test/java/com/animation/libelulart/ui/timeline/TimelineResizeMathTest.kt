package com.animation.libelulart.ui.timeline

import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineResizeMathTest {

    @Test
    fun fingerWindowY_addsHandleTopAndLocalY() {
        assertEquals(240f, timelineFingerWindowY(handleWindowTop = 200f, localY = 40f), 0.001f)
    }

    @Test
    fun heightDelta_growsWhenFingerMovesUp() {
        val start = 800f
        val afterHandleMoved = timelineFingerWindowY(handleWindowTop = 790f, localY = 24f)
        // Handle moved up 10px and local Y grew 10px: finger is still at 814? 
        // start finger was 200+14=214 if we use different numbers.
        val stillFinger = timelineFingerWindowY(handleWindowTop = 190f, localY = 24f)
        val originalFinger = timelineFingerWindowY(handleWindowTop = 200f, localY = 14f)
        assertEquals(originalFinger, stillFinger, 0.001f)
        assertEquals(0f, timelineHeightDeltaFromFingerWindow(originalFinger, stillFinger), 0.001f)
        assertEquals(start, start + timelineHeightDeltaFromFingerWindow(originalFinger, stillFinger), 0.001f)
    }

    @Test
    fun heightDelta_matchesFingerTravelInWindowSpace() {
        val startFinger = 700f
        val movedUp = 640f
        assertEquals(60f, timelineHeightDeltaFromFingerWindow(startFinger, movedUp), 0.001f)
        assertEquals(-25f, timelineHeightDeltaFromFingerWindow(startFinger, 725f), 0.001f)
    }

    @Test
    fun appliedDelta_selfCorrectsIfOneSampleIsStale() {
        val startFinger = 700f
        var applied = 0f
        val stale = timelineHeightDeltaFromFingerWindow(startFinger, 690f)
        val step1 = stale - applied
        applied = stale
        assertEquals(10f, step1, 0.001f)
        val corrected = timelineHeightDeltaFromFingerWindow(startFinger, 640f)
        val step2 = corrected - applied
        applied = corrected
        assertEquals(50f, step2, 0.001f)
        assertEquals(60f, applied, 0.001f)
    }

    @Test
    fun coerceTimelineHeightPx_clampsToRange() {
        assertEquals(80f, coerceTimelineHeightPx(10f, minPx = 80f, maxPx = 400f), 0f)
        assertEquals(400f, coerceTimelineHeightPx(900f, minPx = 80f, maxPx = 400f), 0f)
        assertEquals(160f, coerceTimelineHeightPx(160f, minPx = 80f, maxPx = 400f), 0f)
    }
}
