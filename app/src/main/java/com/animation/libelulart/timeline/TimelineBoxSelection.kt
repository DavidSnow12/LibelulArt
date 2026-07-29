package com.animation.libelulart.timeline

import com.animation.libelulart.model.TimelineBlock
import kotlin.math.max
import kotlin.math.min

/**
 * Sprint2 T-11: marquee box selection modes.
 * - [INTERSECT]: any overlap with the marquee ("touched") — default.
 * - [CONTAIN]: block fully inside the marquee ("enclosed").
 */
enum class TimelineBoxSelectionMode {
    INTERSECT,
    CONTAIN
}

object TimelineBoxSelection {

    fun selectIntersectingBlockIds(
        blocks: List<TimelineBlock>,
        slotStart: Float,
        slotEnd: Float,
        laneStart: Float,
        laneEnd: Float
    ): Set<Long> = selectBlockIds(
        blocks = blocks,
        slotStart = slotStart,
        slotEnd = slotEnd,
        laneStart = laneStart,
        laneEnd = laneEnd,
        mode = TimelineBoxSelectionMode.INTERSECT
    )

    fun selectBlockIds(
        blocks: List<TimelineBlock>,
        slotStart: Float,
        slotEnd: Float,
        laneStart: Float,
        laneEnd: Float,
        mode: TimelineBoxSelectionMode = TimelineBoxSelectionMode.INTERSECT
    ): Set<Long> {
        val left = min(slotStart, slotEnd).coerceAtLeast(0f)
        val right = max(slotStart, slotEnd).coerceAtLeast(left)
        val top = min(laneStart, laneEnd).coerceAtLeast(0f)
        val bottom = max(laneStart, laneEnd).coerceAtLeast(top)

        return blocks
            .filter { block ->
                val blockLeft = block.timeIndex.toFloat().coerceAtLeast(0f)
                val blockRight = blockLeft + block.frame.durationMultiplier.toInt().coerceAtLeast(1)
                val blockTop = block.laneIndex.toFloat().coerceAtLeast(0f)
                val blockBottom = blockTop + 1f

                when (mode) {
                    TimelineBoxSelectionMode.INTERSECT ->
                        left <= blockRight &&
                            right >= blockLeft &&
                            top <= blockBottom &&
                            bottom >= blockTop
                    TimelineBoxSelectionMode.CONTAIN ->
                        left <= blockLeft &&
                            right >= blockRight &&
                            top <= blockTop &&
                            bottom >= blockBottom
                }
            }
            .map { it.id }
            .toSet()
    }
}
