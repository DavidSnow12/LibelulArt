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
    fun enterCameraPerformMode_setsFlagAndSeedsKey() {
        assertFalse(viewModel.isCameraPerformMode)
        viewModel.enterCameraPerformMode()
        assertTrue(viewModel.isCameraPerformMode)
        assertTrue(viewModel.getCameraKeyframesForCurrentScene().isNotEmpty())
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
}
