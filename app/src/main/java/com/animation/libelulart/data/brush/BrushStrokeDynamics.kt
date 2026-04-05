package com.animation.libelulart.data.brush

import android.graphics.Paint
import com.animation.libelulart.model.BrushEngineProfile
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.BrushStrokeIntervalMode
import com.animation.libelulart.model.BrushTipAngleMode
import com.animation.libelulart.model.BrushTipRepeatMethod
import com.animation.libelulart.model.BrushTextureApplicationMode
import com.animation.libelulart.model.BrushTextureBlendMode
import com.animation.libelulart.model.BrushTiltResponseProfile
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.resolveBrushEngineProfile
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

typealias BrushRenderProfile = BrushEngineProfile

enum class BrushInputToolType {
    FINGER,
    STYLUS,
    ERASER
}

data class BrushStrokeConfig(
    val tool: DrawingTool,
    val shape: BrushShape,
    val size: Float,
    val opacity: Float,
    val flow: Float,
    val hardness: Float,
    val textureStrength: Float,
    val spacing: Float,
    val pressureSizeEnabled: Boolean,
    val pressureOpacityEnabled: Boolean,
    val hasTexture: Boolean,
    val textureApplicationMode: BrushTextureApplicationMode = BrushTextureApplicationMode.PER_STROKE,
    val textureBlendMode: BrushTextureBlendMode = BrushTextureBlendMode.NORMAL,
    val tipDensity: Float = 1f,
    val tiltResponseProfile: BrushTiltResponseProfile = BrushTiltResponseProfile.NONE,
    val adjustDensityByGap: Boolean = false,
    val textureDensity: Float = 1f,
    val textureEmphasizeDensity: Boolean = false,
    val textureBrightness: Float = 0f,
    val textureContrast: Float = 0f,
    val textureScaleRatio: Float = 1f,
    val textureRotationAngle: Float = 0f,
    val strokeIntervalMode: BrushStrokeIntervalMode = BrushStrokeIntervalMode.NORMAL,
    val fixedStrokeInterval: Float = 0.08f,
    val continuousSpraying: Boolean = false,
    val tipAngleMode: BrushTipAngleMode = BrushTipAngleMode.STROKE_DIRECTION,
    val tipRepeatMethod: BrushTipRepeatMethod = BrushTipRepeatMethod.REPEAT,
    val engineProfile: BrushEngineProfile? = null
)

data class BrushStylusSample(
    val pressure: Float = 1f,
    val speed: Float = 0f,
    val orientationRadians: Float = 0f,
    val tiltRadians: Float = 0f,
    val toolType: BrushInputToolType = BrushInputToolType.FINGER
) {
    val isStylus: Boolean
        get() = toolType == BrushInputToolType.STYLUS || toolType == BrushInputToolType.ERASER

    companion object {
        val Neutral = BrushStylusSample()
    }
}

data class BrushDynamicStrokeState(
    val profile: BrushRenderProfile,
    val strokeWidth: Float,
    val alpha: Int
)

private data class BrushProfileTuning(
    val sizePressureFloor: Float,
    val sizePressureExponent: Float,
    val opacityPressureFloor: Float,
    val opacityPressureExponent: Float,
    val baseWidthMultiplier: Float,
    val alphaScale: Float,
    val largePressureRelief: Float,
    val largeWidthBoost: Float,
    val largeFootprintBoost: Float,
    val largeSpacingCompression: Float,
    val spacingBaseTextured: Float,
    val spacingBasePlain: Float,
    val spacingMaxTextured: Float,
    val spacingMaxPlain: Float,
    val continuityBase: Float,
    val continuityReduction: Float,
    val speedThinning: Float,
    val tiltWidthGain: Float,
    val tiltSoftnessGain: Float,
    val orientationToTexture: Float,
    val textureDriftFactor: Float,
    val textureScaleLift: Float
)

fun resolveBrushRenderProfile(config: BrushStrokeConfig): BrushRenderProfile {
    return resolveBrushEngineProfile(
        engineProfile = config.engineProfile,
        tool = config.tool,
        shape = config.shape
    )
}

fun strokeCapForShape(shape: BrushShape): Paint.Cap {
    return when (shape) {
        BrushShape.ROUND,
        BrushShape.MARKER,
        BrushShape.PENCIL,
        BrushShape.AIRBRUSH -> Paint.Cap.ROUND
        BrushShape.SQUARE,
        BrushShape.CALLIGRAPHY -> Paint.Cap.SQUARE
    }
}

fun strokeJoinForShape(shape: BrushShape): Paint.Join {
    return when (shape) {
        BrushShape.SQUARE -> Paint.Join.BEVEL
        else -> Paint.Join.ROUND
    }
}

fun pressureResponse(
    pressure: Float,
    floor: Float,
    exponent: Float
): Float {
    return floor + pressure.pow(exponent) * (1f - floor)
}

private fun speedProgress(
    config: BrushStrokeConfig,
    sample: BrushStylusSample
): Float {
    if (!sample.isStylus) return 0f
    val reference = config.size.coerceAtLeast(4f) * 14f
    return (sample.speed / reference).coerceIn(0f, 1f)
}

private fun tiltProgress(sample: BrushStylusSample): Float {
    if (!sample.isStylus) return 0f
    return sin(sample.tiltRadians.coerceIn(0f, 1.18f)).coerceIn(0f, 1f)
}

fun graphiteShadeProgress(
    config: BrushStrokeConfig,
    sample: BrushStylusSample
): Float {
    if (config.tiltResponseProfile != BrushTiltResponseProfile.GRAPHITE_SHADE) return 0f
    if (!sample.isStylus) return 0f
    val tilt = tiltProgress(sample)
    return if (tilt <= 0.18f) {
        0f
    } else {
        ((tilt - 0.18f) / 0.72f).coerceIn(0f, 1f)
    }
}

fun resolvedTipDensity(
    config: BrushStrokeConfig,
    sample: BrushStylusSample = BrushStylusSample.Neutral,
    gapRatio: Float = 1f
): Float {
    val base = config.tipDensity.coerceIn(0.08f, 1f)
    val pressureLift = if (config.pressureOpacityEnabled) {
        sample.pressure.coerceIn(0.05f, 1f).pow(0.74f)
    } else {
        1f
    }
    val graphiteLift = if (config.tiltResponseProfile == BrushTiltResponseProfile.GRAPHITE_SHADE) {
        0.92f + graphiteShadeProgress(config, sample) * 0.18f
    } else {
        1f
    }
    val gapCompensation = if (config.adjustDensityByGap) {
        (0.62f + gapRatio.coerceIn(0.08f, 1.18f) * 0.38f).coerceIn(0.58f, 1f)
    } else {
        1f
    }
    return (base * pressureLift * graphiteLift * gapCompensation).coerceIn(0.08f, 1f)
}

private fun tuningFor(profile: BrushRenderProfile): BrushProfileTuning {
    return when (profile) {
        BrushEngineProfile.HB_SKETCH -> BrushProfileTuning(
            sizePressureFloor = 0.24f,
            sizePressureExponent = 1.22f,
            opacityPressureFloor = 0.14f,
            opacityPressureExponent = 1.46f,
            baseWidthMultiplier = 0.74f,
            alphaScale = 0.72f,
            largePressureRelief = 0.18f,
            largeWidthBoost = 0.22f,
            largeFootprintBoost = 0.07f,
            largeSpacingCompression = 0.08f,
            spacingBaseTextured = 0.07f,
            spacingBasePlain = 0.05f,
            spacingMaxTextured = 1.02f,
            spacingMaxPlain = 0.44f,
            continuityBase = 0.03f,
            continuityReduction = 0.16f,
            speedThinning = 0.16f,
            tiltWidthGain = 0.05f,
            tiltSoftnessGain = 0.08f,
            orientationToTexture = 0.1f,
            textureDriftFactor = 0.04f,
            textureScaleLift = 0.04f
        )

        BrushEngineProfile.DRAFT_2B -> BrushProfileTuning(
            sizePressureFloor = 0.2f,
            sizePressureExponent = 1.08f,
            opacityPressureFloor = 0.18f,
            opacityPressureExponent = 1.3f,
            baseWidthMultiplier = 0.88f,
            alphaScale = 0.82f,
            largePressureRelief = 0.2f,
            largeWidthBoost = 0.3f,
            largeFootprintBoost = 0.08f,
            largeSpacingCompression = 0.1f,
            spacingBaseTextured = 0.08f,
            spacingBasePlain = 0.06f,
            spacingMaxTextured = 1.1f,
            spacingMaxPlain = 0.48f,
            continuityBase = 0.03f,
            continuityReduction = 0.18f,
            speedThinning = 0.18f,
            tiltWidthGain = 0.08f,
            tiltSoftnessGain = 0.1f,
            orientationToTexture = 0.16f,
            textureDriftFactor = 0.05f,
            textureScaleLift = 0.05f
        )

        BrushEngineProfile.REAL_PENCIL -> BrushProfileTuning(
            sizePressureFloor = 0.18f,
            sizePressureExponent = 1f,
            opacityPressureFloor = 0.22f,
            opacityPressureExponent = 1.22f,
            baseWidthMultiplier = 0.96f,
            alphaScale = 0.88f,
            largePressureRelief = 0.2f,
            largeWidthBoost = 0.28f,
            largeFootprintBoost = 0.08f,
            largeSpacingCompression = 0.12f,
            spacingBaseTextured = 0.08f,
            spacingBasePlain = 0.06f,
            spacingMaxTextured = 1.14f,
            spacingMaxPlain = 0.5f,
            continuityBase = 0.028f,
            continuityReduction = 0.18f,
            speedThinning = 0.2f,
            tiltWidthGain = 0.09f,
            tiltSoftnessGain = 0.12f,
            orientationToTexture = 0.18f,
            textureDriftFactor = 0.06f,
            textureScaleLift = 0.05f
        )

        BrushEngineProfile.DRY_PENCIL -> BrushProfileTuning(
            sizePressureFloor = 0.28f,
            sizePressureExponent = 1.24f,
            opacityPressureFloor = 0.1f,
            opacityPressureExponent = 1.62f,
            baseWidthMultiplier = 0.9f,
            alphaScale = 0.58f,
            largePressureRelief = 0.14f,
            largeWidthBoost = 0.18f,
            largeFootprintBoost = 0.06f,
            largeSpacingCompression = 0.06f,
            spacingBaseTextured = 0.1f,
            spacingBasePlain = 0.07f,
            spacingMaxTextured = 1.24f,
            spacingMaxPlain = 0.52f,
            continuityBase = 0.034f,
            continuityReduction = 0.12f,
            speedThinning = 0.12f,
            tiltWidthGain = 0.05f,
            tiltSoftnessGain = 0.16f,
            orientationToTexture = 0.12f,
            textureDriftFactor = 0.08f,
            textureScaleLift = 0.03f
        )

        BrushEngineProfile.CHARCOAL -> BrushProfileTuning(
            sizePressureFloor = 0.22f,
            sizePressureExponent = 0.96f,
            opacityPressureFloor = 0.18f,
            opacityPressureExponent = 1.28f,
            baseWidthMultiplier = 1.18f,
            alphaScale = 0.78f,
            largePressureRelief = 0.22f,
            largeWidthBoost = 0.44f,
            largeFootprintBoost = 0.14f,
            largeSpacingCompression = 0.14f,
            spacingBaseTextured = 0.1f,
            spacingBasePlain = 0.08f,
            spacingMaxTextured = 1.4f,
            spacingMaxPlain = 0.6f,
            continuityBase = 0.032f,
            continuityReduction = 0.14f,
            speedThinning = 0.08f,
            tiltWidthGain = 0.12f,
            tiltSoftnessGain = 0.2f,
            orientationToTexture = 0.22f,
            textureDriftFactor = 0.1f,
            textureScaleLift = 0.06f
        )

        BrushEngineProfile.CLEAN_LINER -> BrushProfileTuning(
            sizePressureFloor = 0.2f,
            sizePressureExponent = 0.84f,
            opacityPressureFloor = 0.8f,
            opacityPressureExponent = 0.92f,
            baseWidthMultiplier = 0.96f,
            alphaScale = 1f,
            largePressureRelief = 0.16f,
            largeWidthBoost = 0.28f,
            largeFootprintBoost = 0.1f,
            largeSpacingCompression = 0.12f,
            spacingBaseTextured = 0.06f,
            spacingBasePlain = 0.05f,
            spacingMaxTextured = 1.2f,
            spacingMaxPlain = 0.48f,
            continuityBase = 0.022f,
            continuityReduction = 0.12f,
            speedThinning = 0.12f,
            tiltWidthGain = 0.04f,
            tiltSoftnessGain = 0.02f,
            orientationToTexture = 0.08f,
            textureDriftFactor = 0.03f,
            textureScaleLift = 0.02f
        )

        BrushEngineProfile.TECHNICAL_PEN -> BrushProfileTuning(
            sizePressureFloor = 0.74f,
            sizePressureExponent = 0.96f,
            opacityPressureFloor = 0.94f,
            opacityPressureExponent = 1f,
            baseWidthMultiplier = 0.9f,
            alphaScale = 0.98f,
            largePressureRelief = 0.08f,
            largeWidthBoost = 0.16f,
            largeFootprintBoost = 0.12f,
            largeSpacingCompression = 0.08f,
            spacingBaseTextured = 0.07f,
            spacingBasePlain = 0.06f,
            spacingMaxTextured = 1.1f,
            spacingMaxPlain = 0.46f,
            continuityBase = 0.02f,
            continuityReduction = 0.06f,
            speedThinning = 0.04f,
            tiltWidthGain = 0.01f,
            tiltSoftnessGain = 0f,
            orientationToTexture = 0.04f,
            textureDriftFactor = 0.02f,
            textureScaleLift = 0.01f
        )

        BrushEngineProfile.G_PEN -> BrushProfileTuning(
            sizePressureFloor = 0.14f,
            sizePressureExponent = 0.72f,
            opacityPressureFloor = 0.88f,
            opacityPressureExponent = 0.96f,
            baseWidthMultiplier = 1.02f,
            alphaScale = 1f,
            largePressureRelief = 0.18f,
            largeWidthBoost = 0.36f,
            largeFootprintBoost = 0.12f,
            largeSpacingCompression = 0.14f,
            spacingBaseTextured = 0.06f,
            spacingBasePlain = 0.05f,
            spacingMaxTextured = 1.18f,
            spacingMaxPlain = 0.46f,
            continuityBase = 0.02f,
            continuityReduction = 0.08f,
            speedThinning = 0.24f,
            tiltWidthGain = 0.04f,
            tiltSoftnessGain = 0.02f,
            orientationToTexture = 0.08f,
            textureDriftFactor = 0.03f,
            textureScaleLift = 0.02f
        )

        BrushEngineProfile.TURNIP_PEN -> BrushProfileTuning(
            sizePressureFloor = 0.82f,
            sizePressureExponent = 1f,
            opacityPressureFloor = 0.96f,
            opacityPressureExponent = 1f,
            baseWidthMultiplier = 1.12f,
            alphaScale = 0.96f,
            largePressureRelief = 0.06f,
            largeWidthBoost = 0.24f,
            largeFootprintBoost = 0.14f,
            largeSpacingCompression = 0.12f,
            spacingBaseTextured = 0.07f,
            spacingBasePlain = 0.06f,
            spacingMaxTextured = 1.12f,
            spacingMaxPlain = 0.5f,
            continuityBase = 0.022f,
            continuityReduction = 0.08f,
            speedThinning = 0.06f,
            tiltWidthGain = 0.02f,
            tiltSoftnessGain = 0.01f,
            orientationToTexture = 0.06f,
            textureDriftFactor = 0.02f,
            textureScaleLift = 0.01f
        )

        BrushEngineProfile.BRUSH_PEN -> BrushProfileTuning(
            sizePressureFloor = 0.16f,
            sizePressureExponent = 0.74f,
            opacityPressureFloor = 0.34f,
            opacityPressureExponent = 0.8f,
            baseWidthMultiplier = 1.2f,
            alphaScale = 0.94f,
            largePressureRelief = 0.22f,
            largeWidthBoost = 0.5f,
            largeFootprintBoost = 0.18f,
            largeSpacingCompression = 0.18f,
            spacingBaseTextured = 0.08f,
            spacingBasePlain = 0.07f,
            spacingMaxTextured = 1.42f,
            spacingMaxPlain = 0.56f,
            continuityBase = 0.026f,
            continuityReduction = 0.14f,
            speedThinning = 0.14f,
            tiltWidthGain = 0.12f,
            tiltSoftnessGain = 0.08f,
            orientationToTexture = 0.22f,
            textureDriftFactor = 0.07f,
            textureScaleLift = 0.06f
        )

        BrushEngineProfile.STUDIO_BRUSH -> BrushProfileTuning(
            sizePressureFloor = 0.18f,
            sizePressureExponent = 0.8f,
            opacityPressureFloor = 0.4f,
            opacityPressureExponent = 0.86f,
            baseWidthMultiplier = 1.28f,
            alphaScale = 0.92f,
            largePressureRelief = 0.2f,
            largeWidthBoost = 0.56f,
            largeFootprintBoost = 0.2f,
            largeSpacingCompression = 0.18f,
            spacingBaseTextured = 0.08f,
            spacingBasePlain = 0.07f,
            spacingMaxTextured = 1.5f,
            spacingMaxPlain = 0.58f,
            continuityBase = 0.028f,
            continuityReduction = 0.16f,
            speedThinning = 0.12f,
            tiltWidthGain = 0.14f,
            tiltSoftnessGain = 0.1f,
            orientationToTexture = 0.18f,
            textureDriftFactor = 0.06f,
            textureScaleLift = 0.08f
        )

        BrushEngineProfile.SCRIPT_NIB -> BrushProfileTuning(
            sizePressureFloor = 0.34f,
            sizePressureExponent = 0.8f,
            opacityPressureFloor = 0.6f,
            opacityPressureExponent = 0.86f,
            baseWidthMultiplier = 1.06f,
            alphaScale = 0.94f,
            largePressureRelief = 0.16f,
            largeWidthBoost = 0.36f,
            largeFootprintBoost = 0.16f,
            largeSpacingCompression = 0.16f,
            spacingBaseTextured = 0.08f,
            spacingBasePlain = 0.07f,
            spacingMaxTextured = 1.16f,
            spacingMaxPlain = 0.58f,
            continuityBase = 0.024f,
            continuityReduction = 0.12f,
            speedThinning = 0.08f,
            tiltWidthGain = 0.1f,
            tiltSoftnessGain = 0.06f,
            orientationToTexture = 0.24f,
            textureDriftFactor = 0.05f,
            textureScaleLift = 0.05f
        )

        BrushEngineProfile.MARKER_FILL -> BrushProfileTuning(
            sizePressureFloor = 0.58f,
            sizePressureExponent = 0.7f,
            opacityPressureFloor = 0.54f,
            opacityPressureExponent = 0.66f,
            baseWidthMultiplier = 1.18f,
            alphaScale = 0.88f,
            largePressureRelief = 0.12f,
            largeWidthBoost = 0.76f,
            largeFootprintBoost = 0.24f,
            largeSpacingCompression = 0.22f,
            spacingBaseTextured = 0.1f,
            spacingBasePlain = 0.09f,
            spacingMaxTextured = 1.34f,
            spacingMaxPlain = 0.66f,
            continuityBase = 0.03f,
            continuityReduction = 0.16f,
            speedThinning = 0.04f,
            tiltWidthGain = 0.02f,
            tiltSoftnessGain = 0.02f,
            orientationToTexture = 0.04f,
            textureDriftFactor = 0.02f,
            textureScaleLift = 0.02f
        )

        BrushEngineProfile.DRY_MARKER -> BrushProfileTuning(
            sizePressureFloor = 0.62f,
            sizePressureExponent = 0.74f,
            opacityPressureFloor = 0.48f,
            opacityPressureExponent = 0.7f,
            baseWidthMultiplier = 1.08f,
            alphaScale = 0.78f,
            largePressureRelief = 0.1f,
            largeWidthBoost = 0.68f,
            largeFootprintBoost = 0.2f,
            largeSpacingCompression = 0.18f,
            spacingBaseTextured = 0.12f,
            spacingBasePlain = 0.1f,
            spacingMaxTextured = 1.28f,
            spacingMaxPlain = 0.62f,
            continuityBase = 0.032f,
            continuityReduction = 0.14f,
            speedThinning = 0.06f,
            tiltWidthGain = 0.04f,
            tiltSoftnessGain = 0.08f,
            orientationToTexture = 0.08f,
            textureDriftFactor = 0.05f,
            textureScaleLift = 0.03f
        )
    }
}

private fun largeBrushPressureRelief(profile: BrushRenderProfile, size: Float): Float {
    val tuning = tuningFor(profile)
    return (largeBrushProgress(size) * tuning.largePressureRelief).coerceIn(0f, 0.28f)
}

private fun largeBrushWidthBoost(profile: BrushRenderProfile, size: Float): Float {
    val tuning = tuningFor(profile)
    return 1f + largeBrushProgress(size) * tuning.largeWidthBoost
}

private fun largeBrushFootprintBoost(profile: BrushRenderProfile, size: Float): Float {
    val tuning = tuningFor(profile)
    return 1f + largeBrushProgress(size) * tuning.largeFootprintBoost
}

private fun largeBrushSpacingCompression(profile: BrushRenderProfile, size: Float): Float {
    val tuning = tuningFor(profile)
    return (1f - largeBrushProgress(size) * tuning.largeSpacingCompression).coerceIn(0.72f, 1f)
}

fun createDynamicStrokeState(
    config: BrushStrokeConfig,
    pressure: Float
): BrushDynamicStrokeState {
    return createDynamicStrokeState(
        config = config,
        sample = BrushStylusSample(pressure = pressure.coerceIn(0.05f, 1f))
    )
}

fun createDynamicStrokeState(
    config: BrushStrokeConfig,
    sample: BrushStylusSample
): BrushDynamicStrokeState {
    val normalizedPressure = sample.pressure.coerceIn(0.05f, 1f)
    val profile = resolveBrushRenderProfile(config)
    val tuning = tuningFor(profile)
    val speed = speedProgress(config, sample)
    val tilt = tiltProgress(sample)
    val sizePressureFactor = if (config.pressureSizeEnabled && config.tool != DrawingTool.ERASER) {
        val baseFactor = pressureResponse(
            pressure = normalizedPressure,
            floor = tuning.sizePressureFloor,
            exponent = tuning.sizePressureExponent
        )
        val relief = largeBrushPressureRelief(profile, config.size)
        (baseFactor + (1f - baseFactor) * relief).coerceIn(0.12f, 1f)
    } else {
        1f
    }

    val widthSpeedFactor = (1f - speed * tuning.speedThinning).coerceIn(0.62f, 1.08f)
    val tiltWidthFactor = 1f + tilt * tuning.tiltWidthGain

    val strokeWidth = if (config.tool == DrawingTool.ERASER) {
        config.size * 2f * (1f + largeBrushProgress(config.size) * 0.68f)
    } else {
        (
            config.size *
                sizePressureFactor *
                tuning.baseWidthMultiplier *
                largeBrushWidthBoost(profile, config.size) *
                widthSpeedFactor *
                tiltWidthFactor
            ).coerceAtLeast(1f)
    }

    val opacityPressureFactor = when {
        config.tool == DrawingTool.ERASER -> 1f
        !config.pressureOpacityEnabled -> 1f
        else -> pressureResponse(
            pressure = normalizedPressure,
            floor = tuning.opacityPressureFloor,
            exponent = tuning.opacityPressureExponent
        )
    }

    val alphaBase = when (config.tool) {
        DrawingTool.BRUSH -> config.opacity * 228f
        DrawingTool.ERASER -> 255f
        else -> config.opacity * 255f
    }
    val flowFactor = config.flow.coerceIn(0f, 1f).let { flow ->
        if (config.tool == DrawingTool.ERASER) 1f else (0.12f + flow * 0.88f)
    }
    val speedAlphaFactor = (1f - speed * (tuning.speedThinning * 0.26f)).coerceIn(0.76f, 1f)
    val densityFactor = resolvedTipDensity(config, sample)
    val alpha = (alphaBase * opacityPressureFactor * tuning.alphaScale * flowFactor * speedAlphaFactor * densityFactor)
        .toInt()
        .coerceIn(1, 255)

    return BrushDynamicStrokeState(
        profile = profile,
        strokeWidth = strokeWidth,
        alpha = alpha
    )
}

fun effectiveBrushSpacing(config: BrushStrokeConfig): Float {
    return if (config.spacing <= 0.02f) 0f else config.spacing
}

private fun compressedVisibleSpacing(config: BrushStrokeConfig): Float {
    val spacing = effectiveBrushSpacing(config)
    if (spacing <= 0f) return 0f
    val gentleRange = 0.18f
    return if (spacing < gentleRange) {
        (spacing / gentleRange).pow(1.85f) * gentleRange
    } else {
        spacing
    }
}

fun effectiveStampFootprint(
    config: BrushStrokeConfig,
    strokeWidth: Float
): Float {
    val base = strokeWidth.coerceAtLeast(1f)
    val profile = resolveBrushRenderProfile(config)
    val footprintBase = when (profile) {
        BrushEngineProfile.HB_SKETCH -> base * 0.68f
        BrushEngineProfile.DRAFT_2B -> base * 0.74f
        BrushEngineProfile.REAL_PENCIL -> base * 0.78f
        BrushEngineProfile.DRY_PENCIL -> base * 0.82f
        BrushEngineProfile.CHARCOAL -> base * 0.96f
        BrushEngineProfile.CLEAN_LINER -> base * 0.84f
        BrushEngineProfile.TECHNICAL_PEN -> base * 0.78f
        BrushEngineProfile.G_PEN -> base * 0.8f
        BrushEngineProfile.TURNIP_PEN -> base * 0.92f
        BrushEngineProfile.BRUSH_PEN -> base * 0.9f
        BrushEngineProfile.STUDIO_BRUSH -> base * 0.96f
        BrushEngineProfile.SCRIPT_NIB -> base * 0.84f
        BrushEngineProfile.MARKER_FILL -> base * 1.02f
        BrushEngineProfile.DRY_MARKER -> base * 1f
    }
    return (footprintBase * largeBrushFootprintBoost(profile, config.size)).coerceAtLeast(1f)
}

fun spacingDistance(
    config: BrushStrokeConfig,
    strokeWidth: Float
): Float {
    val spacing = compressedVisibleSpacing(config)
    if (spacing <= 0f) return 0f

    val profile = resolveBrushRenderProfile(config)
    val tuning = tuningFor(profile)
    val footprint = effectiveStampFootprint(config, strokeWidth)
    val curve = spacing.pow(0.9f)
    val baseFactor = if (config.hasTexture) tuning.spacingBaseTextured else tuning.spacingBasePlain
    val maxFactor = if (config.hasTexture) tuning.spacingMaxTextured else tuning.spacingMaxPlain
    val spacingFactor = (baseFactor + (maxFactor - baseFactor) * curve) *
        largeBrushSpacingCompression(profile, config.size)
    return (footprint * spacingFactor)
        .coerceAtLeast(footprint * (baseFactor * 0.82f))
        .coerceAtMost(footprint * maxFactor)
}

fun resolvedStrokeIntervalDistance(
    config: BrushStrokeConfig,
    strokeWidth: Float
): Float {
    val explicitSpacing = spacingDistance(config, strokeWidth)
    if (explicitSpacing > 0f) return explicitSpacing

    val footprint = effectiveStampFootprint(config, strokeWidth)
    val profile = resolveBrushRenderProfile(config)
    val profileDefault = when (profile) {
        BrushEngineProfile.HB_SKETCH -> 0.055f
        BrushEngineProfile.DRAFT_2B -> 0.07f
        BrushEngineProfile.REAL_PENCIL -> 0.05f
        BrushEngineProfile.DRY_PENCIL -> 0.09f
        BrushEngineProfile.CHARCOAL -> 0.08f
        BrushEngineProfile.CLEAN_LINER -> 0.08f
        BrushEngineProfile.TECHNICAL_PEN -> 0.1f
        BrushEngineProfile.G_PEN -> 0.08f
        BrushEngineProfile.TURNIP_PEN -> 0.12f
        BrushEngineProfile.BRUSH_PEN -> 0.11f
        BrushEngineProfile.STUDIO_BRUSH -> 0.12f
        BrushEngineProfile.SCRIPT_NIB -> 0.1f
        BrushEngineProfile.MARKER_FILL -> 0.12f
        BrushEngineProfile.DRY_MARKER -> 0.14f
    }
    val intervalRatio = when (config.strokeIntervalMode) {
        BrushStrokeIntervalMode.FIXED -> config.fixedStrokeInterval.coerceIn(0.01f, 0.42f)
        BrushStrokeIntervalMode.NARROW -> 0.05f
        BrushStrokeIntervalMode.NORMAL -> profileDefault
        BrushStrokeIntervalMode.WIDE -> 0.16f
    }
    val sprayCompression = if (config.continuousSpraying) 0.72f else 1f
    return (footprint * intervalRatio * sprayCompression).coerceAtLeast(1f)
}

fun resolvedGapRatio(
    config: BrushStrokeConfig,
    strokeWidth: Float
): Float {
    val footprint = effectiveStampFootprint(config, strokeWidth).coerceAtLeast(1f)
    val interval = resolvedStrokeIntervalDistance(config, strokeWidth).coerceAtLeast(1f)
    return (interval / footprint).coerceIn(0.08f, 1.3f)
}

fun texturedContinuityStepFactor(config: BrushStrokeConfig): Float {
    val profile = resolveBrushRenderProfile(config)
    val tuning = tuningFor(profile)
    val softnessBoost = (1f - config.hardness.coerceIn(0f, 1f)) * 0.012f
    val textureBoost = config.textureStrength.coerceIn(0f, 1f) * 0.01f
    return (
        tuning.continuityBase *
            (1f - largeBrushProgress(config.size) * tuning.continuityReduction) +
            softnessBoost +
            textureBoost
        ).coerceIn(0.012f, 0.06f)
}

fun continuousTexturedStepDistance(
    config: BrushStrokeConfig,
    strokeWidth: Float
): Float {
    val footprint = effectiveStampFootprint(config, strokeWidth)
    return (footprint * texturedContinuityStepFactor(config)).coerceAtLeast(1f)
}

fun brushEdgeSoftness(
    config: BrushStrokeConfig,
    strokeWidth: Float,
    sample: BrushStylusSample = BrushStylusSample.Neutral
): Float {
    if (config.tool == DrawingTool.ERASER) return 0f
    val profile = resolveBrushRenderProfile(config)
    val tuning = tuningFor(profile)
    val softness = (1f - config.hardness.coerceIn(0f, 1f)).pow(1.15f)
    val tiltLift = tiltProgress(sample) * tuning.tiltSoftnessGain
    return (strokeWidth * (softness + tiltLift) * 0.16f).coerceAtLeast(0f)
}

fun textureInkAlphaFactor(config: BrushStrokeConfig): Float {
    return (0.2f + config.textureStrength.coerceIn(0f, 1f) * 0.8f).coerceIn(0.2f, 1f)
}

fun texturedBaseFillAlphaFactor(config: BrushStrokeConfig): Float {
    return if (!config.hasTexture) {
        1f
    } else {
        (0.18f + (1f - config.textureStrength.coerceIn(0f, 1f)) * 0.72f).coerceIn(0.18f, 0.9f)
    }
}

fun continuousTexturedSupportAlphaFactor(config: BrushStrokeConfig): Float {
    if (!config.hasTexture) return 1f
    val textureBlend = config.textureStrength.coerceIn(0f, 1f)
    val flowLift = (1f - config.flow.coerceIn(0f, 1f)) * 0.08f
    val hardnessLift = (1f - config.hardness.coerceIn(0f, 1f)) * 0.06f
    return (0.4f + (1f - textureBlend) * 0.32f + flowLift + hardnessLift)
        .coerceIn(0.38f, 0.82f)
}

fun textureRotationOffset(
    config: BrushStrokeConfig,
    sample: BrushStylusSample,
    x: Float,
    y: Float
): Float {
    if (!config.hasTexture) return 0f
    val tuning = tuningFor(resolveBrushRenderProfile(config))
    val drift = sin((x * 0.043f) + (y * 0.031f)) * tuning.textureDriftFactor
    val orientation = if (sample.isStylus) sample.orientationRadians * tuning.orientationToTexture else 0f
    return orientation + drift + Math.toRadians(config.textureRotationAngle.toDouble()).toFloat()
}

fun textureStampScaleMultiplier(
    config: BrushStrokeConfig,
    sample: BrushStylusSample
): Float {
    if (!config.hasTexture) return 1f
    val tuning = tuningFor(resolveBrushRenderProfile(config))
    val graphiteLift = graphiteShadeProgress(config, sample) * 0.22f
    val tiltLift = tiltProgress(sample) * tuning.textureScaleLift + graphiteLift
    val speedCompression = speedProgress(config, sample) * (tuning.speedThinning * 0.18f)
    return (config.textureScaleRatio.coerceIn(0.25f, 3f) * (1f + tiltLift - speedCompression)).coerceIn(0.72f, 2.2f)
}

fun textureStampOffset(
    config: BrushStrokeConfig,
    sample: BrushStylusSample,
    stampSize: Float,
    x: Float,
    y: Float
): Pair<Float, Float> {
    if (!config.hasTexture) return 0f to 0f
    val tuning = tuningFor(resolveBrushRenderProfile(config))
    val amplitude = stampSize * tuning.textureDriftFactor * 0.28f
    val phase = x * 0.052f + y * 0.038f + if (sample.isStylus) sample.orientationRadians else 0f
    val offsetX = cos(phase) * amplitude
    val offsetY = sin(phase * 1.12f) * amplitude
    return offsetX to offsetY
}

fun resolvedTextureDensity(
    config: BrushStrokeConfig,
    sample: BrushStylusSample = BrushStylusSample.Neutral
): Float {
    val base = config.textureDensity.coerceIn(0.1f, 1f)
    val graphiteLift = if (config.textureEmphasizeDensity) {
        0.94f + graphiteShadeProgress(config, sample) * 0.12f
    } else {
        1f
    }
    return (base * graphiteLift).coerceIn(0.1f, 1f)
}

fun resolvedTextureToneAlpha(config: BrushStrokeConfig): Float {
    val strength = config.textureStrength.coerceIn(0f, 1f)
    val density = config.textureDensity.coerceIn(0.1f, 1f)
    val emphasizeLift = if (config.textureEmphasizeDensity) 0.08f else 0f
    val brightnessShift = config.textureBrightness.coerceIn(-1f, 1f) * -0.08f
    val contrastLift = config.textureContrast.coerceIn(-1f, 1f) * 0.1f
    return (0.18f + strength * 0.52f + density * 0.18f + emphasizeLift + brightnessShift + contrastLift)
        .coerceIn(0.08f, 0.9f)
}

fun sketchBodyAlphaFactor(config: BrushStrokeConfig): Float {
    val hardness = config.hardness.coerceIn(0f, 1f)
    val tipDensity = config.tipDensity.coerceIn(0.08f, 1f)
    val profileBase = when (resolveBrushRenderProfile(config)) {
        BrushEngineProfile.HB_SKETCH -> 0.62f
        BrushEngineProfile.DRAFT_2B -> 0.7f
        BrushEngineProfile.REAL_PENCIL -> 0.74f
        BrushEngineProfile.DRY_PENCIL -> 0.54f
        BrushEngineProfile.CHARCOAL -> 0.58f
        else -> 0.66f
    }
    return (profileBase + hardness * 0.08f + tipDensity * 0.06f).coerceIn(0.44f, 0.84f)
}

fun sketchCoreAlphaFactor(config: BrushStrokeConfig): Float {
    val hardness = config.hardness.coerceIn(0f, 1f)
    val textureStrength = config.textureStrength.coerceIn(0f, 1f)
    val profileBase = when (resolveBrushRenderProfile(config)) {
        BrushEngineProfile.HB_SKETCH -> 0.14f
        BrushEngineProfile.DRAFT_2B -> 0.2f
        BrushEngineProfile.REAL_PENCIL -> 0.16f
        BrushEngineProfile.DRY_PENCIL -> 0.08f
        BrushEngineProfile.CHARCOAL -> 0.06f
        else -> 0.12f
    }
    return (profileBase + hardness * 0.06f - textureStrength * 0.04f).coerceIn(0.04f, 0.26f)
}

fun sketchCoreWidthScale(config: BrushStrokeConfig): Float {
    return when (resolveBrushRenderProfile(config)) {
        BrushEngineProfile.HB_SKETCH -> 0.6f
        BrushEngineProfile.DRAFT_2B -> 0.76f
        BrushEngineProfile.REAL_PENCIL -> 0.72f
        BrushEngineProfile.DRY_PENCIL -> 0.46f
        BrushEngineProfile.CHARCOAL -> 0.4f
        else -> 0.62f
    }
}

fun sketchCoreHeightScale(config: BrushStrokeConfig): Float {
    return when (resolveBrushRenderProfile(config)) {
        BrushEngineProfile.HB_SKETCH -> 0.58f
        BrushEngineProfile.DRAFT_2B -> 0.7f
        BrushEngineProfile.REAL_PENCIL -> 0.66f
        BrushEngineProfile.DRY_PENCIL -> 0.44f
        BrushEngineProfile.CHARCOAL -> 0.36f
        else -> 0.6f
    }
}

fun sketchEdgeAlphaFactor(config: BrushStrokeConfig): Float {
    val textureStrength = config.textureStrength.coerceIn(0f, 1f)
    val profileBase = when (resolveBrushRenderProfile(config)) {
        BrushEngineProfile.HB_SKETCH -> 0.24f
        BrushEngineProfile.DRAFT_2B -> 0.3f
        BrushEngineProfile.REAL_PENCIL -> 0.2f
        BrushEngineProfile.DRY_PENCIL -> 0.42f
        BrushEngineProfile.CHARCOAL -> 0.48f
        else -> 0.26f
    }
    return (profileBase + textureStrength * 0.14f).coerceIn(0.16f, 0.66f)
}

fun sketchContinuityAlphaFactor(
    config: BrushStrokeConfig,
    gapRatio: Float
): Float {
    val hardness = config.hardness.coerceIn(0f, 1f)
    val gapClosure = (1f - gapRatio.coerceIn(0.08f, 1.2f)).coerceAtLeast(0f)
    val profileBase = when (resolveBrushRenderProfile(config)) {
        BrushEngineProfile.HB_SKETCH -> 0.08f
        BrushEngineProfile.DRAFT_2B -> 0.12f
        BrushEngineProfile.REAL_PENCIL -> 0.1f
        BrushEngineProfile.DRY_PENCIL -> 0.06f
        BrushEngineProfile.CHARCOAL -> 0.05f
        else -> 0.08f
    }
    return (profileBase + gapClosure * 0.18f + hardness * 0.04f).coerceIn(0.04f, 0.26f)
}

fun resolvedTipAngleRadians(
    config: BrushStrokeConfig,
    sample: BrushStylusSample,
    strokeAngleRadians: Float,
    x: Float = 0f,
    y: Float = 0f
): Float {
    val base = when (config.tipAngleMode) {
        BrushTipAngleMode.FIXED -> Math.toRadians(config.textureRotationAngle.toDouble()).toFloat()
        BrushTipAngleMode.STROKE_DIRECTION -> strokeAngleRadians
        BrushTipAngleMode.TILT -> if (sample.isStylus) {
            val tiltVector = atan2(
                sin(sample.orientationRadians),
                cos(sample.orientationRadians)
            )
            strokeAngleRadians + tiltVector * 0.34f + graphiteShadeProgress(config, sample) * 0.22f
        } else {
            strokeAngleRadians
        }
    }
    return when (config.tipRepeatMethod) {
        BrushTipRepeatMethod.REPEAT -> base
        BrushTipRepeatMethod.REVERSE -> if (((x + y).toInt() and 1) == 0) base else base + PI.toFloat()
        BrushTipRepeatMethod.RANDOM -> {
            val noise = sin(x * 0.37f + y * 0.19f) * 0.42f
            base + noise
        }
    }
}

fun interpolatePressure(
    start: Float,
    end: Float,
    fraction: Float
): Float {
    return (start + (end - start) * fraction).coerceIn(0.05f, 1f)
}
