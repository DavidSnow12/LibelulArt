package com.animation.libelulart.data.brush

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

class BrushTextureReferenceLoader(context: Context) {

    private val appContext = context.applicationContext
    private val cache = mutableMapOf<String, Bitmap>()

    fun load(reference: String): Bitmap? = synchronized(cache) {
        val cached = cache[reference]
        if (cached != null && !cached.isRecycled) {
            return cached
        }

        val bitmap = when {
            reference.startsWith(ASSET_PREFIX) -> {
                val assetPath = reference.removePrefix(ASSET_PREFIX)
                runCatching {
                    appContext.assets.open(assetPath).use { input ->
                        BitmapFactory.decodeStream(
                            input,
                            null,
                            BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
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
                        BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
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
    }
}
