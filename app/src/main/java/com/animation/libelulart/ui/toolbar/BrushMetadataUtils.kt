package com.animation.libelulart.ui.toolbar

import androidx.compose.ui.graphics.Color
import com.animation.libelulart.data.brush.BrushTexturePreviewSubtype
import com.animation.libelulart.data.brush.resolveTexturePreviewSubtype
import com.animation.libelulart.data.brush.resolveVisualBrushFamily
import com.animation.libelulart.model.BrushBrowserCategory
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.BrushTextureEntry
import com.animation.libelulart.ui.theme.BlueAccent
import com.animation.libelulart.ui.theme.TextSecondary
import com.animation.libelulart.ui.theme.WarmAccent
import com.animation.libelulart.ui.theme.WarmAccentDark

internal fun browserCategoryAccent(category: BrushBrowserCategory): Color {
    return when (category) {
        BrushBrowserCategory.SKETCHING -> Color(0xFFC0AA76)
        BrushBrowserCategory.INKING -> BlueAccent
        BrushBrowserCategory.CALLIGRAPHY -> Color(0xFFAD88F6)
        BrushBrowserCategory.MARKERS -> WarmAccentDark
        BrushBrowserCategory.TEXTURES -> BlueAccent
        BrushBrowserCategory.IMPORTED -> WarmAccentDark
        BrushBrowserCategory.USER_BRUSHES -> Color(0xFF63C7D6)
    }
}

internal fun visualBrushFamily(preset: BrushPreset): BrushBrowserCategory {
    return resolveVisualBrushFamily(preset)
}

internal fun brushPreviewAccent(preset: BrushPreset): Color {
    return browserCategoryAccent(visualBrushFamily(preset))
}

internal fun brushPreviewCaption(preset: BrushPreset): String {
    val textureLabel = brushTextureLabel(preset.customTexturePath)
    val finishLabel = when (visualBrushFamily(preset)) {
        BrushBrowserCategory.SKETCHING -> "dry grain"
        BrushBrowserCategory.INKING -> "monoline"
        BrushBrowserCategory.CALLIGRAPHY -> "ribbon nib"
        BrushBrowserCategory.MARKERS -> "opaque fill"
        BrushBrowserCategory.USER_BRUSHES -> "custom"
        else -> "stroke"
    }
    return if (textureLabel != null) {
        "$finishLabel - $textureLabel"
    } else {
        "$finishLabel - procedural"
    }
}

internal fun brushTextureLabel(texturePath: String?): String? {
    if (texturePath.isNullOrBlank()) return null
    val raw = texturePath.substringAfterLast('/').substringBeforeLast('.')
    return raw
        .replace('_', ' ')
        .replace('-', ' ')
        .trim()
        .ifBlank { null }
}

internal fun brushCharacterLabel(preset: BrushPreset): String {
    return when (visualBrushFamily(preset)) {
        BrushBrowserCategory.SKETCHING -> "Sketch"
        BrushBrowserCategory.INKING -> "Monoline"
        BrushBrowserCategory.CALLIGRAPHY -> "Calligraphy"
        BrushBrowserCategory.MARKERS -> "Marker"
        BrushBrowserCategory.USER_BRUSHES -> "Custom"
        else -> "Brush"
    }
}

internal fun brushTextureModeShortLabel(preset: BrushPreset): String {
    return if (preset.customTexturePath != null) "TXT" else "PRO"
}

internal fun textureSourceLabel(entry: BrushTextureEntry): String {
    return when {
        entry.isProcedural -> "Procedural"
        entry.reference?.startsWith("asset://") == true -> "De fabrica"
        else -> "Importada"
    }
}

internal fun textureSourceTint(entry: BrushTextureEntry): Color {
    return when {
        entry.isProcedural -> TextSecondary
        entry.reference?.startsWith("asset://") == true -> Color(0xFF8CCB9B)
        else -> WarmAccent
    }
}

internal fun textureMoodLabel(entry: BrushTextureEntry): String {
    val normalized = textureSubtype(entry)
    return when {
        entry.isProcedural -> "Clean"
        normalized == "ink" -> "Ink"
        normalized == "pencil" -> "Grain"
        normalized == "charcoal" -> "Dry"
        normalized == "wash" -> "Wash"
        normalized == "imported" -> "Import"
        else -> "Tip"
    }
}

internal fun textureSubtype(entry: BrushTextureEntry): String {
    return when (resolveTexturePreviewSubtype(entry.reference, entry.name, entry.source)) {
        BrushTexturePreviewSubtype.PROCEDURAL -> "procedural"
        BrushTexturePreviewSubtype.INK_TIP -> "ink"
        BrushTexturePreviewSubtype.PENCIL_GRAIN -> "pencil"
        BrushTexturePreviewSubtype.CHARCOAL_EDGE -> "charcoal"
        BrushTexturePreviewSubtype.WASH -> "wash"
        BrushTexturePreviewSubtype.IMPORTED -> "imported"
        else -> "generic"
    }
}

internal fun brushTextureAccent(label: String): Color {
    val normalized = label.lowercase()
    return when {
        "charcoal" in normalized -> Color(0xFFD8B36A)
        "pencil" in normalized -> Color(0xFF9CB7D9)
        "ink" in normalized -> Color(0xFFA3E1D4)
        "water" in normalized -> Color(0xFF7EBEE7)
        "import" in normalized -> WarmAccent
        else -> Color(0xFF89C2FF)
    }
}

internal fun presetIsFactory(preset: BrushPreset): Boolean = preset.isFactoryPreset

internal fun brushShapeLabel(shape: BrushShape): String {
    return when (shape) {
        BrushShape.ROUND -> "Round"
        BrushShape.SQUARE -> "Square"
        BrushShape.CALLIGRAPHY -> "Calligraphy"
        BrushShape.MARKER -> "Marker"
        BrushShape.PENCIL -> "Pencil"
        BrushShape.AIRBRUSH -> "Airbrush"
    }
}
