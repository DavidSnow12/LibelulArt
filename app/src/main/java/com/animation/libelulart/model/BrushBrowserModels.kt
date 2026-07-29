package com.animation.libelulart.model

enum class BrushBrowserCategory(
    val title: String,
    val subtitle: String,
    val tag: String
) {
    SKETCHING("Sketching", "Grafito y dry edge", "Sk"),
    INKING("Inking", "Lineart y monoline", "Ink"),
    CALLIGRAPHY("Calligraphy", "Nib y cinta", "Ca"),
    MARKERS("Markers", "Bloque y relleno", "Mk"),
    TEXTURES("Textures", "Tips de fabrica", "Tx"),
    IMPORTED("Importadas", "Biblioteca externa", "Im"),
    USER_BRUSHES("Mis pinceles", "Presets guardados", "Me");

    val isTextureCategory: Boolean
        get() = this == TEXTURES || this == IMPORTED
}

/** U-9: sort modes for the brush library browser. */
enum class BrushBrowserSortMode(val label: String) {
    DEFAULT("Predet."),
    NAME_AZ("A→Z"),
    NAME_ZA("Z→A"),
    NEWEST("Recientes"),
    FAVORITES_FIRST("★ primero")
}

/** Stable key for favorites across factory/user presets. */
fun BrushPreset.favoriteKey(): String =
    factoryKey?.takeIf { it.isNotBlank() } ?: id

fun BrushTextureEntry.favoriteKey(): String = "tex:$id"

/** Search/tag tokens derived from a preset (no free-form user tags yet). */
fun BrushPreset.browserTags(): List<String> {
    val tags = mutableListOf<String>()
    tags += browserCategory().title
    tags += when (tool) {
        DrawingTool.PEN -> "Lápiz"
        DrawingTool.BRUSH -> "Pincel"
        DrawingTool.ERASER -> "Borrador"
        else -> tool.name
    }
    tags += when (shape) {
        BrushShape.ROUND -> "Redondo"
        BrushShape.SQUARE -> "Cuadrado"
        BrushShape.CALLIGRAPHY -> "Caligrafía"
        BrushShape.MARKER -> "Marcador"
        BrushShape.PENCIL -> "Grafito"
        BrushShape.AIRBRUSH -> "Aerógrafo"
    }
    if (customTexturePath != null) tags += "Textura" else tags += "Procedural"
    if (isFactoryPreset) tags += "Fábrica" else tags += "Usuario"
    return tags.distinct()
}

fun BrushTextureEntry.browserTags(): List<String> {
    return listOf(
        browserCategory().title,
        if (isProcedural) "Procedural" else "Tip",
        source.name.lowercase().replaceFirstChar { it.titlecase() }
    ).distinct()
}

object BrushBrowserFilter {
    fun matchesPreset(
        preset: BrushPreset,
        query: String,
        activeTag: String?
    ): Boolean {
        if (!activeTag.isNullOrBlank()) {
            val tagNorm = activeTag.trim().lowercase()
            if (preset.browserTags().none { it.lowercase() == tagNorm }) return false
        }
        val q = query.trim()
        if (q.isEmpty()) return true
        val haystack = buildString {
            append(preset.name); append(' ')
            append(preset.browserCategory().title); append(' ')
            append(preset.browserCategory().subtitle); append(' ')
            preset.browserTags().forEach { append(it); append(' ') }
            preset.factoryKey?.let { append(it) }
        }.lowercase()
        return q.lowercase().split(Regex("\\s+")).all { token -> haystack.contains(token) }
    }

    fun matchesTexture(
        entry: BrushTextureEntry,
        query: String,
        activeTag: String?
    ): Boolean {
        if (!activeTag.isNullOrBlank()) {
            val tagNorm = activeTag.trim().lowercase()
            if (entry.browserTags().none { it.lowercase() == tagNorm }) return false
        }
        val q = query.trim()
        if (q.isEmpty()) return true
        val haystack = "${entry.name} ${entry.subtitle} ${entry.browserTags().joinToString(" ")}".lowercase()
        return q.lowercase().split(Regex("\\s+")).all { token -> haystack.contains(token) }
    }

    fun sortPresets(
        presets: List<BrushPreset>,
        mode: BrushBrowserSortMode,
        favoriteKeys: Set<String>
    ): List<BrushPreset> {
        val defaultOrder = compareBy<BrushPreset>(
            { if (it.isFactoryPreset) 0 else 1 },
            { it.factoryKey ?: "" },
            { if (it.isFactoryPreset) it.name.lowercase() else "" },
            { it.createdAt }
        )
        return when (mode) {
            BrushBrowserSortMode.DEFAULT -> presets.sortedWith(defaultOrder)
            BrushBrowserSortMode.NAME_AZ -> presets.sortedBy { it.name.lowercase() }
            BrushBrowserSortMode.NAME_ZA -> presets.sortedByDescending { it.name.lowercase() }
            BrushBrowserSortMode.NEWEST -> presets.sortedByDescending { it.createdAt }
            BrushBrowserSortMode.FAVORITES_FIRST -> presets.sortedWith(
                compareBy<BrushPreset>(
                    { if (it.favoriteKey() in favoriteKeys) 0 else 1 }
                ).then(defaultOrder)
            )
        }
    }

    fun sortTextures(
        entries: List<BrushTextureEntry>,
        mode: BrushBrowserSortMode,
        favoriteKeys: Set<String>
    ): List<BrushTextureEntry> {
        return when (mode) {
            BrushBrowserSortMode.DEFAULT,
            BrushBrowserSortMode.NEWEST -> entries
            BrushBrowserSortMode.NAME_AZ -> entries.sortedBy { it.name.lowercase() }
            BrushBrowserSortMode.NAME_ZA -> entries.sortedByDescending { it.name.lowercase() }
            BrushBrowserSortMode.FAVORITES_FIRST -> entries.sortedBy {
                if (it.favoriteKey() in favoriteKeys) 0 else 1
            }
        }
    }

    fun filterAndSortPresets(
        presets: List<BrushPreset>,
        query: String,
        activeTag: String?,
        favoritesOnly: Boolean,
        favoriteKeys: Set<String>,
        mode: BrushBrowserSortMode
    ): List<BrushPreset> {
        val filtered = presets.filter { preset ->
            (!favoritesOnly || preset.favoriteKey() in favoriteKeys) &&
                matchesPreset(preset, query, activeTag)
        }
        return sortPresets(filtered, mode, favoriteKeys)
    }

    fun filterAndSortTextures(
        entries: List<BrushTextureEntry>,
        query: String,
        activeTag: String?,
        favoritesOnly: Boolean,
        favoriteKeys: Set<String>,
        mode: BrushBrowserSortMode
    ): List<BrushTextureEntry> {
        val filtered = entries.filter { entry ->
            (!favoritesOnly || entry.favoriteKey() in favoriteKeys) &&
                matchesTexture(entry, query, activeTag)
        }
        return sortTextures(filtered, mode, favoriteKeys)
    }
}

enum class BrushTextureSource {
    PROCEDURAL,
    FACTORY_ASSET,
    IMPORTED
}

data class BrushTextureEntry(
    val id: String,
    val name: String,
    val subtitle: String,
    val reference: String?,
    val source: BrushTextureSource
) {
    val isProcedural: Boolean
        get() = source == BrushTextureSource.PROCEDURAL || reference.isNullOrBlank()

    fun browserCategory(): BrushBrowserCategory {
        return when (source) {
            BrushTextureSource.IMPORTED -> BrushBrowserCategory.IMPORTED
            BrushTextureSource.PROCEDURAL,
            BrushTextureSource.FACTORY_ASSET -> BrushBrowserCategory.TEXTURES
        }
    }
}

fun BrushPreset.browserCategory(): BrushBrowserCategory {
    if (!isFactoryPreset) return BrushBrowserCategory.USER_BRUSHES
    return when (factoryKey) {
        "hb_sketch",
        "draft_2b",
        "dry_pencil",
        "charcoal_edge" -> BrushBrowserCategory.SKETCHING

        "clean_liner",
        "technical_pen",
        "brush_pen" -> BrushBrowserCategory.INKING

        "marker_fill" -> BrushBrowserCategory.MARKERS
        else -> fallbackFactoryBrowserCategory()
    }
}

private fun BrushPreset.fallbackFactoryBrowserCategory(): BrushBrowserCategory {
    return when {
        shape == BrushShape.MARKER -> BrushBrowserCategory.MARKERS
        shape == BrushShape.CALLIGRAPHY -> BrushBrowserCategory.CALLIGRAPHY
        customTexturePath?.contains("charcoal", ignoreCase = true) == true -> BrushBrowserCategory.SKETCHING
        customTexturePath?.contains("pencil", ignoreCase = true) == true -> BrushBrowserCategory.SKETCHING
        tool == DrawingTool.PEN -> BrushBrowserCategory.INKING
        else -> BrushBrowserCategory.INKING
    }
}
