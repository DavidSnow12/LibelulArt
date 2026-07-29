package com.animation.libelulart.viewmodel

import android.app.Application
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.animation.libelulart.data.brush.ImportResult
import com.animation.libelulart.data.brush.BrushLibraryPreferences
import com.animation.libelulart.data.brush.BrushPresetRepository
import com.animation.libelulart.data.brush.BrushPreviewKind
import com.animation.libelulart.data.brush.BrushPreviewSpec
import com.animation.libelulart.data.brush.BrushPresetThumbnailStorage
import com.animation.libelulart.data.brush.BrushTextureCatalog
import com.animation.libelulart.data.brush.BrushTextureStorage
import com.animation.libelulart.data.brush.BrushTextureThumbnailStorage
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushBrowserCategory
import com.animation.libelulart.model.BrushBrowserSortMode
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.BrushSettings
import com.animation.libelulart.model.BrushTextureEntry
import com.animation.libelulart.model.browserCategory
import com.animation.libelulart.model.favoriteKey
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.LayerBlendMode
import com.animation.libelulart.model.AnimationProject
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import kotlin.math.roundToInt
import java.util.Date
import java.util.Locale

class BrushStateCoordinator(
    private val application: Application,
    private val coroutineScope: CoroutineScope,
    private val getCurrentProject: () -> AnimationProject,
    private val updateProject: (AnimationProject) -> Unit,
    private val scheduleAutosave: () -> Unit
) {
    private val brushPresetRepository = BrushPresetRepository(application.applicationContext)
    private val brushPresetThumbnailStorage = BrushPresetThumbnailStorage(application.applicationContext)
    private val brushTextureCatalog = BrushTextureCatalog(application.applicationContext)
    private val brushTextureStorage = BrushTextureStorage(application.applicationContext)
    private val brushTextureThumbnailStorage = BrushTextureThumbnailStorage(application.applicationContext)
    private val brushLibraryPreferences = BrushLibraryPreferences(application.applicationContext)

    var brushSettings by mutableStateOf(BrushSettings())
        internal set
    var brushPresets by mutableStateOf<List<BrushPreset>>(emptyList())
        internal set
    var brushPresetThumbnailPaths by mutableStateOf<Map<String, String>>(emptyMap())
        internal set
    var brushBrowserCategory by mutableStateOf(BrushBrowserCategory.SKETCHING)
        internal set
    var brushBrowserCategories by mutableStateOf<List<BrushBrowserCategory>>(emptyList())
        internal set
    var brushTextureEntries by mutableStateOf<List<BrushTextureEntry>>(emptyList())
        internal set
    var brushTextureThumbnailPaths by mutableStateOf<Map<String, String>>(emptyMap())
        internal set
    var isBrushLibraryCompactLayout by mutableStateOf(false)
        internal set
    var showLivePreviewInTuningPanel by mutableStateOf(true)
        internal set
    /** U-9: free-text search in brush library. */
    var brushBrowserQuery by mutableStateOf("")
        internal set
    /** U-9: optional tag chip filter (exact match against derived tags). */
    var brushBrowserActiveTag by mutableStateOf<String?>(null)
        internal set
    /** U-9: show only starred items. */
    var brushBrowserFavoritesOnly by mutableStateOf(false)
        internal set
    var brushBrowserSortMode by mutableStateOf(brushLibraryPreferences.loadSortMode())
        internal set
    var brushFavoriteKeys by mutableStateOf(brushLibraryPreferences.loadFavoriteKeys())
        internal set
    val activeBrushPreviewSpec: BrushPreviewSpec
        get() = BrushPreviewSpec.fromPreset(
            BrushPreset(
                id = lastAppliedPresetId ?: "active-preview",
                name = "Active Preview",
                color = brushSettings.color,
                tool = currentTool,
                size = brushSettings.size,
                opacity = brushSettings.opacity,
                pressureSizeEnabled = brushSettings.pressureSizeEnabled,
                pressureOpacityEnabled = brushSettings.pressureOpacityEnabled,
                stabilization = brushSettings.stabilization,
                smoothing = brushSettings.smoothing,
                shape = brushSettings.shape,
                spacing = brushSettings.spacing,
                customTexturePath = brushSettings.customTexturePath
            ),
            BrushPreviewKind.LIVE_PREVIEW
        )
    var currentTool by mutableStateOf(DrawingTool.PEN)
        internal set
    var lastAppliedPresetId by mutableStateOf<String?>(null)
        internal set
    var brushPresetSelectionPulse by mutableIntStateOf(0)
        internal set
    var isSaveBrushPresetDialogVisible by mutableStateOf(false)
        internal set
    var saveBrushPresetName by mutableStateOf("")
        internal set
    var saveBrushPresetError by mutableStateOf<String?>(null)
        internal set
    var renameBrushPresetId by mutableStateOf<String?>(null)
        internal set
    var renameBrushPresetName by mutableStateOf("")
        internal set
    var renameBrushPresetError by mutableStateOf<String?>(null)
        internal set
    var presetPendingDeletionId by mutableStateOf<String?>(null)
        internal set
    var brushPresetFeedbackMessage by mutableStateOf<String?>(null)
        internal set
    var brushPresetFeedbackIsError by mutableStateOf(false)
        internal set
    var lastBrushPresetImportResult by mutableStateOf<ImportResult?>(null)
        internal set

    var brushSize by mutableFloatStateOf(8f)
        internal set
    var brushOpacity by mutableFloatStateOf(1f)
        internal set

    var paletteColors by mutableStateOf<List<Int>>(
        listOf(
            android.graphics.Color.BLACK,
            android.graphics.Color.DKGRAY,
            android.graphics.Color.GRAY,
            android.graphics.Color.WHITE,
            android.graphics.Color.parseColor("#E53935"), // Red
            android.graphics.Color.parseColor("#43A047"), // Green
            android.graphics.Color.parseColor("#1E88E5"), // Blue
            android.graphics.Color.parseColor("#FDD835"), // Yellow
            android.graphics.Color.parseColor("#8E24AA"), // Purple
            android.graphics.Color.parseColor("#F4511E")  // Orange
        )
    )
        internal set

    var recentColors by mutableStateOf<List<Int>>(emptyList())
        internal set

    fun addColorToPalette(color: Int) {
        if (color !in paletteColors) {
            paletteColors = (paletteColors + color).takeLast(16)
        }
    }

    fun removeColorFromPalette(color: Int) {
        paletteColors = paletteColors.filter { it != color }
    }

    fun addColorToRecent(color: Int) {
        recentColors = (listOf(color) + recentColors.filter { it != color }).take(8)
    }

    /**
     * Fase 11: append a list of harmony/imported colors to the user palette,
     * preserving uniqueness and the 16-slot cap (newest kept).
     */
    fun addColorsToPalette(colors: List<Int>) {
        if (colors.isEmpty()) return
        var next = paletteColors
        colors.forEach { color ->
            if (color !in next) {
                next = (next + color).takeLast(16)
            }
        }
        paletteColors = next
    }

    fun applyHarmonyToPalette(baseColor: Int, type: com.animation.libelulart.model.ColorHarmonyType) {
        val generated = com.animation.libelulart.model.ColorHarmony.generate(baseColor, type)
        addColorsToPalette(generated)
    }

    fun importGplPalette(text: String): Int {
        val parsed = com.animation.libelulart.model.ColorHarmony.parseGpl(text)
        if (parsed.isEmpty()) return 0
        addColorsToPalette(parsed)
        return parsed.size
    }

    private var brushPresetFeedbackJob: Job? = null
    var lastFailedBrushTexturePath: String? = null

    init {
        brushPresets = brushPresetRepository.initializeFactoryPresets()
        refreshBrushPresetThumbnails()
        refreshBrushTextureLibrary()
        refreshBrushBrowserCategories()
    }

    fun updateBrushSize(size: Float) {
        val nextSize = size.coerceIn(0.5f, 500f)
        brushSize = nextSize
        updateCurrentToolSettings { it.copy(size = nextSize) }
    }

    fun updateBrushOpacity(opacity: Float) {
        val nextOpacity = opacity.coerceIn(0f, 1f)
        brushOpacity = nextOpacity
        updateCurrentToolSettings { it.copy(opacity = nextOpacity) }
    }

    fun normalizeBrushDefaults(settings: BrushSettings): BrushSettings {
        return settings.copy(
            tool = when (settings.tool) {
                DrawingTool.BRUSH -> DrawingTool.BRUSH
                DrawingTool.ERASER -> DrawingTool.ERASER
                else -> DrawingTool.PEN
            },
            stabilization = settings.stabilization.coerceIn(0f, 1f).takeIf { it >= 0.02f } ?: 0f,
            smoothing = settings.smoothing.coerceIn(0f, 1f).takeIf { it >= 0.02f } ?: 0f,
            spacing = settings.spacing.coerceIn(0f, 1f).takeIf { it >= 0.02f } ?: 0f,
            customTexturePath = settings.customTexturePath?.takeIf { it.isNotBlank() }
        )
    }

    fun normalizePersistentBrushTool(tool: DrawingTool): DrawingTool {
        return when (tool) {
            DrawingTool.BRUSH, DrawingTool.SMUDGE -> DrawingTool.BRUSH
            DrawingTool.ERASER -> DrawingTool.ERASER
            else -> DrawingTool.PEN
        }
    }

    fun settingsForTool(tool: DrawingTool): BrushSettings {
        return when (tool) {
            DrawingTool.BRUSH, DrawingTool.SMUDGE -> getCurrentProject().brushToolSettings
            DrawingTool.ERASER -> getCurrentProject().eraserToolSettings
            else -> getCurrentProject().penToolSettings
        }
    }

    fun persistToolSettings(
        tool: DrawingTool,
        settings: BrushSettings
    ) {
        val storageTool = normalizePersistentBrushTool(tool)
        // Keep live tool identity (SMUDGE) on the settings object while
        // persisting size/opacity knobs into the brush/pen/eraser buckets.
        val normalized = normalizeBrushDefaults(
            settings.copy(tool = tool)
        )
        val nextProject = when (storageTool) {
            DrawingTool.BRUSH -> getCurrentProject().copy(
                brushSettings = if (
                    currentTool == DrawingTool.BRUSH || currentTool == DrawingTool.SMUDGE
                ) normalized else getCurrentProject().brushSettings,
                brushToolSettings = normalized.copy(tool = DrawingTool.BRUSH)
            )

            DrawingTool.ERASER -> getCurrentProject().copy(
                brushSettings = if (currentTool == DrawingTool.ERASER) normalized else getCurrentProject().brushSettings,
                eraserToolSettings = normalized
            )

            else -> getCurrentProject().copy(
                brushSettings = if (currentTool == DrawingTool.PEN) normalized else getCurrentProject().brushSettings,
                penToolSettings = normalized
            )
        }
        updateProject(nextProject)
    }

    fun syncCurrentToolSettingsToProject() {
        val normalized = normalizeBrushDefaults(
            brushSettings.copy(tool = normalizePersistentBrushTool(currentTool))
        )
        brushSettings = normalized
        brushSize = normalized.size
        brushOpacity = normalized.opacity
        persistToolSettings(currentTool, normalized)
        updateProject(getCurrentProject().copy(brushSettings = normalized))
        scheduleAutosave()
    }

    fun updateCurrentToolSettings(transform: (BrushSettings) -> BrushSettings) {
        val next = normalizeBrushDefaults(
            transform(brushSettings).copy(tool = normalizePersistentBrushTool(currentTool))
        )
        brushSettings = next
        brushSize = next.size
        brushOpacity = next.opacity
        persistToolSettings(currentTool, next)
        updateProject(getCurrentProject().copy(brushSettings = next))
        scheduleAutosave()
    }

    fun syncToolSettingsFromProject(targetProject: AnimationProject): AnimationProject {
        val legacy = normalizeBrushDefaults(targetProject.brushSettings)
        val penSettings = normalizeBrushDefaults(targetProject.penToolSettings.copy(tool = DrawingTool.PEN))
        val brushToolSettings = normalizeBrushDefaults(targetProject.brushToolSettings.copy(tool = DrawingTool.BRUSH))
        val eraserToolSettings = normalizeBrushDefaults(targetProject.eraserToolSettings.copy(tool = DrawingTool.ERASER))
        val activeTool = normalizePersistentBrushTool(legacy.tool)
        val activeSettings = when (activeTool) {
            DrawingTool.BRUSH -> brushToolSettings
            DrawingTool.ERASER -> eraserToolSettings
            else -> penSettings
        }
        val normalizedProject = targetProject.copy(
            brushSettings = activeSettings,
            penToolSettings = penSettings,
            brushToolSettings = brushToolSettings,
            eraserToolSettings = eraserToolSettings
        )
        applyBrushSettings(activeSettings, syncToProject = false)
        return normalizedProject
    }

    fun syncBrushFromProject(targetProject: AnimationProject) {
        val normalizedProject = syncToolSettingsFromProject(targetProject)
        if (targetProject != normalizedProject) {
            updateProject(normalizedProject)
            scheduleAutosave()
        }
    }

    fun syncBrushToProject() {
        syncCurrentToolSettingsToProject()
    }

    fun applyBrushSettings(
        settings: BrushSettings,
        syncToProject: Boolean = true
    ) {
        val normalized = normalizeBrushDefaults(settings)
        brushSettings = normalized
        brushSize = normalized.size
        brushOpacity = normalized.opacity
        currentTool = normalizePersistentBrushTool(normalized.tool)
        refreshBrushBrowserCategories()
        if (syncToProject) {
            persistToolSettings(currentTool, normalized)
            updateProject(getCurrentProject().copy(brushSettings = normalized))
            scheduleAutosave()
        }
    }

    fun buildDefaultPresetName(tool: DrawingTool): String {
        // BUG-BR.7: route through the shared normalizer so an Eraser preset
        // gets "Eraser" in its suggested name instead of being collapsed to Pen.
        val safeTool = BrushPreset.normalizePersistableTool(tool)
        val toolLabel = when (safeTool) {
            DrawingTool.BRUSH -> "Brush"
            DrawingTool.ERASER -> "Eraser"
            else -> "Pen"
        }
        val shapeLabel = brushSettings.shape.name
            .lowercase(Locale.ROOT)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
        val nextIndex = brushPresets.count { preset -> preset.tool == safeTool } + 1
        return "$shapeLabel $toolLabel $nextIndex"
    }

    fun selectTool(tool: DrawingTool) {
        val normalizedTool = when (tool) {
            DrawingTool.BRUSH -> DrawingTool.BRUSH
            DrawingTool.PEN -> DrawingTool.PEN
            DrawingTool.ERASER -> DrawingTool.ERASER
            DrawingTool.SMUDGE -> DrawingTool.SMUDGE
            else -> tool
        }
        val previousBrushTool = currentTool
        if (
            previousBrushTool == DrawingTool.PEN ||
            previousBrushTool == DrawingTool.BRUSH ||
            previousBrushTool == DrawingTool.ERASER ||
            previousBrushTool == DrawingTool.SMUDGE
        ) {
            persistToolSettings(previousBrushTool, brushSettings.copy(tool = previousBrushTool))
        }
        currentTool = normalizedTool
        if (
            normalizedTool == DrawingTool.PEN ||
            normalizedTool == DrawingTool.BRUSH ||
            normalizedTool == DrawingTool.ERASER ||
            normalizedTool == DrawingTool.SMUDGE
        ) {
            val toolSettings = settingsForTool(normalizedTool).copy(tool = normalizedTool)
            brushSettings = normalizeBrushDefaults(toolSettings)
            brushSize = brushSettings.size
            brushOpacity = brushSettings.opacity
            updateProject(getCurrentProject().copy(brushSettings = brushSettings))
        }
        refreshBrushBrowserCategories()
        scheduleAutosave()
    }

    fun setStrokeBlendMode(mode: LayerBlendMode) {
        updateCurrentToolSettings { it.copy(strokeBlendMode = mode) }
    }

    fun updateSmudgeStrength(value: Float) {
        updateCurrentToolSettings { it.copy(smudgeStrength = value.coerceIn(0.05f, 1f)) }
    }

    fun getSuggestedBrushPresetName(): String {
        return buildDefaultPresetName(currentTool)
    }

    fun getSuggestedBrushPresetExportFileName(): String {
        val timestamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        return "brush-presets-$timestamp.json"
    }

    fun showSaveBrushPresetDialog() {
        saveBrushPresetName = getSuggestedBrushPresetName()
        saveBrushPresetError = null
        isSaveBrushPresetDialogVisible = true
    }

    fun updateSaveBrushPresetName(value: String) {
        saveBrushPresetName = value
        saveBrushPresetError = null
    }

    fun dismissSaveBrushPresetDialog() {
        isSaveBrushPresetDialogVisible = false
        saveBrushPresetError = null
    }

    fun confirmSaveBrushPreset() {
        val trimmed = saveBrushPresetName.trim()
        if (trimmed.isEmpty()) {
            saveBrushPresetError = "Introduce un nombre para el preset"
            return
        }
        if (trimmed.length > BrushPresetRepository.MAX_PRESET_NAME_LENGTH) {
            saveBrushPresetError = "Maximo ${BrushPresetRepository.MAX_PRESET_NAME_LENGTH} caracteres"
            return
        }
        saveCurrentAsPreset(trimmed)
        isSaveBrushPresetDialogVisible = false
        saveBrushPresetError = null
    }

    fun saveCurrentAsPreset(name: String) {
        // BUG-BR.7: use the shared normalizer so ERASER survives a save roundtrip
        // (previously this branched to BRUSH or PEN and silently lost the eraser).
        val preset = BrushPreset.fromSettings(
            name = name.trim().ifBlank { buildDefaultPresetName(currentTool) },
            settings = brushSettings
        )
        brushPresets = brushPresetRepository.savePreset(preset)
        refreshBrushPresetThumbnails()
        refreshBrushBrowserCategories()
        showBrushPresetFeedback("Preset guardado: ${brushPresets.lastOrNull { it.id == preset.id }?.name ?: preset.name}")
    }

    fun applyPreset(preset: BrushPreset) {
        applyBrushSettings(preset.toBrushSettings())
        lastFailedBrushTexturePath = null
        lastAppliedPresetId = preset.id
        brushPresetSelectionPulse++
        showBrushPresetFeedback("Preset aplicado: ${preset.name}")
    }

    fun deletePreset(presetId: String) {
        val preset = brushPresets.firstOrNull { it.id == presetId } ?: return
        if (preset.isFactoryPreset) {
            showBrushPresetFeedback("Los presets de fabrica estan protegidos", isError = true)
            return
        }
        brushPresets = brushPresetRepository.deletePreset(presetId)
        brushPresetThumbnailStorage.deleteThumbnail(presetId)
        refreshBrushPresetThumbnails()
        refreshBrushBrowserCategories()
        if (lastAppliedPresetId == presetId) {
            lastAppliedPresetId = null
        }
    }

    fun requestDeletePreset(presetId: String) {
        if (brushPresets.firstOrNull { it.id == presetId }?.isFactoryPreset == true) {
            showBrushPresetFeedback("Los presets de fabrica estan protegidos", isError = true)
            return
        }
        presetPendingDeletionId = presetId
    }

    fun dismissDeletePresetRequest() {
        presetPendingDeletionId = null
    }

    fun confirmDeletePreset() {
        val presetId = presetPendingDeletionId ?: return
        val deletedName = brushPresets.firstOrNull { it.id == presetId }?.name
        deletePreset(presetId)
        presetPendingDeletionId = null
        showBrushPresetFeedback(
            message = if (deletedName != null) "Preset borrado: $deletedName" else "Preset borrado"
        )
    }

    fun beginRenamePreset(presetId: String) {
        val preset = brushPresets.firstOrNull { it.id == presetId } ?: return
        if (preset.isFactoryPreset) {
            showBrushPresetFeedback("Los presets de fabrica estan protegidos", isError = true)
            return
        }
        renameBrushPresetId = preset.id
        renameBrushPresetName = preset.name
        renameBrushPresetError = null
    }

    fun updateRenamePresetName(value: String) {
        renameBrushPresetName = value
        renameBrushPresetError = null
    }

    fun dismissRenamePresetDialog() {
        renameBrushPresetId = null
        renameBrushPresetName = ""
        renameBrushPresetError = null
    }

    fun renamePreset(id: String, newName: String) {
        runCatching {
            brushPresetRepository.renamePreset(id, newName)
        }.onSuccess { updated ->
            brushPresets = updated
            refreshBrushPresetThumbnails()
            refreshBrushBrowserCategories()
            val finalName = updated.firstOrNull { it.id == id }?.name ?: newName.trim()
            dismissRenamePresetDialog()
            showBrushPresetFeedback("Preset renombrado: $finalName")
        }.onFailure { error ->
            renameBrushPresetError = error.message ?: "No se pudo renombrar el preset"
        }
    }

    fun confirmRenamePreset() {
        val presetId = renameBrushPresetId ?: return
        renamePreset(presetId, renameBrushPresetName)
    }

    fun exportBrushPresets(targetUri: Uri) {
        if (brushPresets.isEmpty()) {
            showBrushPresetFeedback("La biblioteca de presets esta vacia", isError = true)
            return
        }
        runCatching {
            val json = brushPresetRepository.exportPresets()
            writeTextToUri(targetUri, json)
        }.onSuccess {
            showBrushPresetFeedback("Presets exportados")
        }.onFailure { error ->
            showBrushPresetFeedback(
                message = error.message ?: "No se pudo exportar la biblioteca de presets",
                isError = true
            )
        }
    }

    fun exportSingleBrushPreset(presetId: String, targetUri: Uri) {
        val preset = brushPresets.firstOrNull { it.id == presetId }
        if (preset == null) {
            showBrushPresetFeedback("El preset no existe", isError = true)
            return
        }
        runCatching {
            val json = com.animation.libelulart.data.brush.BrushPresetPackager.exportPreset(preset)
            writeTextToUri(targetUri, json)
        }.onSuccess {
            showBrushPresetFeedback("Preset '${preset.name}' exportado")
        }.onFailure { error ->
            showBrushPresetFeedback(
                message = error.message ?: "No se pudo exportar el preset",
                isError = true
            )
        }
    }

    fun importSingleBrushPreset(sourceUri: Uri) {
        runCatching {
            val json = readTextFromUri(sourceUri)
            com.animation.libelulart.data.brush.BrushPresetPackager.importPreset(json)
                ?: throw IllegalArgumentException("Formato de preset invalido o corrupto")
        }.onSuccess { preset ->
            brushPresetRepository.savePreset(preset)
            brushPresets = brushPresetRepository.loadPresets()
            refreshBrushPresetThumbnails()
            refreshBrushBrowserCategories()
            showBrushPresetFeedback("Preset '${preset.name}' importado con exito")
        }.onFailure { error ->
            showBrushPresetFeedback(
                message = error.message ?: "No se pudo importar el preset. Formato incorrecto",
                isError = true
            )
        }
    }

    fun importBrushPresets(sourceUri: Uri) {
        runCatching {
            val json = readTextFromUri(sourceUri)
            brushPresetRepository.importPresets(json)
        }.onSuccess { result ->
            lastBrushPresetImportResult = result
            brushPresets = brushPresetRepository.loadPresets()
            refreshBrushPresetThumbnails()
            refreshBrushBrowserCategories()
            val isError = result.imported == 0
            showBrushPresetFeedback(buildImportSummary(result), isError = isError)
        }.onFailure { error ->
            lastBrushPresetImportResult = ImportResult(
                errors = listOf(error.message ?: "No se pudo importar la biblioteca de presets")
            )
            showBrushPresetFeedback(
                message = error.message ?: "No se pudo importar la biblioteca de presets",
                isError = true
            )
        }
    }

    fun clearBrushPresetFeedback() {
        brushPresetFeedbackJob?.cancel()
        brushPresetFeedbackMessage = null
        brushPresetFeedbackIsError = false
        lastBrushPresetImportResult = null
    }

    private fun buildImportSummary(result: ImportResult): String {
        val parts = mutableListOf<String>()
        parts += "${result.imported} importados"
        if (result.renamed > 0) {
            parts += "${result.renamed} renombrados"
        }
        if (result.skipped > 0) {
            parts += "${result.skipped} omitidos"
        }
        if (result.errors.isNotEmpty()) {
            parts += "${result.errors.size} errores"
        }
        return "Importacion completada: ${parts.joinToString(", ")}"
    }

    fun showBrushPresetFeedback(
        message: String,
        isError: Boolean = false
    ) {
        brushPresetFeedbackJob?.cancel()
        brushPresetFeedbackMessage = message
        brushPresetFeedbackIsError = isError
        brushPresetFeedbackJob = coroutineScope.launch {
            delay(2400L)
            brushPresetFeedbackMessage = null
            brushPresetFeedbackIsError = false
        }
    }

    fun refreshBrushPresetThumbnails() {
        brushPresetThumbnailPaths = runCatching {
            brushPresetThumbnailStorage.refreshThumbnails(brushPresets)
        }.getOrDefault(emptyMap())
    }

    fun refreshBrushTextureLibrary() {
        brushTextureEntries = runCatching {
            brushTextureCatalog.loadEntries()
        }.getOrDefault(emptyList())
        brushTextureThumbnailPaths = runCatching {
            brushTextureThumbnailStorage.refreshThumbnails(brushTextureEntries)
        }.getOrDefault(emptyMap())
        refreshBrushBrowserCategories()
    }

    fun refreshBrushBrowserCategories() {
        val visiblePresets = brushPresets
            .filter { preset -> preset.tool == currentTool }
            .ifEmpty { brushPresets }
        val categories = buildList {
            val factoryVisible = visiblePresets.filter { it.isFactoryPreset }
            BrushBrowserCategory.entries
                .filterNot { it == BrushBrowserCategory.USER_BRUSHES || it.isTextureCategory }
                .forEach { category ->
                    if (factoryVisible.any { it.browserCategory() == category }) {
                        add(category)
                    }
                }
            if (brushTextureEntries.any { it.browserCategory() == BrushBrowserCategory.TEXTURES }) {
                add(BrushBrowserCategory.TEXTURES)
            }
            if (brushTextureEntries.any { it.browserCategory() == BrushBrowserCategory.IMPORTED }) {
                add(BrushBrowserCategory.IMPORTED)
            }
            if (visiblePresets.any { !it.isFactoryPreset }) {
                add(BrushBrowserCategory.USER_BRUSHES)
            }
        }.distinct()
        brushBrowserCategories = categories
        if (brushBrowserCategory !in categories) {
            brushBrowserCategory = categories.firstOrNull() ?: BrushBrowserCategory.TEXTURES
        }
    }

    private fun readTextFromUri(uri: Uri): String {
        if (uri.scheme == "file") {
            val path = requireNotNull(uri.path) { "Ruta de archivo invalida" }
            return File(path).readText()
        }
        val resolver = application.contentResolver
        return resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: throw IllegalStateException("No se pudo leer el archivo seleccionado")
    }

    private fun writeTextToUri(
        uri: Uri,
        content: String
    ) {
        if (uri.scheme == "file") {
            val path = requireNotNull(uri.path) { "Ruta de archivo invalida" }
            File(path).apply {
                parentFile?.mkdirs()
                writeText(content)
            }
            return
        }
        val resolver = application.contentResolver
        resolver.openOutputStream(uri, "w")?.bufferedWriter()?.use { writer ->
            writer.write(content)
        } ?: throw IllegalStateException("No se pudo abrir el destino seleccionado")
    }

    fun selectBrushBrowserCategory(category: BrushBrowserCategory) {
        if (category in brushBrowserCategories) {
            brushBrowserCategory = category
        }
    }

    fun updateBrushBrowserQuery(query: String) {
        brushBrowserQuery = query
    }

    fun selectBrushBrowserTag(tag: String?) {
        brushBrowserActiveTag = tag?.takeIf { it.isNotBlank() }
    }

    fun toggleBrushBrowserFavoritesOnly() {
        brushBrowserFavoritesOnly = !brushBrowserFavoritesOnly
    }

    fun setBrushBrowserSortMode(mode: BrushBrowserSortMode) {
        if (brushBrowserSortMode == mode) return
        brushBrowserSortMode = mode
        brushLibraryPreferences.saveSortMode(mode)
    }

    fun isBrushFavorite(key: String): Boolean = key in brushFavoriteKeys

    fun toggleBrushFavorite(key: String) {
        val next = if (key in brushFavoriteKeys) {
            brushFavoriteKeys - key
        } else {
            brushFavoriteKeys + key
        }
        brushFavoriteKeys = next
        brushLibraryPreferences.saveFavoriteKeys(next)
    }

    fun togglePresetFavorite(preset: BrushPreset) {
        toggleBrushFavorite(preset.favoriteKey())
    }

    fun toggleTextureFavorite(entry: BrushTextureEntry) {
        toggleBrushFavorite(entry.favoriteKey())
    }

    fun updateBrushLibraryCompactLayout(isCompact: Boolean) {
        isBrushLibraryCompactLayout = isCompact
    }

    fun updateShowLivePreviewInTuningPanel(enabled: Boolean) {
        showLivePreviewInTuningPanel = enabled
    }

    fun applyBrushTextureReference(reference: String?) {
        val normalizedReference = reference?.takeIf { it.isNotBlank() }
        if (brushSettings.customTexturePath == normalizedReference) return
        updateCurrentToolSettings { it.copy(customTexturePath = normalizedReference) }
        lastFailedBrushTexturePath = null
        brushBrowserCategory = when {
            normalizedReference.isNullOrBlank() -> BrushBrowserCategory.TEXTURES
            normalizedReference.startsWith("asset://") -> BrushBrowserCategory.TEXTURES
            else -> BrushBrowserCategory.IMPORTED
        }
        showBrushPresetFeedback(
            if (normalizedReference == null) "Textura procedural activada" else "Textura aplicada"
        )
    }

    fun onBrushTextureLoadFailed(texturePath: String) {
        if (brushSettings.customTexturePath != texturePath || lastFailedBrushTexturePath == texturePath) {
            return
        }
        lastFailedBrushTexturePath = texturePath
        updateCurrentToolSettings { it.copy(customTexturePath = null) }
        showBrushPresetFeedback("La textura no se pudo cargar y se desactivo", isError = true)
    }

    fun setBrushColor(color: Int) {
        updateCurrentToolSettings { it.copy(color = color) }
        addColorToRecent(color)
    }

    fun importBrushTexture(sourceUri: Uri) {
        runCatching {
            brushTextureStorage.importTexture(sourceUri)
        }.onSuccess { texturePath ->
            updateCurrentToolSettings { it.copy(customTexturePath = texturePath) }
            lastFailedBrushTexturePath = null
            refreshBrushTextureLibrary()
            brushBrowserCategory = BrushBrowserCategory.IMPORTED
            showBrushPresetFeedback("Textura importada")
        }.onFailure { error ->
            showBrushPresetFeedback(
                message = error.message ?: "No se pudo importar la textura",
                isError = true
            )
        }
    }

    fun clearBrushTexture() {
        if (brushSettings.customTexturePath == null) return
        updateCurrentToolSettings { it.copy(customTexturePath = null) }
        lastFailedBrushTexturePath = null
        showBrushPresetFeedback("Textura quitada")
    }

    fun setPressureSizeEnabled(enabled: Boolean) {
        updateCurrentToolSettings { it.copy(pressureSizeEnabled = enabled) }
    }

    fun setPressureOpacityEnabled(enabled: Boolean) {
        updateCurrentToolSettings { it.copy(pressureOpacityEnabled = enabled) }
    }

    fun updateBrushStabilization(value: Float) {
        val snapped = if (value < 0.02f) 0f else value
        updateCurrentToolSettings { it.copy(stabilization = snapped.coerceIn(0f, 1f)) }
    }

    fun updateBrushSmoothing(value: Float) {
        val snapped = if (value < 0.02f) 0f else value
        updateCurrentToolSettings { it.copy(smoothing = snapped.coerceIn(0f, 1f)) }
    }

    fun setBrushShape(shape: BrushShape) {
        updateCurrentToolSettings { it.copy(shape = shape) }
    }

    fun updateBrushSpacing(value: Float) {
        val snapped = if (value < 0.02f) 0f else value
        updateCurrentToolSettings { it.copy(spacing = snapped.coerceIn(0f, 1f)) }
    }

    /**
     * Sprint1 D-2: flood-fill tolerance setter. Stored on `BrushSettings`
     * (0..255 color distance). Persisted as part of the preset via the
     * existing `updateCurrentToolSettings` path so undo/redo and brush
     * preset save/load round-trip the new field for free.
     */
    fun setBrushFillTolerance(tolerance: Int) {
        updateCurrentToolSettings {
            it.copy(fillTolerance = tolerance.coerceIn(0, 255))
        }
    }

    /** Sprint1 D-7: sample merged layers when flood-filling. */
    fun setFillSampleMerged(enabled: Boolean) {
        updateCurrentToolSettings { it.copy(fillSampleMerged = enabled) }
    }

    /** Sprint1 D-7: 8-connected flood fill vs 4-connected. */
    fun setFillEightConnected(enabled: Boolean) {
        updateCurrentToolSettings { it.copy(fillEightConnected = enabled) }
    }

    /** Sprint1 D-5: eraser edge hardness 0..1 (soft → hard). */
    fun setEraserHardness(hardness: Float) {
        updateCurrentToolSettings {
            it.copy(eraserHardness = hardness.coerceIn(0f, 1f))
        }
    }

    /** Sprint1 D-3: lasso geometry freehand / rect / ellipse / polygon. */
    fun setLassoShape(shape: com.animation.libelulart.model.LassoShape) {
        updateCurrentToolSettings { it.copy(lassoShape = shape) }
    }

    fun updatePressureCurve(x: Float, y: Float) {
        updateCurrentToolSettings {
            it.copy(
                pressureCurveX = x.coerceIn(0f, 1f),
                pressureCurveY = y.coerceIn(0f, 1f),
                // Keep size channel in sync with legacy pressure curve editor.
                sizeCurveX = x.coerceIn(0f, 1f),
                sizeCurveY = y.coerceIn(0f, 1f)
            )
        }
    }

    fun updateDynamicsCurve(channel: com.animation.libelulart.model.DynamicsChannel, x: Float, y: Float) {
        val cx = x.coerceIn(0f, 1f)
        val cy = y.coerceIn(0f, 1f)
        updateCurrentToolSettings { s ->
            when (channel) {
                com.animation.libelulart.model.DynamicsChannel.SIZE ->
                    s.copy(sizeCurveX = cx, sizeCurveY = cy, pressureCurveX = cx, pressureCurveY = cy)
                com.animation.libelulart.model.DynamicsChannel.OPACITY ->
                    s.copy(opacityCurveX = cx, opacityCurveY = cy)
                com.animation.libelulart.model.DynamicsChannel.FLOW ->
                    s.copy(flowCurveX = cx, flowCurveY = cy)
                com.animation.libelulart.model.DynamicsChannel.SCATTER ->
                    s.copy(scatterCurveX = cx, scatterCurveY = cy)
                com.animation.libelulart.model.DynamicsChannel.ROTATION ->
                    s.copy(rotationCurveX = cx, rotationCurveY = cy)
            }
        }
    }

    fun updateVelocitySizeAmount(value: Float) {
        updateCurrentToolSettings { it.copy(velocitySizeAmount = value.coerceIn(0f, 1f)) }
    }

    fun updateTiltSizeAmount(value: Float) {
        updateCurrentToolSettings { it.copy(tiltSizeAmount = value.coerceIn(0f, 1f)) }
    }

    fun updateScatterAmount(value: Float) {
        updateCurrentToolSettings { it.copy(scatterAmount = value.coerceIn(0f, 1f)) }
    }

    fun updateSizeJitter(value: Float) {
        updateCurrentToolSettings { it.copy(sizeJitter = value.coerceIn(0f, 1f)) }
    }

    fun updateRotationJitter(value: Float) {
        updateCurrentToolSettings { it.copy(rotationJitter = value.coerceIn(0f, 1f)) }
    }

    fun updateStampCount(value: Float) {
        // Slider 0..1 maps to count 1..8
        val count = (1 + (value.coerceIn(0f, 1f) * 7f).roundToInt()).coerceIn(1, 8)
        updateCurrentToolSettings { it.copy(stampCount = count) }
    }

    fun updateHueJitter(value: Float) {
        updateCurrentToolSettings { it.copy(hueJitter = value.coerceIn(0f, 1f)) }
    }

    fun updateSatJitter(value: Float) {
        updateCurrentToolSettings { it.copy(satJitter = value.coerceIn(0f, 1f)) }
    }

    fun updateLumJitter(value: Float) {
        updateCurrentToolSettings { it.copy(lumJitter = value.coerceIn(0f, 1f)) }
    }

    fun updateDualBrushAmount(value: Float) {
        updateCurrentToolSettings { it.copy(dualBrushAmount = value.coerceIn(0f, 1f)) }
    }

    fun updateWetEdge(value: Float) {
        updateCurrentToolSettings { it.copy(wetEdge = value.coerceIn(0f, 1f)) }
    }

    fun updatePathSmoothAmount(value: Float) {
        updateCurrentToolSettings { it.copy(pathSmoothAmount = value.coerceIn(0f, 1f)) }
    }

    fun setBezierPenMode(enabled: Boolean) {
        updateCurrentToolSettings { it.copy(bezierPenMode = enabled) }
    }

    fun setSelectionCombineMode(mode: com.animation.libelulart.model.SelectionCombineMode) {
        updateCurrentToolSettings { it.copy(selectionCombineMode = mode) }
    }

    fun setFillStyle(style: com.animation.libelulart.model.FillStyle) {
        updateCurrentToolSettings { it.copy(fillStyle = style) }
    }

    fun setGradientColorEnd(color: Int) {
        updateCurrentToolSettings { it.copy(gradientColorEnd = color) }
    }

    fun createPaintForCurrentTool(): Paint {
        return Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            strokeCap = when (brushSettings.shape) {
                BrushShape.ROUND -> Paint.Cap.ROUND
                BrushShape.SQUARE -> Paint.Cap.SQUARE
                BrushShape.CALLIGRAPHY -> Paint.Cap.SQUARE
                BrushShape.MARKER -> Paint.Cap.ROUND
                BrushShape.PENCIL -> Paint.Cap.ROUND
                BrushShape.AIRBRUSH -> Paint.Cap.ROUND
            }
            strokeJoin = when (brushSettings.shape) {
                BrushShape.ROUND -> Paint.Join.ROUND
                BrushShape.SQUARE -> Paint.Join.BEVEL
                BrushShape.CALLIGRAPHY -> Paint.Join.ROUND
                BrushShape.MARKER -> Paint.Join.ROUND
                BrushShape.PENCIL -> Paint.Join.ROUND
                BrushShape.AIRBRUSH -> Paint.Join.ROUND
            }
            strokeWidth = brushSize

            when (currentTool) {
                DrawingTool.PEN -> {
                    color = brushSettings.color
                    alpha = (brushOpacity * 255).toInt()
                }
                DrawingTool.BRUSH -> {
                    color = brushSettings.color
                    alpha = (brushOpacity * 180).toInt() // softer
                    strokeWidth = brushSize * 1.5f
                }
                DrawingTool.SMUDGE -> {
                    color = brushSettings.color
                    alpha = (brushOpacity * 200).toInt()
                    strokeWidth = brushSize * 1.2f
                }
                DrawingTool.ERASER -> {
                    // Sprint1 D-5: DST_OUT + opacity flow (CLEAR ignored alpha).
                    color = android.graphics.Color.BLACK
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                    strokeWidth = brushSize * 2f
                    alpha = (brushOpacity * 255).toInt().coerceIn(1, 255)
                }
                DrawingTool.FILL, DrawingTool.MAGIC_WAND -> {
                    color = brushSettings.color
                    alpha = (brushOpacity * 255).toInt()
                    style = Paint.Style.FILL
                }
                DrawingTool.LASSO -> {
                    color = brushSettings.color
                    alpha = (brushOpacity * 255).toInt()
                }
                DrawingTool.TRANSFORM -> {
                    color = brushSettings.color
                    alpha = (brushOpacity * 255).toInt()
                }
            }
        }
    }
}
