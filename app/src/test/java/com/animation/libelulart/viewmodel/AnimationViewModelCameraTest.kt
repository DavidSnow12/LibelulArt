package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.CameraMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnimationViewModelCameraTest {

    private lateinit var viewModel: AnimationViewModel

    @Before
    fun setUp() {
        viewModel = AnimationViewModel(ApplicationProvider.getApplicationContext())
    }

    @Test
    fun emptyCamera_sampleIsIdentity() {
        assertTrue(viewModel.getCameraKeyframesForCurrentScene().isEmpty())
        assertTrue(viewModel.sampleCameraAtCurrentFrame().isIdentity)
    }

    @Test
    fun addCameraKeyframe_createsAndSorts() {
        viewModel.addCameraKeyframe(timeSlot = 5, panX = 10f, zoom = 1.5f)
        viewModel.addCameraKeyframe(timeSlot = 0, panX = 0f, zoom = 1f)
        val keys = viewModel.getCameraKeyframesForCurrentScene()
        assertEquals(2, keys.size)
        assertEquals(0, keys[0].timeSlot)
        assertEquals(5, keys[1].timeSlot)
        assertEquals(1.5f, keys[1].zoom, 0.001f)
    }

    @Test
    fun addCameraKeyframe_sameSlotReplaces() {
        viewModel.addCameraKeyframe(timeSlot = 2, zoom = 1f)
        viewModel.addCameraKeyframe(timeSlot = 2, zoom = 3f)
        assertEquals(1, viewModel.getCameraKeyframesForCurrentScene().size)
        assertEquals(3f, viewModel.getCameraKeyframesForCurrentScene().first().zoom, 0.001f)
    }

    @Test
    fun removeCameraKeyframe() {
        viewModel.addCameraKeyframe(timeSlot = 1)
        val id = viewModel.getCameraKeyframesForCurrentScene().first().id
        viewModel.removeCameraKeyframe(id)
        assertTrue(viewModel.getCameraKeyframesForCurrentScene().isEmpty())
    }

    @Test
    fun updateCameraKeyframe() {
        viewModel.addCameraKeyframe(timeSlot = 0, panX = 0f)
        val id = viewModel.getCameraKeyframesForCurrentScene().first().id
        viewModel.updateCameraKeyframe(id, panX = 42f, rotationDeg = 15f)
        val kf = viewModel.getCameraKeyframesForCurrentScene().first()
        assertEquals(42f, kf.panX, 0.001f)
        assertEquals(15f, kf.rotationDeg, 0.001f)
    }

    @Test
    fun sampleCameraAtCurrentFrame_interpolates() {
        viewModel.addCameraKeyframe(timeSlot = 0, panX = 0f)
        viewModel.addCameraKeyframe(timeSlot = 10, panX = 100f)
        val sample = CameraMath.sampleCamera(viewModel.getCameraKeyframesForCurrentScene(), 5)
        assertEquals(50f, sample.panX, 0.01f)
        assertFalse(sample.isIdentity)
        val atPlayhead = viewModel.sampleCameraAtCurrentFrame()
        assertTrue(atPlayhead.panX >= 0f)
    }

    @Test
    fun enterCameraPerformMode_setsFlag_noSpuriousKey() {
        // Dreams v2: entering the mode should NOT seed an identity keyframe
        // at the playhead — the lane is shown while isCameraPerformMode is
        // true, and a key is written only when the artist actually performs
        // a gesture. See enterCameraPerformMode docs.
        assertFalse(viewModel.isCameraPerformMode)
        viewModel.enterCameraPerformMode()
        assertTrue(viewModel.isCameraPerformMode)
        assertTrue(viewModel.getCameraKeyframesForCurrentScene().isEmpty())
    }

    @Test
    fun applyLiveCameraDelta_updatesLiveSample() {
        viewModel.enterCameraPerformMode()
        viewModel.applyLiveCameraDelta(dPanX = 20f, dPanY = -10f, zoomFactor = 1.5f, dRotationDeg = 5f)
        val live = viewModel.liveCameraSample
        assertEquals(20f, live.panX, 0.01f)
        assertEquals(-10f, live.panY, 0.01f)
        assertEquals(1.5f, live.zoom, 0.01f)
        assertEquals(5f, live.rotationDeg, 0.01f)
        assertTrue(viewModel.isCameraPerformGestureActive)
    }

    @Test
    fun sampleCamera_whilePerformIdle_tracksPlayheadKeys() {
        viewModel.addCameraKeyframe(timeSlot = 0, panX = 0f)
        viewModel.addCameraKeyframe(timeSlot = 10, panX = 100f)
        viewModel.enterCameraPerformMode()
        // Idle perform (no gesture): sampling follows keys at the playhead,
        // not a frozen live pose from enter.
        assertFalse(viewModel.isCameraPerformGestureActive)
        val atPlayhead = viewModel.sampleCameraAtCurrentFrame()
        val expected = CameraMath.sampleCamera(
            viewModel.getCameraKeyframesForCurrentScene(),
            viewModel.getEffectivePlayheadSlot()
        )
        assertEquals(expected.panX, atPlayhead.panX, 0.01f)
        // Direct mid-slot sample of the same keys must still interpolate.
        val mid = CameraMath.sampleCamera(viewModel.getCameraKeyframesForCurrentScene(), 5f)
        assertEquals(50f, mid.panX, 0.01f)
    }

    @Test
    fun sampleCamera_whilePerformGesture_usesLive() {
        viewModel.addCameraKeyframe(timeSlot = 0, panX = 0f)
        viewModel.addCameraKeyframe(timeSlot = 10, panX = 100f)
        viewModel.enterCameraPerformMode()
        viewModel.notifyCameraPerformGestureActive(true)
        viewModel.applyLiveCameraDelta(dPanX = 7f)
        // Gesture active → live wins over playhead key interpolation.
        assertEquals(7f, viewModel.sampleCameraAtCurrentFrame().panX, 0.01f)
        assertTrue(viewModel.isCameraPerformGestureActive)
    }

    @Test
    fun commitLiveCameraToKeyframe_writesAtPlayhead() {
        viewModel.enterCameraPerformMode()
        viewModel.applyLiveCameraDelta(dPanX = 30f, zoomFactor = 2f)
        viewModel.commitLiveCameraToKeyframe()
        val kf = viewModel.getCameraKeyframesForCurrentScene()
            .first { it.timeSlot == viewModel.currentFrameIndex }
        assertEquals(30f, kf.panX, 0.01f)
        assertEquals(2f, kf.zoom, 0.01f)
    }

    @Test
    fun exitCameraPerformMode_clearsFlag() {
        viewModel.enterCameraPerformMode()
        viewModel.exitCameraPerformMode(commit = true)
        assertFalse(viewModel.isCameraPerformMode)
    }

    @Test
    fun clearAllCameraKeyframes() {
        viewModel.addCameraKeyframe(timeSlot = 0, zoom = 2f)
        viewModel.addCameraKeyframe(timeSlot = 5, zoom = 1f)
        viewModel.clearAllCameraKeyframes()
        assertTrue(viewModel.getCameraKeyframesForCurrentScene().isEmpty())
    }

    @Test
    fun moveCameraKeyframe_changesTimeSlot() {
        viewModel.addCameraKeyframe(timeSlot = 0, panX = 12f, zoom = 2f)
        val id = viewModel.getCameraKeyframesForCurrentScene().first().id
        viewModel.moveCameraKeyframe(id, newTimeSlot = 3)
        val keys = viewModel.getCameraKeyframesForCurrentScene()
        assertEquals(1, keys.size)
        assertEquals(3, keys.first().timeSlot)
        assertEquals(12f, keys.first().panX, 0.01f)
        assertEquals(2f, keys.first().zoom, 0.01f)
    }

    @Test
    fun moveCameraKeyframe_replacesKeyAtTargetSlot() {
        viewModel.addCameraKeyframe(timeSlot = 0, panX = 1f)
        viewModel.addCameraKeyframe(timeSlot = 2, panX = 99f)
        val id = viewModel.getCameraKeyframesForCurrentScene().first { it.timeSlot == 0 }.id
        viewModel.moveCameraKeyframe(id, newTimeSlot = 2)
        val keys = viewModel.getCameraKeyframesForCurrentScene()
        assertEquals(1, keys.size)
        assertEquals(2, keys.first().timeSlot)
        assertEquals(1f, keys.first().panX, 0.01f)
    }

    @Test
    fun openCameraKeyframe_entersPerformAtKeySlot() {
        viewModel.addCameraKeyframe(timeSlot = 0, panX = 40f, zoom = 1.5f)
        val id = viewModel.getCameraKeyframesForCurrentScene().first().id
        viewModel.openCameraKeyframe(id)
        assertTrue(viewModel.isCameraPerformMode)
        assertEquals(0, viewModel.currentFrameIndex)
        assertEquals(40f, viewModel.liveCameraSample.panX, 0.01f)
        assertEquals(1.5f, viewModel.liveCameraSample.zoom, 0.01f)
    }

    @Test
    fun setCameraKeyframeInterpolation_updatesType() {
        viewModel.addCameraKeyframe(timeSlot = 0, panX = 1f)
        val id = viewModel.getCameraKeyframesForCurrentScene().first().id
        viewModel.setCameraKeyframeInterpolation(
            id,
            com.animation.libelulart.model.CameraInterpolation.HOLD
        )
        assertEquals(
            com.animation.libelulart.model.CameraInterpolation.HOLD,
            viewModel.getCameraKeyframesForCurrentScene().first().interpolation
        )
    }

    @Test
    fun addCameraKeyframe_preservesInterpolationOnReplace() {
        viewModel.addCameraKeyframe(
            timeSlot = 0,
            panX = 0f,
            interpolation = com.animation.libelulart.model.CameraInterpolation.LINEAR
        )
        viewModel.addCameraKeyframe(timeSlot = 0, panX = 5f)
        val kf = viewModel.getCameraKeyframesForCurrentScene().first()
        assertEquals(5f, kf.panX, 0.01f)
        assertEquals(
            com.animation.libelulart.model.CameraInterpolation.LINEAR,
            kf.interpolation
        )
    }
}
