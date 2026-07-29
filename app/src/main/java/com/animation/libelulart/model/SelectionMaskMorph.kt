package com.animation.libelulart.model

/**
 * Sprint5 D-27: morphological expand / contract of an ARGB selection mask.
 * Pure IntArray math (unit-testable). Alpha channel drives the mask; RGB is
 * preserved from a nearest opaque neighbor when expanding.
 */
object SelectionMaskMorph {

    /**
     * Expand (dilate) opaque region by [radius] pixels.
     * Returns a new pixel buffer of the same [width]×[height].
     */
    fun expand(
        src: IntArray,
        width: Int,
        height: Int,
        radius: Int
    ): IntArray {
        if (radius <= 0 || width <= 0 || height <= 0 || src.size < width * height) {
            return src.copyOf()
        }
        val r = radius.coerceIn(1, 64)
        val out = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val idx = y * width + x
                val center = src[idx]
                if (alpha(center) > 5) {
                    out[idx] = center
                    continue
                }
                // Find nearest opaque in disk of radius r.
                var best = 0
                var bestDist2 = Int.MAX_VALUE
                val y0 = (y - r).coerceAtLeast(0)
                val y1 = (y + r).coerceAtMost(height - 1)
                val x0 = (x - r).coerceAtLeast(0)
                val x1 = (x + r).coerceAtMost(width - 1)
                val r2 = r * r
                for (ny in y0..y1) {
                    for (nx in x0..x1) {
                        val dx = nx - x
                        val dy = ny - y
                        val d2 = dx * dx + dy * dy
                        if (d2 > r2 || d2 >= bestDist2) continue
                        val c = src[ny * width + nx]
                        if (alpha(c) > 5) {
                            best = c
                            bestDist2 = d2
                        }
                    }
                }
                out[idx] = if (bestDist2 < Int.MAX_VALUE) best else center
            }
        }
        return out
    }

    /**
     * Contract (erode) opaque region by [radius] pixels.
     * A pixel stays opaque only if every pixel in the disk is opaque.
     */
    fun contract(
        src: IntArray,
        width: Int,
        height: Int,
        radius: Int
    ): IntArray {
        if (radius <= 0 || width <= 0 || height <= 0 || src.size < width * height) {
            return src.copyOf()
        }
        val r = radius.coerceIn(1, 64)
        val out = IntArray(width * height)
        val r2 = r * r
        for (y in 0 until height) {
            for (x in 0 until width) {
                val idx = y * width + x
                val center = src[idx]
                if (alpha(center) <= 5) {
                    out[idx] = 0
                    continue
                }
                var keep = true
                val y0 = (y - r).coerceAtLeast(0)
                val y1 = (y + r).coerceAtMost(height - 1)
                val x0 = (x - r).coerceAtLeast(0)
                val x1 = (x + r).coerceAtMost(width - 1)
                // Also fail if the disk would extend outside the bitmap (border shrink).
                if (x - r < 0 || y - r < 0 || x + r >= width || y + r >= height) {
                    keep = false
                } else {
                    outer@ for (ny in y0..y1) {
                        for (nx in x0..x1) {
                            val dx = nx - x
                            val dy = ny - y
                            if (dx * dx + dy * dy > r2) continue
                            if (alpha(src[ny * width + nx]) <= 5) {
                                keep = false
                                break@outer
                            }
                        }
                    }
                }
                out[idx] = if (keep) center else 0
            }
        }
        return out
    }

    fun hasVisiblePixels(pixels: IntArray, alphaThreshold: Int = 5): Boolean {
        for (c in pixels) {
            if (alpha(c) > alphaThreshold) return true
        }
        return false
    }

    private fun alpha(c: Int): Int = (c ushr 24) and 0xFF
}
