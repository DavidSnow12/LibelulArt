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
    val sizeCurveX: Float = pressureCurveX,
    val sizeCurveY: Float = pressureCurveY,
    val opacityCurveX: Float = pressureCurveX,
    val opacityCurveY: Float = pressureCurveY,
    val flowCurveX: Float = 0.5f,
    val flowCurveY: Float = 0.5f,
    val scatterCurveX: Float = 0.5f,
    val scatterCurveY: Float = 0.5f,
    val rotationCurveX: Float = 0.5f,
    val rotationCurveY: Float = 0.5f,
    val velocitySizeAmount: Float = 0f,
    val tiltSizeAmount: Float = 0f,
    val scatterAmount: Float = 0f,
    val sizeJitter: Float = 0f,
    val rotationJitter: Float = 0f,
    val stampCount: Int = 1,
    val hueJitter: Float = 0f,
    val satJitter: Float = 0f,
    val lumJitter: Float = 0f,
    val strokeBlendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    val smudgeStrength: Float = 0.55f,
    val fillTolerance: Int = BrushSettings().fillTolerance,
    val fillSampleMerged: Boolean = BrushSettings().fillSampleMerged,
    val fillEightConnected: Boolean = BrushSettings().fillEightConnected,
    val eraserHardness: Float = BrushSettings().eraserHardness,
    val lassoShape: LassoShape = BrushSettings().lassoShape,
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
            pressureCurveY = pressureCurveY,
            sizeCurveX = sizeCurveX,
            sizeCurveY = sizeCurveY,
            opacityCurveX = opacityCurveX,
            opacityCurveY = opacityCurveY,
            flowCurveX = flowCurveX,
            flowCurveY = flowCurveY,
            scatterCurveX = scatterCurveX,
            scatterCurveY = scatterCurveY,
            rotationCurveX = rotationCurveX,
            rotationCurveY = rotationCurveY,
            velocitySizeAmount = velocitySizeAmount,
            tiltSizeAmount = tiltSizeAmount,
            scatterAmount = scatterAmount,
            sizeJitter = sizeJitter,
            rotationJitter = rotationJitter,
            stampCount = stampCount,
            hueJitter = hueJitter,
            satJitter = satJitter,
            lumJitter = lumJitter,
            strokeBlendMode = strokeBlendMode,
            smudgeStrength = smudgeStrength,
            fillTolerance = fillTolerance,
            fillSampleMerged = fillSampleMerged,
            fillEightConnected = fillEightConnected,
            eraserHardness = eraserHardness,
            lassoShape = lassoShape
        )
    }

    companion object {
        /**
         * Canonicalizes a [DrawingTool] for persistence in presets.
         *
         * BUG-BR.7 / BUG-BR.8: previously `if (tool == BRUSH) BRUSH else PEN`
         * was used in [fromSettings], [saveCurrentAsPreset], the live preview
         * builder in `BrushSettingsDropdown.kt`, the JSON deserializer in
         * `BrushPresetRepository.brushPresetFromJson` and the single-preset
         * packager in `BrushPresetPackager.importPreset`. That branch erased
         * `DrawingTool.ERASER` to PEN on both the save and load sides:
         * a preset captured while the Eraser was active got persisted as a
         * black PEN, and an exported preset whose `tool == ERASER` reset
         * to PEN at import time. Centralize the canonicalization here so
         * ERASER is preserved end-to-end and any future allowed tool is
         * added in exactly one place.
         */
        fun normalizePersistableTool(tool: DrawingTool): DrawingTool = when (tool) {
            DrawingTool.BRUSH -> DrawingTool.BRUSH
            DrawingTool.ERASER -> DrawingTool.ERASER
            DrawingTool.SMUDGE -> DrawingTool.SMUDGE
            else -> DrawingTool.PEN
        }

        fun fromSettings(
            name: String,
            settings: BrushSettings
        ): BrushPreset {
            return BrushPreset(
                name = name.trim().ifBlank { "Preset" },
                color = settings.color,
                tool = normalizePersistableTool(settings.tool),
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
                pressureCurveY = settings.pressureCurveY,
                sizeCurveX = settings.sizeCurveX,
                sizeCurveY = settings.sizeCurveY,
                opacityCurveX = settings.opacityCurveX,
                opacityCurveY = settings.opacityCurveY,
                flowCurveX = settings.flowCurveX,
                flowCurveY = settings.flowCurveY,
                scatterCurveX = settings.scatterCurveX,
                scatterCurveY = settings.scatterCurveY,
                rotationCurveX = settings.rotationCurveX,
                rotationCurveY = settings.rotationCurveY,
                velocitySizeAmount = settings.velocitySizeAmount,
                tiltSizeAmount = settings.tiltSizeAmount,
                scatterAmount = settings.scatterAmount,
                sizeJitter = settings.sizeJitter,
                rotationJitter = settings.rotationJitter,
                stampCount = settings.stampCount,
                hueJitter = settings.hueJitter,
                satJitter = settings.satJitter,
                lumJitter = settings.lumJitter,
                strokeBlendMode = settings.strokeBlendMode,
                smudgeStrength = settings.smudgeStrength,
                fillTolerance = settings.fillTolerance,
                fillSampleMerged = settings.fillSampleMerged,
                fillEightConnected = settings.fillEightConnected,
                eraserHardness = settings.eraserHardness,
                lassoShape = settings.lassoShape
            )
        }
    }
}
