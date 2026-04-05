package com.animation.libelulart.model

import java.util.UUID

data class BrushPreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val color: Int = BrushSettings().color,
    val tool: DrawingTool = DrawingTool.PEN,
    val size: Float = BrushSettings().size,
    val opacity: Float = BrushSettings().opacity,
    val flow: Float = BrushSettings().flow,
    val hardness: Float = BrushSettings().hardness,
    val textureStrength: Float = BrushSettings().textureStrength,
    val pressureSizeEnabled: Boolean = BrushSettings().pressureSizeEnabled,
    val pressureOpacityEnabled: Boolean = BrushSettings().pressureOpacityEnabled,
    val stabilization: Float = BrushSettings().stabilization,
    val smoothing: Float = BrushSettings().smoothing,
    val shape: BrushShape = BrushSettings().shape,
    val spacing: Float = BrushSettings().spacing,
    val customTexturePath: String? = BrushSettings().customTexturePath,
    val brushTipReference: String? = BrushSettings().brushTipReference,
    val paperTextureReference: String? = BrushSettings().paperTextureReference,
    val textureApplicationMode: BrushTextureApplicationMode = BrushSettings().textureApplicationMode,
    val textureBlendMode: BrushTextureBlendMode = BrushSettings().textureBlendMode,
    val tipDensity: Float = BrushSettings().tipDensity,
    val tiltResponseProfile: BrushTiltResponseProfile = BrushSettings().tiltResponseProfile,
    val adjustDensityByGap: Boolean = BrushSettings().adjustDensityByGap,
    val textureDensity: Float = BrushSettings().textureDensity,
    val textureEmphasizeDensity: Boolean = BrushSettings().textureEmphasizeDensity,
    val textureBrightness: Float = BrushSettings().textureBrightness,
    val textureContrast: Float = BrushSettings().textureContrast,
    val textureScaleRatio: Float = BrushSettings().textureScaleRatio,
    val textureRotationAngle: Float = BrushSettings().textureRotationAngle,
    val strokeIntervalMode: BrushStrokeIntervalMode = BrushSettings().strokeIntervalMode,
    val fixedStrokeInterval: Float = BrushSettings().fixedStrokeInterval,
    val continuousSpraying: Boolean = BrushSettings().continuousSpraying,
    val tipAngleMode: BrushTipAngleMode = BrushSettings().tipAngleMode,
    val tipRepeatMethod: BrushTipRepeatMethod = BrushSettings().tipRepeatMethod,
    val engineProfile: BrushEngineProfile = legacyBrushEngineProfile(tool, shape),
    val toolGroup: String? = null,
    val isFavorite: Boolean = false,
    val factoryKey: String? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    val isFactoryPreset: Boolean
        get() = !factoryKey.isNullOrBlank()

    fun toBrushSettings(): BrushSettings {
        return BrushSettings(
            color = color,
            size = size,
            opacity = opacity,
            flow = flow,
            hardness = hardness,
            textureStrength = textureStrength,
            tool = tool,
            pressureSizeEnabled = pressureSizeEnabled,
            pressureOpacityEnabled = pressureOpacityEnabled,
            stabilization = stabilization,
            smoothing = smoothing,
            shape = shape,
            spacing = spacing,
            customTexturePath = customTexturePath,
            brushTipReference = brushTipReference,
            paperTextureReference = paperTextureReference,
            textureApplicationMode = textureApplicationMode,
            textureBlendMode = textureBlendMode,
            tipDensity = tipDensity,
            tiltResponseProfile = tiltResponseProfile,
            adjustDensityByGap = adjustDensityByGap,
            textureDensity = textureDensity,
            textureEmphasizeDensity = textureEmphasizeDensity,
            textureBrightness = textureBrightness,
            textureContrast = textureContrast,
            textureScaleRatio = textureScaleRatio,
            textureRotationAngle = textureRotationAngle,
            strokeIntervalMode = strokeIntervalMode,
            fixedStrokeInterval = fixedStrokeInterval,
            continuousSpraying = continuousSpraying,
            tipAngleMode = tipAngleMode,
            tipRepeatMethod = tipRepeatMethod,
            engineProfile = engineProfile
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
                flow = settings.flow,
                hardness = settings.hardness,
                textureStrength = settings.textureStrength,
                pressureSizeEnabled = settings.pressureSizeEnabled,
                pressureOpacityEnabled = settings.pressureOpacityEnabled,
                stabilization = settings.stabilization,
                smoothing = settings.smoothing,
                shape = settings.shape,
                spacing = settings.spacing,
                customTexturePath = settings.customTexturePath,
                brushTipReference = settings.brushTipReference,
                paperTextureReference = settings.paperTextureReference,
                textureApplicationMode = settings.textureApplicationMode,
                textureBlendMode = settings.textureBlendMode,
                tipDensity = settings.tipDensity,
                tiltResponseProfile = settings.tiltResponseProfile,
                adjustDensityByGap = settings.adjustDensityByGap,
                textureDensity = settings.textureDensity,
                textureEmphasizeDensity = settings.textureEmphasizeDensity,
                textureBrightness = settings.textureBrightness,
                textureContrast = settings.textureContrast,
                textureScaleRatio = settings.textureScaleRatio,
                textureRotationAngle = settings.textureRotationAngle,
                strokeIntervalMode = settings.strokeIntervalMode,
                fixedStrokeInterval = settings.fixedStrokeInterval,
                continuousSpraying = settings.continuousSpraying,
                tipAngleMode = settings.tipAngleMode,
                tipRepeatMethod = settings.tipRepeatMethod,
                engineProfile = settings.engineProfile,
                toolGroup = null
            )
        }
    }
}

fun BrushPreset.effectiveBrushTipReference(): String? {
    return brushTipReference?.takeIf { it.isNotBlank() }
        ?: customTexturePath?.takeIf { it.isNotBlank() }
}

fun BrushPreset.effectivePaperTextureReference(): String? {
    return paperTextureReference?.takeIf { it.isNotBlank() }
        ?: if (engineProfile.isSketchProfile()) {
            customTexturePath?.takeIf { it.isNotBlank() }
        } else {
            null
        }
}
