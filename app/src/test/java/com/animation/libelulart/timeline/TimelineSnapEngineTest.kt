package com.animation.libelulart.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineSnapEngineTest {

    @Test
    fun snapSlot_pullsToNearestCandidateWithinThreshold() {
        val candidates = listOf(
            TimelineSnapEngine.SnapCandidate(0, "a"),
            TimelineSnapEngine.SnapCandidate(10, "b", priority = 5),
            TimelineSnapEngine.SnapCandidate(20, "c")
        )
        val result = TimelineSnapEngine.snapSlot(
            rawSlot = 10.3f,
            candidates = candidates,
            thresholdSlots = 0.5f
        )
        assertTrue(result.snapped)
        assertEquals(10, result.slot)
        assertEquals("b", result.label)
    }

    @Test
    fun snapSlot_prefersHigherPriorityOnTie() {
        val candidates = listOf(
            TimelineSnapEngine.SnapCandidate(5, "block", priority = 10),
            TimelineSnapEngine.SnapCandidate(5, "playhead", priority = 40)
        )
        val result = TimelineSnapEngine.snapSlot(rawSlot = 5.1f, candidates = candidates)
        assertEquals("playhead", result.label)
    }

    @Test
    fun snapSlot_noSnapOutsideThreshold() {
        val result = TimelineSnapEngine.snapSlot(
            rawSlot = 4.0f,
            candidates = listOf(TimelineSnapEngine.SnapCandidate(10)),
            thresholdSlots = 0.4f
        )
        assertFalse(result.snapped)
        assertEquals(4, result.slot)
    }

    @Test
    fun nearestFreeSlot_walksOutwardFromDesired() {
        val free = TimelineSnapEngine.nearestFreeSlot(
            desired = 5,
            occupied = setOf(5, 6, 4),
            minSlot = 0,
            maxSlot = 10
        )
        assertEquals(3, free)
    }

    @Test
    fun nearestFreeSlot_returnsNullWhenFull() {
        val free = TimelineSnapEngine.nearestFreeSlot(
            desired = 1,
            occupied = setOf(0, 1, 2),
            minSlot = 0,
            maxSlot = 2
        )
        assertNull(free)
    }

    @Test
    fun buildCandidates_mergesSourcesAndExcludes() {
        val candidates = TimelineSnapEngine.buildCandidates(
            blockEdges = listOf(0, 4),
            markerSlots = listOf(2),
            cameraSlots = listOf(4),
            playheadSlot = 3,
            excludeSlots = setOf(4)
        )
        val slots = candidates.map { it.slot }.toSet()
        assertTrue(0 in slots)
        assertTrue(2 in slots)
        assertTrue(3 in slots)
        assertFalse(4 in slots)
    }
}
