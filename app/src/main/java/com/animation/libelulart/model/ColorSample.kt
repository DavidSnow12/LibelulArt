package com.animation.libelulart.model

/**
 * Sprint5 D-25: multi-pixel color sampling helpers (unit-testable, no Android deps).
 *
 * Colors are packed ARGB ints (same layout as [android.graphics.Color]).
 */
object ColorSample {

    /** Allowed square kernel sizes for the eyedropper. */
    val SAMPLE_SIZES: IntArray = intArrayOf(1, 3, 5, 11)

    fun clampSampleSize(size: Int): Int {
        if (size <= 1) return 1
        // Snap to nearest supported size; on a tie, prefer the larger kernel.
        return SAMPLE_SIZES.minWith(
            compareBy<Int> { kotlin.math.abs(it - size) }.thenByDescending { it }
        )
    }

    /**
     * Average opaque pixels in [pixels] (length = size×size, row-major).
     * Pixels with alpha ≤ [alphaThreshold] are ignored.
     * If none are opaque, returns [fallback].
     */
    fun averageArgb(
        pixels: IntArray,
        alphaThreshold: Int = 5,
        fallback: Int = 0xFF000000.toInt()
    ): Int {
        if (pixels.isEmpty()) return fallback
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var sumA = 0L
        var count = 0
        for (c in pixels) {
            val a = (c ushr 24) and 0xFF
            if (a <= alphaThreshold) continue
            sumA += a
            sumR += (c ushr 16) and 0xFF
            sumG += (c ushr 8) and 0xFF
            sumB += c and 0xFF
            count++
        }
        if (count == 0) return fallback
        val a = (sumA / count).toInt().coerceIn(0, 255)
        val r = (sumR / count).toInt().coerceIn(0, 255)
        val g = (sumG / count).toInt().coerceIn(0, 255)
        val b = (sumB / count).toInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * Center-weighted average: center pixel weight = [centerWeight], others 1.
     * Falls back to unweighted [averageArgb] when no opaque samples.
     */
    fun averageArgbCenterWeighted(
        pixels: IntArray,
        size: Int,
        centerWeight: Int = 3,
        alphaThreshold: Int = 5,
        fallback: Int = 0xFF000000.toInt()
    ): Int {
        if (size <= 1 || pixels.size < size * size) {
            return averageArgb(pixels, alphaThreshold, fallback)
        }
        val center = size / 2
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var sumA = 0L
        var weightSum = 0L
        for (y in 0 until size) {
            for (x in 0 until size) {
                val c = pixels[y * size + x]
                val a = (c ushr 24) and 0xFF
                if (a <= alphaThreshold) continue
                val w = if (x == center && y == center) centerWeight.coerceAtLeast(1) else 1
                sumA += a * w
                sumR += ((c ushr 16) and 0xFF) * w
                sumG += ((c ushr 8) and 0xFF) * w
                sumB += (c and 0xFF) * w
                weightSum += w
            }
        }
        if (weightSum == 0L) return fallback
        val a = (sumA / weightSum).toInt().coerceIn(0, 255)
        val r = (sumR / weightSum).toInt().coerceIn(0, 255)
        val g = (sumG / weightSum).toInt().coerceIn(0, 255)
        val b = (sumB / weightSum).toInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}
