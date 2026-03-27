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
