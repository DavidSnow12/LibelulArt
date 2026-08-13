package com.animation.libelulart.ui

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LayerThumbnailCacheTest {

    @Test
    fun preview_reusesEntryForSameGenerationAndEvictsRemovedLayers() {
        val cache = LayerThumbnailCache(maxEntries = 8)
        val source = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
        }
        val first = cache.preview(layerId = 1L, source = source, targetWidth = 4, targetHeight = 4)
        val second = cache.preview(layerId = 1L, source = source, targetWidth = 4, targetHeight = 4)
        assertNotNull(first)
        assertTrue(first === second)
        assertEquals(1, cache.size())

        cache.retain(setOf(99L))
        assertEquals(0, cache.size())
        source.recycle()
    }

    @Test
    fun preview_doesNotWrapLiveSource_recycleSourceKeepsPreview() {
        val cache = LayerThumbnailCache()
        val source = Bitmap.createBitmap(6, 6, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
        }
        val preview = cache.preview(layerId = 7L, source = source, targetWidth = 3, targetHeight = 3)
        assertNotNull(preview)
        source.recycle()
        val again = cache.preview(layerId = 7L, source = source, targetWidth = 3, targetHeight = 3)
        assertTrue(preview === again)
        cache.clear()
    }

    @Test
    fun preview_capsEntries() {
        val cache = LayerThumbnailCache(maxEntries = 2)
        repeat(4) { index ->
            val source = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
            cache.preview(layerId = index.toLong(), source = source, targetWidth = 2, targetHeight = 2)
            source.recycle()
        }
        assertTrue(cache.size() <= 2)
        cache.clear()
    }
}
