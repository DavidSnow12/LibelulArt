package com.animation.libelulart.ui.toolbar

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.animation.libelulart.data.brush.BrushPreviewKind
import com.animation.libelulart.data.brush.BrushPreviewSpec
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushTextureEntry
import com.animation.libelulart.model.browserCategory
import com.animation.libelulart.ui.theme.AccentPink

@Composable
internal fun BrushPresetThumbnail(
    preset: BrushPreset,
    thumbnailPath: String?,
    isSelected: Boolean,
    previewKind: BrushPreviewKind = BrushPreviewKind.LIBRARY_PRESET,
    thumbnailHeight: androidx.compose.ui.unit.Dp = 96.dp,
    /** U-10: 0..1 progressive stroke for live preview; ignored for library thumbs. */
    strokeProgress: Float = 1f,
    modifier: Modifier = Modifier
) {
    val cachedImage = rememberBrushPresetThumbnail(thumbnailPath)
    val generatedImage = if (cachedImage == null) {
        rememberBrushPreviewBitmap(
            spec = BrushPreviewSpec.fromPreset(preset, previewKind),
            // v2: matched to actual display density, capping at ~2x retina so
            // procedural (uncached) renders stay crisp at any density without
            // burning RAM if the device is huge — scaling is bilinear at draw.
            widthPx = when (previewKind) {
                BrushPreviewKind.TOOLBAR_ICON -> 224
                BrushPreviewKind.LIVE_PREVIEW -> 720
                else -> 720
            },
            heightPx = when (previewKind) {
                BrushPreviewKind.TOOLBAR_ICON -> 224
                BrushPreviewKind.LIVE_PREVIEW -> 280
                else -> 352
            },
            strokeProgress = if (previewKind == BrushPreviewKind.LIVE_PREVIEW) strokeProgress else 1f
        )?.asImageBitmap()
    } else null
    val accent = brushPreviewAccent(preset)
    val frameColor = if (isSelected) AccentPink.copy(alpha = 0.45f) else accent.copy(alpha = 0.24f)
    Box(
        modifier = modifier
            .height(thumbnailHeight)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF232427))
            .border(1.dp, frameColor, RoundedCornerShape(12.dp))
    ) {
        val image = cachedImage ?: generatedImage
        if (image != null) {
            Image(bitmap = image, contentDescription = "Thumbnail ${preset.name}", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
internal fun BrushTextureThumbnail(
    entry: BrushTextureEntry,
    thumbnailPath: String?,
    isSelected: Boolean,
    previewKind: BrushPreviewKind = BrushPreviewKind.LIBRARY_TEXTURE,
    thumbnailHeight: androidx.compose.ui.unit.Dp = 28.dp,
    modifier: Modifier = Modifier
) {
    val cachedImage = rememberBrushPresetThumbnail(thumbnailPath)
    val generatedImage = if (cachedImage == null) {
        rememberBrushPreviewBitmap(
            spec = BrushPreviewSpec.fromTextureEntry(entry, previewKind),
            // v2: matched with library presets (720x352) for crispness.
            widthPx = 720,
            heightPx = 352
        )?.asImageBitmap()
    } else null
    val accent = browserCategoryAccent(entry.browserCategory())
    Box(
        modifier = modifier
            .height(thumbnailHeight)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF232427))
            .border(1.dp, if (isSelected) AccentPink.copy(alpha = 0.45f) else accent.copy(alpha = 0.24f), RoundedCornerShape(12.dp))
    ) {
        val image = cachedImage ?: generatedImage
        if (image != null) {
            Image(bitmap = image, contentDescription = "Thumbnail ${entry.name}", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}
