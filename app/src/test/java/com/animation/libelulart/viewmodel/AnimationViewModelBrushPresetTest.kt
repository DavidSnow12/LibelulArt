package com.animation.libelulart.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.data.brush.BrushPresetRepository
import com.animation.libelulart.data.brush.BrushPresetThumbnailStorage
import com.animation.libelulart.data.brush.BrushTextureThumbnailStorage
import com.animation.libelulart.data.brush.BrushTextureStorage
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushTextureEntry
import com.animation.libelulart.model.BrushTextureSource
import com.animation.libelulart.model.BrushBrowserCategory
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.browserCategory
import java.io.File
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnimationViewModelBrushPresetTest {

    private val application: Application = ApplicationProvider.getApplicationContext()

    private fun userPresets(viewModel: AnimationViewModel) = viewModel.brushPresets.filterNot { it.isFactoryPreset }
    @After
    fun tearDown() {
        val cleanup = AnimationViewModel(application)
        cleanup.availableProjects.toList().forEach { cleanup.deleteProjectById(it.id) }
        File(application.filesDir, BrushPresetRepository.BRUSH_PRESETS_JSON).delete()
        File(application.filesDir, BrushPresetThumbnailStorage.THUMBNAIL_DIRECTORY_NAME).deleteRecursively()
        File(application.filesDir, BrushTextureStorage.TEXTURE_DIRECTORY_NAME).deleteRecursively()
        File(application.filesDir, BrushTextureThumbnailStorage.THUMBNAIL_DIRECTORY_NAME).deleteRecursively()
    }

    @Test
    fun savePresetAndReloadSession_preservesGlobalBrushLibrary() {
        val writer = AnimationViewModel(application)
        writer.selectTool(DrawingTool.BRUSH)
        writer.setBrushColor(0xFFAA5500.toInt())
        writer.updateBrushSize(18f)
        writer.updateBrushOpacity(0.55f)
        writer.setPressureSizeEnabled(false)
        writer.setPressureOpacityEnabled(false)
        writer.updateBrushStabilization(0.42f)
        writer.updateBrushSmoothing(0.24f)
        writer.updateBrushSpacing(0.16f)
        writer.setBrushShape(BrushShape.CALLIGRAPHY)

        writer.saveCurrentAsPreset("Studio Brush")
        assertEquals(1, userPresets(writer).size)

        val reader = AnimationViewModel(application)
        val loaded = userPresets(reader).single()

        assertEquals("Studio Brush", loaded.name)
        assertEquals(DrawingTool.BRUSH, loaded.tool)
        assertEquals(18f, loaded.size)
        assertEquals(0.55f, loaded.opacity)
        assertFalse(loaded.pressureSizeEnabled)
        assertFalse(loaded.pressureOpacityEnabled)
        assertEquals(0.42f, loaded.stabilization)
        assertEquals(0.24f, loaded.smoothing)
        assertEquals(0.16f, loaded.spacing)
        assertEquals(BrushShape.CALLIGRAPHY, loaded.shape)
    }

    @Test
    fun init_generatesPersistentFactoryThumbnailCache() {
        val viewModel = AnimationViewModel(application)

        val factoryPaths = viewModel.brushPresets
            .filter { it.isFactoryPreset }
            .mapNotNull { preset -> viewModel.brushPresetThumbnailPaths[preset.id] }

        assertEquals(8, factoryPaths.size)
        assertTrue(factoryPaths.all { path -> File(path).exists() })
    }

    @Test
    fun savePreset_persistsThumbnailPathAcrossViewModelReload() {
        val writer = AnimationViewModel(application)
        writer.selectTool(DrawingTool.BRUSH)
        writer.setBrushShape(BrushShape.CALLIGRAPHY)
        writer.updateBrushSize(20f)
        writer.saveCurrentAsPreset("Signature Brush")

        val savedPreset = userPresets(writer).single()
        val thumbnailPath = writer.brushPresetThumbnailPaths[savedPreset.id]
        assertNotNull(thumbnailPath)
        assertTrue(File(requireNotNull(thumbnailPath)).exists())

        val reader = AnimationViewModel(application)
        val reloadedPreset = userPresets(reader).single { it.name == "Signature Brush" }
        val reloadedPath = reader.brushPresetThumbnailPaths[reloadedPreset.id]
        assertNotNull(reloadedPath)
        assertTrue(File(requireNotNull(reloadedPath)).exists())
    }

    @Test
    fun applyPreset_updatesBrushStateAndProjectSnapshotImmediately() {
        val viewModel = AnimationViewModel(application)
        viewModel.selectTool(DrawingTool.BRUSH)
        viewModel.updateBrushSize(12f)
        viewModel.updateBrushOpacity(0.4f)
        viewModel.saveCurrentAsPreset("Starter")

        viewModel.selectTool(DrawingTool.PEN)
        viewModel.updateBrushSize(6f)
        viewModel.updateBrushOpacity(1f)
        viewModel.setPressureSizeEnabled(true)
        viewModel.setPressureOpacityEnabled(true)
        viewModel.updateBrushStabilization(0f)
        viewModel.updateBrushSmoothing(0f)
        viewModel.updateBrushSpacing(0f)
        viewModel.setBrushShape(BrushShape.ROUND)

        val preset = userPresets(viewModel).single().copy(
            tool = DrawingTool.BRUSH,
            size = 27f,
            opacity = 0.73f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0.36f,
            smoothing = 0.22f,
            spacing = 0.11f,
            shape = BrushShape.MARKER
        )

        viewModel.applyPreset(preset)

        assertEquals(DrawingTool.BRUSH, viewModel.currentTool)
        assertEquals(27f, viewModel.brushSize)
        assertEquals(0.73f, viewModel.brushOpacity)
        assertFalse(viewModel.brushSettings.pressureSizeEnabled)
        assertFalse(viewModel.brushSettings.pressureOpacityEnabled)
        assertEquals(0.36f, viewModel.brushSettings.stabilization)
        assertEquals(0.22f, viewModel.brushSettings.smoothing)
        assertEquals(0.11f, viewModel.brushSettings.spacing)
        assertEquals(BrushShape.MARKER, viewModel.brushSettings.shape)
        assertEquals(viewModel.brushSettings, viewModel.project.brushSettings)
        assertEquals(27f, viewModel.project.brushSettings.size)
        assertEquals(0.73f, viewModel.project.brushSettings.opacity)
        assertEquals(preset.id, viewModel.lastAppliedPresetId)
        assertTrue(viewModel.brushPresets.isNotEmpty())
    }

    @Test
    fun renameAndDeleteFlows_updateObservableState() {
        val viewModel = AnimationViewModel(application)
        viewModel.saveCurrentAsPreset("Starter")
        val preset = userPresets(viewModel).single()

        viewModel.beginRenamePreset(preset.id)
        assertEquals(preset.id, viewModel.renameBrushPresetId)
        assertEquals("Starter", viewModel.renameBrushPresetName)

        viewModel.updateRenamePresetName("Starter")
        viewModel.confirmRenamePreset()
        assertEquals("Starter", userPresets(viewModel).single().name)
        assertNull(viewModel.renameBrushPresetId)

        viewModel.requestDeletePreset(preset.id)
        assertEquals(preset.id, viewModel.presetPendingDeletionId)
        assertEquals(1, userPresets(viewModel).size)

        viewModel.confirmDeletePreset()
        assertTrue(userPresets(viewModel).isEmpty())
        assertNull(viewModel.presetPendingDeletionId)
    }

    @Test
    fun exportAndImportBrushPresets_publishFeedbackAndResults() {
        val writer = AnimationViewModel(application)
        writer.selectTool(DrawingTool.BRUSH)
        writer.setBrushShape(BrushShape.MARKER)
        writer.saveCurrentAsPreset("Travel Brush")

        val exportFile = File(application.cacheDir, "brush-presets-test.json").apply { delete() }
        writer.exportBrushPresets(Uri.fromFile(exportFile))

        assertTrue(exportFile.exists())
        assertEquals(1, JSONObject(exportFile.readText()).getInt("version"))
        assertTrue(writer.brushPresetFeedbackMessage?.contains("exportados") == true)

        File(application.filesDir, BrushPresetRepository.BRUSH_PRESETS_JSON).delete()
        val importer = AnimationViewModel(application)
        importer.importBrushPresets(Uri.fromFile(exportFile))

        assertEquals(1, userPresets(importer).size)
        assertEquals("Travel Brush", userPresets(importer).single().name)
        assertNotNull(importer.lastBrushPresetImportResult)
        assertEquals(1, importer.lastBrushPresetImportResult?.imported)
        assertTrue(importer.brushPresetFeedbackMessage?.contains("Importacion completada") == true)
    }

    @Test
    fun importBrushPresets_invalidFilePublishesErrorState() {
        val viewModel = AnimationViewModel(application)
        val invalidFile = File(application.cacheDir, "brush-presets-invalid.json").apply {
            writeText("{ invalid json")
        }

        viewModel.importBrushPresets(Uri.fromFile(invalidFile))

        assertTrue(viewModel.brushPresetFeedbackIsError)
        assertNotNull(viewModel.lastBrushPresetImportResult)
        assertTrue(viewModel.lastBrushPresetImportResult?.errors?.isNotEmpty() == true)
    }

    @Test
    fun importBrushTexture_persistsPrivateTextureAndProjectState() {
        val viewModel = AnimationViewModel(application)
        val textureSource = File(application.cacheDir, "brush-texture-source.png").apply {
            outputStream().use { output ->
                Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).also { bitmap ->
                    bitmap.eraseColor(Color.WHITE)
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
                    bitmap.recycle()
                }
            }
        }

        viewModel.importBrushTexture(Uri.fromFile(textureSource))

        val storedPath = viewModel.brushSettings.customTexturePath
        assertNotNull(storedPath)
        assertTrue(File(requireNotNull(storedPath)).exists())
        assertTrue(storedPath.contains(BrushTextureStorage.TEXTURE_DIRECTORY_NAME))
        assertEquals(storedPath, viewModel.project.brushSettings.customTexturePath)

        viewModel.saveCurrentAsPreset("Texture Brush")
        val preset = userPresets(viewModel).single()
        assertEquals(storedPath, preset.customTexturePath)

        viewModel.clearBrushTexture()
        assertNull(viewModel.brushSettings.customTexturePath)

        viewModel.applyPreset(preset)
        assertEquals(storedPath, viewModel.brushSettings.customTexturePath)
    }

    @Test
    fun init_seedsFactoryPresetsBeforeExposingLibrary() {
        val viewModel = AnimationViewModel(application)

        assertEquals(8, viewModel.brushPresets.count { it.isFactoryPreset })
        assertEquals(
            listOf(
                "hb_sketch",
                "draft_2b",
                "clean_liner",
                "technical_pen",
                "brush_pen",
                "marker_fill",
                "dry_pencil",
                "charcoal_edge"
            ),
            viewModel.brushPresets.filter { it.isFactoryPreset }.mapNotNull { it.factoryKey }
        )
        assertEquals(
            listOf(
                BrushBrowserCategory.SKETCHING,
                BrushBrowserCategory.INKING,
                BrushBrowserCategory.TEXTURES
            ),
            viewModel.brushBrowserCategories
        )
    }

    @Test
    fun applyFactoryPreset_keepsAssetTextureReference() {
        val viewModel = AnimationViewModel(application)
        val factoryPreset = viewModel.brushPresets.first { it.factoryKey == "hb_sketch" }

        viewModel.applyPreset(factoryPreset)

        assertEquals("asset://brushes/pencil_tip.png", viewModel.brushSettings.customTexturePath)
        assertEquals(factoryPreset.id, viewModel.lastAppliedPresetId)
    }

    @Test
    fun applyProceduralFactoryPreset_keepsTextureCleared() {
        val viewModel = AnimationViewModel(application)
        val factoryPreset = viewModel.brushPresets.first { it.factoryKey == "marker_fill" }

        viewModel.applyPreset(factoryPreset)

        assertNull(viewModel.brushSettings.customTexturePath)
        assertEquals(BrushShape.MARKER, viewModel.brushSettings.shape)
    }

    @Test
    fun init_exposesTextureLibraryAndPersistentTextureThumbnails() {
        val viewModel = AnimationViewModel(application)

        assertTrue(viewModel.brushTextureEntries.isNotEmpty())
        assertEquals("Procedural", viewModel.brushTextureEntries.first().name)
        assertTrue(viewModel.brushTextureEntries.any { it.reference == "asset://brushes/pencil_tip.png" })
        assertTrue(viewModel.brushTextureThumbnailPaths.isNotEmpty())
        assertTrue(
            viewModel.brushTextureEntries.all { entry ->
                viewModel.brushTextureThumbnailPaths[entry.id]?.let(::File)?.exists() == true
            }
        )
    }

    @Test
    fun applyBrushTextureReference_onlyChangesTextureReference() {
        val viewModel = AnimationViewModel(application)
        viewModel.selectTool(DrawingTool.BRUSH)
        viewModel.updateBrushSize(23f)
        viewModel.updateBrushOpacity(0.61f)
        viewModel.setPressureSizeEnabled(false)
        viewModel.setPressureOpacityEnabled(false)
        viewModel.updateBrushStabilization(0.33f)
        viewModel.updateBrushSmoothing(0.17f)
        viewModel.updateBrushSpacing(0.19f)
        viewModel.setBrushShape(BrushShape.CALLIGRAPHY)

        viewModel.applyBrushTextureReference("asset://brushes/ink_tip.png")

        assertEquals("asset://brushes/ink_tip.png", viewModel.brushSettings.customTexturePath)
        assertEquals(23f, viewModel.brushSettings.size)
        assertEquals(0.61f, viewModel.brushSettings.opacity)
        assertFalse(viewModel.brushSettings.pressureSizeEnabled)
        assertFalse(viewModel.brushSettings.pressureOpacityEnabled)
        assertEquals(0.33f, viewModel.brushSettings.stabilization)
        assertEquals(0.17f, viewModel.brushSettings.smoothing)
        assertEquals(0.19f, viewModel.brushSettings.spacing)
        assertEquals(BrushShape.CALLIGRAPHY, viewModel.brushSettings.shape)
        assertEquals(BrushBrowserCategory.TEXTURES, viewModel.brushBrowserCategory)
    }

    @Test
    fun applyProceduralTexture_clearsReferenceWithoutTouchingOtherSettings() {
        val viewModel = AnimationViewModel(application)
        viewModel.selectTool(DrawingTool.BRUSH)
        viewModel.updateBrushSize(17f)
        viewModel.updateBrushOpacity(0.48f)
        viewModel.updateBrushSpacing(0.14f)
        viewModel.setBrushShape(BrushShape.MARKER)
        viewModel.applyBrushTextureReference("asset://brushes/charcoal_tip.png")

        viewModel.applyBrushTextureReference(null)

        assertNull(viewModel.brushSettings.customTexturePath)
        assertEquals(17f, viewModel.brushSettings.size)
        assertEquals(0.48f, viewModel.brushSettings.opacity)
        assertEquals(0.14f, viewModel.brushSettings.spacing)
        assertEquals(BrushShape.MARKER, viewModel.brushSettings.shape)
    }

    @Test
    fun importBrushTexture_refreshesLibraryAndGeneratesThumbnail() {
        val viewModel = AnimationViewModel(application)
        val textureSource = File(application.cacheDir, "brush-texture-browser-source.png").apply {
            outputStream().use { output ->
                Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).also { bitmap ->
                    bitmap.eraseColor(Color.WHITE)
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
                    bitmap.recycle()
                }
            }
        }

        viewModel.importBrushTexture(Uri.fromFile(textureSource))

        val importedEntry = viewModel.brushTextureEntries.firstOrNull {
            it.reference == viewModel.brushSettings.customTexturePath
        }
        assertNotNull(importedEntry)
        val thumbnailPath = viewModel.brushTextureThumbnailPaths[requireNotNull(importedEntry).id]
        assertNotNull(thumbnailPath)
        assertTrue(File(requireNotNull(thumbnailPath)).exists())
        assertTrue(viewModel.brushBrowserCategories.contains(BrushBrowserCategory.IMPORTED))
        assertEquals(BrushBrowserCategory.IMPORTED, viewModel.brushBrowserCategory)
    }

    @Test
    fun savePreset_exposesUserBrushesCategory() {
        val viewModel = AnimationViewModel(application)

        assertFalse(viewModel.brushBrowserCategories.contains(BrushBrowserCategory.USER_BRUSHES))

        viewModel.saveCurrentAsPreset("My Brush")

        assertTrue(viewModel.brushBrowserCategories.contains(BrushBrowserCategory.USER_BRUSHES))
    }

    @Test
    fun factoryPresets_areClassifiedIntoExpectedFamilies() {
        val viewModel = AnimationViewModel(application)
        val familiesByKey = viewModel.brushPresets
            .filter { it.isFactoryPreset }
            .associate { preset -> preset.factoryKey to preset.browserCategory() }

        assertEquals(BrushBrowserCategory.SKETCHING, familiesByKey["hb_sketch"])
        assertEquals(BrushBrowserCategory.SKETCHING, familiesByKey["draft_2b"])
        assertEquals(BrushBrowserCategory.INKING, familiesByKey["clean_liner"])
        assertEquals(BrushBrowserCategory.INKING, familiesByKey["technical_pen"])
        assertEquals(BrushBrowserCategory.INKING, familiesByKey["brush_pen"])
        assertEquals(BrushBrowserCategory.MARKERS, familiesByKey["marker_fill"])
        assertEquals(BrushBrowserCategory.SKETCHING, familiesByKey["dry_pencil"])
        assertEquals(BrushBrowserCategory.SKETCHING, familiesByKey["charcoal_edge"])
    }

    @Test
    fun textureLibrary_includesPolyhavenFactoryTips() {
        val viewModel = AnimationViewModel(application)
        val references = viewModel.brushTextureEntries.mapNotNull { it.reference }.toSet()

        assertTrue(references.contains("asset://brushes/polyhaven_polystyrene_tip.png"))
        assertTrue(references.contains("asset://brushes/polyhaven_bark_edge_tip.png"))
        assertTrue(references.contains("asset://brushes/polyhaven_fabric_grain_tip.png"))
        assertTrue(references.contains("asset://brushes/polyhaven_leather_tip.png"))
        assertTrue(references.contains("asset://brushes/polyhaven_rock_tip.png"))
        assertTrue(references.contains("asset://brushes/polyhaven_concrete_tip.png"))
    }

    @Test
    fun brushLibraryLayoutFlags_defaultToPreviewInTuningPanel() {
        val viewModel = AnimationViewModel(application)

        assertFalse(viewModel.isBrushLibraryCompactLayout)
        assertTrue(viewModel.showLivePreviewInTuningPanel)
        assertEquals("LIVE_PREVIEW", viewModel.activeBrushPreviewSpec.previewKind.name)

        viewModel.updateBrushLibraryCompactLayout(true)
        assertTrue(viewModel.isBrushLibraryCompactLayout)
    }

    @Test
    fun penBrushAndEraser_rememberIndependentSettingsAcrossToolSwitchesAndReload() {
        val writer = AnimationViewModel(application)
        writer.createNewProject(name = "Tool Memory QA", fps = 12, projectWidth = 6, projectHeight = 4)

        writer.selectTool(DrawingTool.PEN)
        writer.setBrushColor(0xFF3366FF.toInt())
        writer.updateBrushSize(5f)
        writer.updateBrushOpacity(0.92f)
        writer.setPressureSizeEnabled(false)
        writer.setPressureOpacityEnabled(true)
        writer.updateBrushStabilization(0.41f)
        writer.updateBrushSmoothing(0.13f)
        writer.updateBrushSpacing(0.08f)
        writer.setBrushShape(BrushShape.PENCIL)
        writer.applyBrushTextureReference("asset://brushes/pencil_tip.png")

        writer.selectTool(DrawingTool.BRUSH)
        writer.setBrushColor(0xFF11AA77.toInt())
        writer.updateBrushSize(24f)
        writer.updateBrushOpacity(0.38f)
        writer.setPressureSizeEnabled(true)
        writer.setPressureOpacityEnabled(false)
        writer.updateBrushStabilization(0.22f)
        writer.updateBrushSmoothing(0.35f)
        writer.updateBrushSpacing(0.27f)
        writer.setBrushShape(BrushShape.CALLIGRAPHY)
        writer.applyBrushTextureReference("asset://brushes/ink_tip.png")

        writer.selectTool(DrawingTool.ERASER)
        writer.updateBrushSize(41f)
        writer.updateBrushOpacity(1f)
        writer.setPressureSizeEnabled(false)
        writer.setPressureOpacityEnabled(false)
        writer.updateBrushStabilization(0.07f)
        writer.updateBrushSmoothing(0.18f)
        writer.updateBrushSpacing(0.04f)
        writer.setBrushShape(BrushShape.SQUARE)
        writer.clearBrushTexture()

        writer.selectTool(DrawingTool.PEN)
        assertEquals(0xFF3366FF.toInt(), writer.brushSettings.color)
        assertEquals(5f, writer.brushSettings.size)
        assertEquals(0.92f, writer.brushSettings.opacity)
        assertFalse(writer.brushSettings.pressureSizeEnabled)
        assertTrue(writer.brushSettings.pressureOpacityEnabled)
        assertEquals(0.41f, writer.brushSettings.stabilization)
        assertEquals(0.13f, writer.brushSettings.smoothing)
        assertEquals(0.08f, writer.brushSettings.spacing)
        assertEquals(BrushShape.PENCIL, writer.brushSettings.shape)
        assertEquals("asset://brushes/pencil_tip.png", writer.brushSettings.customTexturePath)
        assertEquals(5f, writer.project.penToolSettings.size)
        assertEquals("asset://brushes/pencil_tip.png", writer.project.penToolSettings.customTexturePath)

        writer.selectTool(DrawingTool.BRUSH)
        assertEquals(0xFF11AA77.toInt(), writer.brushSettings.color)
        assertEquals(24f, writer.brushSettings.size)
        assertEquals(0.38f, writer.brushSettings.opacity)
        assertTrue(writer.brushSettings.pressureSizeEnabled)
        assertFalse(writer.brushSettings.pressureOpacityEnabled)
        assertEquals(0.22f, writer.brushSettings.stabilization)
        assertEquals(0.35f, writer.brushSettings.smoothing)
        assertEquals(0.27f, writer.brushSettings.spacing)
        assertEquals(BrushShape.CALLIGRAPHY, writer.brushSettings.shape)
        assertEquals("asset://brushes/ink_tip.png", writer.brushSettings.customTexturePath)
        assertEquals(24f, writer.project.brushToolSettings.size)
        assertEquals("asset://brushes/ink_tip.png", writer.project.brushToolSettings.customTexturePath)

        writer.selectTool(DrawingTool.ERASER)
        assertEquals(41f, writer.brushSettings.size)
        assertEquals(1f, writer.brushSettings.opacity)
        assertFalse(writer.brushSettings.pressureSizeEnabled)
        assertFalse(writer.brushSettings.pressureOpacityEnabled)
        assertEquals(0.07f, writer.brushSettings.stabilization)
        assertEquals(0.18f, writer.brushSettings.smoothing)
        assertEquals(0.04f, writer.brushSettings.spacing)
        assertEquals(BrushShape.SQUARE, writer.brushSettings.shape)
        assertNull(writer.brushSettings.customTexturePath)
        assertEquals(41f, writer.project.eraserToolSettings.size)
        assertEquals(BrushShape.SQUARE, writer.project.eraserToolSettings.shape)

        assertTrue(writer.saveProjectNow())
        val projectId = writer.currentProjectId

        val reader = AnimationViewModel(application)
        assertEquals(projectId, reader.currentProjectId)
        assertTrue(reader.loadProject(projectId))
        assertEquals(5f, reader.project.penToolSettings.size)
        assertEquals(0.92f, reader.project.penToolSettings.opacity)
        assertEquals("asset://brushes/pencil_tip.png", reader.project.penToolSettings.customTexturePath)
        assertEquals(24f, reader.project.brushToolSettings.size)
        assertEquals(0.38f, reader.project.brushToolSettings.opacity)
        assertEquals("asset://brushes/ink_tip.png", reader.project.brushToolSettings.customTexturePath)
        assertEquals(41f, reader.project.eraserToolSettings.size)
        assertEquals(BrushShape.SQUARE, reader.project.eraserToolSettings.shape)
        assertNull(reader.project.eraserToolSettings.customTexturePath)

        reader.selectTool(DrawingTool.PEN)
        assertEquals(5f, reader.brushSettings.size)
        assertEquals(BrushShape.PENCIL, reader.brushSettings.shape)
        assertEquals("asset://brushes/pencil_tip.png", reader.brushSettings.customTexturePath)

        reader.selectTool(DrawingTool.BRUSH)
        assertEquals(24f, reader.brushSettings.size)
        assertEquals(BrushShape.CALLIGRAPHY, reader.brushSettings.shape)
        assertEquals("asset://brushes/ink_tip.png", reader.brushSettings.customTexturePath)

        reader.selectTool(DrawingTool.ERASER)
        assertEquals(41f, reader.brushSettings.size)
        assertEquals(BrushShape.SQUARE, reader.brushSettings.shape)
        assertNull(reader.brushSettings.customTexturePath)
    }

    @Test
    fun presetThumbnailRenderer_v6_changesPathWhenVisibleSettingsChange() {
        val storage = BrushPresetThumbnailStorage(application)
        val first = BrushPreset(
            id = "thumb-evolving",
            name = "Evolving",
            tool = DrawingTool.PEN,
            shape = BrushShape.PENCIL,
            spacing = 0.32f,
            customTexturePath = "asset://brushes/pencil_tip.png"
        )
        val second = first.copy(
            shape = BrushShape.ROUND,
            spacing = 0.02f,
            customTexturePath = "asset://brushes/ink_tip.png"
        )

        val firstPath = requireNotNull(storage.refreshThumbnails(listOf(first))[first.id])
        assertTrue(File(firstPath).exists())
        val secondPath = requireNotNull(storage.refreshThumbnails(listOf(second))[second.id])
        assertTrue(File(secondPath).exists())
        assertNotEquals(firstPath, secondPath)
        assertTrue(secondPath.contains(BrushPresetThumbnailStorage.THUMBNAIL_DIRECTORY_NAME))
    }

    @Test
    fun textureThumbnailRenderer_v6_changesPathWhenSubtypeChanges() {
        val storage = BrushTextureThumbnailStorage(application)
        val first = BrushTextureEntry(
            id = "texture-evolving",
            name = "Ink Tip",
            subtitle = "Ink tip",
            reference = "asset://brushes/ink_tip.png",
            source = BrushTextureSource.FACTORY_ASSET
        )
        val second = first.copy(
            name = "Charcoal Edge",
            subtitle = "Charcoal edge",
            reference = "asset://brushes/charcoal_tip.png"
        )

        val firstPath = requireNotNull(storage.refreshThumbnails(listOf(first))[first.id])
        assertTrue(File(firstPath).exists())
        val secondPath = requireNotNull(storage.refreshThumbnails(listOf(second))[second.id])
        assertTrue(File(secondPath).exists())
        assertNotEquals(firstPath, secondPath)
        assertTrue(secondPath.contains(BrushTextureThumbnailStorage.THUMBNAIL_DIRECTORY_NAME))
    }
}
