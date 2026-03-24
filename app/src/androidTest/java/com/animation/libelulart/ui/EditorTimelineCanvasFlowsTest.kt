package com.animation.libelulart.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PointF
import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.animation.libelulart.MainActivity
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.ui.canvas.DrawingView
import com.animation.libelulart.viewmodel.AnimationViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorTimelineCanvasFlowsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun clearProjects() {
        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.availableProjects.toList().forEach { viewModel.deleteProjectById(it.id) }
        }
    }

    @Test
    fun drawAcrossFrames_switchingRulerRestoresPerFrameArtwork() {
        createProject("Frames QA")

        drawHorizontalStrokeNearCanvasCenter(yOffset = -120f)
        waitUntilCurrentRasterIsNotEmpty()
        val frameOneSignature = captureCurrentRasterSignature()

        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() == 2 && viewModel().currentFrameIndex == 1 }

        drawHorizontalStrokeNearCanvasCenter(yOffset = 120f)
        waitUntilCurrentRasterIsNotEmpty()
        val frameTwoSignature = captureCurrentRasterSignature()
        assertFalse(frameOneSignature == frameTwoSignature)

        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 0 }
        assertTrue(captureCurrentRasterSignature() == frameOneSignature)

        composeRule.onNodeWithContentDescription("Ruler Frame 2").performClick()
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 1 }
        assertTrue(captureCurrentRasterSignature() == frameTwoSignature)
    }

    @Test
    fun undoAcrossFrames_keepsOtherFrameArtworkIntact() {
        createProject("Undo Timeline QA")

        drawHorizontalStrokeNearCanvasCenter(yOffset = -120f)
        waitUntilCurrentRasterIsNotEmpty()
        val frameOneSignature = captureCurrentRasterSignature()

        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() == 2 && viewModel().currentFrameIndex == 1 }

        drawHorizontalStrokeNearCanvasCenter(yOffset = 120f)
        waitUntilCurrentRasterIsNotEmpty()
        val frameTwoSignature = captureCurrentRasterSignature()
        assertFalse(frameOneSignature == frameTwoSignature)

        composeRule.runOnIdle { viewModel().undo() }
        composeRule.waitForIdle()
        val frameTwoAfterUndo = captureCurrentRasterSignature()
        assertFalse(frameTwoAfterUndo == frameTwoSignature)

        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 0 }
        assertTrue(captureCurrentRasterSignature() == frameOneSignature)

        composeRule.onNodeWithContentDescription("Ruler Frame 2").performClick()
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 1 }
        assertTrue(captureCurrentRasterSignature() == frameTwoAfterUndo)
    }

    @Test
    fun redoAcrossFrames_restoresFrameSpecificArtworkAfterFrameSwitch() {
        createProject("Redo Timeline QA")

        drawHorizontalStrokeNearCanvasCenter(yOffset = -120f)
        waitUntilCurrentRasterIsNotEmpty()
        val frameOneSignature = captureCurrentRasterSignature()

        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() == 2 && viewModel().currentFrameIndex == 1 }

        drawHorizontalStrokeNearCanvasCenter(yOffset = 120f)
        waitUntilCurrentRasterIsNotEmpty()
        val frameTwoSignature = captureCurrentRasterSignature()
        assertFalse(frameOneSignature == frameTwoSignature)

        composeRule.runOnIdle { viewModel().undo() }
        composeRule.waitForIdle()
        val frameTwoAfterUndo = captureCurrentRasterSignature()
        assertFalse(frameTwoAfterUndo == frameTwoSignature)

        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 0 }
        assertTrue(captureCurrentRasterSignature() == frameOneSignature)

        composeRule.runOnIdle { viewModel().redo() }
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 1 }
        assertTrue(captureCurrentRasterSignature() == frameTwoSignature)
    }

    @Test
    fun undoRedoPlaybackAndOnionSkin_stayConsistentAcrossTimeline() {
        createProject("Playback QA")
        drawHorizontalStrokeNearCanvasCenter(yOffset = -120f)
        waitUntilCurrentRasterIsNotEmpty()
        val frameOneSignature = captureCurrentRasterSignature()
        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() == 2 && viewModel().currentFrameIndex == 1 }
        drawHorizontalStrokeNearCanvasCenter(yOffset = 120f)
        waitUntilCurrentRasterIsNotEmpty()
        val frameTwoSignature = captureCurrentRasterSignature()

        composeRule.runOnIdle { viewModel().undo() }
        composeRule.waitForIdle()
        val frameTwoAfterUndo = captureCurrentRasterSignature()
        assertFalse(frameTwoAfterUndo == frameTwoSignature)

        composeRule.runOnIdle { viewModel().redo() }
        composeRule.waitForIdle()
        assertTrue(captureCurrentRasterSignature() == frameTwoSignature)

        composeRule.onNodeWithContentDescription("Onion Skin").performClick()
        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView()
            drawingView != null &&
                drawingView.isOnionSkinEnabledForTesting() &&
                drawingView.getOnionSkinMaskCountsForTesting().first > 0
        }

        composeRule.onNodeWithContentDescription("Play").performClick()
        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView()
            viewModel().isPlaying &&
                !viewModel().onionSkinSettings.enabled &&
                drawingView != null &&
                !drawingView.isOnionSkinEnabledForTesting()
        }
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 0 &&
                captureCurrentRasterSignature() == frameOneSignature
        }
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 1 &&
                captureCurrentRasterSignature() == frameTwoSignature
        }

        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView()
            !viewModel().isPlaying &&
                viewModel().currentFrameIndex == 0 &&
                viewModel().onionSkinSettings.enabled &&
                drawingView != null &&
                drawingView.isOnionSkinEnabledForTesting() &&
                drawingView.getOnionSkinMaskCountsForTesting().first == 0 &&
                drawingView.getOnionSkinMaskCountsForTesting().second > 0 &&
                captureCurrentRasterSignature() == frameOneSignature
        }
    }

    @Test
    fun onionSkin_switchingToFrameWithEmptyNeighbor_clearsStaleGhosting() {
        createProject("Onion Clear QA")

        drawHorizontalStrokeNearCanvasCenter(yOffset = -120f)
        waitUntilCurrentRasterIsNotEmpty()
        val frameOneBaseline = captureRenderedViewSignature()

        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() == 2 && viewModel().currentFrameIndex == 1 }
        assertTrue(currentRasterSignature() == RasterSignature.EMPTY)

        composeRule.onNodeWithContentDescription("Onion Skin").performClick()
        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView()
            drawingView != null &&
                drawingView.isOnionSkinEnabledForTesting() &&
                drawingView.getOnionSkinMaskCountsForTesting().first > 0
        }

        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 0 &&
                findDrawingView()?.isOnionSkinEnabledForTesting() == true
        }

        val frameOneWithOnionRestored = captureRenderedViewSignature()
        assertEquals(frameOneBaseline, frameOneWithOnionRestored)
    }

    @Test
    fun lassoMoveThenFrameSwitch_preservesTransformedArtwork() {
        createProject("Lasso QA")

        drawStrokeOnCanvas(280f, 300f, 500f, 300f)
        waitUntilCurrentRasterIsNotEmpty()
        val originalSignature = captureCurrentRasterSignature()

        composeRule.runOnIdle { viewModel().selectTool(DrawingTool.LASSO) }
        composeRule.waitUntil(5_000) {
            findDrawingView()?.getCurrentToolForTesting() == DrawingTool.LASSO
        }
        drawLassoOnCanvas(
            listOf(
                OffsetFromBitmap(240f, 250f),
                OffsetFromBitmap(540f, 250f),
                OffsetFromBitmap(540f, 350f),
                OffsetFromBitmap(240f, 350f)
            )
        )

        lateinit var originalBounds: android.graphics.RectF
        composeRule.runOnIdle {
            originalBounds = requireNotNull(findDrawingView()?.getSelectionBoundsForTesting())
        }

        dragSelectionHandle(
            handleIndex = 0,
            delta = mapBitmapDeltaToCanvasOffset(deltaX = 420f, deltaY = 40f)
        )

        lateinit var movedBounds: android.graphics.RectF
        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView() ?: return@waitUntil false
            val updatedBounds = drawingView.getSelectionBoundsForTesting() ?: return@waitUntil false
            val movedEnough = updatedBounds.left > originalBounds.left + 120f
            if (movedEnough) {
                movedBounds = updatedBounds
            }
            movedEnough
        }

        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) {
            viewModel().getFrameCount() == 2 &&
                viewModel().currentFrameIndex == 1 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }

        assertTrue(currentRasterSignature() == RasterSignature.EMPTY)

        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 0 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }

        val transformedSignature = captureCurrentRasterSignature()
        assertFalse(transformedSignature == RasterSignature.EMPTY)
        assertFalse(transformedSignature == originalSignature)
    }

    @Test
    fun undoRedoAutoCommittedLassoAcrossFrames_restoresSourceFrameAndKeepsDestinationClean() {
        createProject("Lasso Undo QA")

        drawStrokeOnCanvas(280f, 300f, 500f, 300f)
        waitUntilCurrentRasterIsNotEmpty()
        val originalSignature = captureCurrentRasterSignature()

        composeRule.runOnIdle { viewModel().selectTool(DrawingTool.LASSO) }
        composeRule.waitUntil(5_000) {
            findDrawingView()?.getCurrentToolForTesting() == DrawingTool.LASSO
        }
        drawLassoOnCanvas(
            listOf(
                OffsetFromBitmap(240f, 250f),
                OffsetFromBitmap(540f, 250f),
                OffsetFromBitmap(540f, 350f),
                OffsetFromBitmap(240f, 350f)
            )
        )

        dragSelectionHandle(
            handleIndex = 0,
            delta = mapBitmapDeltaToCanvasOffset(deltaX = 420f, deltaY = 40f)
        )

        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) {
            viewModel().getFrameCount() == 2 &&
                viewModel().currentFrameIndex == 1 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }
        assertTrue(captureCurrentRasterSignature() == RasterSignature.EMPTY)

        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 0 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }
        val transformedSignature = captureCurrentRasterSignature()
        assertFalse(transformedSignature == RasterSignature.EMPTY)
        assertFalse(transformedSignature == originalSignature)

        composeRule.onNodeWithContentDescription("Ruler Frame 2").performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 1 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }
        assertTrue(captureCurrentRasterSignature() == RasterSignature.EMPTY)

        composeRule.onNodeWithTag("toolbarUndo", useUnmergedTree = true).assertIsEnabled().performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 0 &&
                findDrawingView()?.hasSelectionForTesting() == false &&
                captureCurrentRasterSignature() == originalSignature
        }
        composeRule.onNodeWithTag("toolbarRedo", useUnmergedTree = true).assertIsEnabled()

        composeRule.onNodeWithContentDescription("Ruler Frame 2").performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 1 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }
        assertTrue(captureCurrentRasterSignature() == RasterSignature.EMPTY)
        composeRule.onNodeWithTag("toolbarRedo", useUnmergedTree = true).assertIsEnabled()

        composeRule.onNodeWithTag("toolbarRedo", useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 0 &&
                findDrawingView()?.hasSelectionForTesting() == false &&
                captureCurrentRasterSignature() == transformedSignature
        }
        composeRule.onNodeWithTag("toolbarRedo", useUnmergedTree = true).assertIsNotEnabled()

        composeRule.onNodeWithContentDescription("Ruler Frame 2").performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 1 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }
        assertTrue(captureCurrentRasterSignature() == RasterSignature.EMPTY)
    }

    @Test
    fun timelineThreeFingerGesture_updatesHorizontalZoomAndTrackHeightInBothDirections() {
        createProject("Timeline Gesture QA")

        composeRule.runOnIdle {
            viewModel().updateTimelineOverviewScaleX(0.6f)
            viewModel().updateTimelineOverviewScaleY(0.6f)
        }
        composeRule.waitForIdle()

        val initialScaleX = viewModel().timelineOverviewScaleX
        val initialScaleY = viewModel().timelineOverviewScaleY

        dispatchTimelineThreeFingerGesture(
            startFractions = listOf(
                Offset(0.20f, 0.62f),
                Offset(0.35f, 0.62f),
                Offset(0.50f, 0.62f)
            ),
            endFractions = listOf(
                Offset(0.52f, 0.28f),
                Offset(0.67f, 0.28f),
                Offset(0.82f, 0.28f)
            )
        )

        composeRule.waitUntil(5_000) {
            viewModel().timelineOverviewScaleX > initialScaleX + 0.05f &&
                viewModel().timelineOverviewScaleY > initialScaleY + 0.05f
        }

        val expandedScaleX = viewModel().timelineOverviewScaleX
        val expandedScaleY = viewModel().timelineOverviewScaleY

        dispatchTimelineThreeFingerGesture(
            startFractions = listOf(
                Offset(0.52f, 0.28f),
                Offset(0.67f, 0.28f),
                Offset(0.82f, 0.28f)
            ),
            endFractions = listOf(
                Offset(0.20f, 0.78f),
                Offset(0.35f, 0.78f),
                Offset(0.50f, 0.78f)
            )
        )

        composeRule.waitUntil(5_000) {
            viewModel().timelineOverviewScaleX < expandedScaleX - 0.05f &&
                viewModel().timelineOverviewScaleY < expandedScaleY - 0.05f
        }
    }

    @Test
    fun timelineSurfaceOneFingerSwipeHorizontally_updatesScrollX() {
        createProject("Timeline One Finger Pan QA")

        composeRule.runOnIdle {
            repeat(24) { viewModel().duplicateFrame() }
            viewModel().updateTimelineOverviewScaleX(1f)
            viewModel().updateTimelineViewport(scrollX = 0f, scrollY = 0f, zoom = viewModel().timelineViewport.zoom)
        }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() >= 25 }

        val initialScrollX = viewModel().timelineViewport.scrollX

        dispatchTimelineSwipe(
            startFraction = Offset(0.82f, 0.86f),
            endFraction = Offset(0.18f, 0.86f)
        )

        composeRule.waitUntil(5_000) {
            viewModel().timelineViewport.scrollX > initialScrollX + 20f
        }
    }

    @Test
    fun timelineSurfaceOneFingerSwipeDiagonally_updatesScrollXAndScrollY_atExtremeZooms() {
        createProject("Timeline Diagonal Pan QA")

        composeRule.runOnIdle {
            repeat(40) { viewModel().duplicateFrame() }
            val scene = requireNotNull(viewModel().getCurrentScene())
            repeat(10) { lane ->
                scene.blocks += TimelineBlock(
                    name = "Lane ${lane + 1}",
                    timeIndex = 2 + (lane * 3),
                    laneIndex = lane + 1,
                    zOrder = lane + 1,
                    frame = Frame(durationMultiplier = 1f)
                )
            }
            viewModel().selectBlock(scene.blocks.first().id)
            viewModel().updateTimelineOverviewScaleX(0.22f)
            viewModel().updateTimelineOverviewScaleY(1f)
            viewModel().updateTimelineViewport(scrollX = 0f, scrollY = 0f, zoom = viewModel().timelineViewport.zoom)
        }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() >= 41 }

        dispatchTimelineSwipe(
            startFraction = Offset(0.88f, 0.90f),
            endFraction = Offset(0.18f, 0.18f),
            steps = 8
        )

        composeRule.waitUntil(5_000) {
            viewModel().timelineViewport.scrollX > 20f &&
                viewModel().timelineViewport.scrollY > 20f
        }

        composeRule.runOnIdle {
            viewModel().updateTimelineOverviewScaleX(1f)
            viewModel().updateTimelineOverviewScaleY(1f)
            viewModel().updateTimelineViewport(scrollX = 0f, scrollY = 0f, zoom = viewModel().timelineViewport.zoom)
        }
        composeRule.waitForIdle()

        dispatchTimelineSwipe(
            startFraction = Offset(0.88f, 0.90f),
            endFraction = Offset(0.18f, 0.18f),
            steps = 8
        )

        composeRule.waitUntil(5_000) {
            viewModel().timelineViewport.scrollX > 20f &&
                viewModel().timelineViewport.scrollY > 20f
        }
    }

    @Test
    fun timelineSurfaceTapOnSelectedResizeGrip_doesNothing() {
        createProject("Timeline Resize Tap QA")

        var activeBlockId = -1L
        var companionBlockId = -1L
        composeRule.runOnIdle {
            repeat(4) { viewModel().duplicateFrame() }
            val blocks = viewModel().getBlocks().sortedBy { it.timeIndex }
            activeBlockId = requireNotNull(viewModel().currentBlockId)
            companionBlockId = requireNotNull(blocks.firstOrNull { it.id != activeBlockId }?.id)
            viewModel().enterTimelineSelectionMode()
            viewModel().toggleBlockSelection(companionBlockId)
        }
        composeRule.waitUntil(5_000) { viewModel().getSelectedBlockCount() == 2 }

        assertTrue(activeBlockId >= 0L)
        assertTrue(companionBlockId >= 0L)
        val initialDuration = viewModel().getBlockDurationUnits(activeBlockId)
        val tapPoint = timelineBlockScreenPoint(blockId = activeBlockId, xFractionWithinBlock = 0.84f)
        val gesture = beginTimelineDrag(tapPoint)
        endTimelineDrag(gesture)

        composeRule.waitForIdle()
        assertEquals(initialDuration, viewModel().getBlockDurationUnits(activeBlockId))
        assertTrue(viewModel().isBlockSelected(activeBlockId))
        assertTrue(viewModel().isBlockSelected(companionBlockId))
        assertEquals(2, viewModel().getSelectedBlockCount())
    }

    @Test
    fun timelineSurfaceSelectedBlockResizeHandle_extendsAllSelectedDurations() {
        createProject("Timeline Resize Group QA")

        var companionBlockId: Long? = null
        composeRule.runOnIdle {
            repeat(6) { viewModel().duplicateFrame() }
            viewModel().enterTimelineSelectionMode()
            val activeBlockId = requireNotNull(viewModel().currentBlockId)
            companionBlockId = viewModel().getBlocks()
                .filter { it.id != activeBlockId }
                .maxByOrNull { it.timeIndex }
                ?.id
            if (companionBlockId != null) {
                viewModel().toggleBlockSelection(requireNotNull(companionBlockId))
            }
        }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() >= 7 && viewModel().getSelectedBlockCount() == 2 }

        val blockId = requireNotNull(viewModel().currentBlockId)
        val selectedCompanionBlockId = requireNotNull(companionBlockId)
        val initialDuration = viewModel().getBlockDurationUnits(blockId)
        val initialCompanionDuration = viewModel().getBlockDurationUnits(selectedCompanionBlockId)
        val start = timelineBlockScreenPoint(blockId = blockId, xFractionWithinBlock = 0.84f)
        val end = PointF(start.x + 180f, start.y)

        dispatchTimelineDrag(start = start, end = end, steps = 8)

        composeRule.waitUntil(5_000) {
            viewModel().getBlockDurationUnits(blockId) > initialDuration &&
                viewModel().getBlockDurationUnits(selectedCompanionBlockId) > initialCompanionDuration
        }
        assertEquals(initialDuration + 2, viewModel().getBlockDurationUnits(blockId))
        assertEquals(initialCompanionDuration + 2, viewModel().getBlockDurationUnits(selectedCompanionBlockId))
    }

    @Test
    fun timelineSurfaceSelectedBlockResizeHandle_sameLanePushesSelectedAndFollowers() {
        createProject("Timeline Resize Same Lane QA")

        lateinit var anchorBlock: TimelineBlock
        lateinit var companionBlock: TimelineBlock
        lateinit var followerBlock: TimelineBlock
        composeRule.runOnIdle {
            val viewModel = viewModel()
            val scene = requireNotNull(viewModel.getCurrentScene())
            scene.blocks.clear()
            anchorBlock = TimelineBlock(
                name = "Anchor",
                timeIndex = 0,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
            companionBlock = TimelineBlock(
                name = "Companion",
                timeIndex = 1,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
            followerBlock = TimelineBlock(
                name = "Follower",
                timeIndex = 2,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
            scene.blocks += listOf(anchorBlock, companionBlock, followerBlock)
            viewModel.updateTimelineOverviewScaleX(1f)
            viewModel.updateTimelineOverviewScaleY(1f)
            viewModel.updateTimelineViewport(scrollX = 0f, scrollY = 0f, zoom = viewModel.timelineViewport.zoom)
            viewModel.selectBlock(anchorBlock.id)
            viewModel.enterTimelineSelectionMode()
            viewModel.toggleBlockSelection(companionBlock.id)
        }
        composeRule.waitUntil(5_000) {
            viewModel().getSelectedBlockCount() == 2 &&
                viewModel().currentBlockId == anchorBlock.id
        }

        val start = timelineBlockScreenPoint(blockId = anchorBlock.id, xFractionWithinBlock = 0.84f)
        val density = composeRule.activity.resources.displayMetrics.density
        val slotWidthPx = timelineSlotWidthPx(
            density = density,
            fps = viewModel().project.fps,
            zoom = viewModel().timelineViewport.zoom,
            overviewScaleX = viewModel().timelineOverviewScaleX
        )
        val end = PointF(start.x + slotWidthPx, start.y)

        dispatchTimelineDrag(start = start, end = end, steps = 8)

        composeRule.waitUntil(5_000) {
            val blocks = viewModel().getBlocks()
            val anchor = blocks.firstOrNull { it.id == anchorBlock.id } ?: return@waitUntil false
            val companion = blocks.firstOrNull { it.id == companionBlock.id } ?: return@waitUntil false
            val follower = blocks.firstOrNull { it.id == followerBlock.id } ?: return@waitUntil false
            viewModel().getBlockDurationUnits(anchorBlock.id) == 2 &&
                viewModel().getBlockDurationUnits(companionBlock.id) == 2 &&
                anchor.timeIndex == 0 &&
                companion.timeIndex == 2 &&
                follower.timeIndex == 4
        }

        val blocks = viewModel().getBlocks()
        val anchor = blocks.first { it.id == anchorBlock.id }
        val companion = blocks.first { it.id == companionBlock.id }
        val follower = blocks.first { it.id == followerBlock.id }
        assertEquals(2, viewModel().getBlockDurationUnits(anchorBlock.id))
        assertEquals(2, viewModel().getBlockDurationUnits(companionBlock.id))
        assertEquals(0, anchor.timeIndex)
        assertEquals(2, companion.timeIndex)
        assertEquals(4, follower.timeIndex)
    }

    @Test
    fun timelineSurfaceResizeGrip_worksOnFirstFrameWhenFirstFrameIsFocused() {
        createProject("Timeline First Frame Resize QA")

        var firstBlockId = -1L
        composeRule.runOnIdle {
            repeat(3) { viewModel().duplicateFrame() }
            val orderedBlocks = viewModel().getBlocks().sortedBy { it.timeIndex }
            firstBlockId = orderedBlocks.first().id
            viewModel().selectBlock(firstBlockId)
        }
        composeRule.waitUntil(5_000) { viewModel().currentBlockId == firstBlockId }

        val initialDuration = viewModel().getBlockDurationUnits(firstBlockId)
        val start = timelineBlockScreenPoint(blockId = firstBlockId, xFractionWithinBlock = 0.84f)
        val end = PointF(start.x + 180f, start.y)

        dispatchTimelineDrag(start = start, end = end, steps = 8)

        composeRule.waitUntil(5_000) {
            viewModel().getBlockDurationUnits(firstBlockId) > initialDuration
        }

        assertEquals(initialDuration + 2, viewModel().getBlockDurationUnits(firstBlockId))
        assertEquals(firstBlockId, viewModel().currentBlockId)
    }

    @Test
    fun timelineSingleBlockDrag_betweenLanesWithOffCenterGrab_pushesTargetForward() {
        createProject("Timeline Vertical Push QA")

        lateinit var draggedBlock: TimelineBlock
        lateinit var targetBlock: TimelineBlock
        composeRule.runOnIdle {
            val viewModel = viewModel()
            val scene = requireNotNull(viewModel.getCurrentScene())
            scene.blocks.clear()
            targetBlock = TimelineBlock(
                name = "Target",
                timeIndex = 3,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
            draggedBlock = TimelineBlock(
                name = "Dragged",
                timeIndex = 0,
                laneIndex = 1,
                zOrder = 1,
                frame = Frame(durationMultiplier = 1f)
            )
            scene.blocks += listOf(targetBlock, draggedBlock)
            viewModel.updateTimelineOverviewScaleX(1f)
            viewModel.updateTimelineOverviewScaleY(1f)
            viewModel.updateTimelineViewport(scrollX = 0f, scrollY = 0f, zoom = viewModel.timelineViewport.zoom)
            viewModel.selectBlock(draggedBlock.id)
        }
        composeRule.waitUntil(5_000) {
            viewModel().getBlocks().size == 2 &&
                viewModel().getTimelinePlacement(draggedBlock.id)?.laneIndex == 1 &&
                viewModel().getTimelinePlacement(targetBlock.id)?.laneIndex == 0
        }

        val start = timelineBlockScreenPoint(
            blockId = draggedBlock.id,
            xFractionWithinBlock = 0.52f,
            yFractionWithinBlock = 0.96f
        )
        val targetAligned = timelineBlockScreenPoint(
            blockId = targetBlock.id,
            xFractionWithinBlock = 0.52f,
            yFractionWithinBlock = 0.96f
        )
        val end = PointF(
            targetAligned.x,
            targetAligned.y + (composeRule.activity.resources.displayMetrics.density * 20f)
        )

        val activeDrag = beginTimelineDrag(start)
        moveTimelineDrag(activeDrag, end, steps = 12)

        composeRule.waitUntil(5_000) {
            val session = viewModel().timelineDragSession ?: return@waitUntil false
            val previewDragged = session.previewResolvedLayout.firstOrNull { it.blockId == draggedBlock.id }
                ?: return@waitUntil false
            val previewTarget = session.previewResolvedLayout.firstOrNull { it.blockId == targetBlock.id }
                ?: return@waitUntil false
            session.hoveredSwapTargetBlockId == null &&
                previewDragged.timeIndex == 3 &&
                previewDragged.laneIndex == 0 &&
                previewTarget.timeIndex == 4 &&
                previewTarget.laneIndex == 0
        }

        endTimelineDrag(activeDrag)

        composeRule.waitUntil(5_000) {
            val viewModel = viewModel()
            val movedDragged = viewModel.getBlocks().firstOrNull { it.id == draggedBlock.id } ?: return@waitUntil false
            val movedTarget = viewModel.getBlocks().firstOrNull { it.id == targetBlock.id } ?: return@waitUntil false
            movedDragged.timeIndex == 3 &&
                movedDragged.laneIndex == 0 &&
                movedTarget.timeIndex == 4 &&
                movedTarget.laneIndex == 0
        }

        val movedDragged = viewModel().getBlocks().first { it.id == draggedBlock.id }
        val movedTarget = viewModel().getBlocks().first { it.id == targetBlock.id }
        assertEquals(3, movedDragged.timeIndex)
        assertEquals(0, movedDragged.laneIndex)
        assertEquals(4, movedTarget.timeIndex)
        assertEquals(0, movedTarget.laneIndex)
    }

    @Test
    fun timelineSingleBlockDrag_sameLaneIntoFreeGap_keepsFollowingFramesInPlace() {
        createProject("Timeline Same Lane Gap QA")

        lateinit var draggedBlock: TimelineBlock
        lateinit var followerBlock: TimelineBlock
        composeRule.runOnIdle {
            val viewModel = viewModel()
            val scene = requireNotNull(viewModel.getCurrentScene())
            scene.blocks.clear()
            draggedBlock = TimelineBlock(
                name = "Dragged",
                timeIndex = 0,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
            followerBlock = TimelineBlock(
                name = "Follower",
                timeIndex = 6,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
            scene.blocks += listOf(draggedBlock, followerBlock)
            viewModel.updateTimelineOverviewScaleX(1f)
            viewModel.updateTimelineOverviewScaleY(1f)
            viewModel.updateTimelineViewport(scrollX = 0f, scrollY = 0f, zoom = viewModel.timelineViewport.zoom)
            viewModel.selectBlock(draggedBlock.id)
        }
        composeRule.waitUntil(5_000) {
            viewModel().getBlocks().size == 2 &&
                viewModel().getTimelinePlacement(draggedBlock.id)?.timeIndex == 0 &&
                viewModel().getTimelinePlacement(followerBlock.id)?.timeIndex == 6
        }

        val density = composeRule.activity.resources.displayMetrics.density
        val slotWidthPx = timelineSlotWidthPx(
            density = density,
            fps = viewModel().project.fps,
            zoom = viewModel().timelineViewport.zoom,
            overviewScaleX = viewModel().timelineOverviewScaleX
        )
        val start = timelineBlockScreenPoint(
            blockId = draggedBlock.id,
            xFractionWithinBlock = 0.5f,
            yFractionWithinBlock = 0.5f
        )
        val end = PointF(start.x + (slotWidthPx * 2f), start.y)

        dispatchTimelineDrag(start = start, end = end, steps = 10)

        composeRule.waitUntil(5_000) {
            val movedDragged = viewModel().getBlocks().firstOrNull { it.id == draggedBlock.id } ?: return@waitUntil false
            val unmovedFollower = viewModel().getBlocks().firstOrNull { it.id == followerBlock.id } ?: return@waitUntil false
            movedDragged.timeIndex == 2 &&
                movedDragged.laneIndex == 0 &&
                unmovedFollower.timeIndex == 6 &&
                unmovedFollower.laneIndex == 0
        }

        val movedDragged = viewModel().getBlocks().first { it.id == draggedBlock.id }
        val unmovedFollower = viewModel().getBlocks().first { it.id == followerBlock.id }
        assertEquals(2, movedDragged.timeIndex)
        assertEquals(0, movedDragged.laneIndex)
        assertEquals(6, unmovedFollower.timeIndex)
        assertEquals(0, unmovedFollower.laneIndex)
    }

    @Test
    fun highStressEditorSession_keepsCanvasFramesTimelineAndToolsStable() {
        createProject("High Stress QA")
        val startTimeMs = SystemClock.elapsedRealtime()

        composeRule.runOnIdle {
            val viewModel = viewModel()
            repeat(2) { viewModel.addLayer() }
            viewModel.selectLayer(1)
            viewModel.setLayerOpacity(1, 0.72f)
            viewModel.selectLayer(2)
            viewModel.setLayerOpacity(2, 0.46f)
            viewModel.toggleLayerVisibility(2)
            viewModel.toggleLayerVisibility(2)
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.selectLayer(0)
            viewModel.selectTool(DrawingTool.PEN)
        }
        repeat(3) { index ->
            drawHorizontalStrokeNearCanvasCenter(yOffset = -220f + (index * 90f))
        }
        val penSignature = captureCurrentRasterSignature()
        assertFalse(penSignature == RasterSignature.EMPTY)

        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.selectLayer(1)
            viewModel.selectTool(DrawingTool.BRUSH)
        }
        drawStrokeOnCanvas(320f, 230f, 760f, 470f)
        drawStrokeOnCanvas(760f, 470f, 470f, 690f)
        val brushSignature = captureCurrentRasterSignature()
        assertFalse(brushSignature == RasterSignature.EMPTY)
        assertFalse(brushSignature == penSignature)

        composeRule.runOnIdle { viewModel().selectTool(DrawingTool.ERASER) }
        drawStrokeOnCanvas(420f, 420f, 700f, 420f)
        val erasedSignature = captureCurrentRasterSignature()
        assertFalse(erasedSignature == brushSignature)

        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.project.brushSettings.color = android.graphics.Color.MAGENTA
            viewModel.selectLayer(2)
            viewModel.selectTool(DrawingTool.PEN)
        }
        drawStrokeOnCanvas(860f, 340f, 1100f, 340f)
        drawStrokeOnCanvas(1100f, 340f, 1100f, 620f)
        drawStrokeOnCanvas(1100f, 620f, 860f, 620f)
        drawStrokeOnCanvas(860f, 620f, 860f, 340f)
        val preFillSignature = captureCurrentRasterSignature()
        assertFalse(preFillSignature == RasterSignature.EMPTY)

        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.project.brushSettings.color = android.graphics.Color.CYAN
            viewModel.selectTool(DrawingTool.FILL)
        }
        composeRule.waitUntil(5_000) {
            findDrawingView()?.getCurrentToolForTesting() == DrawingTool.FILL
        }
        tapCanvasAtBitmapPoint(980f, 480f)
        composeRule.waitForIdle()
        assertFalse(captureCurrentRasterSignature() == RasterSignature.EMPTY)

        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.selectLayer(1)
            viewModel.selectTool(DrawingTool.LASSO)
        }
        drawLassoOnCanvas(
            listOf(
                OffsetFromBitmap(260f, 180f),
                OffsetFromBitmap(840f, 180f),
                OffsetFromBitmap(840f, 720f),
                OffsetFromBitmap(260f, 720f)
            )
        )

        lateinit var selectionBoundsBefore: android.graphics.RectF
        composeRule.runOnIdle {
            selectionBoundsBefore = requireNotNull(findDrawingView()?.getSelectionBoundsForTesting())
        }
        dragSelectionHandle(
            handleIndex = 0,
            delta = mapBitmapDeltaToCanvasOffset(deltaX = 240f, deltaY = 110f)
        )
        composeRule.waitUntil(5_000) {
            val movedBounds = findDrawingView()?.getSelectionBoundsForTesting() ?: return@waitUntil false
            movedBounds.left > selectionBoundsBefore.left + 50f &&
                movedBounds.top > selectionBoundsBefore.top + 20f
        }
        composeRule.runOnIdle {
            requireNotNull(findDrawingView()).stampSelection()
        }
        composeRule.waitUntil(5_000) { findDrawingView()?.hasSelectionForTesting() == false }
        val transformedSignature = captureCurrentRasterSignature()
        assertFalse(transformedSignature == RasterSignature.EMPTY)
        assertFalse(transformedSignature == erasedSignature)

        composeRule.runOnIdle {
            val viewModel = viewModel()
            repeat(14) { viewModel.duplicateFrame() }
            val scene = requireNotNull(viewModel.getCurrentScene())
            repeat(12) { lane ->
                scene.blocks += TimelineBlock(
                    name = "Stress Lane ${lane + 1}",
                    timeIndex = 1 + (lane * 2),
                    laneIndex = lane + 1,
                    zOrder = lane + 1,
                    frame = Frame(durationMultiplier = if (lane % 3 == 0) 2f else 1f)
                )
            }
            viewModel.selectFrame(6)
            viewModel.updateTimelineOverviewScaleX(0.22f)
            viewModel.updateTimelineOverviewScaleY(0.35f)
            viewModel.updateTimelineViewport(
                scrollX = 0f,
                scrollY = 0f,
                zoom = viewModel.timelineViewport.zoom
            )
        }
        composeRule.waitUntil(5_000) {
            viewModel().getFrameCount() >= 15 && viewModel().currentFrameIndex == 6
        }

        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.selectLayer(1)
            viewModel.setLayerOpacity(1, 0.38f)
            viewModel.selectLayer(2)
            viewModel.toggleLayerVisibility(2)
            viewModel.toggleLayerVisibility(2)
            viewModel.moveLayer(2, 1)
            viewModel.moveLayer(1, 2)
            viewModel.selectLayer(0)
            viewModel.selectTool(DrawingTool.BRUSH)
        }
        drawStrokeOnCanvas(300f, 760f, 840f, 520f)
        val middleFrameSignature = captureCurrentRasterSignature()
        assertFalse(middleFrameSignature == RasterSignature.EMPTY)

        composeRule.onNodeWithContentDescription("Onion Skin").performClick()
        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView()
            drawingView != null &&
                drawingView.isOnionSkinEnabledForTesting() &&
                drawingView.getOnionSkinMaskCountsForTesting().let { (previous, next) ->
                    previous + next > 0
                }
        }

        repeat(3) {
            composeRule.onNodeWithTag("toolbarUndo", useUnmergedTree = true).assertIsEnabled().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("toolbarRedo", useUnmergedTree = true).assertIsEnabled().performClick()
            composeRule.waitForIdle()
        }
        composeRule.waitUntil(5_000) {
            captureCurrentRasterSignature() == middleFrameSignature &&
                (findDrawingView()?.isOnionSkinEnabledForTesting() == true)
        }

        dispatchTimelineThreeFingerGesture(
            startFractions = listOf(
                Offset(0.20f, 0.74f),
                Offset(0.34f, 0.74f),
                Offset(0.48f, 0.74f)
            ),
            endFractions = listOf(
                Offset(0.54f, 0.28f),
                Offset(0.68f, 0.28f),
                Offset(0.82f, 0.28f)
            )
        )
        composeRule.waitUntil(5_000) {
            viewModel().timelineOverviewScaleX > 0.30f &&
                viewModel().timelineOverviewScaleY > 0.45f
        }
        val expandedScaleX = viewModel().timelineOverviewScaleX
        val expandedScaleY = viewModel().timelineOverviewScaleY

        dispatchTimelineThreeFingerGesture(
            startFractions = listOf(
                Offset(0.54f, 0.28f),
                Offset(0.68f, 0.28f),
                Offset(0.82f, 0.28f)
            ),
            endFractions = listOf(
                Offset(0.18f, 0.84f),
                Offset(0.32f, 0.84f),
                Offset(0.46f, 0.84f)
            )
        )
        composeRule.waitUntil(5_000) {
            viewModel().timelineOverviewScaleX < expandedScaleX - 0.05f &&
                viewModel().timelineOverviewScaleY < expandedScaleY - 0.05f
        }

        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.selectFrame(14)
        }
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 14 }
        assertFalse(captureCurrentRasterSignature() == RasterSignature.EMPTY)

        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.selectFrame(0)
        }
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 0 }
        assertFalse(captureCurrentRasterSignature() == RasterSignature.EMPTY)

        val elapsedMs = SystemClock.elapsedRealtime() - startTimeMs
        assertTrue("Stress flow took too long: ${elapsedMs}ms", elapsedMs < 90_000L)
    }

    private fun createProject(projectName: String) {
        composeRule.runOnIdle {
            viewModel().createNewProject(
                name = projectName,
                fps = 8,
                projectWidth = 1920,
                projectHeight = 1080,
                canvasColor = android.graphics.Color.WHITE
            )
            viewModel().selectTool(DrawingTool.PEN)
        }
        composeRule.waitUntil(5_000) {
            viewModel().availableProjects.any { it.name == projectName }
        }
        composeRule.onNodeWithText(projectName).performClick()
        waitForDrawingCanvas()
    }

    private fun openFrameActions() {
        composeRule.waitUntil(5_000) {
            composeRule
                .onAllNodesWithContentDescription("Frame Actions", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("Frame Actions", useUnmergedTree = true).performClick()
    }

    private fun drawStrokeOnCanvas(start: Offset, end: Offset) {
        composeRule.onNodeWithTag("drawingCanvas", useUnmergedTree = true).performTouchInput {
            down(start)
            moveTo(end)
            up()
        }
        composeRule.waitForIdle()
    }

    private fun drawStrokeOnCanvas(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float
    ) {
        drawStrokeOnCanvas(
            start = Offset(startX, startY),
            end = Offset(endX, endY)
        )
    }

    private fun drawHorizontalStrokeNearCanvasCenter(yOffset: Float) {
        composeRule.onNodeWithTag("drawingCanvas", useUnmergedTree = true).performTouchInput {
            val y = center.y + yOffset
            val start = centerLeft.copy(x = centerLeft.x + 40f, y = y)
            val end = centerRight.copy(x = centerRight.x - 40f, y = y)
            down(start)
            moveTo(end)
            up()
        }
        composeRule.waitForIdle()
    }

    private fun tapCanvasAtBitmapPoint(x: Float, y: Float) {
        dispatchDrawingViewPath(listOf(mapBitmapToCanvas(x, y)))
    }

    private fun drawLassoOnCanvas(points: List<OffsetFromBitmap>) {
        val resolved = points.map { mapBitmapToCanvas(it.x, it.y) }
        val traced = buildList {
            add(resolved.first())
            resolved.zipWithNext().forEach { (start, end) ->
                val steps = 6
                for (step in 1..steps) {
                    val fraction = step / steps.toFloat()
                    add(
                        PointF(
                            start.x + ((end.x - start.x) * fraction),
                            start.y + ((end.y - start.y) * fraction)
                        )
                    )
                }
            }
            val last = resolved.last()
            val first = resolved.first()
            val closingSteps = 6
            for (step in 1..closingSteps) {
                val fraction = step / closingSteps.toFloat()
                add(
                    PointF(
                        last.x + ((first.x - last.x) * fraction),
                        last.y + ((first.y - last.y) * fraction)
                    )
                )
            }
        }
        dispatchDrawingViewPath(traced)
        composeRule.waitUntil(5_000) { findDrawingView()?.hasSelectionForTesting() == true }
    }

    private fun dragSelectionHandle(handleIndex: Int, delta: Offset) {
        lateinit var start: PointF
        composeRule.runOnIdle {
            val handles = requireNotNull(findDrawingView()?.getSelectionHandleScreenPointsForTesting())
            start = when (handleIndex) {
                0 -> handles.first
                1 -> handles.second
                else -> handles.third
            }
        }
        dispatchDrawingViewPath(
            listOf(
                start,
                PointF(start.x + (delta.x / 2f), start.y + (delta.y / 2f)),
                PointF(start.x + delta.x, start.y + delta.y)
            )
        )
        composeRule.waitForIdle()
    }

    private fun dispatchDrawingViewPath(points: List<PointF>) {
        val drawingView = requireNotNull(findDrawingView())
        val downTime = System.currentTimeMillis()
        dispatchMotionEvent(
            drawingView = drawingView,
            event = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, points.first().x, points.first().y, 0)
        )
        points.drop(1).forEachIndexed { index, point ->
            dispatchMotionEvent(
                drawingView = drawingView,
                event = MotionEvent.obtain(
                    downTime,
                    downTime + ((index + 1) * 16L),
                    MotionEvent.ACTION_MOVE,
                    point.x,
                    point.y,
                    0
                )
            )
        }
        val end = points.last()
        dispatchMotionEvent(
            drawingView = drawingView,
            event = MotionEvent.obtain(
                downTime,
                downTime + (points.size * 16L),
                MotionEvent.ACTION_UP,
                end.x,
                end.y,
                0
            )
        )
        composeRule.waitForIdle()
    }

    private fun dispatchMotionEvent(drawingView: DrawingView, event: MotionEvent) {
        composeRule.runOnIdle {
            drawingView.onTouchEvent(event)
        }
        event.recycle()
    }

    private fun mapBitmapToCanvas(x: Float, y: Float): PointF {
        lateinit var mapped: PointF
        composeRule.runOnIdle {
            mapped = requireNotNull(findDrawingView()).mapBitmapPointToScreenForTesting(x, y)
        }
        return mapped
    }

    private fun mapBitmapDeltaToCanvasOffset(deltaX: Float, deltaY: Float): Offset {
        lateinit var origin: PointF
        lateinit var translated: PointF
        composeRule.runOnIdle {
            val drawingView = requireNotNull(findDrawingView())
            origin = drawingView.mapBitmapPointToScreenForTesting(0f, 0f)
            translated = drawingView.mapBitmapPointToScreenForTesting(deltaX, deltaY)
        }
        return Offset(translated.x - origin.x, translated.y - origin.y)
    }

    private fun dispatchTimelineThreeFingerGesture(
        startFractions: List<Offset>,
        endFractions: List<Offset>,
        steps: Int = 6
    ) {
        require(startFractions.size == 3 && endFractions.size == 3)
        val startPoints = startFractions.map { timelineSurfacePoint(it.x, it.y) }
        val endPoints = endFractions.map { timelineSurfacePoint(it.x, it.y) }
        dispatchMultiPointerGesture(startPoints, endPoints, steps)
        composeRule.waitForIdle()
    }

    private fun dispatchTimelineSwipe(
        startFraction: Offset,
        endFraction: Offset,
        steps: Int = 6
    ) {
        val startPoint = timelineSurfacePoint(startFraction.x, startFraction.y)
        val endPoint = timelineSurfacePoint(endFraction.x, endFraction.y)
        dispatchMultiPointerGesture(
            startPoints = listOf(startPoint),
            endPoints = listOf(endPoint),
            steps = steps
        )
        composeRule.waitForIdle()
    }

    private fun dispatchTimelineDrag(
        start: PointF,
        end: PointF,
        steps: Int = 6
    ) {
        dispatchMultiPointerGesture(
            startPoints = listOf(start),
            endPoints = listOf(end),
            steps = steps
        )
        composeRule.waitForIdle()
    }

    private fun beginTimelineDrag(start: PointF): ActiveTimelineGesture {
        val downTime = SystemClock.uptimeMillis()
        dispatchRootMotionEvent(
            MotionEvent.obtain(
                downTime,
                downTime,
                MotionEvent.ACTION_DOWN,
                start.x,
                start.y,
                0
            )
        )
        return ActiveTimelineGesture(
            downTime = downTime,
            eventTime = downTime,
            currentPoint = PointF(start.x, start.y)
        )
    }

    private fun moveTimelineDrag(
        gesture: ActiveTimelineGesture,
        end: PointF,
        steps: Int = 6
    ) {
        val start = PointF(gesture.currentPoint.x, gesture.currentPoint.y)
        for (step in 1..steps) {
            gesture.eventTime += 16L
            val fraction = step / steps.toFloat()
            val point = PointF(
                start.x + ((end.x - start.x) * fraction),
                start.y + ((end.y - start.y) * fraction)
            )
            dispatchRootMotionEvent(
                MotionEvent.obtain(
                    gesture.downTime,
                    gesture.eventTime,
                    MotionEvent.ACTION_MOVE,
                    point.x,
                    point.y,
                    0
                )
            )
            gesture.currentPoint = point
        }
        composeRule.waitForIdle()
    }

    private fun endTimelineDrag(gesture: ActiveTimelineGesture) {
        gesture.eventTime += 16L
        dispatchRootMotionEvent(
            MotionEvent.obtain(
                gesture.downTime,
                gesture.eventTime,
                MotionEvent.ACTION_UP,
                gesture.currentPoint.x,
                gesture.currentPoint.y,
                0
            )
        )
        composeRule.waitForIdle()
    }

    private fun timelineBlockScreenPoint(
        blockId: Long,
        xFractionWithinBlock: Float,
        yFractionWithinBlock: Float = 0.5f
    ): PointF {
        composeRule.waitForIdle()
        val node = composeRule
            .onAllNodesWithTag("timelineSurface", useUnmergedTree = true)
            .fetchSemanticsNodes()
            .first()
        val bounds = node.boundsInRoot
        val rootLocation = IntArray(2)
        composeRule.activity.window.decorView.getLocationOnScreen(rootLocation)

        val viewModel = viewModel()
        val placement = requireNotNull(viewModel.getTimelinePlacement(blockId))
        val density = composeRule.activity.resources.displayMetrics.density
        val slotWidthPx = timelineSlotWidthPx(
            density = density,
            fps = viewModel.project.fps,
            zoom = viewModel.timelineViewport.zoom,
            overviewScaleX = viewModel.timelineOverviewScaleX
        )
        val rowHeightPx = 64f * density * viewModel.timelineOverviewScaleY
        val rowSpacingPx = 8f * density * viewModel.timelineOverviewScaleY
        val paddingPx = 12f * density
        val blockWidthPx = viewModel.getBlockDurationUnits(blockId).coerceAtLeast(1) * slotWidthPx
        val blockLeftPx = paddingPx + (placement.timeIndex * slotWidthPx) - viewModel.timelineViewport.scrollX
        val blockTopPx = paddingPx +
            (placement.laneIndex * (rowHeightPx + rowSpacingPx)) -
            viewModel.timelineViewport.scrollY

        return PointF(
            rootLocation[0] + bounds.left + blockLeftPx + (blockWidthPx * xFractionWithinBlock.coerceIn(0f, 1f)),
            rootLocation[1] + bounds.top + blockTopPx + (rowHeightPx * yFractionWithinBlock.coerceIn(0f, 1f))
        )
    }

    private fun timelineSlotWidthPx(
        density: Float,
        fps: Int,
        zoom: Float,
        overviewScaleX: Float
    ): Float {
        val fpsFactor = when (fps) {
            8 -> 1.15f
            12 -> 1f
            24 -> 0.82f
            30 -> 0.72f
            else -> (12f / fps.coerceAtLeast(1)).coerceIn(0.45f, 1.4f)
        }
        val frameZoom = (zoom * fpsFactor).coerceIn(0.35f, 3.2f)
        return 72f * density * frameZoom * overviewScaleX
    }

    private fun timelineSurfacePoint(xFraction: Float, yFraction: Float): PointF {
        composeRule.waitForIdle()
        val node = composeRule
            .onAllNodesWithTag("timelineSurface", useUnmergedTree = true)
            .fetchSemanticsNodes()
            .first()
        val bounds = node.boundsInRoot
        val rootLocation = IntArray(2)
        composeRule.activity.window.decorView.getLocationOnScreen(rootLocation)
        return PointF(
            rootLocation[0] + bounds.left + (bounds.width * xFraction.coerceIn(0f, 1f)),
            rootLocation[1] + bounds.top + (bounds.height * yFraction.coerceIn(0f, 1f))
        )
    }

    private fun dispatchMultiPointerGesture(
        startPoints: List<PointF>,
        endPoints: List<PointF>,
        steps: Int
    ) {
        require(startPoints.size == endPoints.size)
        require(startPoints.isNotEmpty())
        val pointerCount = startPoints.size
        val downTime = SystemClock.uptimeMillis()
        var eventTime = downTime

        dispatchRootMotionEvent(
            MotionEvent.obtain(
                downTime,
                eventTime,
                MotionEvent.ACTION_DOWN,
                startPoints.first().x,
                startPoints.first().y,
                0
            )
        )

        for (pointerIndex in 1 until pointerCount) {
            eventTime += 16L
            dispatchRootMotionEvent(
                MotionEvent.obtain(
                    downTime,
                    eventTime,
                    MotionEvent.ACTION_POINTER_DOWN or (pointerIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    pointerIndex + 1,
                    pointerProperties(pointerIndex + 1),
                    pointerCoords(startPoints.take(pointerIndex + 1)),
                    0,
                    0,
                    1f,
                    1f,
                    0,
                    0,
                    0,
                    0
                )
            )
        }

        for (step in 1..steps) {
            eventTime += 16L
            val fraction = step / steps.toFloat()
            val points = startPoints.indices.map { index ->
                PointF(
                    startPoints[index].x + ((endPoints[index].x - startPoints[index].x) * fraction),
                    startPoints[index].y + ((endPoints[index].y - startPoints[index].y) * fraction)
                )
            }
            dispatchRootMotionEvent(
                MotionEvent.obtain(
                    downTime,
                    eventTime,
                    MotionEvent.ACTION_MOVE,
                    pointerCount,
                    pointerProperties(pointerCount),
                    pointerCoords(points),
                    0,
                    0,
                    1f,
                    1f,
                    0,
                    0,
                    0,
                    0
                )
            )
        }

        var currentPoints = endPoints.toMutableList()
        for (pointerIndex in (pointerCount - 1) downTo 1) {
            eventTime += 16L
            dispatchRootMotionEvent(
                MotionEvent.obtain(
                    downTime,
                    eventTime,
                    MotionEvent.ACTION_POINTER_UP or (pointerIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    pointerIndex + 1,
                    pointerProperties(pointerIndex + 1),
                    pointerCoords(currentPoints),
                    0,
                    0,
                    1f,
                    1f,
                    0,
                    0,
                    0,
                    0
                )
            )
            currentPoints = currentPoints.take(pointerIndex).toMutableList()
        }

        eventTime += 16L
        dispatchRootMotionEvent(
            MotionEvent.obtain(
                downTime,
                eventTime,
                MotionEvent.ACTION_UP,
                currentPoints.first().x,
                currentPoints.first().y,
                0
            )
        )
    }

    private fun pointerProperties(count: Int): Array<MotionEvent.PointerProperties> {
        return Array(count) { index ->
            MotionEvent.PointerProperties().apply {
                id = index
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        }
    }

    private fun pointerCoords(points: List<PointF>): Array<MotionEvent.PointerCoords> {
        return Array(points.size) { index ->
            MotionEvent.PointerCoords().apply {
                x = points[index].x
                y = points[index].y
                pressure = 1f
                size = 1f
            }
        }
    }

    private fun dispatchRootMotionEvent(event: MotionEvent) {
        composeRule.runOnIdle {
            composeRule.activity.window.decorView.dispatchTouchEvent(event)
        }
        event.recycle()
    }

    private data class ActiveTimelineGesture(
        val downTime: Long,
        var eventTime: Long,
        var currentPoint: PointF
    )

    private fun waitForDrawingCanvas() {
        composeRule.waitUntil(10_000) {
            findDrawingView() != null &&
                composeRule.onAllNodesWithTag("drawingCanvas", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("drawingCanvas", useUnmergedTree = true).assertExists()
    }

    private fun assertCurrentBitmapRegion(rect: Rect, expectedOpaque: Boolean) {
        composeRule.runOnIdle {
            val bitmap = requireNotNull(findDrawingView()).getCurrentBitmap()
            assertNotNull(bitmap)
            bitmap!!.useAndRecycle {
                val hasOpaquePixels = regionHasOpaquePixels(it, rect)
                if (expectedOpaque) {
                    assertTrue("Expected opaque pixels in $rect", hasOpaquePixels)
                } else {
                    assertFalse("Expected region $rect to stay empty", hasOpaquePixels)
                }
            }
        }
    }

    private fun waitUntilCurrentRasterIsNotEmpty() {
        composeRule.waitUntil(5_000) {
            currentRasterSignature().tileCount > 0
        }
    }

    private fun captureCurrentRasterSignature(): RasterSignature {
        lateinit var signature: RasterSignature
        composeRule.runOnIdle {
            signature = currentRasterSignature()
        }
        return signature
    }

    private fun captureRenderedViewSignature(): ViewRenderSignature {
        lateinit var signature: ViewRenderSignature
        composeRule.runOnIdle {
            val drawingView = requireNotNull(findDrawingView())
            val width = drawingView.width.coerceAtLeast(1)
            val height = drawingView.height.coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bitmap)
                drawingView.draw(canvas)
                val pixels = IntArray(width * height)
                bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
                val nonTransparentCount = pixels.count { android.graphics.Color.alpha(it) > 0 }
                signature = ViewRenderSignature(
                    nonTransparentPixels = nonTransparentCount,
                    contentHash = pixels.contentHashCode()
                )
            } finally {
                bitmap.recycle()
            }
        }
        return signature
    }

    private fun currentRasterSignature(): RasterSignature {
        val raster = viewModel().getCurrentLayer()?.raster ?: return RasterSignature.EMPTY
        if (raster.isEmpty()) return RasterSignature.EMPTY

        val tileHashes = mutableListOf<Int>()
        raster.forEachTile { coord, bitmap ->
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            tileHashes += 31 * coord.hashCode() + pixels.contentHashCode()
        }
        return RasterSignature(
            tileCount = tileHashes.size,
            contentHash = tileHashes.sorted().fold(1) { acc, hash -> (31 * acc) + hash }
        )
    }

    private fun regionHasOpaquePixels(bitmap: Bitmap, rect: Rect, alphaThreshold: Int = 24): Boolean {
        val left = rect.left.coerceIn(0, bitmap.width - 1)
        val top = rect.top.coerceIn(0, bitmap.height - 1)
        val right = rect.right.coerceIn(left + 1, bitmap.width)
        val bottom = rect.bottom.coerceIn(top + 1, bitmap.height)
        val width = right - left
        val height = bottom - top
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, left, top, width, height)
        return pixels.any { android.graphics.Color.alpha(it) >= alphaThreshold }
    }

    private fun rectFromBounds(bounds: android.graphics.RectF, inset: Int = 8): Rect {
        val left = bounds.left.toInt() + inset
        val top = bounds.top.toInt() + inset
        val right = bounds.right.toInt() - inset
        val bottom = bounds.bottom.toInt() - inset
        return Rect(left, top, right.coerceAtLeast(left + 1), bottom.coerceAtLeast(top + 1))
    }

    private fun viewModel(): AnimationViewModel {
        return ViewModelProvider(composeRule.activity)[AnimationViewModel::class.java]
    }

    private fun findDrawingView(): DrawingView? {
        return findDrawingViewRecursive(composeRule.activity.window.decorView)
    }

    private fun findDrawingViewRecursive(view: View): DrawingView? {
        if (view is DrawingView) return view
        if (view !is android.view.ViewGroup) return null
        for (index in 0 until view.childCount) {
            val child = findDrawingViewRecursive(view.getChildAt(index))
            if (child != null) return child
        }
        return null
    }

    private inline fun Bitmap.useAndRecycle(block: (Bitmap) -> Unit) {
        try {
            block(this)
        } finally {
            if (!isRecycled) recycle()
        }
    }

    private data class OffsetFromBitmap(
        val x: Float,
        val y: Float
    )

    private data class RasterSignature(
        val tileCount: Int,
        val contentHash: Int
    ) {
        companion object {
            val EMPTY = RasterSignature(tileCount = 0, contentHash = 0)
        }
    }

    private data class ViewRenderSignature(
        val nonTransparentPixels: Int,
        val contentHash: Int
    )
}
