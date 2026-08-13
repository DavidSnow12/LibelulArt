package com.animation.libelulart.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StrokePathMathTest {

    @Test
    fun rdp_keepsEndpoints_andDropsCollinear() {
        val pts = listOf(
            StrokePathMath.Pt(0f, 0f),
            StrokePathMath.Pt(1f, 0f),
            StrokePathMath.Pt(2f, 0f),
            StrokePathMath.Pt(3f, 0f)
        )
        val simple = StrokePathMath.rdpSimplify(pts, epsilon = 0.1f)
        assertEquals(2, simple.size)
        assertEquals(0f, simple.first().x, 0.001f)
        assertEquals(3f, simple.last().x, 0.001f)
    }

    @Test
    fun rdp_keepsCorner() {
        val pts = listOf(
            StrokePathMath.Pt(0f, 0f),
            StrokePathMath.Pt(5f, 0f),
            StrokePathMath.Pt(5f, 5f)
        )
        val simple = StrokePathMath.rdpSimplify(pts, epsilon = 0.5f)
        assertEquals(3, simple.size)
    }

    @Test
    fun catmull_addsSamplesBetweenPoints() {
        val pts = listOf(
            StrokePathMath.Pt(0f, 0f),
            StrokePathMath.Pt(10f, 0f),
            StrokePathMath.Pt(20f, 10f)
        )
        val sampled = StrokePathMath.catmullRomSample(pts, samplesPerSegment = 3)
        assertTrue(sampled.size > pts.size)
        assertEquals(0f, sampled.first().x, 0.01f)
        assertEquals(20f, sampled.last().x, 0.01f)
    }

    @Test
    fun pullString_limitsDistance() {
        val tip = StrokePathMath.pullString(0f, 0f, 100f, 0f, maxLen = 20f)
        assertEquals(80f, tip.x, 0.1f)
        assertEquals(0f, tip.y, 0.1f)
    }

    @Test
    fun pullString_insideRadius_stays() {
        val tip = StrokePathMath.pullString(0f, 0f, 5f, 0f, maxLen = 20f)
        assertEquals(0f, tip.x, 0.001f)
    }

    @Test
    fun linearDensify_excludesStart_includesEnd() {
        val from = StrokePathMath.Pt(0f, 0f)
        val to = StrokePathMath.Pt(10f, 0f)
        val samples = StrokePathMath.linearDensify(from, to, samples = 4)
        assertEquals(4, samples.size)
        assertEquals(2.5f, samples.first().x, 0.01f)
        assertEquals(10f, samples.last().x, 0.01f)
    }

    @Test
    fun catmullSegment_endsAtP2_withoutReemittingP1() {
        val p0 = StrokePathMath.Pt(0f, 0f)
        val p1 = StrokePathMath.Pt(10f, 0f)
        val p2 = StrokePathMath.Pt(20f, 10f)
        val p3 = StrokePathMath.Pt(20f, 10f)
        val samples = StrokePathMath.catmullSegment(p0, p1, p2, p3, samples = 5)
        assertEquals(5, samples.size)
        assertEquals(20f, samples.last().x, 0.05f)
        assertEquals(10f, samples.last().y, 0.05f)
        // First sample should be past p1, not equal to p1.
        assertTrue(samples.first().x > 10f - 0.01f)
    }
}
