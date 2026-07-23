package com.animation.libelulart.model

import android.graphics.Matrix
import kotlin.math.abs

/**
 * Pure camera sampling and matrix helpers (Fase 9).
 *
 * Linear interpolation between keyframes sorted by [CameraKeyframe.timeSlot].
 * Empty keyframe list → identity sample (full stage, no transform).
 */
object CameraMath {

    val IDENTITY: CameraSample = CameraSample()

    /**
     * Samples the camera pose at [frameIndex] from [keyframes].
     * Keyframes need not be pre-sorted.
     */
    fun sampleCamera(
        keyframes: List<CameraKeyframe>,
        frameIndex: Int
    ): CameraSample {
        if (keyframes.isEmpty()) return IDENTITY
        val sorted = keyframes.sortedBy { it.timeSlot }
        val slot = frameIndex.coerceAtLeast(0)
        if (slot <= sorted.first().timeSlot) {
            return sorted.first().toSample()
        }
        if (slot >= sorted.last().timeSlot) {
            return sorted.last().toSample()
        }
        var i = 0
        while (i < sorted.lastIndex && sorted[i + 1].timeSlot < slot) {
            i++
        }
        val a = sorted[i]
        val b = sorted[i + 1]
        val span = (b.timeSlot - a.timeSlot).coerceAtLeast(1)
        val t = ((slot - a.timeSlot).toFloat() / span.toFloat()).coerceIn(0f, 1f)
        return CameraSample(
            panX = lerp(a.panX, b.panX, t),
            panY = lerp(a.panY, b.panY, t),
            zoom = lerp(a.zoom, b.zoom, t).coerceAtLeast(0.01f),
            rotationDeg = lerp(a.rotationDeg, b.rotationDeg, t)
        )
    }

    fun sampleCamera(scene: Scene, frameIndex: Int): CameraSample =
        sampleCamera(scene.cameraKeyframes, frameIndex)

    /**
     * Builds a [Matrix] that maps the full-stage composite into the output
     * frame under [sample]. Applied around stage center (cw/2, ch/2).
     *
     * Order: translate(-center) → rotate → scale(zoom) → translate(center)
     * → translate(-pan) so pan moves the framing window over content.
     */
    fun buildCameraMatrix(
        sample: CameraSample,
        canvasWidth: Int,
        canvasHeight: Int
    ): Matrix {
        val matrix = Matrix()
        if (sample.isIdentity) return matrix
        val cx = canvasWidth * 0.5f
        val cy = canvasHeight * 0.5f
        matrix.postTranslate(-cx, -cy)
        if (abs(sample.rotationDeg) > 0.0001f) {
            matrix.postRotate(sample.rotationDeg)
        }
        val z = sample.zoom.coerceAtLeast(0.01f)
        if (abs(z - 1f) > 0.0001f) {
            matrix.postScale(z, z)
        }
        matrix.postTranslate(cx, cy)
        if (abs(sample.panX) > 0.0001f || abs(sample.panY) > 0.0001f) {
            matrix.postTranslate(-sample.panX, -sample.panY)
        }
        return matrix
    }

    fun CameraKeyframe.toSample(): CameraSample = CameraSample(
        panX = panX,
        panY = panY,
        zoom = zoom.coerceAtLeast(0.01f),
        rotationDeg = rotationDeg
    )

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
