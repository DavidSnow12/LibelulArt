package com.animation.libelulart.timeline

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Sprint2 T-2: shared magnetic snapping for timeline edits
 * (blocks, camera keys, markers, audio edges, playhead, range brackets).
 */
object TimelineSnapEngine {

    data class SnapCandidate(
        val slot: Int,
        val label: String = "",
        val priority: Int = 0
    )

    data class SnapResult(
        val slot: Int,
        val snapped: Boolean,
        val guideSlot: Int? = null,
        val label: String = ""
    )

    /**
     * Snap [rawSlot] (float, may be mid-frame) to the nearest candidate within
     * [thresholdSlots]. Higher [SnapCandidate.priority] wins ties within the
     * same distance band.
     */
    fun snapSlot(
        rawSlot: Float,
        candidates: Collection<SnapCandidate>,
        thresholdSlots: Float = 0.45f,
        minSlot: Int = 0,
        maxSlot: Int = Int.MAX_VALUE
    ): SnapResult {
        val clampedRaw = rawSlot.coerceIn(minSlot.toFloat(), maxSlot.toFloat().coerceAtLeast(minSlot.toFloat()))
        if (candidates.isEmpty() || thresholdSlots <= 0f) {
            return SnapResult(slot = clampedRaw.roundToInt().coerceIn(minSlot, maxSlot), snapped = false)
        }
        var best: SnapCandidate? = null
        var bestDist = Float.MAX_VALUE
        candidates.forEach { candidate ->
            val slot = candidate.slot.coerceIn(minSlot, maxSlot)
            val dist = abs(clampedRaw - slot)
            if (dist > thresholdSlots) return@forEach
            val better = when {
                best == null -> true
                dist < bestDist - 1e-4f -> true
                abs(dist - bestDist) <= 1e-4f && candidate.priority > (best?.priority ?: Int.MIN_VALUE) -> true
                else -> false
            }
            if (better) {
                best = candidate.copy(slot = slot)
                bestDist = dist
            }
        }
        val match = best
        return if (match != null) {
            SnapResult(slot = match.slot, snapped = true, guideSlot = match.slot, label = match.label)
        } else {
            SnapResult(slot = clampedRaw.roundToInt().coerceIn(minSlot, maxSlot), snapped = false)
        }
    }

    /**
     * Build common snap targets for a scene timeline edit.
     *
     * @param includePlayhead when true, adds the current playhead as a magnet.
     */
    fun buildCandidates(
        blockEdges: Iterable<Int> = emptyList(),
        markerSlots: Iterable<Int> = emptyList(),
        cameraSlots: Iterable<Int> = emptyList(),
        audioEdges: Iterable<Int> = emptyList(),
        playheadSlot: Int? = null,
        rangeSlots: Iterable<Int> = emptyList(),
        excludeSlots: Set<Int> = emptySet()
    ): List<SnapCandidate> {
        val out = ArrayList<SnapCandidate>(64)
        fun addAll(slots: Iterable<Int>, label: String, priority: Int) {
            slots.forEach { slot ->
                if (slot !in excludeSlots) {
                    out.add(SnapCandidate(slot = slot, label = label, priority = priority))
                }
            }
        }
        addAll(blockEdges, "block", priority = 10)
        addAll(markerSlots, "marker", priority = 30)
        addAll(cameraSlots, "camera", priority = 25)
        addAll(audioEdges, "audio", priority = 20)
        addAll(rangeSlots, "range", priority = 15)
        playheadSlot?.let { slot ->
            if (slot !in excludeSlots) {
                out.add(SnapCandidate(slot = slot, label = "playhead", priority = 40))
            }
        }
        return out
    }

    /**
     * Nearest free integer slot for camera keys: prefers [desired], else walks
     * outward. Returns null if no free slot exists in [minSlot]..[maxSlot].
     */
    fun nearestFreeSlot(
        desired: Int,
        occupied: Set<Int>,
        minSlot: Int = 0,
        maxSlot: Int
    ): Int? {
        val start = desired.coerceIn(minSlot, maxSlot)
        if (start !in occupied) return start
        var radius = 1
        val span = (maxSlot - minSlot).coerceAtLeast(0)
        while (radius <= span) {
            val left = start - radius
            if (left >= minSlot && left !in occupied) return left
            val right = start + radius
            if (right <= maxSlot && right !in occupied) return right
            radius++
        }
        return null
    }
}
