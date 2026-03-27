package com.animation.libelulart.data.brush

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DrawingTool
import java.io.File
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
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
            pressureSizeEnabled = false,
            pressureOpacityEnabled = true,
            stabilization = 0.44f,
            smoothing = 0.31f,
            shape = BrushShape.MARKER,
            spacing = 0.18f,
            customTexturePath = File(application.filesDir, "brush_textures/example.png").absolutePath
        )

        writer.savePreset(preset)

        val reader = BrushPresetRepository(application)
        val loaded = reader.loadPresets().single()

        assertEquals(preset.name, loaded.name)
        assertEquals(preset.color, loaded.color)
        assertEquals(preset.tool, loaded.tool)
        assertEquals(preset.size, loaded.size)
        assertEquals(preset.opacity, loaded.opacity)
        assertEquals(preset.pressureSizeEnabled, loaded.pressureSizeEnabled)
        assertEquals(preset.pressureOpacityEnabled, loaded.pressureOpacityEnabled)
        assertEquals(preset.stabilization, loaded.stabilization)
        assertEquals(preset.smoothing, loaded.smoothing)
        assertEquals(preset.shape, loaded.shape)
        assertEquals(preset.spacing, loaded.spacing)
        assertEquals(preset.customTexturePath, loaded.customTexturePath)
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
                spacing = 0.21f
            )
        )

        val payload = JSONObject(repository.exportPresets())
        val preset = payload.getJSONArray("presets").getJSONObject(0)

        assertEquals(1, payload.getInt("version"))
        assertEquals("preset-1", preset.getString("id"))
        assertEquals("Studio Brush", preset.getString("name"))
        assertEquals("AIRBRUSH", preset.getString("shape"))
        assertEquals("BRUSH", preset.getString("tool"))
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
    fun initializeFactoryPresets_seedsExactlyEightAndDoesNotDuplicate() {
        val repository = BrushPresetRepository(application)

        val first = repository.initializeFactoryPresets()
        val second = repository.initializeFactoryPresets()

        assertEquals(8, first.count { it.isFactoryPreset })
        assertEquals(8, second.count { it.isFactoryPreset })
        assertEquals(first.map { it.id }, second.map { it.id })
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
                  "factoryKey": "hb_pencil",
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
        assertNull(loaded.factoryKey)
    }
}
