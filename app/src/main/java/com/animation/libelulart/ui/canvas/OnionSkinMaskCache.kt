package com.animation.libelulart.ui.canvas

import android.graphics.Bitmap
import com.animation.libelulart.viewmodel.AnimationViewModel

/**
 * 19.6: Onion-skin mask LRU cache, extracted from [DrawingCanvas].
 *
 * The cache de-duplicates the alpha masks computed by OnionSkinRenderer
 * because neighboring frames in the timeline often share the same
 * visual content (idle frames, looping cycles). Storing the pre-baked
 * mask alongside the [OnionSkinMaskLease] lets the canvas layer quickly
 * acquire + release mask bitmaps without re-running the renderer at 60fps.
 *
 * The cache is bounded to [MAX_ENTRIES] and trims least-recently-used
 * entries via refcount-tracking so concurrent paint cycles can hold a
 * lease while a peer still references the bitmap.
 */

/** Multi-field key identifying a cached onion-skin alpha mask. */
internal data class OnionSkinMaskCacheKey(
    val projectKey: String,
    val frameIndex: Int,
    val frameSignature: String,
    val width: Int,
    val height: Int
)

/** Lightweight wrapper around the actual cached bitmap + reference count. */
internal data class OnionSkinMaskCacheEntry(
    val bitmap: Bitmap,
    var refCount: Int
)

/** Caller-side handle for a borrowed bitmap; release via [OnionSkinMaskCache.release]. */
internal data class OnionSkinMaskLease(
    val key: OnionSkinMaskCacheKey,
    val bitmap: Bitmap
)

/** A pair of leases (previous + next) describing one onion-skin pass. */
internal data class OnionSkinMaskBundle(
    val previous: List<OnionSkinMaskLease> = emptyList(),
    val next: List<OnionSkinMaskLease> = emptyList()
)

/** Stable signature describing cached bundle tokens for cache invalidation. */
internal data class OnionSkinMaskBundleSignature(
    val previousTokens: List<String> = emptyList(),
    val nextTokens: List<String> = emptyList()
)

/** Request payload for resolving a fresh onion-skin mask. */
internal data class OnionSkinMaskRequest(
    val frameIndex: Int,
    val frameSignature: AnimationViewModel.SceneFrameVisualSignature
)

/** Compose-side mutable holder to keep a single bundle + signature alive across recompositions. */
internal class OnionSkinMaskLeaseHolder(
    var bundle: OnionSkinMaskBundle = OnionSkinMaskBundle(),
    var signature: OnionSkinMaskBundleSignature? = null
)

/**
 * Bounded LRU cache of onion-skin alpha masks. Thread-safe via
 * `@Synchronized` because [obtainOnionSkinMaskLease] from DrawingCanvas
 * can run concurrently with [pruneToProject] on autosave workers.
 */
internal object OnionSkinMaskCache {
    private const val MAX_ENTRIES = 20
    private val cache = LinkedHashMap<OnionSkinMaskCacheKey, OnionSkinMaskCacheEntry>(MAX_ENTRIES, 0.75f, true)

    @Synchronized
    fun acquire(key: OnionSkinMaskCacheKey): OnionSkinMaskLease? {
        val entry = cache[key] ?: return null
        if (entry.bitmap.isRecycled) {
            cache.remove(key)
            return null
        }
        entry.refCount += 1
        return OnionSkinMaskLease(key = key, bitmap = entry.bitmap)
    }

    @Synchronized
    fun putAndAcquire(key: OnionSkinMaskCacheKey, bitmap: Bitmap): OnionSkinMaskLease {
        val existing = cache[key]
        if (existing != null && !existing.bitmap.isRecycled) {
            existing.refCount += 1
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
            return OnionSkinMaskLease(key = key, bitmap = existing.bitmap)
        }

        val entry = OnionSkinMaskCacheEntry(bitmap = bitmap, refCount = 1)
        cache[key] = entry
        trimLocked()
        return OnionSkinMaskLease(key = key, bitmap = bitmap)
    }

    @Synchronized
    fun release(lease: OnionSkinMaskLease) {
        val entry = cache[lease.key]
        if (entry != null && entry.bitmap === lease.bitmap) {
            entry.refCount = (entry.refCount - 1).coerceAtLeast(0)
            trimLocked()
            return
        }
        if (!lease.bitmap.isRecycled) {
            lease.bitmap.recycle()
        }
    }

    @Synchronized
    fun pruneToProject(
        projectKey: String,
        width: Int,
        height: Int
    ) {
        val iterator = cache.entries.iterator()
        while (iterator.hasNext()) {
            val (key, entry) = iterator.next()
            val sameSignature =
                key.projectKey == projectKey &&
                    key.width == width &&
                    key.height == height
            if (sameSignature || entry.refCount > 0) continue
            if (!entry.bitmap.isRecycled) {
                entry.bitmap.recycle()
            }
            iterator.remove()
        }
        trimLocked()
    }

    @Synchronized
    fun clear() {
        val iterator = cache.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next().value
            if (entry.refCount > 0) continue
            if (!entry.bitmap.isRecycled) {
                entry.bitmap.recycle()
            }
            iterator.remove()
        }
    }

    @Synchronized
    fun discardAll() {
        cache.values.forEach { entry ->
            if (!entry.bitmap.isRecycled) {
                entry.bitmap.recycle()
            }
        }
        cache.clear()
    }

    private fun trimLocked() {
        if (cache.size <= MAX_ENTRIES) return
        val iterator = cache.entries.iterator()
        while (cache.size > MAX_ENTRIES && iterator.hasNext()) {
            val entry = iterator.next().value
            if (entry.refCount > 0) continue
            if (!entry.bitmap.isRecycled) {
                entry.bitmap.recycle()
            }
            iterator.remove()
        }
    }
}
