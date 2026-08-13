package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.timeline.TimelineActiveInteraction
import com.animation.libelulart.timeline.TimelineBlockPlacement
import com.animation.libelulart.timeline.TimelineBlockRelativeOffset
import com.animation.libelulart.timeline.TimelineBoxSelection
import com.animation.libelulart.timeline.TimelineBoxSelectionMode
import com.animation.libelulart.timeline.TimelineDetailMode
import com.animation.libelulart.timeline.TimelineDragSession
import com.animation.libelulart.timeline.TimelineLayoutEngine
import com.animation.libelulart.timeline.TimelineRangeHandle
import com.animation.libelulart.timeline.TimelineRangeSelection
import com.animation.libelulart.timeline.TimelineResizeBlockState
import com.animation.libelulart.timeline.TimelineResizeSession
import com.animation.libelulart.timeline.TimelineSceneIndex
import com.animation.libelulart.timeline.TimelineScrubSession
import com.animation.libelulart.timeline.TimelineSnapEngine
import com.animation.libelulart.timeline.TimelineViewportState
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope

internal class TimelineStateCoordinator(
    private val application: Application,
    private val coroutineScope: CoroutineScope,
    private val getBlocks: () -> List<TimelineBlock>,
    private val getCurrentScene: () -> Scene?,
    private val getTimelineSceneIndex: () -> TimelineSceneIndex,
    private val getCurrentBlockId: () -> Long?,
    private val setCurrentBlockId: (Long?) -> Unit,
    private val getLastFocusedBlockId: () -> Long?,
    private val setLastFocusedBlockId: (Long?) -> Unit,
    private val getCurrentLayerIndex: () -> Int,
    private val setCurrentLayerIndex: (Int) -> Unit,
    private val getCurrentFrameIndex: () -> Int,
    private val setCurrentFrameIndex: (Int) -> Unit,
    private val getProjectFps: () -> Int,
    private val setProjectFps: (Int) -> Unit,
    private val incrementContentVersion: () -> Unit,
    private val incrementFrameVersion: () -> Unit,
    private val pushHistoryEntry: (EditorHistoryEntry) -> Unit,
    private val buildTimelineLayoutHistoryEntry: (Long) -> EditorHistoryEntry?,
    private val restoreFrameActiveLayer: (Frame, Int) -> Int,
    private val scheduleAutosave: () -> Unit,
    private val invalidateCachedSceneIndex: () -> Unit,
    private val getBlocksAtTime: (Int) -> List<TimelineBlock>,
    private val getFrameCount: () -> Int,
    private val selectFrameScrubbing: (Int, Boolean) -> Unit,
    private val frameIndexFromPlayheadSlot: (Float) -> Int,
    private val selectBlock: (Long) -> Unit,
    private val onAudioBlockMovedOrResized: (audioClipId: Long, startSlot: Int, durationSlots: Int) -> Unit = { _, _, _ -> }
) {
    var isTimelineSelectionMode by mutableStateOf(false)
        internal set
    var isTimelineRangeMode by mutableStateOf(false)
        internal set
    var isTimelineRippleMode by mutableStateOf(true)
        internal set
    /** Sprint2 T-11: marquee hit test — intersect (touched) vs contain (enclosed). */
    var boxSelectionMode by mutableStateOf(TimelineBoxSelectionMode.INTERSECT)
        internal set
    var selectedBlockIds by mutableStateOf(setOf<Long>())
        internal set
    var rangeStartSlot by mutableStateOf<Int?>(null)
        internal set
    var rangeEndSlot by mutableStateOf<Int?>(null)
        internal set
    var timelineViewport by mutableStateOf(TimelineViewportState())
        internal set
    var timelineOverviewScaleX by mutableStateOf(1f)
        internal set
    var timelineOverviewScaleY by mutableStateOf(1f)
        internal set
    var timelineDragSession by mutableStateOf<TimelineDragSession?>(null)
        internal set
    var timelineScrubSession by mutableStateOf<TimelineScrubSession?>(null)
        internal set
    var timelineResizeSession by mutableStateOf<TimelineResizeSession?>(null)
        internal set
    var activeTimelineInteraction by mutableStateOf(TimelineActiveInteraction.NONE)
        internal set
    var timelineVersion by mutableIntStateOf(0)
        internal set
    var timelineDataVersion by mutableIntStateOf(0)
        internal set

    private var blockResizeDirty: Boolean = false

    private fun getSelectedBlocks(): List<TimelineBlock> {
        if (selectedBlockIds.isEmpty()) return emptyList()
        return getBlocks().filter { selectedBlockIds.contains(it.id) }
    }

    fun updateTimelineOverviewScaleX(scale: Float) {
        // Pro zoom: deep zoom-out + extreme zoom-in (Callipeg / Dreams 2).
        timelineOverviewScaleX = scale.coerceIn(0.05f, 6.0f)
    }

    fun updateTimelineOverviewScaleY(scale: Float) {
        timelineOverviewScaleY = scale.coerceIn(0.25f, 4.0f)
    }

    fun invalidateTimelineStructure() {
        invalidateCachedSceneIndex()
        timelineDragSession = null
        timelineResizeSession = null
        timelineDataVersion++
        timelineVersion++
    }

    private fun createDragSession(
        draggedBlocks: List<TimelineBlock>,
        anchorBlock: TimelineBlock,
        pointerOffsetInBlock: Offset
    ): TimelineDragSession {
        val rippleMode = isTimelineRippleMode
        return TimelineDragSession(
            draggedBlockId = anchorBlock.id,
            draggedBlockIds = draggedBlocks.map { it.id }.toSet(),
            anchorBlockId = anchorBlock.id,
            originTimeIndex = anchorBlock.timeIndex,
            originLaneIndex = anchorBlock.laneIndex,
            relativeOffsetsByBlockId = draggedBlocks.associate { block ->
                block.id to TimelineBlockRelativeOffset(
                    timeOffset = block.timeIndex - anchorBlock.timeIndex,
                    laneOffset = block.laneIndex - anchorBlock.laneIndex
                )
            },
            pointerOffsetInBlock = pointerOffsetInBlock,
            previewTimeIndex = anchorBlock.timeIndex,
            previewLaneIndex = anchorBlock.laneIndex,
            visualTimeSlot = anchorBlock.timeIndex.toFloat(),
            visualLane = anchorBlock.laneIndex.toFloat(),
            hoveredSwapTargetBlockId = null,
            previewResolvedLayout = TimelineLayoutEngine.resolvePreviewLayout(
                blocks = getBlocks(),
                draggedBlockIds = draggedBlocks.map { it.id }.toSet(),
                anchorBlockId = anchorBlock.id,
                targetSlot = anchorBlock.timeIndex,
                targetLane = anchorBlock.laneIndex,
                rippleMode = rippleMode,
                explicitSwapTargetBlockId = null
            )
        )
    }

    fun beginMultiBlockDrag(anchorBlockId: Long, pointerOffsetInBlock: Offset = Offset.Zero): Boolean {
        if (isTimelineRangeMode) return false
        if (!isTimelineSelectionMode) return false
        if (!tryBeginTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)) return false
        val draggedBlocks = getSelectedBlocks()
        val anchorBlock = draggedBlocks.firstOrNull { it.id == anchorBlockId }
        if (draggedBlocks.isEmpty() || anchorBlock == null) {
            endTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)
            return false
        }
        timelineDragSession = createDragSession(
            draggedBlocks = draggedBlocks,
            anchorBlock = anchorBlock,
            pointerOffsetInBlock = pointerOffsetInBlock
        )
        timelineVersion++
        return true
    }

    fun beginBlockDrag(blockId: Long, pointerOffsetInBlock: Offset = Offset.Zero): Boolean {
        if (isTimelineRangeMode) return false
        if (isTimelineSelectionMode) {
            return if (selectedBlockIds.contains(blockId)) {
                beginMultiBlockDrag(blockId, pointerOffsetInBlock)
            } else {
                false
            }
        }
        if (!tryBeginTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)) return false
        val block = getBlocks().firstOrNull { it.id == blockId }
        if (block == null) {
            endTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)
            return false
        }
        timelineDragSession = createDragSession(
            draggedBlocks = listOf(block),
            anchorBlock = block,
            pointerOffsetInBlock = pointerOffsetInBlock
        )
        timelineVersion++
        return true
    }

    fun updateBlockDrag(pointerTimeSlot: Float, pointerLane: Float, hoveredTargetBlockId: Long? = null) {
        val session = timelineDragSession ?: return
        val visualSlot = pointerTimeSlot.coerceAtLeast(0f)
        // Cap how far a block can run down the lane stack in one drag.
        // Without this, edge auto-scroll + unbounded lane growth shoots the
        // frame off-screen and the surface height can't keep up for scroll-back.
        val committedLanes = getTimelineSceneIndex().laneCount.coerceAtLeast(1)
        val maxDragLane = max(
            committedLanes + MAX_DRAG_EXTRA_LANES - 1,
            session.originLaneIndex + MAX_DRAG_LANE_JUMP
        )
        val visualLane = pointerLane.coerceIn(0f, maxDragLane.toFloat())
        // Sprint2 T-2: magnetic snap for block drag (markers/keys/edges/playhead/range).
        val scene = getCurrentScene()
        val snapCandidates = if (scene != null) {
            val blockEdges = getBlocks()
                .asSequence()
                .filter { it.id !in session.draggedBlockIds }
                .flatMap { block ->
                    val dur = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
                    sequenceOf(block.timeIndex, block.timeIndex + dur)
                }
            TimelineSnapEngine.buildCandidates(
                blockEdges = blockEdges.asIterable(),
                markerSlots = scene.markers.map { it.timeSlot },
                cameraSlots = scene.cameraKeyframes.map { it.timeSlot },
                playheadSlot = getCurrentFrameIndex(),
                rangeSlots = listOfNotNull(rangeStartSlot, rangeEndSlot)
            )
        } else {
            emptyList()
        }
        val snap = TimelineSnapEngine.snapSlot(
            rawSlot = visualSlot,
            candidates = snapCandidates,
            thresholdSlots = 0.4f,
            minSlot = 0
        )
        val targetTimeIndex = snap.slot.coerceAtLeast(0)
        val targetLaneIndex = visualLane.roundToInt().coerceIn(0, maxDragLane)
        val snapUnchanged =
            targetTimeIndex == session.previewTimeIndex &&
                targetLaneIndex == session.previewLaneIndex &&
                session.hoveredSwapTargetBlockId == null
        val visualUnchanged =
            abs(visualSlot - session.visualTimeSlot) < 0.001f &&
                abs(visualLane - session.visualLane) < 0.001f
        if (snapUnchanged && visualUnchanged) return

        val rippleMode = isTimelineRippleMode
        val layout = if (snapUnchanged) {
            session.previewResolvedLayout
        } else {
            TimelineLayoutEngine.resolvePreviewLayout(
                blocks = getBlocks(),
                draggedBlockIds = session.draggedBlockIds,
                anchorBlockId = session.anchorBlockId,
                targetSlot = targetTimeIndex,
                targetLane = targetLaneIndex,
                rippleMode = rippleMode,
                explicitSwapTargetBlockId = null
            )
        }
        timelineDragSession = session.copy(
            previewTimeIndex = targetTimeIndex,
            previewLaneIndex = targetLaneIndex,
            visualTimeSlot = visualSlot,
            visualLane = visualLane,
            hoveredSwapTargetBlockId = null,
            previewResolvedLayout = layout
        )
        timelineVersion++
    }

    fun updateMultiBlockDrag(pointerTimeSlot: Float, pointerLane: Float) {
        updateBlockDrag(pointerTimeSlot, pointerLane, hoveredTargetBlockId = null)
    }

    fun endBlockDrag() {
        val session = timelineDragSession ?: return
        val currentLayoutById = getBlocks().associate { block ->
            block.id to TimelineBlockPlacement(
                blockId = block.id,
                timeIndex = block.timeIndex,
                laneIndex = block.laneIndex,
                zOrder = block.zOrder
            )
        }
        val layoutIsNoOp = session.previewResolvedLayout.size == currentLayoutById.size &&
            session.previewResolvedLayout.all { previewPlacement ->
                val currentPlacement = currentLayoutById[previewPlacement.blockId] ?: return@all false
                previewPlacement.timeIndex == currentPlacement.timeIndex &&
                    previewPlacement.laneIndex == currentPlacement.laneIndex &&
                    previewPlacement.zOrder == currentPlacement.zOrder
            }
        if (!layoutIsNoOp) {
            val sceneId = getCurrentScene()?.id
            val beforeLayout = sceneId?.let { buildTimelineLayoutHistoryEntry(it) }
            TimelineLayoutEngine.commitResolvedLayout(getBlocks(), session.previewResolvedLayout)
            val layoutChanged = beforeLayout?.let { entry ->
                entry as TimelineLayoutHistoryEntry
                entry.blockStates.any { state ->
                    val currentBlock = getBlocks().firstOrNull { it.id == state.blockId }
                    currentBlock != null &&
                        (
                            currentBlock.timeIndex != state.timeIndex ||
                                currentBlock.laneIndex != state.laneIndex ||
                                currentBlock.zOrder != state.zOrder ||
                                currentBlock.frame.durationMultiplier.toInt().coerceAtLeast(1) != state.durationUnits
                            )
                }
            } == true
            setCurrentBlockId(session.anchorBlockId)
            getBlocks().firstOrNull { it.id == session.anchorBlockId }?.let { block ->
                setCurrentFrameIndex(block.timeIndex)
                setLastFocusedBlockId(block.id)
                setCurrentLayerIndex(restoreFrameActiveLayer(block.frame, getCurrentLayerIndex()))
            }
            if (isTimelineSelectionMode) {
                selectedBlockIds = session.draggedBlockIds
            }
            incrementContentVersion()
            invalidateCachedSceneIndex()
            timelineDataVersion++
            if (layoutChanged) {
                beforeLayout?.let(pushHistoryEntry)
            }
            scheduleAutosave()
            getBlocks()
                .filter { it.isAudio && it.audioClipId != null && it.id in session.draggedBlockIds }
                .forEach { block ->
                    onAudioBlockMovedOrResized(
                        block.audioClipId!!,
                        block.timeIndex,
                        block.frame.durationMultiplier.toInt().coerceAtLeast(1)
                    )
                }
        }
        timelineDragSession = null
        endTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)
        timelineVersion++
    }

    fun endMultiBlockDrag() {
        endBlockDrag()
    }

    fun cancelBlockDrag() {
        if (timelineDragSession == null) return
        timelineDragSession = null
        endTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)
        timelineVersion++
    }

    fun cancelMultiBlockDrag() {
        cancelBlockDrag()
    }

    fun beginPlayheadScrub(slot: Float, playheadDragAnchorPx: Float = 0f): Boolean {
        if (!tryBeginTimelineInteraction(TimelineActiveInteraction.PLAYHEAD_SCRUB)) return false
        val clampedSlot = slot.coerceIn(0f, (getFrameCount() - 1).coerceAtLeast(0).toFloat())
        timelineScrubSession = TimelineScrubSession(
            scrubSlot = clampedSlot,
            playheadDragAnchorPx = playheadDragAnchorPx,
            initialSlot = clampedSlot
        )
        selectFrameScrubbing(frameIndexFromPlayheadSlot(clampedSlot), true)
        return true
    }

    fun updatePlayheadScrub(slot: Float) {
        val clampedSlot = slot.coerceIn(0f, (getFrameCount() - 1).coerceAtLeast(0).toFloat())
        val previousSession = timelineScrubSession
        if (previousSession != null && previousSession.scrubSlot == clampedSlot) return
        timelineScrubSession = TimelineScrubSession(
            scrubSlot = clampedSlot,
            playheadDragAnchorPx = previousSession?.playheadDragAnchorPx ?: 0f,
            initialSlot = previousSession?.initialSlot ?: clampedSlot
        )
        selectFrameScrubbing(frameIndexFromPlayheadSlot(clampedSlot), true)
    }

    fun endPlayheadScrub() {
        val session = timelineScrubSession ?: return
        selectFrameScrubbing(frameIndexFromPlayheadSlot(session.scrubSlot), false)
        timelineScrubSession = null
        endTimelineInteraction(TimelineActiveInteraction.PLAYHEAD_SCRUB)
    }

    fun getTimelineFrameSlotMultiplier(): Float {
        val fpsFactor = when (getProjectFps()) {
            8 -> 1.15f
            12 -> 1f
            24 -> 0.82f
            30 -> 0.72f
            else -> (12f / getProjectFps().coerceAtLeast(1)).coerceIn(0.45f, 1.4f)
        }
        return (timelineViewport.zoom * fpsFactor).coerceIn(0.35f, 3.2f)
    }

    fun zoomTimelineBy(delta: Float) {
        updateTimelineViewport(
            scrollX = timelineViewport.scrollX,
            scrollY = timelineViewport.scrollY,
            zoom = timelineViewport.zoom + delta
        )
    }

    fun updateTimelineZoom(zoom: Float) {
        updateTimelineViewport(
            scrollX = timelineViewport.scrollX,
            scrollY = timelineViewport.scrollY,
            zoom = zoom
        )
    }

    fun updateTimelineViewport(scrollX: Float, scrollY: Float, zoom: Float) {
        // Only enforce non-negative here. Upper clamp needs content size and
        // is applied by TimelineSurface / navigation via clampViewport so the
        // user can always scroll to the bottom of the current grid.
        val next = TimelineViewportState(
            scrollX = max(0f, scrollX),
            scrollY = max(0f, scrollY),
            zoom = zoom.coerceIn(0.35f, 3.2f)
        )
        if (timelineViewport == next) return
        timelineViewport = next
        timelineVersion++
    }

    fun updateCurrentProjectFps(fps: Int) {
        val safeFps = fps.coerceIn(1, 60)
        if (getProjectFps() == safeFps) return
        setProjectFps(safeFps)
        timelineVersion++
        incrementFrameVersion()
        incrementContentVersion()
        scheduleAutosave()
    }

    fun getTimelineDurationUnits(frameIndex: Int): Int {
        val index = getTimelineSceneIndex()
        if (frameIndex !in 0 until index.frameCount) return 1
        return index.frameDurationUnits[frameIndex]
    }

    fun getBlockDurationUnits(blockId: Long): Int {
        return getTimelineSceneIndex().durationUnitsByBlockId[blockId] ?: 1
    }

    fun setBlockDurationUnits(blockId: Long, units: Int) {
        val block = getBlocks().firstOrNull { it.id == blockId } ?: return
        val normalizedUnits = units.coerceAtLeast(1)
        val previousUnits = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
        if (previousUnits == normalizedUnits) return
        block.frame.durationMultiplier = normalizedUnits.toFloat()
        if (normalizedUnits > previousUnits) {
            pushForwardFollowingBlocksInLane(block, normalizedUnits)
        }
        timelineDataVersion++
        timelineVersion++
        if (activeTimelineInteraction == TimelineActiveInteraction.BLOCK_RESIZE) {
            blockResizeDirty = true
        } else {
            scheduleAutosave()
        }
    }

    fun addBlockDurationUnits(blockId: Long, deltaUnits: Int) {
        val currentUnits = getBlockDurationUnits(blockId)
        setBlockDurationUnits(blockId, currentUnits + deltaUnits)
    }

    fun addFrameDurationUnits(frameIndex: Int, deltaUnits: Int) {
        getBlocksAtTime(frameIndex).firstOrNull { it.id == getCurrentBlockId() }?.let { block ->
            addBlockDurationUnits(block.id, deltaUnits)
        }
    }

    fun beginBlockResize(
        blockId: Long,
        startTimeIndex: Int,
        initialDurationUnits: Int,
        anchorLeftContentX: Float,
        initialPointerContentX: Float,
        laneIndex: Int
    ): Boolean {
        if (isTimelineRangeMode) return false
        if (isTimelineSelectionMode && !selectedBlockIds.contains(blockId)) return false
        val began = tryBeginTimelineInteraction(TimelineActiveInteraction.BLOCK_RESIZE)
        if (began) {
            val resizedIds = if (isTimelineSelectionMode && selectedBlockIds.contains(blockId)) {
                selectedBlockIds
            } else {
                setOf(blockId)
            }
            blockResizeDirty = false
            timelineResizeSession = TimelineResizeSession(
                blockId = blockId,
                startTimeIndex = startTimeIndex,
                initialDurationUnits = initialDurationUnits.coerceAtLeast(1),
                anchorLeftContentX = anchorLeftContentX,
                initialPointerContentX = initialPointerContentX,
                laneIndex = laneIndex.coerceAtLeast(0),
                resizedBlockIds = resizedIds,
                initialBlockStatesById = getBlocks().associate { block ->
                    block.id to TimelineResizeBlockState(
                        timeIndex = block.timeIndex,
                        laneIndex = block.laneIndex,
                        zOrder = block.zOrder,
                        durationUnits = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
                    )
                }
            )
        }
        return began
    }

    fun updateBlockResize(contentX: Float, slotWidthPx: Float) {
        val session = timelineResizeSession ?: return
        if (slotWidthPx <= 0f) return
        val draggedWidthPx = (contentX - session.anchorLeftContentX).coerceAtLeast(0f)
        val targetRightExclusiveSlot = session.startTimeIndex + ceil(draggedWidthPx / slotWidthPx).toInt().coerceAtLeast(1)
        val newDurationUnits = (targetRightExclusiveSlot - session.startTimeIndex).coerceAtLeast(1)
        val deltaUnits = newDurationUnits - session.initialDurationUnits
        val currentAnchorDuration = getBlockDurationUnits(session.blockId)
        val desiredAnchorDuration = (session.initialDurationUnits + deltaUnits).coerceAtLeast(1)
        if (currentAnchorDuration != desiredAnchorDuration) {
            applyResizeDelta(session, deltaUnits)
        }
    }

    fun endBlockResize() {
        val wasResizing = activeTimelineInteraction == TimelineActiveInteraction.BLOCK_RESIZE
        endTimelineInteraction(TimelineActiveInteraction.BLOCK_RESIZE)
        val session = timelineResizeSession
        timelineResizeSession = null
        if (wasResizing) {
            timelineVersion++
            incrementFrameVersion()
            if (blockResizeDirty) {
                scheduleAutosave()
            }
            if (session != null) {
                getBlocks()
                    .filter { it.isAudio && it.audioClipId != null && it.id in session.resizedBlockIds }
                    .forEach { block ->
                        onAudioBlockMovedOrResized(
                            block.audioClipId!!,
                            block.timeIndex,
                            block.frame.durationMultiplier.toInt().coerceAtLeast(1)
                        )
                    }
            }
        }
        blockResizeDirty = false
    }

    private fun applyResizeDelta(session: TimelineResizeSession, deltaUnits: Int) {
        val scene = getCurrentScene() ?: return
        val initialStatesById = session.initialBlockStatesById
        if (initialStatesById.isEmpty()) return

        scene.blocks.forEach { block ->
            val state = initialStatesById[block.id] ?: return@forEach
            block.timeIndex = state.timeIndex
            block.laneIndex = state.laneIndex
            block.zOrder = state.zOrder
            block.frame.durationMultiplier = state.durationUnits.toFloat()
        }

        // Sprint2 T-1: multi-block trim applies the same absolute duration delta
        // to every selected block (NLE multi-trim), then cascade positions via
        // reconcileGroupedResizeLanes / pushForwardFollowingBlocksInLane.
        // Ripple mode only controls whether followers are pushed; it does not
        // redistribute a single group-length delta across unequal holds.
        session.resizedBlockIds.forEach { blockId ->
            val block = scene.blocks.firstOrNull { it.id == blockId } ?: return@forEach
            val initialState = initialStatesById[blockId] ?: return@forEach
            block.frame.durationMultiplier =
                (initialState.durationUnits + deltaUnits).coerceAtLeast(1).toFloat()
        }
        if (session.resizedBlockIds.size > 1) {
            reconcileGroupedResizeLanes(
                sceneBlocks = scene.blocks,
                resizedBlockIds = session.resizedBlockIds,
                initialStatesById = initialStatesById
            )
        } else {
            val resizedBlockId = session.resizedBlockIds.firstOrNull()
            val resizedBlock = scene.blocks.firstOrNull { it.id == resizedBlockId }
            if (resizedBlock != null) {
                pushForwardFollowingBlocksInLane(
                    resizedBlock = resizedBlock,
                    resizedUnits = resizedBlock.frame.durationMultiplier.toInt().coerceAtLeast(1)
                )
            }
        }

        timelineDataVersion++
        timelineVersion++
        if (activeTimelineInteraction == TimelineActiveInteraction.BLOCK_RESIZE) {
            blockResizeDirty = true
        } else {
            scheduleAutosave()
        }
    }

    private fun reconcileGroupedResizeLanes(
        sceneBlocks: List<TimelineBlock>,
        resizedBlockIds: Set<Long>,
        initialStatesById: Map<Long, TimelineResizeBlockState>
    ) {
        val affectedLanes = resizedBlockIds
            .mapNotNull { blockId -> initialStatesById[blockId]?.laneIndex }
            .distinct()
            .sorted()

        affectedLanes.forEach { laneIndex ->
            val laneBlocks = sceneBlocks
                .filter { block -> initialStatesById[block.id]?.laneIndex == laneIndex }
                .sortedWith(
                    compareBy<TimelineBlock> { block -> initialStatesById[block.id]?.timeIndex ?: block.timeIndex }
                        .thenBy { it.id }
                )
            val firstSelectedIndex = laneBlocks.indexOfFirst { block -> resizedBlockIds.contains(block.id) }
            if (firstSelectedIndex < 0) {
                return@forEach
            }

            var cursor = 0
            laneBlocks.take(firstSelectedIndex).forEach { block ->
                val state = initialStatesById[block.id] ?: return@forEach
                cursor = max(cursor, state.timeIndex + block.frame.durationMultiplier.toInt().coerceAtLeast(1))
            }

            laneBlocks.drop(firstSelectedIndex).forEach { block ->
                val state = initialStatesById[block.id] ?: return@forEach
                val durationUnits = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
                val resolvedStart = state.timeIndex.coerceAtLeast(cursor)
                block.timeIndex = resolvedStart
                cursor = resolvedStart + durationUnits
            }
        }
    }

    private fun pushForwardFollowingBlocksInLane(resizedBlock: TimelineBlock, resizedUnits: Int) {
        var cursor = resizedBlock.timeIndex + resizedUnits.coerceAtLeast(1)
        val index = getTimelineSceneIndex()
        val laneBlocks = (index.placementsByLane[resizedBlock.laneIndex] ?: emptyList())
            .asSequence()
            .filter { it.blockId != resizedBlock.id }
            .mapNotNull { index.blocksById[it.blockId] }
            .toList()

        laneBlocks.forEach { block ->
            if (block.timeIndex < resizedBlock.timeIndex) {
                return@forEach
            }
            if (block.timeIndex < cursor) {
                block.timeIndex = cursor
            }
            val durationUnits = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
            cursor = block.timeIndex + durationUnits
        }
    }

    internal fun findFirstAvailableTimeIndexInLane(
        laneIndex: Int,
        targetTimeIndex: Int,
        durationUnits: Int,
        excludedBlockIds: Set<Long>
    ): Int {
        val normalizedTargetTime = targetTimeIndex.coerceAtLeast(0)
        val normalizedDuration = durationUnits.coerceAtLeast(1)
        val laneBlocks = getBlocks()
            .asSequence()
            .filter { block -> block.laneIndex == laneIndex && !excludedBlockIds.contains(block.id) }
            .sortedWith(compareBy<TimelineBlock> { it.timeIndex }.thenBy { it.id })
            .toList()

        var candidate = normalizedTargetTime
        laneBlocks.forEach { block ->
            val blockDuration = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
            val blockEnd = block.timeIndex + blockDuration
            if (blockEnd <= candidate) {
                return@forEach
            }
            if (candidate + normalizedDuration <= block.timeIndex) {
                return candidate
            }
            candidate = blockEnd
        }
        return candidate
    }

    private fun tryBeginTimelineInteraction(interaction: TimelineActiveInteraction): Boolean {
        val current = activeTimelineInteraction
        if (current != TimelineActiveInteraction.NONE && current != interaction) {
            return false
        }
        activeTimelineInteraction = interaction
        return true
    }

    internal fun endTimelineInteraction(interaction: TimelineActiveInteraction) {
        if (activeTimelineInteraction == interaction) {
            activeTimelineInteraction = TimelineActiveInteraction.NONE
        }
    }

    fun beginTimelineNavigation(): Boolean {
        return tryBeginTimelineInteraction(TimelineActiveInteraction.NAVIGATION_GESTURE)
    }

    fun endTimelineNavigation() {
        endTimelineInteraction(TimelineActiveInteraction.NAVIGATION_GESTURE)
    }

    fun clearStaleTimelineInteractionLock() {
        when (activeTimelineInteraction) {
            TimelineActiveInteraction.BLOCK_DRAG -> {
                if (timelineDragSession == null) {
                    activeTimelineInteraction = TimelineActiveInteraction.NONE
                }
            }

            TimelineActiveInteraction.BLOCK_RESIZE -> {
                if (timelineResizeSession == null) {
                    activeTimelineInteraction = TimelineActiveInteraction.NONE
                }
            }

            TimelineActiveInteraction.PLAYHEAD_SCRUB -> {
                if (timelineScrubSession == null) {
                    activeTimelineInteraction = TimelineActiveInteraction.NONE
                }
            }

            else -> Unit
        }
    }

    fun isBlockInDragPreview(blockId: Long): Boolean {
        return timelineDragSession?.draggedBlockIds?.contains(blockId) == true
    }

    fun isBlockSelected(blockId: Long): Boolean = selectedBlockIds.contains(blockId)

    fun getSelectedBlockCount(): Int = selectedBlockIds.size

    fun enterTimelineSelectionMode() {
        if (isTimelineSelectionMode) return
        isTimelineSelectionMode = true
        selectedBlockIds = buildSet {
            getCurrentBlockId()?.let { add(it) }
        }
        timelineVersion++
    }

    fun exitTimelineSelectionMode() {
        if (!isTimelineSelectionMode) return
        isTimelineSelectionMode = false
        isTimelineRangeMode = false
        rangeStartSlot = null
        rangeEndSlot = null
        selectedBlockIds = emptySet()
        timelineDragSession = null
        endTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)
        timelineVersion++
    }

    fun enterTimelineRangeMode() {
        if (!isTimelineSelectionMode) return
        isTimelineRangeMode = true
        rangeStartSlot = null
        rangeEndSlot = null
        timelineVersion++
    }

    fun toggleTimelineRippleMode() {
        isTimelineRippleMode = !isTimelineRippleMode
        timelineVersion++
    }

    fun exitTimelineRangeMode() {
        if (!isTimelineRangeMode) return
        isTimelineRangeMode = false
        timelineVersion++
    }

    fun clearRangeSelection() {
        val hadRange = rangeStartSlot != null || rangeEndSlot != null || isTimelineRangeMode
        rangeStartSlot = null
        rangeEndSlot = null
        isTimelineRangeMode = false
        if (hadRange) {
            timelineVersion++
        }
    }

    fun setRangeBoundaryFromSlot(slot: Float) {
        if (!isTimelineSelectionMode || !isTimelineRangeMode) return
        val normalizedSlot = slot.roundToInt().coerceAtLeast(0)
        when {
            rangeStartSlot == null -> {
                rangeStartSlot = normalizedSlot
                rangeEndSlot = null
                timelineVersion++
            }

            rangeEndSlot == null -> {
                rangeEndSlot = normalizedSlot
                applyRangeSelection()
                isTimelineRangeMode = false
                timelineVersion++
            }

            else -> {
                rangeStartSlot = normalizedSlot
                rangeEndSlot = null
                timelineVersion++
            }
        }
    }

    fun applyRangeSelection() {
        val start = rangeStartSlot ?: return
        val end = rangeEndSlot ?: start
        val previousSelection = selectedBlockIds
        selectedBlockIds = TimelineRangeSelection.selectIntersectingBlockIds(
            blocks = getBlocks(),
            rangeStartSlot = start,
            rangeEndSlot = end
        )
        if (selectedBlockIds.isNotEmpty() && !selectedBlockIds.contains(getCurrentBlockId())) {
            val focusedBlock = getBlocks()
                .filter { selectedBlockIds.contains(it.id) }
                .sortedWith(compareBy<TimelineBlock> { it.timeIndex }.thenBy { it.laneIndex }.thenBy { it.id })
                .firstOrNull()
            focusedBlock?.let { block ->
                setCurrentBlockId(block.id)
                setLastFocusedBlockId(block.id)
                setCurrentFrameIndex(block.timeIndex)
                setCurrentLayerIndex(restoreFrameActiveLayer(block.frame, getCurrentLayerIndex()))
                incrementFrameVersion()
            }
        }
        if (previousSelection != selectedBlockIds) {
            timelineVersion++
        }
    }

    fun updateRangeHandleSlot(handle: TimelineRangeHandle, slot: Float) {
        if (!isTimelineSelectionMode) return
        val normalizedSlot = slot.roundToInt().coerceAtLeast(0)
        when (handle) {
            TimelineRangeHandle.START -> rangeStartSlot = normalizedSlot
            TimelineRangeHandle.END -> rangeEndSlot = normalizedSlot
        }
        if (rangeStartSlot == null) {
            rangeStartSlot = normalizedSlot
        }
        if (rangeEndSlot == null) {
            rangeEndSlot = normalizedSlot
        }
        isTimelineRangeMode = false
        applyRangeSelection()
        timelineVersion++
    }

    fun toggleBoxSelectionMode() {
        boxSelectionMode = when (boxSelectionMode) {
            TimelineBoxSelectionMode.INTERSECT -> TimelineBoxSelectionMode.CONTAIN
            TimelineBoxSelectionMode.CONTAIN -> TimelineBoxSelectionMode.INTERSECT
        }
        timelineVersion++
    }

    fun setBoxSelectionMode(mode: TimelineBoxSelectionMode) {
        if (boxSelectionMode == mode) return
        boxSelectionMode = mode
        timelineVersion++
    }

    fun previewBoxSelectionIds(
        slotStart: Float,
        slotEnd: Float,
        laneStart: Float,
        laneEnd: Float
    ): Set<Long> {
        return TimelineBoxSelection.selectBlockIds(
            blocks = getBlocks(),
            slotStart = slotStart,
            slotEnd = slotEnd,
            laneStart = laneStart,
            laneEnd = laneEnd,
            mode = boxSelectionMode
        )
    }

    fun addBlocksFromBoxSelection(
        slotStart: Float,
        slotEnd: Float,
        laneStart: Float,
        laneEnd: Float
    ) {
        if (!isTimelineSelectionMode) return
        val intersecting = TimelineBoxSelection.selectBlockIds(
            blocks = getBlocks(),
            slotStart = slotStart,
            slotEnd = slotEnd,
            laneStart = laneStart,
            laneEnd = laneEnd,
            mode = boxSelectionMode
        )
        if (intersecting.isEmpty()) return
        val previousSelection = selectedBlockIds
        selectedBlockIds = selectedBlockIds + intersecting
        if (!selectedBlockIds.contains(getCurrentBlockId())) {
            val focusedBlock = getBlocks().firstOrNull { selectedBlockIds.contains(it.id) }
            focusedBlock?.let { block ->
                setCurrentBlockId(block.id)
                setLastFocusedBlockId(block.id)
                setCurrentFrameIndex(block.timeIndex)
                setCurrentLayerIndex(restoreFrameActiveLayer(block.frame, getCurrentLayerIndex()))
                incrementFrameVersion()
            }
        }
        if (selectedBlockIds != previousSelection) {
            timelineVersion++
        }
    }

    fun clearBlockSelection() {
        if (selectedBlockIds.isEmpty()) return
        selectedBlockIds = emptySet()
        timelineVersion++
    }

    fun selectOnlyBlock(blockId: Long) {
        selectBlock(blockId)
        if (isTimelineSelectionMode) {
            selectedBlockIds = setOf(blockId)
            timelineVersion++
        }
    }

    fun toggleBlockSelection(blockId: Long) {
        val block = getBlocks().firstOrNull { it.id == blockId } ?: return
        if (!isTimelineSelectionMode) {
            enterTimelineSelectionMode()
        }
        selectedBlockIds = if (selectedBlockIds.contains(blockId)) {
            selectedBlockIds - blockId
        } else {
            selectedBlockIds + blockId
        }
        if (selectedBlockIds.isNotEmpty()) {
            if (!selectedBlockIds.contains(getCurrentBlockId())) {
                val fallback = getSelectedBlocks()
                    .sortedWith(compareBy<TimelineBlock> { it.timeIndex }.thenBy { it.laneIndex }.thenBy { it.id })
                    .firstOrNull()
                setCurrentBlockId(fallback?.id)
                fallback?.let {
                    setLastFocusedBlockId(it.id)
                    setCurrentFrameIndex(it.timeIndex)
                    setCurrentLayerIndex(getCurrentLayerIndex().coerceIn(0, it.frame.layers.lastIndex.coerceAtLeast(0)))
                }
            }
        } else if (getCurrentBlockId() == block.id) {
            setLastFocusedBlockId(block.id)
        }
        timelineVersion++
    }

    fun resetTimelineState() {
        timelineDragSession = null
        timelineScrubSession = null
        timelineResizeSession = null
        activeTimelineInteraction = TimelineActiveInteraction.NONE
        blockResizeDirty = false
        selectedBlockIds = emptySet()
        isTimelineSelectionMode = false
        isTimelineRangeMode = false
    }

    private companion object {
        /** Extra empty lanes allowed beyond the committed grid while dragging. */
        const val MAX_DRAG_EXTRA_LANES = 4
        /** Hard cap on how many lanes a single drag gesture can jump from origin. */
        const val MAX_DRAG_LANE_JUMP = 8
    }
}
