package com.animation.libelulart.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushDynamicsTest {

    @Test
    fun bezierUnit_endpoints() {
        assertEquals(0f, DynamicsCurve.evaluateBezierUnit(0f, 0.5f, 0.5f), 0.01f)
        assertEquals(1f, DynamicsCurve.evaluateBezierUnit(1f, 0.5f, 0.5f), 0.01f)
    }

    @Test
    fun bezierUnit_midControlAtHalfIsNearLinear() {
        val mid = DynamicsCurve.evaluateBezierUnit(0.5f, 0.5f, 0.5f)
        assertEquals(0.5f, mid, 0.05f)
    }

    @Test
    fun bezierUnit_highControlBoostsMid() {
        val low = DynamicsCurve.evaluateBezierUnit(0.5f, 0.3f, 0.2f)
        val high = DynamicsCurve.evaluateBezierUnit(0.5f, 0.3f, 0.8f)
        assertTrue("high Y control should lift mid value ($high > $low)", high > low)
    }

    @Test
    fun dynamicsCurve_evaluateDelegates() {
        val curve = DynamicsCurve(0.4f, 0.7f)
        assertEquals(curve.evaluate(0.25f), DynamicsCurve.evaluateBezierUnit(0.25f, 0.4f, 0.7f), 0.001f)
    }

    @Test
    fun stampJitter_sizeScale_identityWhenZero() {
        assertEquals(1f, StampJitter.sizeScale(0f, 0.3f), 0.001f)
        assertEquals(1f, StampJitter.sizeScale(0f, 0.9f), 0.001f)
    }

    @Test
    fun stampJitter_sizeScale_extremes() {
        val low = StampJitter.sizeScale(1f, 0f)
        val high = StampJitter.sizeScale(1f, 1f)
        assertTrue("low should be < 1 ($low)", low < 1f)
        assertTrue("high should be > 1 ($high)", high > 1f)
        assertEquals(0.15f, StampJitter.sizeScale(1f, 0f).coerceAtLeast(0.15f), 0.001f)
    }

    @Test
    fun stampJitter_angleOffset_zeroWhenDisabled() {
        assertEquals(0f, StampJitter.angleOffsetRad(0f, 0.2f), 0.001f)
    }

    @Test
    fun stampJitter_angleOffset_fullRangeNearPi() {
        val neg = StampJitter.angleOffsetRad(1f, 0f)
        val pos = StampJitter.angleOffsetRad(1f, 1f)
        assertTrue(neg < 0f)
        assertTrue(pos > 0f)
        assertEquals(Math.PI.toFloat(), pos, 0.01f)
        assertEquals(-Math.PI.toFloat(), neg, 0.01f)
    }

    @Test
    fun stampJitter_scatter_zeroWhenAmountZero() {
        val (x, y) = StampJitter.scatterOffset(0f, 1f, 20f, 0.9f, 0.1f)
        assertEquals(0f, x, 0.001f)
        assertEquals(0f, y, 0.001f)
    }

    @Test
    fun stampJitter_scatter_offsetsAwayFromCenter() {
        val (x, y) = StampJitter.scatterOffset(1f, 1f, 20f, 1f, 0f)
        assertTrue("x should be positive ($x)", x > 0f)
        assertTrue("y should be negative ($y)", y < 0f)
    }

    @Test
    fun stampJitter_hsv_hueShiftsAtFull() {
        val mid = StampJitter.jitterHsv(100f, 0.5f, 0.5f, 1f, 0f, 0f, 1f, 0.5f, 0.5f)
        // rHue=1 → +180°
        assertEquals(280f, mid[0], 0.5f)
    }

    @Test
    fun stampJitter_hsv_satLumClamped() {
        val out = StampJitter.jitterHsv(0f, 0.5f, 0.5f, 0f, 1f, 1f, 0.5f, 1f, 0f)
        assertEquals(1f, out[1], 0.001f)
        assertEquals(0f, out[2], 0.001f)
    }

    @Test
    fun stampJitter_countClamped() {
        assertEquals(1, StampJitter.clampStampCount(0))
        assertEquals(8, StampJitter.clampStampCount(99))
        assertEquals(3, StampJitter.clampStampCount(3))
    }
}
