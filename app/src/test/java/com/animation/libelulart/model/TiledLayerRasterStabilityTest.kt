package com.animation.libelulart.model

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TiledLayerRasterStabilityTest {

    @Test
    fun setTileBitmap_recyclesPreviousTile() {
        val raster = TiledLayerRaster(16, 16, tileSize = 16)
        val first = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
        }
        val second = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
        }
        raster.setTileBitmap(0, 0, first)
        raster.setTileBitmap(0, 0, second)

        assertTrue(first.isRecycled)
        assertFalse(second.isRecycled)

        var seen = 0
        raster.forEachTile { _, bitmap ->
            seen++
            assertEquals(Color.BLUE, bitmap.getPixel(0, 0))
        }
        assertEquals(1, seen)
        raster.recycle()
    }

    @Test
    fun deepCopy_skipsRecycledTilesAndKeepsIndependence() {
        val raster = TiledLayerRaster(16, 16, tileSize = 16)
        val tile = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.GREEN)
        }
        raster.setTileBitmap(0, 0, tile)

        val copy = raster.deepCopy()
        assertFalse(copy.isEmpty())

        var originalColor = 0
        var copyColor = 0
        raster.forEachTile { _, bitmap -> originalColor = bitmap.getPixel(0, 0) }
        copy.forEachTile { _, bitmap -> copyColor = bitmap.getPixel(0, 0) }
        assertEquals(Color.GREEN, originalColor)
        assertEquals(Color.GREEN, copyColor)
        assertTrue(originalColor != 0)

        raster.recycle()
        var copyStillValid = false
        copy.forEachTile { _, bitmap ->
            copyStillValid = !bitmap.isRecycled && bitmap.getPixel(0, 0) == Color.GREEN
        }
        assertTrue(copyStillValid)
        copy.recycle()
    }

    @Test
    fun constructor_coercesNonPositiveDimensions() {
        val raster = TiledLayerRaster(0, -3, tileSize = 0)
        assertEquals(1, raster.width)
        assertEquals(1, raster.height)
        assertEquals(1, raster.tileSize)
        assertNotNull(raster.snapshot(android.graphics.Rect(0, 0, 1, 1)))
        raster.recycle()
    }
}
