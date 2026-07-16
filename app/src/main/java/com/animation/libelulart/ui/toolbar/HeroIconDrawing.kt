package com.animation.libelulart.ui.toolbar

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushShape
import kotlin.math.abs
import kotlin.math.sin

internal fun previewNoise(seed: Int): Float {
    val angle = (seed * 12.9898f) % 360f
    return ((sin(angle) + 1f) * 0.5f).coerceIn(0f, 1f)
}

internal fun heroStrokePath(
    size: Size,
    startY: Float,
    ctrlYOffsetA: Float,
    ctrlYOffsetB: Float,
    endY: Float
): Path {
    return Path().apply {
        moveTo(size.width * 0.13f, size.height * startY)
        cubicTo(
            size.width * 0.3f,
            size.height * ctrlYOffsetA,
            size.width * 0.64f,
            size.height * ctrlYOffsetB,
            size.width * 0.88f,
            size.height * endY
        )
    }
}

internal fun heroRibbonPath(
    size: Size,
    centerY: Float,
    thickness: Float
): Path {
    return Path().apply {
        moveTo(size.width * 0.13f, size.height * centerY)
        cubicTo(
            size.width * 0.3f,
            size.height * (centerY - thickness),
            size.width * 0.64f,
            size.height * (centerY + thickness * 0.18f),
            size.width * 0.88f,
            size.height * (centerY - thickness * 0.14f)
        )
        lineTo(size.width * 0.88f, size.height * (centerY + thickness * 0.42f))
        cubicTo(
            size.width * 0.64f,
            size.height * (centerY + thickness),
            size.width * 0.3f,
            size.height * (centerY + thickness * 1.14f),
            size.width * 0.13f,
            size.height * (centerY + thickness * 0.9f)
        )
        close()
    }
}

internal fun pointOnHeroPath(size: Size, t: Float): Offset {
    val clampedT = t.coerceIn(0f, 1f)
    val p0 = Offset(size.width * 0.13f, size.height * 0.74f)
    val p1 = Offset(size.width * 0.3f, size.height * 0.24f)
    val p2 = Offset(size.width * 0.64f, size.height * 0.82f)
    val p3 = Offset(size.width * 0.88f, size.height * 0.28f)
    val oneMinusT = 1f - clampedT
    return (p0 * (oneMinusT * oneMinusT * oneMinusT)) +
        (p1 * (3f * oneMinusT * oneMinusT * clampedT)) +
        (p2 * (3f * oneMinusT * clampedT * clampedT)) +
        (p3 * (clampedT * clampedT * clampedT))
}

internal fun DrawScope.drawSketchHeroStroke(preset: BrushPreset) {
    val variant = abs(preset.id.hashCode() + (preset.spacing * 1000f).toInt()) % 3
    val path = heroStrokePath(size, 0.74f, 0.24f, 0.82f, 0.28f)
    drawPath(
        path = path,
        color = Color(0xFFF7F7F4),
        style = Stroke(width = (size.height * (0.16f * (0.86f + (preset.size / 24f).coerceIn(0.2f, 1.4f) * 0.22f))).coerceIn(10f, 34f), cap = StrokeCap.Round)
    )
    repeat(64) { index ->
        val t = index / 63f
        val point = pointOnHeroPath(size, t)
        val jitter = (sin((index + preset.id.hashCode()) * 0.62f) * size.height * 0.016f).toFloat()
        drawCircle(
            color = Color.White.copy(alpha = 0.08f + previewNoise(index + preset.id.hashCode()) * 0.18f),
            radius = (size.height * 0.014f * (0.8f + previewNoise(index * 29 + preset.id.hashCode()))).coerceAtLeast(1f),
            center = Offset(point.x, point.y + jitter)
        )
    }
    repeat(18) { index ->
        val t = index / 17f
        val point = pointOnHeroPath(size, t)
        drawCircle(
            color = Color(0xFFEDE3CC).copy(alpha = 0.12f + previewNoise(index + 93) * 0.14f),
            radius = size.height * 0.011f,
            center = point
        )
    }
    if (variant != 1) {
        drawPath(
            path = heroStrokePath(size, 0.7f, 0.48f, 0.67f, 0.46f),
            color = Color.White.copy(alpha = 0.18f),
            style = Stroke(width = size.height * 0.032f, cap = StrokeCap.Round)
        )
    }
}

internal fun DrawScope.drawInkingHeroStroke(preset: BrushPreset) {
    val variant = abs(preset.id.hashCode() + (preset.opacity * 100f).toInt()) % 3
    val mainPath = when (variant) {
        0 -> heroStrokePath(size, 0.62f, 0.36f, 0.6f, 0.34f)
        1 -> heroStrokePath(size, 0.58f, 0.34f, 0.56f, 0.32f)
        else -> heroStrokePath(size, 0.66f, 0.42f, 0.62f, 0.38f)
    }
    drawPath(
        path = mainPath,
        color = Color(0xFFF9F9F6),
        style = Stroke(width = (size.height * 0.1f * (0.9f + (preset.size / 28f).coerceIn(0.15f, 1.1f) * 0.18f)).coerceIn(8f, 24f), cap = StrokeCap.Round)
    )
    drawPath(
        path = heroStrokePath(size, 0.68f, 0.5f, 0.64f, 0.42f + variant * 0.02f),
        color = Color.White.copy(alpha = 0.2f),
        style = Stroke(width = size.height * 0.035f, cap = StrokeCap.Round)
    )
}

internal fun DrawScope.drawCalligraphyHeroStroke() {
    drawPath(
        path = heroRibbonPath(size, 0.68f, 0.18f),
        color = Color(0xFFF8F8F4)
    )
    drawPath(
        path = heroStrokePath(size, 0.68f, 0.18f, 0.78f, 0.26f),
        color = Color.White.copy(alpha = 0.14f),
        style = Stroke(width = size.height * 0.03f, cap = StrokeCap.Round)
    )
}

internal fun DrawScope.drawMarkerHeroStroke() {
    drawPath(
        path = heroRibbonPath(size, 0.72f, 0.22f),
        color = Color(0xFFF8F8F4)
    )
    repeat(18) { index ->
        drawLine(
            color = Color.White.copy(alpha = 0.06f + previewNoise(index) * 0.08f),
            start = Offset(size.width * (0.18f + index * 0.024f), size.height * 0.42f),
            end = Offset(size.width * (0.4f + index * 0.024f), size.height * 0.62f),
            strokeWidth = 1.1f
        )
    }
    drawPath(
        path = heroStrokePath(size, 0.73f, 0.54f, 0.7f, 0.48f),
        color = Color.White.copy(alpha = 0.17f),
        style = Stroke(width = size.height * 0.05f, cap = StrokeCap.Round)
    )
}

internal fun DrawScope.drawDerivedHeroStroke(preset: BrushPreset) {
    when {
        preset.shape == BrushShape.MARKER -> drawMarkerHeroStroke()
        preset.shape == BrushShape.CALLIGRAPHY -> drawCalligraphyHeroStroke()
        preset.customTexturePath?.contains("pencil", ignoreCase = true) == true -> drawSketchHeroStroke(preset)
        preset.customTexturePath?.contains("charcoal", ignoreCase = true) == true -> drawSketchHeroStroke(preset)
        preset.spacing > 0.42f -> drawSketchHeroStroke(preset)
        else -> drawInkingHeroStroke(preset)
    }
}
