package com.animation.libelulart.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.animation.libelulart.model.TiledLayerRaster

/**
 * One preview per layer id. Copies the live stage bitmap before scaling
 * so [WorkspaceCompositor] can recycle the source without invalidating
 * the panel Image. Old previews are recycled when replaced or evicted.
 */
internal class LayerThumbnailCache(private val maxEntries: Int = 32) {
    private data class Entry(
        val androidBitmap: Bitmap,
        val image: ImageBitmap,
        val stamp: String
    )

    private val entries = LinkedHashMap<Long, Entry>(maxEntries, 0.75f, true)

    fun preview(
        layerId: Long,
        source: Bitmap?,
        targetWidth: Int,
        targetHeight: Int
    ): ImageBitmap? {
        if (source == null || source.isRecycled) {
            return entries[layerId]?.image
        }
        val stamp = "${source.width}x${source.height}_${source.generationId}_${targetWidth}x$targetHeight"
        val existing = entries[layerId]
        if (existing != null && existing.stamp == stamp && !existing.androidBitmap.isRecycled) {
            return existing.image
        }
        val copy = TiledLayerRaster.copyBitmap(source, isMutable = false) ?: return existing?.image
        val scaled = scaleOrReuse(copy, targetWidth.coerceAtLeast(1), targetHeight.coerceAtLeast(1))
            ?: return existing?.image
        val image = scaled.asImageBitmap()
        entries[layerId] = Entry(scaled, image, stamp)
        if (existing != null && existing.androidBitmap !== scaled && !existing.androidBitmap.isRecycled) {
            existing.androidBitmap.recycle()
        }
        trim()
        return image
    }

    fun retain(layerIds: Set<Long>) {
        val doomed = entries.keys.filter { it !in layerIds }
        doomed.forEach { id ->
            entries.remove(id)?.androidBitmap?.takeIf { !it.isRecycled }?.recycle()
        }
    }

    fun clear() {
        entries.values.forEach { entry ->
            if (!entry.androidBitmap.isRecycled) {
                entry.androidBitmap.recycle()
            }
        }
        entries.clear()
    }

    internal fun size(): Int = entries.size

    private fun scaleOrReuse(source: Bitmap, targetWidth: Int, targetHeight: Int): Bitmap? {
        if (source.width == targetWidth && source.height == targetHeight) {
            return source
        }
        return try {
            Bitmap.createScaledBitmap(source, targetWidth, targetHeight, true).also { scaled ->
                if (scaled !== source && !source.isRecycled) {
                    source.recycle()
                }
            }
        } catch (_: OutOfMemoryError) {
            if (!source.isRecycled) source.recycle()
            null
        } catch (_: Exception) {
            if (!source.isRecycled) source.recycle()
            null
        }
    }

    private fun trim() {
        if (entries.size <= maxEntries) return
        val iterator = entries.entries.iterator()
        while (entries.size > maxEntries && iterator.hasNext()) {
            val removed = iterator.next()
            iterator.remove()
            if (!removed.value.androidBitmap.isRecycled) {
                removed.value.androidBitmap.recycle()
            }
        }
    }
}
