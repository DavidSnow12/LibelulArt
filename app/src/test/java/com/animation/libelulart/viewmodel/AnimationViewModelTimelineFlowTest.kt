package com.animation.libelulart.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.timeline.TimelineDetailMode
import com.animation.libelulart.test.TestProjectFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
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
    fun addFrame_insertsIntoFirstFreeGapWithoutMovingExistingBlocks() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        val laneNeighbor = TimelineBlock(name = "Neighbor", timeIndex = 1, laneIndex = 0, zOrder = 0, frame = Frame(durationMultiplier = 1f))
        scene.blocks += laneNeighbor

        viewModel.addFrame()

        val insertedBlock = requireNotNull(viewModel.getCurrentBlock())
        val movedAnchor = viewModel.getBlocks().first { it.id == anchor.id }
        val movedNeighbor = viewModel.getBlocks().first { it.id == laneNeighbor.id }
        val untouchedCompanion = viewModel.getBlocks().first { it.id == companion.id }

        assertEquals(2, insertedBlock.timeIndex)
        assertEquals(0, insertedBlock.laneIndex)
        assertEquals(0, movedAnchor.timeIndex)
        assertEquals(1, movedNeighbor.timeIndex)
        assertEquals(2, untouchedCompanion.timeIndex)
        assertEquals(insertedBlock.id, viewModel.getCurrentBlock()?.id)
        assertEquals(2, viewModel.currentFrameIndex)
    }

    @Test
    fun playheadScrub_sameFrame_doesNotBumpTimelineVersion() {
        assertTrue(viewModel.beginPlayheadScrub(0f))
        val afterBegin = viewModel.timelineVersion
        viewModel.updatePlayheadScrub(0.2f)
        viewModel.updatePlayheadScrub(0.45f)
        assertEquals(afterBegin, viewModel.timelineVersion)
        assertEquals(0, viewModel.currentFrameIndex)
        viewModel.endPlayheadScrub()
    }

    @Test
    fun playheadScrub_tracksFractionalSlotUntilRelease() {
        assertTrue(viewModel.beginPlayheadScrub(0f))
        viewModel.updatePlayheadScrub(2.4f)
        assertEquals(2.4f, viewModel.getEffectivePlayheadSlot(), 0.001f)
        assertEquals(2, viewModel.currentFrameIndex)
        viewModel.endPlayheadScrub()
        assertEquals(2, viewModel.currentFrameIndex)
        assertNull(viewModel.timelineScrubSession)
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
        assertEquals(4, viewModel.currentFrameIndex)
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
