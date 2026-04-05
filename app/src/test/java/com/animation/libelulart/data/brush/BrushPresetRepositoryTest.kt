package com.animation.libelulart.data.brush

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.BrushEngineProfile
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.BrushStrokeIntervalMode
import com.animation.libelulart.model.BrushTextureApplicationMode
import com.animation.libelulart.model.BrushTextureBlendMode
import com.animation.libelulart.model.BrushTiltResponseProfile
import com.animation.libelulart.model.DrawingTool
import java.io.File
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BrushPresetRepositoryTest {

    private val application: Application = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        File(application.filesDir, BrushPresetRepository.BRUSH_PRESETS_JSON).delete()
        File(application.filesDir, BrushTextureStorage.TEXTURE_DIRECTORY_NAME).deleteRecursively()
    }

    @Test
    fun saveAndReload_roundTripPreservesPresetValues() {
        val writer = BrushPresetRepository(application)
        val preset = BrushPreset(
            name = "Inker",
            color = 0xFF112233.toInt(),
            tool = DrawingTool.BRUSH,
            size = 23f,
            opacity = 0.62f,
            flow = 0.71f,
            hardness = 0.64f,
            textureStrength = 0.83f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = true,
            stabilization = 0.44f,
            smoothing = 0.31f,
            shape = BrushShape.MARKER,
            spacing = 0.18f,
            customTexturePath = File(application.filesDir, "brush_textures/example.png").absolutePath,
            brushTipReference = "asset://brushes/internal/graphite_sharp_tip.png",
            paperTextureReference = "asset://brushes/internal/paper_tooth_fine.png",
            textureApplicationMode = BrushTextureApplicationMode.PER_STAMP,
            textureBlendMode = BrushTextureBlendMode.MULTIPLY,
            tipDensity = 0.58f,
            tiltResponseProfile = BrushTiltResponseProfile.GRAPHITE_SHADE,
            adjustDensityByGap = true,
            textureDensity = 0.76f,
            strokeIntervalMode = BrushStrokeIntervalMode.FIXED,
            fixedStrokeInterval = 0.052f
        )

        writer.savePreset(preset)

        val loaded = BrushPresetRepository(application).loadPresets().single()

        assertEquals(preset.name, loaded.name)
        assertEquals(preset.color, loaded.color)
        assertEquals(preset.tool, loaded.tool)
        assertEquals(preset.size, loaded.size)
        assertEquals(preset.opacity, loaded.opacity)
        assertEquals(preset.flow, loaded.flow)
        assertEquals(preset.hardness, loaded.hardness)
        assertEquals(preset.textureStrength, loaded.textureStrength)
        assertEquals(preset.pressureSizeEnabled, loaded.pressureSizeEnabled)
        assertEquals(preset.pressureOpacityEnabled, loaded.pressureOpacityEnabled)
        assertEquals(preset.stabilization, loaded.stabilization)
        assertEquals(preset.smoothing, loaded.smoothing)
        assertEquals(preset.shape, loaded.shape)
        assertEquals(preset.spacing, loaded.spacing)
        assertEquals(preset.customTexturePath, loaded.customTexturePath)
        assertEquals(preset.brushTipReference, loaded.brushTipReference)
        assertEquals(preset.paperTextureReference, loaded.paperTextureReference)
        assertEquals(preset.textureApplicationMode, loaded.textureApplicationMode)
        assertEquals(preset.textureBlendMode, loaded.textureBlendMode)
        assertEquals(preset.tipDensity, loaded.tipDensity)
        assertEquals(preset.tiltResponseProfile, loaded.tiltResponseProfile)
        assertEquals(preset.adjustDensityByGap, loaded.adjustDensityByGap)
        assertEquals(preset.textureDensity, loaded.textureDensity)
        assertEquals(preset.strokeIntervalMode, loaded.strokeIntervalMode)
        assertEquals(preset.fixedStrokeInterval, loaded.fixedStrokeInterval)
        assertTrue(loaded.id.isNotBlank())
    }

    @Test
    fun renamePreset_rejectsEmptyNames() {
        val repository = BrushPresetRepository(application)
        val preset = repository.savePreset(BrushPreset(name = "Sketch")).single()

        try {
            repository.renamePreset(preset.id, "   ")
            fail("Expected renamePreset to reject blank names")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message?.contains("no puede estar vacio") == true)
        }
    }

    @Test
    fun renamePreset_resolvesNameConflictsWithReadableSuffix() {
        val repository = BrushPresetRepository(application)
        val first = repository.savePreset(BrushPreset(name = "Sketch")).single()
        val second = repository.savePreset(BrushPreset(name = "Marker")).first { it.name.startsWith("Marker") }

        val updated = repository.renamePreset(second.id, first.name)
        val renamed = updated.first { it.id == second.id }

        assertEquals("Sketch (2)", renamed.name)
    }

    @Test
    fun exportPresets_writesVersionedJsonWithExpectedFields() {
        val repository = BrushPresetRepository(application)
        repository.savePreset(
            BrushPreset(
                id = "preset-1",
                name = "Studio Brush",
                tool = DrawingTool.BRUSH,
                shape = BrushShape.AIRBRUSH,
                spacing = 0.21f,
                engineProfile = BrushEngineProfile.BRUSH_PEN,
                brushTipReference = "asset://brushes/internal/graphite_blunt_tip.png",
                paperTextureReference = "asset://brushes/internal/paper_tooth_rough.png",
                textureApplicationMode = BrushTextureApplicationMode.PER_STAMP,
                textureBlendMode = BrushTextureBlendMode.MULTIPLY,
                tipDensity = 0.63f,
                tiltResponseProfile = BrushTiltResponseProfile.GRAPHITE_SHADE,
                adjustDensityByGap = true,
                textureDensity = 0.84f,
                strokeIntervalMode = BrushStrokeIntervalMode.FIXED,
                fixedStrokeInterval = 0.061f,
                isFavorite = true
            )
        )

        val payload = JSONObject(repository.exportPresets())
        val preset = payload.getJSONArray("presets").getJSONObject(0)

        assertEquals(2, payload.getInt("version"))
        assertEquals("preset-1", preset.getString("id"))
        assertEquals("Studio Brush", preset.getString("name"))
        assertEquals("AIRBRUSH", preset.getString("shape"))
        assertEquals("BRUSH", preset.getString("tool"))
        assertEquals("BRUSH_PEN", preset.getString("engineProfile"))
        assertTrue(preset.getBoolean("isFavorite"))
        assertTrue(preset.has("flow"))
        assertTrue(preset.has("hardness"))
        assertTrue(preset.has("textureStrength"))
        assertEquals("asset://brushes/internal/graphite_blunt_tip.png", preset.getString("brushTipReference"))
        assertEquals("asset://brushes/internal/paper_tooth_rough.png", preset.getString("paperTextureReference"))
        assertEquals("PER_STAMP", preset.getString("textureApplicationMode"))
        assertEquals("MULTIPLY", preset.getString("textureBlendMode"))
        assertEquals(0.63, preset.getDouble("tipDensity"), 0.0001)
        assertEquals("GRAPHITE_SHADE", preset.getString("tiltResponseProfile"))
        assertTrue(preset.getBoolean("adjustDensityByGap"))
        assertEquals(0.84, preset.getDouble("textureDensity"), 0.0001)
        assertEquals("FIXED", preset.getString("strokeIntervalMode"))
        assertEquals(0.061, preset.getDouble("fixedStrokeInterval"), 0.0001)
    }

    @Test
    fun importPresets_mergesConflictsRegeneratesIdsAndSkipsInvalidEntries() {
        val repository = BrushPresetRepository(application)
        val existing = repository.savePreset(
            BrushPreset(
                id = "shared-id",
                name = "Sketch",
                tool = DrawingTool.PEN
            )
        ).single()

        val result = repository.importPresets(
            """
            {
              "version": 1,
              "presets": [
                {
                  "id": "shared-id",
                  "name": "Sketch",
                  "tool": "PEN",
                  "shape": "ROUND"
                },
                {
                  "id": "fresh-id",
                  "name": "Marker Wash",
                  "tool": "BRUSH",
                  "shape": "MARKER",
                  "size": 18
                },
                "broken-entry",
                {
                  "id": "invalid-name",
                  "name": "   ",
                  "tool": "PEN"
                }
              ]
            }
            """.trimIndent()
        )

        val loaded = repository.loadPresets()
        val importedConflict = loaded.first { it.name == "Sketch (2)" }
        val importedFresh = loaded.first { it.id == "fresh-id" }

        assertEquals(2, result.imported)
        assertEquals(1, result.renamed)
        assertEquals(2, result.skipped)
        assertEquals(3, loaded.size)
        assertEquals(existing.id, loaded.first { it.name == "Sketch" }.id)
        assertNotEquals(existing.id, importedConflict.id)
        assertEquals(DrawingTool.BRUSH, importedFresh.tool)
        assertEquals(BrushShape.MARKER, importedFresh.shape)
    }

    @Test
    fun initializeFactoryPresets_seedsOnlySixVisibleFactorySlotsAndDoesNotDuplicate() {
        val repository = BrushPresetRepository(application)

        val first = repository.initializeFactoryPresets()
        val second = repository.initializeFactoryPresets()

        assertEquals(6, first.count { it.isFactoryPreset })
        assertEquals(6, second.count { it.isFactoryPreset })
        assertEquals(first.map { it.id }, second.map { it.id })
        assertEquals(
            listOf("hb_sketch", "real_pencil", "clean_liner", "g_pen", "brush_pen", "marker_fill"),
            first.mapNotNull { it.factoryKey }
        )
        assertEquals("Ink Default", first.first { it.factoryKey == "clean_liner" }.name)
        assertEquals(BrushEngineProfile.REAL_PENCIL, first.first { it.factoryKey == "real_pencil" }.engineProfile)
        assertEquals(BrushShape.MARKER, first.first { it.factoryKey == "marker_fill" }.shape)
    }

    @Test
    fun initializeFactoryPresets_prunesRetiredAndUserPresetsDuringSanitization() {
        val presetFile = File(application.filesDir, BrushPresetRepository.BRUSH_PRESETS_JSON)
        presetFile.writeText(
            """
            {
              "version": 2,
              "presets": [
                {
                  "id": "factory-hb_sketch",
                  "name": "HB Sketch",
                  "tool": "PEN",
                  "shape": "PENCIL",
                  "factoryKey": "hb_sketch"
                },
                {
                  "id": "legacy-dry",
                  "name": "Dry Marker",
                  "tool": "BRUSH",
                  "shape": "MARKER",
                  "factoryKey": "dry_marker"
                },
                {
                  "id": "user-1",
                  "name": "User Brush",
                  "tool": "BRUSH",
                  "shape": "ROUND"
                }
              ]
            }
            """.trimIndent()
        )

        val initialized = BrushPresetRepository(application).initializeFactoryPresets()

        assertEquals(6, initialized.size)
        assertTrue(initialized.all { it.factoryKey in setOf("hb_sketch", "real_pencil", "clean_liner", "g_pen", "brush_pen", "marker_fill") })
        assertFalse(initialized.any { it.id == "user-1" })
        assertFalse(initialized.any { it.factoryKey == "dry_marker" })
    }

    @Test
    fun updateFactorySlot_persistsEditableOverridesOnlyForTargetSlot() {
        val repository = BrushPresetRepository(application)
        val initial = repository.initializeFactoryPresets()
        val hb = initial.first { it.factoryKey == "hb_sketch" }
        val real = initial.first { it.factoryKey == "real_pencil" }

        val updated = repository.updateFactorySlot(
            hb.copy(
                size = hb.size + 3f,
                flow = 0.77f,
                hardness = 0.81f,
                brushTipReference = "asset://brushes/internal/graphite_hybrid_tip.png",
                paperTextureReference = "asset://brushes/internal/paper_tooth_mid.png"
            )
        )

        val updatedHb = updated.first { it.factoryKey == "hb_sketch" }
        val untouchedReal = updated.first { it.factoryKey == "real_pencil" }

        assertEquals(hb.size + 3f, updatedHb.size)
        assertEquals(0.77f, updatedHb.flow)
        assertEquals(0.81f, updatedHb.hardness)
        assertEquals("asset://brushes/internal/graphite_hybrid_tip.png", updatedHb.brushTipReference)
        assertEquals("asset://brushes/internal/paper_tooth_mid.png", updatedHb.paperTextureReference)
        assertEquals(real.size, untouchedReal.size)
        assertEquals(real.brushTipReference, untouchedReal.brushTipReference)
    }

    @Test
    fun resetFactoryPreset_restoresDefaultValuesForSlot() {
        val repository = BrushPresetRepository(application)
        val initial = repository.initializeFactoryPresets()
        val hb = initial.first { it.factoryKey == "hb_sketch" }

        repository.updateFactorySlot(
            hb.copy(
                size = 22f,
                flow = 0.91f,
                brushTipReference = "asset://brushes/internal/graphite_hybrid_tip.png"
            )
        )

        val reset = repository.resetFactoryPreset("hb_sketch")
        val resetHb = reset.first { it.factoryKey == "hb_sketch" }

        assertEquals(hb.size, resetHb.size)
        assertEquals(hb.flow, resetHb.flow)
        assertEquals(hb.brushTipReference, resetHb.brushTipReference)
        assertEquals(hb.paperTextureReference, resetHb.paperTextureReference)
    }

    @Test
    fun factoryPresets_cannotBeRenamedOrDeleted() {
        val repository = BrushPresetRepository(application)
        val factoryPreset = repository.initializeFactoryPresets().first { it.isFactoryPreset }

        try {
            repository.renamePreset(factoryPreset.id, "Otro")
            fail("Expected renamePreset to reject factory presets")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message?.contains("fabrica") == true)
        }

        try {
            repository.deletePreset(factoryPreset.id)
            fail("Expected deletePreset to reject factory presets")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message?.contains("fabrica") == true)
        }
    }

    @Test
    fun importPresets_omitsReservedFactoryEntriesFromExternalPayload() {
        val repository = BrushPresetRepository(application)
        repository.initializeFactoryPresets()

        val result = repository.importPresets(
            """
            {
              "version": 1,
              "presets": [
                {
                  "id": "external-factory",
                  "name": "Clone Brush",
                  "tool": "PEN",
                  "shape": "ROUND",
                  "factoryKey": "draft_2b",
                  "customTexturePath": "asset://brushes/pencil_tip.png"
                }
              ]
            }
            """.trimIndent()
        )

        assertEquals(0, result.imported)
        assertEquals(1, result.skipped)
        assertTrue(repository.loadPresets().none { it.id == "external-factory" })
    }

    @Test
    fun loadPresets_acceptsLegacyFactoryKeysWithoutMigration() {
        val presetFile = File(application.filesDir, BrushPresetRepository.BRUSH_PRESETS_JSON)
        presetFile.writeText(
            """
            {
              "version": 1,
              "presets": [
                {
                  "id": "legacy-1",
                  "name": "Legacy Inker",
                  "tool": "PEN",
                  "shape": "ROUND",
                  "factoryKey": "hb_pencil",
                  "customTexturePath": "asset://brushes/pencil_tip.png"
                }
              ]
            }
            """.trimIndent()
        )

        val loaded = BrushPresetRepository(application).loadPresets().single()

        assertEquals("legacy-1", loaded.id)
        assertEquals("Legacy Inker", loaded.name)
        assertEquals("asset://brushes/pencil_tip.png", loaded.customTexturePath)
        assertFalse(loaded.isFavorite)
        assertNull(loaded.factoryKey)
    }

    @Test
    fun updateFavorite_persistsFavoriteFlagWithoutBreakingLegacyOrder() {
        val repository = BrushPresetRepository(application)
        val preset = repository.savePreset(BrushPreset(name = "Sketch")).single()

        val updated = repository.updateFavorite(preset.id, true).single { it.id == preset.id }
        val reloaded = BrushPresetRepository(application).loadPresets().single { it.id == preset.id }

        assertTrue(updated.isFavorite)
        assertTrue(reloaded.isFavorite)
    }
}
