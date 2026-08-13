package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.ReferenceDisplayMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnimationViewModelReferenceImageTest {

    private lateinit var viewModel: AnimationViewModel

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        viewModel = AnimationViewModel(app)
        viewModel.createNewProject(name = "Ref QA", projectWidth = 64, projectHeight = 64)
    }

    @Test
    fun clearReferenceImage_wipesPathAndTransforms() {
        // Simulate an imported reference without SAF by writing the project file.
        val dir = viewModel.currentProjectDirectory()
        assertTrue(dir != null)
        val file = File(dir, AnimationViewModel.REFERENCE_OVERLAY_FILE_NAME)
        file.writeBytes(ByteArray(16) { 1 })
        viewModel.refreshReferenceImageFromProject()
        viewModel.updateReferenceImageEnabled(true)
        viewModel.updateReferenceDisplayMode(ReferenceDisplayMode.CANVAS)
        viewModel.updateReferenceCanvasTransform(12f, -8f, 2.5f)
        viewModel.updateReferenceFloatContent(3f, 10f, 20f)
        viewModel.selectReferenceLayer()

        assertTrue(viewModel.hasReferenceLayer)
        assertTrue(viewModel.referenceLayerSelected)

        viewModel.clearReferenceImage()

        assertFalse(viewModel.hasReferenceLayer)
        assertNull(viewModel.referenceImagePath)
        assertFalse(viewModel.referenceImageEnabled)
        assertFalse(viewModel.referenceLayerSelected)
        assertEquals(ReferenceDisplayMode.FLOATING, viewModel.referenceDisplayMode)
        assertEquals(1f, viewModel.referenceCanvasScale, 0.01f)
        assertEquals(0f, viewModel.referenceCanvasOffsetX, 0.01f)
        assertEquals(1f, viewModel.referenceFloatZoom, 0.01f)
        assertFalse(file.exists())
    }

    @Test
    fun referenceOverlay_roundTripsEnabledOpacityAndTransforms() {
        val dir = viewModel.currentProjectDirectory()!!
        File(dir, AnimationViewModel.REFERENCE_OVERLAY_FILE_NAME).writeBytes(ByteArray(8) { 3 })
        viewModel.refreshReferenceImageFromProject()
        viewModel.updateReferenceImageEnabled(true)
        viewModel.updateReferenceImageOpacity(0.7f)
        viewModel.updateReferenceImageOnTop(true)
        viewModel.updateReferenceDisplayMode(ReferenceDisplayMode.CANVAS)
        viewModel.updateReferenceCanvasTransform(12f, -8f, 2.5f)
        viewModel.updateReferenceFloatLayout(0.2f, 0.1f, 0.3f, 0.35f)
        assertTrue(viewModel.saveProjectNow())
        val projectId = viewModel.currentProjectId

        val reloaded = AnimationViewModel(ApplicationProvider.getApplicationContext())
        assertTrue(reloaded.loadProject(projectId))
        assertTrue(reloaded.referenceImageEnabled)
        assertEquals(0.7f, reloaded.referenceImageOpacity, 0.01f)
        assertTrue(reloaded.referenceImageOnTop)
        assertEquals(ReferenceDisplayMode.CANVAS, reloaded.referenceDisplayMode)
        assertEquals(12f, reloaded.referenceCanvasOffsetX, 0.01f)
        assertEquals(-8f, reloaded.referenceCanvasOffsetY, 0.01f)
        assertEquals(2.5f, reloaded.referenceCanvasScale, 0.01f)
        assertEquals(0.2f, reloaded.referenceFloatLeftFrac, 0.01f)
        assertEquals(0.3f, reloaded.referenceFloatWidthFrac, 0.01f)
    }

    @Test
    fun setReferenceDisplayMode_canvasSelectsLayer() {
        val dir = viewModel.currentProjectDirectory()!!
        File(dir, AnimationViewModel.REFERENCE_OVERLAY_FILE_NAME).writeBytes(ByteArray(8) { 2 })
        viewModel.refreshReferenceImageFromProject()
        viewModel.updateReferenceDisplayMode(ReferenceDisplayMode.CANVAS)
        assertEquals(ReferenceDisplayMode.CANVAS, viewModel.referenceDisplayMode)
        assertTrue(viewModel.referenceLayerSelected)
        assertTrue(viewModel.referenceImageEnabled)
    }
}
