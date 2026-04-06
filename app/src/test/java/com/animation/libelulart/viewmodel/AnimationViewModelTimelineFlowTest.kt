package com.animation.libelulart.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.ClipInstanceTransform
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.model.clipInternalDurationUnits
import com.animation.libelulart.model.durationUnits
import com.animation.libelulart.model.isClipBlock
import com.animation.libelulart.timeline.TimelineDetailMode
import com.animation.libelulart.test.TestProjectFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
class AnimationViewModelTimelineFlowTest {

    private lateinit var application: Application
    private lateinit var viewModel: AnimationViewModel
    private lateinit var anchor: TimelineBlock
    private lateinit var companion: TimelineBlock
    private lateinit var tail: TimelineBlock

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        viewModel = AnimationViewModel(application)
        viewModel.createNewProject(name = "Timeline QA", projectWidth = 4, projectHeight = 4)
        val scene = requireNotNull(viewModel.getCurrentScene())
        scene.blocks.clear()
        anchor = TimelineBlock(name = "Anchor", timeIndex = 0, laneIndex = 0, zOrder = 0, frame = Frame(durationMultiplier = 1f))
        companion = TimelineBlock(name = "Companion", timeIndex = 2, laneIndex = 1, zOrder = 1, frame = Frame(durationMultiplier = 1f))
        tail = TimelineBlock(name = "Tail", timeIndex = 5, laneIndex = 0, zOrder = 0, frame = Frame(durationMultiplier = 1f))
        scene.blocks += listOf(anchor, companion, tail)
        viewModel.selectBlock(anchor.id)
    }

    @After
    fun tearDown() {
        viewModel.availableProjects.forEach { viewModel.deleteProjectById(it.id) }
    }

    private fun firstVisiblePixel(bitmap: Bitmap): Int {
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                if (Color.alpha(pixel) > 0) {
                    return pixel
                }
            }
        }
        return 0
    }

    private fun mapClipTransformToCorners(
        transform: ClipInstanceTransform,
        sourceCorners: FloatArray
    ): FloatArray {
        val mapped = sourceCorners.copyOf()
        if (transform.deformQuad.size == 8) {
            val stageCorners = floatArrayOf(
                viewModel.project.stageLeft.toFloat(),
                viewModel.project.stageTop.toFloat(),
                (viewModel.project.stageLeft + viewModel.project.canvasWidth).toFloat(),
                viewModel.project.stageTop.toFloat(),
                (viewModel.project.stageLeft + viewModel.project.canvasWidth).toFloat(),
                (viewModel.project.stageTop + viewModel.project.canvasHeight).toFloat(),
                viewModel.project.stageLeft.toFloat(),
                (viewModel.project.stageTop + viewModel.project.canvasHeight).toFloat()
            )
            val matrix = Matrix()
            if (matrix.setPolyToPoly(stageCorners, 0, transform.deformQuad.toFloatArray(), 0, 4)) {
                matrix.mapPoints(mapped)
            }
            return mapped
        }
        val pivotX = viewModel.project.stageLeft + (viewModel.project.canvasWidth * transform.pivotX)
        val pivotY = viewModel.project.stageTop + (viewModel.project.canvasHeight * transform.pivotY)
        val matrix = Matrix().apply {
            postScale(transform.scaleX, transform.scaleY, pivotX, pivotY)
            postRotate(transform.rotationDegrees, pivotX, pivotY)
            postTranslate(transform.translationX, transform.translationY)
        }
        matrix.mapPoints(mapped)
        return mapped
    }

    private fun assertCornersClose(expected: FloatArray, actual: FloatArray, epsilon: Float = 1.5f) {
        assertEquals(expected.size, actual.size)
        expected.indices.forEach { index ->
            assertTrue(
                "corner[$index] expected=${expected[index]} actual=${actual[index]}",
                kotlin.math.abs(expected[index] - actual[index]) <= epsilon
            )
        }
    }

    @Test
    fun rangeSelection_replacesCurrentSelectionAndClearsOnSceneChange() {
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertEquals(2, viewModel.getSelectedBlockCount())

        viewModel.enterTimelineRangeMode()
        viewModel.setRangeBoundaryFromSlot(2f)
        viewModel.setRangeBoundaryFromSlot(2f)

        assertTrue(viewModel.isBlockSelected(companion.id))
        assertFalse(viewModel.isBlockSelected(anchor.id))
        assertEquals(1, viewModel.getSelectedBlockCount())

        viewModel.createScene("Second")

        assertFalse(viewModel.isTimelineSelectionMode)
        assertFalse(viewModel.isTimelineRangeMode)
        assertEquals(0, viewModel.getSelectedBlockCount())
    }

    @Test
    fun multiDragAndDuplicate_preserveRelativeOffsets() {
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)

        assertTrue(viewModel.beginMultiBlockDrag(anchor.id, Offset.Zero))
        viewModel.updateMultiBlockDrag(pointerTimeSlot = 3f, pointerLane = 2f)
        viewModel.endMultiBlockDrag()

        val movedAnchor = viewModel.getBlocks().first { it.id == anchor.id }
        val movedCompanion = viewModel.getBlocks().first { it.id == companion.id }
        assertEquals(3, movedAnchor.timeIndex)
        assertEquals(2, movedAnchor.laneIndex)
        assertEquals(5, movedCompanion.timeIndex)
        assertEquals(3, movedCompanion.laneIndex)

        val beforeDuplicate = viewModel.getBlocks().size
        viewModel.duplicateSelectedBlocks()

        assertEquals(beforeDuplicate + 2, viewModel.getBlocks().size)
        assertEquals(2, viewModel.getSelectedBlockCount())

        viewModel.deleteSelectedBlocks()
        assertEquals(beforeDuplicate, viewModel.getBlocks().size)
    }

    @Test
    fun convertSelectionToClip_replacesBlocksAndSupportsIsolatedEditing() {
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)

        assertTrue(viewModel.canConvertSelectionToClip())
        assertTrue(viewModel.convertSelectionToClip())

        val rootBlocks = viewModel.getBlocks()
        assertEquals(2, rootBlocks.size)
        val clipBlock = rootBlocks.firstOrNull { it.clip != null }
        assertTrue(clipBlock != null)
        assertEquals(2, clipBlock!!.clip!!.blocks.size)
        assertEquals(0, clipBlock.clip!!.blocks.minOf { it.timeIndex })
        assertEquals(0, clipBlock.clip!!.blocks.minOf { it.laneIndex })

        viewModel.selectBlock(clipBlock.id)
        assertTrue(viewModel.canEnterCurrentClip())
        viewModel.enterClip()

        assertTrue(viewModel.isEditingClip)
        assertEquals(2, viewModel.getBlocks().size)
        assertFalse(viewModel.canConvertSelectionToClip())

        viewModel.addFrame()
        assertEquals(3, viewModel.getBlocks().size)

        viewModel.exitClip()

        assertFalse(viewModel.isEditingClip)
        assertEquals(2, viewModel.getBlocks().size)
        assertEquals(clipBlock.id, viewModel.currentBlockId)
    }

    @Test
    fun clipInstanceTransform_commitsAsExternalQuadOnHostBlock() {
        anchor.frame.layers.clear()
        anchor.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.RED
        )
        companion.frame.layers.clear()
        companion.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.BLUE
        )
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.selectBlock(clipBlock.id)
        viewModel.selectTool(DrawingTool.TRANSFORM)

        assertTrue(viewModel.isCurrentBlockClipInstanceEditableOnCanvas())
        val clipboard = viewModel.buildCurrentClipInstanceClipboard()
        assertTrue(clipboard != null)
        clipboard?.bitmap?.recycle()

        val originalCorners = requireNotNull(viewModel.getCurrentClipInstanceInitialCorners())
        val updatedCorners = originalCorners.copyOf().apply {
            this[0] += 3f
            this[1] += 2f
            this[2] += 5f
            this[3] += 2f
            this[4] += 5f
            this[5] += 4f
            this[6] += 3f
            this[7] += 4f
        }

        viewModel.commitCurrentClipInstanceTransform(updatedCorners)

        val updatedBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.id == clipBlock.id })
        assertTrue(updatedBlock.instanceTransform.deformQuad.isEmpty())
        assertCornersClose(
            expected = updatedCorners,
            actual = mapClipTransformToCorners(updatedBlock.instanceTransform, originalCorners)
        )
    }

    @Test
    fun clipInstanceTransform_commitRemainsStableAfterPlayheadMovesToAnotherBlock() {
        anchor.frame.layers.clear()
        anchor.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.RED
        )
        companion.frame.layers.clear()
        companion.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.BLUE
        )
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.selectBlock(clipBlock.id)
        viewModel.selectTool(DrawingTool.TRANSFORM)

        val clipboard = requireNotNull(viewModel.buildCurrentClipInstanceClipboard())
        clipboard.bitmap.recycle()

        val originalCorners = requireNotNull(viewModel.getCurrentClipInstanceInitialCorners())
        val updatedCorners = originalCorners.copyOf().apply {
            this[0] += 2f
            this[1] += 1f
            this[2] += 2f
            this[3] += 1f
            this[4] += 2f
            this[5] += 1f
            this[6] += 2f
            this[7] += 1f
        }

        // Move playhead away before commit; the transform must still commit,
        // but the visible root focus should follow the new frame.
        viewModel.selectFrame(5)
        assertEquals(tail.id, viewModel.getTimelineFocusedBlockId())
        assertEquals(tail.id, viewModel.getCurrentBlock()?.id)
        assertFalse(viewModel.isCurrentBlockClipInstanceEditableOnCanvas())

        viewModel.commitCurrentClipInstanceTransform(updatedCorners)

        val updatedBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.id == clipBlock.id })
        assertTrue(updatedBlock.instanceTransform.deformQuad.isEmpty())
        assertCornersClose(
            expected = updatedCorners,
            actual = mapClipTransformToCorners(updatedBlock.instanceTransform, originalCorners)
        )
    }

    @Test
    fun clipInstanceTransform_commitRemainsStableAfterSelectingDifferentFrameBlock() {
        anchor.frame.layers.clear()
        anchor.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.RED
        )
        companion.frame.layers.clear()
        companion.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.BLUE
        )
        tail.frame.layers.clear()
        tail.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.GREEN
        )
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.selectBlock(clipBlock.id)
        viewModel.selectTool(DrawingTool.TRANSFORM)

        val clipboard = requireNotNull(viewModel.buildCurrentClipInstanceClipboard())
        clipboard.bitmap.recycle()

        val originalCorners = requireNotNull(viewModel.getCurrentClipInstanceInitialCorners())
        val updatedCorners = originalCorners.copyOf().apply {
            this[0] += 6f
            this[1] += 3f
            this[2] += 6f
            this[3] += 3f
            this[4] += 6f
            this[5] += 3f
            this[6] += 6f
            this[7] += 3f
        }

        viewModel.selectBlock(tail.id)
        assertEquals(tail.id, viewModel.getTimelineFocusedBlockId())
        assertEquals(tail.id, viewModel.getCurrentBlock()?.id)
        assertFalse(viewModel.isCurrentBlockClipInstanceEditableOnCanvas())

        viewModel.commitCurrentClipInstanceTransform(updatedCorners)

        val updatedBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.id == clipBlock.id })
        assertTrue(updatedBlock.instanceTransform.deformQuad.isEmpty())
        assertCornersClose(
            expected = updatedCorners,
            actual = mapClipTransformToCorners(updatedBlock.instanceTransform, originalCorners)
        )
    }

    @Test
    fun addFrame_whileClipIsSelected_movesPlayheadToNewFrameAndDropsClipCanvasFocus() {
        anchor.frame.layers.clear()
        anchor.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.RED
        )
        companion.frame.layers.clear()
        companion.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.BLUE
        )
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.selectBlock(clipBlock.id)
        viewModel.selectTool(DrawingTool.TRANSFORM)

        val clipboard = requireNotNull(viewModel.buildCurrentClipInstanceClipboard())
        clipboard.bitmap.recycle()
        assertTrue(viewModel.isCurrentBlockClipInstanceEditableOnCanvas())

        viewModel.addFrame()

        val insertedBlock = requireNotNull(viewModel.getCurrentBlock())
        assertFalse(insertedBlock.isClipBlock())
        assertEquals(clipBlock.timeIndex + clipBlock.durationUnits(), viewModel.currentFrameIndex)
        assertEquals(insertedBlock.id, viewModel.currentBlockId)
        assertEquals(insertedBlock.id, viewModel.getTimelineFocusedBlockId())
        assertFalse(viewModel.isCurrentBlockClipInstanceEditableOnCanvas())
    }

    @Test
    fun clipInstanceTransform_canBeAppliedConsecutivelyWithoutLosingVisibility() {
        anchor.frame.layers.clear()
        anchor.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.RED
        )
        companion.frame.layers.clear()
        companion.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.BLUE
        )
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.selectBlock(clipBlock.id)
        viewModel.selectTool(DrawingTool.TRANSFORM)

        repeat(2) { pass ->
            val clipboard = requireNotNull(viewModel.buildCurrentClipInstanceClipboard())
            clipboard.bitmap.recycle()
            val corners = requireNotNull(viewModel.getCurrentClipInstanceInitialCorners())
            val moved = corners.copyOf().apply {
                val dx = 0.35f + (pass * 0.1f)
                val dy = 0.2f
                this[0] += dx
                this[1] += dy
                this[2] += dx
                this[3] += dy
                this[4] += dx
                this[5] += dy
                this[6] += dx
                this[7] += dy
            }
            viewModel.commitCurrentClipInstanceTransform(moved)
        }

        val frame = requireNotNull(viewModel.renderFrameComposite(clipBlock.timeIndex))
        try {
            assertTrue(Color.alpha(firstVisiblePixel(frame)) > 0)
        } finally {
            frame.recycle()
        }
    }

    @Test
    fun clipInstanceTransform_commitsStableAffineStateBeforePlayback() {
        anchor.frame.layers.clear()
        anchor.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.RED,
            rect = android.graphics.Rect(1, 1, 3, 3)
        )
        companion.frame.layers.clear()
        companion.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.BLUE,
            rect = android.graphics.Rect(1, 1, 3, 3)
        )
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.selectBlock(clipBlock.id)
        viewModel.selectTool(DrawingTool.TRANSFORM)

        val clipboard = requireNotNull(viewModel.buildCurrentClipInstanceClipboard())
        clipboard.bitmap.recycle()
        val originalCorners = requireNotNull(viewModel.getCurrentClipInstanceInitialCorners())
        val movedCorners = originalCorners.copyOf().apply {
            for (index in indices step 2) {
                this[index] += 1.5f
                this[index + 1] += 0.75f
            }
        }

        viewModel.commitCurrentClipInstanceTransform(movedCorners)
        viewModel.togglePlayback()
        assertTrue(viewModel.isPlaying)
        viewModel.stopPlayback()

        val updatedBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.id == clipBlock.id })
        assertTrue(updatedBlock.instanceTransform.deformQuad.isEmpty())
        assertTrue(updatedBlock.instanceTransform.translationX != 0f || updatedBlock.instanceTransform.translationY != 0f)

        val frameAtStart = requireNotNull(viewModel.renderFrameComposite(clipBlock.timeIndex))
        val frameAtEnd = requireNotNull(
            viewModel.renderFrameComposite(
                clipBlock.timeIndex + viewModel.getBlockDurationUnits(clipBlock.id) - 1
            )
        )
        try {
            assertTrue(Color.alpha(firstVisiblePixel(frameAtStart)) > 0)
            assertTrue(Color.alpha(firstVisiblePixel(frameAtEnd)) > 0)
        } finally {
            frameAtStart.recycle()
            frameAtEnd.recycle()
        }
    }

    @Test
    fun currentCanvasComposite_hidesClipHostWhileExternalSelectionIsActive() {
        anchor.frame.layers.clear()
        anchor.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.RED
        )
        companion.frame.layers.clear()
        companion.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.RED
        )
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.selectBlock(clipBlock.id)
        viewModel.selectTool(DrawingTool.LASSO)

        val before = viewModel.getCurrentCanvasComposite()
        val beforeLayerCount =
            before.layersBelowCurrent.size +
                before.layersAboveCurrent.size +
                if (before.currentLayerRaster != null) 1 else 0

        val clipboard = requireNotNull(viewModel.buildCurrentClipInstanceClipboard())
        clipboard.bitmap.recycle()
        viewModel.setCanvasSelectionActive(true)

        val duringSelection = viewModel.getCurrentCanvasComposite()
        val duringLayerCount =
            duringSelection.layersBelowCurrent.size +
                duringSelection.layersAboveCurrent.size +
                if (duringSelection.currentLayerRaster != null) 1 else 0
        assertTrue(duringLayerCount < beforeLayerCount)
        assertNull(duringSelection.currentLayerRaster)
    }

    @Test
    fun clipInstanceClipboard_cropsToVisibleBoundsOfCurrentFrame() {
        anchor.frame.layers.clear()
        anchor.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.RED,
            rect = android.graphics.Rect(1, 1, 3, 3)
        )
        companion.timeIndex = 1
        companion.frame.layers.clear()
        companion.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.BLUE,
            rect = android.graphics.Rect(0, 0, 4, 4)
        )

        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.selectBlock(clipBlock.id)
        viewModel.selectTool(DrawingTool.LASSO)

        val clipboard = requireNotNull(viewModel.buildCurrentClipInstanceClipboard())
        try {
            assertEquals(2, clipboard.bitmap.width)
            assertEquals(2, clipboard.bitmap.height)
            assertEquals(viewModel.project.stageLeft + 1f, clipboard.originLeft)
            assertEquals(viewModel.project.stageTop + 1f, clipboard.originTop)
            val corners = requireNotNull(viewModel.getCurrentClipInstanceInitialCorners())
            assertEquals(clipboard.originLeft, corners[0])
            assertEquals(clipboard.originTop, corners[1])
            assertEquals(clipboard.originLeft + 2f, corners[2])
            assertEquals(clipboard.originTop + 2f, corners[5])
        } finally {
            clipboard.bitmap.recycle()
        }
    }

    @Test
    fun clipInstanceClipboard_returnsNullWhenCurrentFrameHasNoVisiblePixels() {
        anchor.frame.layers.clear()
        anchor.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.TRANSPARENT
        )
        companion.timeIndex = 1
        companion.frame.layers.clear()
        companion.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.BLUE,
            rect = android.graphics.Rect(1, 1, 3, 3)
        )

        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.selectBlock(clipBlock.id)
        viewModel.selectTool(DrawingTool.TRANSFORM)

        assertNull(viewModel.buildCurrentClipInstanceClipboard())
        assertNull(viewModel.getCurrentClipInstanceInitialCorners())
    }

    @Test
    fun selectingTransformOnRootClipFallsBackToLasso() {
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.selectBlock(clipBlock.id)
        viewModel.selectTool(DrawingTool.TRANSFORM)

        assertEquals(DrawingTool.LASSO, viewModel.currentTool)
        assertFalse(viewModel.isCanvasSelectionPanelVisible)
        assertTrue(viewModel.isCurrentBlockClipInstanceEditableOnCanvas())
    }

    @Test
    fun clipTimelinePreviewRemainsPinnedToFirstClipFrame() {
        anchor.frame.layers.clear()
        anchor.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.RED,
            rect = android.graphics.Rect(0, 0, 4, 4)
        )
        companion.timeIndex = 1
        companion.frame.layers.clear()
        companion.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.BLUE,
            rect = android.graphics.Rect(0, 0, 4, 4)
        )

        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.selectBlock(clipBlock.id)

        viewModel.selectFrame(clipBlock.timeIndex)
        val previewAtStart = requireNotNull(
            viewModel.renderTimelineBlockPreviewBitmap(
                blockId = clipBlock.id,
                detailMode = TimelineDetailMode.DETAILED,
                targetLongEdgePx = 4
            )
        )

        viewModel.selectFrame(clipBlock.timeIndex + 1)
        val previewAtNext = requireNotNull(
            viewModel.renderTimelineBlockPreviewBitmap(
                blockId = clipBlock.id,
                detailMode = TimelineDetailMode.DETAILED,
                targetLongEdgePx = 4
            )
        )

        try {
            assertEquals(Color.RED, firstVisiblePixel(previewAtStart))
            assertEquals(Color.RED, firstVisiblePixel(previewAtNext))
        } finally {
            previewAtStart.recycle()
            previewAtNext.recycle()
        }
    }

    @Test
    fun clipTimelinePreviewCacheKey_staysStableAcrossPlayheadFrames() {
        anchor.frame.layers.clear()
        anchor.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.RED,
            rect = android.graphics.Rect(0, 0, 4, 4)
        )
        companion.timeIndex = 1
        companion.frame.layers.clear()
        companion.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.BLUE,
            rect = android.graphics.Rect(0, 0, 4, 4)
        )

        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.selectBlock(clipBlock.id)
        viewModel.selectFrame(clipBlock.timeIndex)
        val previewKeyAtStart = viewModel.getBlockPreviewCacheKey(clipBlock.id, TimelineDetailMode.DETAILED, previewLongEdgePx = 4)

        viewModel.selectFrame(clipBlock.timeIndex + 1)
        val previewKeyAtNext = viewModel.getBlockPreviewCacheKey(clipBlock.id, TimelineDetailMode.DETAILED, previewLongEdgePx = 4)

        assertEquals(previewKeyAtStart, previewKeyAtNext)
    }

    @Test
    fun clipResize_allowsExternalStretchAndPushesFollowingBlocksForward() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        anchor.laneIndex = 0
        anchor.zOrder = 0
        companion.timeIndex = 1
        companion.laneIndex = 0
        companion.zOrder = 0
        tail.timeIndex = 2
        tail.laneIndex = 0
        tail.zOrder = 0
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        assertEquals(2, viewModel.getBlockDurationUnits(clipBlock.id))

        assertTrue(
            viewModel.beginBlockResize(
                blockId = clipBlock.id,
                startTimeIndex = clipBlock.timeIndex,
                initialDurationUnits = viewModel.getBlockDurationUnits(clipBlock.id),
                anchorLeftContentX = 0f,
                initialPointerContentX = 144f,
                laneIndex = clipBlock.laneIndex
            )
        )

        viewModel.updateBlockResize(contentX = 288f, slotWidthPx = 72f)
        viewModel.endBlockResize()

        val resizedClip = requireNotNull(viewModel.getBlocks().firstOrNull { it.id == clipBlock.id })
        val pushedTail = requireNotNull(viewModel.getBlocks().firstOrNull { it.id == tail.id })
        assertEquals(4, viewModel.getBlockDurationUnits(resizedClip.id))
        assertEquals(4, resizedClip.clipDurationUnitsOverride)
        assertEquals(4, pushedTail.timeIndex)
        assertEquals(2, resizedClip.clipInternalDurationUnits())
    }

    @Test
    fun clipResize_canRepeatWithoutPlayback() {
        companion.timeIndex = 1
        companion.laneIndex = 0
        tail.timeIndex = 5
        tail.laneIndex = 0

        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })

        assertTrue(
            viewModel.beginBlockResize(
                blockId = clipBlock.id,
                startTimeIndex = clipBlock.timeIndex,
                initialDurationUnits = viewModel.getBlockDurationUnits(clipBlock.id),
                anchorLeftContentX = 0f,
                initialPointerContentX = 144f,
                laneIndex = clipBlock.laneIndex
            )
        )
        viewModel.updateBlockResize(contentX = 216f, slotWidthPx = 72f)
        viewModel.endBlockResize()
        assertEquals(3, viewModel.getBlockDurationUnits(clipBlock.id))

        assertTrue(
            viewModel.beginBlockResize(
                blockId = clipBlock.id,
                startTimeIndex = clipBlock.timeIndex,
                initialDurationUnits = viewModel.getBlockDurationUnits(clipBlock.id),
                anchorLeftContentX = 0f,
                initialPointerContentX = 216f,
                laneIndex = clipBlock.laneIndex
            )
        )
        viewModel.updateBlockResize(contentX = 288f, slotWidthPx = 72f)
        viewModel.endBlockResize()

        val resizedClip = requireNotNull(viewModel.getBlocks().firstOrNull { it.id == clipBlock.id })
        assertEquals(4, viewModel.getBlockDurationUnits(resizedClip.id))
        assertEquals(clipBlock.id, viewModel.getTimelineFocusedBlockId())
    }

    @Test
    fun clipResize_afterPlayback_remainsResponsive() {
        companion.timeIndex = 1
        companion.laneIndex = 0
        tail.timeIndex = 4
        tail.laneIndex = 0

        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.selectBlock(clipBlock.id)

        viewModel.togglePlayback()
        assertTrue(viewModel.isPlaying)
        viewModel.stopPlayback()

        assertTrue(
            viewModel.beginBlockResize(
                blockId = clipBlock.id,
                startTimeIndex = clipBlock.timeIndex,
                initialDurationUnits = viewModel.getBlockDurationUnits(clipBlock.id),
                anchorLeftContentX = 0f,
                initialPointerContentX = 144f,
                laneIndex = clipBlock.laneIndex
            )
        )
        viewModel.updateBlockResize(contentX = 216f, slotWidthPx = 72f)
        viewModel.endBlockResize()

        assertEquals(3, viewModel.getBlockDurationUnits(clipBlock.id))
        assertEquals(clipBlock.id, viewModel.getTimelineFocusedBlockId())
    }

    @Test
    fun clipDrag_afterResize_remainsResponsive() {
        companion.timeIndex = 1
        companion.laneIndex = 0
        tail.timeIndex = 6
        tail.laneIndex = 0

        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        assertTrue(
            viewModel.beginBlockResize(
                blockId = clipBlock.id,
                startTimeIndex = clipBlock.timeIndex,
                initialDurationUnits = viewModel.getBlockDurationUnits(clipBlock.id),
                anchorLeftContentX = 0f,
                initialPointerContentX = 144f,
                laneIndex = clipBlock.laneIndex
            )
        )
        viewModel.updateBlockResize(contentX = 216f, slotWidthPx = 72f)
        viewModel.endBlockResize()

        assertTrue(viewModel.beginBlockDrag(clipBlock.id, Offset.Zero))
        viewModel.updateBlockDrag(pointerTimeSlot = 2f, pointerLane = clipBlock.laneIndex.toFloat())
        viewModel.endBlockDrag()

        val movedClip = requireNotNull(viewModel.getBlocks().firstOrNull { it.id == clipBlock.id })
        assertEquals(2, movedClip.timeIndex)
        assertEquals(clipBlock.id, viewModel.getTimelineFocusedBlockId())
    }

    @Test
    fun editingFocus_survivesPlaybackAndTimelineMutations() {
        companion.timeIndex = 1
        companion.laneIndex = 0
        tail.timeIndex = 5
        tail.laneIndex = 0

        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.selectBlock(clipBlock.id)
        viewModel.selectFrame(tail.timeIndex)

        assertEquals(clipBlock.id, viewModel.editingFocusedBlockId)
        assertEquals(tail.id, viewModel.getTimelineFocusedBlockId())
        assertEquals(tail.id, requireNotNull(viewModel.getCurrentBlock()).id)

        viewModel.togglePlayback()
        assertTrue(viewModel.isPlaying)
        viewModel.stopPlayback()

        assertEquals(clipBlock.id, viewModel.editingFocusedBlockId)
        assertEquals(viewModel.currentBlockId, viewModel.getTimelineFocusedBlockId())
        assertEquals(viewModel.currentBlockId, requireNotNull(viewModel.getCurrentBlock()).id)
    }

    @Test
    fun playheadNavigation_autoselectsVisibleBlockWhileClipFocusRemainsPinned() {
        companion.timeIndex = 1
        companion.laneIndex = 0
        tail.timeIndex = 5
        tail.laneIndex = 0

        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.selectBlock(clipBlock.id)

        viewModel.selectFrame(tail.timeIndex)

        assertEquals(clipBlock.id, viewModel.editingFocusedBlockId)
        assertEquals(tail.id, viewModel.currentBlockId)
        assertEquals(tail.id, viewModel.getTimelineFocusedBlockId())
        assertEquals(tail.id, requireNotNull(viewModel.getCurrentBlock()).id)
    }

    @Test
    fun staleNavigationLock_doesNotBlockClipDragAndResize() {
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())
        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })

        assertTrue(viewModel.beginTimelineNavigation())
        assertTrue(viewModel.beginBlockDrag(clipBlock.id, Offset.Zero))
        viewModel.cancelBlockDrag()

        assertTrue(
            viewModel.beginBlockResize(
                blockId = clipBlock.id,
                startTimeIndex = clipBlock.timeIndex,
                initialDurationUnits = viewModel.getBlockDurationUnits(clipBlock.id),
                anchorLeftContentX = 0f,
                initialPointerContentX = 0f,
                laneIndex = clipBlock.laneIndex
            )
        )
        viewModel.endBlockResize()
    }

    @Test
    fun beginBlockResize_exitsRangeModeAndStartsResize() {
        viewModel.enterTimelineSelectionMode()
        viewModel.enterTimelineRangeMode()

        assertTrue(
            viewModel.beginBlockResize(
                blockId = anchor.id,
                startTimeIndex = anchor.timeIndex,
                initialDurationUnits = viewModel.getBlockDurationUnits(anchor.id),
                anchorLeftContentX = 0f,
                initialPointerContentX = 0f,
                laneIndex = anchor.laneIndex
            )
        )
        viewModel.endBlockResize()
        assertFalse(viewModel.isTimelineRangeMode)
    }

    @Test
    fun duplicateSelectedClip_pushesFollowingFramesInsteadOfOverlapping() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        anchor.laneIndex = 0
        anchor.zOrder = 0
        companion.timeIndex = 1
        companion.laneIndex = 0
        companion.zOrder = 0
        tail.timeIndex = 3
        tail.laneIndex = 0
        tail.zOrder = 0

        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.selectBlock(clipBlock.id)
        viewModel.enterTimelineSelectionMode()
        viewModel.duplicateSelectedBlocks()

        val clips = viewModel.getBlocks().filter { it.isClipBlock() }.sortedBy { it.timeIndex }
        val pushedTail = requireNotNull(viewModel.getBlocks().firstOrNull { it.id == tail.id })
        assertEquals(2, clips.size)
        assertEquals(0, clips[0].timeIndex)
        assertEquals(2, clips[1].timeIndex)
        assertEquals(4, pushedTail.timeIndex)
        assertTrue(pushedTail.timeIndex >= clips[1].timeIndex + clips[1].durationUnits())
    }

    @Test
    fun addingFramesInsideClip_pushesRootFollowersWhenHostUsesAutoDuration() {
        anchor.laneIndex = 0
        anchor.zOrder = 0
        companion.timeIndex = 1
        companion.laneIndex = 0
        companion.zOrder = 0
        tail.timeIndex = 2
        tail.laneIndex = 0
        tail.zOrder = 0

        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())
        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        assertNull(clipBlock.clipDurationUnitsOverride)

        viewModel.selectBlock(clipBlock.id)
        viewModel.enterClip()
        viewModel.addFrame()
        viewModel.exitClip()

        val updatedClip = requireNotNull(viewModel.getBlocks().firstOrNull { it.id == clipBlock.id })
        val pushedTail = requireNotNull(viewModel.getBlocks().firstOrNull { it.id == tail.id })
        assertEquals(3, updatedClip.durationUnits())
        assertEquals(3, pushedTail.timeIndex)
    }

    @Test
    fun clipLongerThanInternalAnimation_loopsInRootComposite() {
        anchor.frame.layers.clear()
        anchor.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.RED
        )
        companion.timeIndex = 1
        companion.laneIndex = 0
        companion.zOrder = 0
        companion.frame.layers.clear()
        companion.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.BLUE
        )
        tail.timeIndex = 5
        tail.laneIndex = 2
        tail.zOrder = 2
        tail.frame.layers.clear()
        tail.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.TRANSPARENT
        )

        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())
        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.setBlockDurationUnits(clipBlock.id, 4)
        val frame0 = requireNotNull(viewModel.renderFrameComposite(0))
        val frame1 = requireNotNull(viewModel.renderFrameComposite(1))
        val frame2 = requireNotNull(viewModel.renderFrameComposite(2))
        val frame3 = requireNotNull(viewModel.renderFrameComposite(3))
        try {
            val p0 = firstVisiblePixel(frame0)
            val p1 = firstVisiblePixel(frame1)
            val p2 = firstVisiblePixel(frame2)
            val p3 = firstVisiblePixel(frame3)
            assertEquals("p0=$p0 p2=$p2", p0, p2)
            assertEquals("p1=$p1 p3=$p3", p1, p3)
            assertFalse("p0=$p0 p1=$p1", p0 == p1)
        } finally {
            frame0.recycle()
            frame1.recycle()
            frame2.recycle()
            frame3.recycle()
        }
    }

    @Test
    fun renderFrameComposite_insideClipUsesClipContextInsteadOfRootOnionSource() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        anchor.frame.layers.clear()
        anchor.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.RED
        )
        companion.timeIndex = 1
        companion.laneIndex = 0
        companion.zOrder = 0
        companion.frame.layers.clear()
        companion.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.BLUE
        )
        val rootOverlay = TimelineBlock(
            name = "Root Overlay",
            timeIndex = 0,
            laneIndex = 1,
            zOrder = 1,
            frame = Frame(
                durationMultiplier = 1f,
                layers = mutableListOf(TestProjectFactory.solidStageLayer(viewModel.project, Color.GREEN))
            )
        )
        scene.blocks += rootOverlay

        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val rootSignature = viewModel.getSceneFrameVisualSignature(0).cacheToken
        val rootComposite = requireNotNull(viewModel.renderFrameComposite(0))
        try {
            assertTrue(rootComposite.width > 0)
        } finally {
            rootComposite.recycle()
        }

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.selectBlock(clipBlock.id)
        viewModel.enterClip()

        val clipSignature = viewModel.getSceneFrameVisualSignature(0).cacheToken
        val clipComposite = requireNotNull(viewModel.renderFrameComposite(0))
        try {
            val clipPixel = firstVisiblePixel(clipComposite)
            assertFalse(rootSignature == clipSignature)
            assertTrue(
                "clipPixel=$clipPixel",
                Color.red(clipPixel) > Color.green(clipPixel)
            )
        } finally {
            clipComposite.recycle()
        }
    }

    @Test
    fun singleDrag_overOccupiedBlock_pushesDestinationForwardAndPreservesSourceLaneFrames() {
        assertTrue(viewModel.beginBlockDrag(anchor.id, Offset.Zero))

        viewModel.updateBlockDrag(
            pointerTimeSlot = companion.timeIndex.toFloat(),
            pointerLane = companion.laneIndex.toFloat(),
            hoveredTargetBlockId = companion.id
        )
        viewModel.endBlockDrag()

        val movedAnchor = viewModel.getBlocks().first { it.id == anchor.id }
        val movedCompanion = viewModel.getBlocks().first { it.id == companion.id }
        val movedTail = viewModel.getBlocks().first { it.id == tail.id }

        assertEquals(2, movedAnchor.timeIndex)
        assertEquals(1, movedAnchor.laneIndex)
        assertEquals(3, movedCompanion.timeIndex)
        assertEquals(1, movedCompanion.laneIndex)
        assertEquals(5, movedTail.timeIndex)
        assertEquals(0, movedTail.laneIndex)
    }

    @Test
    fun singleDrag_withoutExplicitSwapHint_previewsPushAndCommitsLayout() {
        assertTrue(viewModel.beginBlockDrag(anchor.id, Offset.Zero))

        viewModel.updateBlockDrag(
            pointerTimeSlot = companion.timeIndex.toFloat(),
            pointerLane = companion.laneIndex.toFloat(),
            hoveredTargetBlockId = null
        )

        val previewSession = requireNotNull(viewModel.timelineDragSession)
        assertEquals(null, previewSession.hoveredSwapTargetBlockId)
        val previewAnchor = requireNotNull(
            previewSession.previewResolvedLayout.firstOrNull { it.blockId == anchor.id }
        )
        val previewCompanion = requireNotNull(
            previewSession.previewResolvedLayout.firstOrNull { it.blockId == companion.id }
        )
        val previewTail = requireNotNull(
            previewSession.previewResolvedLayout.firstOrNull { it.blockId == tail.id }
        )
        assertEquals(2, previewAnchor.timeIndex)
        assertEquals(1, previewAnchor.laneIndex)
        assertEquals(3, previewCompanion.timeIndex)
        assertEquals(1, previewCompanion.laneIndex)
        assertEquals(5, previewTail.timeIndex)
        assertEquals(0, previewTail.laneIndex)

        viewModel.endBlockDrag()

        val movedAnchor = viewModel.getBlocks().first { it.id == anchor.id }
        val movedCompanion = viewModel.getBlocks().first { it.id == companion.id }
        val movedTail = viewModel.getBlocks().first { it.id == tail.id }
        assertEquals(2, movedAnchor.timeIndex)
        assertEquals(1, movedAnchor.laneIndex)
        assertEquals(3, movedCompanion.timeIndex)
        assertEquals(1, movedCompanion.laneIndex)
        assertEquals(5, movedTail.timeIndex)
        assertEquals(0, movedTail.laneIndex)
        assertEquals(anchor.id, viewModel.currentBlockId)
        assertEquals(2, viewModel.currentFrameIndex)
    }

    @Test
    fun singleDrag_previewPushWithDestinationFollower_keepsDraggedBlockAtTargetSlot() {
        anchor.frame.durationMultiplier = 2f
        val scene = requireNotNull(viewModel.getCurrentScene())
        val follower = TimelineBlock(
            name = "Follower",
            timeIndex = 3,
            laneIndex = 1,
            zOrder = 1,
            frame = Frame(durationMultiplier = 1f)
        )
        scene.blocks += follower

        assertTrue(viewModel.beginBlockDrag(anchor.id, Offset.Zero))

        viewModel.updateBlockDrag(
            pointerTimeSlot = companion.timeIndex.toFloat(),
            pointerLane = companion.laneIndex.toFloat(),
            hoveredTargetBlockId = null
        )

        val previewSession = requireNotNull(viewModel.timelineDragSession)
        assertEquals(null, previewSession.hoveredSwapTargetBlockId)
        val previewAnchor = requireNotNull(
            previewSession.previewResolvedLayout.firstOrNull { it.blockId == anchor.id }
        )
        val previewCompanion = requireNotNull(
            previewSession.previewResolvedLayout.firstOrNull { it.blockId == companion.id }
        )
        val previewFollower = requireNotNull(
            previewSession.previewResolvedLayout.firstOrNull { it.blockId == follower.id }
        )
        assertEquals(2, previewAnchor.timeIndex)
        assertEquals(1, previewAnchor.laneIndex)
        assertEquals(4, previewCompanion.timeIndex)
        assertEquals(1, previewFollower.laneIndex)
        assertEquals(5, previewFollower.timeIndex)
        assertEquals(1, previewCompanion.laneIndex)
        val previewTail = requireNotNull(
            previewSession.previewResolvedLayout.firstOrNull { it.blockId == tail.id }
        )
        assertEquals(5, previewTail.timeIndex)
        assertEquals(0, previewTail.laneIndex)
    }

    @Test
    fun singleDrag_beginAndEndWithoutTargetChange_keepsAllPlacementsIntact() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        companion.laneIndex = 0
        companion.timeIndex = 8
        companion.zOrder = 0
        val before = scene.blocks.associate { block -> block.id to Pair(block.timeIndex, block.laneIndex) }

        assertTrue(viewModel.beginBlockDrag(anchor.id, Offset.Zero))
        viewModel.endBlockDrag()

        val after = viewModel.getBlocks().associate { block -> block.id to Pair(block.timeIndex, block.laneIndex) }
        assertEquals(before, after)
    }

    @Test
    fun singleDrag_updateWithSameSlotAndLane_isNoOpAtCommit() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        companion.laneIndex = 0
        companion.timeIndex = 9
        companion.zOrder = 0
        viewModel.selectBlock(companion.id)

        assertTrue(viewModel.beginBlockDrag(anchor.id, Offset.Zero))
        viewModel.updateBlockDrag(
            pointerTimeSlot = anchor.timeIndex.toFloat(),
            pointerLane = anchor.laneIndex.toFloat(),
            hoveredTargetBlockId = null
        )
        viewModel.endBlockDrag()

        val unchangedAnchor = viewModel.getBlocks().first { it.id == anchor.id }
        val unchangedCompanion = viewModel.getBlocks().first { it.id == companion.id }
        val unchangedTail = viewModel.getBlocks().first { it.id == tail.id }
        assertEquals(0, unchangedAnchor.timeIndex)
        assertEquals(0, unchangedAnchor.laneIndex)
        assertEquals(9, unchangedCompanion.timeIndex)
        assertEquals(0, unchangedCompanion.laneIndex)
        assertEquals(5, unchangedTail.timeIndex)
        assertEquals(0, unchangedTail.laneIndex)
        assertEquals(anchor.id, viewModel.currentBlockId)
        assertEquals(anchor.id, viewModel.getTimelineFocusedBlockId())
        assertEquals(anchor.timeIndex, viewModel.currentFrameIndex)
    }

    @Test
    fun singleDrag_sameLaneIntoFreeGap_keepsFollowingFramesInPlace() {
        companion.laneIndex = 0
        companion.timeIndex = 6
        companion.zOrder = 0
        tail.timeIndex = 10
        tail.laneIndex = 0
        tail.zOrder = 0

        assertTrue(viewModel.beginBlockDrag(anchor.id, Offset.Zero))
        viewModel.updateBlockDrag(
            pointerTimeSlot = 2f,
            pointerLane = 0f,
            hoveredTargetBlockId = null
        )

        val previewSession = requireNotNull(viewModel.timelineDragSession)
        assertEquals(2, previewSession.previewResolvedLayout.first { it.blockId == anchor.id }.timeIndex)
        assertEquals(6, previewSession.previewResolvedLayout.first { it.blockId == companion.id }.timeIndex)
        assertEquals(10, previewSession.previewResolvedLayout.first { it.blockId == tail.id }.timeIndex)

        viewModel.endBlockDrag()

        val movedAnchor = viewModel.getBlocks().first { it.id == anchor.id }
        val unmovedCompanion = viewModel.getBlocks().first { it.id == companion.id }
        val unmovedTail = viewModel.getBlocks().first { it.id == tail.id }
        assertEquals(2, movedAnchor.timeIndex)
        assertEquals(0, movedAnchor.laneIndex)
        assertEquals(6, unmovedCompanion.timeIndex)
        assertEquals(0, unmovedCompanion.laneIndex)
        assertEquals(10, unmovedTail.timeIndex)
        assertEquals(0, unmovedTail.laneIndex)
    }

    @Test
    fun singleDrag_sameLanePushesOnlyCollidedFollowers() {
        anchor.frame.durationMultiplier = 2f
        companion.laneIndex = 0
        companion.timeIndex = 3
        companion.zOrder = 0
        tail.timeIndex = 8
        tail.laneIndex = 0
        tail.zOrder = 0

        assertTrue(viewModel.beginBlockDrag(anchor.id, Offset.Zero))
        viewModel.updateBlockDrag(
            pointerTimeSlot = 3f,
            pointerLane = 0f,
            hoveredTargetBlockId = null
        )
        viewModel.endBlockDrag()

        val movedAnchor = viewModel.getBlocks().first { it.id == anchor.id }
        val pushedCompanion = viewModel.getBlocks().first { it.id == companion.id }
        val unmovedTail = viewModel.getBlocks().first { it.id == tail.id }
        assertEquals(3, movedAnchor.timeIndex)
        assertEquals(5, pushedCompanion.timeIndex)
        assertEquals(8, unmovedTail.timeIndex)
    }

    @Test
    fun singleDrag_sameLane_forwardPastLongFrame_keepsPassedFrameFixedAndPushesNextCollision() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        anchor.frame.durationMultiplier = 1f
        companion.laneIndex = 0
        companion.timeIndex = 1
        companion.zOrder = 0
        companion.frame.durationMultiplier = 3f
        tail.timeIndex = 4
        tail.laneIndex = 0
        tail.zOrder = 0
        val trailing = TimelineBlock(
            name = "Trailing",
            timeIndex = 7,
            laneIndex = 0,
            zOrder = 0,
            frame = Frame(durationMultiplier = 1f)
        )
        scene.blocks += trailing

        assertTrue(viewModel.beginBlockDrag(anchor.id, Offset.Zero))
        viewModel.updateBlockDrag(
            pointerTimeSlot = 4f,
            pointerLane = 0f,
            hoveredTargetBlockId = null
        )
        viewModel.endBlockDrag()

        val movedAnchor = viewModel.getBlocks().first { it.id == anchor.id }
        val fixedLongCompanion = viewModel.getBlocks().first { it.id == companion.id }
        val pushedTail = viewModel.getBlocks().first { it.id == tail.id }
        val fixedTrailing = viewModel.getBlocks().first { it.id == trailing.id }
        assertEquals(4, movedAnchor.timeIndex)
        assertEquals(1, fixedLongCompanion.timeIndex)
        assertEquals(5, pushedTail.timeIndex)
        assertEquals(7, fixedTrailing.timeIndex)
    }

    @Test
    fun singleDrag_sameLane_forwardPastSeveralShortFrames_keepsThemFixed() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        anchor.frame.durationMultiplier = 3f
        companion.laneIndex = 0
        companion.timeIndex = 3
        companion.zOrder = 0
        tail.timeIndex = 4
        tail.laneIndex = 0
        tail.zOrder = 0
        val blocker = TimelineBlock(
            name = "Blocker",
            timeIndex = 6,
            laneIndex = 0,
            zOrder = 0,
            frame = Frame(durationMultiplier = 2f)
        )
        scene.blocks += blocker

        assertTrue(viewModel.beginBlockDrag(anchor.id, Offset.Zero))
        viewModel.updateBlockDrag(
            pointerTimeSlot = 5f,
            pointerLane = 0f,
            hoveredTargetBlockId = null
        )
        viewModel.endBlockDrag()

        val movedAnchor = viewModel.getBlocks().first { it.id == anchor.id }
        val fixedCompanion = viewModel.getBlocks().first { it.id == companion.id }
        val fixedTail = viewModel.getBlocks().first { it.id == tail.id }
        val pushedBlocker = viewModel.getBlocks().first { it.id == blocker.id }
        assertEquals(5, movedAnchor.timeIndex)
        assertEquals(3, fixedCompanion.timeIndex)
        assertEquals(4, fixedTail.timeIndex)
        assertEquals(8, pushedBlocker.timeIndex)
    }

    @Test
    fun singleDrag_sameLane_forwardBeforeLongFrameEnds_pushesThatLongFrame() {
        companion.laneIndex = 0
        companion.timeIndex = 2
        companion.zOrder = 0
        companion.frame.durationMultiplier = 3f
        tail.timeIndex = 7
        tail.laneIndex = 0
        tail.zOrder = 0

        assertTrue(viewModel.beginBlockDrag(anchor.id, Offset.Zero))
        viewModel.updateBlockDrag(
            pointerTimeSlot = 4f,
            pointerLane = 0f,
            hoveredTargetBlockId = null
        )
        viewModel.endBlockDrag()

        val movedAnchor = viewModel.getBlocks().first { it.id == anchor.id }
        val pushedLongCompanion = viewModel.getBlocks().first { it.id == companion.id }
        val fixedTail = viewModel.getBlocks().first { it.id == tail.id }
        assertEquals(4, movedAnchor.timeIndex)
        assertEquals(5, pushedLongCompanion.timeIndex)
        assertEquals(8, fixedTail.timeIndex)
    }

    @Test
    fun boxSelection_addsIntersectingBlocksWithoutDroppingExistingSelection() {
        viewModel.enterTimelineSelectionMode()

        viewModel.addBlocksFromBoxSelection(
            slotStart = 1f,
            slotEnd = 4.4f,
            laneStart = 0f,
            laneEnd = 1.4f
        )

        assertTrue(viewModel.isBlockSelected(anchor.id))
        assertTrue(viewModel.isBlockSelected(companion.id))
        assertFalse(viewModel.isBlockSelected(tail.id))
        assertEquals(2, viewModel.getSelectedBlockCount())
    }

    @Test
    fun undoRedoAfterGroupMove_restoresLayoutAndKeepsSelection() {
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)

        assertTrue(viewModel.beginMultiBlockDrag(anchor.id, Offset.Zero))
        viewModel.updateMultiBlockDrag(pointerTimeSlot = 3f, pointerLane = 1f)
        viewModel.endMultiBlockDrag()

        assertTrue(viewModel.canUndo)
        assertEquals(setOf(anchor.id, companion.id), setOf(anchor.id, companion.id).filterTo(linkedSetOf()) { viewModel.isBlockSelected(it) })

        viewModel.undo()

        val restoredAnchor = viewModel.getBlocks().first { it.id == anchor.id }
        val restoredCompanion = viewModel.getBlocks().first { it.id == companion.id }
        assertEquals(0, restoredAnchor.timeIndex)
        assertEquals(0, restoredAnchor.laneIndex)
        assertEquals(2, restoredCompanion.timeIndex)
        assertEquals(1, restoredCompanion.laneIndex)
        assertTrue(viewModel.isBlockSelected(anchor.id))
        assertTrue(viewModel.isBlockSelected(companion.id))

        viewModel.redo()

        val movedAnchor = viewModel.getBlocks().first { it.id == anchor.id }
        val movedCompanion = viewModel.getBlocks().first { it.id == companion.id }
        assertEquals(3, movedAnchor.timeIndex)
        assertEquals(1, movedAnchor.laneIndex)
        assertEquals(5, movedCompanion.timeIndex)
        assertEquals(2, movedCompanion.laneIndex)
        assertTrue(viewModel.isBlockSelected(anchor.id))
        assertTrue(viewModel.isBlockSelected(companion.id))
    }

    @Test
    fun duplicateSelectedBlocks_withRipple_opensSpaceForInsertedCopies() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        val laneNeighbor = TimelineBlock(name = "Neighbor", timeIndex = 3, laneIndex = 0, zOrder = 0, frame = Frame(durationMultiplier = 2f))
        scene.blocks += laneNeighbor
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)

        viewModel.duplicateSelectedBlocks()

        val duplicateNames = viewModel.getBlocks().filter { it.name.endsWith("Copy") }
        assertEquals(2, duplicateNames.size)
        val duplicatedAnchor = duplicateNames.first { it.name.startsWith("Anchor") }
        val duplicatedCompanion = duplicateNames.first { it.name.startsWith("Companion") }
        val movedNeighbor = viewModel.getBlocks().first { it.id == laneNeighbor.id }

        assertEquals(3, duplicatedAnchor.timeIndex)
        assertEquals(5, duplicatedCompanion.timeIndex)
        assertEquals(4, movedNeighbor.timeIndex)
    }

    @Test
    fun addFrame_insertsDirectlyAfterSelectedFrame_andPushesFollowingBlocksInSameLane() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        val laneNeighbor = TimelineBlock(name = "Neighbor", timeIndex = 1, laneIndex = 0, zOrder = 0, frame = Frame(durationMultiplier = 1f))
        scene.blocks += laneNeighbor

        viewModel.addFrame()

        val insertedBlock = requireNotNull(viewModel.getCurrentBlock())
        val movedAnchor = viewModel.getBlocks().first { it.id == anchor.id }
        val movedNeighbor = viewModel.getBlocks().first { it.id == laneNeighbor.id }
        val untouchedCompanion = viewModel.getBlocks().first { it.id == companion.id }

        assertEquals(1, insertedBlock.timeIndex)
        assertEquals(0, insertedBlock.laneIndex)
        assertEquals(0, movedAnchor.timeIndex)
        assertEquals(2, movedNeighbor.timeIndex)
        assertEquals(2, untouchedCompanion.timeIndex)
        assertEquals(insertedBlock.id, viewModel.getCurrentBlock()?.id)
        assertEquals(insertedBlock.id, viewModel.getTimelineFocusedBlockId())
        assertEquals(1, viewModel.currentFrameIndex)
    }

    @Test
    fun addFrame_inEmptySlot_insertsAtSelectedTimeUsingLastFocusedLane() {
        viewModel.selectBlock(companion.id)
        viewModel.selectFrameAtSlot(4f)

        viewModel.addFrame()

        val insertedBlock = requireNotNull(viewModel.getCurrentBlock())
        val movedCompanion = viewModel.getBlocks().first { it.id == companion.id }
        val untouchedTail = viewModel.getBlocks().first { it.id == tail.id }

        assertEquals(4, insertedBlock.timeIndex)
        assertEquals(companion.laneIndex, insertedBlock.laneIndex)
        assertEquals(2, movedCompanion.timeIndex)
        assertEquals(5, untouchedTail.timeIndex)
        assertEquals(insertedBlock.id, viewModel.currentBlockId)
        assertEquals(insertedBlock.id, viewModel.getTimelineFocusedBlockId())
        assertEquals(4, viewModel.currentFrameIndex)
    }

    @Test
    fun selectFrameAtEmptySlot_clearsTimelineFocusedBlockWithoutDroppingEditingAnchor() {
        viewModel.selectBlock(companion.id)

        viewModel.selectFrameAtSlot(4f)

        assertEquals(4, viewModel.currentFrameIndex)
        assertNull(viewModel.currentBlockId)
        assertEquals(companion.id, viewModel.editingFocusedBlockId)
        assertNull(viewModel.getTimelineFocusedBlockId())
        assertNull(viewModel.getCurrentBlock())
    }

    @Test
    fun duplicateFrame_insertsCopyAfterSelectedFrame_andPushesFollowingBlocksInSameLane() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        val laneNeighbor = TimelineBlock(name = "Neighbor", timeIndex = 1, laneIndex = 0, zOrder = 0, frame = Frame(durationMultiplier = 1f))
        scene.blocks += laneNeighbor

        viewModel.duplicateFrame()

        val duplicatedBlock = requireNotNull(viewModel.getCurrentBlock())
        val originalAnchor = viewModel.getBlocks().first { it.id == anchor.id }
        val movedNeighbor = viewModel.getBlocks().first { it.id == laneNeighbor.id }
        val untouchedCompanion = viewModel.getBlocks().first { it.id == companion.id }

        assertEquals("Anchor Copy", duplicatedBlock.name)
        assertEquals(1, duplicatedBlock.timeIndex)
        assertEquals(0, duplicatedBlock.laneIndex)
        assertEquals(0, originalAnchor.timeIndex)
        assertEquals(2, movedNeighbor.timeIndex)
        assertEquals(2, untouchedCompanion.timeIndex)
        assertEquals(duplicatedBlock.id, viewModel.currentBlockId)
        assertEquals(1, viewModel.currentFrameIndex)
    }

    @Test
    fun addFrame_startsWithSingleDefaultLayerWithoutSharingContent() {
        anchor.frame = Frame(durationMs = 200L, durationMultiplier = 1f).apply {
            layers[0].name = "Sketch"
            layers[0].opacity = 0.42f
            layers[0].isVisible = false
            layers[0].isLocked = true
        }

        viewModel.addFrame()

        val insertedLayer = requireNotNull(viewModel.getCurrentLayer())
        val referenceLayer = anchor.frame.layers.first()

        assertEquals("Drawing", insertedLayer.name)
        assertEquals(1f, insertedLayer.opacity, 0.0001f)
        assertTrue(insertedLayer.isVisible)
        assertFalse(insertedLayer.isLocked)
        assertEquals(1, requireNotNull(viewModel.getCurrentFrame()).layers.size)
        assertEquals(200L, requireNotNull(viewModel.getCurrentFrame()).durationMs)
        assertFalse(insertedLayer.id == referenceLayer.id)
        assertNull(insertedLayer.bitmap)
        assertFalse(insertedLayer.raster === referenceLayer.raster)
    }

    @Test
    fun onionSkinFrameReferences_skipCurrentFrameAndPreserveRealNeighborIndices() {
        viewModel.setOnionSkinEnabled(true)
        viewModel.setOnionSkinPreviousFrames(3)
        viewModel.setOnionSkinNextFrames(4)
        viewModel.selectBlock(companion.id)

        val previousReferences = viewModel.getOnionSkinPreviousFrameReferences()
        val nextReferences = viewModel.getOnionSkinNextFrameReferences()

        assertEquals(listOf(0), previousReferences.map { it.frameIndex })
        assertEquals(listOf(5), nextReferences.map { it.frameIndex })
        assertFalse(previousReferences.any { it.frameIndex == viewModel.currentFrameIndex })
        assertFalse(nextReferences.any { it.frameIndex == viewModel.currentFrameIndex })
    }

    @Test
    fun onionSkinFrameReferences_respectConfiguredFrameDistanceAcrossGaps() {
        viewModel.setOnionSkinEnabled(true)
        viewModel.setOnionSkinPreviousFrames(1)
        viewModel.setOnionSkinNextFrames(2)
        viewModel.selectBlock(companion.id)

        val previousReferences = viewModel.getOnionSkinPreviousFrameReferences()
        val nextReferences = viewModel.getOnionSkinNextFrameReferences()

        assertTrue(previousReferences.isEmpty())
        assertTrue(nextReferences.isEmpty())
    }

    @Test
    fun onionSkinFrameReferences_skipCurrentElongatedBlockWithoutPullingFartherBlocksIntoRange() {
        viewModel.setBlockDurationUnits(anchor.id, 3)
        viewModel.moveBlock(companion.id, toTimeIndex = 4, toLaneIndex = companion.laneIndex)
        viewModel.moveBlock(tail.id, toTimeIndex = 6, toLaneIndex = tail.laneIndex)
        viewModel.setOnionSkinEnabled(true)
        viewModel.setOnionSkinPreviousFrames(2)
        viewModel.setOnionSkinNextFrames(2)
        viewModel.selectFrame(1)

        val previousReferences = viewModel.getOnionSkinPreviousFrameReferences()
        val nextReferences = viewModel.getOnionSkinNextFrameReferences()

        assertTrue(previousReferences.isEmpty())
        assertTrue(nextReferences.isEmpty())
        assertFalse(nextReferences.any { it.frame === anchor.frame })
    }

    @Test
    fun timelineRenderState_virtualizesVisiblePlacementsAndCachesEmptyPreviewState() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        scene.blocks.clear()
        repeat(500) { index ->
            scene.blocks += TimelineBlock(
                name = "Empty $index",
                timeIndex = index,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
        }
        viewModel.selectFrame(0)

        val renderState = viewModel.getTimelineRenderState(
            slotWidthPx = 72f,
            rowHeightPx = 64f,
            rowSpacingPx = 8f,
            viewportWidthPx = 360f,
            viewportHeightPx = 160f
        )

        assertEquals(506, renderState.totalColumns)
        assertTrue(renderState.visiblePlacements.size < renderState.placements.size)
        assertTrue(renderState.visiblePlacements.size <= 8)
        assertFalse(viewModel.canRenderBlockPreview(scene.blocks.first().id))
        assertNull(viewModel.renderBlockComposite(scene.blocks.first().id))
        assertEquals(scene.blocks.first().id, viewModel.getBlocksAtTime(0).firstOrNull()?.id)
        assertEquals(scene.blocks[120].id, viewModel.getBlocksAtTime(120).firstOrNull()?.id)
    }

    @Test
    fun timelineRenderState_usesAdaptiveDetailModeAndOverscanAtLowZoom() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        scene.blocks.clear()
        repeat(500) { index ->
            scene.blocks += TimelineBlock(
                name = "Dense $index",
                timeIndex = index,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
        }
        scene.blocks.first().frame.layers.clear()
        scene.blocks.first().frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = 0xFF3366CC.toInt()
        )

        val compactState = viewModel.getTimelineRenderState(
            slotWidthPx = 30f,
            rowHeightPx = 64f,
            rowSpacingPx = 8f,
            viewportWidthPx = 360f,
            viewportHeightPx = 160f
        )
        val minimalState = viewModel.getTimelineRenderState(
            slotWidthPx = 20f,
            rowHeightPx = 64f,
            rowSpacingPx = 8f,
            viewportWidthPx = 360f,
            viewportHeightPx = 160f
        )

        assertEquals(TimelineDetailMode.COMPACT, compactState.detailMode)
        assertEquals(TimelineDetailMode.MINIMAL, minimalState.detailMode)
        assertTrue(compactState.previewableBlockIds.contains(scene.blocks.first().id))
        assertTrue(minimalState.previewableBlockIds.isEmpty())
        assertEquals(13, compactState.lastVisibleColumn)
        assertEquals(18, minimalState.lastVisibleColumn)
    }

    @Test
    fun timelinePreviewHelpers_usePerBlockRevision_andExposeLowResTargets() {
        val detailedKey = viewModel.getBlockPreviewCacheKey(anchor.id, TimelineDetailMode.DETAILED)
        val compactKey = viewModel.getBlockPreviewCacheKey(anchor.id, TimelineDetailMode.COMPACT)
        val minimalKey = viewModel.getBlockPreviewCacheKey(anchor.id, TimelineDetailMode.MINIMAL)
        val companionKey = viewModel.getBlockPreviewCacheKey(companion.id, TimelineDetailMode.DETAILED)
        val tallerKey = viewModel.getBlockPreviewCacheKey(
            anchor.id,
            TimelineDetailMode.DETAILED,
            previewLongEdgePx = viewModel.getTimelinePreviewLongEdgePx(
                detailMode = TimelineDetailMode.DETAILED,
                availableHeightPx = 90f
            )
        )

        assertFalse(detailedKey == compactKey)
        assertFalse(compactKey == minimalKey)
        assertFalse(detailedKey == tallerKey)
        assertEquals(64, viewModel.getTimelinePreviewLongEdgePx(TimelineDetailMode.DETAILED))
        assertEquals(40, viewModel.getTimelinePreviewLongEdgePx(TimelineDetailMode.COMPACT))
        assertNull(viewModel.getTimelinePreviewLongEdgePx(TimelineDetailMode.MINIMAL))

        viewModel.setLayerOpacity(0, 0.42f)

        val updatedDetailedKey = viewModel.getBlockPreviewCacheKey(anchor.id, TimelineDetailMode.DETAILED)
        val unchangedCompanionKey = viewModel.getBlockPreviewCacheKey(companion.id, TimelineDetailMode.DETAILED)
        assertFalse(detailedKey == updatedDetailedKey)
        assertEquals(companionKey, unchangedCompanionKey)
        assertEquals(1, viewModel.getBlockPreviewVersion(anchor.id))
        assertEquals(0, viewModel.getBlockPreviewVersion(companion.id))
    }

    @Test
    fun renderTimelineBlockPreviewBitmap_downscalesByDetailMode() {
        anchor.frame.layers.clear()
        anchor.frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = 0xFFFF8844.toInt()
        )

        val detailed = requireNotNull(
            viewModel.renderTimelineBlockPreviewBitmap(anchor.id, TimelineDetailMode.DETAILED)
        )
        val compact = requireNotNull(
            viewModel.renderTimelineBlockPreviewBitmap(anchor.id, TimelineDetailMode.COMPACT)
        )

        assertTrue(maxOf(detailed.width, detailed.height) <= 64)
        assertTrue(maxOf(compact.width, compact.height) <= 40)
    }

    @Test
    fun previewRevision_advancesOnRasterChangeUndoAndRedo_forCurrentBlockOnly() {
        val companionKeyBefore = viewModel.getBlockPreviewCacheKey(companion.id, TimelineDetailMode.DETAILED)
        val originalVersion = viewModel.getBlockPreviewVersion(anchor.id)
        viewModel.ensureCurrentFrameBitmap()
        viewModel.pushUndoSnapshot()

        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
        }
        viewModel.replaceCurrentLayerStageBitmap(bitmap)

        val afterEditVersion = viewModel.getBlockPreviewVersion(anchor.id)
        assertTrue(afterEditVersion > originalVersion)

        viewModel.undo()
        val afterUndoVersion = viewModel.getBlockPreviewVersion(anchor.id)
        assertTrue(afterUndoVersion > afterEditVersion)

        viewModel.redo()
        val afterRedoVersion = viewModel.getBlockPreviewVersion(anchor.id)
        assertTrue(afterRedoVersion > afterUndoVersion)
        assertEquals(companionKeyBefore, viewModel.getBlockPreviewCacheKey(companion.id, TimelineDetailMode.DETAILED))
    }

    @Test
    fun renderTimelineBlockPreviewBitmap_clearsOnUndoToEmptyAndRestoresOnRedo() {
        val redBitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
        }
        try {
            viewModel.ensureCurrentFrameBitmap()
            viewModel.pushUndoSnapshot()
            viewModel.replaceCurrentLayerStageBitmap(redBitmap)

            val previewAfterEdit = requireNotNull(
                viewModel.renderTimelineBlockPreviewBitmap(anchor.id, TimelineDetailMode.DETAILED)
            )
            try {
                assertTrue(previewAfterEdit.width > 0)
                assertTrue(previewAfterEdit.height > 0)
            } finally {
                previewAfterEdit.recycle()
            }

            viewModel.undo()
            assertNull(viewModel.renderTimelineBlockPreviewBitmap(anchor.id, TimelineDetailMode.DETAILED))

            viewModel.redo()
            val previewAfterRedo = requireNotNull(
                viewModel.renderTimelineBlockPreviewBitmap(anchor.id, TimelineDetailMode.DETAILED)
            )
            try {
                assertTrue(previewAfterRedo.width > 0)
                assertTrue(previewAfterRedo.height > 0)
            } finally {
                previewAfterRedo.recycle()
            }
        } finally {
            redBitmap.recycle()
        }
    }

    @Test
    fun sceneFrameVisualSignature_changesOnlyForAffectedFrame() {
        val frameZeroBefore = viewModel.getSceneFrameVisualSignature(0).cacheToken
        val frameTwoBefore = viewModel.getSceneFrameVisualSignature(2).cacheToken

        viewModel.setLayerOpacity(0, 0.55f)

        val frameZeroAfter = viewModel.getSceneFrameVisualSignature(0).cacheToken
        val frameTwoAfter = viewModel.getSceneFrameVisualSignature(2).cacheToken

        assertFalse(frameZeroBefore == frameZeroAfter)
        assertEquals(frameTwoBefore, frameTwoAfter)
    }

    @Test
    fun beginBlockResize_allowsSelectedActiveBlockInSelectionMode() {
        viewModel.enterTimelineSelectionMode()

        assertTrue(
            viewModel.beginBlockResize(
                blockId = anchor.id,
                startTimeIndex = anchor.timeIndex,
                initialDurationUnits = 1,
                anchorLeftContentX = 0f,
                initialPointerContentX = 72f,
                laneIndex = anchor.laneIndex
            )
        )

        viewModel.updateBlockResize(contentX = 144f, slotWidthPx = 72f)
        viewModel.endBlockResize()

        assertEquals(2, viewModel.getBlockDurationUnits(anchor.id))
    }

    @Test
    fun beginBlockResize_withMultipleSelectedBlocks_appliesSameDeltaToAll() {
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)

        assertTrue(
            viewModel.beginBlockResize(
                blockId = anchor.id,
                startTimeIndex = anchor.timeIndex,
                initialDurationUnits = 1,
                anchorLeftContentX = 0f,
                initialPointerContentX = 72f,
                laneIndex = anchor.laneIndex
            )
        )

        viewModel.updateBlockResize(contentX = 144f, slotWidthPx = 72f)
        viewModel.endBlockResize()

        assertEquals(2, viewModel.getBlockDurationUnits(anchor.id))
        assertEquals(2, viewModel.getBlockDurationUnits(companion.id))
        assertEquals(2, viewModel.getBlocks().first { it.id == companion.id }.timeIndex)
    }

    @Test
    fun multiBlockResize_sameLane_pushesSelectedAndFollowersForwardWithoutOverlap() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        companion.timeIndex = 1
        companion.laneIndex = 0
        companion.zOrder = 0
        val follower = TimelineBlock(
            name = "Follower",
            timeIndex = 2,
            laneIndex = 0,
            zOrder = 0,
            frame = Frame(durationMultiplier = 1f)
        )
        tail.timeIndex = 4
        tail.laneIndex = 0
        tail.zOrder = 0
        scene.blocks += follower
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)

        assertTrue(
            viewModel.beginBlockResize(
                blockId = anchor.id,
                startTimeIndex = anchor.timeIndex,
                initialDurationUnits = 1,
                anchorLeftContentX = 0f,
                initialPointerContentX = 72f,
                laneIndex = anchor.laneIndex
            )
        )

        viewModel.updateBlockResize(contentX = 144f, slotWidthPx = 72f)
        viewModel.endBlockResize()

        val resizedAnchor = viewModel.getBlocks().first { it.id == anchor.id }
        val resizedCompanion = viewModel.getBlocks().first { it.id == companion.id }
        val pushedFollower = viewModel.getBlocks().first { it.id == follower.id }
        val pushedTail = viewModel.getBlocks().first { it.id == tail.id }

        assertEquals(2, viewModel.getBlockDurationUnits(anchor.id))
        assertEquals(2, viewModel.getBlockDurationUnits(companion.id))
        assertEquals(0, resizedAnchor.timeIndex)
        assertEquals(2, resizedCompanion.timeIndex)
        assertEquals(4, pushedFollower.timeIndex)
        assertEquals(5, pushedTail.timeIndex)
    }

    @Test
    fun multiBlockResize_sameLane_cascadesAcrossThreeSelectedBlocks() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        companion.timeIndex = 1
        companion.laneIndex = 0
        companion.zOrder = 0
        tail.timeIndex = 2
        tail.laneIndex = 0
        tail.zOrder = 0
        val follower = TimelineBlock(
            name = "Follower",
            timeIndex = 3,
            laneIndex = 0,
            zOrder = 0,
            frame = Frame(durationMultiplier = 1f)
        )
        scene.blocks += follower
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        viewModel.toggleBlockSelection(tail.id)

        assertTrue(
            viewModel.beginBlockResize(
                blockId = anchor.id,
                startTimeIndex = anchor.timeIndex,
                initialDurationUnits = 1,
                anchorLeftContentX = 0f,
                initialPointerContentX = 72f,
                laneIndex = anchor.laneIndex
            )
        )

        viewModel.updateBlockResize(contentX = 144f, slotWidthPx = 72f)
        viewModel.endBlockResize()

        val resizedAnchor = viewModel.getBlocks().first { it.id == anchor.id }
        val resizedCompanion = viewModel.getBlocks().first { it.id == companion.id }
        val resizedTail = viewModel.getBlocks().first { it.id == tail.id }
        val pushedFollower = viewModel.getBlocks().first { it.id == follower.id }

        assertEquals(0, resizedAnchor.timeIndex)
        assertEquals(2, resizedCompanion.timeIndex)
        assertEquals(4, resizedTail.timeIndex)
        assertEquals(6, pushedFollower.timeIndex)
        assertEquals(2, viewModel.getBlockDurationUnits(anchor.id))
        assertEquals(2, viewModel.getBlockDurationUnits(companion.id))
        assertEquals(2, viewModel.getBlockDurationUnits(tail.id))
    }

    @Test
    fun multiBlockResize_sameLane_doesNotAffectOtherLanes() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        companion.timeIndex = 1
        companion.laneIndex = 0
        companion.zOrder = 0
        val otherLaneBlock = TimelineBlock(
            name = "OtherLane",
            timeIndex = 1,
            laneIndex = 2,
            zOrder = 2,
            frame = Frame(durationMultiplier = 1f)
        )
        scene.blocks += otherLaneBlock
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)

        assertTrue(
            viewModel.beginBlockResize(
                blockId = anchor.id,
                startTimeIndex = anchor.timeIndex,
                initialDurationUnits = 1,
                anchorLeftContentX = 0f,
                initialPointerContentX = 72f,
                laneIndex = anchor.laneIndex
            )
        )

        viewModel.updateBlockResize(contentX = 144f, slotWidthPx = 72f)
        viewModel.endBlockResize()

        val unchangedOtherLane = viewModel.getBlocks().first { it.id == otherLaneBlock.id }
        assertEquals(1, unchangedOtherLane.timeIndex)
        assertEquals(2, unchangedOtherLane.laneIndex)
        assertEquals(1, viewModel.getBlockDurationUnits(otherLaneBlock.id))
    }

    @Test
    fun singleBlockResize_withGap_keepsFollowingFrameInPlaceUntilOverlap() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        companion.timeIndex = 4
        companion.laneIndex = 0
        companion.zOrder = 0
        tail.timeIndex = 7

        assertTrue(
            viewModel.beginBlockResize(
                blockId = anchor.id,
                startTimeIndex = anchor.timeIndex,
                initialDurationUnits = 1,
                anchorLeftContentX = 0f,
                initialPointerContentX = 72f,
                laneIndex = anchor.laneIndex
            )
        )

        viewModel.updateBlockResize(contentX = 216f, slotWidthPx = 72f)
        viewModel.endBlockResize()

        val resizedAnchor = viewModel.getBlocks().first { it.id == anchor.id }
        val untouchedCompanion = viewModel.getBlocks().first { it.id == companion.id }
        val untouchedTail = viewModel.getBlocks().first { it.id == tail.id }

        assertEquals(3, viewModel.getBlockDurationUnits(anchor.id))
        assertEquals(0, resizedAnchor.timeIndex)
        assertEquals(4, untouchedCompanion.timeIndex)
        assertEquals(0, untouchedCompanion.laneIndex)
        assertEquals(7, untouchedTail.timeIndex)
    }

    @Test
    fun singleBlockResize_withOverlap_pushesFollowingFramesForward() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        companion.timeIndex = 1
        companion.laneIndex = 0
        companion.zOrder = 0
        tail.timeIndex = 4
        tail.laneIndex = 0
        tail.zOrder = 0
        val follower = TimelineBlock(
            name = "Follower",
            timeIndex = 2,
            laneIndex = 0,
            zOrder = 0,
            frame = Frame(durationMultiplier = 1f)
        )
        scene.blocks += follower

        assertTrue(
            viewModel.beginBlockResize(
                blockId = anchor.id,
                startTimeIndex = anchor.timeIndex,
                initialDurationUnits = 1,
                anchorLeftContentX = 0f,
                initialPointerContentX = 72f,
                laneIndex = anchor.laneIndex
            )
        )

        viewModel.updateBlockResize(contentX = 216f, slotWidthPx = 72f)
        viewModel.endBlockResize()

        val resizedAnchor = viewModel.getBlocks().first { it.id == anchor.id }
        val pushedCompanion = viewModel.getBlocks().first { it.id == companion.id }
        val pushedFollower = viewModel.getBlocks().first { it.id == follower.id }
        val pushedTail = viewModel.getBlocks().first { it.id == tail.id }

        assertEquals(3, viewModel.getBlockDurationUnits(anchor.id))
        assertEquals(0, resizedAnchor.timeIndex)
        assertEquals(3, pushedCompanion.timeIndex)
        assertEquals(4, pushedFollower.timeIndex)
        assertEquals(5, pushedTail.timeIndex)
    }
}
