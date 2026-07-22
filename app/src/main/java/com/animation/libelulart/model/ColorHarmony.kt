package com.animation.libelulart.model

import android.graphics.Color

/**
 * Pure HSV harmony generators for the brush color picker (Fase 11).
 *
 * All helpers take an ARGB [Int] and return ARGB ints with full alpha.
 * Hue wraps in [0, 360); saturation/value are clamped to [0, 1].
 */
enum class ColorHarmonyType {
    COMPLEMENTARY,
    ANALOGOUS,
    TRIADIC,
    SPLIT_COMPLEMENTARY,
    TETRADIC
}

object ColorHarmony {

    fun complementary(color: Int): List<Int> {
        val hsv = hsvOf(color)
        return listOf(
            colorWithFullAlpha(color),
            hsvToColor(wrapHue(hsv[0] + 180f), hsv[1], hsv[2])
        )
    }

    fun analogous(color: Int, stepDegrees: Float = 30f): List<Int> {
        val hsv = hsvOf(color)
        val step = stepDegrees.coerceIn(5f, 60f)
        return listOf(
            hsvToColor(wrapHue(hsv[0] - step), hsv[1], hsv[2]),
            colorWithFullAlpha(color),
            hsvToColor(wrapHue(hsv[0] + step), hsv[1], hsv[2])
        )
    }

    fun triadic(color: Int): List<Int> {
        val hsv = hsvOf(color)
        return listOf(
            colorWithFullAlpha(color),
            hsvToColor(wrapHue(hsv[0] + 120f), hsv[1], hsv[2]),
            hsvToColor(wrapHue(hsv[0] + 240f), hsv[1], hsv[2])
        )
    }

    fun splitComplementary(color: Int, splitDegrees: Float = 30f): List<Int> {
        val hsv = hsvOf(color)
        val split = splitDegrees.coerceIn(10f, 60f)
        val complement = wrapHue(hsv[0] + 180f)
        return listOf(
            colorWithFullAlpha(color),
            hsvToColor(wrapHue(complement - split), hsv[1], hsv[2]),
            hsvToColor(wrapHue(complement + split), hsv[1], hsv[2])
        )
    }

    fun tetradic(color: Int): List<Int> {
        val hsv = hsvOf(color)
        return listOf(
            colorWithFullAlpha(color),
            hsvToColor(wrapHue(hsv[0] + 90f), hsv[1], hsv[2]),
            hsvToColor(wrapHue(hsv[0] + 180f), hsv[1], hsv[2]),
            hsvToColor(wrapHue(hsv[0] + 270f), hsv[1], hsv[2])
        )
    }

    fun generate(color: Int, type: ColorHarmonyType): List<Int> {
        return when (type) {
            ColorHarmonyType.COMPLEMENTARY -> complementary(color)
            ColorHarmonyType.ANALOGOUS -> analogous(color)
            ColorHarmonyType.TRIADIC -> triadic(color)
            ColorHarmonyType.SPLIT_COMPLEMENTARY -> splitComplementary(color)
            ColorHarmonyType.TETRADIC -> tetradic(color)
        }
    }

    /**
     * Parses a GIMP Palette (`.gpl`) text body into ARGB colors.
     * Ignores headers, comments (`#`), and blank lines. Accepts lines of
     * the form `R G B` or `R G B Name...` with R/G/B in 0–255.
     */
    fun parseGpl(text: String): List<Int> {
        val colors = ArrayList<Int>()
        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("GIMP") ||
                line.startsWith("Name:") || line.startsWith("Columns:") ||
                line.startsWith("Channels:")
            ) {
                return@forEach
            }
            val parts = line.split(Regex("\\s+"))
            if (parts.size < 3) return@forEach
            val r = parts[0].toIntOrNull() ?: return@forEach
            val g = parts[1].toIntOrNull() ?: return@forEach
            val b = parts[2].toIntOrNull() ?: return@forEach
            if (r !in 0..255 || g !in 0..255 || b !in 0..255) return@forEach
            colors += Color.argb(255, r, g, b)
        }
        return colors
    }

    internal fun wrapHue(hue: Float): Float {
        var h = hue % 360f
        if (h < 0f) h += 360f
        return h
    }

    private fun hsvOf(color: Int): FloatArray {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        return hsv
    }

    private fun hsvToColor(hue: Float, saturation: Float, value: Float): Int {
        return Color.HSVToColor(
            floatArrayOf(
                wrapHue(hue),
                saturation.coerceIn(0f, 1f),
                value.coerceIn(0f, 1f)
            )
        )
    }

    private fun colorWithFullAlpha(color: Int): Int {
        return Color.argb(
            255,
            Color.red(color),
            Color.green(color),
            Color.blue(color)
        )
    }
}
