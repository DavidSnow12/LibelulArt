package com.animation.libelulart.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorSampleTest {

    @Test
    fun clampSampleSize_snapsToSupported() {
        assertEquals(1, ColorSample.clampSampleSize(0))
        assertEquals(1, ColorSample.clampSampleSize(1))
        assertEquals(3, ColorSample.clampSampleSize(2))
        assertEquals(5, ColorSample.clampSampleSize(6))
        assertEquals(11, ColorSample.clampSampleSize(20))
    }

    @Test
    fun averageArgb_singlePixel() {
        val red = 0xFFFF0000.toInt()
        assertEquals(red, ColorSample.averageArgb(intArrayOf(red)))
    }

    @Test
    fun averageArgb_averagesOpaque() {
        val a = 0xFFFF0000.toInt() // red
        val b = 0xFF0000FF.toInt() // blue
        val out = ColorSample.averageArgb(intArrayOf(a, b))
        // (255,0,0) + (0,0,255) / 2 → (127, 0, 127)
        assertEquals(0xFF, (out ushr 24) and 0xFF)
        assertEquals(127, (out ushr 16) and 0xFF)
        assertEquals(0, (out ushr 8) and 0xFF)
        assertEquals(127, out and 0xFF)
    }

    @Test
    fun averageArgb_ignoresTransparent_usesFallbackWhenEmpty() {
        val transparent = 0x00FFFFFF
        val fallback = 0xFF112233.toInt()
        assertEquals(
            fallback,
            ColorSample.averageArgb(intArrayOf(transparent), fallback = fallback)
        )
    }

    @Test
    fun averageArgbCenterWeighted_prefersCenter() {
        // 3×3: edges blue, center red → result should lean red
        val blue = 0xFF0000FF.toInt()
        val red = 0xFFFF0000.toInt()
        val pixels = IntArray(9) { blue }
        pixels[4] = red
        val avg = ColorSample.averageArgb(pixels)
        val weighted = ColorSample.averageArgbCenterWeighted(pixels, size = 3, centerWeight = 5)
        val avgR = (avg ushr 16) and 0xFF
        val wR = (weighted ushr 16) and 0xFF
        assert(wR > avgR) { "center-weighted red ($wR) should exceed plain avg ($avgR)" }
    }
}
