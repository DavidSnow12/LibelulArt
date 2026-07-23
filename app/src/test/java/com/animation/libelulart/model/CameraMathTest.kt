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
}
