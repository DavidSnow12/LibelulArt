package com.animation.libelulart.timeline

import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.model.durationUnits
import kotlin.math.max
import kotlin.math.min

object TimelineBoxSelection {

    fun selectIntersectingBlockIds(
        blocks: List<TimelineBlock>,
        slotStart: Float,
        slotEnd: Float,
        laneStart: Float,
        laneEnd: Float
    ): Set<Long> {
        val left = min(slotStart, slotEnd).coerceAtLeast(0f)
        val right = max(slotStart, slotEnd).coerceAtLeast(left)
        val top = min(laneStart, laneEnd).coerceAtLeast(0f)
        val bottom = max(laneStart, laneEnd).coerceAtLeast(top)

        return blocks
            .filter { block ->
                val blockLeft = block.timeIndex.toFloat().coerceAtLeast(0f)
                val blockRight = blockLeft + block.durationUnits()
                val blockTop = block.laneIndex.toFloat().coerceAtLeast(0f)
                val blockBottom = blockTop + 1f

                left <= blockRight &&
                    right >= blockLeft &&
                    top <= blockBottom &&
                    bottom >= blockTop
            }
            .map { it.id }
            .toSet()
    }
}
