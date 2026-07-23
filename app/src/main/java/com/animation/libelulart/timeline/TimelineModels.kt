package com.animation.libelulart.timeline

import androidx.compose.ui.geometry.Offset
import com.animation.libelulart.model.TimelineBlock

data class TimelineBlockPlacement(
    val blockId: Long,
    val timeIndex: Int,
    val laneIndex: Int,
    val zOrder: Int
)

data class TimelineDragSession(
    val draggedBlockId: Long,
    val draggedBlockIds: Set<Long> = setOf(draggedBlockId),
    val anchorBlockId: Long = draggedBlockId,
    val originTimeIndex: Int,
    val originLaneIndex: Int,
    val relativeOffsetsByBlockId: Map<Long, TimelineBlockRelativeOffset> = emptyMap(),
    val pointerOffsetInBlock: Offset = Offset.Zero,
    val previewTimeIndex: Int,
    val previewLaneIndex: Int,
    /**
     * Sub-pixel visual position while dragging (Dreams-like continuous slide).
     * Integer [previewTimeIndex]/[previewLaneIndex] are the snap targets used
     * for collision layout; these floats drive the on-screen ghost.
     */
    val visualTimeSlot: Float = previewTimeIndex.toFloat(),
    val visualLane: Float = previewLaneIndex.toFloat(),
    val hoveredSwapTargetBlockId: Long? = null,
    val previewResolvedLayout: List<TimelineBlockPlacement>
)

data class TimelineBlockRelativeOffset(
    val timeOffset: Int,
    val laneOffset: Int
)

data class TimelineScrubSession(
    val scrubSlot: Float,
    val playheadDragAnchorPx: Float = 0f,
    val initialSlot: Float = scrubSlot
)

data class TimelineResizeSession(
    val blockId: Long,
    val startTimeIndex: Int,
    val initialDurationUnits: Int,
    val anchorLeftContentX: Float,
    val initialPointerContentX: Float,
    val laneIndex: Int,
    val resizedBlockIds: Set<Long> = setOf(blockId),
    val initialBlockStatesById: Map<Long, TimelineResizeBlockState> = emptyMap()
)

data class TimelineResizeBlockState(
    val timeIndex: Int,
    val laneIndex: Int,
    val zOrder: Int,
    val durationUnits: Int
)

data class TimelineBoxSelectionSession(
    val startSlot: Float,
    val startLane: Float,
    val currentSlot: Float,
    val currentLane: Float
)

enum class TimelineRangeHandle {
    START,
    END
}

data class TimelineViewportState(
    val scrollX: Float = 0f,
    val scrollY: Float = 0f,
    val zoom: Float = 1f
)

enum class TimelineActiveInteraction {
    NONE,
    PLAYHEAD_SCRUB,
    BLOCK_DRAG,
    BLOCK_RESIZE,
    NAVIGATION_GESTURE
}

enum class TimelineDetailMode {
    DETAILED,
    COMPACT,
    MINIMAL
}

data class TimelineRenderState(
    val placements: List<TimelineBlockPlacement>,
    val visiblePlacements: List<TimelineBlockPlacement> = placements,
    val blocksById: Map<Long, TimelineBlock> = emptyMap(),
    val previewableBlockIds: Set<Long> = emptySet(),
    val detailMode: TimelineDetailMode = TimelineDetailMode.DETAILED,
    val viewport: TimelineViewportState,
    val playheadSlot: Float,
    val totalColumns: Int = 1,
    val totalRows: Int = 3,
    val firstVisibleColumn: Int = 0,
    val lastVisibleColumn: Int = 0,
    val firstVisibleRow: Int = 0,
    val lastVisibleRow: Int = 0
)

data class TimelineGeometry(
    val slotWidthPx: Float,
    val rowHeightPx: Float,
    val rowSpacingPx: Float,
    val paddingPx: Float
)

data class TimelineBlockHit(
    val blockId: Long,
    val placement: TimelineBlockPlacement,
    val leftPx: Float,
    val topPx: Float,
    val widthPx: Float,
    val heightPx: Float
) {
    val rightPx: Float get() = leftPx + widthPx
    val bottomPx: Float get() = topPx + heightPx
}
