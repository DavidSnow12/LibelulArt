package com.animation.libelulart.render

import android.graphics.Bitmap
import android.graphics.Color
import com.animation.libelulart.ui.canvas.OnionSkinRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OnionSkinRendererTest {

    @Test
    fun createReadableMask_preservesTransparentPixelsAndBuildsReadableAlpha() {
        val source = Bitmap.createBitmap(2, 1, Bitmap.Config.ARGB_8888).apply {
            setPixel(0, 0, Color.TRANSPARENT)
            setPixel(1, 0, Color.BLACK)
        }

        val mask = OnionSkinRenderer.createReadableMask(source)

        assertEquals(Color.TRANSPARENT, mask.getPixel(0, 0))
        assertEquals(255, Color.red(mask.getPixel(1, 0)))
        assertEquals(255, Color.green(mask.getPixel(1, 0)))
        assertEquals(255, Color.blue(mask.getPixel(1, 0)))
        assertTrue(Color.alpha(mask.getPixel(1, 0)) > 0)

        source.recycle()
        mask.recycle()
    }

    @Test
    fun createReadableMask_whitePixelHasLowAlpha() {
        val source = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
            setPixel(0, 0, Color.WHITE)
        }
        val mask = OnionSkinRenderer.createReadableMask(source)
        val alpha = Color.alpha(mask.getPixel(0, 0))
        assertTrue("White pixel should have low alpha (detail≈0)", alpha in 1..120)
        source.recycle()
        mask.recycle()
    }

    @Test
    fun createReadableMask_blackPixelHasHighAlpha() {
        val source = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
            setPixel(0, 0, Color.BLACK)
        }
        val mask = OnionSkinRenderer.createReadableMask(source)
        val alpha = Color.alpha(mask.getPixel(0, 0))
        assertTrue("Black pixel should have high alpha (detail≈1)", alpha > 200)
        source.recycle()
        mask.recycle()
    }

    @Test
    fun createReadableMask_allTransparent_returnsAllTransparent() {
        val source = Bitmap.createBitmap(4, 1, Bitmap.Config.ARGB_8888).apply {
            for (x in 0 until 4) setPixel(x, 0, Color.TRANSPARENT)
        }
        val mask = OnionSkinRenderer.createReadableMask(source)
        for (x in 0 until 4) {
            assertEquals(Color.TRANSPARENT, mask.getPixel(x, 0))
        }
        source.recycle()
        mask.recycle()
    }

    @Test
    fun createReadableMask_recycledSource_returnsEmptyBitmap() {
        val source = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        source.recycle()
        val mask = OnionSkinRenderer.createReadableMask(source)
        assertEquals(2, mask.width)
        assertEquals(2, mask.height)
        mask.recycle()
    }

    @Test
    fun createReadableMask_outputIsWhiteMask() {
        val source = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
            setPixel(0, 0, Color.RED)
        }
        val mask = OnionSkinRenderer.createReadableMask(source)
        assertEquals(255, Color.red(mask.getPixel(0, 0)))
        assertEquals(255, Color.green(mask.getPixel(0, 0)))
        assertEquals(255, Color.blue(mask.getPixel(0, 0)))
        source.recycle()
        mask.recycle()
    }

    @Test
    fun createReadableMask_partiallyTransparentPixel_preservesAlphaScaled() {
        val source = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
            setPixel(0, 0, Color.argb(128, 0, 0, 0))
        }
        val mask = OnionSkinRenderer.createReadableMask(source)
        val alpha = Color.alpha(mask.getPixel(0, 0))
        assertTrue("Half-alpha black should produce mid-range alpha", alpha in 60..200)
        source.recycle()
        mask.recycle()
    }
}
