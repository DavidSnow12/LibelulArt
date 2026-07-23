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
        // At playhead 0 with keyframes present, sampleCameraAtCurrentFrame uses currentFrameIndex
        val atPlayhead = viewModel.sampleCameraAtCurrentFrame()
        assertTrue(atPlayhead.panX >= 0f)
    }
}
