package com.animation.libelulart.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.data.brush.BrushPresetRepository
import com.animation.libelulart.data.brush.BrushTextureStorage
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DrawingTool
import java.io.File
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        File(application.filesDir, BrushTextureStorage.TEXTURE_DIRECTORY_NAME).deleteRecursively()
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

        assertEquals(4, viewModel.brushPresets.count { it.isFactoryPreset })
        assertEquals(
            listOf("hb_pencil", "watercolor_pro", "charcoal", "real_inking"),
            viewModel.brushPresets.filter { it.isFactoryPreset }.mapNotNull { it.factoryKey }
        )
    }

    @Test
    fun applyFactoryPreset_keepsAssetTextureReference() {
        val viewModel = AnimationViewModel(application)
        val factoryPreset = viewModel.brushPresets.first { it.factoryKey == "hb_pencil" }

        viewModel.applyPreset(factoryPreset)

        assertEquals("asset://brushes/pencil_tip.png", viewModel.brushSettings.customTexturePath)
        assertEquals(factoryPreset.id, viewModel.lastAppliedPresetId)
    }
}
