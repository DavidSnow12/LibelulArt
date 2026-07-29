package com.animation.libelulart.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionMaskMorphTest {

    @Test
    fun expand_growsSinglePixel() {
        // 5×5 with center opaque white
        val w = 5
        val h = 5
        val src = IntArray(w * h)
        src[2 * w + 2] = 0xFFFFFFFF.toInt()
        val out = SelectionMaskMorph.expand(src, w, h, radius = 1)
        // Center + 4-neighbors (disk) should be opaque
        assertTrue(alpha(out[2 * w + 2]) > 5)
        assertTrue(alpha(out[2 * w + 1]) > 5)
        assertTrue(alpha(out[2 * w + 3]) > 5)
        assertTrue(alpha(out[1 * w + 2]) > 5)
        assertTrue(alpha(out[3 * w + 2]) > 5)
        // Corner of 5×5 far away still empty
        assertEquals(0, alpha(out[0]))
    }

    @Test
    fun contract_shrinksBlock() {
        // 5×5 full white → contract 1 → only center-ish remains
        val w = 5
        val h = 5
        val src = IntArray(w * h) { 0xFFFFFFFF.toInt() }
        val out = SelectionMaskMorph.contract(src, w, h, radius = 1)
        // Border pixels gone
        assertEquals(0, alpha(out[0]))
        assertEquals(0, alpha(out[w - 1]))
        // Interior (2,2) should survive (disk fits inside)
        assertTrue(alpha(out[2 * w + 2]) > 5)
    }

    @Test
    fun contract_canClearSmallBlob() {
        // Single opaque pixel cannot survive radius-1 erosion (border rule).
        val w = 3
        val h = 3
        val src = IntArray(w * h)
        src[4] = 0xFFFFFFFF.toInt()
        val out = SelectionMaskMorph.contract(src, w, h, radius = 1)
        assertFalse(SelectionMaskMorph.hasVisiblePixels(out))
    }

    @Test
    fun expand_zeroRadius_isCopy() {
        val src = intArrayOf(0, 0xFFFF0000.toInt(), 0)
        val out = SelectionMaskMorph.expand(src, 3, 1, radius = 0)
        assertEquals(src.toList(), out.toList())
    }

    private fun alpha(c: Int): Int = (c ushr 24) and 0xFF
}
