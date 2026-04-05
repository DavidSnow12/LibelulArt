package com.animation.libelulart.data.brush

import com.animation.libelulart.model.BrushEngineProfile
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.BrushStrokeIntervalMode
import com.animation.libelulart.model.BrushTipAngleMode
import com.animation.libelulart.model.BrushTipRepeatMethod
import com.animation.libelulart.model.DrawingTool
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class BrushStrokeDynamicsTest {

    @Test
    fun largeBrushSizes_expandStrokeWidthBeyondLegacyFeel() {
        val config = BrushStrokeConfig(
            tool = DrawingTool.BRUSH,
            shape = BrushShape.MARKER,
            size = 160f,
            opacity = 1f,
            flow = 1f,
            hardness = 0.8f,
            textureStrength = 0.8f,
            spacing = 0.08f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            hasTexture = false
        )

        val state = createDynamicStrokeState(config, pressure = 1f)

        assertTrue(state.strokeWidth > 220f)
    }

    @Test
    fun largeBrushTexturedSpacing_staysCompressedEnoughForContinuity() {
        val config = BrushStrokeConfig(
            tool = DrawingTool.BRUSH,
            shape = BrushShape.MARKER,
            size = 160f,
            opacity = 1f,
            flow = 1f,
            hardness = 0.8f,
            textureStrength = 1f,
            spacing = 0.3f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = false,
            hasTexture = true
        )

        val state = createDynamicStrokeState(config, pressure = 1f)
        val footprint = effectiveStampFootprint(config, state.strokeWidth)
        val spacing = spacingDistance(config, state.strokeWidth)

        assertTrue(spacing < footprint * 0.55f)
    }

    @Test
    fun zeroSpacing_texturedBrushUsesVeryTightContinuityStep() {
        val config = BrushStrokeConfig(
            tool = DrawingTool.BRUSH,
            shape = BrushShape.ROUND,
            size = 48f,
            opacity = 1f,
            flow = 0.92f,
            hardness = 0.74f,
            textureStrength = 1f,
            spacing = 0f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = true,
            hasTexture = true
        )

        val state = createDynamicStrokeState(config, pressure = 1f)
        val footprint = effectiveStampFootprint(config, state.strokeWidth)
        val step = continuousTexturedStepDistance(config, state.strokeWidth)

        assertTrue(step < footprint * 0.07f)
    }

    @Test
    fun flowHardnessAndTextureStrengthProduceDistinctDynamicsSignals() {
        val base = BrushStrokeConfig(
            tool = DrawingTool.BRUSH,
            shape = BrushShape.ROUND,
            size = 24f,
            opacity = 0.9f,
            flow = 1f,
            hardness = 1f,
            textureStrength = 1f,
            spacing = 0f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            hasTexture = true
        )
        val softer = base.copy(flow = 0.42f, hardness = 0.35f, textureStrength = 0.28f)

        val strongState = createDynamicStrokeState(base, pressure = 1f)
        val softState = createDynamicStrokeState(softer, pressure = 1f)

        assertTrue(softState.alpha < strongState.alpha)
        assertTrue(brushEdgeSoftness(softer, softState.strokeWidth) > brushEdgeSoftness(base, strongState.strokeWidth))
        assertTrue(textureInkAlphaFactor(softer) < textureInkAlphaFactor(base))
        assertEquals(0f, effectiveBrushSpacing(base), 0f)
    }

    @Test
    fun explicitEngineProfiles_driveDistinctStrokeIdentity() {
        val sketchConfig = BrushStrokeConfig(
            tool = DrawingTool.PEN,
            shape = BrushShape.PENCIL,
            size = 18f,
            opacity = 0.88f,
            flow = 0.72f,
            hardness = 0.54f,
            textureStrength = 0.84f,
            spacing = 0.08f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = true,
            hasTexture = true,
            engineProfile = BrushEngineProfile.HB_SKETCH
        )
        val technicalConfig = sketchConfig.copy(
            shape = BrushShape.ROUND,
            hardness = 0.9f,
            textureStrength = 0.12f,
            engineProfile = BrushEngineProfile.TECHNICAL_PEN
        )

        val sketchState = createDynamicStrokeState(sketchConfig, pressure = 0.58f)
        val technicalState = createDynamicStrokeState(technicalConfig, pressure = 0.58f)

        assertEquals(BrushEngineProfile.HB_SKETCH, sketchState.profile)
        assertEquals(BrushEngineProfile.TECHNICAL_PEN, technicalState.profile)
        assertTrue(sketchState.alpha < technicalState.alpha)
        assertNotEquals(sketchState.strokeWidth, technicalState.strokeWidth)
    }

    @Test
    fun stylusSpeed_thinsProfessionalPenProfiles() {
        val config = BrushStrokeConfig(
            tool = DrawingTool.PEN,
            shape = BrushShape.ROUND,
            size = 14f,
            opacity = 1f,
            flow = 1f,
            hardness = 0.92f,
            textureStrength = 0.2f,
            spacing = 0.04f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = false,
            hasTexture = false,
            engineProfile = BrushEngineProfile.G_PEN
        )

        val slow = createDynamicStrokeState(
            config = config,
            sample = BrushStylusSample(
                pressure = 0.72f,
                speed = 8f,
                toolType = BrushInputToolType.STYLUS
            )
        )
        val fast = createDynamicStrokeState(
            config = config,
            sample = BrushStylusSample(
                pressure = 0.72f,
                speed = 220f,
                toolType = BrushInputToolType.STYLUS
            )
        )

        assertTrue(fast.strokeWidth < slow.strokeWidth)
    }

    @Test
    fun neutralStylusFallback_matchesPressureOnlyPath() {
        val config = BrushStrokeConfig(
            tool = DrawingTool.BRUSH,
            shape = BrushShape.PENCIL,
            size = 22f,
            opacity = 0.84f,
            flow = 0.76f,
            hardness = 0.5f,
            textureStrength = 0.9f,
            spacing = 0.02f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = true,
            hasTexture = true,
            engineProfile = BrushEngineProfile.REAL_PENCIL
        )

        val pressureOnly = createDynamicStrokeState(config, pressure = 0.57f)
        val neutralSample = createDynamicStrokeState(
            config = config,
            sample = BrushStylusSample.Neutral.copy(pressure = 0.57f)
        )

        assertEquals(pressureOnly.profile, neutralSample.profile)
        assertEquals(pressureOnly.strokeWidth, neutralSample.strokeWidth, 0.0001f)
        assertEquals(pressureOnly.alpha, neutralSample.alpha)
    }

    @Test
    fun textureHelpers_stayNeutralWithoutStylusAndRespondToOrientation() {
        val config = BrushStrokeConfig(
            tool = DrawingTool.PEN,
            shape = BrushShape.PENCIL,
            size = 20f,
            opacity = 0.9f,
            flow = 0.8f,
            hardness = 0.48f,
            textureStrength = 0.94f,
            spacing = 0.04f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = true,
            hasTexture = true,
            engineProfile = BrushEngineProfile.DRY_PENCIL
        )

        val neutralRotation = textureRotationOffset(config, BrushStylusSample.Neutral, x = 9f, y = 11f)
        val neutralOffset = textureStampOffset(config, BrushStylusSample.Neutral, stampSize = 18f, x = 9f, y = 11f)
        val stylusSample = BrushStylusSample(
            pressure = 0.7f,
            speed = 46f,
            orientationRadians = 0.62f,
            tiltRadians = 0.8f,
            toolType = BrushInputToolType.STYLUS
        )

        assertEquals(
            neutralRotation,
            textureRotationOffset(
                config,
                BrushStylusSample(pressure = 1f, toolType = BrushInputToolType.FINGER),
                x = 9f,
                y = 11f
            ),
            0.0001f
        )
        val neutralOffsetAgain = textureStampOffset(
            config,
            BrushStylusSample(pressure = 1f, toolType = BrushInputToolType.FINGER),
            stampSize = 18f,
            x = 9f,
            y = 11f
        )
        assertEquals(neutralOffset.first, neutralOffsetAgain.first, 0.0001f)
        assertEquals(neutralOffset.second, neutralOffsetAgain.second, 0.0001f)
        assertTrue(textureRotationOffset(config, stylusSample, x = 9f, y = 11f) > neutralRotation)
        val stylusOffset = textureStampOffset(config, stylusSample, stampSize = 18f, x = 9f, y = 11f)
        assertTrue(kotlin.math.abs(stylusOffset.first) > 0.01f || kotlin.math.abs(stylusOffset.second) > 0.01f)
    }

    @Test
    fun fixedStrokeIntervalAndGapCompensation_reduceDensityForTightSketchSpacing() {
        val config = BrushStrokeConfig(
            tool = DrawingTool.PEN,
            shape = BrushShape.PENCIL,
            size = 14f,
            opacity = 0.88f,
            flow = 0.7f,
            hardness = 0.5f,
            textureStrength = 0.86f,
            spacing = 0f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = true,
            hasTexture = true,
            adjustDensityByGap = true,
            strokeIntervalMode = BrushStrokeIntervalMode.FIXED,
            fixedStrokeInterval = 0.04f,
            engineProfile = BrushEngineProfile.HB_SKETCH
        )

        val state = createDynamicStrokeState(config, pressure = 0.7f)
        val gapRatio = resolvedGapRatio(config, state.strokeWidth)
        val compensated = resolvedTipDensity(config, BrushStylusSample(pressure = 0.7f), gapRatio)
        val uncompensated = resolvedTipDensity(config.copy(adjustDensityByGap = false), BrushStylusSample(pressure = 0.7f), gapRatio)

        assertTrue(resolvedStrokeIntervalDistance(config, state.strokeWidth) > 0f)
        assertTrue(gapRatio < 0.5f)
        assertTrue(compensated < uncompensated)
    }

    @Test
    fun textureToneAndTipAngle_followExtendedCspStyleParameters() {
        val stylusSample = BrushStylusSample(
            pressure = 0.74f,
            speed = 42f,
            orientationRadians = 0.56f,
            tiltRadians = 0.82f,
            toolType = BrushInputToolType.STYLUS
        )
        val config = BrushStrokeConfig(
            tool = DrawingTool.PEN,
            shape = BrushShape.PENCIL,
            size = 16f,
            opacity = 0.84f,
            flow = 0.7f,
            hardness = 0.38f,
            textureStrength = 0.92f,
            spacing = 0.04f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = true,
            hasTexture = true,
            textureDensity = 0.84f,
            textureEmphasizeDensity = true,
            textureBrightness = -0.12f,
            textureContrast = 0.2f,
            textureScaleRatio = 1.18f,
            textureRotationAngle = 12f,
            tipAngleMode = BrushTipAngleMode.TILT,
            tipRepeatMethod = BrushTipRepeatMethod.RANDOM,
            tiltResponseProfile = com.animation.libelulart.model.BrushTiltResponseProfile.GRAPHITE_SHADE,
            engineProfile = BrushEngineProfile.DRY_PENCIL
        )

        val toneAlpha = resolvedTextureToneAlpha(config)
        val textureDensity = resolvedTextureDensity(config, stylusSample)
        val angle = resolvedTipAngleRadians(config, stylusSample, strokeAngleRadians = 0.2f, x = 14f, y = 9f)
        val fixedAngle = resolvedTipAngleRadians(
            config.copy(
                tipAngleMode = BrushTipAngleMode.FIXED,
                tipRepeatMethod = BrushTipRepeatMethod.REPEAT
            ),
            stylusSample,
            strokeAngleRadians = 0.2f,
            x = 14f,
            y = 9f
        )

        assertTrue(toneAlpha > 0.2f)
        assertTrue(textureDensity > 0.84f)
        assertNotEquals(fixedAngle, angle)
    }

    @Test
    fun sketchAlphaHelpers_keepRealPencilFullerAndDryPencilMoreBroken() {
        val realPencil = BrushStrokeConfig(
            tool = DrawingTool.PEN,
            shape = BrushShape.PENCIL,
            size = 16f,
            opacity = 0.82f,
            flow = 0.72f,
            hardness = 0.66f,
            textureStrength = 0.74f,
            spacing = 0.03f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = true,
            hasTexture = true,
            tipDensity = 0.64f,
            engineProfile = BrushEngineProfile.REAL_PENCIL
        )
        val dryPencil = realPencil.copy(
            hardness = 0.34f,
            textureStrength = 1f,
            tipDensity = 0.46f,
            engineProfile = BrushEngineProfile.DRY_PENCIL
        )

        val realGapRatio = resolvedGapRatio(realPencil, 12f)
        val dryGapRatio = resolvedGapRatio(dryPencil.copy(fixedStrokeInterval = 0.09f, strokeIntervalMode = BrushStrokeIntervalMode.FIXED), 12f)

        assertTrue(sketchBodyAlphaFactor(realPencil) > sketchBodyAlphaFactor(dryPencil))
        assertTrue(sketchCoreAlphaFactor(realPencil) > sketchCoreAlphaFactor(dryPencil))
        assertTrue(sketchCoreWidthScale(realPencil) > sketchCoreWidthScale(dryPencil))
        assertTrue(sketchCoreHeightScale(realPencil) > sketchCoreHeightScale(dryPencil))
        assertTrue(sketchEdgeAlphaFactor(dryPencil) > sketchEdgeAlphaFactor(realPencil))
        assertTrue(sketchContinuityAlphaFactor(realPencil, realGapRatio) > 0.05f)
        assertTrue(sketchContinuityAlphaFactor(dryPencil, dryGapRatio) < sketchContinuityAlphaFactor(realPencil, realGapRatio))
    }

    @Test
    fun allEngineProfiles_resolveDynamicsWithoutFallingBackToSharedBehavior() {
        BrushEngineProfile.entries.forEach { profile ->
            val (tool, shape) = when (profile) {
                BrushEngineProfile.HB_SKETCH,
                BrushEngineProfile.DRAFT_2B,
                BrushEngineProfile.REAL_PENCIL,
                BrushEngineProfile.DRY_PENCIL,
                BrushEngineProfile.CLEAN_LINER,
                BrushEngineProfile.TECHNICAL_PEN,
                BrushEngineProfile.G_PEN,
                BrushEngineProfile.TURNIP_PEN -> DrawingTool.PEN to if (profile.name.contains("PENCIL") || profile.name.contains("SKETCH")) BrushShape.PENCIL else BrushShape.ROUND

                BrushEngineProfile.CHARCOAL -> DrawingTool.PEN to BrushShape.PENCIL
                BrushEngineProfile.BRUSH_PEN,
                BrushEngineProfile.SCRIPT_NIB -> DrawingTool.BRUSH to BrushShape.CALLIGRAPHY
                BrushEngineProfile.STUDIO_BRUSH -> DrawingTool.BRUSH to BrushShape.ROUND
                BrushEngineProfile.MARKER_FILL,
                BrushEngineProfile.DRY_MARKER -> DrawingTool.BRUSH to BrushShape.MARKER
            }
            val config = BrushStrokeConfig(
                tool = tool,
                shape = shape,
                size = 18f,
                opacity = 0.86f,
                flow = 0.78f,
                hardness = 0.62f,
                textureStrength = 0.74f,
                spacing = 0.08f,
                pressureSizeEnabled = true,
                pressureOpacityEnabled = true,
                hasTexture = true,
                engineProfile = profile
            )
            val state = createDynamicStrokeState(config, pressure = 0.68f)
            val spacing = spacingDistance(config, state.strokeWidth)
            val footprint = effectiveStampFootprint(config, state.strokeWidth)
            val continuity = continuousTexturedStepDistance(config, state.strokeWidth)
            val softness = brushEdgeSoftness(
                config,
                state.strokeWidth,
                BrushStylusSample(pressure = 0.68f, tiltRadians = 0.6f, toolType = BrushInputToolType.STYLUS)
            )

            assertEquals(profile, state.profile)
            assertTrue(state.strokeWidth > 0f)
            assertTrue(spacing > 0f)
            assertTrue(footprint > 0f)
            assertTrue(continuity > 0f)
            assertTrue(softness >= 0f)
        }
    }
}
