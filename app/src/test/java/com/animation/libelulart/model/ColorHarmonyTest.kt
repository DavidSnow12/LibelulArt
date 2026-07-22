package com.animation.libelulart.model

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ColorHarmonyTest {

    private val pureRed = Color.rgb(255, 0, 0)

    @Test
    fun complementary_returnsBaseAndOppositeHue() {
        val colors = ColorHarmony.complementary(pureRed)
        assertEquals(2, colors.size)
        assertEquals(255, Color.red(colors[0]))
        assertEquals(0, Color.green(colors[0]))
        // Complementary of red is cyan-ish (hue + 180)
        val hsv = FloatArray(3)
        Color.colorToHSV(colors[1], hsv)
        assertEquals(180f, hsv[0], 1f)
    }

    @Test
    fun analogous_returnsThreeColorsAroundBase() {
        val colors = ColorHarmony.analogous(pureRed, stepDegrees = 30f)
        assertEquals(3, colors.size)
        val hues = colors.map { color ->
            val hsv = FloatArray(3)
            Color.colorToHSV(color, hsv)
            hsv[0]
        }
        // Middle should be base (~0 or ~360)
        assertTrue(hues[1] < 1f || hues[1] > 359f)
        assertEquals(330f, hues[0], 1f)
        assertEquals(30f, hues[2], 1f)
    }

    @Test
    fun triadic_returnsThreeHues120Apart() {
        val colors = ColorHarmony.triadic(pureRed)
        assertEquals(3, colors.size)
        val hues = colors.map { color ->
            val hsv = FloatArray(3)
            Color.colorToHSV(color, hsv)
            ColorHarmony.wrapHue(hsv[0])
        }.sorted()
        assertEquals(0f, hues[0], 1f)
        assertEquals(120f, hues[1], 1f)
        assertEquals(240f, hues[2], 1f)
    }

    @Test
    fun splitComplementary_returnsThreeColors() {
        val colors = ColorHarmony.splitComplementary(pureRed)
        assertEquals(3, colors.size)
    }

    @Test
    fun tetradic_returnsFourColors90Apart() {
        val colors = ColorHarmony.tetradic(pureRed)
        assertEquals(4, colors.size)
        val hues = colors.map { color ->
            val hsv = FloatArray(3)
            Color.colorToHSV(color, hsv)
            ColorHarmony.wrapHue(hsv[0])
        }.sorted()
        assertEquals(0f, hues[0], 1f)
        assertEquals(90f, hues[1], 1f)
        assertEquals(180f, hues[2], 1f)
        assertEquals(270f, hues[3], 1f)
    }

    @Test
    fun generate_dispatchesByType() {
        assertEquals(2, ColorHarmony.generate(pureRed, ColorHarmonyType.COMPLEMENTARY).size)
        assertEquals(3, ColorHarmony.generate(pureRed, ColorHarmonyType.ANALOGOUS).size)
        assertEquals(3, ColorHarmony.generate(pureRed, ColorHarmonyType.TRIADIC).size)
        assertEquals(3, ColorHarmony.generate(pureRed, ColorHarmonyType.SPLIT_COMPLEMENTARY).size)
        assertEquals(4, ColorHarmony.generate(pureRed, ColorHarmonyType.TETRADIC).size)
    }

    @Test
    fun wrapHue_normalizesNegativeAndOver360() {
        assertEquals(350f, ColorHarmony.wrapHue(-10f), 0.01f)
        assertEquals(10f, ColorHarmony.wrapHue(370f), 0.01f)
        assertEquals(0f, ColorHarmony.wrapHue(720f), 0.01f)
    }

    @Test
    fun parseGpl_readsRgbLinesAndIgnoresHeaders() {
        val gpl = """
            GIMP Palette
            Name: Test
            Columns: 4
            #
            255 0 0 Red
            0 255 0 Green
            0 0 255
            # comment
            not-a-color
        """.trimIndent()
        val colors = ColorHarmony.parseGpl(gpl)
        assertEquals(3, colors.size)
        assertEquals(255, Color.red(colors[0]))
        assertEquals(0, Color.green(colors[0]))
        assertEquals(255, Color.green(colors[1]))
        assertEquals(255, Color.blue(colors[2]))
    }

    @Test
    fun parseGpl_emptyOrInvalid_returnsEmpty() {
        assertTrue(ColorHarmony.parseGpl("").isEmpty())
        assertTrue(ColorHarmony.parseGpl("GIMP Palette\nName: x").isEmpty())
        assertTrue(ColorHarmony.parseGpl("999 999 999").isEmpty())
    }

    @Test
    fun harmonyPreservesFullAlpha() {
        val translucent = Color.argb(128, 255, 0, 0)
        val colors = ColorHarmony.complementary(translucent)
        colors.forEach { color ->
            assertEquals(255, Color.alpha(color))
        }
    }
}
