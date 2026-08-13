package com.animation.libelulart.model

/**
 * How the project reference / tracing image is presented in the editor.
 * Never exported with the animation.
 */
enum class ReferenceDisplayMode {
    /** Floating magnifier-style window over the editor (pan/zoom inside). */
    FLOATING,
    /** Placed on the stage/canvas; can be moved and scaled like a guide layer. */
    CANVAS
}

/**
 * Editor-only placement of the tracing image. Serialized in project.json
 * so reopen restores window/canvas transforms; never composited into export.
 */
data class ReferenceOverlayState(
    var enabled: Boolean = false,
    var opacity: Float = 0.45f,
    var onTop: Boolean = false,
    var displayMode: ReferenceDisplayMode = ReferenceDisplayMode.FLOATING,
    var floatLeftFrac: Float = 0.56f,
    var floatTopFrac: Float = 0.06f,
    var floatWidthFrac: Float = 0.40f,
    var floatHeightFrac: Float = 0.44f,
    var floatZoom: Float = 1f,
    var floatPanX: Float = 0f,
    var floatPanY: Float = 0f,
    var canvasOffsetX: Float = 0f,
    var canvasOffsetY: Float = 0f,
    var canvasScale: Float = 1f
)
