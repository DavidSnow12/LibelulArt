package com.animation.libelulart.viewmodel

import android.app.Application
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.CanvasSelectionAction
import com.animation.libelulart.model.CanvasSelectionHandleLayout
import com.animation.libelulart.model.CanvasSelectionClipboard
import com.animation.libelulart.model.CanvasSelectionTransformMode
import com.animation.libelulart.model.DrawingTool
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnimationViewModelCanvasSelectionTest {

    private lateinit var application: Application
    private lateinit var viewModel: AnimationViewModel

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        viewModel = AnimationViewModel(application)
    }

    @After
    fun tearDown() {
        viewModel.updateCanvasSelectionClipboard(null)
        viewModel.availableProjects.forEach { viewModel.deleteProjectById(it.id) }
    }

    @Test
    fun transformTool_showsHudAndTapBackToLassoKeepsSelection() {
        viewModel.setCanvasSelectionActive(true)
        viewModel.selectTool(DrawingTool.TRANSFORM)
        assertTrue(viewModel.isCanvasSelectionPanelVisible)
        assertEquals(CanvasSelectionTransformMode.FREE_DEFORM_4_POINT, viewModel.canvasSelectionTransformMode)

        viewModel.selectTool(DrawingTool.LASSO)
        assertFalse(viewModel.isCanvasSelectionPanelVisible)
        assertTrue(viewModel.hasCanvasSelection)
        assertEquals(CanvasSelectionTransformMode.NORMAL, viewModel.canvasSelectionTransformMode)
    }

    @Test
    fun requestPasteCanvasSelection_emitsRepeatableActionWithIncrementedNonce() {
        val clipboard = CanvasSelectionClipboard(
            bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888),
            originLeft = 12f,
            originTop = 18f
        )
        viewModel.updateCanvasSelectionClipboard(clipboard)

        viewModel.requestPasteCanvasSelection()
        val first = requireNotNull(viewModel.pendingCanvasSelectionAction)
        viewModel.requestPasteCanvasSelection()
        val second = requireNotNull(viewModel.pendingCanvasSelectionAction)

        assertEquals(CanvasSelectionAction.PASTE, first.action)
        assertEquals(CanvasSelectionAction.PASTE, second.action)
        assertTrue(second.nonce > first.nonce)
        assertTrue(viewModel.canPasteCanvasSelection)
    }

    @Test
    fun enterAndExitCanvasFreeDeform_updatesTransformMode() {
        viewModel.setCanvasSelectionActive(true)
        viewModel.selectTool(DrawingTool.TRANSFORM)

        viewModel.enterCanvasFreeDeformMode()
        assertEquals(CanvasSelectionTransformMode.FREE_DEFORM_4_POINT, viewModel.canvasSelectionTransformMode)
        assertEquals(DrawingTool.TRANSFORM, viewModel.currentTool)

        viewModel.exitCanvasFreeDeformMode()
        assertEquals(CanvasSelectionTransformMode.NORMAL, viewModel.canvasSelectionTransformMode)
    }

    @Test
    fun transformHud_hidesWhenFrameContextChanges() {
        viewModel.selectTool(DrawingTool.TRANSFORM)
        assertTrue(viewModel.isCanvasSelectionPanelVisible)

        viewModel.onCanvasFrameContextChanged()
        assertFalse(viewModel.isCanvasSelectionPanelVisible)
        assertEquals(DrawingTool.TRANSFORM, viewModel.currentTool)
    }

    @Test
    fun canvasSelectionHandleLayout_persistsAcrossToolSwitchesWithinSession() {
        assertEquals(CanvasSelectionHandleLayout.FOUR, viewModel.canvasSelectionHandleLayout)

        viewModel.updateCanvasSelectionHandleLayout(CanvasSelectionHandleLayout.EIGHT)
        viewModel.selectTool(DrawingTool.TRANSFORM)
        viewModel.selectTool(DrawingTool.LASSO)
        viewModel.selectTool(DrawingTool.TRANSFORM)

        assertEquals(CanvasSelectionHandleLayout.EIGHT, viewModel.canvasSelectionHandleLayout)
    }

    @Test
    fun togglePlayback_withActiveSelection_requestsCommitBeforePlaying() {
        viewModel.addFrame()
        viewModel.setCanvasSelectionActive(true)

        viewModel.togglePlayback()

        assertFalse(viewModel.isPlaying)
        val pending = requireNotNull(viewModel.pendingCanvasSelectionAction)
        assertEquals(CanvasSelectionAction.COMMIT, pending.action)

        viewModel.setCanvasSelectionActive(false)
        assertTrue(viewModel.isPlaying)
        viewModel.stopPlayback()
    }

    @Test
    fun beginBlockDrag_whilePlaying_stopsPlaybackAndStartsDragSession() {
        viewModel.addFrame()
        val blockId = requireNotNull(viewModel.currentBlockId)
        viewModel.togglePlayback()
        assertTrue(viewModel.isPlaying)

        val started = viewModel.beginBlockDrag(blockId)

        assertTrue(started)
        assertFalse(viewModel.isPlaying)
        viewModel.cancelBlockDrag()
    }
}
