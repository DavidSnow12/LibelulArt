package com.animation.libelulart.timeline

import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.model.durationUnits
import kotlin.math.max
import kotlin.math.min

object TimelineRangeSelection {

    fun selectIntersectingBlockIds(
        blocks: List<TimelineBlock>,
        rangeStartSlot: Int,
        rangeEndSlot: Int
    ): Set<Long> {
        val normalizedStart = min(rangeStartSlot, rangeEndSlot).coerceAtLeast(0)
        val normalizedEnd = max(rangeStartSlot, rangeEndSlot).coerceAtLeast(normalizedStart)
        return blocks
            .filter { block ->
                val blockStart = block.timeIndex.coerceAtLeast(0)
                val blockDuration = block.durationUnits()
                val blockEnd = blockStart + blockDuration - 1
                blockStart <= normalizedEnd && blockEnd >= normalizedStart
            }
            .map { it.id }
            .toSet()
    }
}
