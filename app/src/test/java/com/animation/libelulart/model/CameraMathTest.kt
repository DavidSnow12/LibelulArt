package com.animation.libelulart.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CameraMathTest {

    @Test
    fun emptyKeyframes_isIdentity() {
        val sample = CameraMath.sampleCamera(emptyList(), 5)
        assertTrue(sample.isIdentity)
        assertEquals(CameraMath.IDENTITY, sample)
    }

    @Test
    fun singleKeyframe_holdsConstant() {
        val kf = CameraKeyframe(timeSlot = 3, panX = 10f, panY = -5f, zoom = 2f, rotationDeg = 15f)
        val before = CameraMath.sampleCamera(listOf(kf), 0)
        val at = CameraMath.sampleCamera(listOf(kf), 3)
        val after = CameraMath.sampleCamera(listOf(kf), 10)
        assertEquals(10f, before.panX, 0.001f)
        assertEquals(10f, at.panX, 0.001f)
        assertEquals(10f, after.panX, 0.001f)
        assertEquals(2f, at.zoom, 0.001f)
        assertEquals(15f, at.rotationDeg, 0.001f)
    }

    @Test
    fun twoKeyframes_linearLerpMidpoint() {
        val a = CameraKeyframe(timeSlot = 0, panX = 0f, panY = 0f, zoom = 1f, rotationDeg = 0f)
        val b = CameraKeyframe(timeSlot = 10, panX = 100f, panY = 50f, zoom = 3f, rotationDeg = 40f)
        val mid = CameraMath.sampleCamera(listOf(a, b), 5)
        assertEquals(50f, mid.panX, 0.01f)
        assertEquals(25f, mid.panY, 0.01f)
        assertEquals(2f, mid.zoom, 0.01f)
        assertEquals(20f, mid.rotationDeg, 0.01f)
        assertFalse(mid.isIdentity)
    }

    @Test
    fun unsortedKeyframes_stillInterpolate() {
        val a = CameraKeyframe(timeSlot = 10, panX = 100f)
        val b = CameraKeyframe(timeSlot = 0, panX = 0f)
        val mid = CameraMath.sampleCamera(listOf(a, b), 5)
        assertEquals(50f, mid.panX, 0.01f)
    }

    @Test
    fun buildCameraMatrix_identityIsEmpty() {
        val m = CameraMath.buildCameraMatrix(CameraMath.IDENTITY, 1920, 1080)
        assertTrue(m.isIdentity)
    }

    @Test
    fun buildCameraMatrix_zoomIsNotIdentity() {
        val m = CameraMath.buildCameraMatrix(CameraSample(zoom = 2f), 200, 100)
        assertFalse(m.isIdentity)
    }

    @Test
    fun sampleCamera_fromScene() {
        val scene = Scene(
            cameraKeyframes = mutableListOf(
                CameraKeyframe(timeSlot = 0, zoom = 1f),
                CameraKeyframe(timeSlot = 4, zoom = 2f)
            )
        )
        val s = CameraMath.sampleCamera(scene, 2)
        assertEquals(1.5f, s.zoom, 0.01f)
    }

    // ===== Dreams v2: windowing matrix & easing tests =====

    @Test
    fun easeInOut_midpoint_skewedFromLinear() {
        // With ease-in/out (smoothstep), the value at t=0.5 should equal 0.5
        // (smoothest is symmetric), but at t=0.25 it should be < 0.25 (slow
        // start, accelerating). Linear lerp would give exactly 0.25.
        val a = CameraKeyframe(timeSlot = 0, panX = 0f)
        val b = CameraKeyframe(timeSlot = 100, panX = 100f)
        val q = CameraMath.sampleCamera(listOf(a, b), 25)
        assertTrue("ease-in/out must lag linear at t=1/4, was ${q.panX}", q.panX < 25f)
        val mid = CameraMath.sampleCamera(listOf(a, b), 50)
        assertEquals(50f, mid.panX, 0.01f) // symmetric
    }

    @Test
    fun fractionalSlot_samplesBetweenIntegerFrames() {
        val a = CameraKeyframe(timeSlot = 0, panX = 0f)
        val b = CameraKeyframe(timeSlot = 10, panX = 100f)
        val half = CameraMath.sampleCamera(listOf(a, b), 5.0f)
        assertEquals(50f, half.panX, 0.01f)
        val quarter = CameraMath.sampleCamera(listOf(a, b), 2.5f)
        // smoothstep(0.25) < 0.25 → pan < 25
        assertTrue(quarter.panX < 25f)
        assertTrue(quarter.panX > 0f)
    }

    @Test
    fun holdInterpolation_staysOnLeftUntilNextKey() {
        val a = CameraKeyframe(
            timeSlot = 0, panX = 0f,
            interpolation = CameraInterpolation.HOLD
        )
        val b = CameraKeyframe(timeSlot = 10, panX = 100f)
        val mid = CameraMath.sampleCamera(listOf(a, b), 5)
        assertEquals(0f, mid.panX, 0.01f)
        val atEnd = CameraMath.sampleCamera(listOf(a, b), 10)
        assertEquals(100f, atEnd.panX, 0.01f)
    }

    @Test
    fun linearInterpolation_midpointIsHalf() {
        val a = CameraKeyframe(
            timeSlot = 0, panX = 0f,
            interpolation = CameraInterpolation.LINEAR
        )
        val b = CameraKeyframe(timeSlot = 10, panX = 100f)
        val mid = CameraMath.sampleCamera(listOf(a, b), 5)
        assertEquals(50f, mid.panX, 0.01f)
    }

    @Test
    fun easeIn_lagsLinearAtQuarter() {
        val a = CameraKeyframe(
            timeSlot = 0, panX = 0f,
            interpolation = CameraInterpolation.EASE_IN
        )
        val b = CameraKeyframe(timeSlot = 100, panX = 100f)
        val q = CameraMath.sampleCamera(listOf(a, b), 25)
        assertTrue(q.panX < 25f)
    }

    @Test
    fun cubicBezier_endpointsFixed() {
        assertEquals(0f, CameraMath.cubicBezierEase(0f, 0.25f, 0.1f, 0.25f, 1f), 0.001f)
        assertEquals(1f, CameraMath.cubicBezierEase(1f, 0.25f, 0.1f, 0.25f, 1f), 0.001f)
    }

    @Test
    fun cubicBezier_linearControlIsLinear() {
        // cubic-bezier(0,0,1,1) ≈ identity
        val mid = CameraMath.cubicBezierEase(0.5f, 0f, 0f, 1f, 1f)
        assertEquals(0.5f, mid, 0.02f)
    }

    @Test
    fun bezierInterpolation_samplesWithCustomCurve() {
        val a = CameraKeyframe(
            timeSlot = 0,
            panX = 0f,
            interpolation = CameraInterpolation.BEZIER,
            easeX1 = 0f,
            easeY1 = 0f,
            easeX2 = 1f,
            easeY2 = 1f
        )
        val b = CameraKeyframe(timeSlot = 10, panX = 100f)
        val mid = CameraMath.sampleCamera(listOf(a, b), 5)
        assertEquals(50f, mid.panX, 2f)
    }

    @Test
    fun perAxisInterpolation_zoomCanHoldWhilePanMoves() {
        val a = CameraKeyframe(
            timeSlot = 0,
            panX = 0f,
            zoom = 1f,
            interpolation = CameraInterpolation.LINEAR,
            zoomInterpolation = CameraInterpolation.HOLD
        )
        val b = CameraKeyframe(timeSlot = 10, panX = 100f, zoom = 3f)
        val mid = CameraMath.sampleCamera(listOf(a, b), 5)
        assertEquals(50f, mid.panX, 0.01f)
        assertEquals(1f, mid.zoom, 0.01f) // held until end
        val end = CameraMath.sampleCamera(listOf(a, b), 10)
        assertEquals(3f, end.zoom, 0.01f)
    }

    @Test
    fun buildMatrix_identity_mapsNoOp() {
        val m = CameraMath.buildCameraMatrix(CameraMath.IDENTITY, 200, 200)
        assertTrue(m.isIdentity)
    }

    @Test
    fun buildMatrix_windowCenter_mapsToOutputCenter() {
        // Window centre = stage centre + pan. That point must map to the
        // output centre (the framing centre is what fills the screen).
        val w = 100f
        val h = 100f
        val panX = 30f
        val sample = CameraSample(panX = panX)
        val m = CameraMath.buildCameraMatrix(sample, w.toInt(), h.toInt())
        val src = floatArrayOf(w * 0.5f + panX, h * 0.5f)
        m.mapPoints(src)
        assertEquals(w * 0.5f, src[0], 0.5f)
        assertEquals(h * 0.5f, src[1], 0.5f)
    }

    @Test
    fun buildMatrix_zoom_isWindow() {
        // zoom=2 means the window is half the stage size; a stage point
        // at corner (cx + w/4, cy) of the window maps to output's right
        // edge (cx + w/2, cy). This confirms the window's half-width
        // equals (w/2) / zoom (a quarter of the stage).
        val w = 200f
        val cx = w * 0.5f
        val cy = w * 0.5f
        val m = CameraMath.buildCameraMatrix(CameraSample(zoom = 2f), w.toInt(), w.toInt())
        val src = floatArrayOf(cx + w / 4f, cy)
        m.mapPoints(src)
        assertEquals(cx + w / 2f, src[0], 0.5f) // right edge of output
        assertEquals(cy, src[1], 0.5f)
    }

    @Test
    fun buildInverseMatrix_recoversWindowRect() {
        // Inverse maps output centre back to window centre = stage centre + pan.
        val w = 100f
        val h = 100f
        val panX = -25f
        val panY = 13f
        val sample = CameraSample(panX = panX, panY = panY, zoom = 2f, rotationDeg = 30f)
        val m = CameraMath.buildInverseCameraMatrix(sample, w.toInt(), h.toInt())
        val src = floatArrayOf(w * 0.5f, h * 0.5f) // output centre
        m.mapPoints(src)
        assertEquals(w * 0.5f + panX, src[0], 0.5f)
        assertEquals(h * 0.5f + panY, src[1], 0.5f)
    }

    @Test
    fun sampleZoom_clampedToRange() {
        // Even keyframes outside the range, sampling clamps the result back.
        val a = CameraKeyframe(timeSlot = 0, zoom = 0.001f) // below MIN_ZOOM
        val b = CameraKeyframe(timeSlot = 10, zoom = 999f) // above MAX_ZOOM
        val sA = CameraMath.sampleCamera(listOf(a), 5)
        assertEquals(CameraMath.MIN_ZOOM, sA.zoom, 0.0001f)
        val sB = CameraMath.sampleCamera(listOf(b), 5)
        assertEquals(CameraMath.MAX_ZOOM, sB.zoom, 0.0001f)
    }

    @Test
    fun isIdentity_toleratesEpsilon() {
        // Sub-pixel lerp no longer triggers the camera path wrongly.
        // EPS = 1e-4, so anything below that in any axis counts as identity.
        assertTrue(CameraSample(panX = 0.00001f).isIdentity)
        assertTrue(CameraSample(panX = 1e-5f, zoom = 1f + 1e-5f).isIdentity)
        // Decimal 0.01 in zoom should be detected as non-identity though.
        assertFalse(CameraSample(zoom = 1.01f).isIdentity)
        assertFalse(CameraSample(panX = 0.001f).isIdentity)
    }

    @Test
    fun wrapDegrees_foldsFullTurns() {
        assertEquals(10f, CameraMath.wrapDegrees(10f), 0.001f)
        assertEquals(-10f, CameraMath.wrapDegrees(-10f), 0.001f)
        assertEquals(-170f, CameraMath.wrapDegrees(190f), 0.001f)
        assertEquals(170f, CameraMath.wrapDegrees(-190f), 0.001f)
    }

    @Test
    fun panAfterZoomAroundFocus_centerFocus_keepsPan() {
        val (panX, panY) = CameraMath.panAfterZoomAroundFocus(
            panX = 12f,
            panY = -8f,
            zoom = 1.5f,
            zoomFactor = 2f,
            focusX = 112f,
            focusY = 92f,
            stageCenterX = 100f,
            stageCenterY = 100f
        )
        assertEquals(12f, panX, 0.001f)
        assertEquals(-8f, panY, 0.001f)
    }

    @Test
    fun panAfterZoomAroundFocus_keepsFocusInFrame() {
        val panX0 = 0f
        val panY0 = 0f
        val zoom0 = 1f
        val factor = 2f
        val focusX = 150f
        val focusY = 100f
        val cx = 100f
        val cy = 100f
        val (panX1, panY1) = CameraMath.panAfterZoomAroundFocus(
            panX = panX0,
            panY = panY0,
            zoom = zoom0,
            zoomFactor = factor,
            focusX = focusX,
            focusY = focusY,
            stageCenterX = cx,
            stageCenterY = cy
        )
        val zoom1 = zoom0 * factor
        val offset0x = (focusX - (cx + panX0)) * zoom0
        val offset0y = (focusY - (cy + panY0)) * zoom0
        val offset1x = (focusX - (cx + panX1)) * zoom1
        val offset1y = (focusY - (cy + panY1)) * zoom1
        assertEquals(offset0x, offset1x, 0.01f)
        assertEquals(offset0y, offset1y, 0.01f)
        assertEquals(25f, panX1, 0.01f)
        assertEquals(0f, panY1, 0.01f)
    }
}
