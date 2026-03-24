package com.animation.libelulart.ui.preview

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CompletableDeferred

/**
 * Small in-memory LRU cache for low-res previews.
 * Key should include the frame/layer id and a content/version discriminator.
 */
object PreviewBitmapCache {

    private const val MAX_ENTRIES = 120

    private val imageCache = object : LruCache<String, ImageBitmap>(MAX_ENTRIES) {}
    private val cacheLock = Any()
    private val inflightLoads = mutableMapOf<String, CompletableDeferred<ImageBitmap?>>()

    fun get(key: String): ImageBitmap? = synchronized(cacheLock) {
        imageCache.get(key)
    }

    fun putBitmap(key: String, bitmap: Bitmap): ImageBitmap {
        val image = bitmap.asImageBitmap()
        synchronized(cacheLock) {
            imageCache.put(key, image)
        }
        return image
    }

    fun remove(key: String) {
        synchronized(cacheLock) {
            imageCache.remove(key)
            inflightLoads.remove(key)?.complete(null)
        }
    }

    fun clear() {
        synchronized(cacheLock) {
            imageCache.evictAll()
            inflightLoads.values.forEach { deferred ->
                if (!deferred.isCompleted) {
                    deferred.complete(null)
                }
            }
            inflightLoads.clear()
        }
    }

    suspend fun getOrLoad(
        key: String,
        loader: suspend () -> Bitmap?
    ): ImageBitmap? {
        get(key)?.let { return it }

        val deferred: CompletableDeferred<ImageBitmap?>
        val shouldLoad: Boolean
        synchronized(cacheLock) {
            imageCache.get(key)?.let { return it }
            val existing = inflightLoads[key]
            if (existing != null) {
                deferred = existing
                shouldLoad = false
            } else {
                deferred = CompletableDeferred()
                inflightLoads[key] = deferred
                shouldLoad = true
            }
        }

        if (!shouldLoad) {
            return deferred.await()
        }

        return try {
            val loadedBitmap = loader()
            val image = loadedBitmap?.let { putBitmap(key, it) }
            deferred.complete(image)
            image
        } catch (t: Throwable) {
            deferred.complete(null)
            throw t
        } finally {
            synchronized(cacheLock) {
                if (inflightLoads[key] === deferred) {
                    inflightLoads.remove(key)
                }
            }
        }
    }
}
