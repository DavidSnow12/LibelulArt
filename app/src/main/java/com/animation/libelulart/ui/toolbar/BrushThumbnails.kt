package com.animation.libelulart.ui.toolbar

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.data.brush.BrushPreviewKind
import com.animation.libelulart.data.brush.BrushPreviewSpec
import com.animation.libelulart.model.BrushBrowserCategory
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushTextureEntry
import com.animation.libelulart.model.browserCategory
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.DividerColor
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.theme.TextSecondary
import kotlin.math.abs

@Composable
internal fun BrushPresetThumbnail(
    preset: BrushPreset,
    thumbnailPath: String?,
    isSelected: Boolean,
    previewKind: BrushPreviewKind = BrushPreviewKind.LIBRARY_PRESET,
    thumbnailHeight: androidx.compose.ui.unit.Dp = 96.dp,
    modifier: Modifier = Modifier
) {
    val cachedImage = rememberBrushPresetThumbnail(thumbnailPath)
    val generatedImage = if (cachedImage == null) {
        rememberBrushPreviewBitmap(
            spec = BrushPreviewSpec.fromPreset(preset, previewKind),
            widthPx = if (previewKind == BrushPreviewKind.TOOLBAR_ICON) 104 else 360,
            heightPx = if (previewKind == BrushPreviewKind.TOOLBAR_ICON) 104 else if (previewKind == BrushPreviewKind.LIVE_PREVIEW) 140 else 176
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
    modifier: Modifier = Modifier
) {
    val cachedImage = rememberBrushPresetThumbnail(thumbnailPath)
    val generatedImage = if (cachedImage == null) {
        rememberBrushPreviewBitmap(
            spec = BrushPreviewSpec.fromTextureEntry(entry, previewKind),
            widthPx = 360,
            heightPx = 176
        )?.asImageBitmap()
    } else null
    val accent = browserCategoryAccent(entry.browserCategory())
    Box(
        modifier = modifier
            .height(if (isSelected) 56.dp else 44.dp)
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

@Composable
internal fun BrushPresetThumbnailCanvas(
    preset: BrushPreset,
    modifier: Modifier = Modifier
) {
    val accent = browserCategoryAccent(visualBrushFamily(preset))
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val corner = size.minDimension * 0.14f
        drawRoundRect(brush = Brush.verticalGradient(colors = listOf(DarkSurfaceVariant, DarkSurface)), cornerRadius = CornerRadius(corner, corner))
        drawRoundRect(color = Color.White.copy(alpha = 0.04f), topLeft = Offset(size.width * 0.04f, size.height * 0.09f), size = Size(size.width * 0.92f, size.height * 0.83f), cornerRadius = CornerRadius(18f, 18f))
        when (visualBrushFamily(preset)) {
            BrushBrowserCategory.SKETCHING -> drawSketchHeroStroke(preset)
            BrushBrowserCategory.INKING -> drawInkingHeroStroke(preset)
            BrushBrowserCategory.CALLIGRAPHY -> drawCalligraphyHeroStroke()
            BrushBrowserCategory.MARKERS -> drawMarkerHeroStroke()
            BrushBrowserCategory.USER_BRUSHES -> drawDerivedHeroStroke(preset)
            else -> drawInkingHeroStroke(preset)
        }
        drawRoundRect(color = accent.copy(alpha = 0.22f), topLeft = Offset(1f, 1f), size = Size(size.width - 2f, size.height - 2f), cornerRadius = CornerRadius(corner, corner), style = Stroke(width = 1f))
    }
}

@Composable
internal fun BrushTextureThumbnailCanvas(
    entry: BrushTextureEntry,
    modifier: Modifier = Modifier
) {
    val accent = browserCategoryAccent(entry.browserCategory())
    val subtype = textureSubtype(entry)
    val variant = (abs(entry.id.hashCode()) + subtype.hashCode()) % 3
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val corner = size.minDimension * 0.14f
        drawRoundRect(brush = Brush.verticalGradient(colors = listOf(DarkSurfaceVariant, DarkSurface)), cornerRadius = CornerRadius(corner, corner))
        drawRoundRect(color = Color.White.copy(alpha = 0.04f), topLeft = Offset(size.width * 0.04f, size.height * 0.09f), size = Size(size.width * 0.92f, size.height * 0.83f), cornerRadius = CornerRadius(18f, 18f))
        if (entry.isProcedural) {
            drawPath(path = heroStrokePath(size, 0.64f, 0.38f, 0.64f, 0.36f), color = Color(0xFFF8F8F5), style = Stroke(width = size.height * 0.11f, cap = StrokeCap.Round))
        } else {
            val centerY = when (variant) { 0 -> 0.62f; 1 -> 0.66f; else -> 0.58f }
            val thickness = when (subtype) { "ink" -> 0.16f; "pencil" -> 0.2f; "charcoal" -> 0.24f; "wash" -> 0.28f; "imported" -> 0.22f; else -> if (variant == 1) 0.18f else 0.22f }
            drawPath(path = heroRibbonPath(size, centerY, thickness), color = Color(0xFFF8F8F5))
            repeat(28) { index ->
                val strokeWidth = when (subtype) { "ink" -> 1f; "charcoal" -> 1.8f; "wash" -> 2.2f; else -> 1.2f }
                drawLine(color = Color.White.copy(alpha = 0.12f + previewNoise(index + entry.id.hashCode()) * 0.16f), start = Offset(size.width * 0.12f, size.height * (0.4f + variant * 0.03f + index * 0.007f)), end = Offset(size.width * 0.86f, size.height * (0.32f + variant * 0.02f + index * 0.01f)), strokeWidth = strokeWidth, cap = StrokeCap.Round)
            }
            drawPath(path = heroStrokePath(size, 0.64f, 0.38f, 0.64f, 0.36f + variant * 0.02f), color = Color.White.copy(alpha = 0.2f), style = Stroke(width = size.height * 0.03f, cap = StrokeCap.Round))
            if (subtype == "charcoal") {
                repeat(20) { index ->
                    val point = pointOnHeroPath(size, index / 19f)
                    drawCircle(color = Color.White.copy(alpha = 0.2f), radius = size.height * 0.01f, center = Offset(point.x, point.y + (previewNoise(index + 79) - 0.5f) * size.height * 0.14f))
                }
            }
            if (subtype == "wash") {
                drawPath(path = heroRibbonPath(size, centerY + 0.02f, thickness + 0.07f), color = Color.White.copy(alpha = 0.16f))
            }
        }
        drawRoundRect(color = accent.copy(alpha = 0.22f), topLeft = Offset(1f, 1f), size = Size(size.width - 2f, size.height - 2f), cornerRadius = CornerRadius(corner, corner), style = Stroke(width = 1f))
    }
}

@Composable
internal fun BrushPresetRow(
    name: String,
    subtitle: String,
    onApply: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DarkSurfaceVariant.copy(alpha = 0.62f))
            .border(1.dp, DividerColor.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onApply)
                .padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(name, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TextSecondary, fontSize = 10.sp)
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(DarkSurface.copy(alpha = 0.8f))
                .border(1.dp, DividerColor.copy(alpha = 0.28f), RoundedCornerShape(999.dp))
                .clickable(onClick = onDelete)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("Borrar", color = TextSecondary, fontSize = 10.sp)
        }
    }
}
