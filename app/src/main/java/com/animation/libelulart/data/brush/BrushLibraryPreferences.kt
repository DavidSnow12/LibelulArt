package com.animation.libelulart.data.brush

import android.content.Context
import com.animation.libelulart.model.BrushBrowserSortMode

/**
 * U-9: persisted brush-library UX (favorites + last sort mode).
 * Favorites use [BrushPreset.favoriteKey] / [BrushTextureEntry.favoriteKey].
 */
class BrushLibraryPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun loadFavoriteKeys(): Set<String> {
        return prefs.getStringSet(KEY_FAVORITES, emptySet())?.toSet().orEmpty()
    }

    fun saveFavoriteKeys(keys: Set<String>) {
        prefs.edit().putStringSet(KEY_FAVORITES, keys.toSet()).apply()
    }

    fun loadSortMode(): BrushBrowserSortMode {
        val raw = prefs.getString(KEY_SORT, BrushBrowserSortMode.DEFAULT.name)
        return runCatching { BrushBrowserSortMode.valueOf(raw ?: BrushBrowserSortMode.DEFAULT.name) }
            .getOrDefault(BrushBrowserSortMode.DEFAULT)
    }

    fun saveSortMode(mode: BrushBrowserSortMode) {
        prefs.edit().putString(KEY_SORT, mode.name).apply()
    }

    companion object {
        private const val PREFS = "libelulart_brush_library"
        private const val KEY_FAVORITES = "favorite_keys"
        private const val KEY_SORT = "sort_mode"
    }
}
