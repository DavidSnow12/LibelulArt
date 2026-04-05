package com.animation.libelulart.model

enum class BrushLibraryLayoutMode {
    PHONE,
    TABLET_COMPACT,
    WIDE;

    val usesDenseCards: Boolean
        get() = this == TABLET_COMPACT
}

enum class BrushToolGroup(
    val title: String,
    val subtitle: String,
    val iconTag: String
) {
    BOCETO("Boceto", "Lapices y grano seco", "Bk"),
    INKING("Entintado", "Lineart y tinta", "In"),
    MARKERS("Marcadores", "Relleno y seco", "Mk"),
    TEXTURAS("Texturas", "Tips de fabrica", "Tx"),
    IMPORTADAS("Importadas", "Biblioteca externa", "Im"),
    FAVORITOS("Favoritos", "Acceso rapido", "Fav"),
    MIS_PINCELES("Mis pinceles", "Presets guardados", "Me")
}

enum class BrushBrowserCategory(
    val title: String,
    val subtitle: String,
    val tag: String
) {
    FAVORITES("Favoritos", "Acceso rapido", "Fav"),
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
    val source: BrushTextureSource,
    val toolGroup: BrushToolGroup = BrushToolGroup.TEXTURAS,
    val mood: String = "",
    val license: String = "",
    val sourceUrl: String? = null,
    val attribution: String? = null,
    val defaultForFactoryKeys: List<String> = emptyList(),
    val isFavorite: Boolean = false
) {
    val isProcedural: Boolean
        get() = source == BrushTextureSource.PROCEDURAL || reference.isNullOrBlank()

    fun browserCategory(): BrushBrowserCategory {
        return toolGroup.toBrowserCategory()
    }
}

fun BrushPreset.browserCategory(): BrushBrowserCategory {
    if (!isFactoryPreset) return BrushBrowserCategory.USER_BRUSHES
    return when (factoryKey) {
        "hb_sketch",
        "draft_2b",
        "real_pencil",
        "dry_pencil",
        "charcoal_edge" -> BrushBrowserCategory.SKETCHING

        "clean_liner",
        "technical_pen",
        "g_pen",
        "turnip_pen",
        "brush_pen",
        "studio_brush" -> BrushBrowserCategory.INKING

        "script_nib" -> BrushBrowserCategory.CALLIGRAPHY

        "marker_fill",
        "dry_marker" -> BrushBrowserCategory.MARKERS
        else -> fallbackFactoryBrowserCategory()
    }
}

private fun BrushPreset.fallbackFactoryBrowserCategory(): BrushBrowserCategory {
    return when {
        shape == BrushShape.MARKER -> BrushBrowserCategory.MARKERS
        shape == BrushShape.CALLIGRAPHY -> BrushBrowserCategory.CALLIGRAPHY
        effectiveBrushTipReference()?.contains("charcoal", ignoreCase = true) == true -> BrushBrowserCategory.SKETCHING
        effectiveBrushTipReference()?.contains("pencil", ignoreCase = true) == true -> BrushBrowserCategory.SKETCHING
        effectiveBrushTipReference()?.contains("graphite", ignoreCase = true) == true -> BrushBrowserCategory.SKETCHING
        tool == DrawingTool.PEN -> BrushBrowserCategory.INKING
        else -> BrushBrowserCategory.INKING
    }
}

fun BrushToolGroup.toBrowserCategory(): BrushBrowserCategory {
    return when (this) {
        BrushToolGroup.BOCETO -> BrushBrowserCategory.SKETCHING
        BrushToolGroup.INKING -> BrushBrowserCategory.INKING
        BrushToolGroup.MARKERS -> BrushBrowserCategory.MARKERS
        BrushToolGroup.TEXTURAS -> BrushBrowserCategory.TEXTURES
        BrushToolGroup.IMPORTADAS -> BrushBrowserCategory.IMPORTED
        BrushToolGroup.FAVORITOS -> BrushBrowserCategory.FAVORITES
        BrushToolGroup.MIS_PINCELES -> BrushBrowserCategory.USER_BRUSHES
    }
}

fun BrushBrowserCategory.toToolGroup(): BrushToolGroup {
    return when (this) {
        BrushBrowserCategory.FAVORITES -> BrushToolGroup.FAVORITOS
        BrushBrowserCategory.SKETCHING -> BrushToolGroup.BOCETO
        BrushBrowserCategory.INKING -> BrushToolGroup.INKING
        BrushBrowserCategory.CALLIGRAPHY -> BrushToolGroup.INKING
        BrushBrowserCategory.MARKERS -> BrushToolGroup.MARKERS
        BrushBrowserCategory.TEXTURES -> BrushToolGroup.TEXTURAS
        BrushBrowserCategory.IMPORTED -> BrushToolGroup.IMPORTADAS
        BrushBrowserCategory.USER_BRUSHES -> BrushToolGroup.MIS_PINCELES
    }
}

fun BrushPreset.resolvedToolGroup(): BrushToolGroup? {
    toolGroup?.let { raw ->
        runCatching { BrushToolGroup.valueOf(raw) }.getOrNull()?.let { return it }
    }
    return when (factoryKey) {
        "hb_sketch",
        "draft_2b",
        "real_pencil",
        "dry_pencil",
        "charcoal_edge" -> BrushToolGroup.BOCETO
        "clean_liner",
        "technical_pen",
        "g_pen",
        "turnip_pen",
        "brush_pen",
        "studio_brush",
        "script_nib" -> BrushToolGroup.INKING
        "marker_fill",
        "dry_marker" -> BrushToolGroup.MARKERS
        else -> if (isFactoryPreset) null else BrushToolGroup.MIS_PINCELES
    }
}
