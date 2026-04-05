package com.animation.libelulart.export

import android.graphics.Bitmap
import android.util.LruCache
import com.animation.libelulart.model.TiledLayerRaster

internal enum class ClipRenderOutputMode {
    STAGE_BITMAP,
    WORKSPACE_RASTER
}

internal data class ClipSourceCacheKey(
    val projectKey: String,
    val sourceSignature: String,
    val localFrameIndex: Int,
    val sourceWidth: Int,
    val sourceHeight: Int
)

internal data class ClipRenderCacheKey(
    val projectKey: String,
    val sourceSignature: String,
    val transformSignature: String,
    val localFrameIndex: Int,
    val outputMode: ClipRenderOutputMode,
    val outputWidth: Int,
    val outputHeight: Int
)

internal data class SceneFrameStageCacheKey(
    val projectKey: String,
    val sceneId: Long,
    val frameSignature: String,
    val outputWidth: Int,
    val outputHeight: Int
)

object ClipRenderCache {

    private const val MAX_SOURCE_BITMAP_ENTRIES = 64
    private const val MAX_STAGE_BITMAP_ENTRIES = 64
    private const val MAX_WORKSPACE_RASTER_ENTRIES = 32
    private const val MAX_SCENE_STAGE_BITMAP_ENTRIES = 12

    private val cacheLock = Any()
    private val sourceBitmapCache = object : LruCache<ClipSourceCacheKey, Bitmap>(MAX_SOURCE_BITMAP_ENTRIES) {
        override fun entryRemoved(
            evicted: Boolean,
            key: ClipSourceCacheKey,
            oldValue: Bitmap,
            newValue: Bitmap?
        ) {
            if (evicted || newValue !== oldValue) {
                recycleBitmap(oldValue)
            }
        }
    }
    private val stageBitmapCache = object : LruCache<ClipRenderCacheKey, Bitmap>(MAX_STAGE_BITMAP_ENTRIES) {
        override fun entryRemoved(
            evicted: Boolean,
            key: ClipRenderCacheKey,
            oldValue: Bitmap,
            newValue: Bitmap?
        ) {
            if (evicted || newValue !== oldValue) {
                recycleBitmap(oldValue)
            }
        }
    }
    private val sceneStageBitmapCache =
        object : LruCache<SceneFrameStageCacheKey, Bitmap>(MAX_SCENE_STAGE_BITMAP_ENTRIES) {
            override fun entryRemoved(
                evicted: Boolean,
                key: SceneFrameStageCacheKey,
                oldValue: Bitmap,
                newValue: Bitmap?
            ) {
                if (evicted || newValue !== oldValue) {
                    recycleBitmap(oldValue)
                }
            }
        }
    private val workspaceRasterCache =
        LinkedHashMap<ClipRenderCacheKey, TiledLayerRaster>(16, 0.75f, true)

    fun clear() {
        synchronized(cacheLock) {
            sourceBitmapCache.evictAll()
            stageBitmapCache.evictAll()
            sceneStageBitmapCache.evictAll()
            workspaceRasterCache.values.forEach(TiledLayerRaster::recycle)
            workspaceRasterCache.clear()
        }
    }

    internal fun getOrRenderClipSourceBitmap(
        key: ClipSourceCacheKey,
        renderer: () -> Bitmap?
    ): Bitmap? {
        var cachedBitmap: Bitmap? = null
        synchronized(cacheLock) {
            cachedBitmap = sourceBitmapCache.get(key)
        }
        cachedBitmap?.let { return it }

        val rendered = renderer() ?: return null

        var stableBitmap: Bitmap? = null
        synchronized(cacheLock) {
            stableBitmap = sourceBitmapCache.get(key)
            if (stableBitmap == null) {
                sourceBitmapCache.put(key, rendered)
                stableBitmap = rendered
            }
        }
        if (stableBitmap !== rendered) {
            recycleBitmap(rendered)
        }
        return stableBitmap
    }

    internal fun getOrRenderClipStageBitmap(
        key: ClipRenderCacheKey,
        renderer: () -> Bitmap?
    ): Bitmap? {
        var cachedBitmap: Bitmap? = null
        synchronized(cacheLock) {
            cachedBitmap = stageBitmapCache.get(key)
        }
        cachedBitmap?.let { return it }

        val rendered = renderer() ?: return null

        var stableBitmap: Bitmap? = null
        synchronized(cacheLock) {
            stableBitmap = stageBitmapCache.get(key)
            if (stableBitmap == null) {
                stageBitmapCache.put(key, rendered)
                stableBitmap = rendered
            }
        }
        if (stableBitmap !== rendered) {
            recycleBitmap(rendered)
        }
        return stableBitmap
    }

    internal fun getOrRenderSceneFrameStageBitmap(
        key: SceneFrameStageCacheKey,
        renderer: () -> Bitmap?
    ): Bitmap? {
        var cachedBitmap: Bitmap? = null
        synchronized(cacheLock) {
            cachedBitmap = sceneStageBitmapCache.get(key)
        }
        cachedBitmap?.let { return it }

        val rendered = renderer() ?: return null

        var stableBitmap: Bitmap? = null
        synchronized(cacheLock) {
            stableBitmap = sceneStageBitmapCache.get(key)
            if (stableBitmap == null) {
                sceneStageBitmapCache.put(key, rendered)
                stableBitmap = rendered
            }
        }
        if (stableBitmap !== rendered) {
            recycleBitmap(rendered)
        }
        return stableBitmap
    }

    internal fun getOrRenderClipWorkspaceRaster(
        key: ClipRenderCacheKey,
        renderer: () -> TiledLayerRaster?
    ): TiledLayerRaster? {
        var cachedRaster: TiledLayerRaster? = null
        synchronized(cacheLock) {
            cachedRaster = workspaceRasterCache[key]
            if (cachedRaster?.isEmpty() == true) {
                workspaceRasterCache.remove(key)
                cachedRaster = null
            }
        }
        cachedRaster?.let { return it }

        val rendered = renderer() ?: return null
        if (rendered.isEmpty()) {
            rendered.recycle()
            return null
        }

        var stableRaster: TiledLayerRaster? = null
        synchronized(cacheLock) {
            stableRaster = workspaceRasterCache[key]
            if (stableRaster?.isEmpty() == true) {
                workspaceRasterCache.remove(key)
                stableRaster = null
            }
            if (stableRaster == null) {
                workspaceRasterCache[key] = rendered
                trimWorkspaceRasterCacheLocked()
                stableRaster = rendered
            }
        }
        if (stableRaster !== rendered) {
            rendered.recycle()
        }
        return stableRaster
    }

    internal fun containsStageBitmap(key: ClipRenderCacheKey): Boolean = synchronized(cacheLock) {
        stageBitmapCache.get(key) != null
    }

    internal fun containsSceneFrameStageBitmap(key: SceneFrameStageCacheKey): Boolean = synchronized(cacheLock) {
        sceneStageBitmapCache.get(key) != null
    }

    internal fun containsSourceBitmap(key: ClipSourceCacheKey): Boolean = synchronized(cacheLock) {
        sourceBitmapCache.get(key) != null
    }

    internal fun containsWorkspaceRaster(key: ClipRenderCacheKey): Boolean = synchronized(cacheLock) {
        workspaceRasterCache[key]?.isEmpty() == false
    }

    internal fun sourceBitmapEntryCount(): Int = synchronized(cacheLock) {
        sourceBitmapCache.size()
    }

    internal fun stageBitmapEntryCount(): Int = synchronized(cacheLock) {
        stageBitmapCache.size()
    }

    internal fun sceneFrameStageBitmapEntryCount(): Int = synchronized(cacheLock) {
        sceneStageBitmapCache.size()
    }

    internal fun workspaceRasterEntryCount(): Int = synchronized(cacheLock) {
        workspaceRasterCache.size
    }

    internal fun putWorkspaceRasterForTesting(
        key: ClipRenderCacheKey,
        raster: TiledLayerRaster
    ) {
        synchronized(cacheLock) {
            workspaceRasterCache.put(key, raster)?.recycle()
            trimWorkspaceRasterCacheLocked()
        }
    }

    internal fun putSourceBitmapForTesting(
        key: ClipSourceCacheKey,
        bitmap: Bitmap
    ) {
        synchronized(cacheLock) {
            sourceBitmapCache.put(key, bitmap)
        }
    }

    internal fun putStageBitmapForTesting(
        key: ClipRenderCacheKey,
        bitmap: Bitmap
    ) {
        synchronized(cacheLock) {
            stageBitmapCache.put(key, bitmap)
        }
    }

    internal fun putSceneFrameStageBitmapForTesting(
        key: SceneFrameStageCacheKey,
        bitmap: Bitmap
    ) {
        synchronized(cacheLock) {
            sceneStageBitmapCache.put(key, bitmap)
        }
    }

    private fun trimWorkspaceRasterCacheLocked() {
        while (workspaceRasterCache.size > MAX_WORKSPACE_RASTER_ENTRIES) {
            val eldestKey = workspaceRasterCache.entries.firstOrNull()?.key ?: break
            workspaceRasterCache.remove(eldestKey)?.recycle()
        }
    }

    private fun recycleBitmap(bitmap: Bitmap?) {
        if (bitmap != null && !bitmap.isRecycled) {
            bitmap.recycle()
        }
    }

}
