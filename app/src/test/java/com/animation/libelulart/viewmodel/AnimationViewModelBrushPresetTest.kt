package com.animation.libelulart.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.data.brush.BrushPresetRepository
import com.animation.libelulart.data.brush.BrushPresetThumbnailStorage
import com.animation.libelulart.data.brush.BrushTextureFavoritesRepository
import com.animation.libelulart.data.brush.BrushTextureStorage
import com.animation.libelulart.data.brush.BrushTextureThumbnailStorage
import com.animation.libelulart.model.BrushBrowserCategory
import com.animation.libelulart.model.BrushLibraryLayoutMode
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.BrushStrokeIntervalMode
import com.animation.libelulart.model.BrushTextureApplicationMode
import com.animation.libelulart.model.BrushTextureBlendMode
import com.animation.libelulart.model.BrushTextureSource
import com.animation.libelulart.model.BrushTiltResponseProfile
import com.animation.libelulart.model.DrawingTool
import java.io.File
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

    private fun createTextureSource(name: String): File {
        return File(application.cacheDir, name).apply {
            outputStream().use { output ->
                Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).also { bitmap ->
                    bitmap.eraseColor(Color.WHITE)
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
                    bitmap.recycle()
                }
            }
        }
    }

    @After
    fun tearDown() {
        val cleanup = AnimationViewModel(application)
        cleanup.availableProjects.toList().forEach { cleanup.deleteProjectById(it.id) }
        File(application.filesDir, BrushPresetRepository.BRUSH_PRESETS_JSON).delete()
        File(application.filesDir, BrushPresetThumbnailStorage.THUMBNAIL_DIRECTORY_NAME).deleteRecursively()
        File(application.filesDir, BrushTextureFavoritesRepository.TEXTURE_FAVORITES_JSON).delete()
        File(application.filesDir, BrushTextureStorage.TEXTURE_DIRECTORY_NAME).deleteRecursively()
        File(application.filesDir, BrushTextureThumbnailStorage.THUMBNAIL_DIRECTORY_NAME).deleteRecursively()
    }

    @Test
    fun init_exposesOnlySixVisibleBrushLibraryPresetsAndCompactCategories() {
        val viewModel = AnimationViewModel(application)

        assertEquals(
            listOf("hb_sketch", "real_pencil", "clean_liner", "g_pen", "brush_pen", "marker_fill"),
            viewModel.visibleBrushLibraryPresets.mapNotNull { it.factoryKey }
        )
        assertEquals(6, viewModel.brushPresets.size)
        assertTrue(userPresets(viewModel).isEmpty())
        assertEquals(
            listOf(
                BrushBrowserCategory.SKETCHING,
                BrushBrowserCategory.INKING,
                BrushBrowserCategory.MARKERS
            ),
            viewModel.brushBrowserCategories
        )
        assertFalse(viewModel.brushBrowserCategories.contains(BrushBrowserCategory.TEXTURES))
        assertFalse(viewModel.brushBrowserCategories.contains(BrushBrowserCategory.IMPORTED))
        assertFalse(viewModel.brushBrowserCategories.contains(BrushBrowserCategory.USER_BRUSHES))
    }

    @Test
    fun init_generatesPersistentFactoryThumbnailCacheForSixSlots() {
        val viewModel = AnimationViewModel(application)

        val factoryPaths = viewModel.visibleBrushLibraryPresets
            .mapNotNull { preset -> viewModel.brushPresetThumbnailPaths[preset.id] }

        assertEquals(6, factoryPaths.size)
        assertTrue(factoryPaths.all { path -> File(path).exists() })
    }

    @Test
    fun applyFactoryPreset_updatesBrushStateAndProjectSnapshotImmediately() {
        val viewModel = AnimationViewModel(application)
        val preset = viewModel.visibleBrushLibraryPresets.first { it.factoryKey == "real_pencil" }

        viewModel.applyPreset(preset)

        assertEquals(DrawingTool.PEN, viewModel.currentTool)
        assertEquals(preset.size, viewModel.brushSize)
        assertEquals(preset.opacity, viewModel.brushOpacity)
        assertEquals(preset.flow, viewModel.brushSettings.flow)
        assertEquals(preset.hardness, viewModel.brushSettings.hardness)
        assertEquals(preset.textureStrength, viewModel.brushSettings.textureStrength)
        assertEquals(preset.shape, viewModel.brushSettings.shape)
        assertEquals(preset.brushTipReference, viewModel.brushSettings.brushTipReference)
        assertEquals(preset.paperTextureReference, viewModel.brushSettings.paperTextureReference)
        assertEquals(viewModel.brushSettings, viewModel.project.brushSettings)
        assertEquals(preset.id, viewModel.lastAppliedPresetId)
    }

    @Test
    fun activeFactorySlotEdits_surviveViewModelReload() {
        val writer = AnimationViewModel(application)
        val preset = writer.visibleBrushLibraryPresets.first { it.factoryKey == "real_pencil" }
        writer.applyPreset(preset)
        writer.updateBrushSize(18f)
        writer.updateBrushFlow(0.93f)
        writer.updateBrushHardness(0.81f)
        writer.updateBrushSpacing(0.07f)

        val reader = AnimationViewModel(application)
        val reloaded = reader.visibleBrushLibraryPresets.first { it.factoryKey == "real_pencil" }

        assertEquals(18f, reloaded.size)
        assertEquals(0.93f, reloaded.flow)
        assertEquals(0.81f, reloaded.hardness)
        assertEquals(0.07f, reloaded.spacing)
    }

    @Test
    fun importBrushTexture_keepsBrushUntouchedUntilApplied() {
        val viewModel = AnimationViewModel(application)
        val preset = viewModel.visibleBrushLibraryPresets.first { it.factoryKey == "hb_sketch" }
        viewModel.applyPreset(preset)
        val source = createTextureSource("brush-texture-pending.png")

        val originalTip = viewModel.brushSettings.brushTipReference
        val originalPaper = viewModel.brushSettings.paperTextureReference

        viewModel.importBrushTexture(Uri.fromFile(source))

        assertNotNull(viewModel.lastImportedBrushTextureReference)
        assertEquals(originalTip, viewModel.brushSettings.brushTipReference)
        assertEquals(originalPaper, viewModel.brushSettings.paperTextureReference)
        assertTrue(viewModel.brushTextureEntries.any { it.source == BrushTextureSource.IMPORTED })
        assertTrue(viewModel.brushPresetFeedbackMessage?.contains("PNG importado") == true)
    }

    @Test
    fun applyImportedTextureAsBrushTip_updatesBrushStateAndActiveSlot() {
        val viewModel = AnimationViewModel(application)
        val preset = viewModel.visibleBrushLibraryPresets.first { it.factoryKey == "hb_sketch" }
        viewModel.applyPreset(preset)
        val source = createTextureSource("brush-tip-active-slot.png")
        viewModel.importBrushTexture(Uri.fromFile(source))

        val importedReference = requireNotNull(viewModel.lastImportedBrushTextureReference)
        viewModel.applyImportedTextureAsBrushTip()

        assertEquals(importedReference, viewModel.brushSettings.customTexturePath)
        assertEquals(importedReference, viewModel.brushSettings.brushTipReference)
        assertEquals(importedReference, viewModel.visibleBrushLibraryPresets.first { it.factoryKey == "hb_sketch" }.brushTipReference)
        assertTrue(viewModel.brushPresetFeedbackMessage?.contains("punta") == true)
    }

    @Test
    fun applyImportedTextureAsPaperTexture_updatesBrushStateAndActiveSlot() {
        val viewModel = AnimationViewModel(application)
        val preset = viewModel.visibleBrushLibraryPresets.first { it.factoryKey == "real_pencil" }
        viewModel.applyPreset(preset)
        val source = createTextureSource("paper-active-slot.png")
        viewModel.importBrushTexture(Uri.fromFile(source))

        val importedReference = requireNotNull(viewModel.lastImportedBrushTextureReference)
        viewModel.applyImportedTextureAsPaperTexture()

        assertEquals(importedReference, viewModel.brushSettings.paperTextureReference)
        assertEquals(importedReference, viewModel.visibleBrushLibraryPresets.first { it.factoryKey == "real_pencil" }.paperTextureReference)
        assertTrue(viewModel.brushPresetFeedbackMessage?.contains("papel") == true)
    }

    @Test
    fun resetActiveBrushLibraryPreset_restoresCuratedFactoryDefaults() {
        val viewModel = AnimationViewModel(application)
        val preset = viewModel.visibleBrushLibraryPresets.first { it.factoryKey == "hb_sketch" }
        viewModel.applyPreset(preset)
        viewModel.updateBrushSize(21f)
        viewModel.updateBrushFlow(0.9f)
        viewModel.setBrushShape(BrushShape.MARKER)

        viewModel.resetActiveBrushLibraryPreset()

        val resetPreset = viewModel.visibleBrushLibraryPresets.first { it.factoryKey == "hb_sketch" }
        assertEquals(preset.size, resetPreset.size)
        assertEquals(preset.flow, resetPreset.flow)
        assertEquals(preset.shape, resetPreset.shape)
        assertEquals(preset.brushTipReference, viewModel.brushSettings.brushTipReference)
        assertEquals(preset.paperTextureReference, viewModel.brushSettings.paperTextureReference)
        assertEquals(preset.id, viewModel.lastAppliedPresetId)
    }

    @Test
    fun init_cleansUserPresetsImportedTexturesAndTextureFavorites() {
        val writer = AnimationViewModel(application)
        val preset = writer.visibleBrushLibraryPresets.first { it.factoryKey == "hb_sketch" }
        writer.applyPreset(preset)
        writer.saveCurrentAsPreset("Hidden User Brush")
        writer.toggleTextureFavorite("asset://brushes/ink_tip.png")
        val source = createTextureSource("cleanup-imported-texture.png")
        writer.importBrushTexture(Uri.fromFile(source))
        val importedReference = requireNotNull(writer.lastImportedBrushTextureReference)

        val reader = AnimationViewModel(application)

        assertTrue(userPresets(reader).isEmpty())
        assertNull(reader.lastImportedBrushTextureReference)
        assertFalse(File(importedReference).exists())
        assertTrue(reader.brushTextureEntries.none { it.source == BrushTextureSource.IMPORTED })
        assertTrue(reader.favoriteBrushTextureEntries.isEmpty())
    }

    @Test
    fun applyBrushTextureReference_updatesTipWithoutSwitchingCompactLibraryCategory() {
        val viewModel = AnimationViewModel(application)
        val preset = viewModel.visibleBrushLibraryPresets.first { it.factoryKey == "hb_sketch" }
        viewModel.applyPreset(preset)
        viewModel.updateBrushSize(23f)
        viewModel.updateBrushOpacity(0.61f)
        viewModel.updateBrushSpacing(0.19f)
        viewModel.setBrushShape(BrushShape.PENCIL)

        viewModel.applyBrushTextureReference("asset://brushes/ink_tip.png")

        assertEquals("asset://brushes/ink_tip.png", viewModel.brushSettings.customTexturePath)
        assertEquals("asset://brushes/ink_tip.png", viewModel.brushSettings.brushTipReference)
        assertEquals(23f, viewModel.brushSettings.size)
        assertEquals(0.61f, viewModel.brushSettings.opacity)
        assertEquals(0.19f, viewModel.brushSettings.spacing)
        assertEquals(BrushShape.PENCIL, viewModel.brushSettings.shape)
        assertEquals(BrushBrowserCategory.SKETCHING, viewModel.brushBrowserCategory)
    }

    @Test
    fun brushLibraryLayoutFlags_defaultToPreviewInTuningPanel() {
        val viewModel = AnimationViewModel(application)

        assertEquals(BrushLibraryLayoutMode.PHONE, viewModel.brushLibraryLayoutMode)
        assertTrue(viewModel.showLivePreviewInTuningPanel)
        assertEquals("LIVE_PREVIEW", viewModel.activeBrushPreviewSpec.previewKind.name)

        viewModel.updateBrushLibraryLayoutMode(BrushLibraryLayoutMode.TABLET_COMPACT)
        assertEquals(BrushLibraryLayoutMode.TABLET_COMPACT, viewModel.brushLibraryLayoutMode)
    }

    @Test
    fun activeBrushPreviewSpec_preservesSketchDynamicsFields() {
        val viewModel = AnimationViewModel(application)
        val preset = viewModel.visibleBrushLibraryPresets.first { it.factoryKey == "real_pencil" }

        viewModel.applyPreset(preset)

        val preview = viewModel.activeBrushPreviewSpec
        assertEquals("asset://brushes/internal/graphite_hybrid_tip.png", preview.textureReference)
        assertEquals("asset://brushes/internal/paper_tooth_mid.png", preview.paperTextureReference)
        assertEquals(BrushTextureApplicationMode.PER_STAMP, preview.textureApplicationMode)
        assertEquals(BrushTextureBlendMode.NORMAL, preview.textureBlendMode)
        assertEquals(BrushStrokeIntervalMode.FIXED, preview.strokeIntervalMode)
        assertTrue(preview.adjustDensityByGap)
        assertEquals(BrushTiltResponseProfile.GRAPHITE_SHADE, preview.tiltResponseProfile)
        assertEquals(preset.textureDensity, preview.textureDensity, 0f)
    }
}
