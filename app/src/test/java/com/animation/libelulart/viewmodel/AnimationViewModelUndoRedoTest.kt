package com.animation.libelulart.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.export.WorkspaceCompositor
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
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AnimationViewModelUndoRedoTest {

    private lateinit var application: Application
    private lateinit var viewModel: AnimationViewModel

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        viewModel = AnimationViewModel(application)
        viewModel.createNewProject(
            name = "Undo QA",
            fps = 8,
            projectWidth = 4,
            projectHeight = 4
        )
        viewModel.ensureCurrentFrameBitmap()
    }

    @After
    fun tearDown() {
        viewModel.availableProjects.forEach { viewModel.deleteProjectById(it.id) }
    }

    @Test
    fun undoRedo_restoresRasterStateAndClearsRedoAfterNewStroke() {
        val layer = requireNotNull(viewModel.getCurrentLayer())
        val raster = requireNotNull(layer.raster)
        val stageRect = WorkspaceCompositor.stageRect(viewModel.project)

        viewModel.pushUndoSnapshot()
        raster.drawBitmapAt(
            solidBitmap(Color.RED),
            stageRect.left.toFloat(),
            stageRect.top.toFloat()
        )

        val afterDraw = raster.snapshot(stageRect)
        assertEquals(Color.RED, afterDraw.getPixel(0, 0))
        afterDraw.recycle()

        val undoneLayer = viewModel.undo()
        assertNotNull(undoneLayer)
        val undone = requireNotNull(viewModel.getCurrentLayer()?.raster).snapshot(stageRect)
        assertEquals(Color.TRANSPARENT, undone.getPixel(0, 0))
        undone.recycle()
        assertTrue(viewModel.canRedo)

        viewModel.pushUndoSnapshot()
        requireNotNull(viewModel.getCurrentLayer()?.raster).drawBitmapAt(
            solidBitmap(Color.BLUE),
            stageRect.left.toFloat(),
            stageRect.top.toFloat()
        )

        assertFalse(viewModel.canRedo)
        assertEquals(null, viewModel.redo())
    }

    @Test
    fun undoHistory_isBoundedToTwentySnapshots() {
        val stageRect = WorkspaceCompositor.stageRect(viewModel.project)

        repeat(25) { index ->
            viewModel.pushUndoSnapshot()
            requireNotNull(viewModel.getCurrentLayer()?.raster).drawBitmapAt(
                solidBitmap(Color.argb(255, index, index, index)),
                stageRect.left.toFloat(),
                stageRect.top.toFloat()
            )
        }

        var undoCount = 0
        while (viewModel.undo() != null) {
            undoCount++
        }

        assertEquals(20, undoCount)
        assertFalse(viewModel.canUndo)
    }

    @Test
    fun redoAfterFrameSwitch_restoresUndoneArtworkOnItsOriginalFrameAndMovesFocusBack() {
        val stageRect = WorkspaceCompositor.stageRect(viewModel.project)

        viewModel.pushUndoSnapshot()
        requireNotNull(viewModel.getCurrentLayer()?.raster).drawBitmapAt(
            solidBitmap(Color.RED),
            stageRect.left.toFloat(),
            stageRect.top.toFloat()
        )

        viewModel.addFrame()
        assertEquals(1, viewModel.currentFrameIndex)

        viewModel.pushUndoSnapshot()
        requireNotNull(viewModel.getCurrentLayer()?.raster).drawBitmapAt(
            solidBitmap(Color.BLUE),
            stageRect.left.toFloat(),
            stageRect.top.toFloat()
        )

        val undoneLayer = viewModel.undo()
        assertNotNull(undoneLayer)
        assertEquals(1, viewModel.currentFrameIndex)
        assertTrue(viewModel.canRedo)

        viewModel.selectFrame(0)
        assertEquals(0, viewModel.currentFrameIndex)

        val redoneLayer = viewModel.redo()
        assertNotNull(redoneLayer)
        assertEquals(1, viewModel.currentFrameIndex)

        val frameTwoBitmap = requireNotNull(viewModel.getCurrentLayer()?.raster).snapshot(stageRect)
        assertEquals(Color.BLUE, frameTwoBitmap.getPixel(0, 0))
        frameTwoBitmap.recycle()

        viewModel.selectFrame(0)
        val frameOneBitmap = requireNotNull(viewModel.getCurrentLayer()?.raster).snapshot(stageRect)
        assertEquals(Color.RED, frameOneBitmap.getPixel(0, 0))
        frameOneBitmap.recycle()
    }

    @Test
    fun undoRedoAcrossFrames_doesNotClearRedoJustBySelectingAnotherFrame() {
        val stageRect = WorkspaceCompositor.stageRect(viewModel.project)

        viewModel.addFrame()
        viewModel.pushUndoSnapshot()
        requireNotNull(viewModel.getCurrentLayer()?.raster).drawBitmapAt(
            solidBitmap(Color.GREEN),
            stageRect.left.toFloat(),
            stageRect.top.toFloat()
        )

        viewModel.undo()
        assertTrue(viewModel.canRedo)

        viewModel.selectFrame(0)
        assertTrue(viewModel.canRedo)

        viewModel.redo()
        assertEquals(1, viewModel.currentFrameIndex)
        val frameTwoBitmap = requireNotNull(viewModel.getCurrentLayer()?.raster).snapshot(stageRect)
        assertEquals(Color.GREEN, frameTwoBitmap.getPixel(0, 0))
        frameTwoBitmap.recycle()
    }

    @Test
    fun redoAfterLayerSwitch_restoresArtworkOnItsOriginalLayerAndMovesFocusBack() {
        val stageRect = WorkspaceCompositor.stageRect(viewModel.project)
        val firstLayerId = requireNotNull(viewModel.getCurrentLayer()).id

        viewModel.pushUndoSnapshot()
        requireNotNull(viewModel.getCurrentLayer()?.raster).drawBitmapAt(
            solidBitmap(Color.MAGENTA),
            stageRect.left.toFloat(),
            stageRect.top.toFloat()
        )

        viewModel.addLayer()
        assertEquals(2, viewModel.getLayerCount())
        assertEquals(1, viewModel.currentLayerIndex)
        val secondLayerId = requireNotNull(viewModel.getCurrentLayer()).id
        assertFalse(firstLayerId == secondLayerId)

        val undoneLayer = viewModel.undo()
        assertNotNull(undoneLayer)
        assertEquals(firstLayerId, undoneLayer?.id)
        assertEquals(0, viewModel.currentLayerIndex)
        assertTrue(viewModel.canRedo)

        viewModel.selectLayer(1)
        assertEquals(1, viewModel.currentLayerIndex)
        assertTrue(viewModel.canRedo)

        val redoneLayer = viewModel.redo()
        assertNotNull(redoneLayer)
        assertEquals(firstLayerId, redoneLayer?.id)
        assertEquals(0, viewModel.currentLayerIndex)

        val restored = requireNotNull(viewModel.getCurrentLayer()?.raster).snapshot(stageRect)
        assertEquals(Color.MAGENTA, restored.getPixel(0, 0))
        restored.recycle()

        viewModel.selectLayer(1)
        viewModel.ensureCurrentFrameBitmap()
        val siblingRaster = requireNotNull(viewModel.getCurrentLayer()?.raster).snapshot(stageRect)
        assertEquals(Color.TRANSPARENT, siblingRaster.getPixel(0, 0))
        siblingRaster.recycle()
    }

    @Test
    fun redoAfterBlockSwitch_restoresArtworkOnItsOriginalBlockAndMovesFocusBack() {
        val stageRect = WorkspaceCompositor.stageRect(viewModel.project)
        val firstBlockId = requireNotNull(viewModel.getCurrentBlock()).id

        viewModel.pushUndoSnapshot()
        requireNotNull(viewModel.getCurrentLayer()?.raster).drawBitmapAt(
            solidBitmap(Color.CYAN),
            stageRect.left.toFloat(),
            stageRect.top.toFloat()
        )

        viewModel.addFrame()
        val secondBlockId = requireNotNull(viewModel.getCurrentBlock()).id
        assertFalse(firstBlockId == secondBlockId)

        val undoneLayer = viewModel.undo()
        assertNotNull(undoneLayer)
        assertEquals(firstBlockId, requireNotNull(viewModel.getCurrentBlock()).id)
        assertEquals(0, viewModel.currentFrameIndex)
        assertTrue(viewModel.canRedo)

        viewModel.selectBlock(secondBlockId)
        assertEquals(secondBlockId, requireNotNull(viewModel.getCurrentBlock()).id)
        assertTrue(viewModel.canRedo)

        val redoneLayer = viewModel.redo()
        assertNotNull(redoneLayer)
        assertEquals(firstBlockId, requireNotNull(viewModel.getCurrentBlock()).id)
        assertEquals(0, viewModel.currentFrameIndex)

        val restored = requireNotNull(viewModel.getCurrentLayer()?.raster).snapshot(stageRect)
        assertEquals(Color.CYAN, restored.getPixel(0, 0))
        restored.recycle()

        viewModel.selectBlock(secondBlockId)
        viewModel.ensureCurrentFrameBitmap()
        val otherBlockRaster = requireNotNull(viewModel.getCurrentLayer()?.raster).snapshot(stageRect)
        assertEquals(Color.TRANSPARENT, otherBlockRaster.getPixel(0, 0))
        otherBlockRaster.recycle()
    }

    private fun solidBitmap(color: Int): Bitmap {
        return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).also {
            it.eraseColor(color)
        }
    }
}
