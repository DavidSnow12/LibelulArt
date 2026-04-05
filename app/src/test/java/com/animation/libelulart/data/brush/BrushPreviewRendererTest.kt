package com.animation.libelulart.data.brush

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.BrushBrowserCategory
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.BrushStrokeIntervalMode
import com.animation.libelulart.model.BrushTipAngleMode
import com.animation.libelulart.model.BrushTipRepeatMethod
import com.animation.libelulart.model.BrushTextureApplicationMode
import com.animation.libelulart.model.BrushTextureBlendMode
import com.animation.libelulart.model.BrushTextureEntry
import com.animation.libelulart.model.BrushTextureSource
import com.animation.libelulart.model.BrushTiltResponseProfile
import com.animation.libelulart.model.DrawingTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BrushPreviewRendererTest {

    private val application: Application = ApplicationProvider.getApplicationContext()
    private val renderer = BrushPreviewRenderer(application)

    @Test
    fun renderPresetBitmap_sketchPresetReflectsDynamicsAndProducesVisiblePreview() {
        val hb = BrushPreset(
            id = "hb-preview",
            name = "HB Sketch",
            tool = DrawingTool.PEN,
            shape = BrushShape.PENCIL,
            size = 6f,
            opacity = 0.44f,
            flow = 0.58f,
            hardness = 0.46f,
            textureStrength = 0.82f,
            spacing = 0.04f,
            customTexturePath = null,
            brushTipReference = "asset://brushes/internal/graphite_sharp_tip.png",
            paperTextureReference = "asset://brushes/internal/paper_tooth_fine.png",
            textureApplicationMode = BrushTextureApplicationMode.PER_STAMP,
            textureBlendMode = BrushTextureBlendMode.MULTIPLY,
            tipDensity = 0.58f,
            tiltResponseProfile = BrushTiltResponseProfile.GRAPHITE_SHADE,
            adjustDensityByGap = true,
            textureDensity = 0.72f,
            strokeIntervalMode = BrushStrokeIntervalMode.FIXED,
            fixedStrokeInterval = 0.048f
        )
        val dry = hb.copy(
            id = "dry-preview",
            name = "Dry Pencil",
            brushTipReference = "asset://brushes/internal/dry_edge_tip.png",
            paperTextureReference = "asset://brushes/internal/paper_tooth_rough.png",
            hardness = 0.3f,
            textureDensity = 0.9f,
            fixedStrokeInterval = 0.09f
        )

        val hbBitmap = renderer.renderPresetBitmap(hb, BrushPreviewKind.LIBRARY_PRESET, 192, 128)
        val dryBitmap = renderer.renderPresetBitmap(dry, BrushPreviewKind.LIBRARY_PRESET, 192, 128)

        assertEquals(192, hbBitmap.width)
        assertEquals(128, hbBitmap.height)
        assertEquals(192, dryBitmap.width)
        assertEquals(128, dryBitmap.height)
        assertNotEquals(renderer.signatureFor(BrushPreviewSpec.fromPreset(hb, BrushPreviewKind.LIBRARY_PRESET)), renderer.signatureFor(BrushPreviewSpec.fromPreset(dry, BrushPreviewKind.LIBRARY_PRESET)))

        hbBitmap.recycle()
        dryBitmap.recycle()
    }

    @Test
    fun renderTextureBitmap_andToolbarPreview_coverTextureEntryAndToolbarBranches() {
        val inkEntry = BrushTextureEntry(
            id = "ink-entry",
            name = "Ink Tip",
            subtitle = "Factory ink",
            reference = "asset://brushes/ink_tip.png",
            source = BrushTextureSource.FACTORY_ASSET
        )
        val importedEntry = BrushTextureEntry(
            id = "imported-entry",
            name = "Imported Grain",
            subtitle = "Imported texture",
            reference = "asset://brushes/charcoal_tip.png",
            source = BrushTextureSource.IMPORTED
        )

        val inkBitmap = renderer.renderTextureBitmap(inkEntry, BrushPreviewKind.LIBRARY_TEXTURE, 180, 120)
        val importedBitmap = renderer.renderTextureBitmap(importedEntry, BrushPreviewKind.TOOLBAR_ICON, 96, 96)

        assertEquals(180, inkBitmap.width)
        assertEquals(120, inkBitmap.height)
        assertEquals(96, importedBitmap.width)
        assertEquals(96, importedBitmap.height)
        assertNotEquals(
            renderer.signatureFor(BrushPreviewSpec.fromTextureEntry(inkEntry, BrushPreviewKind.LIBRARY_TEXTURE)),
            renderer.signatureFor(BrushPreviewSpec.fromTextureEntry(importedEntry, BrushPreviewKind.TOOLBAR_ICON))
        )

        inkBitmap.recycle()
        importedBitmap.recycle()
    }

    @Test
    fun renderPresetBitmap_markerAndCalligraphyPreviewsProduceDistinctResults() {
        val marker = BrushPreset(
            id = "marker-preview",
            name = "Marker Fill",
            tool = DrawingTool.BRUSH,
            shape = BrushShape.MARKER,
            size = 28f,
            opacity = 0.8f,
            flow = 0.9f,
            hardness = 0.7f,
            textureStrength = 0.2f,
            spacing = 0.12f
        )
        val calligraphy = BrushPreset(
            id = "calligraphy-preview",
            name = "Script Nib",
            tool = DrawingTool.BRUSH,
            shape = BrushShape.CALLIGRAPHY,
            size = 16f,
            opacity = 0.92f,
            flow = 0.88f,
            hardness = 0.74f,
            textureStrength = 0.58f,
            spacing = 0.04f,
            customTexturePath = "asset://brushes/polyhaven_leather_tip.png"
        )

        val markerBitmap = renderer.renderPresetBitmap(marker, BrushPreviewKind.LIVE_PREVIEW, 220, 128)
        val calligraphyBitmap = renderer.renderPresetBitmap(calligraphy, BrushPreviewKind.LIVE_PREVIEW, 220, 128)

        assertEquals(220, markerBitmap.width)
        assertEquals(128, markerBitmap.height)
        assertEquals(220, calligraphyBitmap.width)
        assertEquals(128, calligraphyBitmap.height)
        assertNotEquals(
            renderer.signatureFor(BrushPreviewSpec.fromPreset(marker, BrushPreviewKind.LIVE_PREVIEW)),
            renderer.signatureFor(BrushPreviewSpec.fromPreset(calligraphy, BrushPreviewKind.LIVE_PREVIEW))
        )

        markerBitmap.recycle()
        calligraphyBitmap.recycle()
    }

    @Test
    fun fromPreset_preservesExtendedSketchFields() {
        val preset = BrushPreset(
            id = "real-pencil",
            name = "Real Pencil",
            tool = DrawingTool.PEN,
            shape = BrushShape.PENCIL,
            size = 12f,
            opacity = 0.64f,
            flow = 0.76f,
            hardness = 0.66f,
            textureStrength = 0.78f,
            spacing = 0.03f,
            brushTipReference = "asset://brushes/internal/graphite_hybrid_tip.png",
            paperTextureReference = "asset://brushes/internal/paper_tooth_mid.png",
            textureApplicationMode = BrushTextureApplicationMode.PER_STAMP,
            textureBlendMode = BrushTextureBlendMode.NORMAL,
            tipDensity = 0.66f,
            tiltResponseProfile = BrushTiltResponseProfile.GRAPHITE_SHADE,
            adjustDensityByGap = true,
            textureDensity = 0.76f,
            textureEmphasizeDensity = true,
            textureBrightness = -0.08f,
            textureContrast = 0.18f,
            textureScaleRatio = 1.04f,
            textureRotationAngle = 8f,
            strokeIntervalMode = BrushStrokeIntervalMode.FIXED,
            fixedStrokeInterval = 0.046f,
            continuousSpraying = false,
            isFavorite = true
        )

        val spec = BrushPreviewSpec.fromPreset(preset, BrushPreviewKind.LIVE_PREVIEW)

        assertEquals(BrushBrowserCategory.SKETCHING, spec.family)
        assertEquals("asset://brushes/internal/graphite_hybrid_tip.png", spec.textureReference)
        assertEquals("asset://brushes/internal/paper_tooth_mid.png", spec.paperTextureReference)
        assertTrue(spec.adjustDensityByGap)
        assertEquals(0.76f, spec.textureDensity, 0f)
        assertEquals(BrushStrokeIntervalMode.FIXED, spec.strokeIntervalMode)
        assertEquals(0.046f, spec.fixedStrokeInterval, 0f)
        assertTrue(spec.isFavorite)
    }

    @Test
    fun renderPresetBitmap_sketchPresetsRemainDistinctAcrossTipPaperAndAngleDynamics() {
        val hb = BrushPreset(
            id = "hb-dynamics",
            name = "HB Sketch",
            tool = DrawingTool.PEN,
            shape = BrushShape.PENCIL,
            size = 8f,
            opacity = 0.5f,
            flow = 0.62f,
            hardness = 0.5f,
            textureStrength = 0.76f,
            spacing = 0.03f,
            brushTipReference = "asset://brushes/internal/graphite_sharp_tip.png",
            paperTextureReference = "asset://brushes/internal/paper_tooth_fine.png",
            textureApplicationMode = BrushTextureApplicationMode.PER_STAMP,
            textureBlendMode = BrushTextureBlendMode.MULTIPLY,
            tipDensity = 0.58f,
            adjustDensityByGap = true,
            textureDensity = 0.72f,
            textureScaleRatio = 0.94f,
            strokeIntervalMode = BrushStrokeIntervalMode.FIXED,
            fixedStrokeInterval = 0.048f,
            tipAngleMode = BrushTipAngleMode.STROKE_DIRECTION,
            tipRepeatMethod = BrushTipRepeatMethod.REVERSE
        )
        val dry = hb.copy(
            id = "dry-dynamics",
            name = "Dry Pencil",
            hardness = 0.28f,
            textureStrength = 0.92f,
            brushTipReference = "asset://brushes/internal/dry_edge_tip.png",
            paperTextureReference = "asset://brushes/internal/paper_tooth_rough.png",
            textureDensity = 0.88f,
            textureScaleRatio = 1.1f,
            fixedStrokeInterval = 0.09f,
            tipAngleMode = BrushTipAngleMode.TILT,
            tipRepeatMethod = BrushTipRepeatMethod.RANDOM,
            tiltResponseProfile = BrushTiltResponseProfile.GRAPHITE_SHADE
        )

        val hbBitmap = renderer.renderPresetBitmap(hb, BrushPreviewKind.TOOLBAR_ICON, 96, 96)
        val dryBitmap = renderer.renderPresetBitmap(dry, BrushPreviewKind.TOOLBAR_ICON, 96, 96)

        assertEquals(96, hbBitmap.width)
        assertEquals(96, dryBitmap.width)
        assertNotEquals(
            renderer.signatureFor(BrushPreviewSpec.fromPreset(hb, BrushPreviewKind.TOOLBAR_ICON)),
            renderer.signatureFor(BrushPreviewSpec.fromPreset(dry, BrushPreviewKind.TOOLBAR_ICON))
        )

        hbBitmap.recycle()
        dryBitmap.recycle()
    }

    @Test
    fun renderPresetBitmap_factorySketchFamilyProducesDistinctPreviewSignatures() {
        val repository = BrushPresetRepository(application)
        val presets = repository.initializeFactoryPresets()
            .filter { it.factoryKey in setOf("hb_sketch", "draft_2b", "real_pencil", "dry_pencil", "charcoal_edge") }

        val signatures = presets.associate { preset ->
            renderer.renderPresetBitmap(preset, BrushPreviewKind.LIBRARY_PRESET, 220, 140).recycle()
            preset.name to renderer.signatureFor(BrushPreviewSpec.fromPreset(preset, BrushPreviewKind.LIBRARY_PRESET))
        }

        assertEquals(5, signatures.size)
        assertEquals(5, signatures.values.toSet().size)
    }
}
