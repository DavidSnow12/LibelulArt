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
    COMMIT,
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
