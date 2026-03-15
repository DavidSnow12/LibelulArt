package com.animation.libelulart.timeline

import androidx.compose.ui.geometry.Offset
import com.animation.libelulart.model.TimelineBlock
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

object TimelineLayoutEngine {

    fun resolvePreviewLayout(
        blocks: List<TimelineBlock>,
        draggedBlockId: Long,
        targetSlot: Int,
        targetLane: Int
    ): List<TimelineBlockPlacement> {
        val blocksById = blocks.associateBy { it.id }
        val requested = blocks.map { block ->
            TimelineBlockPlacement(
                blockId = block.id,
                timeIndex = if (block.id == draggedBlockId) targetSlot.coerceAtLeast(0) else block.timeIndex,
                laneIndex = if (block.id == draggedBlockId) targetLane.coerceAtLeast(0) else block.laneIndex,
                zOrder = if (block.id == draggedBlockId) targetLane.coerceAtLeast(0) else block.zOrder
            )
        }

        val resolved = mutableListOf<TimelineBlockPlacement>()
        val lanes = requested.map { it.laneIndex }.distinct().sorted()
        lanes.forEach { lane ->
            val laneItems = requested
                .filter { it.laneIndex == lane }
                .sortedWith(compareBy<TimelineBlockPlacement> { it.timeIndex }.thenBy { it.blockId })
            val dragged = laneItems.firstOrNull { it.blockId == draggedBlockId }

            if (dragged == null) {
                var cursor = 0
                laneItems.forEach { placement ->
                    val duration = getPlacementDuration(placement.blockId, blocksById)
                    val start = placement.timeIndex.coerceAtLeast(cursor)
                    resolved.add(placement.copy(timeIndex = start, laneIndex = lane, zOrder = lane))
                    cursor = start + duration
                }
                return@forEach
            }

            val beforeDragged = laneItems.filter { placement ->
                placement.blockId != draggedBlockId &&
                    placement.timeIndex + getPlacementDuration(placement.blockId, blocksById) <= dragged.timeIndex
            }
            var cursor = 0
            beforeDragged.forEach { placement ->
                val duration = getPlacementDuration(placement.blockId, blocksById)
                val start = placement.timeIndex.coerceAtLeast(cursor)
                resolved.add(placement.copy(timeIndex = start, laneIndex = lane, zOrder = lane))
                cursor = start + duration
            }

            resolved.add(dragged.copy(laneIndex = lane, zOrder = lane))
            cursor = max(cursor, dragged.timeIndex + getPlacementDuration(dragged.blockId, blocksById))

            val afterDragged = laneItems.filter { placement ->
                placement.blockId != draggedBlockId &&
                    placement.timeIndex + getPlacementDuration(placement.blockId, blocksById) > dragged.timeIndex
            }
            afterDragged.forEach { placement ->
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
            .sortedWith(compareBy<TimelineBlockPlacement> { it.laneIndex }.thenBy { it.timeIndex })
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
        gripWidthPx: Float
    ): Boolean {
        return contentX >= hit.rightPx - gripWidthPx && contentX <= hit.rightPx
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
        return blocksById[blockId]?.frame?.durationMultiplier?.roundToInt()?.coerceAtLeast(1) ?: 1
    }
}
