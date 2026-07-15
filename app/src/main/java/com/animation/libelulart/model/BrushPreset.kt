package com.animation.libelulart.model

import java.util.UUID

data class BrushPreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val color: Int = BrushSettings().color,
    val tool: DrawingTool = DrawingTool.PEN,
    val size: Float = BrushSettings().size,
    val opacity: Float = BrushSettings().opacity,
    val pressureSizeEnabled: Boolean = BrushSettings().pressureSizeEnabled,
    val pressureOpacityEnabled: Boolean = BrushSettings().pressureOpacityEnabled,
    val stabilization: Float = BrushSettings().stabilization,
    val smoothing: Float = BrushSettings().smoothing,
    val shape: BrushShape = BrushSettings().shape,
    val spacing: Float = BrushSettings().spacing,
    val customTexturePath: String? = BrushSettings().customTexturePath,
    val factoryKey: String? = null,
    val pressureCurveX: Float = 0.5f,
    val pressureCurveY: Float = 0.5f,
    val createdAt: Long = System.currentTimeMillis()
) {
    val isFactoryPreset: Boolean
        get() = !factoryKey.isNullOrBlank()

    fun toBrushSettings(): BrushSettings {
        return BrushSettings(
            color = color,
            size = size,
            opacity = opacity,
            tool = tool,
            pressureSizeEnabled = pressureSizeEnabled,
            pressureOpacityEnabled = pressureOpacityEnabled,
            stabilization = stabilization,
            smoothing = smoothing,
            shape = shape,
            spacing = spacing,
            customTexturePath = customTexturePath,
            pressureCurveX = pressureCurveX,
            pressureCurveY = pressureCurveY
        )
    }

    companion object {
        fun fromSettings(
            name: String,
            settings: BrushSettings
        ): BrushPreset {
            return BrushPreset(
                name = name.trim().ifBlank { "Preset" },
                color = settings.color,
                tool = if (settings.tool == DrawingTool.BRUSH) DrawingTool.BRUSH else DrawingTool.PEN,
                size = settings.size,
                opacity = settings.opacity,
                pressureSizeEnabled = settings.pressureSizeEnabled,
                pressureOpacityEnabled = settings.pressureOpacityEnabled,
                stabilization = settings.stabilization,
                smoothing = settings.smoothing,
                shape = settings.shape,
                spacing = settings.spacing,
                customTexturePath = settings.customTexturePath,
                pressureCurveX = settings.pressureCurveX,
                pressureCurveY = settings.pressureCurveY
            )
        }
    }
}
