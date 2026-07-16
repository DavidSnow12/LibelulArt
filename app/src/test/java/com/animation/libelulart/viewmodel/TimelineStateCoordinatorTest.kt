package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.timeline.TimelineSceneIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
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
class TimelineStateCoordinatorTest {

    private lateinit var application: Application
    private lateinit var coordinator: TimelineStateCoordinator
    private lateinit var scene: Scene
    private var invalidateCount = 0
    private var autosaveCount = 0
    private var contentVersion = 0
    private var frameVersion = 0

    private val blocks = mutableListOf(
        TimelineBlock(name = "A", timeIndex = 0, laneIndex = 0, zOrder = 0, frame = Frame()),
        TimelineBlock(name = "B", timeIndex = 2, laneIndex = 0, zOrder = 0, frame = Frame()),
        TimelineBlock(name = "C", timeIndex = 4, laneIndex = 1, zOrder = 1, frame = Frame())
    )

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        scene = Scene(name = "Test", blocks = blocks)
        invalidateCount = 0
        autosaveCount = 0
        contentVersion = 0
        frameVersion = 0
        coordinator = TimelineStateCoordinator(
            application = application,
            coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            getBlocks = { scene.blocks.toList() },
            getCurrentScene = { scene },
            getTimelineSceneIndex = {
                TimelineSceneIndex(
                    sceneId = scene.id,
                    blocksById = blocks.associateBy { it.id },
                    durationUnitsByBlockId = blocks.associate { it.id to 1 },
                    placementsSortedByTime = emptyList(),
                    placementsSortedForRender = emptyList(),
                    placementsByLane = emptyMap(),
                    frameBlocks = emptyList(),
                    frameDurationUnits = emptyList(),
                    framePrimaryBlockIds = emptyList(),
                    previewableBlockIds = emptySet(),
                    frameCount = blocks.size,
                    laneCount = 2,
                    maxBlockEnd = 5
                )
            },
            getCurrentBlockId = { null },
            setCurrentBlockId = {},
            getLastFocusedBlockId = { null },
            setLastFocusedBlockId = {},
            getCurrentLayerIndex = { 0 },
            setCurrentLayerIndex = {},
            getCurrentFrameIndex = { 0 },
            setCurrentFrameIndex = {},
            getProjectFps = { 12 },
            setProjectFps = {},
            incrementContentVersion = { contentVersion++ },
            incrementFrameVersion = { frameVersion++ },
            pushHistoryEntry = {},
            buildTimelineLayoutHistoryEntry = { null },
            restoreFrameActiveLayer = { _, idx -> idx },
            scheduleAutosave = { autosaveCount++ },
            invalidateCachedSceneIndex = { invalidateCount++ },
            getBlocksAtTime = { emptyList() },
            getFrameCount = { scene.blocks.size },
            selectFrameScrubbing = { _, _ -> },
            frameIndexFromPlayheadSlot = { it.toInt() },
            selectBlock = {}
        )
    }

    @After
    fun tearDown() {
        coordinator.clearBlockSelection()
        coordinator.clearRangeSelection()
    }

    @Test
    fun initialState_isNotSelectingOrRanging() {
        assertFalse(coordinator.isTimelineSelectionMode)
        assertFalse(coordinator.isTimelineRangeMode)
        assertTrue(coordinator.isTimelineRippleMode)
    }

    @Test
    fun updateTimelineOverviewScaleX_clampsToRange() {
        coordinator.updateTimelineOverviewScaleX(0.1f)
        assertEquals(0.22f, coordinator.timelineOverviewScaleX, 0.001f)
        coordinator.updateTimelineOverviewScaleX(2f)
        assertEquals(1f, coordinator.timelineOverviewScaleX, 0.001f)
        coordinator.updateTimelineOverviewScaleX(0.5f)
        assertEquals(0.5f, coordinator.timelineOverviewScaleX, 0.001f)
    }

    @Test
    fun updateTimelineOverviewScaleY_clampsToRange() {
        coordinator.updateTimelineOverviewScaleY(0.1f)
        assertEquals(0.35f, coordinator.timelineOverviewScaleY, 0.001f)
        coordinator.updateTimelineOverviewScaleY(2f)
        assertEquals(1f, coordinator.timelineOverviewScaleY, 0.001f)
    }

    @Test
    fun invalidateTimelineStructure_bumpsVersions() {
        val beforeData = coordinator.timelineDataVersion
        val beforeVersion = coordinator.timelineVersion
        coordinator.invalidateTimelineStructure()
        assertTrue(coordinator.timelineDataVersion > beforeData)
        assertTrue(coordinator.timelineVersion > beforeVersion)
        assertTrue(invalidateCount > 0)
    }

    @Test
    fun invalidateTimelineStructure_clearsDragAndResizeSessions() {
        coordinator.beginBlockDrag(blocks[0].id)
        coordinator.invalidateTimelineStructure()
        assertEquals(null, coordinator.timelineDragSession)
        assertEquals(null, coordinator.timelineResizeSession)
    }

    @Test
    fun toggleTimelineRippleMode_togglesState() {
        assertTrue(coordinator.isTimelineRippleMode)
        coordinator.toggleTimelineRippleMode()
        assertFalse(coordinator.isTimelineRippleMode)
        coordinator.toggleTimelineRippleMode()
        assertTrue(coordinator.isTimelineRippleMode)
    }

    @Test
    fun clearBlockSelection_removesAllSelected() {
        coordinator.selectedBlockIds = setOf(1L, 2L)
        coordinator.clearBlockSelection()
        assertTrue(coordinator.selectedBlockIds.isEmpty())
    }

    @Test
    fun selectOnlyBlock_setsSingleSelection() {
        coordinator.toggleBlockSelection(blocks[1].id)
        coordinator.selectOnlyBlock(blocks[1].id)
        assertEquals(setOf(blocks[1].id), coordinator.selectedBlockIds)
    }

    @Test
    fun toggleBlockSelection_addsAndRemoves() {
        coordinator.toggleBlockSelection(blocks[0].id)
        assertTrue(blocks[0].id in coordinator.selectedBlockIds)
        coordinator.toggleBlockSelection(blocks[0].id)
        assertFalse(blocks[0].id in coordinator.selectedBlockIds)
    }

    @Test
    fun toggleBlockSelection_addsMultiple() {
        coordinator.toggleBlockSelection(blocks[0].id)
        coordinator.toggleBlockSelection(blocks[1].id)
        assertEquals(2, coordinator.selectedBlockIds.size)
    }

    @Test
    fun clearRangeSelection_resetsRange() {
        coordinator.clearRangeSelection()
        assertEquals(null, coordinator.rangeStartSlot)
        assertEquals(null, coordinator.rangeEndSlot)
        assertFalse(coordinator.isTimelineRangeMode)
    }

    @Test
    fun beginBlockDrag_returnsTrueForExistingBlock() {
        val result = coordinator.beginBlockDrag(blocks[0].id)
        assertTrue(result)
    }

    @Test
    fun beginBlockDrag_returnsFalseForNonExistentBlock() {
        val result = coordinator.beginBlockDrag(999L)
        assertFalse(result)
    }

    @Test
    fun cancelBlockDrag_clearsDragSession() {
        coordinator.beginBlockDrag(blocks[0].id)
        coordinator.cancelBlockDrag()
        assertEquals(null, coordinator.timelineDragSession)
    }

    @Test
    fun beginPlayheadScrub_returnsTrue() {
        val result = coordinator.beginPlayheadScrub(0f)
        assertTrue(result)
    }

    @Test
    fun endPlayheadScrub_clearsScrubSession() {
        coordinator.beginPlayheadScrub(0f)
        coordinator.endPlayheadScrub()
        assertEquals(null, coordinator.timelineScrubSession)
    }

    @Test
    fun updateTimelineZoom_clampsZoom() {
        coordinator.updateTimelineZoom(0.01f)
        assertTrue(coordinator.timelineViewport.zoom > 0)
        coordinator.updateTimelineZoom(100f)
        assertTrue(coordinator.timelineViewport.zoom < 200f)
    }

    @Test
    fun beginTimelineNavigation_returnsTrueWhenIdle() {
        val result = coordinator.beginTimelineNavigation()
        assertTrue(result)
    }

    @Test
    fun endTimelineNavigation_releasesLock() {
        coordinator.beginTimelineNavigation()
        coordinator.endTimelineNavigation()
        assertEquals(
            com.animation.libelulart.timeline.TimelineActiveInteraction.NONE,
            coordinator.activeTimelineInteraction
        )
    }
}
