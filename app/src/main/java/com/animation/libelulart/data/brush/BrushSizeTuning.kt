package com.animation.libelulart.data.brush

import kotlin.math.pow

const val MIN_BRUSH_SIZE = 1f
const val LEGACY_MAX_BRUSH_SIZE = 50f
const val MAX_BRUSH_SIZE_PRO = 200f

private const val BRUSH_SIZE_CURVE_EXPONENT = 2.15f

fun sanitizeBrushSize(size: Float): Float {
    return size.coerceIn(MIN_BRUSH_SIZE, MAX_BRUSH_SIZE_PRO)
}

fun brushSizeFromSlider(normalized: Float): Float {
    val clamped = normalized.coerceIn(0f, 1f)
    val curved = clamped.pow(BRUSH_SIZE_CURVE_EXPONENT)
    return sanitizeBrushSize(MIN_BRUSH_SIZE + (MAX_BRUSH_SIZE_PRO - MIN_BRUSH_SIZE) * curved)
}

fun brushSizeToSlider(size: Float): Float {
    val normalized = ((sanitizeBrushSize(size) - MIN_BRUSH_SIZE) / (MAX_BRUSH_SIZE_PRO - MIN_BRUSH_SIZE))
        .coerceIn(0f, 1f)
    return normalized.pow(1f / BRUSH_SIZE_CURVE_EXPONENT)
}

fun largeBrushProgress(size: Float): Float {
    val sanitized = sanitizeBrushSize(size)
    val normalized = ((sanitized - LEGACY_MAX_BRUSH_SIZE) / (MAX_BRUSH_SIZE_PRO - LEGACY_MAX_BRUSH_SIZE))
        .coerceIn(0f, 1f)
    return normalized.pow(0.82f)
}
