package com.animation.libelulart.data.brush

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.util.LinkedHashMap

class BrushTextureReferenceLoader(context: Context) {

    private val appContext = context.applicationContext

    // BUG-BR.5: cap the texture cache. Previously `cache` was an unbounded
    // mutableMapOf — every distinct texture reference (factory assets, every
    // imported file, plus any failed/transient path) was retained forever
    // until clear() was called manually, which it never is during a session.
    // Each texture is up to 256×256 ARGB_8888 = ~256KB, so a long session
    // importing dozens of textures could grow the cache to tens of MB.
    // The cap is access-ordered (LRU-eviction): entries touched during
    // drawing are promoted, the least-recently-used texture is dropped when
    // the limit is exceeded. 24 entries ≈ 6 MB worst case, plenty for the
    // active set (1 factory tip per preset preview × ~10 presets in view
    // + a handful of imported textures the user just applied).
    private val cache: MutableMap<String, Bitmap> = object :
        LinkedHashMap<String, Bitmap>(MAX_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Bitmap>): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    fun load(reference: String): Bitmap? = synchronized(cache) {
        val cached = cache[reference]
        if (cached != null && !cached.isRecycled) {
            return cached
        }
        // Drop any recycled entry that the BitmapShader owner invalidated
        // between loads (the DrawingView never recycles loader-owned bitmaps
        // today, but be defensive — a future change could).
        if (cached != null && cached.isRecycled) {
            cache.remove(reference)
        }

        val bitmap = when {
            reference.startsWith(ASSET_PREFIX) -> {
                val assetPath = reference.removePrefix(ASSET_PREFIX)
                runCatching {
                    appContext.assets.open(assetPath).use { input ->
                        BitmapFactory.decodeStream(
                            input,
                            null,
                            BitmapFactory.Options().apply {
                                inPreferredConfig = Bitmap.Config.ARGB_8888
                                // BUG-BR.12: inMutable=true lets the framework
                                // reuse the same bitmap when a BitmapShader
                                // applies a Matrix (no implicit copy per
                                // drawTextureStamp). Safe because we never
                                // mutate the pixel data through this cache.
                                inMutable = true
                            }
                        )
                    }
                }.getOrNull()
            }

            else -> {
                val file = File(reference)
                if (!file.exists()) {
                    null
                } else {
                    BitmapFactory.decodeFile(
                        reference,
                        BitmapFactory.Options().apply {
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                            inMutable = true
                        }
                    )
                }
            }
        } ?: return null

        cache[reference] = bitmap
        return bitmap
    }

    fun clear() = synchronized(cache) {
        cache.entries.removeAll { it.value.isRecycled }
    }

    companion object {
        const val ASSET_PREFIX = "asset://"
        // 24 entries × ~256KB ≈ 6 MB worst-case RAM.
        internal const val MAX_CACHE_ENTRIES = 24
    }
}
