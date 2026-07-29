package com.animation.libelulart.timeline

import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.TimelineBlock
import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineSelectionTest {

    @Test
    fun boxSelection_selectsBlocksThatIntersectRectangleAcrossLanes() {
        val blocks = listOf(
            block(id = 1L, timeIndex = 0, laneIndex = 0, durationUnits = 2),
            block(id = 2L, timeIndex = 3, laneIndex = 1, durationUnits = 2),
            block(id = 3L, timeIndex = 6, laneIndex = 3, durationUnits = 1)
        )

        val selected = TimelineBoxSelection.selectIntersectingBlockIds(
            blocks = blocks,
            slotStart = 1f,
            slotEnd = 4.5f,
            laneStart = 0f,
            laneEnd = 1.4f
        )

        assertEquals(setOf(1L, 2L), selected)
    }

    @Test
    fun boxSelection_allowsReverseDragCoordinates() {
        val blocks = listOf(
            block(id = 10L, timeIndex = 2, laneIndex = 2, durationUnits = 2),
            block(id = 11L, timeIndex = 6, laneIndex = 2, durationUnits = 1)
        )

        val selected = TimelineBoxSelection.selectIntersectingBlockIds(
            blocks = blocks,
            slotStart = 7f,
            slotEnd = 1f,
            laneStart = 3f,
            laneEnd = 1.2f
        )

        assertEquals(setOf(10L, 11L), selected)
    }

    @Test
    fun boxSelection_containMode_requiresFullEnclosure() {
        val blocks = listOf(
            block(id = 1L, timeIndex = 0, laneIndex = 0, durationUnits = 4),
            block(id = 2L, timeIndex = 1, laneIndex = 0, durationUnits = 1),
            block(id = 3L, timeIndex = 5, laneIndex = 0, durationUnits = 1)
        )
        // Marquee covers slots 0.5..3.5 fully on lane 0 — touches 1 and fully contains 2.
        val intersect = TimelineBoxSelection.selectBlockIds(
            blocks = blocks,
            slotStart = 0.5f,
            slotEnd = 3.5f,
            laneStart = 0f,
            laneEnd = 1f,
            mode = TimelineBoxSelectionMode.INTERSECT
        )
        val contain = TimelineBoxSelection.selectBlockIds(
            blocks = blocks,
            slotStart = 0.5f,
            slotEnd = 3.5f,
            laneStart = 0f,
            laneEnd = 1f,
            mode = TimelineBoxSelectionMode.CONTAIN
        )
        assertEquals(setOf(1L, 2L), intersect)
        assertEquals(setOf(2L), contain)
    }

    @Test
    fun rippleMove_pushesFollowingNeighborsInSameLane() {
        val lead = block(id = 20L, timeIndex = 0, laneIndex = 0, durationUnits = 1)
        val occupied = block(id = 21L, timeIndex = 2, laneIndex = 0, durationUnits = 2)
        val dragged = block(id = 22L, timeIndex = 6, laneIndex = 0, durationUnits = 2)
        val tail = block(id = 23L, timeIndex = 9, laneIndex = 0, durationUnits = 1)

        val resolved = TimelineLayoutEngine.resolvePreviewLayout(
            blocks = listOf(lead, occupied, dragged, tail),
            draggedBlockIds = setOf(dragged.id),
            anchorBlockId = dragged.id,
            targetSlot = 2,
            targetLane = 0,
            rippleMode = true
        )

        assertEquals(0, resolved.first { it.blockId == 20L }.timeIndex)
        assertEquals(2, resolved.first { it.blockId == 22L }.timeIndex)
        assertEquals(4, resolved.first { it.blockId == 21L }.timeIndex)
        assertEquals(9, resolved.first { it.blockId == 23L }.timeIndex)
    }

    private fun block(
        id: Long,
        timeIndex: Int,
        laneIndex: Int,
        durationUnits: Int
    ): TimelineBlock {
        return TimelineBlock(
            id = id,
            name = "Block $id",
            timeIndex = timeIndex,
            laneIndex = laneIndex,
            zOrder = laneIndex,
            frame = Frame(durationMultiplier = durationUnits.toFloat())
        )
    }
}
