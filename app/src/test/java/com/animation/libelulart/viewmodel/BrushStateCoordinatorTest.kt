package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.BrushSettings
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.test.TestProjectFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BrushStateCoordinatorTest {

    private lateinit var application: Application
    private lateinit var coordinator: BrushStateCoordinator
    private var project = TestProjectFactory.project()
    private var autosaveCount = 0

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        project = TestProjectFactory.project()
        autosaveCount = 0
        coordinator = BrushStateCoordinator(
            application = application,
            coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            getCurrentProject = { project },
            updateProject = { project = it },
            scheduleAutosave = { autosaveCount++ }
        )
    }

    @Test
    fun initialState_toolIsPen() {
        assertEquals(DrawingTool.PEN, coordinator.currentTool)
    }

    @Test
    fun initialState_brushSizeIsDefault() {
        assertEquals(project.brushSettings.size, coordinator.brushSize, 0.01f)
    }

    @Test
    fun initialState_noFeedbackMessage() {
        assertNull(coordinator.brushPresetFeedbackMessage)
    }

    @Test
    fun initialState_saveDialogNotVisible() {
        assertFalse(coordinator.isSaveBrushPresetDialogVisible)
    }

    @Test
    fun selectTool_pen_setsCurrentTool() {
        coordinator.selectTool(DrawingTool.PEN)
        assertEquals(DrawingTool.PEN, coordinator.currentTool)
    }

    @Test
    fun selectTool_brush_setsCurrentTool() {
        coordinator.selectTool(DrawingTool.BRUSH)
        assertEquals(DrawingTool.BRUSH, coordinator.currentTool)
    }

    @Test
    fun selectTool_eraser_setsCurrentTool() {
        coordinator.selectTool(DrawingTool.ERASER)
        assertEquals(DrawingTool.ERASER, coordinator.currentTool)
    }

    @Test
    fun selectTool_smudge_keepsSmudgeIdentity() {
        coordinator.selectTool(DrawingTool.SMUDGE)
        assertEquals(DrawingTool.SMUDGE, coordinator.currentTool)
    }

    @Test
    fun selectTool_magicWand_doesNotRemapToLasso() {
        coordinator.selectTool(DrawingTool.MAGIC_WAND)
        assertEquals(DrawingTool.MAGIC_WAND, coordinator.currentTool)
    }

    @Test
    fun selectTool_triggersAutosave() {
        coordinator.selectTool(DrawingTool.BRUSH)
        assertTrue(autosaveCount > 0)
    }

    @Test
    fun updateBrushSize_clampsToRange() {
        coordinator.updateBrushSize(1000f)
        assertTrue(coordinator.brushSize <= 500f)
        coordinator.updateBrushSize(0f)
        assertTrue(coordinator.brushSize >= 0.5f)
    }

    @Test
    fun updateBrushOpacity_clampsToRange() {
        coordinator.updateBrushOpacity(2f)
        assertTrue(coordinator.brushOpacity <= 1f)
        coordinator.updateBrushOpacity(-1f)
        assertTrue(coordinator.brushOpacity >= 0f)
    }

    @Test
    fun updateBrushSize_triggersAutosave() {
        coordinator.updateBrushSize(15f)
        assertTrue(autosaveCount > 0)
    }

    @Test
    fun updateBrushOpacity_triggersAutosave() {
        coordinator.updateBrushOpacity(0.5f)
        assertTrue(autosaveCount > 0)
    }

    @Test
    fun normalizeBrushDefaults_clampsStabilization() {
        val settings = BrushSettings(stabilization = 1.5f)
        val normalized = coordinator.normalizeBrushDefaults(settings)
        assertTrue(normalized.stabilization <= 1f)
    }

    @Test
    fun normalizeBrushDefaults_clampsSmoothing() {
        val settings = BrushSettings(smoothing = -0.5f)
        val normalized = coordinator.normalizeBrushDefaults(settings)
        assertTrue(normalized.smoothing >= 0f)
    }

    @Test
    fun normalizeBrushDefaults_clampsSpacing() {
        val settings = BrushSettings(spacing = 2f)
        val normalized = coordinator.normalizeBrushDefaults(settings)
        assertTrue(normalized.spacing <= 1f)
    }

    @Test
    fun normalizeBrushDefaults_blanksEmptyCustomTexturePath() {
        val settings = BrushSettings(customTexturePath = "   ")
        val normalized = coordinator.normalizeBrushDefaults(settings)
        assertNull(normalized.customTexturePath)
    }

    @Test
    fun normalizeBrushDefaults_preservesNonEmptyCustomTexturePath() {
        val settings = BrushSettings(customTexturePath = "asset://texture.png")
        val normalized = coordinator.normalizeBrushDefaults(settings)
        assertEquals("asset://texture.png", normalized.customTexturePath)
    }

    @Test
    fun normalizePersistentBrushTool_pen_returnsPen() {
        assertEquals(DrawingTool.PEN, coordinator.normalizePersistentBrushTool(DrawingTool.PEN))
    }

    @Test
    fun normalizePersistentBrushTool_lasso_returnsPen() {
        assertEquals(DrawingTool.PEN, coordinator.normalizePersistentBrushTool(DrawingTool.LASSO))
    }

    @Test
    fun normalizePersistentBrushTool_fill_returnsPen() {
        assertEquals(DrawingTool.PEN, coordinator.normalizePersistentBrushTool(DrawingTool.FILL))
    }

    @Test
    fun normalizePersistentBrushTool_brush_returnsBrush() {
        assertEquals(DrawingTool.BRUSH, coordinator.normalizePersistentBrushTool(DrawingTool.BRUSH))
    }

    @Test
    fun normalizePersistentBrushTool_eraser_returnsEraser() {
        assertEquals(DrawingTool.ERASER, coordinator.normalizePersistentBrushTool(DrawingTool.ERASER))
    }

    @Test
    fun addColorToPalette_addsNewColor() {
        val initialSize = coordinator.paletteColors.size
        coordinator.addColorToPalette(0xFF123456.toInt())
        assertEquals(initialSize + 1, coordinator.paletteColors.size)
    }

    @Test
    fun addColorToPalette_doesNotDuplicate() {
        val initialSize = coordinator.paletteColors.size
        val firstColor = coordinator.paletteColors.first()
        coordinator.addColorToPalette(firstColor)
        assertEquals(initialSize, coordinator.paletteColors.size)
    }

    @Test
    fun addColorToPalette_capsAt16() {
        for (i in 0 until 20) {
            coordinator.addColorToPalette(i + 0xFF000000.toInt())
        }
        assertTrue(coordinator.paletteColors.size <= 16)
    }

    @Test
    fun removeColorFromPalette_removesColor() {
        val colorToRemove = coordinator.paletteColors.first()
        coordinator.removeColorFromPalette(colorToRemove)
        assertFalse(colorToRemove in coordinator.paletteColors)
    }

    @Test
    fun addColorToRecent_addsToFront() {
        coordinator.addColorToRecent(0xFF000000.toInt())
        assertEquals(0xFF000000.toInt(), coordinator.recentColors.first())
    }

    @Test
    fun addColorToRecent_doesNotDuplicate() {
        val color = 0xFFAABBCC.toInt()
        coordinator.addColorToRecent(color)
        coordinator.addColorToRecent(color)
        val count = coordinator.recentColors.count { it == color }
        assertEquals(1, count)
    }

    @Test
    fun addColorToRecent_capsAt8() {
        for (i in 0 until 15) {
            coordinator.addColorToRecent(i + 0xFF000000.toInt())
        }
        assertTrue(coordinator.recentColors.size <= 8)
    }

    @Test
    fun applyHarmonyToPalette_addsGeneratedColors() {
        val before = coordinator.paletteColors.size
        coordinator.applyHarmonyToPalette(
            baseColor = 0xFFFF0000.toInt(),
            type = com.animation.libelulart.model.ColorHarmonyType.TRIADIC
        )
        assertTrue(coordinator.paletteColors.size >= before)
        assertTrue(coordinator.paletteColors.size <= 16)
    }

    @Test
    fun importGplPalette_parsesAndAddsColors() {
        val gpl = """
            GIMP Palette
            Name: Demo
            #
            10 20 30
            40 50 60
            70 80 90
        """.trimIndent()
        val added = coordinator.importGplPalette(gpl)
        assertEquals(3, added)
        assertTrue(android.graphics.Color.rgb(10, 20, 30) in coordinator.paletteColors)
    }

    @Test
    fun importGplPalette_emptyBody_returnsZero() {
        assertEquals(0, coordinator.importGplPalette("GIMP Palette\nName: empty"))
    }

    @Test
    fun showSaveBrushPresetDialog_setsVisibleAndSuggestsName() {
        coordinator.showSaveBrushPresetDialog()
        assertTrue(coordinator.isSaveBrushPresetDialogVisible)
        assertNotNull(coordinator.saveBrushPresetName)
        assertTrue(coordinator.saveBrushPresetName.isNotEmpty())
    }

    @Test
    fun dismissSaveBrushPresetDialog_hidesAndClearsError() {
        coordinator.showSaveBrushPresetDialog()
        coordinator.dismissSaveBrushPresetDialog()
        assertFalse(coordinator.isSaveBrushPresetDialogVisible)
        assertNull(coordinator.saveBrushPresetError)
    }

    @Test
    fun updateSaveBrushPresetName_setsValue() {
        coordinator.updateSaveBrushPresetName("My Brush")
        assertEquals("My Brush", coordinator.saveBrushPresetName)
    }

    @Test
    fun setBrushColor_updatesSettings() {
        val color = 0xFF00FF00.toInt()
        coordinator.setBrushColor(color)
        assertEquals(color, coordinator.brushSettings.color)
    }

    @Test
    fun setBrushColor_addsToRecent() {
        val color = 0xFF112233.toInt()
        coordinator.setBrushColor(color)
        assertTrue(color in coordinator.recentColors)
    }

    @Test
    fun setBrushShape_updatesSettings() {
        coordinator.setBrushShape(BrushShape.SQUARE)
        assertEquals(BrushShape.SQUARE, coordinator.brushSettings.shape)
    }

    @Test
    fun updateBrushStabilization_clampsToRange() {
        coordinator.updateBrushStabilization(1.5f)
        assertTrue(coordinator.brushSettings.stabilization <= 1f)
    }

    @Test
    fun updateBrushStabilization_snapsLowToZero() {
        coordinator.updateBrushStabilization(0.01f)
        assertEquals(0f, coordinator.brushSettings.stabilization, 0.001f)
    }

    @Test
    fun updateBrushSmoothing_clampsToRange() {
        coordinator.updateBrushSmoothing(-0.5f)
        assertTrue(coordinator.brushSettings.smoothing >= 0f)
    }

    @Test
    fun updateBrushSpacing_clampsToRange() {
        coordinator.updateBrushSpacing(2f)
        assertTrue(coordinator.brushSettings.spacing <= 1f)
    }

    @Test
    fun setPressureSizeEnabled_updatesSettings() {
        coordinator.setPressureSizeEnabled(true)
        assertTrue(coordinator.brushSettings.pressureSizeEnabled)
        coordinator.setPressureSizeEnabled(false)
        assertFalse(coordinator.brushSettings.pressureSizeEnabled)
    }

    @Test
    fun setPressureOpacityEnabled_updatesSettings() {
        coordinator.setPressureOpacityEnabled(true)
        assertTrue(coordinator.brushSettings.pressureOpacityEnabled)
    }

    @Test
    fun updateBrushLibraryCompactLayout_togglesState() {
        coordinator.updateBrushLibraryCompactLayout(true)
        assertTrue(coordinator.isBrushLibraryCompactLayout)
        coordinator.updateBrushLibraryCompactLayout(false)
        assertFalse(coordinator.isBrushLibraryCompactLayout)
    }

    @Test
    fun updateShowLivePreviewInTuningPanel_togglesState() {
        coordinator.updateShowLivePreviewInTuningPanel(false)
        assertFalse(coordinator.showLivePreviewInTuningPanel)
        coordinator.updateShowLivePreviewInTuningPanel(true)
        assertTrue(coordinator.showLivePreviewInTuningPanel)
    }

    @Test
    fun clearBrushTexture_whenNoTexture_isNoOp() {
        coordinator.clearBrushTexture()
        assertNull(coordinator.brushSettings.customTexturePath)
    }

    @Test
    fun clearBrushPresetFeedback_clearsMessage() {
        coordinator.showBrushPresetFeedback("Test message")
        coordinator.clearBrushPresetFeedback()
        assertNull(coordinator.brushPresetFeedbackMessage)
    }

    @Test
    fun brushPresetPresets_isNotEmpty_afterInit() {
        assertTrue(coordinator.brushPresets.isNotEmpty())
    }

    @Test
    fun brushBrowserCategories_isNotEmpty_afterInit() {
        assertTrue(coordinator.brushBrowserCategories.isNotEmpty())
    }

    @Test
    fun buildDefaultPresetName_returnsNonEmpty() {
        val name = coordinator.buildDefaultPresetName(DrawingTool.PEN)
        assertTrue(name.isNotEmpty())
    }

    @Test
    fun getSuggestedBrushPresetName_returnsNonEmpty() {
        assertTrue(coordinator.getSuggestedBrushPresetName().isNotEmpty())
    }

    @Test
    fun getSuggestedBrushPresetExportFileName_containsBrushPresets() {
        val fileName = coordinator.getSuggestedBrushPresetExportFileName()
        assertTrue(fileName.contains("brush-presets"))
        assertTrue(fileName.endsWith(".json"))
    }

    @Test
    fun createPaintForCurrentTool_returnsPaintWithCorrectColor() {
        coordinator.setBrushColor(0xFFFF0000.toInt())
        val paint = coordinator.createPaintForCurrentTool()
        assertEquals(0xFFFF0000.toInt(), paint.color)
    }

    @Test
    fun createPaintForCurrentTool_eraserUsesClearXfermode() {
        coordinator.selectTool(DrawingTool.ERASER)
        val paint = coordinator.createPaintForCurrentTool()
        assertNotNull(paint.xfermode)
    }

    @Test
    fun createPaintForCurrentTool_brushHasWiderStroke() {
        coordinator.selectTool(DrawingTool.PEN)
        val penPaint = coordinator.createPaintForCurrentTool()
        val penWidth = penPaint.strokeWidth
        coordinator.selectTool(DrawingTool.BRUSH)
        val brushPaint = coordinator.createPaintForCurrentTool()
        assertTrue(brushPaint.strokeWidth > penWidth)
    }
}
