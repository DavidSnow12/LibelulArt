package com.animation.libelulart.timeline

import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.TimelineBlock
import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineRangeSelectionTest {

    @Test
    fun selectIntersectingBlockIds_selectsByInclusiveIntersection() {
        val blocks = listOf(
            block(id = 1L, timeIndex = 0, durationUnits = 2),
            block(id = 2L, timeIndex = 4, durationUnits = 3),
            block(id = 3L, timeIndex = 10, durationUnits = 1)
        )

        val selected = TimelineRangeSelection.selectIntersectingBlockIds(
            blocks = blocks,
            rangeStartSlot = 1,
            rangeEndSlot = 5
        )

        assertEquals(setOf(1L, 2L), selected)
    }

    @Test
    fun selectIntersectingBlockIds_handlesReverseRangeAndClampsNegative() {
        val blocks = listOf(
            block(id = 11L, timeIndex = 0, durationUnits = 1),
            block(id = 12L, timeIndex = 2, durationUnits = 2)
        )

        val selected = TimelineRangeSelection.selectIntersectingBlockIds(
            blocks = blocks,
            rangeStartSlot = 3,
            rangeEndSlot = -2
        )

        assertEquals(setOf(11L, 12L), selected)
    }

    @Test
    fun selectIntersectingBlockIds_returnsEmptyWhenNoIntersection() {
        val blocks = listOf(
            block(id = 21L, timeIndex = 5, durationUnits = 2),
            block(id = 22L, timeIndex = 9, durationUnits = 1)
        )

        val selected = TimelineRangeSelection.selectIntersectingBlockIds(
            blocks = blocks,
            rangeStartSlot = 0,
            rangeEndSlot = 2
        )

        assertEquals(emptySet<Long>(), selected)
    }

    private fun block(
        id: Long,
        timeIndex: Int,
        durationUnits: Int
    ): TimelineBlock {
        return TimelineBlock(
            id = id,
            name = "B$id",
            timeIndex = timeIndex,
            laneIndex = 0,
            zOrder = 0,
            frame = Frame(durationMultiplier = durationUnits.toFloat())
        )
    }
}
