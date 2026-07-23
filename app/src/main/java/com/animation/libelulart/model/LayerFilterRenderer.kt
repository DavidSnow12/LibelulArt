package com.animation.libelulart.model

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure helpers for Fase 10 layer filters.
 *
 * Color-matrix filters (grayscale/saturation/contrast/brightness) attach to
 * a [Paint] via [ColorMatrixColorFilter] — zero intermediate bitmaps.
 * Spatial filters (pixelate/blur) process an ARGB bitmap in-place/copy.
 */
object LayerFilterRenderer {

    fun isColorMatrixFilter(type: LayerFilterType): Boolean =
        when (type) {
            LayerFilterType.NONE,
            LayerFilterType.PIXELATE,
            LayerFilterType.BLUR -> false
            LayerFilterType.GRAYSCALE,
            LayerFilterType.SATURATION,
            LayerFilterType.CONTRAST,
            LayerFilterType.BRIGHTNESS -> true
        }

    fun isSpatialFilter(type: LayerFilterType): Boolean =
        type == LayerFilterType.PIXELATE || type == LayerFilterType.BLUR

    /**
     * Builds a [ColorMatrixColorFilter] for matrix-based filters, or null
     * when the filter is inactive / spatial.
     */
    fun colorFilterFor(filter: LayerFilter): ColorMatrixColorFilter? {
        if (!filter.isActive || !isColorMatrixFilter(filter.type)) return null
        val matrix = colorMatrixFor(filter) ?: return null
        return ColorMatrixColorFilter(matrix)
    }

    fun colorMatrixFor(filter: LayerFilter): ColorMatrix? {
        if (!filter.isActive || !isColorMatrixFilter(filter.type)) return null
        return when (filter.type) {
            LayerFilterType.GRAYSCALE -> {
                ColorMatrix().apply { setSaturation(0f) }
            }
            LayerFilterType.SATURATION -> {
                // amount 0..2 → saturation multiplier
                ColorMatrix().apply { setSaturation(filter.amount.coerceIn(0f, 2f)) }
            }
            LayerFilterType.CONTRAST -> {
                val c = filter.amount.coerceIn(0f, 2f)
                // scale around 128 mid-gray
                val scale = c
                val translate = 128f * (1f - scale)
                ColorMatrix(
                    floatArrayOf(
                        scale, 0f, 0f, 0f, translate,
                        0f, scale, 0f, 0f, translate,
                        0f, 0f, scale, 0f, translate,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
            LayerFilterType.BRIGHTNESS -> {
                // amount 0..1 maps to -128..+128 additive
                val b = ((filter.amount.coerceIn(0f, 1f) - 0.5f) * 256f)
                ColorMatrix(
                    floatArrayOf(
                        1f, 0f, 0f, 0f, b,
                        0f, 1f, 0f, 0f, b,
                        0f, 0f, 1f, 0f, b,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
            else -> null
        }
    }

    /**
     * Applies a spatial filter to [source], returning a new mutable bitmap.
     * Caller owns recycling. For inactive/non-spatial filters returns a copy
     * of [source] (or [source] itself if [copyIfUnchanged] is false — not used).
     */
    fun applySpatial(source: Bitmap, filter: LayerFilter): Bitmap {
        if (!filter.isActive || !isSpatialFilter(filter.type) || source.isRecycled) {
            return source.copy(Bitmap.Config.ARGB_8888, true)
        }
        return when (filter.type) {
            LayerFilterType.PIXELATE -> pixelate(source, filter.amount)
            LayerFilterType.BLUR -> boxBlur(source, filter.amount)
            else -> source.copy(Bitmap.Config.ARGB_8888, true)
        }
    }

    /**
     * Pixelate by downscale (nearest) then upscale. amount 0→1 maps block
     * size from 1px to ~max(w,h)/8.
     */
    fun pixelate(source: Bitmap, amount: Float): Bitmap {
        val a = amount.coerceIn(0f, 1f)
        if (a < 0.02f) return source.copy(Bitmap.Config.ARGB_8888, true)
        val maxDim = max(source.width, source.height).coerceAtLeast(1)
        val block = (1 + a * (maxDim / 8f)).roundToInt().coerceIn(1, maxDim)
        val smallW = (source.width / block).coerceAtLeast(1)
        val smallH = (source.height / block).coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(source, smallW, smallH, false)
        val out = Bitmap.createScaledBitmap(small, source.width, source.height, false)
        if (small !== source && !small.isRecycled) small.recycle()
        return if (out.config == Bitmap.Config.ARGB_8888 && out.isMutable) out
        else out.copy(Bitmap.Config.ARGB_8888, true).also {
            if (out !== it && !out.isRecycled) out.recycle()
        }
    }

    /**
     * Separable box blur. amount 0→1 maps radius 0→8.
     */
    fun boxBlur(source: Bitmap, amount: Float): Bitmap {
        val a = amount.coerceIn(0f, 1f)
        val radius = (a * 8f).roundToInt().coerceIn(0, 12)
        if (radius <= 0) return source.copy(Bitmap.Config.ARGB_8888, true)
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val temp = IntArray(w * h)
        horizontalBoxBlur(pixels, temp, w, h, radius)
        verticalBoxBlur(temp, pixels, w, h, radius)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun horizontalBoxBlur(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val diam = radius * 2 + 1
        for (y in 0 until h) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            var aSum = 0
            val row = y * w
            // prime window
            for (i in -radius..radius) {
                val x = i.coerceIn(0, w - 1)
                val c = src[row + x]
                aSum += (c ushr 24) and 0xFF
                rSum += (c ushr 16) and 0xFF
                gSum += (c ushr 8) and 0xFF
                bSum += c and 0xFF
            }
            for (x in 0 until w) {
                dst[row + x] =
                    ((aSum / diam) shl 24) or
                        ((rSum / diam) shl 16) or
                        ((gSum / diam) shl 8) or
                        (bSum / diam)
                val leave = (x - radius).coerceIn(0, w - 1)
                val enter = (x + radius + 1).coerceIn(0, w - 1)
                val cLeave = src[row + leave]
                val cEnter = src[row + enter]
                aSum += ((cEnter ushr 24) and 0xFF) - ((cLeave ushr 24) and 0xFF)
                rSum += ((cEnter ushr 16) and 0xFF) - ((cLeave ushr 16) and 0xFF)
                gSum += ((cEnter ushr 8) and 0xFF) - ((cLeave ushr 8) and 0xFF)
                bSum += (cEnter and 0xFF) - (cLeave and 0xFF)
            }
        }
    }

    private fun verticalBoxBlur(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val diam = radius * 2 + 1
        for (x in 0 until w) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            var aSum = 0
            for (i in -radius..radius) {
                val y = i.coerceIn(0, h - 1)
                val c = src[y * w + x]
                aSum += (c ushr 24) and 0xFF
                rSum += (c ushr 16) and 0xFF
                gSum += (c ushr 8) and 0xFF
                bSum += c and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] =
                    ((aSum / diam) shl 24) or
                        ((rSum / diam) shl 16) or
                        ((gSum / diam) shl 8) or
                        (bSum / diam)
                val leave = (y - radius).coerceIn(0, h - 1)
                val enter = (y + radius + 1).coerceIn(0, h - 1)
                val cLeave = src[leave * w + x]
                val cEnter = src[enter * w + x]
                aSum += ((cEnter ushr 24) and 0xFF) - ((cLeave ushr 24) and 0xFF)
                rSum += ((cEnter ushr 16) and 0xFF) - ((cLeave ushr 16) and 0xFF)
                gSum += ((cEnter ushr 8) and 0xFF) - ((cLeave ushr 8) and 0xFF)
                bSum += (cEnter and 0xFF) - (cLeave and 0xFF)
            }
        }
    }

    /**
     * Draws [source] onto [canvas] at (0,0) with [filter] applied.
     * Uses ColorFilter when possible; otherwise spatial-processes a copy.
     */
    fun drawFiltered(
        canvas: Canvas,
        source: Bitmap,
        filter: LayerFilter,
        paint: Paint
    ) {
        if (!filter.isActive) {
            canvas.drawBitmap(source, 0f, 0f, paint)
            return
        }
        if (isColorMatrixFilter(filter.type)) {
            val saved = paint.colorFilter
            paint.colorFilter = colorFilterFor(filter)
            canvas.drawBitmap(source, 0f, 0f, paint)
            paint.colorFilter = saved
            return
        }
        val processed = applySpatial(source, filter)
        try {
            canvas.drawBitmap(processed, 0f, 0f, paint)
        } finally {
            if (processed !== source && !processed.isRecycled) processed.recycle()
        }
    }
}
