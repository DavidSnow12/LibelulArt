package com.animation.libelulart.model

import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * D-32: path smoothing / simplification helpers (unit-testable).
 */
object StrokePathMath {

    data class Pt(val x: Float, val y: Float)

    /**
     * Sample a Catmull-Rom spline through [points] (open curve).
     * [samplesPerSegment] ≥ 1 intermediate samples between each pair.
     */
    fun catmullRomSample(points: List<Pt>, samplesPerSegment: Int = 4): List<Pt> {
        if (points.size < 2) return points
        if (points.size == 2) return points
        val n = samplesPerSegment.coerceIn(1, 16)
        val out = ArrayList<Pt>(points.size * n)
        out.add(points.first())
        for (i in 0 until points.lastIndex) {
            val p0 = points[if (i == 0) 0 else i - 1]
            val p1 = points[i]
            val p2 = points[i + 1]
            val p3 = points[if (i + 2 <= points.lastIndex) i + 2 else i + 1]
            for (s in 1..n) {
                val t = s / (n + 1f)
                out.add(catmullPoint(p0, p1, p2, p3, t))
            }
            out.add(p2)
        }
        return out
    }

    fun catmullPoint(p0: Pt, p1: Pt, p2: Pt, p3: Pt, t: Float): Pt {
        val t2 = t * t
        val t3 = t2 * t
        val x = 0.5f * (
            (2f * p1.x) +
                (-p0.x + p2.x) * t +
                (2f * p0.x - 5f * p1.x + 4f * p2.x - p3.x) * t2 +
                (-p0.x + 3f * p1.x - 3f * p2.x + p3.x) * t3
            )
        val y = 0.5f * (
            (2f * p1.y) +
                (-p0.y + p2.y) * t +
                (2f * p0.y - 5f * p1.y + 4f * p2.y - p3.y) * t2 +
                (-p0.y + 3f * p1.y - 3f * p2.y + p3.y) * t3
            )
        return Pt(x, y)
    }

    /**
     * Samples only the open segment p1→p2 (excludes p1, includes p2).
     * Safe for live stroke densify: does not re-emit earlier polyline vertices.
     */
    fun catmullSegment(
        p0: Pt,
        p1: Pt,
        p2: Pt,
        p3: Pt,
        samples: Int
    ): List<Pt> {
        val n = samples.coerceIn(1, 48)
        if (n == 1) return listOf(p2)
        val out = ArrayList<Pt>(n)
        for (s in 1..n) {
            val t = s / n.toFloat()
            out.add(catmullPoint(p0, p1, p2, p3, t))
        }
        return out
    }

    /**
     * Linear densify from [from] to [to] (excludes [from], includes [to]).
     */
    fun linearDensify(from: Pt, to: Pt, samples: Int): List<Pt> {
        val n = samples.coerceIn(1, 48)
        if (n == 1) return listOf(to)
        val out = ArrayList<Pt>(n)
        for (s in 1..n) {
            val t = s / n.toFloat()
            out.add(Pt(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t))
        }
        return out
    }

    /**
     * Ramer–Douglas–Peucker polyline simplification.
     * [epsilon] in the same units as point coordinates.
     */
    fun rdpSimplify(points: List<Pt>, epsilon: Float): List<Pt> {
        if (points.size < 3 || epsilon <= 0f) return points
        val keep = BooleanArray(points.size)
        keep[0] = true
        keep[points.lastIndex] = true
        rdpRecurse(points, 0, points.lastIndex, epsilon, keep)
        val out = ArrayList<Pt>(points.size)
        for (i in points.indices) if (keep[i]) out.add(points[i])
        return out
    }

    private fun rdpRecurse(
        points: List<Pt>,
        start: Int,
        end: Int,
        epsilon: Float,
        keep: BooleanArray
    ) {
        if (end <= start + 1) return
        var maxDist = 0f
        var maxIdx = start
        val a = points[start]
        val b = points[end]
        for (i in start + 1 until end) {
            val d = perpDist(points[i], a, b)
            if (d > maxDist) {
                maxDist = d
                maxIdx = i
            }
        }
        if (maxDist > epsilon) {
            keep[maxIdx] = true
            rdpRecurse(points, start, maxIdx, epsilon, keep)
            rdpRecurse(points, maxIdx, end, epsilon, keep)
        }
    }

    private fun perpDist(p: Pt, a: Pt, b: Pt): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len2 = dx * dx + dy * dy
        if (len2 < 1e-8f) return hypot(p.x - a.x, p.y - a.y)
        val t = ((p.x - a.x) * dx + (p.y - a.y) * dy) / len2
        val projX = a.x + t * dx
        val projY = a.y + t * dy
        return hypot(p.x - projX, p.y - projY)
    }

    /**
     * D-35: pull-string constraint — keep tip within [maxLen] of raw pointer.
     */
    fun pullString(
        tipX: Float,
        tipY: Float,
        rawX: Float,
        rawY: Float,
        maxLen: Float
    ): Pt {
        if (maxLen <= 0f) return Pt(rawX, rawY)
        val dx = rawX - tipX
        val dy = rawY - tipY
        val dist = sqrt(dx * dx + dy * dy)
        if (dist <= maxLen || dist < 1e-4f) return Pt(tipX, tipY)
        val scale = (dist - maxLen) / dist
        return Pt(tipX + dx * scale, tipY + dy * scale)
    }
}
