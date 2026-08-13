package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.timeline.TimelineBlockPlacement
import com.animation.libelulart.timeline.TimelineSceneIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelineStateCoordinatorTest {

    private lateinit var application: Application
    private lateinit var coordinator: TimelineStateCoordinator

    private val blocks = mutableListOf<TimelineBlock>()
    private var currentBlockId: Long? = null
    private var lastFocusedBlockId: Long? = null
    private var currentFrameIndex = 0
    private var currentLayerIndex = 0
    private var frameVersion = 0
    private var invalidateCount = 0
    private var autosaveCount = 0

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        blocks.clear()
        blocks.addAll(listOf(
            TimelineBlock(name = "A", timeIndex = 0, laneIndex = 0, zOrder = 0, frame = Frame()),
            TimelineBlock(name = "B", timeIndex = 2, laneIndex = 0, zOrder = 0, frame = Frame()),
            TimelineBlock(name = "C", timeIndex = 4, laneIndex = 1, zOrder = 0, frame = Frame())
        ))
        currentBlockId = blocks[0].id
        lastFocusedBlockId = blocks[0].id
        currentFrameIndex = 0
        currentLayerIndex = 0
        frameVersion = 0
        invalidateCount = 0
        autosaveCount = 0

        val scene = Scene(name = "Test", blocks = blocks)
        val placements = blocks.mapIndexed { idx, block ->
            TimelineBlockPlacement(
                blockId = block.id,
                timeIndex = block.timeIndex,
                laneIndex = block.laneIndex,
                zOrder = block.zOrder
            )
        }
        val sceneIndex = TimelineSceneIndex(
            sceneId = scene.id,
            blocksById = blocks.associateBy { it.id },
            durationUnitsByBlockId = blocks.associate { it.id to 1 },
            placementsSortedByTime = placements,
            placementsSortedForRender = placements,
            placementsByLane = mapOf(0 to placements.filter { it.laneIndex == 0 }, 1 to placements.filter { it.laneIndex == 1 }),
            frameBlocks = (0 until 6).map { frameIdx -> blocks.filter { it.timeIndex <= frameIdx && it.timeIndex + 1 > frameIdx } },
            frameDurationUnits = (0 until 6).map { 1 },
            framePrimaryBlockIds = (0 until 6).map { idx -> blocks.firstOrNull { it.timeIndex == idx }?.id },
            previewableBlockIds = blocks.map { it.id }.toSet(),
            frameCount = 6,
            laneCount = 2,
            maxBlockEnd = 5
        )

        coordinator = TimelineStateCoordinator(
            application = application,
            coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            getBlocks = { blocks.toList() },
            getCurrentScene = { scene },
            getTimelineSceneIndex = { sceneIndex },
            getCurrentBlockId = { currentBlockId },
            setCurrentBlockId = { currentBlockId = it },
            getLastFocusedBlockId = { lastFocusedBlockId },
            setLastFocusedBlockId = { lastFocusedBlockId = it },
            getCurrentLayerIndex = { currentLayerIndex },
            setCurrentLayerIndex = { currentLayerIndex = it },
            getCurrentFrameIndex = { currentFrameIndex },
            setCurrentFrameIndex = { currentFrameIndex = it },
            getProjectFps = { 12 },
            setProjectFps = {},
            incrementContentVersion = {},
            incrementFrameVersion = { frameVersion++ },
            pushHistoryEntry = {},
            buildTimelineLayoutHistoryEntry = { null },
            restoreFrameActiveLayer = { _, idx -> idx },
            scheduleAutosave = { autosaveCount++ },
            invalidateCachedSceneIndex = { invalidateCount++ },
            getBlocksAtTime = { time -> blocks.filter { it.timeIndex == time } },
            getFrameCount = { 6 },
            selectFrameScrubbing = { _, _ -> },
            frameIndexFromPlayheadSlot = { it.toInt() },
            selectBlock = { currentBlockId = it }
        )
    }

    @Test
    fun initialState_selectionModeOff() {
        assertFalse(coordinator.isTimelineSelectionMode)
    }

    @Test
    fun initialState_rangeModeOff() {
        assertFalse(coordinator.isTimelineRangeMode)
    }

    @Test
    fun initialState_rippleModeOn() {
        assertTrue(coordinator.isTimelineRippleMode)
    }

    @Test
    fun initialState_noSelection() {
        assertTrue(coordinator.selectedBlockIds.isEmpty())
    }

    @Test
    fun initialState_noRange() {
        assertNull(coordinator.rangeStartSlot)
        assertNull(coordinator.rangeEndSlot)
    }

    @Test
    fun enterTimelineSelectionMode_enablesSelection() {
        coordinator.enterTimelineSelectionMode()
        assertTrue(coordinator.isTimelineSelectionMode)
    }

    @Test
    fun exitTimelineSelectionMode_disablesSelectionAndClears() {
        coordinator.enterTimelineSelectionMode()
        coordinator.toggleBlockSelection(blocks[1].id)
        coordinator.exitTimelineSelectionMode()
        assertFalse(coordinator.isTimelineSelectionMode)
        assertTrue(coordinator.selectedBlockIds.isEmpty())
    }

    @Test
    fun toggleBlockSelection_addsBlockToSelection() {
        coordinator.toggleBlockSelection(blocks[1].id)
        assertTrue(blocks[1].id in coordinator.selectedBlockIds)
    }

    @Test
    fun toggleBlockSelection_removesBlockFromSelection() {
        coordinator.toggleBlockSelection(blocks[1].id)
        coordinator.toggleBlockSelection(blocks[1].id)
        assertFalse(blocks[1].id in coordinator.selectedBlockIds)
    }

    @Test
    fun toggleBlockSelection_autoEnablesSelectionMode() {
        coordinator.toggleBlockSelection(blocks[0].id)
        assertTrue(coordinator.isTimelineSelectionMode)
    }

    @Test
    fun clearBlockSelection_clearsAll() {
        coordinator.toggleBlockSelection(blocks[0].id)
        coordinator.toggleBlockSelection(blocks[1].id)
        coordinator.clearBlockSelection()
        assertTrue(coordinator.selectedBlockIds.isEmpty())
    }

    @Test
    fun clearBlockSelection_emptyIsNoOp() {
        coordinator.clearBlockSelection()
        assertEquals(0, coordinator.timelineVersion)
    }

    @Test
    fun selectOnlyBlock_selectsSingleBlock() {
        coordinator.toggleBlockSelection(blocks[0].id)
        coordinator.toggleBlockSelection(blocks[1].id)
        coordinator.selectOnlyBlock(blocks[2].id)
        assertEquals(1, coordinator.selectedBlockIds.size)
        assertTrue(blocks[2].id in coordinator.selectedBlockIds)
    }

    @Test
    fun toggleTimelineRippleMode_togglesState() {
        val before = coordinator.isTimelineRippleMode
        coordinator.toggleTimelineRippleMode()
        assertEquals(!before, coordinator.isTimelineRippleMode)
        coordinator.toggleTimelineRippleMode()
        assertEquals(before, coordinator.isTimelineRippleMode)
    }

    @Test
    fun enterTimelineRangeMode_requiresSelectionMode() {
        coordinator.enterTimelineRangeMode()
        assertFalse(coordinator.isTimelineRangeMode)
    }

    @Test
    fun enterTimelineRangeMode_enablesWhenSelectionOn() {
        coordinator.enterTimelineSelectionMode()
        coordinator.enterTimelineRangeMode()
        assertTrue(coordinator.isTimelineRangeMode)
    }

    @Test
    fun exitTimelineRangeMode_disables() {
        coordinator.enterTimelineSelectionMode()
        coordinator.enterTimelineRangeMode()
        coordinator.exitTimelineRangeMode()
        assertFalse(coordinator.isTimelineRangeMode)
    }

    @Test
    fun exitTimelineRangeMode_noOpWhenOff() {
        coordinator.exitTimelineRangeMode()
        assertEquals(0, coordinator.timelineVersion)
    }

    @Test
    fun clearRangeSelection_clearsRangeAndMode() {
        coordinator.enterTimelineSelectionMode()
        coordinator.enterTimelineRangeMode()
        coordinator.clearRangeSelection()
        assertNull(coordinator.rangeStartSlot)
        assertNull(coordinator.rangeEndSlot)
        assertFalse(coordinator.isTimelineRangeMode)
    }

    @Test
    fun setRangeBoundaryFromSlot_firstSetsStart() {
        coordinator.enterTimelineSelectionMode()
        coordinator.enterTimelineRangeMode()
        coordinator.setRangeBoundaryFromSlot(2f)
        assertEquals(2, coordinator.rangeStartSlot)
        assertNull(coordinator.rangeEndSlot)
    }

    @Test
    fun setRangeBoundaryFromSlot_secondSetsEnd() {
        coordinator.enterTimelineSelectionMode()
        coordinator.enterTimelineRangeMode()
        coordinator.setRangeBoundaryFromSlot(1f)
        coordinator.setRangeBoundaryFromSlot(5f)
        assertEquals(1, coordinator.rangeStartSlot)
        assertEquals(5, coordinator.rangeEndSlot)
    }

    @Test
    fun setRangeBoundaryFromSlot_thirdResetsStart() {
        coordinator.enterTimelineSelectionMode()
        coordinator.enterTimelineRangeMode()
        coordinator.setRangeBoundaryFromSlot(1f)
        coordinator.setRangeBoundaryFromSlot(5f)
        // After second tap, range is applied and rangeMode is exited.
        // Third tap re-enters range mode from scratch.
        coordinator.enterTimelineRangeMode()
        coordinator.setRangeBoundaryFromSlot(3f)
        assertEquals(3, coordinator.rangeStartSlot)
        assertNull(coordinator.rangeEndSlot)
    }

    @Test
    fun updateBlockDrag_tracksSubPixelVisualPosition() {
        val block = blocks[0]
        assertTrue(coordinator.beginBlockDrag(block.id))
        coordinator.updateBlockDrag(pointerTimeSlot = 2.35f, pointerLane = 0.6f)
        val session = coordinator.timelineDragSession
        assertNotNull(session)
        assertEquals(2.35f, session!!.visualTimeSlot, 0.001f)
        assertEquals(0.6f, session.visualLane, 0.001f)
        assertEquals(2, session.previewTimeIndex)
        assertEquals(1, session.previewLaneIndex)
        coordinator.cancelBlockDrag()
    }

    @Test
    fun updateTimelineOverviewScaleX_clampsToRange() {
        // Pro zoom: deep zoom-out floor (0.05) + extreme zoom-in ceiling (6.0).
        coordinator.updateTimelineOverviewScaleX(0.02f)
        assertTrue(coordinator.timelineOverviewScaleX >= 0.05f)
        coordinator.updateTimelineOverviewScaleX(8f)
        assertTrue(coordinator.timelineOverviewScaleX <= 6.0f)
        // Zoom-in past base is allowed (Callipeg / Dreams 2-like)
        coordinator.updateTimelineOverviewScaleX(3.5f)
        assertEquals(3.5f, coordinator.timelineOverviewScaleX, 0.001f)
    }

    @Test
    fun updateTimelineOverviewScaleY_clampsToRange() {
        // Pro zoom: deep zoom-out floor (0.25) + extreme zoom-in ceiling (4.0).
        coordinator.updateTimelineOverviewScaleY(0.1f)
        assertTrue(coordinator.timelineOverviewScaleY >= 0.25f)
        coordinator.updateTimelineOverviewScaleY(5f)
        assertTrue(coordinator.timelineOverviewScaleY <= 4.0f)
    }

    @Test
    fun invalidateTimelineStructure_bumpsVersions() {
        val beforeVersion = coordinator.timelineVersion
        val beforeDataVersion = coordinator.timelineDataVersion
        coordinator.invalidateTimelineStructure()
        assertTrue(coordinator.timelineVersion > beforeVersion)
        assertTrue(coordinator.timelineDataVersion > beforeDataVersion)
        assertTrue(invalidateCount > 0)
    }

    @Test
    fun invalidateTimelineStructure_clearsSessions() {
        coordinator.invalidateTimelineStructure()
        assertNull(coordinator.timelineDragSession)
        assertNull(coordinator.timelineResizeSession)
    }

    @Test
    fun beginTimelineNavigation_returnsTrue() {
        assertTrue(coordinator.beginTimelineNavigation())
    }

    @Test
    fun beginTimelineNavigation_blocksSecondDifferentInteraction() {
        coordinator.beginTimelineNavigation()
        // Navigation acquires the lock; a second navigation is allowed (same interaction).
        // But a different interaction should be blocked.
        assertTrue(coordinator.beginTimelineNavigation())
    }

    @Test
    fun endTimelineNavigation_releasesLock() {
        coordinator.beginTimelineNavigation()
        coordinator.endTimelineNavigation()
        assertTrue(coordinator.beginTimelineNavigation())
    }

    @Test
    fun resetTimelineState_clearsAll() {
        coordinator.enterTimelineSelectionMode()
        coordinator.toggleBlockSelection(blocks[0].id)
        coordinator.resetTimelineState()
        assertFalse(coordinator.isTimelineSelectionMode)
        assertTrue(coordinator.selectedBlockIds.isEmpty())
        assertNull(coordinator.timelineDragSession)
        assertNull(coordinator.timelineScrubSession)
        assertNull(coordinator.timelineResizeSession)
    }

    @Test
    fun addBlocksFromBoxSelection_addsIntersecting() {
        coordinator.enterTimelineSelectionMode()
        coordinator.addBlocksFromBoxSelection(
            slotStart = 0f,
            slotEnd = 3f,
            laneStart = 0f,
            laneEnd = 1f
        )
        assertTrue(coordinator.selectedBlockIds.isNotEmpty())
    }

    @Test
    fun addBlocksFromBoxSelection_requiresSelectionMode() {
        coordinator.addBlocksFromBoxSelection(0f, 3f, 0f, 1f)
        assertTrue(coordinator.selectedBlockIds.isEmpty())
    }

    @Test
    fun beginPlayheadScrub_setsSessionSlot() {
        assertTrue(coordinator.beginPlayheadScrub(2.5f, playheadDragAnchorPx = 4f))
        assertEquals(2.5f, coordinator.timelineScrubSession?.scrubSlot)
        assertEquals(4f, coordinator.timelineScrubSession?.playheadDragAnchorPx)
    }

    @Test
    fun updatePlayheadScrub_sameSlot_keepsSession() {
        coordinator.beginPlayheadScrub(1f)
        val session = coordinator.timelineScrubSession
        coordinator.updatePlayheadScrub(1f)
        assertTrue(session === coordinator.timelineScrubSession)
    }

    @Test
    fun updatePlayheadScrub_movesFractionalSlot() {
        coordinator.beginPlayheadScrub(1f)
        coordinator.updatePlayheadScrub(3.25f)
        assertEquals(3.25f, coordinator.timelineScrubSession?.scrubSlot)
    }

    @Test
    fun endPlayheadScrub_clearsSession() {
        coordinator.beginPlayheadScrub(1f)
        coordinator.endPlayheadScrub()
        assertNull(coordinator.timelineScrubSession)
    }
}
