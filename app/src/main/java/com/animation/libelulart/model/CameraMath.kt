package com.animation.libelulart.model

import android.graphics.Matrix
import kotlin.math.abs

/**
 * Pure camera sampling and matrix helpers (Fase 9 / Dreams-like camera v2).
 *
 * Models the camera as a **framing window** over the stage, mirroring
 * Procreate Dreams 2 semantics: the camera defines a rectangular window of
 * the stage that will fill the output frame. Pan/zoom/rotate act on the
 * window (not on the content), so the artist "moves the lens" — content
 * stays put on the canvas, the framing rectangle slides over it. Drag
 * follows the finger: gesture rightward moves the window right.
 *
 * Interpolation between keyframes uses a smooth cubic ease-in-out curve
 * (Procreate Dreams' default between two Move & Scale keys) instead of a
 * raw linear lerp, so camera moves have natural acceleration/deceleration.
 * Empty keyframe list → identity sample (full stage, no transform).
 */
object CameraMath {

    val IDENTITY: CameraSample = CameraSample()

    /** Symmetric zoom clamp used by every path (perform, keyframe, export). */
    const val MIN_ZOOM: Float = 0.05f
    const val MAX_ZOOM: Float = 16f

    /**
     * Linear-normalised [0,1] -> [0,1] smoothstep (ease-in/out) curve.
     * 0 and 1 are fixed points; first derivative is zero at the ends so
     * starts/stops are smooth (matches Dreams' default middle easing).
     */
    private fun smooth(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    private fun easeIn(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c
    }

    private fun easeOut(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return 1f - (1f - c) * (1f - c)
    }

    /**
     * Maps linear segment progress through [interpolation] on the left key.
     * HOLD keeps the left pose until the right key (cut).
     * For [CameraInterpolation.BEZIER], pass control points via the overload
     * that accepts a [CameraKeyframe].
     */
    fun applyInterpolation(linearT: Float, interpolation: CameraInterpolation): Float {
        return applyInterpolation(
            linearT = linearT,
            interpolation = interpolation,
            easeX1 = 0.42f,
            easeY1 = 0f,
            easeX2 = 0.58f,
            easeY2 = 1f
        )
    }

    fun applyInterpolation(linearT: Float, keyframe: CameraKeyframe): Float {
        return applyInterpolation(
            linearT = linearT,
            interpolation = keyframe.interpolation,
            easeX1 = keyframe.easeX1,
            easeY1 = keyframe.easeY1,
            easeX2 = keyframe.easeX2,
            easeY2 = keyframe.easeY2
        )
    }

    fun applyInterpolation(
        linearT: Float,
        interpolation: CameraInterpolation,
        easeX1: Float,
        easeY1: Float,
        easeX2: Float,
        easeY2: Float
    ): Float {
        val t = linearT.coerceIn(0f, 1f)
        return when (interpolation) {
            CameraInterpolation.SMOOTH -> smooth(t)
            CameraInterpolation.LINEAR -> t
            CameraInterpolation.HOLD -> if (t >= 1f) 1f else 0f
            CameraInterpolation.EASE_IN -> easeIn(t)
            CameraInterpolation.EASE_OUT -> easeOut(t)
            CameraInterpolation.BEZIER -> cubicBezierEase(t, easeX1, easeY1, easeX2, easeY2)
        }
    }

    /**
     * T-6: CSS-style cubic-bezier unit curve. Control X is clamped to [0,1];
     * Y may overshoot for bounce-like feels.
     */
    fun cubicBezierEase(
        linearT: Float,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float
    ): Float {
        val t = linearT.coerceIn(0f, 1f)
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f
        val cx1 = x1.coerceIn(0f, 1f)
        val cx2 = x2.coerceIn(0f, 1f)
        // Newton–Raphson: find s where Bx(s) ≈ t, then return By(s).
        var s = t
        repeat(10) {
            val x = cubicBezierCoord(s, cx1, cx2)
            val dx = cubicBezierDeriv(s, cx1, cx2)
            if (abs(dx) < 1e-6f) return@repeat
            s = (s - (x - t) / dx).coerceIn(0f, 1f)
        }
        return cubicBezierCoord(s, y1, y2)
    }

    /** B(s) for P0=0, P1=c1, P2=c2, P3=1. */
    private fun cubicBezierCoord(s: Float, c1: Float, c2: Float): Float {
        val u = 1f - s
        return 3f * u * u * s * c1 + 3f * u * s * s * c2 + s * s * s
    }

    private fun cubicBezierDeriv(s: Float, c1: Float, c2: Float): Float {
        val u = 1f - s
        return 3f * u * u * c1 + 6f * u * s * (c2 - c1) + 3f * s * s * (1f - c2)
    }

    /**
     * Samples the camera pose at [frameIndex] from [keyframes].
     * Keyframes need not be pre-sorted. Curve between neighbors comes from
     * the left key's [CameraKeyframe.interpolation] (and T-6 per-axis overrides).
     */
    fun sampleCamera(
        keyframes: List<CameraKeyframe>,
        frameIndex: Int
    ): CameraSample = sampleCamera(keyframes, frameIndex.toFloat())

    /**
     * Fractional-slot sampling for live playhead scrub (sub-frame camera preview).
     */
    fun sampleCamera(
        keyframes: List<CameraKeyframe>,
        frameSlot: Float
    ): CameraSample {
        if (keyframes.isEmpty()) return IDENTITY
        val sorted = if (keyframes.size <= 1) keyframes else keyframes.sortedBy { it.timeSlot }
        val slot = frameSlot.coerceAtLeast(0f)
        if (slot <= sorted.first().timeSlot.toFloat()) return sorted.first().toSample()
        if (slot >= sorted.last().timeSlot.toFloat()) return sorted.last().toSample()
        var i = 0
        while (i < sorted.lastIndex && sorted[i + 1].timeSlot.toFloat() < slot) i++
        val a = sorted[i]
        val b = sorted[i + 1]
        val span = (b.timeSlot - a.timeSlot).coerceAtLeast(1).toFloat()
        val linear = ((slot - a.timeSlot.toFloat()) / span).coerceIn(0f, 1f)
        // T-6: pan uses main curve; zoom / rotation may override independently.
        val tPan = applyInterpolation(linear, a)
        val tZoom = applyInterpolation(
            linearT = linear,
            interpolation = a.zoomInterpolation ?: a.interpolation,
            easeX1 = a.easeX1,
            easeY1 = a.easeY1,
            easeX2 = a.easeX2,
            easeY2 = a.easeY2
        )
        val tRot = applyInterpolation(
            linearT = linear,
            interpolation = a.rotationInterpolation ?: a.interpolation,
            easeX1 = a.easeX1,
            easeY1 = a.easeY1,
            easeX2 = a.easeX2,
            easeY2 = a.easeY2
        )
        return CameraSample(
            panX = lerp(a.panX, b.panX, tPan),
            panY = lerp(a.panY, b.panY, tPan),
            zoom = lerp(a.zoom, b.zoom, tZoom).coerceIn(MIN_ZOOM, MAX_ZOOM),
            rotationDeg = lerp(a.rotationDeg, b.rotationDeg, tRot)
        )
    }

    fun sampleCamera(scene: Scene, frameIndex: Int): CameraSample =
        sampleCamera(scene.cameraKeyframes, frameIndex.toFloat())

    fun sampleCamera(scene: Scene, frameSlot: Float): CameraSample =
        sampleCamera(scene.cameraKeyframes, frameSlot)

    /**
     * Builds a [Matrix] that maps **stage-space pixels (0..w, 0..h) into
     * the output frame** under [sample]. The camera defines a window of
     * size (w/zoom, h/zoom) centred at (cx + panX, cy + panY) in stage
     * coords that ought to fill the output frame, optionally rotated.
     *
     * Mapping: for a stage point `s`, its screen position is
     * `out = R(rot) * zoom * (s - (center + pan)) + (w/2, h/2)`
     * i.e. translate the window centre to the origin, scale by zoom,
     * rotate, then park the result at the screen centre. This is the
     * inverse of the framing operation, and the matrix returned is the
     * one applied to the stage composite to project it onto the frame.
     *
     * This constructor is numerically stable: every transform is anchored
     * at the same point (window centre) in the same order, unlike the
     * previous buildCameraMatrix that mixed center-stage and pan pivots.
     */
    fun buildCameraMatrix(
        sample: CameraSample,
        canvasWidth: Int,
        canvasHeight: Int
    ): Matrix {
        val matrix = Matrix()
        if (sample.isIdentity) return matrix
        val w = canvasWidth.coerceAtLeast(1).toFloat()
        val h = canvasHeight.coerceAtLeast(1).toFloat()
        val cx = w * 0.5f
        val cy = h * 0.5f
        val z = sample.zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        // Stage point that maps to the screen centre = window centre.
        val winCx = cx + sample.panX
        val winCy = cy + sample.panY
        // M = T(cx,cy) · R(rot) · S(zoom) · T(-(winCx, winCy))
        matrix.postTranslate(-winCx, -winCy)
        matrix.postScale(z, z)
        if (abs(sample.rotationDeg) > 0.0001f) {
            matrix.postRotate(sample.rotationDeg)
        }
        matrix.postTranslate(cx, cy)
        return matrix
    }

    /**
     * Same as [buildCameraMatrix] but returns the **inverse** — maps
     * output-frame coords back to stage coords. Used by the live preview
     * overlay to draw the framing rectangle directly on the stage.
     */
    fun buildInverseCameraMatrix(
        sample: CameraSample,
        canvasWidth: Int,
        canvasHeight: Int
    ): Matrix {
        val m = buildCameraMatrix(sample, canvasWidth, canvasHeight)
        val inv = Matrix()
        if (!m.invert(inv)) {
            // Degenerate (shouldn't happen with clamped zoom); fall back.
            inv.reset()
        }
        return inv
    }

    fun CameraKeyframe.toSample(): CameraSample = CameraSample(
        panX = panX,
        panY = panY,
        zoom = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM),
        rotationDeg = rotationDeg
    )

    /**
     * Wraps an angle delta into (-180, 180] so a 359°→1° pinch does not
     * apply a 358° jump.
     */
    fun wrapDegrees(delta: Float): Float {
        var d = delta
        while (d > 180f) d -= 360f
        while (d <= -180f) d += 360f
        return d
    }

    /**
     * New camera pan so a workspace point [focusX],[focusY] stays fixed in
     * the framing window when zoom is multiplied by [zoomFactor].
     */
    fun panAfterZoomAroundFocus(
        panX: Float,
        panY: Float,
        zoom: Float,
        zoomFactor: Float,
        focusX: Float,
        focusY: Float,
        stageCenterX: Float,
        stageCenterY: Float
    ): Pair<Float, Float> {
        val z0 = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        val z1 = (z0 * zoomFactor).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val actual = if (z0 <= 1e-6f) 1f else z1 / z0
        if (abs(actual - 1f) < 1e-6f) return panX to panY
        val winX = stageCenterX + panX
        val winY = stageCenterY + panY
        val newWinX = focusX - (focusX - winX) / actual
        val newWinY = focusY - (focusY - winY) / actual
        return (newWinX - stageCenterX) to (newWinY - stageCenterY)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
