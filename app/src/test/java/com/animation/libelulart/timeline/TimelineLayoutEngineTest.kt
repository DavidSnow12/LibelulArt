package com.animation.libelulart.timeline

import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.TimelineBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineLayoutEngineTest {

    @Test
    fun resolvePreviewLayout_multiDrag_preservesRelativeOffsets() {
        val anchor = block(id = 1L, timeIndex = 0, laneIndex = 0, durationUnits = 2)
        val companion = block(id = 2L, timeIndex = 2, laneIndex = 1, durationUnits = 1)
        val other = block(id = 3L, timeIndex = 8, laneIndex = 0, durationUnits = 1)

        val resolved = TimelineLayoutEngine.resolvePreviewLayout(
            blocks = listOf(anchor, companion, other),
            draggedBlockIds = setOf(anchor.id, companion.id),
            anchorBlockId = anchor.id,
            targetSlot = 4,
            targetLane = 2
        )

        assertPlacement(resolved, blockId = 1L, timeIndex = 4, laneIndex = 2)
        assertPlacement(resolved, blockId = 2L, timeIndex = 6, laneIndex = 3)
        assertPlacement(resolved, blockId = 3L, timeIndex = 8, laneIndex = 0)
    }

    @Test
    fun resolvePreviewLayout_multiDrag_clampsNegativeLaneAndTime() {
        val anchor = block(id = 10L, timeIndex = 3, laneIndex = 2, durationUnits = 1)
        val companion = block(id = 11L, timeIndex = 5, laneIndex = 4, durationUnits = 1)

        val resolved = TimelineLayoutEngine.resolvePreviewLayout(
            blocks = listOf(anchor, companion),
            draggedBlockIds = setOf(anchor.id, companion.id),
            anchorBlockId = anchor.id,
            targetSlot = -2,
            targetLane = -1
        )

        assertPlacement(resolved, blockId = 10L, timeIndex = 0, laneIndex = 0)
        assertPlacement(resolved, blockId = 11L, timeIndex = 0, laneIndex = 1)
    }

    @Test
    fun resolvePreviewLayout_multiDrag_shiftsOverlappingBlocksWithoutCorruptingOrder() {
        val left = block(id = 21L, timeIndex = 0, laneIndex = 0, durationUnits = 2)
        val anchor = block(id = 22L, timeIndex = 4, laneIndex = 0, durationUnits = 2)
        val companion = block(id = 23L, timeIndex = 6, laneIndex = 0, durationUnits = 2)
        val tail = block(id = 24L, timeIndex = 9, laneIndex = 0, durationUnits = 1)

        val resolved = TimelineLayoutEngine.resolvePreviewLayout(
            blocks = listOf(left, anchor, companion, tail),
            draggedBlockIds = setOf(anchor.id, companion.id),
            anchorBlockId = anchor.id,
            targetSlot = 1,
            targetLane = 0
        )

        assertPlacement(resolved, blockId = 21L, timeIndex = 0, laneIndex = 0)
        assertPlacement(resolved, blockId = 22L, timeIndex = 2, laneIndex = 0)
        assertPlacement(resolved, blockId = 23L, timeIndex = 4, laneIndex = 0)
        assertPlacement(resolved, blockId = 24L, timeIndex = 9, laneIndex = 0)

        val laneZero = resolved.filter { it.laneIndex == 0 }.sortedBy { it.timeIndex }
        assertTrue(laneZero.zipWithNext().all { (a, b) -> a.timeIndex <= b.timeIndex })
    }

    @Test
    fun resolvePreviewLayout_multiDragRipple_opensSpaceAtTargetAndPushesFollowingBlocks() {
        val lead = block(id = 30L, timeIndex = 0, laneIndex = 0, durationUnits = 1)
        val existing = block(id = 31L, timeIndex = 2, laneIndex = 0, durationUnits = 2)
        val anchor = block(id = 32L, timeIndex = 6, laneIndex = 0, durationUnits = 2)
        val companion = block(id = 33L, timeIndex = 8, laneIndex = 0, durationUnits = 1)
        val tail = block(id = 34L, timeIndex = 10, laneIndex = 0, durationUnits = 1)

        val resolved = TimelineLayoutEngine.resolvePreviewLayout(
            blocks = listOf(lead, existing, anchor, companion, tail),
            draggedBlockIds = setOf(anchor.id, companion.id),
            anchorBlockId = anchor.id,
            targetSlot = 2,
            targetLane = 0,
            rippleMode = true
        )

        assertPlacement(resolved, blockId = 30L, timeIndex = 0, laneIndex = 0)
        assertPlacement(resolved, blockId = 32L, timeIndex = 2, laneIndex = 0)
        assertPlacement(resolved, blockId = 33L, timeIndex = 4, laneIndex = 0)
        assertPlacement(resolved, blockId = 31L, timeIndex = 5, laneIndex = 0)
        assertPlacement(resolved, blockId = 34L, timeIndex = 10, laneIndex = 0)
    }

    @Test
    fun resolvePreviewLayout_singleDragIntoOccupiedTarget_pushesDestinationForward() {
        val anchor = block(id = 40L, timeIndex = 0, laneIndex = 0, durationUnits = 1)
        val target = block(id = 41L, timeIndex = 4, laneIndex = 1, durationUnits = 1)
        val tail = block(id = 42L, timeIndex = 5, laneIndex = 1, durationUnits = 1)

        val resolved = TimelineLayoutEngine.resolvePreviewLayout(
            blocks = listOf(anchor, target, tail),
            draggedBlockIds = setOf(anchor.id),
            anchorBlockId = anchor.id,
            targetSlot = 4,
            targetLane = 1,
            explicitSwapTargetBlockId = target.id
        )

        assertPlacement(resolved, blockId = 40L, timeIndex = 4, laneIndex = 1)
        assertPlacement(resolved, blockId = 41L, timeIndex = 5, laneIndex = 1)
        assertPlacement(resolved, blockId = 42L, timeIndex = 6, laneIndex = 1)
    }

    @Test
    fun resolvePreviewLayout_singleDragAcrossLanes_closesSourceGapAndPushesDestination() {
        val lead = block(id = 50L, timeIndex = 0, laneIndex = 0, durationUnits = 1)
        val anchor = block(id = 51L, timeIndex = 2, laneIndex = 0, durationUnits = 2)
        val sourceFollower = block(id = 52L, timeIndex = 5, laneIndex = 0, durationUnits = 1)
        val target = block(id = 53L, timeIndex = 3, laneIndex = 1, durationUnits = 1)

        val resolved = TimelineLayoutEngine.resolvePreviewLayout(
            blocks = listOf(lead, anchor, sourceFollower, target),
            draggedBlockIds = setOf(anchor.id),
            anchorBlockId = anchor.id,
            targetSlot = 3,
            targetLane = 1,
            explicitSwapTargetBlockId = target.id
        )

        assertPlacement(resolved, blockId = 50L, timeIndex = 0, laneIndex = 0)
        assertPlacement(resolved, blockId = 52L, timeIndex = 5, laneIndex = 0)
        assertPlacement(resolved, blockId = 51L, timeIndex = 3, laneIndex = 1)
        assertPlacement(resolved, blockId = 53L, timeIndex = 5, laneIndex = 1)
    }

    @Test
    fun resolvePreviewLayout_singleDragIntoEmptySlot_keepsDestinationOrder() {
        val anchor = block(id = 60L, timeIndex = 0, laneIndex = 0, durationUnits = 1)
        val target = block(id = 61L, timeIndex = 3, laneIndex = 1, durationUnits = 1)
        val tail = block(id = 62L, timeIndex = 6, laneIndex = 1, durationUnits = 1)

        val resolved = TimelineLayoutEngine.resolvePreviewLayout(
            blocks = listOf(anchor, target, tail),
            draggedBlockIds = setOf(anchor.id),
            anchorBlockId = anchor.id,
            targetSlot = 4,
            targetLane = 1,
            explicitSwapTargetBlockId = null
        )

        assertPlacement(resolved, blockId = 60L, timeIndex = 4, laneIndex = 1)
        assertPlacement(resolved, blockId = 61L, timeIndex = 3, laneIndex = 1)
        assertPlacement(resolved, blockId = 62L, timeIndex = 6, laneIndex = 1)
    }

    @Test
    fun resolvePreviewLayout_singleDragAtOrigin_isNoOpEvenWithGapsAhead() {
        val lead = block(id = 65L, timeIndex = 0, laneIndex = 0, durationUnits = 1)
        val anchor = block(id = 66L, timeIndex = 2, laneIndex = 0, durationUnits = 1)
        val far = block(id = 67L, timeIndex = 8, laneIndex = 0, durationUnits = 1)

        val resolved = TimelineLayoutEngine.resolvePreviewLayout(
            blocks = listOf(lead, anchor, far),
            draggedBlockIds = setOf(anchor.id),
            anchorBlockId = anchor.id,
            targetSlot = anchor.timeIndex,
            targetLane = anchor.laneIndex
        )

        assertPlacement(resolved, blockId = lead.id, timeIndex = 0, laneIndex = 0)
        assertPlacement(resolved, blockId = anchor.id, timeIndex = 2, laneIndex = 0)
        assertPlacement(resolved, blockId = far.id, timeIndex = 8, laneIndex = 0)
    }

    @Test
    fun resolvePreviewLayout_singleDragSameLaneIntoFreeGap_keepsFollowingFramesInPlace() {
        val dragged = block(id = 68L, timeIndex = 0, laneIndex = 0, durationUnits = 1)
        val follower = block(id = 69L, timeIndex = 6, laneIndex = 0, durationUnits = 1)
        val far = block(id = 80L, timeIndex = 10, laneIndex = 0, durationUnits = 1)
        val otherLane = block(id = 81L, timeIndex = 4, laneIndex = 1, durationUnits = 1)

        val resolved = TimelineLayoutEngine.resolvePreviewLayout(
            blocks = listOf(dragged, follower, far, otherLane),
            draggedBlockIds = setOf(dragged.id),
            anchorBlockId = dragged.id,
            targetSlot = 2,
            targetLane = 0
        )

        assertPlacement(resolved, blockId = dragged.id, timeIndex = 2, laneIndex = 0)
        assertPlacement(resolved, blockId = follower.id, timeIndex = 6, laneIndex = 0)
        assertPlacement(resolved, blockId = far.id, timeIndex = 10, laneIndex = 0)
        assertPlacement(resolved, blockId = otherLane.id, timeIndex = 4, laneIndex = 1)
    }

    @Test
    fun resolvePreviewLayout_singleDragSameLanePushesOnlyCollidedFollowers() {
        val dragged = block(id = 82L, timeIndex = 0, laneIndex = 0, durationUnits = 2)
        val collided = block(id = 83L, timeIndex = 3, laneIndex = 0, durationUnits = 1)
        val untouched = block(id = 84L, timeIndex = 8, laneIndex = 0, durationUnits = 1)

        val resolved = TimelineLayoutEngine.resolvePreviewLayout(
            blocks = listOf(dragged, collided, untouched),
            draggedBlockIds = setOf(dragged.id),
            anchorBlockId = dragged.id,
            targetSlot = 3,
            targetLane = 0
        )

        assertPlacement(resolved, blockId = dragged.id, timeIndex = 3, laneIndex = 0)
        assertPlacement(resolved, blockId = collided.id, timeIndex = 5, laneIndex = 0)
        assertPlacement(resolved, blockId = untouched.id, timeIndex = 8, laneIndex = 0)
    }

    @Test
    fun resolvePreviewLayout_singleDragPushesFollowersAndKeepsSourceLaneFramesInPlace() {
        val sourceLead = block(id = 70L, timeIndex = 0, laneIndex = 0, durationUnits = 1)
        val dragged = block(id = 71L, timeIndex = 2, laneIndex = 0, durationUnits = 2)
        val sourceTail = block(id = 72L, timeIndex = 6, laneIndex = 0, durationUnits = 1)
        val target = block(id = 73L, timeIndex = 2, laneIndex = 1, durationUnits = 1)
        val follower = block(id = 74L, timeIndex = 4, laneIndex = 1, durationUnits = 1)

        val resolved = TimelineLayoutEngine.resolvePreviewLayout(
            blocks = listOf(sourceLead, dragged, sourceTail, target, follower),
            draggedBlockIds = setOf(dragged.id),
            anchorBlockId = dragged.id,
            targetSlot = target.timeIndex,
            targetLane = target.laneIndex
        )

        assertPlacement(resolved, blockId = sourceLead.id, timeIndex = 0, laneIndex = 0)
        assertPlacement(resolved, blockId = sourceTail.id, timeIndex = 6, laneIndex = 0)
        assertPlacement(resolved, blockId = dragged.id, timeIndex = 2, laneIndex = 1)
        assertPlacement(resolved, blockId = target.id, timeIndex = 4, laneIndex = 1)
        assertPlacement(resolved, blockId = follower.id, timeIndex = 5, laneIndex = 1)
    }

    @Test
    fun centeredSlotHelpers_preserveVisibleCenterAcrossHorizontalZoom() {
        val paddingPx = 12f
        val viewportWidthPx = 360f
        val currentSlotWidthPx = 72f
        val newSlotWidthPx = 108f
        val currentScrollX = 834f

        val focusSlot = TimelineLayoutEngine.centerSlotFromViewport(
            scrollX = currentScrollX,
            viewportWidthPx = viewportWidthPx,
            paddingPx = paddingPx,
            slotWidthPx = currentSlotWidthPx
        )
        val newScrollX = TimelineLayoutEngine.scrollXForCenteredSlot(
            slot = focusSlot,
            viewportWidthPx = viewportWidthPx,
            paddingPx = paddingPx,
            slotWidthPx = newSlotWidthPx
        )
        val resolvedFocusSlot = TimelineLayoutEngine.centerSlotFromViewport(
            scrollX = newScrollX,
            viewportWidthPx = viewportWidthPx,
            paddingPx = paddingPx,
            slotWidthPx = newSlotWidthPx
        )

        assertEquals(focusSlot, resolvedFocusSlot, 0.0001f)
    }

    @Test
    fun centeredSlotHelpers_doNotBiasToFrameZeroNearTimelineStart() {
        val focusSlot = TimelineLayoutEngine.centerSlotFromViewport(
            scrollX = 90f,
            viewportWidthPx = 320f,
            paddingPx = 12f,
            slotWidthPx = 54f
        )

        assertTrue(focusSlot > 0f)
    }

    @Test
    fun scaleHorizontallyAroundMovingFocus_keepsInitialContentUnderLiveCentroid() {
        val currentScale = 0.7f
        val requestedScale = 1.4f
        val scrollX = 420f
        val initialFocusX = 160f
        val liveFocusX = 214f
        val paddingPx = 12f
        val currentSlotWidthPx = 48f

        val initialContentX = scrollX + initialFocusX
        val result = TimelineLayoutEngine.scaleHorizontallyAroundViewportFocus(
            currentScale = currentScale,
            requestedScale = requestedScale,
            scrollX = scrollX,
            focusViewportX = initialFocusX,
            viewportWidthPx = 720f,
            paddingPx = paddingPx,
            currentSlotWidthPx = currentSlotWidthPx,
            totalColumns = 80,
            minScale = 0.05f,
            maxScale = 6f,
            liveFocusViewportX = liveFocusX
        )

        val newSlotWidthPx = currentSlotWidthPx * (result.scale / currentScale)
        val expectedContentX = paddingPx + ((initialContentX - paddingPx) * (newSlotWidthPx / currentSlotWidthPx))
        assertEquals(expectedContentX, result.scrollX + liveFocusX, 0.05f)
    }

    @Test
    fun scaleHorizontallyAroundMovingFocus_doesNotShiftWhenRenderedSlotStaysTheSame() {
        val scrollX = 300f
        val initialFocusX = 120f
        val liveFocusX = 150f
        val result = TimelineLayoutEngine.scaleHorizontallyAroundViewportFocus(
            currentScale = 4f,
            requestedScale = 5.5f,
            scrollX = scrollX,
            focusViewportX = initialFocusX,
            viewportWidthPx = 640f,
            paddingPx = 12f,
            currentSlotWidthPx = 120f,
            totalColumns = 40,
            minScale = 0.05f,
            maxScale = 6f,
            liveFocusViewportX = liveFocusX,
            renderedNewSlotWidthPx = 120f
        )

        // Visual size unchanged: only the centroid translation should move scroll.
        assertEquals(scrollX - (liveFocusX - initialFocusX), result.scrollX, 0.05f)
        assertEquals(5.5f, result.scale, 0f)
    }

    @Test
    fun scaleVerticallyAroundMovingFocus_keepsInitialContentUnderLiveCentroid() {
        val currentScale = 0.6f
        val requestedScale = 1.2f
        val scrollY = 180f
        val initialFocusY = 90f
        val liveFocusY = 130f
        val paddingPx = 12f
        val rowHeight = 64f * currentScale
        val rowSpacing = 8f * currentScale

        val initialContentY = scrollY + initialFocusY
        val result = TimelineLayoutEngine.scaleVerticallyAroundViewportFocus(
            currentScale = currentScale,
            requestedScale = requestedScale,
            scrollY = scrollY,
            focusViewportY = initialFocusY,
            viewportHeightPx = 400f,
            paddingPx = paddingPx,
            currentRowHeightPx = rowHeight,
            currentRowSpacingPx = rowSpacing,
            totalRows = 12,
            minScale = 0.25f,
            maxScale = 4f,
            liveFocusViewportY = liveFocusY
        )

        val expectedContentY = paddingPx + ((initialContentY - paddingPx) * (requestedScale / currentScale))
        assertEquals(expectedContentY, result.scrollY + liveFocusY, 0.05f)
    }

    @Test
    fun scaleHorizontallyAroundViewportFocus_preservesSlotUnderGestureCentroid() {
        val currentScale = 0.62f
        val requestedScale = 0.91f
        val scrollX = 540f
        val focusViewportX = 148f
        val paddingPx = 12f
        val viewportWidthPx = 360f
        val currentSlotWidthPx = 56f

        val focusSlotBefore = TimelineLayoutEngine.slotFromViewportX(
            scrollX = scrollX,
            viewportX = focusViewportX,
            paddingPx = paddingPx,
            slotWidthPx = currentSlotWidthPx
        )

        val result = TimelineLayoutEngine.scaleHorizontallyAroundViewportFocus(
            currentScale = currentScale,
            requestedScale = requestedScale,
            scrollX = scrollX,
            focusViewportX = focusViewportX,
            viewportWidthPx = viewportWidthPx,
            paddingPx = paddingPx,
            currentSlotWidthPx = currentSlotWidthPx,
            totalColumns = 48
        )

        val newSlotWidthPx = currentSlotWidthPx * (result.scale / currentScale)
        val focusSlotAfter = TimelineLayoutEngine.slotFromViewportX(
            scrollX = result.scrollX,
            viewportX = focusViewportX,
            paddingPx = paddingPx,
            slotWidthPx = newSlotWidthPx
        )

        assertEquals(focusSlotBefore, focusSlotAfter, 0.0001f)
    }

    @Test
    fun scaleVerticallyAroundViewportFocus_preservesFocusedContentYAtGestureCentroid() {
        val currentScale = 0.58f
        val requestedScale = 0.90f
        val scrollY = 280f
        val focusViewportY = 112f
        val paddingPx = 12f
        val viewportHeightPx = 420f
        val currentRowHeightPx = 64f * currentScale
        val currentRowSpacingPx = 8f * currentScale

        val focusContentYBefore = scrollY + focusViewportY
        val focusRelativeY = (focusContentYBefore - paddingPx).coerceAtLeast(0f)
        val scaleFactor = requestedScale / currentScale

        val result = TimelineLayoutEngine.scaleVerticallyAroundViewportFocus(
            currentScale = currentScale,
            requestedScale = requestedScale,
            scrollY = scrollY,
            focusViewportY = focusViewportY,
            viewportHeightPx = viewportHeightPx,
            paddingPx = paddingPx,
            currentRowHeightPx = currentRowHeightPx,
            currentRowSpacingPx = currentRowSpacingPx,
            totalRows = 14
        )

        val expectedFocusContentY = paddingPx + (focusRelativeY * scaleFactor)
        val resolvedViewportY = expectedFocusContentY - result.scrollY

        assertEquals(focusViewportY, resolvedViewportY, 0.0001f)
    }

    @Test
    fun anchoredScaleHelpers_clampRequestedScaleToSupportedRanges() {
        val horizontal = TimelineLayoutEngine.scaleHorizontallyAroundViewportFocus(
            currentScale = 0.5f,
            requestedScale = 5f,
            scrollX = 120f,
            focusViewportX = 80f,
            viewportWidthPx = 320f,
            paddingPx = 12f,
            currentSlotWidthPx = 48f,
            totalColumns = 20
        )
        val vertical = TimelineLayoutEngine.scaleVerticallyAroundViewportFocus(
            currentScale = 0.7f,
            requestedScale = 0.1f,
            scrollY = 140f,
            focusViewportY = 90f,
            viewportHeightPx = 360f,
            paddingPx = 12f,
            currentRowHeightPx = 44.8f,
            currentRowSpacingPx = 5.6f,
            totalRows = 10
        )

        assertEquals(1f, horizontal.scale, 0f)
        assertEquals(0.35f, vertical.scale, 0f)
    }

    @Test
    fun scaleFromHorizontalGestureDelta_mapsLeftToCompressAndRightToExpand() {
        val initialScale = 0.6f
        val viewportWidthPx = 400f

        val compressed = TimelineLayoutEngine.scaleFromHorizontalGestureDelta(
            initialScale = initialScale,
            deltaX = -120f,
            viewportWidthPx = viewportWidthPx
        )
        val expanded = TimelineLayoutEngine.scaleFromHorizontalGestureDelta(
            initialScale = initialScale,
            deltaX = 120f,
            viewportWidthPx = viewportWidthPx
        )

        assertTrue(compressed < initialScale)
        assertTrue(expanded > initialScale)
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

    private fun assertPlacement(
        placements: List<TimelineBlockPlacement>,
        blockId: Long,
        timeIndex: Int,
        laneIndex: Int
    ) {
        val placement = placements.firstOrNull { it.blockId == blockId }
        assertEquals("Missing placement for block $blockId", true, placement != null)
        assertEquals(timeIndex, placement?.timeIndex)
        assertEquals(laneIndex, placement?.laneIndex)
    }
}
