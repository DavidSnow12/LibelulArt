package com.animation.libelulart.timeline

import androidx.compose.ui.geometry.Offset

data class TimelineBlockPlacement(
    val blockId: Long,
    val timeIndex: Int,
    val laneIndex: Int,
    val zOrder: Int
)

data class TimelineDragSession(
    val draggedBlockId: Long,
    val originTimeIndex: Int,
    val originLaneIndex: Int,
    val pointerOffsetInBlock: Offset = Offset.Zero,
    val previewTimeIndex: Int,
    val previewLaneIndex: Int,
    val previewResolvedLayout: List<TimelineBlockPlacement>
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
    val laneIndex: Int
)

data class TimelineViewportState(
    val scrollX: Float = 0f,
    val scrollY: Float = 0f,
    val zoom: Float = 1f
)

enum class TimelineGestureMode {
    NONE,
    PAN_LOCKED,
    ZOOM_LOCKED
}

enum class TimelineActiveInteraction {
    NONE,
    PLAYHEAD_SCRUB,
    BLOCK_DRAG,
    BLOCK_RESIZE,
    TRANSFORM_2_FINGERS
}

data class TimelineRenderState(
    val placements: List<TimelineBlockPlacement>,
    val viewport: TimelineViewportState,
    val playheadSlot: Float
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
