package com.animation.libelulart.model

import android.graphics.Bitmap

enum class CanvasSelectionTransformMode {
    NORMAL,
    FREE_DEFORM_4_POINT
}

enum class CanvasSelectionHandleLayout {
    FOUR,
    EIGHT
}

enum class CanvasSelectionAction {
    FREE_DEFORM,
    ROTATE_CCW_90,
    ROTATE_CW_90,
    FLIP_HORIZONTAL,
    FLIP_VERTICAL,
    COPY,
    PASTE,
    CANCEL
}

data class CanvasSelectionActionRequest(
    val action: CanvasSelectionAction,
    val nonce: Long
)

data class CanvasSelectionClipboard(
    val bitmap: Bitmap,
    val originLeft: Float,
    val originTop: Float
)

/**
 * Sprint5 D-23: numeric readout of the floating selection transform
 * (bitmap / workspace space).
 */
data class SelectionNumericTransform(
    /** Top-left of the axis-aligned bounds after transform. */
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    /** Uniform-ish scale vs original local width (1 = 100%). */
    val scalePercent: Float,
    /** Rotation in degrees (from selection matrix). */
    val rotationDeg: Float,
    /** Independent X scale vs original local size (100 = no change). */
    val scaleXPercent: Float = scalePercent,
    /** Independent Y scale vs original local size (100 = no change). */
    val scaleYPercent: Float = scalePercent
)
