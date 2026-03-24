package com.animation.libelulart.ui.canvas

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.roundToInt

/**
 * Utility for rendering onion skin masks with readable line preservation.
 */
object OnionSkinRenderer {

    /**
     * Creates a white mask whose alpha preserves the source structure.
     * Color and global opacity are applied later in the view for real-time updates.
     */
    fun createReadableMask(source: Bitmap): Bitmap {
        if (source.isRecycled) {
            return Bitmap.createBitmap(
                source.width.coerceAtLeast(1),
                source.height.coerceAtLeast(1),
                Bitmap.Config.ARGB_8888
            )
        }

        val width = source.width.coerceAtLeast(1)
        val height = source.height.coerceAtLeast(1)
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)

        for (index in pixels.indices) {
            val src = pixels[index]
            val srcAlpha = Color.alpha(src)
            if (srcAlpha == 0) {
                pixels[index] = Color.TRANSPARENT
                continue
            }

            val red = Color.red(src) / 255f
            val green = Color.green(src) / 255f
            val blue = Color.blue(src) / 255f

            val luminance = (0.2126f * red + 0.7152f * green + 0.0722f * blue).coerceIn(0f, 1f)
            val detail = (1f - luminance).coerceIn(0f, 1f)
            val alphaStrength = (0.46f + detail * 0.54f).coerceIn(0f, 1f)
            val outAlpha = ((srcAlpha / 255f) * alphaStrength).coerceIn(0f, 1f)

            pixels[index] = Color.argb(
                (outAlpha * 255f).roundToInt(),
                255,
                255,
                255
            )
        }

        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        result.setPixels(pixels, 0, width, 0, 0, width, height)
        return result
    }
}
