package com.animation.libelulart.timeline

import androidx.compose.ui.geometry.Offset
import com.animation.libelulart.model.TimelineBlock
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

object TimelineLayoutEngine {

    data class TimelineAnchoredHorizontalScaleResult(
        val scale: Float,
        val scrollX: Float,
        val contentWidthPx: Float
    )

    data class TimelineAnchoredVerticalScaleResult(
        val scale: Float,
        val scrollY: Float,
        val contentHeightPx: Float
    )

    fun resolvePreviewLayout(
        blocks: List<TimelineBlock>,
        draggedBlockId: Long,
        targetSlot: Int,
        targetLane: Int
    ): List<TimelineBlockPlacement> {
        return resolvePreviewLayout(
            blocks = blocks,
            draggedBlockIds = setOf(draggedBlockId),
            anchorBlockId = draggedBlockId,
            targetSlot = targetSlot,
            targetLane = targetLane
        )
    }

    fun resolvePreviewLayout(
        blocks: List<TimelineBlock>,
        draggedBlockIds: Set<Long>,
        anchorBlockId: Long,
        targetSlot: Int,
        targetLane: Int,
        rippleMode: Boolean = false,
        explicitSwapTargetBlockId: Long? = null
    ): List<TimelineBlockPlacement> {
        val blocksById = blocks.associateBy { it.id }
        val normalizedDraggedIds = draggedBlockIds.ifEmpty { setOf(anchorBlockId) }
        val anchorBlock = blocksById[anchorBlockId] ?: return blocks.map { block ->
            TimelineBlockPlacement(
                blockId = block.id,
                timeIndex = block.timeIndex,
                laneIndex = block.laneIndex,
                zOrder = block.zOrder
            )
        }
        if (normalizedDraggedIds.size == 1) {
            return resolveSingleDragPushLayout(
                blocksById = blocksById,
                draggedBlockId = normalizedDraggedIds.first(),
                targetSlot = targetSlot,
                targetLane = targetLane
            )
        }
        val relativeOffsets = normalizedDraggedIds.associateWith { blockId ->
            val block = blocksById[blockId] ?: anchorBlock
            TimelineBlockRelativeOffset(
                timeOffset = block.timeIndex - anchorBlock.timeIndex,
                laneOffset = block.laneIndex - anchorBlock.laneIndex
            )
        }
        val requested = blocks.map { block ->
            val relativeOffset = relativeOffsets[block.id]
            TimelineBlockPlacement(
                blockId = block.id,
                timeIndex = if (relativeOffset != null) {
                    (targetSlot + relativeOffset.timeOffset).coerceAtLeast(0)
                } else {
                    block.timeIndex
                },
                laneIndex = if (relativeOffset != null) {
                    (targetLane + relativeOffset.laneOffset).coerceAtLeast(0)
                } else {
                    block.laneIndex
                },
                zOrder = if (relativeOffset != null) {
                    (targetLane + relativeOffset.laneOffset).coerceAtLeast(0)
                } else {
                    block.zOrder
                }
            )
        }
        return if (rippleMode) {
            resolvePreviewLayoutWithRipple(
                requested = requested,
                blocksById = blocksById,
                draggedBlockIds = normalizedDraggedIds
            )
        } else {
            resolvePreviewLayoutWithoutRipple(
                requested = requested,
                blocksById = blocksById
            )
        }
    }

    private fun resolveSingleDragPushLayout(
        blocksById: Map<Long, TimelineBlock>,
        draggedBlockId: Long,
        targetSlot: Int,
        targetLane: Int
    ): List<TimelineBlockPlacement> {
        val draggedBlock = blocksById[draggedBlockId] ?: return blocksById.values.map { block ->
            TimelineBlockPlacement(
                blockId = block.id,
                timeIndex = block.timeIndex,
                laneIndex = block.laneIndex,
                zOrder = block.zOrder
            )
        }
        val normalizedTargetSlot = targetSlot.coerceAtLeast(0)
        val normalizedTargetLane = targetLane.coerceAtLeast(0)
        val sourceLane = draggedBlock.laneIndex
        val isSameLaneDrag = normalizedTargetLane == sourceLane
        if (
            isSameLaneDrag &&
            normalizedTargetSlot == draggedBlock.timeIndex &&
            !hasOverlapAtCurrentPlacement(
                blocksById = blocksById,
                draggedBlockId = draggedBlockId
            )
        ) {
            return blocksById.values
                .map { block ->
                    TimelineBlockPlacement(
                        blockId = block.id,
                        timeIndex = block.timeIndex,
                        laneIndex = block.laneIndex,
                        zOrder = block.zOrder
                    )
                }
                .sortedWith(
                    compareBy<TimelineBlockPlacement> { it.timeIndex }
                        .thenBy { it.laneIndex }
                        .thenBy { it.blockId }
                )
        }
        val otherPlacements = blocksById.values
            .asSequence()
            .filter { block -> block.id != draggedBlockId }
            .map { block ->
                TimelineBlockPlacement(
                    blockId = block.id,
                    timeIndex = block.timeIndex,
                    laneIndex = block.laneIndex,
                    zOrder = block.zOrder
                )
            }
            .toList()
        if (isSameLaneDrag) {
            val preservedOtherLanes = otherPlacements
                .filter { placement -> placement.laneIndex != sourceLane }
                .map { placement -> placement.copy(laneIndex = placement.laneIndex, zOrder = placement.laneIndex) }
            val sourceLaneItems = otherPlacements
                .filter { placement -> placement.laneIndex == sourceLane }
                .sortedWith(compareBy<TimelineBlockPlacement> { it.timeIndex }.thenBy { it.blockId })
            val resolvedSourceLane = if (normalizedTargetSlot > draggedBlock.timeIndex) {
                insertDraggedBlockPreservingPassedFrames(
                    laneItems = sourceLaneItems,
                    blocksById = blocksById,
                    draggedBlockId = draggedBlockId,
                    targetSlot = normalizedTargetSlot,
                    targetLane = sourceLane
                )
            } else {
                insertDraggedBlockWithPush(
                    laneItems = sourceLaneItems,
                    blocksById = blocksById,
                    draggedBlockId = draggedBlockId,
                    targetSlot = normalizedTargetSlot,
                    targetLane = sourceLane
                )
            }
            return (preservedOtherLanes + resolvedSourceLane).sortedWith(
                compareBy<TimelineBlockPlacement> { it.timeIndex }
                    .thenBy { it.laneIndex }
                    .thenBy { it.blockId }
            )
        }
        val allLanes = buildSet {
            add(sourceLane)
            add(normalizedTargetLane)
            otherPlacements.forEach { placement -> add(placement.laneIndex) }
        }.sorted()

        val resolved = mutableListOf<TimelineBlockPlacement>()
        allLanes.forEach { lane ->
            val laneItems = otherPlacements
                .filter { placement -> placement.laneIndex == lane }
                .sortedWith(compareBy<TimelineBlockPlacement> { it.timeIndex }.thenBy { it.blockId })
            val laneAfterRemoval = laneItems.map { placement ->
                placement.copy(laneIndex = lane, zOrder = lane)
            }
            if (lane == normalizedTargetLane) {
                resolved += insertDraggedBlockWithPush(
                    laneItems = laneAfterRemoval,
                    blocksById = blocksById,
                    draggedBlockId = draggedBlockId,
                    targetSlot = normalizedTargetSlot,
                    targetLane = lane
                )
            } else {
                resolved += laneAfterRemoval
            }
        }

        return resolved.sortedWith(
            compareBy<TimelineBlockPlacement> { it.timeIndex }
                .thenBy { it.laneIndex }
                .thenBy { it.blockId }
        )
    }

    private fun insertDraggedBlockPreservingPassedFrames(
        laneItems: List<TimelineBlockPlacement>,
        blocksById: Map<Long, TimelineBlock>,
        draggedBlockId: Long,
        targetSlot: Int,
        targetLane: Int
    ): List<TimelineBlockPlacement> {
        val sortedLaneItems = laneItems.sortedWith(
            compareBy<TimelineBlockPlacement> { it.timeIndex }.thenBy { it.blockId }
        )
        val passedFrames = sortedLaneItems.filter { placement ->
            placement.timeIndex + getPlacementDuration(placement.blockId, blocksById) <= targetSlot
        }
        val passedFrameIds = passedFrames.mapTo(linkedSetOf()) { it.blockId }
        val unresolvedFrames = sortedLaneItems.filterNot { passedFrameIds.contains(it.blockId) }
        val resolved = passedFrames
            .map { placement -> placement.copy(laneIndex = targetLane, zOrder = targetLane) }
            .toMutableList()
        var cursor = passedFrames
            .maxOfOrNull { placement -> placement.timeIndex + getPlacementDuration(placement.blockId, blocksById) }
            ?: 0
        cursor = max(cursor, targetSlot)
        val draggedDuration = getPlacementDuration(draggedBlockId, blocksById)
        resolved += TimelineBlockPlacement(
            blockId = draggedBlockId,
            timeIndex = cursor,
            laneIndex = targetLane,
            zOrder = targetLane
        )
        cursor += draggedDuration

        unresolvedFrames.forEach { placement ->
            val duration = getPlacementDuration(placement.blockId, blocksById)
            val start = placement.timeIndex.coerceAtLeast(cursor)
            resolved += placement.copy(timeIndex = start, laneIndex = targetLane, zOrder = targetLane)
            cursor = start + duration
        }
        return resolved
    }

    private fun insertDraggedBlockWithPush(
        laneItems: List<TimelineBlockPlacement>,
        blocksById: Map<Long, TimelineBlock>,
        draggedBlockId: Long,
        targetSlot: Int,
        targetLane: Int
    ): List<TimelineBlockPlacement> {
        val sortedLaneItems = laneItems.sortedWith(
            compareBy<TimelineBlockPlacement> { it.timeIndex }.thenBy { it.blockId }
        )
        val leading = sortedLaneItems.takeWhile { placement ->
            placement.timeIndex + getPlacementDuration(placement.blockId, blocksById) <= targetSlot
        }
        val resolved = leading
            .map { placement -> placement.copy(laneIndex = targetLane, zOrder = targetLane) }
            .toMutableList()
        var cursor = leading
            .maxOfOrNull { placement -> placement.timeIndex + getPlacementDuration(placement.blockId, blocksById) }
            ?: 0
        cursor = max(cursor, targetSlot)
        val draggedDuration = getPlacementDuration(draggedBlockId, blocksById)
        resolved += TimelineBlockPlacement(
            blockId = draggedBlockId,
            timeIndex = cursor,
            laneIndex = targetLane,
            zOrder = targetLane
        )
        cursor += draggedDuration

        sortedLaneItems.drop(leading.size).forEach { placement ->
            val duration = getPlacementDuration(placement.blockId, blocksById)
            val start = placement.timeIndex.coerceAtLeast(cursor)
            resolved += placement.copy(timeIndex = start, laneIndex = targetLane, zOrder = targetLane)
            cursor = start + duration
        }
        return resolved
    }

    private fun hasOverlapAtCurrentPlacement(
        blocksById: Map<Long, TimelineBlock>,
        draggedBlockId: Long
    ): Boolean {
        val draggedBlock = blocksById[draggedBlockId] ?: return false
        val draggedStart = draggedBlock.timeIndex
        val draggedEnd = draggedStart + getPlacementDuration(draggedBlockId, blocksById)
        return blocksById.values.any { block ->
            if (block.id == draggedBlockId || block.laneIndex != draggedBlock.laneIndex) {
                return@any false
            }
            val blockStart = block.timeIndex
            val blockEnd = blockStart + getPlacementDuration(block.id, blocksById)
            blockStart < draggedEnd && draggedStart < blockEnd
        }
    }

    private fun resolvePreviewLayoutWithoutRipple(
        requested: List<TimelineBlockPlacement>,
        blocksById: Map<Long, TimelineBlock>
    ): List<TimelineBlockPlacement> {
        val resolved = mutableListOf<TimelineBlockPlacement>()
        val lanes = requested.map { it.laneIndex }.distinct().sorted()
        lanes.forEach { lane ->
            val laneItems = requested
                .filter { it.laneIndex == lane }
                .sortedWith(compareBy<TimelineBlockPlacement> { it.timeIndex }.thenBy { it.blockId })
            var cursor = 0
            laneItems.forEach { placement ->
                val duration = getPlacementDuration(placement.blockId, blocksById)
                val start = placement.timeIndex.coerceAtLeast(cursor)
                resolved.add(placement.copy(timeIndex = start, laneIndex = lane, zOrder = lane))
                cursor = max(cursor, start + duration)
            }
        }

        return resolved.sortedWith(compareBy<TimelineBlockPlacement> { it.timeIndex }.thenBy { it.laneIndex }.thenBy { it.blockId })
    }

    private fun resolvePreviewLayoutWithRipple(
        requested: List<TimelineBlockPlacement>,
        blocksById: Map<Long, TimelineBlock>,
        draggedBlockIds: Set<Long>
    ): List<TimelineBlockPlacement> {
        val resolved = mutableListOf<TimelineBlockPlacement>()
        val lanes = requested.map { it.laneIndex }.distinct().sorted()
        lanes.forEach { lane ->
            val laneItems = requested
                .filter { it.laneIndex == lane }
                .sortedWith(compareBy<TimelineBlockPlacement> { it.timeIndex }.thenBy { it.blockId })
            val draggedItems = laneItems.filter { draggedBlockIds.contains(it.blockId) }
            if (draggedItems.isEmpty()) {
                var cursor = 0
                laneItems.forEach { placement ->
                    val duration = getPlacementDuration(placement.blockId, blocksById)
                    val start = placement.timeIndex.coerceAtLeast(cursor)
                    resolved.add(placement.copy(timeIndex = start, laneIndex = lane, zOrder = lane))
                    cursor = max(cursor, start + duration)
                }
                return@forEach
            }

            val earliestDraggedStart = draggedItems.minOf { it.timeIndex }
            val fixedLeading = laneItems.filter { placement ->
                !draggedBlockIds.contains(placement.blockId) &&
                    placement.timeIndex + getPlacementDuration(placement.blockId, blocksById) <= earliestDraggedStart
            }
            fixedLeading.forEach { placement ->
                resolved.add(placement.copy(laneIndex = lane, zOrder = lane))
            }

            var cursor = fixedLeading
                .maxOfOrNull { it.timeIndex + getPlacementDuration(it.blockId, blocksById) }
                ?.coerceAtLeast(earliestDraggedStart)
                ?: earliestDraggedStart

            draggedItems.forEach { placement ->
                val duration = getPlacementDuration(placement.blockId, blocksById)
                val start = placement.timeIndex.coerceAtLeast(cursor)
                resolved.add(placement.copy(timeIndex = start, laneIndex = lane, zOrder = lane))
                cursor = start + duration
            }

            laneItems
                .filter { !draggedBlockIds.contains(it.blockId) && fixedLeading.none { fixed -> fixed.blockId == it.blockId } }
                .forEach { placement ->
                    val duration = getPlacementDuration(placement.blockId, blocksById)
                    val start = placement.timeIndex.coerceAtLeast(cursor)
                    resolved.add(placement.copy(timeIndex = start, laneIndex = lane, zOrder = lane))
                    cursor = start + duration
                }
        }
        return resolved.sortedWith(compareBy<TimelineBlockPlacement> { it.timeIndex }.thenBy { it.laneIndex }.thenBy { it.blockId })
    }

    fun commitResolvedLayout(
        blocks: MutableList<TimelineBlock>,
        layout: List<TimelineBlockPlacement>
    ) {
        val placements = layout.associateBy { it.blockId }
        blocks.forEach { block ->
            val placement = placements[block.id] ?: return@forEach
            block.timeIndex = placement.timeIndex
            block.laneIndex = placement.laneIndex
            block.zOrder = placement.zOrder
        }
    }

    fun slotFromContentX(contentX: Float, geometry: TimelineGeometry): Float {
        return blockSlotFromContentX(contentX, geometry)
    }

    fun blockSlotFromContentX(contentX: Float, geometry: TimelineGeometry): Float {
        return ((contentX - geometry.paddingPx) / geometry.slotWidthPx).coerceAtLeast(0f)
    }

    fun playheadSlotFromContentX(contentX: Float, geometry: TimelineGeometry): Float {
        return (((contentX - geometry.paddingPx) / geometry.slotWidthPx) - 0.5f).coerceAtLeast(0f)
    }

    fun clampSlot(slot: Float, maxSlot: Float): Float {
        return slot.coerceIn(0f, maxSlot.coerceAtLeast(0f))
    }

    fun laneFromContentY(contentY: Float, geometry: TimelineGeometry): Float {
        return ((contentY - geometry.paddingPx) / (geometry.rowHeightPx + geometry.rowSpacingPx)).coerceAtLeast(0f)
    }

    fun blockLeftPx(placement: TimelineBlockPlacement, geometry: TimelineGeometry): Float {
        return geometry.paddingPx + (placement.timeIndex * geometry.slotWidthPx)
    }

    fun blockTopPx(placement: TimelineBlockPlacement, geometry: TimelineGeometry): Float {
        return geometry.paddingPx + (placement.laneIndex * (geometry.rowHeightPx + geometry.rowSpacingPx))
    }

    fun hitTestBlock(
        placements: List<TimelineBlockPlacement>,
        blocksById: Map<Long, TimelineBlock>,
        contentX: Float,
        contentY: Float,
        geometry: TimelineGeometry
    ): TimelineBlockHit? {
        return placements
            .firstOrNull { placement ->
                val durationUnits = getPlacementDuration(placement.blockId, blocksById)
                val left = blockLeftPx(placement, geometry)
                val top = blockTopPx(placement, geometry)
                val width = durationUnits * geometry.slotWidthPx
                contentX in left..(left + width) && contentY in top..(top + geometry.rowHeightPx)
            }
            ?.let { placement ->
                val durationUnits = getPlacementDuration(placement.blockId, blocksById)
                TimelineBlockHit(
                    blockId = placement.blockId,
                    placement = placement,
                    leftPx = blockLeftPx(placement, geometry),
                    topPx = blockTopPx(placement, geometry),
                    widthPx = durationUnits * geometry.slotWidthPx,
                    heightPx = geometry.rowHeightPx
                )
            }
    }

    fun hitTestResizeGrip(
        hit: TimelineBlockHit,
        contentX: Float,
        gripWidthPx: Float,
        handleHitWidthPx: Float = gripWidthPx
    ): Boolean {
        val normalizedGripWidth = gripWidthPx.coerceAtLeast(0f)
        if (normalizedGripWidth <= 0f) return false
        val normalizedHandleHitWidth = handleHitWidthPx.coerceIn(0f, normalizedGripWidth)
        val gripLeft = hit.rightPx - normalizedGripWidth
        val handleCenterX = gripLeft + (normalizedGripWidth * 0.5f)
        val handleLeft = handleCenterX - (normalizedHandleHitWidth * 0.5f)
        val handleRight = handleCenterX + (normalizedHandleHitWidth * 0.5f)
        return contentX in handleLeft..handleRight
    }

    fun clampViewport(
        viewport: TimelineViewportState,
        contentWidthPx: Float,
        contentHeightPx: Float,
        viewportWidthPx: Float,
        viewportHeightPx: Float
    ): TimelineViewportState {
        val maxScrollX = max(0f, contentWidthPx - viewportWidthPx)
        val maxScrollY = max(0f, contentHeightPx - viewportHeightPx)
        return viewport.copy(
            scrollX = viewport.scrollX.coerceIn(0f, maxScrollX),
            scrollY = viewport.scrollY.coerceIn(0f, maxScrollY)
        )
    }

    fun centerSlotFromViewport(
        scrollX: Float,
        viewportWidthPx: Float,
        paddingPx: Float,
        slotWidthPx: Float
    ): Float {
        if (slotWidthPx <= 0f) return 0f
        val viewportCenterContentX = scrollX + (viewportWidthPx * 0.5f)
        return (((viewportCenterContentX - paddingPx) / slotWidthPx) - 0.5f).coerceAtLeast(0f)
    }

    fun slotFromViewportX(
        scrollX: Float,
        viewportX: Float,
        paddingPx: Float,
        slotWidthPx: Float
    ): Float {
        if (slotWidthPx <= 0f) return 0f
        val contentX = scrollX + viewportX
        return (((contentX - paddingPx) / slotWidthPx) - 0.5f).coerceAtLeast(0f)
    }

    fun scrollXForCenteredSlot(
        slot: Float,
        viewportWidthPx: Float,
        paddingPx: Float,
        slotWidthPx: Float
    ): Float {
        if (slotWidthPx <= 0f) return 0f
        val slotCenterContentX = paddingPx + ((slot + 0.5f) * slotWidthPx)
        return slotCenterContentX - (viewportWidthPx * 0.5f)
    }

    fun scrollXForSlotAtViewportX(
        slot: Float,
        viewportX: Float,
        paddingPx: Float,
        slotWidthPx: Float
    ): Float {
        if (slotWidthPx <= 0f) return 0f
        val slotCenterContentX = paddingPx + ((slot + 0.5f) * slotWidthPx)
        return slotCenterContentX - viewportX
    }

    fun scaleFromHorizontalGestureDelta(
        initialScale: Float,
        deltaX: Float,
        viewportWidthPx: Float,
        minScale: Float = 0.22f,
        maxScale: Float = 1f
    ): Float {
        if (viewportWidthPx <= 0f) {
            return initialScale.coerceIn(minScale, maxScale)
        }
        val normalizedDelta = (deltaX / viewportWidthPx).coerceIn(-1f, 1f)
        val scaleRange = maxScale - minScale
        return (initialScale + (normalizedDelta * scaleRange)).coerceIn(minScale, maxScale)
    }

    fun scaleHorizontallyAroundViewportFocus(
        currentScale: Float,
        requestedScale: Float,
        scrollX: Float,
        focusViewportX: Float,
        viewportWidthPx: Float,
        paddingPx: Float,
        currentSlotWidthPx: Float,
        totalColumns: Int,
        minScale: Float = 0.22f,
        maxScale: Float = 1f
    ): TimelineAnchoredHorizontalScaleResult {
        val clampedScale = requestedScale.coerceIn(minScale, maxScale)
        if (currentScale <= 0f || currentSlotWidthPx <= 0f) {
            val fallbackContentWidth = (paddingPx * 2f) + (currentSlotWidthPx * totalColumns.coerceAtLeast(0))
            return TimelineAnchoredHorizontalScaleResult(
                scale = clampedScale,
                scrollX = scrollX.coerceAtLeast(0f),
                contentWidthPx = fallbackContentWidth
            )
        }

        val scaleFactor = clampedScale / currentScale
        val newSlotWidthPx = currentSlotWidthPx * scaleFactor
        val focusSlot = slotFromViewportX(
            scrollX = scrollX,
            viewportX = focusViewportX,
            paddingPx = paddingPx,
            slotWidthPx = currentSlotWidthPx
        )
        val newContentWidthPx = (paddingPx * 2f) + (newSlotWidthPx * totalColumns.coerceAtLeast(0))
        val maxScrollX = max(0f, newContentWidthPx - viewportWidthPx)
        val newScrollX = scrollXForSlotAtViewportX(
            slot = focusSlot,
            viewportX = focusViewportX,
            paddingPx = paddingPx,
            slotWidthPx = newSlotWidthPx
        ).coerceIn(0f, maxScrollX)

        return TimelineAnchoredHorizontalScaleResult(
            scale = clampedScale,
            scrollX = newScrollX,
            contentWidthPx = newContentWidthPx
        )
    }

    fun scaleVerticallyAroundViewportFocus(
        currentScale: Float,
        requestedScale: Float,
        scrollY: Float,
        focusViewportY: Float,
        viewportHeightPx: Float,
        paddingPx: Float,
        currentRowHeightPx: Float,
        currentRowSpacingPx: Float,
        totalRows: Int,
        minScale: Float = 0.35f,
        maxScale: Float = 1f
    ): TimelineAnchoredVerticalScaleResult {
        val clampedScale = requestedScale.coerceIn(minScale, maxScale)
        if (currentScale <= 0f) {
            val fallbackContentHeight = (paddingPx * 2f) +
                (currentRowHeightPx * totalRows.coerceAtLeast(0)) +
                (currentRowSpacingPx * (totalRows - 1).coerceAtLeast(0))
            return TimelineAnchoredVerticalScaleResult(
                scale = clampedScale,
                scrollY = scrollY.coerceAtLeast(0f),
                contentHeightPx = fallbackContentHeight
            )
        }

        val scaleFactor = clampedScale / currentScale
        val newRowHeightPx = currentRowHeightPx * scaleFactor
        val newRowSpacingPx = currentRowSpacingPx * scaleFactor
        val focusContentY = scrollY + focusViewportY
        val focusRelativeY = (focusContentY - paddingPx).coerceAtLeast(0f)
        val newFocusContentY = paddingPx + (focusRelativeY * scaleFactor)
        val newContentHeightPx = (paddingPx * 2f) +
            (newRowHeightPx * totalRows.coerceAtLeast(0)) +
            (newRowSpacingPx * (totalRows - 1).coerceAtLeast(0))
        val maxScrollY = max(0f, newContentHeightPx - viewportHeightPx)
        val newScrollY = (newFocusContentY - focusViewportY).coerceIn(0f, maxScrollY)

        return TimelineAnchoredVerticalScaleResult(
            scale = clampedScale,
            scrollY = newScrollY,
            contentHeightPx = newContentHeightPx
        )
    }

    fun transformViewport(
        viewport: TimelineViewportState,
        previousCentroid: Offset,
        currentCentroid: Offset,
        zoomChange: Float,
        contentWidthPx: Float,
        contentHeightPx: Float,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        allowVerticalPan: Boolean
    ): TimelineViewportState {
        val safePreviousZoom = viewport.zoom.coerceAtLeast(0.35f)
        val clampedZoom = (safePreviousZoom * zoomChange).coerceIn(0.35f, 3.2f)
        val scaleFactor = clampedZoom / safePreviousZoom
        val focusContentX = viewport.scrollX + previousCentroid.x
        val newContentWidth = contentWidthPx * scaleFactor
        val newScrollX = (focusContentX * scaleFactor) - currentCentroid.x

        val newScrollY = if (allowVerticalPan) {
            viewport.scrollY + previousCentroid.y - currentCentroid.y
        } else {
            viewport.scrollY
        }

        return clampViewport(
            viewport = TimelineViewportState(
                scrollX = newScrollX,
                scrollY = newScrollY,
                zoom = clampedZoom
            ),
            contentWidthPx = newContentWidth,
            contentHeightPx = contentHeightPx,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx
        )
    }

    fun averageDistanceToCentroid(points: Collection<Offset>, centroid: Offset): Float {
        if (points.isEmpty()) return 0f
        return points
            .map { point -> sqrt((point.x - centroid.x).pow(2) + (point.y - centroid.y).pow(2)) }
            .average()
            .toFloat()
            .coerceAtLeast(1f)
    }

    fun hasMeaningfulZoomChange(zoomChange: Float): Boolean {
        return abs(zoomChange - 1f) > 0.0015f
    }

    fun computeAutoScrollDelta(
        pointerViewportX: Float,
        pointerViewportY: Float,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        edgeThresholdPx: Float,
        maxStepPx: Float,
        allowVertical: Boolean
    ): Offset {
        if (viewportWidthPx <= 0f || viewportHeightPx <= 0f || edgeThresholdPx <= 0f || maxStepPx <= 0f) {
            return Offset.Zero
        }

        val dx = when {
            pointerViewportX < edgeThresholdPx -> {
                val t = ((edgeThresholdPx - pointerViewportX) / edgeThresholdPx).coerceIn(0f, 1f)
                -(maxStepPx * t)
            }

            pointerViewportX > viewportWidthPx - edgeThresholdPx -> {
                val t = ((pointerViewportX - (viewportWidthPx - edgeThresholdPx)) / edgeThresholdPx).coerceIn(0f, 1f)
                maxStepPx * t
            }

            else -> 0f
        }

        val dy = if (allowVertical) {
            when {
                pointerViewportY < edgeThresholdPx -> {
                    val t = ((edgeThresholdPx - pointerViewportY) / edgeThresholdPx).coerceIn(0f, 1f)
                    -(maxStepPx * t)
                }

                pointerViewportY > viewportHeightPx - edgeThresholdPx -> {
                    val t = ((pointerViewportY - (viewportHeightPx - edgeThresholdPx)) / edgeThresholdPx).coerceIn(0f, 1f)
                    maxStepPx * t
                }

                else -> 0f
            }
        } else {
            0f
        }

        return Offset(dx, dy)
    }

    private fun getPlacementDuration(
        blockId: Long,
        blocksById: Map<Long, TimelineBlock>
    ): Int {
        val block = blocksById[blockId] ?: return 1
        val clip = block.clip
        if (clip != null) {
            val nestedBlocksById = clip.blocks.associateBy { it.id }
            val internalDuration = clip.blocks
                .maxOfOrNull { nested -> nested.timeIndex + getPlacementDuration(nested.id, nestedBlocksById) }
                ?.coerceAtLeast(1)
                ?: 1
            return (block.clipDurationUnitsOverride ?: internalDuration).coerceAtLeast(1)
        }
        return block.frame.durationMultiplier.toInt().coerceAtLeast(1)
    }
}
