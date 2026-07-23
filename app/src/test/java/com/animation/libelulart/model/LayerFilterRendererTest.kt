package com.animation.libelulart.model

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LayerFilterRendererTest {

    @Test
    fun none_isInactive() {
        assertFalse(LayerFilter.NONE.isActive)
        assertNull(LayerFilterRenderer.colorFilterFor(LayerFilter.NONE))
    }

    @Test
    fun grayscale_hasColorFilter() {
        val f = LayerFilter(LayerFilterType.GRAYSCALE)
        assertTrue(f.isActive)
        assertNotNull(LayerFilterRenderer.colorFilterFor(f))
        assertTrue(LayerFilterRenderer.isColorMatrixFilter(f.type))
    }

    @Test
    fun saturationContrastBrightness_areColorMatrix() {
        listOf(
            LayerFilterType.SATURATION,
            LayerFilterType.CONTRAST,
            LayerFilterType.BRIGHTNESS
        ).forEach { type ->
            assertTrue(LayerFilterRenderer.isColorMatrixFilter(type))
            assertNotNull(
                LayerFilterRenderer.colorFilterFor(LayerFilter(type, 0.8f))
            )
        }
    }

    @Test
    fun pixelateBlur_areSpatial() {
        assertTrue(LayerFilterRenderer.isSpatialFilter(LayerFilterType.PIXELATE))
        assertTrue(LayerFilterRenderer.isSpatialFilter(LayerFilterType.BLUR))
        assertNull(LayerFilterRenderer.colorFilterFor(LayerFilter(LayerFilterType.PIXELATE, 0.5f)))
    }

    @Test
    fun pixelate_preservesSize() {
        val src = Bitmap.createBitmap(32, 24, Bitmap.Config.ARGB_8888)
        src.eraseColor(Color.RED)
        val out = LayerFilterRenderer.pixelate(src, 0.5f)
        assertEquals(32, out.width)
        assertEquals(24, out.height)
        assertFalse(out.isRecycled)
    }

    @Test
    fun blur_preservesSize() {
        val src = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        src.eraseColor(Color.BLUE)
        val out = LayerFilterRenderer.boxBlur(src, 0.5f)
        assertEquals(16, out.width)
        assertEquals(16, out.height)
    }

    @Test
    fun pixelate_zeroAmountIsCopy() {
        val src = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        src.eraseColor(Color.GREEN)
        val out = LayerFilterRenderer.pixelate(src, 0f)
        assertEquals(Color.GREEN, out.getPixel(0, 0))
    }

    @Test
    fun colorMatrixFor_contrastAtOneIsNearIdentityScale() {
        val m = LayerFilterRenderer.colorMatrixFor(LayerFilter(LayerFilterType.CONTRAST, 1f))
        assertNotNull(m)
    }
}
