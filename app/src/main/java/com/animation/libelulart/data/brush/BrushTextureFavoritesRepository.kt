package com.animation.libelulart.data.brush

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class BrushTextureFavoritesRepository(context: Context) {

    private val appContext = context.applicationContext
    private val ioLock = Any()

    fun loadFavorites(): Set<String> = synchronized(ioLock) {
        val file = favoritesFile()
        if (!file.exists()) return emptySet()
        return runCatching {
            val root = JSONObject(file.readText())
            val favorites = root.optJSONArray("references") ?: JSONArray()
            buildSet {
                for (index in 0 until favorites.length()) {
                    favorites.optString(index)
                        .takeIf { it.isNotBlank() }
                        ?.let(::add)
                }
            }
        }.getOrDefault(emptySet())
    }

    fun updateFavorite(reference: String?, isFavorite: Boolean): Set<String> = synchronized(ioLock) {
        val normalizedReference = reference?.takeIf { it.isNotBlank() } ?: return loadFavorites()
        val updated = loadFavorites().toMutableSet().apply {
            if (isFavorite) add(normalizedReference) else remove(normalizedReference)
        }
        writeFavorites(updated)
        return updated
    }

    fun pruneMissingReferences(validReferences: Set<String>) = synchronized(ioLock) {
        val existing = loadFavorites()
        val pruned = existing.filterTo(mutableSetOf()) { it in validReferences }
        if (pruned != existing) {
            writeFavorites(pruned)
        }
    }

    fun clearFavorites() = synchronized(ioLock) {
        writeFavorites(emptySet())
    }

    private fun writeFavorites(references: Set<String>) {
        val file = favoritesFile()
        file.parentFile?.mkdirs()
        val payload = JSONObject().apply {
            put("version", STORAGE_VERSION)
            put("references", JSONArray().apply {
                references.sorted().forEach(::put)
            })
        }
        file.writeText(payload.toString(JSON_INDENT_SPACES))
    }

    private fun favoritesFile(): File = File(appContext.filesDir, TEXTURE_FAVORITES_JSON)

    companion object {
        internal const val TEXTURE_FAVORITES_JSON = "brush_texture_favorites.json"
        private const val STORAGE_VERSION = 1
        private const val JSON_INDENT_SPACES = 2
    }
}
