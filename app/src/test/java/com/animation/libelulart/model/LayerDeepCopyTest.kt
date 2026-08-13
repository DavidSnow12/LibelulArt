package com.animation.libelulart.model

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LayerDeepCopyTest {

    @Test
    fun layer_deepCopy_copiesBitmapIndependently() {
        val original = Layer(
            name = "Test",
            bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply {
                eraseColor(0xFFFF0000.toInt())
            }
        )
        val copy = original.deepCopy()

        assertNotNull(copy.bitmap)
        assertNotEquals(original.bitmap, copy.bitmap)

        copy.bitmap?.eraseColor(0xFF0000FF.toInt())
        assertEquals(0xFFFF0000.toInt(), original.bitmap?.getPixel(0, 0))
        assertEquals(0xFF0000FF.toInt(), copy.bitmap?.getPixel(0, 0))

        original.bitmap?.recycle()
        copy.bitmap?.recycle()
    }

    @Test
    fun layer_deepCopy_copiesRasterIndependently() {
        val original = Layer(
            name = "Test",
            raster = TiledLayerRaster(16, 16)
        )
        original.raster?.drawBitmapAt(
            bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFFFFFFF.toInt()) },
            left = 0f,
            top = 0f,
            paint = null
        )

        val copy = original.deepCopy()

        assertNotNull(copy.raster)
        assertNotEquals(original.raster, copy.raster)
        assertFalse(copy.raster?.isEmpty() == true)
        assertFalse(original.raster?.isEmpty() == true)
    }

    @Test
    fun layer_deepCopy_preservesMetadata() {
        val original = Layer(
            name = "Brush",
            opacity = 0.5f,
            isVisible = false,
            isLocked = true,
            isAlphaLocked = true,
            blendMode = LayerBlendMode.MULTIPLY,
            parentGroupId = 42L,
            isGroupFolder = false,
            isGroupExpanded = true
        )
        val copy = original.deepCopy()
        assertEquals("Brush", copy.name)
        assertEquals(0.5f, copy.opacity, 0.001f)
        assertFalse(copy.isVisible)
        assertTrue(copy.isLocked)
        assertTrue(copy.isAlphaLocked)
        assertEquals(LayerBlendMode.MULTIPLY, copy.blendMode)
        assertEquals(42L, copy.parentGroupId)
    }

    @Test
    fun scene_deepCopy_isolatesRastersFromLaterEdits() {
        val original = Scene(
            name = "Live",
            blocks = mutableListOf(
                TimelineBlock(
                    name = "A",
                    frame = Frame(
                        layers = mutableListOf(
                            Layer(name = "Ink", raster = TiledLayerRaster(16, 16))
                        )
                    )
                )
            )
        )
        val red = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            eraseColor(0xFFFF0000.toInt())
        }
        original.blocks.first().frame.layers.first().raster?.setTileBitmap(0, 0, red)

        val frozen = original.deepCopy()
        val green = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            eraseColor(0xFF00FF00.toInt())
        }
        original.blocks.first().frame.layers.first().raster?.setTileBitmap(0, 0, green)

        var frozenColor = 0
        frozen.blocks.first().frame.layers.first().raster?.forEachTile { _, bitmap ->
            frozenColor = bitmap.getPixel(0, 0)
        }
        assertEquals(0xFFFF0000.toInt(), frozenColor)
    }

    @Test
    fun layer_deepCopy_copiesStrokesListIndependently() {
        val original = Layer(name = "Test")
        original.strokes.add(DrawStroke(path = android.graphics.Path(), paint = android.graphics.Paint()))
        val copy = original.deepCopy()
        assertEquals(1, copy.strokes.size)
        copy.strokes.clear()
        assertEquals(1, original.strokes.size)
    }

    @Test
    fun layer_deepCopy_recycledBitmap_returnsNullBitmap() {
        val bmp = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        val original = Layer(name = "Test", bitmap = bmp)
        bmp.recycle()
        val copy = original.deepCopy()
        assertTrue(copy.bitmap == null || copy.bitmap?.isRecycled == true)
    }

    @Test
    fun frame_deepCopy_copiesAllLayersIndependently() {
        val layer1 = Layer(name = "L1", bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF00FF00.toInt()) })
        val layer2 = Layer(name = "L2")
        val frame = Frame(layers = mutableListOf(layer1, layer2))
        val copy = frame.deepCopy()

        assertEquals(2, copy.layers.size)
        assertEquals("L1", copy.layers[0].name)
        assertEquals("L2", copy.layers[1].name)
        assertNotEquals(layer1.bitmap, copy.layers[0].bitmap)

        copy.layers[0].bitmap?.eraseColor(0xFF0000FF.toInt())
        assertEquals(0xFF00FF00.toInt(), layer1.bitmap?.getPixel(0, 0))

        layer1.bitmap?.recycle()
        copy.layers[0].bitmap?.recycle()
    }

    @Test
    fun frame_deepCopy_preservesActiveLayerId() {
        val layer = Layer(name = "Active")
        val frame = Frame(layers = mutableListOf(layer), activeLayerId = layer.id)
        val copy = frame.deepCopy()
        assertEquals(layer.id, copy.activeLayerId)
    }

    @Test
    fun frame_deepCopy_preservesDurationFields() {
        val frame = Frame(durationMs = 250L, durationMultiplier = 2f)
        val copy = frame.deepCopy()
        assertEquals(250L, copy.durationMs)
        assertEquals(2f, copy.durationMultiplier, 0.001f)
    }
}
