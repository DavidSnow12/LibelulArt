package com.animation.libelulart.ui.timeline

import androidx.compose.ui.unit.dp

/**
 * Sprint2 T-26: shared timeline layout metrics / gesture thresholds.
 * Extracted from [Timeline] so lane files and helpers can share one source of truth.
 */
internal val RULER_HEIGHT = 22.dp
/** Sprint2 T-8/T-17: diamond markers lane (name/color edit on long-press). */
internal val MARKER_LANE_HEIGHT = 16.dp
internal val CAMERA_LANE_HEIGHT = 18.dp
/** Sprint2 T-23: collapsed camera lane when empty (invite / always visible). */
internal val CAMERA_LANE_COLLAPSED_HEIGHT = 5.dp
/** Unused header strip. Waveform lives on the imported audio block. */
internal val AUDIO_LANE_HEIGHT = 0.dp
/** Sprint2 T-25: minimum range-handle touch target (Material / a11y). */
internal val TIMELINE_MIN_TOUCH_TARGET = 44.dp
/** Sprint2 T-19: ruler grows slightly for dual-row timecode when zoomed out. */
internal val RULER_HEIGHT_DUAL = 28.dp
/** Sprint2 T-10: block label-color palette (0 = default / no strip). */
internal val BLOCK_LABEL_COLOR_PALETTE = listOf(
    0,
    0xFFE53935.toInt(),
    0xFFFB8C00.toInt(),
    0xFFFDD835.toInt(),
    0xFF43A047.toInt(),
    0xFF1E88E5.toInt(),
    0xFF8E24AA.toInt(),
    0xFFEC407A.toInt()
)
/** Marker diamond colors for edit dialog. */
internal val MARKER_COLOR_PRESETS = listOf(
    0xFFFFD700.toInt(),
    0xFFFF6B8A.toInt(),
    0xFFFF9F43.toInt(),
    0xFF6BCB77.toInt(),
    0xFF4D96FF.toInt(),
    0xFFB983FF.toInt(),
    0xFFFFFFFF.toInt(),
    0xFFFF5252.toInt()
)
internal val TIMELINE_ROW_HEIGHT = 56.dp
internal val TIMELINE_GRID_PADDING = 6.dp
internal val TIMELINE_VERTICAL_SPACING = 4.dp
/** Empty-surface long-press → Camera/Audio menu. Faster than system default. */
internal const val TIMELINE_ADD_TRACK_LONG_PRESS_MS = 320L
/**
 * Hold still on a block this long to start moving the block.
 * A quicker swipe pans the timeline instead (1-finger navigation).
 */
internal const val TIMELINE_BLOCK_DRAG_LONG_PRESS_MS = 300L
/** Finger can drift this far (px) without cancelling the long-press. */
internal const val TIMELINE_LONG_PRESS_SLOP_PX = 22f
/** Empty marker-lane tap: ignore if the finger slid this far. */
internal const val MARKER_PLACE_TAP_SLOP_PX = 16f
internal val FPS_PRESETS = listOf(8, 12, 24, 30)
internal val TIMELINE_BUTTON_SIZE = 40.dp
internal val PLAYHEAD_HIT_WIDTH = 32.dp
internal val PLAYHEAD_GRIP_WIDTH = 16.dp
internal val PLAYHEAD_GRIP_HEIGHT = 9.dp
internal val ONION_COLOR_PRESETS = listOf(
    0xFFFF6B8A,
    0xFFFF9F43,
    0xFFFFE66D,
    0xFF6BCB77,
    0xFF4D96FF,
    0xFFB983FF,
    0xFF000000
)
internal val BLOCK_DRAG_EXCLUSION = 18.dp
internal val TIMELINE_AUTO_SCROLL_EDGE = 40.dp
internal val TIMELINE_AUTO_SCROLL_STEP = 14.dp
internal val BLOCK_RESIZE_HIT_WIDTH = 28.dp
internal val BLOCK_RESIZE_DRAG_THRESHOLD = 4.dp
internal val TIMELINE_RANGE_HANDLE_WIDTH = 14.dp
internal val TIMELINE_RANGE_HANDLE_HEIGHT = 36.dp
internal val TIMELINE_RANGE_HANDLE_HIT_PADDING = 10.dp
internal const val TIMELINE_MIN_OVERVIEW_SCALE_X = 0.05f
internal const val TIMELINE_MAX_OVERVIEW_SCALE_X = 6.0f
internal const val TIMELINE_MIN_OVERVIEW_SCALE_Y = 0.25f
internal const val TIMELINE_MAX_OVERVIEW_SCALE_Y = 4.0f
internal const val TIMELINE_PAN_X_STEP_DEADZONE_PX = 0f
internal const val TIMELINE_PAN_Y_STEP_DEADZONE_PX = 0f
/** How far a finger must move before 1-finger pan engages (snappy but not accidental). */
internal const val TIMELINE_ONE_FINGER_PAN_START_THRESHOLD_PX = 4f
internal const val TIMELINE_SCROLL_X_SMOOTHING = 1f
internal const val TIMELINE_SCROLL_Y_SMOOTHING = 1f
internal const val TIMELINE_PINCH_ZOOM_LOCK_THRESHOLD = 0.015f
internal const val TIMELINE_BLOCK_DRAG_SLOP_PX = 6f

/** Window Y of a pointer from the handle's window top + local Y. */
internal fun timelineFingerWindowY(handleWindowTop: Float, localY: Float): Float =
    handleWindowTop + localY

/**
 * Height delta so the timeline top follows the finger. Finger moving up
 * (smaller window Y) increases height. Independent of the handle moving.
 */
internal fun timelineHeightDeltaFromFingerWindow(
    previousFingerWindowY: Float,
    currentFingerWindowY: Float
): Float = previousFingerWindowY - currentFingerWindowY

internal fun coerceTimelineHeightPx(heightPx: Float, minPx: Float, maxPx: Float): Float =
    heightPx.coerceIn(minPx, maxPx)

/**
 * Sprint2 T-12: single source of truth for horizontal slot-width zoom clamps.
 * Used by pinch zoom, layout engine, and detail-mode thresholds.
 */
internal object TimelineZoomLimits {
    const val MIN_SLOT_WIDTH_PX = 8f
    const val MAX_SLOT_WIDTH_PX = 120f
    /** Below this → minimal chrome (no labels). */
    const val DETAIL_MINIMAL_BELOW_PX = 24f
    /** Below this (and ≥ minimal) → compact. */
    const val DETAIL_COMPACT_BELOW_PX = 48f

    fun clampSlotWidthPx(px: Float): Float =
        px.coerceIn(MIN_SLOT_WIDTH_PX, MAX_SLOT_WIDTH_PX)
}
