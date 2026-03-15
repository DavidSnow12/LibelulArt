package com.animation.libelulart.ui.preview

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * Small in-memory LRU cache for low-res previews.
 * Key should include the frame/layer id and a content/version discriminator.
 */
object PreviewBitmapCache {

    private const val MAX_ENTRIES = 120

    private val imageCache = object : LruCache<String, ImageBitmap>(MAX_ENTRIES) {}

    fun get(key: String): ImageBitmap? = imageCache.get(key)

    fun putBitmap(key: String, bitmap: Bitmap): ImageBitmap {
        val image = bitmap.asImageBitmap()
        imageCache.put(key, image)
        return image
    }

    fun remove(key: String) {
        imageCache.remove(key)
    }

    fun clear() {
        imageCache.evictAll()
    }
}