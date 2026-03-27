package com.animation.libelulart.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.animation.libelulart.data.brush.ImportResult
import com.animation.libelulart.data.brush.BrushPresetRepository
import com.animation.libelulart.data.brush.BrushPreviewKind
import com.animation.libelulart.data.brush.BrushPreviewSpec
import com.animation.libelulart.data.brush.BrushPresetThumbnailStorage
import com.animation.libelulart.data.brush.BrushTextureCatalog
import com.animation.libelulart.data.brush.BrushTextureStorage
import com.animation.libelulart.data.brush.BrushTextureThumbnailStorage
import com.animation.libelulart.data.project.ProjectFileRepository
import com.animation.libelulart.data.project.ProjectSummary
import com.animation.libelulart.export.AlphaVideoCapability
import com.animation.libelulart.export.AlphaVideoCapabilityProbe
import com.animation.libelulart.export.AnimationExporter
import com.animation.libelulart.export.ExportFormat
import com.animation.libelulart.export.ExportSceneScope
import com.animation.libelulart.export.ExportRequestValidator
import com.animation.libelulart.export.FrameRenderUtils
import com.animation.libelulart.export.ExportRequest
import com.animation.libelulart.export.PendingExportRequest
import com.animation.libelulart.export.PreparedExportRequest
import com.animation.libelulart.export.WorkspaceCompositor
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushBrowserCategory
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.BrushSettings
import com.animation.libelulart.model.BrushTextureEntry
import com.animation.libelulart.model.browserCategory
import com.animation.libelulart.model.CanvasSelectionAction
import com.animation.libelulart.model.CanvasSelectionActionRequest
import com.animation.libelulart.model.CanvasSelectionHandleLayout
import com.animation.libelulart.model.CanvasSelectionClipboard
import com.animation.libelulart.model.CanvasSelectionTransformMode
import com.animation.libelulart.model.DEFAULT_CANVAS_COLOR
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.LayerBitmapSource
import com.animation.libelulart.model.LayerTileSource
import com.animation.libelulart.model.Layer
import com.animation.libelulart.model.OnionSkinSettings
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.SceneSelectionResolver
import com.animation.libelulart.model.TiledLayerRaster
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.timeline.TimelineActiveInteraction
import com.animation.libelulart.timeline.TimelineBoxSelection
import com.animation.libelulart.timeline.TimelineBlockPlacement
import com.animation.libelulart.timeline.TimelineDragSession
import com.animation.libelulart.timeline.TimelineBlockRelativeOffset
import com.animation.libelulart.timeline.TimelineDetailMode
import com.animation.libelulart.timeline.TimelineLayoutEngine
import com.animation.libelulart.timeline.TimelineRangeHandle
import com.animation.libelulart.timeline.TimelineRangeSelection
import com.animation.libelulart.timeline.TimelineResizeBlockState
import com.animation.libelulart.timeline.TimelineResizeSession
import com.animation.libelulart.timeline.TimelineRenderState
import com.animation.libelulart.timeline.TimelineSceneIndex
import com.animation.libelulart.timeline.TimelineScrubSession
import com.animation.libelulart.timeline.TimelineViewportState
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

class AnimationViewModel(application: Application) : AndroidViewModel(application) {

    private val brushPresetRepository = BrushPresetRepository(application.applicationContext)
    private val brushPresetThumbnailStorage = BrushPresetThumbnailStorage(application.applicationContext)
    private val brushTextureCatalog = BrushTextureCatalog(application.applicationContext)
    private val brushTextureStorage = BrushTextureStorage(application.applicationContext)
    private val brushTextureThumbnailStorage = BrushTextureThumbnailStorage(application.applicationContext)
    private val projectRepository = ProjectFileRepository(application.applicationContext)
    private val animationExporter = AnimationExporter(application.applicationContext)
    private val alphaVideoCapabilityProbe = AlphaVideoCapabilityProbe(application.applicationContext)

    var currentProjectId by mutableStateOf("")
        private set

    var availableProjects by mutableStateOf<List<ProjectSummary>>(emptyList())
        private set

    var currentSceneId by mutableStateOf<Long?>(null)
        private set

    private var autoSaveJob: Job? = null
    private val autoSaveMutex = Mutex()
    private var brushPresetFeedbackJob: Job? = null
    private var lastFailedBrushTexturePath: String? = null
    private var lastAddFrameTime = 0L

    // Project state
    var project by mutableStateOf(AnimationProject())
        private set

    // Current selections
    var currentBlockId by mutableStateOf<Long?>(null)
        private set
    var selectedBlockIds by mutableStateOf(setOf<Long>())
        private set
    var isTimelineSelectionMode by mutableStateOf(false)
        private set
    var isTimelineRangeMode by mutableStateOf(false)
        private set
    var isTimelineRippleMode by mutableStateOf(true)
        private set
    var rangeStartSlot by mutableStateOf<Int?>(null)
        private set
    var rangeEndSlot by mutableStateOf<Int?>(null)
        private set
    private var lastFocusedBlockId: Long? = null
    var currentLayerIndex by mutableIntStateOf(0)
        private set
    var currentFrameIndex by mutableIntStateOf(0)
        private set

    // Drawing tools
    var brushSettings by mutableStateOf(BrushSettings())
        private set
    var brushPresets by mutableStateOf<List<BrushPreset>>(emptyList())
        private set
    var brushPresetThumbnailPaths by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var brushBrowserCategory by mutableStateOf(BrushBrowserCategory.SKETCHING)
        private set
    var brushBrowserCategories by mutableStateOf<List<BrushBrowserCategory>>(emptyList())
        private set
    var brushTextureEntries by mutableStateOf<List<BrushTextureEntry>>(emptyList())
        private set
    var brushTextureThumbnailPaths by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var isBrushLibraryCompactLayout by mutableStateOf(false)
        private set
    var showLivePreviewInTuningPanel by mutableStateOf(true)
        private set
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
        private set
    var hasCanvasSelection by mutableStateOf(false)
        private set
    var isCanvasSelectionPanelVisible by mutableStateOf(false)
        private set
    var canvasSelectionTransformMode by mutableStateOf(CanvasSelectionTransformMode.NORMAL)
        private set
    var canvasSelectionHandleLayout by mutableStateOf(CanvasSelectionHandleLayout.FOUR)
        private set
    var pendingCanvasSelectionAction by mutableStateOf<CanvasSelectionActionRequest?>(null)
        private set
    var canPasteCanvasSelection by mutableStateOf(false)
        private set
    var lastAppliedPresetId by mutableStateOf<String?>(null)
        private set
    var brushPresetSelectionPulse by mutableIntStateOf(0)
        private set
    var isSaveBrushPresetDialogVisible by mutableStateOf(false)
        private set
    var saveBrushPresetName by mutableStateOf("")
        private set
    var saveBrushPresetError by mutableStateOf<String?>(null)
        private set
    var renameBrushPresetId by mutableStateOf<String?>(null)
        private set
    var renameBrushPresetName by mutableStateOf("")
        private set
    var renameBrushPresetError by mutableStateOf<String?>(null)
        private set
    var presetPendingDeletionId by mutableStateOf<String?>(null)
        private set
    var brushPresetFeedbackMessage by mutableStateOf<String?>(null)
        private set
    var brushPresetFeedbackIsError by mutableStateOf(false)
        private set
    var lastBrushPresetImportResult by mutableStateOf<ImportResult?>(null)
        private set

    // Brush sliders
    var brushSize by mutableFloatStateOf(8f)
        private set
    var brushOpacity by mutableFloatStateOf(1f)
        private set

    // Onion skin
    var onionSkinSettings by mutableStateOf(OnionSkinSettings())
        private set

    // Playback
    var isPlaying by mutableStateOf(false)
        private set
    private var playbackJob: Job? = null
    private var onionSkinEnabledBeforePlayback: Boolean = false
    private var shouldRestoreOnionSkinAfterPlayback: Boolean = false
    private var canvasSelectionActionNonce = 0L
    private var canvasSelectionClipboard: CanvasSelectionClipboard? = null

    // Canvas dimensions
    var canvasWidth by mutableIntStateOf(1920)
        private set
    var canvasHeight by mutableIntStateOf(1080)
        private set

    // Frame version counter to trigger canvas recomposition (content changes)
    var frameVersion by mutableIntStateOf(0)
        private set

    // Timeline-only version counter (UI changes that don't affect canvas content)
    var timelineVersion by mutableIntStateOf(0)
        private set

    // Content version shared by onion skin + async previews to keep both in sync.
    var contentVersion by mutableIntStateOf(0)
        private set

    // Timeline zoom controls the visual slot width for frame-based editing.
    var timelineViewport by mutableStateOf(TimelineViewportState())
        private set
    var timelineOverviewScaleX by mutableStateOf(1f)
        private set
    var timelineOverviewScaleY by mutableStateOf(1f)
        private set
    private var cachedTimelineSceneIndex: TimelineSceneIndex? = null
    private var cachedTimelineSceneIndexContentVersion: Int = -1
    private var cachedTimelineSceneIndexDataVersion: Int = -1
    private var timelineDataVersion: Int = 0
    private val blockPreviewVersions = mutableMapOf<Long, Int>()

    fun updateTimelineOverviewScaleX(scale: Float) {
        timelineOverviewScaleX = scale.coerceIn(0.22f, 1f)
    }

    fun updateTimelineOverviewScaleY(scale: Float) {
        timelineOverviewScaleY = scale.coerceIn(0.35f, 1f)
    }

    fun invalidateTimelineStructure() {
        cachedTimelineSceneIndex = null
        timelineDragSession = null
        timelineResizeSession = null
        timelineDataVersion++
        timelineVersion++
    }

    var currentSubFrameIndex by mutableIntStateOf(0)
        private set
    var timelineDragSession by mutableStateOf<TimelineDragSession?>(null)
        private set
    var timelineScrubSession by mutableStateOf<TimelineScrubSession?>(null)
        private set
    var timelineResizeSession by mutableStateOf<TimelineResizeSession?>(null)
        private set
    var activeTimelineInteraction by mutableStateOf(TimelineActiveInteraction.NONE)
        private set
    private var blockResizeDirty: Boolean = false

    // ===== Undo/Redo System =====

    private sealed interface EditorHistoryEntry

    private data class RasterHistoryEntry(
        val sceneId: Long,
        val blockId: Long,
        val layerId: Long,
        val snapshot: TiledLayerRaster
    ) : EditorHistoryEntry

    private data class TimelineBlockLayoutState(
        val blockId: Long,
        val timeIndex: Int,
        val laneIndex: Int,
        val zOrder: Int,
        val durationUnits: Int
    )

    private data class TimelineLayoutHistoryEntry(
        val sceneId: Long,
        val blockStates: List<TimelineBlockLayoutState>,
        val selectedBlockIds: Set<Long>,
        val focusedBlockId: Long?,
        val layerIndex: Int,
        val selectionModeActive: Boolean
    ) : EditorHistoryEntry

    private data class RasterHistoryTarget(
        val scene: Scene,
        val block: TimelineBlock,
        val layer: Layer,
        val layerIndex: Int
    )

    internal data class SceneFrameVisualSignature(
        val frameIndex: Int,
        val cacheToken: String
    )

    private val undoStack = ArrayDeque<EditorHistoryEntry>()
    private val redoStack = ArrayDeque<EditorHistoryEntry>()
    private val maxUndoSteps = 20
    private var saveGeneration: Long = 0L

    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    var isExporting by mutableStateOf(false)
        private set
    var lastExportLabel by mutableStateOf<String?>(null)
        private set
    var exportError by mutableStateOf<String?>(null)
        private set
    var alphaVideoCapability by mutableStateOf<AlphaVideoCapability>(AlphaVideoCapability.Unknown)
        private set

    init {
        brushPresets = brushPresetRepository.initializeFactoryPresets()
        refreshBrushPresetThumbnails()
        refreshBrushTextureLibrary()
        refreshBrushBrowserCategories()
        val loaded = projectRepository.loadLastOpenedProject()
        if (loaded != null) {
            currentProjectId = loaded.first
            project = loaded.second
            blockPreviewVersions.clear()
            ensureProjectScenesInitialized()
            canvasWidth = project.canvasWidth
            canvasHeight = project.canvasHeight
            syncBrushFromProject(project)
            initializeSceneSelection()
            contentVersion++
        } else {
            createNewProject(project.name)
        }
        refreshProjectList()
    }

    private fun normalizeBrushDefaults(settings: BrushSettings): BrushSettings {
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

    private fun normalizePersistentBrushTool(tool: DrawingTool): DrawingTool {
        return when (tool) {
            DrawingTool.BRUSH -> DrawingTool.BRUSH
            DrawingTool.ERASER -> DrawingTool.ERASER
            else -> DrawingTool.PEN
        }
    }

    private fun settingsForTool(tool: DrawingTool): BrushSettings {
        return when (tool) {
            DrawingTool.BRUSH -> project.brushToolSettings
            DrawingTool.ERASER -> project.eraserToolSettings
            else -> project.penToolSettings
        }
    }

    private fun persistToolSettings(
        tool: DrawingTool,
        settings: BrushSettings
    ) {
        val normalizedTool = normalizePersistentBrushTool(tool)
        val normalized = normalizeBrushDefaults(
            settings.copy(tool = normalizedTool)
        )
        project = when (normalizedTool) {
            DrawingTool.BRUSH -> project.copy(
                brushSettings = if (currentTool == DrawingTool.BRUSH) normalized else project.brushSettings,
                brushToolSettings = normalized
            )

            DrawingTool.ERASER -> project.copy(
                brushSettings = if (currentTool == DrawingTool.ERASER) normalized else project.brushSettings,
                eraserToolSettings = normalized
            )

            else -> project.copy(
                brushSettings = if (currentTool == DrawingTool.PEN) normalized else project.brushSettings,
                penToolSettings = normalized
            )
        }
    }

    private fun syncCurrentToolSettingsToProject() {
        val normalized = normalizeBrushDefaults(
            brushSettings.copy(tool = normalizePersistentBrushTool(currentTool))
        )
        brushSettings = normalized
        brushSize = normalized.size
        brushOpacity = normalized.opacity
        persistToolSettings(currentTool, normalized)
        project = project.copy(brushSettings = normalized)
        scheduleAutosave()
    }

    private fun updateCurrentToolSettings(transform: (BrushSettings) -> BrushSettings) {
        val next = normalizeBrushDefaults(
            transform(brushSettings).copy(tool = normalizePersistentBrushTool(currentTool))
        )
        brushSettings = next
        brushSize = next.size
        brushOpacity = next.opacity
        persistToolSettings(currentTool, next)
        project = project.copy(brushSettings = next)
        scheduleAutosave()
    }

    private fun syncToolSettingsFromProject(targetProject: AnimationProject): AnimationProject {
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

    private fun syncBrushFromProject(targetProject: AnimationProject) {
        val normalizedProject = syncToolSettingsFromProject(targetProject)
        if (targetProject != normalizedProject) {
            project = normalizedProject
            scheduleAutosave()
        }
    }

    private fun syncBrushToProject() {
        syncCurrentToolSettingsToProject()
    }

    private fun applyBrushSettings(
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
            project = project.copy(brushSettings = normalized)
            scheduleAutosave()
        }
    }

    private fun buildDefaultPresetName(tool: DrawingTool): String {
        val safeTool = if (tool == DrawingTool.BRUSH) DrawingTool.BRUSH else DrawingTool.PEN
        val toolLabel = if (safeTool == DrawingTool.BRUSH) "Brush" else "Pen"
        val shapeLabel = brushSettings.shape.name
            .lowercase(Locale.ROOT)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
        val nextIndex = brushPresets.count { preset -> preset.tool == safeTool } + 1
        return "$shapeLabel $toolLabel $nextIndex"
    }

    private fun stageRect(): Rect = WorkspaceCompositor.stageRect(project)

    private fun createEmptyLayer(
        name: String = "Drawing",
        opacity: Float = 1f,
        isVisible: Boolean = true,
        isLocked: Boolean = false
    ): Layer {
        return Layer(
            name = name,
            opacity = opacity,
            isVisible = isVisible,
            isLocked = isLocked
        )
    }

    private fun cloneLayer(source: Layer, nameOverride: String = source.name): Layer {
        source.sourceRef?.let { sourceRef ->
            return Layer(
                name = nameOverride,
                opacity = source.opacity,
                isVisible = source.isVisible,
                isLocked = source.isLocked,
                sourceRef = sourceRef
            )
        }
        if (source.raster == null && (source.bitmap == null || source.bitmap?.isRecycled == true)) {
            return Layer(
                name = nameOverride,
                opacity = source.opacity,
                isVisible = source.isVisible,
                isLocked = source.isLocked
            )
        }
        WorkspaceCompositor.ensureLayerRaster(source, project)
        val clone = Layer(
            name = nameOverride,
            raster = source.raster?.deepCopy(),
            opacity = source.opacity,
            isVisible = source.isVisible,
            isLocked = source.isLocked
        )
        WorkspaceCompositor.refreshLayerStageCache(clone, project)
        return clone
    }

    private fun mergeRasterOnto(base: TiledLayerRaster, overlay: TiledLayerRaster, alpha: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        }
        overlay.forEachTile { coord, bitmap ->
            base.drawBitmapAt(
                bitmap = bitmap,
                left = (coord.column * overlay.tileSize).toFloat(),
                top = (coord.row * overlay.tileSize).toFloat(),
                paint = paint
            )
        }
    }

    /** Saves current frame bitmap as an undo snapshot before a new stroke. */
    fun pushUndoSnapshot() {
        val entry = buildHistoryEntryForCurrentLayer() ?: return
        pushHistoryEntry(entry)
    }

    /** Undo: restore previous raster from the undo stack. */
    fun undo(): Layer? {
        if (isPlaying) {
            stopPlayback()
        }
        if (undoStack.isEmpty()) return null
        val entry = undoStack.removeLast()
        val restoredLayer = when (entry) {
            is RasterHistoryEntry -> {
                val target = resolveHistoryTarget(entry)
                if (target == null) {
                    entry.snapshot.recycle()
                    null
                } else {
                    redoStack.addLast(buildHistoryEntryForTarget(target))
                    applyHistoryEntry(entry, target)
                    target.layer
                }
            }
            is TimelineLayoutHistoryEntry -> {
                val current = buildTimelineLayoutHistoryEntry(entry.sceneId)
                if (current != null && applyTimelineLayoutHistoryEntry(entry)) {
                    redoStack.addLast(current)
                }
                null
            }
        }
        refreshHistoryFlags()
        return restoredLayer
    }

    /** Redo: restore next raster from the redo stack. */
    fun redo(): Layer? {
        if (isPlaying) {
            stopPlayback()
        }
        if (redoStack.isEmpty()) return null
        val entry = redoStack.removeLast()
        val restoredLayer = when (entry) {
            is RasterHistoryEntry -> {
                val target = resolveHistoryTarget(entry)
                if (target == null) {
                    entry.snapshot.recycle()
                    null
                } else {
                    undoStack.addLast(buildHistoryEntryForTarget(target))
                    applyHistoryEntry(entry, target)
                    target.layer
                }
            }
            is TimelineLayoutHistoryEntry -> {
                val current = buildTimelineLayoutHistoryEntry(entry.sceneId)
                if (current != null && applyTimelineLayoutHistoryEntry(entry)) {
                    undoStack.addLast(current)
                }
                null
            }
        }
        refreshHistoryFlags()
        return restoredLayer
    }

    /** Clears undo/redo stacks (e.g., when switching frames). */
    private fun clearUndoRedoStacks() {
        val pendingRecycle = ArrayList<TiledLayerRaster>(undoStack.size + redoStack.size)
        undoStack.forEach { entry ->
            if (entry is RasterHistoryEntry) {
                pendingRecycle.add(entry.snapshot)
            }
        }
        undoStack.clear()
        redoStack.forEach { entry ->
            if (entry is RasterHistoryEntry) {
                pendingRecycle.add(entry.snapshot)
            }
        }
        redoStack.clear()
        refreshHistoryFlags()

        if (pendingRecycle.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.Default) {
                pendingRecycle.forEach { raster ->
                    runCatching { raster.recycle() }
                }
            }
        }
    }

    // ===== Drawing Tool Operations =====

    fun selectTool(tool: DrawingTool) {
        val normalizedTool = when (tool) {
            DrawingTool.BRUSH -> DrawingTool.BRUSH
            DrawingTool.PEN -> DrawingTool.PEN
            DrawingTool.ERASER -> DrawingTool.ERASER
            else -> tool
        }
        val previousBrushTool = currentTool
        if (
            previousBrushTool == DrawingTool.PEN ||
            previousBrushTool == DrawingTool.BRUSH ||
            previousBrushTool == DrawingTool.ERASER
        ) {
            persistToolSettings(previousBrushTool, brushSettings.copy(tool = previousBrushTool))
        }
        currentTool = normalizedTool
        isCanvasSelectionPanelVisible = tool == DrawingTool.TRANSFORM
        canvasSelectionTransformMode = if (tool == DrawingTool.TRANSFORM) {
            CanvasSelectionTransformMode.FREE_DEFORM_4_POINT
        } else {
            CanvasSelectionTransformMode.NORMAL
        }
        if (
            normalizedTool == DrawingTool.PEN ||
            normalizedTool == DrawingTool.BRUSH ||
            normalizedTool == DrawingTool.ERASER
        ) {
            val toolSettings = settingsForTool(normalizedTool).copy(tool = normalizedTool)
            brushSettings = normalizeBrushDefaults(toolSettings)
            brushSize = brushSettings.size
            brushOpacity = brushSettings.opacity
            project = project.copy(brushSettings = brushSettings)
        }
        refreshBrushBrowserCategories()
        scheduleAutosave()
    }

    fun showCanvasSelectionPanel() {
        isCanvasSelectionPanelVisible = true
    }

    fun hideCanvasSelectionPanel() {
        isCanvasSelectionPanelVisible = false
    }

    fun setCanvasSelectionActive(active: Boolean) {
        hasCanvasSelection = active
        if (!active) {
            if (currentTool != DrawingTool.TRANSFORM) {
                hideCanvasSelectionPanel()
            }
            if (currentTool != DrawingTool.TRANSFORM) {
                canvasSelectionTransformMode = CanvasSelectionTransformMode.NORMAL
            }
        }
    }

    fun enterCanvasFreeDeformMode() {
        canvasSelectionTransformMode = CanvasSelectionTransformMode.FREE_DEFORM_4_POINT
        if (currentTool != DrawingTool.TRANSFORM) {
            selectTool(DrawingTool.TRANSFORM)
        }
    }

    fun exitCanvasFreeDeformMode() {
        canvasSelectionTransformMode = CanvasSelectionTransformMode.NORMAL
    }

    fun updateCanvasSelectionHandleLayout(layout: CanvasSelectionHandleLayout) {
        canvasSelectionHandleLayout = layout
    }

    fun copyCanvasSelection() {
        if (!hasCanvasSelection) return
        requestCanvasSelectionAction(CanvasSelectionAction.COPY)
    }

    fun requestPasteCanvasSelection() {
        if (!canPasteCanvasSelection) return
        requestCanvasSelectionAction(CanvasSelectionAction.PASTE)
    }

    fun requestCanvasSelectionAction(action: CanvasSelectionAction) {
        pendingCanvasSelectionAction = CanvasSelectionActionRequest(
            action = action,
            nonce = ++canvasSelectionActionNonce
        )
    }

    fun onCanvasFrameContextChanged() {
        if (currentTool == DrawingTool.TRANSFORM && isCanvasSelectionPanelVisible) {
            hideCanvasSelectionPanel()
        }
    }

    fun updateCanvasSelectionClipboard(clipboard: CanvasSelectionClipboard?) {
        if (canvasSelectionClipboard === clipboard) {
            canPasteCanvasSelection = clipboard != null
            return
        }
        canvasSelectionClipboard?.bitmap?.takeIf { it !== clipboard?.bitmap && !it.isRecycled }?.recycle()
        canvasSelectionClipboard = clipboard
        canPasteCanvasSelection = clipboard != null
    }

    fun peekCanvasSelectionClipboard(): CanvasSelectionClipboard? = canvasSelectionClipboard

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
        val preset = BrushPreset.fromSettings(
            name = name.trim().ifBlank { buildDefaultPresetName(currentTool) },
            settings = brushSettings.copy(tool = if (currentTool == DrawingTool.BRUSH) DrawingTool.BRUSH else DrawingTool.PEN)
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

    private fun showBrushPresetFeedback(
        message: String,
        isError: Boolean = false
    ) {
        brushPresetFeedbackJob?.cancel()
        brushPresetFeedbackMessage = message
        brushPresetFeedbackIsError = isError
        brushPresetFeedbackJob = viewModelScope.launch {
            delay(BRUSH_PRESET_FEEDBACK_DURATION_MS)
            brushPresetFeedbackMessage = null
            brushPresetFeedbackIsError = false
        }
    }

    private fun refreshBrushPresetThumbnails() {
        brushPresetThumbnailPaths = runCatching {
            brushPresetThumbnailStorage.refreshThumbnails(brushPresets)
        }.getOrDefault(emptyMap())
    }

    private fun refreshBrushTextureLibrary() {
        brushTextureEntries = runCatching {
            brushTextureCatalog.loadEntries()
        }.getOrDefault(emptyList())
        brushTextureThumbnailPaths = runCatching {
            brushTextureThumbnailStorage.refreshThumbnails(brushTextureEntries)
        }.getOrDefault(emptyMap())
        refreshBrushBrowserCategories()
    }

    private fun refreshBrushBrowserCategories() {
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
        val resolver = getApplication<Application>().contentResolver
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
        val resolver = getApplication<Application>().contentResolver
        resolver.openOutputStream(uri, "w")?.bufferedWriter()?.use { writer ->
            writer.write(content)
        } ?: throw IllegalStateException("No se pudo abrir el destino seleccionado")
    }

    fun setBrushColor(color: Int) {
        updateCurrentToolSettings { it.copy(color = color) }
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

    fun selectBrushBrowserCategory(category: BrushBrowserCategory) {
        if (category in brushBrowserCategories) {
            brushBrowserCategory = category
        }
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

    fun updateBrushSize(size: Float) {
        updateCurrentToolSettings { it.copy(size = size) }
    }

    fun updateBrushOpacity(opacity: Float) {
        updateCurrentToolSettings { it.copy(opacity = opacity) }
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
     * Creates a Paint object configured for the current tool and settings.
     */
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
                DrawingTool.ERASER -> {
                    color = Color.Transparent.toArgb()
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                    strokeWidth = brushSize * 2f
                }
                DrawingTool.FILL -> {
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

    // ===== Frame Operations =====

    fun getCurrentScene(): Scene? {
        return resolveActiveScene().also { scene ->
            if (scene != null) {
                syncResolvedActiveSceneIds(scene)
            }
        }
    }

    fun getScenes(): List<Scene> = project.scenes.toList()

    fun getCurrentSceneIndex(): Int {
        val currentId = getCurrentScene()?.id ?: return 0
        return project.scenes.indexOfFirst { it.id == currentId }.takeIf { it >= 0 } ?: 0
    }

    fun getSceneCount(): Int = project.scenes.size.coerceAtLeast(1)

    fun getCurrentSceneName(): String = getCurrentScene()?.name ?: "Scene 1"

    fun canSelectPreviousScene(): Boolean = getCurrentSceneIndex() > 0

    fun canSelectNextScene(): Boolean = getCurrentSceneIndex() < project.scenes.lastIndex

    fun selectPreviousScene() {
        val currentIndex = getCurrentSceneIndex()
        if (currentIndex <= 0) return
        project.scenes.getOrNull(currentIndex - 1)?.let { scene ->
            selectScene(scene.id)
        }
    }

    fun selectNextScene() {
        val currentIndex = getCurrentSceneIndex()
        project.scenes.getOrNull(currentIndex + 1)?.let { scene ->
            selectScene(scene.id)
        }
    }

    fun selectScene(sceneId: Long) {
        selectSceneInternal(sceneId, persistSelection = true)
    }

    private fun selectSceneInternal(
        sceneId: Long,
        persistSelection: Boolean
    ) {
        val scene = resolveActiveScene(sceneId) ?: return
        if (scene.id == currentSceneId && project.activeSceneId == scene.id) return
        syncSceneScopedState(
            scene = scene,
            persistSelection = persistSelection,
            clearUndoHistory = true,
            markContentChanged = true
        )
    }

    fun createScene(name: String = "Scene ${project.scenes.size + 1}") {
        stopPlayback()
        val trimmed = name.trim()
        val scene = Scene(name = trimmed.ifBlank { "Scene ${project.scenes.size + 1}" })
        ensureSceneBlocksInitialized(scene)
        normalizeSceneBlocks(scene)
        project.scenes.add(scene)
        selectSceneInternal(scene.id, persistSelection = false)
        scheduleAutosave()
    }

    fun renameScene(sceneId: Long, name: String) {
        val scene = project.scenes.firstOrNull { it.id == sceneId } ?: return
        val finalName = name.trim().ifBlank { "Scene ${project.scenes.indexOf(scene) + 1}" }
        if (scene.name == finalName) return
        val index = project.scenes.indexOf(scene)
        project.scenes[index] = scene.copy(name = finalName)
        resolveActiveScene()?.let(::syncResolvedActiveSceneIds)
        updateCurrentProjectSceneSummary()
        timelineVersion++
        frameVersion++
        scheduleAutosave()
    }

    fun duplicateScene(sceneId: Long? = getCurrentScene()?.id) {
        val sourceId = sceneId ?: return
        val source = project.scenes.firstOrNull { it.id == sourceId } ?: return
        stopPlayback()
        val duplicate = cloneScene(source, "${source.name} Copy")
        project.scenes.add(duplicate)
        selectSceneInternal(duplicate.id, persistSelection = false)
        scheduleAutosave()
    }

    fun deleteScene(sceneId: Long? = getCurrentScene()?.id): Boolean {
        val targetSceneId = sceneId ?: return false
        if (project.scenes.size <= 1) return false
        val index = project.scenes.indexOfFirst { it.id == targetSceneId }
        if (index < 0) return false
        stopPlayback()
        val removed = project.scenes.removeAt(index)
        recycleSceneBitmaps(removed)
        val fallbackIndex = index.coerceAtMost(project.scenes.lastIndex).coerceAtLeast(0)
        val fallbackScene = project.scenes.getOrNull(fallbackIndex) ?: project.scenes.firstOrNull()
        if (fallbackScene != null) {
            selectSceneInternal(fallbackScene.id, persistSelection = false)
        }
        scheduleAutosave()
        return true
    }

    fun getBlocks(): MutableList<TimelineBlock> {
        return getCurrentScene()?.blocks ?: mutableListOf()
    }

    fun getSortedBlocks(): List<TimelineBlock> {
        val index = getTimelineSceneIndex()
        return index.placementsSortedByTime.mapNotNull { placement -> index.blocksById[placement.blockId] }
    }

    fun getTimelineRenderState(
        viewport: TimelineViewportState = timelineViewport,
        slotWidthPx: Float = 0f,
        rowHeightPx: Float = 0f,
        rowSpacingPx: Float = 0f,
        viewportWidthPx: Float = 0f,
        viewportHeightPx: Float = 0f
    ): TimelineRenderState {
        val index = getTimelineSceneIndex()
        val allPlacements = timelineDragSession?.previewResolvedLayout ?: index.placementsSortedByTime
        val renderPlacements = if (timelineDragSession?.previewResolvedLayout != null) {
            allPlacements.sortedWith(
                compareBy<TimelineBlockPlacement> { it.laneIndex }
                    .thenBy { it.timeIndex }
                    .thenBy { it.zOrder }
                    .thenBy { it.blockId }
            )
        } else {
            index.placementsSortedForRender
        }
        val totalColumns = maxOf(index.frameCount + TIMELINE_EXTRA_COLUMNS, index.maxBlockEnd + 4)
        val totalRows = maxOf(3, (renderPlacements.maxOfOrNull { it.laneIndex } ?: 0) + TIMELINE_EXTRA_ROWS)
        val lanePlacements = if (timelineDragSession?.previewResolvedLayout != null) {
            renderPlacements.groupBy { it.laneIndex }
        } else {
            index.placementsByLane
        }
        val detailMode = resolveTimelineDetailMode(slotWidthPx)
        val previewableBlockIds = if (detailMode != TimelineDetailMode.MINIMAL) {
            index.previewableBlockIds
        } else {
            emptySet()
        }

        if (slotWidthPx <= 0f || rowHeightPx <= 0f || viewportWidthPx <= 0f || viewportHeightPx <= 0f) {
            return TimelineRenderState(
                placements = allPlacements,
                visiblePlacements = renderPlacements,
                blocksById = index.blocksById,
                previewableBlockIds = previewableBlockIds,
                detailMode = detailMode,
                viewport = viewport,
                playheadSlot = getEffectivePlayheadSlot(),
                totalColumns = totalColumns,
                totalRows = totalRows,
                firstVisibleColumn = 0,
                lastVisibleColumn = (totalColumns - 1).coerceAtLeast(0),
                firstVisibleRow = 0,
                lastVisibleRow = (totalRows - 1).coerceAtLeast(0)
            )
        }

        val effectiveScrollX = viewport.scrollX
        val rowStep = rowHeightPx + rowSpacingPx
        val rawFirstColumn = floor((effectiveScrollX / slotWidthPx).toDouble()).toInt()
        val rawLastColumn = ceil(((effectiveScrollX + viewportWidthPx) / slotWidthPx).toDouble()).toInt()
        val rawFirstRow = floor((viewport.scrollY / rowStep).toDouble()).toInt()
        val rawLastRow = ceil(((viewport.scrollY + viewportHeightPx) / rowStep).toDouble()).toInt()
        val horizontalOverscanColumns = timelineHorizontalOverscanColumns(detailMode)
        val firstVisibleColumn = (rawFirstColumn - horizontalOverscanColumns).coerceAtLeast(0)
        val lastVisibleColumn = (rawLastColumn + horizontalOverscanColumns)
            .coerceAtMost((totalColumns - 1).coerceAtLeast(0))
        val firstVisibleRow = (rawFirstRow - TIMELINE_VIEWPORT_OVERSCAN_ROWS).coerceAtLeast(0)
        val lastVisibleRow = (rawLastRow + TIMELINE_VIEWPORT_OVERSCAN_ROWS)
            .coerceAtMost((totalRows - 1).coerceAtLeast(0))

        return TimelineRenderState(
            placements = allPlacements,
            visiblePlacements = computeVisiblePlacements(
                lanePlacements = lanePlacements,
                durationUnitsByBlockId = index.durationUnitsByBlockId,
                firstVisibleColumn = firstVisibleColumn,
                lastVisibleColumn = lastVisibleColumn,
                firstVisibleRow = firstVisibleRow,
                lastVisibleRow = lastVisibleRow
            ),
            blocksById = index.blocksById,
            previewableBlockIds = previewableBlockIds,
            detailMode = detailMode,
            viewport = viewport,
            playheadSlot = getEffectivePlayheadSlot(),
            totalColumns = totalColumns,
            totalRows = totalRows,
            firstVisibleColumn = firstVisibleColumn,
            lastVisibleColumn = lastVisibleColumn,
            firstVisibleRow = firstVisibleRow,
            lastVisibleRow = lastVisibleRow
        )
    }

    fun getTimelineRenderPlacements(): List<TimelineBlockPlacement> {
        return timelineDragSession?.previewResolvedLayout ?: getTimelineSceneIndex().placementsSortedByTime
    }

    fun getTimelinePlacement(blockId: Long): TimelineBlockPlacement? {
        return timelineDragSession?.previewResolvedLayout?.firstOrNull { it.blockId == blockId }
            ?: getTimelineSceneIndex().placementsSortedByTime.firstOrNull { it.blockId == blockId }
    }

    fun canRenderBlockPreview(blockId: Long): Boolean {
        return getTimelineSceneIndex().previewableBlockIds.contains(blockId)
    }

    private fun getTimelineSceneIndex(): TimelineSceneIndex {
        val scene = getCurrentScene()
        val cached = cachedTimelineSceneIndex
        if (
            scene != null &&
            cached != null &&
            cached.sceneId == scene.id &&
            cachedTimelineSceneIndexContentVersion == contentVersion &&
            cachedTimelineSceneIndexDataVersion == timelineDataVersion
        ) {
            return cached
        }

        val rebuilt = buildTimelineSceneIndex(scene)
        cachedTimelineSceneIndex = rebuilt
        cachedTimelineSceneIndexContentVersion = contentVersion
        cachedTimelineSceneIndexDataVersion = timelineDataVersion
        return rebuilt
    }

    private fun buildTimelineSceneIndex(scene: Scene?): TimelineSceneIndex {
        if (scene == null) {
            return TimelineSceneIndex(
                sceneId = 0L,
                blocksById = emptyMap(),
                durationUnitsByBlockId = emptyMap(),
                placementsSortedByTime = emptyList(),
                placementsSortedForRender = emptyList(),
                placementsByLane = emptyMap(),
                frameBlocks = listOf(emptyList()),
                frameDurationUnits = listOf(1),
                framePrimaryBlockIds = listOf(null),
                previewableBlockIds = emptySet(),
                frameCount = 1,
                laneCount = 3,
                maxBlockEnd = 1
            )
        }

        val blocks = scene.blocks.sortedWith(
            compareBy<TimelineBlock> { it.timeIndex }
                .thenBy { it.laneIndex }
                .thenBy { it.zOrder }
                .thenBy { it.id }
        )
        val blocksById = LinkedHashMap<Long, TimelineBlock>(blocks.size)
        val durationUnitsByBlockId = LinkedHashMap<Long, Int>(blocks.size)
        val previewableBlockIds = linkedSetOf<Long>()
        var maxBlockEnd = 0
        var maxLaneIndex = 0

        blocks.forEach { block ->
            blocksById[block.id] = block
            val durationUnits = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
            durationUnitsByBlockId[block.id] = durationUnits
            maxBlockEnd = max(maxBlockEnd, block.timeIndex + durationUnits)
            maxLaneIndex = max(maxLaneIndex, block.laneIndex)
            if (block.frame.layers.any(::layerHasStoredContent)) {
                previewableBlockIds += block.id
            }
        }

        val frameCount = maxBlockEnd.coerceAtLeast(1)
        val frameBuckets = arrayOfNulls<MutableList<TimelineBlock>>(frameCount)
        val frameDurationUnits = IntArray(frameCount) { 1 }
        blocks.forEach { block ->
            val durationUnits = durationUnitsByBlockId.getValue(block.id)
            val endExclusive = (block.timeIndex + durationUnits).coerceAtMost(frameCount)
            for (frameIndex in block.timeIndex.coerceAtLeast(0) until endExclusive) {
                val bucket = frameBuckets[frameIndex] ?: mutableListOf<TimelineBlock>().also {
                    frameBuckets[frameIndex] = it
                }
                bucket += block
                if (durationUnits > frameDurationUnits[frameIndex]) {
                    frameDurationUnits[frameIndex] = durationUnits
                }
            }
        }

        val resolvedFrameBlocks = ArrayList<List<TimelineBlock>>(frameCount)
        val framePrimaryBlockIds = ArrayList<Long?>(frameCount)
        frameBuckets.forEach { bucket ->
            if (bucket.isNullOrEmpty()) {
                resolvedFrameBlocks.add(emptyList())
                framePrimaryBlockIds.add(null)
            } else {
                val sorted = bucket.sortedWith(
                    compareBy<TimelineBlock> { it.laneIndex }
                        .thenBy { it.zOrder }
                        .thenBy { it.id }
                )
                resolvedFrameBlocks.add(sorted)
                framePrimaryBlockIds.add(sorted.firstOrNull()?.id)
            }
        }

        val placementsSortedByTime = blocks.map { block ->
            TimelineBlockPlacement(
                blockId = block.id,
                timeIndex = block.timeIndex,
                laneIndex = block.laneIndex,
                zOrder = block.zOrder
            )
        }
        val placementsSortedForRender = placementsSortedByTime.sortedWith(
            compareBy<TimelineBlockPlacement> { it.laneIndex }
                .thenBy { it.timeIndex }
                .thenBy { it.zOrder }
                .thenBy { it.blockId }
        )

        return TimelineSceneIndex(
            sceneId = scene.id,
            blocksById = blocksById,
            durationUnitsByBlockId = durationUnitsByBlockId,
            placementsSortedByTime = placementsSortedByTime,
            placementsSortedForRender = placementsSortedForRender,
            placementsByLane = placementsSortedForRender.groupBy { it.laneIndex },
            frameBlocks = resolvedFrameBlocks,
            frameDurationUnits = frameDurationUnits.toList(),
            framePrimaryBlockIds = framePrimaryBlockIds,
            previewableBlockIds = previewableBlockIds,
            frameCount = frameCount,
            laneCount = (maxLaneIndex + 1).coerceAtLeast(3),
            maxBlockEnd = maxBlockEnd.coerceAtLeast(1)
        )
    }

    private fun computeVisiblePlacements(
        lanePlacements: Map<Int, List<TimelineBlockPlacement>>,
        durationUnitsByBlockId: Map<Long, Int>,
        firstVisibleColumn: Int,
        lastVisibleColumn: Int,
        firstVisibleRow: Int,
        lastVisibleRow: Int
    ): List<TimelineBlockPlacement> {
        if (lanePlacements.isEmpty()) return emptyList()
        val visiblePlacements = ArrayList<TimelineBlockPlacement>()
        for (lane in firstVisibleRow..lastVisibleRow) {
            val placements = lanePlacements[lane] ?: continue
            var startIndex = placements.binarySearchBy(firstVisibleColumn) { it.timeIndex }
            if (startIndex < 0) {
                startIndex = -startIndex - 1
            }
            while (startIndex > 0) {
                val previous = placements[startIndex - 1]
                val previousEndExclusive =
                    previous.timeIndex + (durationUnitsByBlockId[previous.blockId] ?: 1)
                if (previousEndExclusive <= firstVisibleColumn) {
                    break
                }
                startIndex--
            }

            var index = startIndex
            while (index < placements.size) {
                val placement = placements[index]
                if (placement.timeIndex > lastVisibleColumn) {
                    break
                }
                val endExclusive = placement.timeIndex + (durationUnitsByBlockId[placement.blockId] ?: 1)
                if (endExclusive > firstVisibleColumn) {
                    visiblePlacements += placement
                }
                index++
            }
        }
        return visiblePlacements
    }

    private fun layerHasStoredContent(layer: Layer): Boolean {
        if (layer.raster?.isEmpty() == false) return true
        if (layer.bitmap?.takeIf { !it.isRecycled } != null) return true
        return when (val sourceRef = layer.sourceRef) {
            is LayerBitmapSource -> true
            is LayerTileSource -> sourceRef.tiles.isNotEmpty()
            else -> false
        }
    }

    private fun resolveTimelineDetailMode(slotWidthPx: Float): TimelineDetailMode {
        return when {
            slotWidthPx <= 0f -> TimelineDetailMode.DETAILED
            slotWidthPx < 24f -> TimelineDetailMode.MINIMAL
            slotWidthPx < 48f -> TimelineDetailMode.COMPACT
            else -> TimelineDetailMode.DETAILED
        }
    }

    private fun timelineHorizontalOverscanColumns(detailMode: TimelineDetailMode): Int {
        return when (detailMode) {
            TimelineDetailMode.DETAILED -> TIMELINE_VIEWPORT_OVERSCAN_COLUMNS
            TimelineDetailMode.COMPACT -> 1
            TimelineDetailMode.MINIMAL -> 0
        }
    }

    fun isBlockInDragPreview(blockId: Long): Boolean {
        return timelineDragSession?.draggedBlockIds?.contains(blockId) == true
    }

    fun isBlockSelected(blockId: Long): Boolean = selectedBlockIds.contains(blockId)

    fun getSelectedBlockCount(): Int = selectedBlockIds.size

    fun enterTimelineSelectionMode() {
        if (isTimelineSelectionMode) return
        isTimelineSelectionMode = true
        selectedBlockIds = buildSet {
            currentBlockId?.let { add(it) }
        }
        timelineVersion++
    }

    fun exitTimelineSelectionMode() {
        if (!isTimelineSelectionMode) return
        isTimelineSelectionMode = false
        isTimelineRangeMode = false
        rangeStartSlot = null
        rangeEndSlot = null
        selectedBlockIds = emptySet()
        timelineDragSession = null
        endTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)
        timelineVersion++
    }

    fun enterTimelineRangeMode() {
        if (!isTimelineSelectionMode) return
        isTimelineRangeMode = true
        rangeStartSlot = null
        rangeEndSlot = null
        timelineVersion++
    }

    fun toggleTimelineRippleMode() {
        isTimelineRippleMode = !isTimelineRippleMode
        timelineVersion++
    }

    fun exitTimelineRangeMode() {
        if (!isTimelineRangeMode) return
        isTimelineRangeMode = false
        timelineVersion++
    }

    fun clearRangeSelection() {
        val hadRange = rangeStartSlot != null || rangeEndSlot != null || isTimelineRangeMode
        rangeStartSlot = null
        rangeEndSlot = null
        isTimelineRangeMode = false
        if (hadRange) {
            timelineVersion++
        }
    }

    fun setRangeBoundaryFromSlot(slot: Float) {
        if (!isTimelineSelectionMode || !isTimelineRangeMode) return
        val normalizedSlot = slot.roundToInt().coerceAtLeast(0)
        when {
            rangeStartSlot == null -> {
                rangeStartSlot = normalizedSlot
                rangeEndSlot = null
                timelineVersion++
            }

            rangeEndSlot == null -> {
                rangeEndSlot = normalizedSlot
                applyRangeSelection()
                isTimelineRangeMode = false
                timelineVersion++
            }

            else -> {
                rangeStartSlot = normalizedSlot
                rangeEndSlot = null
                timelineVersion++
            }
        }
    }

    private fun pushHistoryEntry(entry: EditorHistoryEntry) {
        undoStack.addLast(entry)
        if (undoStack.size > maxUndoSteps) {
            recycleHistoryEntry(undoStack.removeFirst())
        }
        clearRedoHistory()
        refreshHistoryFlags()
    }

    private fun clearRedoHistory() {
        if (redoStack.isEmpty()) return
        redoStack.forEach(::recycleHistoryEntry)
        redoStack.clear()
    }

    private fun recycleHistoryEntry(entry: EditorHistoryEntry) {
        if (entry is RasterHistoryEntry) {
            entry.snapshot.recycle()
        }
    }

    private fun refreshHistoryFlags() {
        canUndo = undoStack.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
    }

    fun applyRangeSelection() {
        val start = rangeStartSlot ?: return
        val end = rangeEndSlot ?: start
        val previousSelection = selectedBlockIds
        selectedBlockIds = TimelineRangeSelection.selectIntersectingBlockIds(
            blocks = getBlocks(),
            rangeStartSlot = start,
            rangeEndSlot = end
        )
        if (selectedBlockIds.isNotEmpty() && !selectedBlockIds.contains(currentBlockId)) {
            val focusedBlock = getBlocks()
                .filter { selectedBlockIds.contains(it.id) }
                .sortedWith(compareBy<TimelineBlock> { it.timeIndex }.thenBy { it.laneIndex }.thenBy { it.id })
                .firstOrNull()
            focusedBlock?.let { block ->
                currentBlockId = block.id
                lastFocusedBlockId = block.id
                currentFrameIndex = block.timeIndex
                currentSubFrameIndex = 0
                currentLayerIndex = restoreFrameActiveLayer(block.frame, currentLayerIndex)
                frameVersion++
            }
        }
        if (previousSelection != selectedBlockIds) {
            timelineVersion++
        }
    }

    fun updateRangeHandleSlot(handle: TimelineRangeHandle, slot: Float) {
        if (!isTimelineSelectionMode) return
        val normalizedSlot = slot.roundToInt().coerceAtLeast(0)
        when (handle) {
            TimelineRangeHandle.START -> rangeStartSlot = normalizedSlot
            TimelineRangeHandle.END -> rangeEndSlot = normalizedSlot
        }
        if (rangeStartSlot == null) {
            rangeStartSlot = normalizedSlot
        }
        if (rangeEndSlot == null) {
            rangeEndSlot = normalizedSlot
        }
        isTimelineRangeMode = false
        applyRangeSelection()
        timelineVersion++
    }

    fun addBlocksFromBoxSelection(
        slotStart: Float,
        slotEnd: Float,
        laneStart: Float,
        laneEnd: Float
    ) {
        if (!isTimelineSelectionMode) return
        val intersecting = TimelineBoxSelection.selectIntersectingBlockIds(
            blocks = getBlocks(),
            slotStart = slotStart,
            slotEnd = slotEnd,
            laneStart = laneStart,
            laneEnd = laneEnd
        )
        if (intersecting.isEmpty()) return
        val previousSelection = selectedBlockIds
        selectedBlockIds = selectedBlockIds + intersecting
        if (!selectedBlockIds.contains(currentBlockId)) {
            val focusedBlock = getSelectedBlocks().firstOrNull()
            focusedBlock?.let { block ->
                currentBlockId = block.id
                lastFocusedBlockId = block.id
                currentFrameIndex = block.timeIndex
                currentSubFrameIndex = 0
                currentLayerIndex = restoreFrameActiveLayer(block.frame, currentLayerIndex)
                frameVersion++
            }
        }
        if (selectedBlockIds != previousSelection) {
            timelineVersion++
        }
    }

    fun clearBlockSelection() {
        if (selectedBlockIds.isEmpty()) return
        selectedBlockIds = emptySet()
        timelineVersion++
    }

    fun selectOnlyBlock(blockId: Long) {
        selectBlock(blockId)
        if (isTimelineSelectionMode) {
            selectedBlockIds = setOf(blockId)
            timelineVersion++
        }
    }

    fun toggleBlockSelection(blockId: Long) {
        val block = getBlocks().firstOrNull { it.id == blockId } ?: return
        if (!isTimelineSelectionMode) {
            enterTimelineSelectionMode()
        }
        selectedBlockIds = if (selectedBlockIds.contains(blockId)) {
            selectedBlockIds - blockId
        } else {
            selectedBlockIds + blockId
        }
        if (selectedBlockIds.isNotEmpty()) {
            if (!selectedBlockIds.contains(currentBlockId)) {
                val fallback = getSelectedBlocks()
                    .sortedWith(compareBy<TimelineBlock> { it.timeIndex }.thenBy { it.laneIndex }.thenBy { it.id })
                    .firstOrNull()
                currentBlockId = fallback?.id
                fallback?.let {
                    lastFocusedBlockId = it.id
                    currentFrameIndex = it.timeIndex
                    currentLayerIndex = currentLayerIndex.coerceIn(0, it.frame.layers.lastIndex.coerceAtLeast(0))
                }
            }
        } else if (currentBlockId == block.id) {
            lastFocusedBlockId = block.id
        }
        timelineVersion++
    }

    fun getEffectivePlayheadSlot(): Float {
        return timelineScrubSession?.scrubSlot ?: currentFrameIndex.toFloat()
    }

    fun getBlocksAtTime(frameIndex: Int): List<TimelineBlock> {
        val index = getTimelineSceneIndex()
        if (frameIndex !in 0 until index.frameCount) return emptyList()
        return index.frameBlocks[frameIndex]
    }

    private fun getPrimaryBlockAtFrame(frameIndex: Int): TimelineBlock? {
        val index = getTimelineSceneIndex()
        if (frameIndex !in 0 until index.frameCount) return null
        val blockId = index.framePrimaryBlockIds[frameIndex] ?: return null
        return index.blocksById[blockId]
    }

    fun getCurrentBlock(): TimelineBlock? {
        val activeBlocks = getBlocksAtTime(currentFrameIndex)
        val selectedId = currentBlockId
        return activeBlocks.firstOrNull { it.id == selectedId } ?: activeBlocks.firstOrNull()
    }

    fun getCurrentFrame(): Frame? {
        return getCurrentBlock()?.frame
    }

    fun getRememberedLayerIndexForBlock(blockId: Long): Int? {
        val block = getBlocks().firstOrNull { it.id == blockId } ?: return null
        if (block.frame.layers.isEmpty()) return null
        return block.frame.activeLayerId
            ?.let { activeId -> block.frame.layers.indexOfFirst { it.id == activeId } }
            ?.takeIf { it >= 0 }
            ?: 0
    }

    fun getRememberedLayerLabelForBlock(blockId: Long): String? {
        return getRememberedLayerIndexForBlock(blockId)?.let { "L${it + 1}" }
    }

    private fun restoreFrameActiveLayer(
        frame: Frame?,
        fallbackIndex: Int = currentLayerIndex
    ): Int {
        if (frame == null) return 0
        val layers = frame.layers
        if (layers.isEmpty()) {
            frame.activeLayerId = null
            return 0
        }
        val restoredIndex = frame.activeLayerId
            ?.let { activeId -> layers.indexOfFirst { it.id == activeId } }
            ?.takeIf { it >= 0 }
            ?: fallbackIndex.coerceIn(0, layers.lastIndex)
        frame.activeLayerId = layers.getOrNull(restoredIndex)?.id ?: layers.first().id
        return restoredIndex
    }

    private fun rememberCurrentFrameLayerSelection(
        frame: Frame? = getCurrentFrame(),
        selectedIndex: Int = currentLayerIndex
    ) {
        val targetFrame = frame ?: return
        targetFrame.activeLayerId = targetFrame.layers.getOrNull(selectedIndex)?.id ?: targetFrame.layers.firstOrNull()?.id
    }

    fun getCurrentLayers(): MutableList<Layer> {
        return getCurrentFrame()?.layers ?: mutableListOf()
    }

    fun getFrameLayers(frameIndex: Int): List<Layer> = getBlocksAtTime(frameIndex)
        .firstOrNull { it.id == currentBlockId }
        ?.frame
        ?.layers
        ?: emptyList()

    fun renderFrameComposite(frameIndex: Int): Bitmap? {
        val scene = getCurrentScene() ?: return null
        getBlocksAtTime(frameIndex).forEach { block ->
            block.frame.layers.forEach { layer ->
                WorkspaceCompositor.ensureLayerRaster(layer, project)
            }
        }
        return WorkspaceCompositor.renderSceneFrameStageBitmap(scene, frameIndex, project)
    }

    fun getPreviewCacheKey(frameIndex: Int): String {
        val sceneId = getCurrentScene()?.id ?: 0L
        return buildString {
            append(currentProjectId.ifBlank { project.id.toString() })
            append('_')
            append(sceneId)
            append('_')
            append("timeline_")
            append(frameIndex)
            append('_')
            append(contentVersion)
            append('_')
            append(canvasWidth)
            append('x')
            append(canvasHeight)
        }
    }

    fun getBlockPreviewCacheKey(
        blockId: Long,
        detailMode: TimelineDetailMode = TimelineDetailMode.DETAILED,
        previewLongEdgePx: Int? = getTimelinePreviewLongEdgePx(detailMode)
    ): String {
        val block = getBlocks().firstOrNull { it.id == blockId }
        val sceneId = getCurrentScene()?.id ?: 0L
        val previewVersion = getBlockPreviewVersion(block?.id ?: blockId)
        return buildString {
            append(currentProjectId.ifBlank { project.id.toString() })
            append('_')
            append(sceneId)
            append('_')
            append(block?.id ?: blockId)
            append('_')
            append(previewVersion)
            append('_')
            append(canvasWidth)
            append('x')
            append(canvasHeight)
            append('_')
            append(detailMode.name)
            append('_')
            append(previewLongEdgePx ?: 0)
        }
    }

    fun getBlockPreviewVersion(blockId: Long): Int = blockPreviewVersions[blockId] ?: 0

    internal fun getSceneFrameVisualSignature(frameIndex: Int): SceneFrameVisualSignature {
        val scene = getCurrentScene()
        val sceneId = scene?.id ?: 0L
        val blocks = getBlocksAtTime(frameIndex)
        val token = buildString {
            append(currentProjectId.ifBlank { project.id.toString() })
            append('_')
            append(sceneId)
            append('_')
            append(frameIndex)
            append('_')
            append(canvasWidth)
            append('x')
            append(canvasHeight)
            blocks.forEach { block ->
                append('|')
                append(block.id)
                append(':')
                append(block.timeIndex)
                append(':')
                append(block.laneIndex)
                append(':')
                append(block.zOrder)
                append(':')
                append(block.frame.durationMultiplier.toInt().coerceAtLeast(1))
                append(':')
                append(getBlockPreviewVersion(block.id))
            }
        }
        return SceneFrameVisualSignature(frameIndex = frameIndex, cacheToken = token)
    }

    fun getCanvasAspectRatio(): Float {
        val width = canvasWidth.coerceAtLeast(1)
        val height = canvasHeight.coerceAtLeast(1)
        return width.toFloat() / height.toFloat()
    }

    private fun markBlockVisualChanged(blockId: Long?) {
        if (blockId == null) return
        blockPreviewVersions[blockId] = getBlockPreviewVersion(blockId) + 1
    }

    internal fun getCurrentCanvasComposite() = WorkspaceCompositor.splitSceneCompositeLayers(
        compositeLayers = getCurrentScene()?.let { scene ->
            WorkspaceCompositor.buildSceneCompositeLayers(
                scene = scene,
                frameIndex = currentFrameIndex,
                project = project
            )
        } ?: emptyList(),
        currentBlockId = currentBlockId,
        currentLayerIndex = currentLayerIndex
    )

    fun renderBlockComposite(blockId: Long): Bitmap? {
        val block = getTimelineSceneIndex().blocksById[blockId] ?: return null
        if (!canRenderBlockPreview(blockId)) return null
        block.frame.layers.forEach { layer -> WorkspaceCompositor.ensureLayerRaster(layer, project) }
        return WorkspaceCompositor.renderBlockStageBitmap(block, project)
    }

    fun getTimelinePreviewLongEdgePx(
        detailMode: TimelineDetailMode,
        availableHeightPx: Float? = null
    ): Int? {
        return when (detailMode) {
            TimelineDetailMode.DETAILED -> {
                val base = 64
                val heightDriven = availableHeightPx?.takeIf { it > 0f }?.let { heightPx ->
                    max(heightPx, heightPx * getCanvasAspectRatio()).roundToInt()
                } ?: base
                heightDriven.coerceIn(base, 96)
            }
            TimelineDetailMode.COMPACT -> {
                val base = 40
                val heightDriven = availableHeightPx?.takeIf { it > 0f }?.let { heightPx ->
                    max(heightPx, heightPx * getCanvasAspectRatio()).roundToInt()
                } ?: base
                heightDriven.coerceIn(base, 72)
            }
            TimelineDetailMode.MINIMAL -> null
        }
    }

    fun renderTimelineBlockPreviewBitmap(
        blockId: Long,
        detailMode: TimelineDetailMode,
        targetLongEdgePx: Int? = getTimelinePreviewLongEdgePx(detailMode)
    ): Bitmap? {
        val targetLongEdge = targetLongEdgePx ?: return null
        val composite = renderBlockComposite(blockId) ?: return null
        if (composite.isRecycled) return null

        val longestEdge = max(composite.width, composite.height).coerceAtLeast(1)
        val scale = (targetLongEdge.toFloat() / longestEdge.toFloat()).coerceAtMost(1f)
        val targetWidth = max(1, (composite.width * scale).toInt())
        val targetHeight = max(1, (composite.height * scale).toInt())
        val preview = if (composite.width == targetWidth && composite.height == targetHeight) {
            composite.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            Bitmap.createScaledBitmap(composite, targetWidth, targetHeight, true)
        }
        if (!composite.isRecycled) {
            composite.recycle()
        }
        return preview
    }

    private fun getSelectedBlocks(): List<TimelineBlock> {
        if (selectedBlockIds.isEmpty()) return emptyList()
        return getBlocks()
            .filter { selectedBlockIds.contains(it.id) }
            .sortedWith(compareBy<TimelineBlock> { it.timeIndex }.thenBy { it.laneIndex }.thenBy { it.id })
    }

    fun getCurrentLayer(): Layer? {
        return getCurrentFrame()?.layers?.getOrNull(currentLayerIndex)
    }

    private fun buildHistoryEntryForCurrentLayer(): RasterHistoryEntry? {
        val scene = getCurrentScene() ?: return null
        val block = getCurrentBlock() ?: return null
        val layer = getCurrentLayer() ?: return null
        val raster = layer.raster ?: return null
        return RasterHistoryEntry(
            sceneId = scene.id,
            blockId = block.id,
            layerId = layer.id,
            snapshot = raster.deepCopy()
        )
    }

    private fun buildHistoryEntryForTarget(target: RasterHistoryTarget): RasterHistoryEntry {
        WorkspaceCompositor.ensureLayerRaster(target.layer, project)
        val raster = requireNotNull(target.layer.raster).deepCopy()
        return RasterHistoryEntry(
            sceneId = target.scene.id,
            blockId = target.block.id,
            layerId = target.layer.id,
            snapshot = raster
        )
    }

    private fun resolveHistoryTarget(entry: RasterHistoryEntry): RasterHistoryTarget? {
        val scene = project.scenes.firstOrNull { it.id == entry.sceneId } ?: return null
        val block = scene.blocks.firstOrNull { it.id == entry.blockId } ?: return null
        val layerIndex = block.frame.layers.indexOfFirst { it.id == entry.layerId }
        if (layerIndex == -1) return null
        val layer = block.frame.layers[layerIndex]
        return RasterHistoryTarget(
            scene = scene,
            block = block,
            layer = layer,
            layerIndex = layerIndex
        )
    }

    private fun applyHistoryEntry(entry: RasterHistoryEntry, target: RasterHistoryTarget) {
        selectHistoryTarget(target)
        target.layer.raster?.recycle()
        target.layer.raster = entry.snapshot
        target.layer.sourceRef = null
        WorkspaceCompositor.refreshLayerStageCache(target.layer, project)
        markBlockVisualChanged(target.block.id)
        frameVersion++
        contentVersion++
        timelineVersion++
        scheduleAutosave()
    }

    private fun selectHistoryTarget(target: RasterHistoryTarget) {
        syncResolvedActiveSceneIds(target.scene)
        currentBlockId = target.block.id
        lastFocusedBlockId = target.block.id
        currentFrameIndex = target.block.timeIndex
        currentSubFrameIndex = 0
        currentLayerIndex = target.layerIndex
        rememberCurrentFrameLayerSelection(target.block.frame, target.layerIndex)
    }

    private fun buildTimelineLayoutHistoryEntry(sceneId: Long): TimelineLayoutHistoryEntry? {
        val scene = project.scenes.firstOrNull { it.id == sceneId } ?: return null
        return TimelineLayoutHistoryEntry(
            sceneId = scene.id,
            blockStates = scene.blocks.map { block ->
                TimelineBlockLayoutState(
                    blockId = block.id,
                    timeIndex = block.timeIndex,
                    laneIndex = block.laneIndex,
                    zOrder = block.zOrder,
                    durationUnits = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
                )
            },
            selectedBlockIds = selectedBlockIds,
            focusedBlockId = currentBlockId,
            layerIndex = currentLayerIndex,
            selectionModeActive = isTimelineSelectionMode
        )
    }

    private fun applyTimelineLayoutHistoryEntry(entry: TimelineLayoutHistoryEntry): Boolean {
        val scene = project.scenes.firstOrNull { it.id == entry.sceneId } ?: return false
        val statesById = entry.blockStates.associateBy { it.blockId }
        if (statesById.isEmpty()) return false
        var appliedAny = false
        scene.blocks.forEach { block ->
            val state = statesById[block.id] ?: return@forEach
            block.timeIndex = state.timeIndex
            block.laneIndex = state.laneIndex
            block.zOrder = state.zOrder
            block.frame.durationMultiplier = state.durationUnits.toFloat()
            appliedAny = true
        }
        if (!appliedAny) return false

        syncResolvedActiveSceneIds(scene)
        isTimelineSelectionMode = entry.selectionModeActive
        isTimelineRangeMode = false
        rangeStartSlot = null
        rangeEndSlot = null
        selectedBlockIds = entry.selectedBlockIds.filterTo(linkedSetOf()) { id -> statesById.containsKey(id) }
        val focusedBlock = entry.focusedBlockId?.let { focusedId ->
            scene.blocks.firstOrNull { it.id == focusedId }
        } ?: scene.blocks.sortedWith(compareBy<TimelineBlock> { it.timeIndex }.thenBy { it.laneIndex }.thenBy { it.id }).firstOrNull()
        currentBlockId = focusedBlock?.id
        lastFocusedBlockId = focusedBlock?.id ?: lastFocusedBlockId
        currentFrameIndex = focusedBlock?.timeIndex ?: 0
        currentSubFrameIndex = 0
        currentLayerIndex = focusedBlock
            ?.frame
            ?.layers
            ?.lastIndex
            ?.let { entry.layerIndex.coerceIn(0, it.coerceAtLeast(0)) }
            ?: 0
        timelineDragSession = null
        timelineResizeSession = null
        endTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)
        endTimelineInteraction(TimelineActiveInteraction.BLOCK_RESIZE)
        frameVersion++
        timelineVersion++
        contentVersion++
        scheduleAutosave()
        return true
    }

    fun getLayerCount(): Int = getCurrentFrame()?.layers?.size ?: 0

    fun getLaneCount(): Int = getTimelineSceneIndex().laneCount

    fun getFrameCount(): Int {
        return getTimelineSceneIndex().frameCount
    }

    fun selectFrame(index: Int) {
        selectFrameInternal(index, scrubbing = false)
    }

    private fun frameIndexFromPlayheadSlot(slot: Float): Int {
        val maxIndex = (getFrameCount() - 1).coerceAtLeast(0)
        return floor(slot + 0.5f).toInt().coerceIn(0, maxIndex)
    }

    fun selectFrameAtSlot(slotIndex: Float) {
        val totalSlots = getFrameCount()
        if (totalSlots <= 0) return
        val clampedSlot = slotIndex.coerceIn(0f, (totalSlots - 1).toFloat())
        timelineScrubSession = timelineScrubSession?.copy(scrubSlot = clampedSlot)
        selectFrameInternal(frameIndexFromPlayheadSlot(clampedSlot), scrubbing = timelineScrubSession != null)
    }

    fun selectLayer(index: Int) {
        val frame = getCurrentFrame() ?: return
        if (index !in frame.layers.indices) return
        currentLayerIndex = index
        rememberCurrentFrameLayerSelection(frame, index)
        timelineVersion++
        frameVersion++
    }

    fun selectBlock(blockId: Long) {
        val block = getBlocks().firstOrNull { it.id == blockId } ?: return
        currentBlockId = block.id
        lastFocusedBlockId = block.id
        currentFrameIndex = block.timeIndex
        currentSubFrameIndex = 0
        currentLayerIndex = restoreFrameActiveLayer(block.frame, currentLayerIndex)
        if (isTimelineSelectionMode) {
            selectedBlockIds = selectedBlockIds + block.id
        } else if (selectedBlockIds.isNotEmpty()) {
            selectedBlockIds = emptySet()
        }
        timelineVersion++
        frameVersion++
    }

    fun addFrame() {
        val now = System.currentTimeMillis()
        if (now - lastAddFrameTime < 300L) return
        lastAddFrameTime = now
        val scene = getCurrentScene() ?: return
        val activeBlock = getCurrentBlock()
        val lastFocusedBlock = getBlocks().firstOrNull { it.id == lastFocusedBlockId }
        val referenceBlock = activeBlock ?: lastFocusedBlock
        val templateLayers = mutableListOf(createEmptyLayer())
        val targetTimeIndex = if (activeBlock != null) {
            activeBlock.timeIndex + activeBlock.frame.durationMultiplier.toInt().coerceAtLeast(1)
        } else {
            currentFrameIndex
        }.coerceAtLeast(0)
        val targetLaneIndex = (activeBlock?.laneIndex ?: lastFocusedBlock?.laneIndex ?: 0).coerceAtLeast(0)
        val insertionTimeIndex = findFirstAvailableTimeIndexInLane(
            laneIndex = targetLaneIndex,
            targetTimeIndex = targetTimeIndex,
            durationUnits = 1,
            excludedBlockIds = emptySet()
        )
        val newBlock = TimelineBlock(
            name = "Frame ${scene.blocks.size + 1}",
            timeIndex = insertionTimeIndex,
            laneIndex = targetLaneIndex,
            zOrder = targetLaneIndex,
            frame = Frame(
                layers = templateLayers,
                activeLayerId = templateLayers.firstOrNull()?.id,
                durationMs = referenceBlock?.frame?.durationMs ?: 125L,
                durationMultiplier = 1f
            )
        )
        scene.blocks.add(newBlock)
        currentBlockId = newBlock.id
        lastFocusedBlockId = newBlock.id
        currentFrameIndex = newBlock.timeIndex
        currentSubFrameIndex = 0
        currentLayerIndex = restoreFrameActiveLayer(newBlock.frame, 0)
        if (!isTimelineSelectionMode) {
            selectedBlockIds = emptySet()
        }
        timelineDataVersion++
        frameVersion++
        timelineVersion++
        contentVersion++
        ensureCurrentFrameBitmap()
        scheduleAutosave()
    }

    fun deleteFrame() {
        if (isTimelineSelectionMode && selectedBlockIds.isNotEmpty()) {
            deleteSelectedBlocks()
            return
        }
        val scene = getCurrentScene() ?: return
        if (scene.blocks.size <= 1) return
        val block = getCurrentBlock() ?: return
        block.frame.layers.forEach { layer ->
            layer.bitmap?.takeIf { !it.isRecycled }?.recycle()
            layer.raster?.recycle()
        }
        scene.blocks.removeAll { it.id == block.id }
        val nextBlock = getSortedBlocks()
            .minWithOrNull(compareBy<TimelineBlock> { kotlin.math.abs(it.timeIndex - block.timeIndex) }.thenBy { it.laneIndex })
        currentBlockId = nextBlock?.id
        lastFocusedBlockId = nextBlock?.id ?: lastFocusedBlockId
        currentFrameIndex = nextBlock?.timeIndex ?: 0
        currentSubFrameIndex = 0
        currentLayerIndex = restoreFrameActiveLayer(nextBlock?.frame, currentLayerIndex)
        frameVersion++
        timelineVersion++
        contentVersion++
        scheduleAutosave()
    }

    fun duplicateFrame() {
        if (isTimelineSelectionMode && selectedBlockIds.isNotEmpty()) {
            duplicateSelectedBlocks()
            return
        }
        val scene = getCurrentScene() ?: return
        val currentBlock = getCurrentBlock() ?: return
        val insertionOffset = currentBlock.frame.durationMultiplier.toInt().coerceAtLeast(1)
        val targetTimeIndex = currentBlock.timeIndex + insertionOffset
        val duplicatedLayers = currentBlock.frame.layers.map { layer ->
            cloneLayer(layer)
        }.toMutableList()
        val duplicatedActiveIndex = currentBlock.frame.activeLayerId
            ?.let { activeId -> currentBlock.frame.layers.indexOfFirst { it.id == activeId } }
            ?.takeIf { it >= 0 }
            ?: currentLayerIndex.coerceIn(0, currentBlock.frame.layers.lastIndex.coerceAtLeast(0))
        val newBlock = TimelineBlock(
            name = "${currentBlock.name} Copy",
            timeIndex = targetTimeIndex,
            laneIndex = currentBlock.laneIndex,
            zOrder = currentBlock.zOrder,
            frame = Frame(
                layers = duplicatedLayers,
                activeLayerId = duplicatedLayers.getOrNull(duplicatedActiveIndex)?.id ?: duplicatedLayers.firstOrNull()?.id,
                durationMs = currentBlock.frame.durationMs,
                durationMultiplier = currentBlock.frame.durationMultiplier
            )
        )
        scene.blocks.add(newBlock)
        val resolvedLayout = TimelineLayoutEngine.resolvePreviewLayout(
            blocks = scene.blocks,
            draggedBlockIds = setOf(newBlock.id),
            anchorBlockId = newBlock.id,
            targetSlot = targetTimeIndex,
            targetLane = currentBlock.laneIndex,
            rippleMode = true
        )
        TimelineLayoutEngine.commitResolvedLayout(scene.blocks, resolvedLayout)
        val duplicatedBlock = scene.blocks.firstOrNull { it.id == newBlock.id } ?: newBlock
        currentBlockId = duplicatedBlock.id
        lastFocusedBlockId = duplicatedBlock.id
        currentFrameIndex = duplicatedBlock.timeIndex
        currentSubFrameIndex = 0
        currentLayerIndex = restoreFrameActiveLayer(duplicatedBlock.frame, duplicatedActiveIndex)
        if (!isTimelineSelectionMode) {
            selectedBlockIds = emptySet()
        }
        timelineDataVersion++
        frameVersion++
        timelineVersion++
        contentVersion++
        ensureCurrentFrameBitmap()
        scheduleAutosave()
    }

    fun deleteSelectedBlocks() {
        val scene = getCurrentScene() ?: return
        val selectedBlocks = getSelectedBlocks()
        if (selectedBlocks.isEmpty() || selectedBlocks.size >= scene.blocks.size) return
        val focusReference = getBlocks().firstOrNull { it.id == currentBlockId } ?: selectedBlocks.first()
        selectedBlocks.forEach { block ->
            block.frame.layers.forEach { layer ->
                layer.bitmap?.takeIf { !it.isRecycled }?.recycle()
                layer.raster?.recycle()
            }
        }
        val selectedIds = selectedBlocks.map { it.id }.toSet()
        scene.blocks.removeAll { selectedIds.contains(it.id) }
        val nextBlock = getSortedBlocks()
            .minWithOrNull(
                compareBy<TimelineBlock> { kotlin.math.abs(it.timeIndex - focusReference.timeIndex) }
                    .thenBy { kotlin.math.abs(it.laneIndex - focusReference.laneIndex) }
                    .thenBy { it.id }
            )
        currentBlockId = nextBlock?.id
        lastFocusedBlockId = nextBlock?.id ?: lastFocusedBlockId
        currentFrameIndex = nextBlock?.timeIndex ?: 0
        currentSubFrameIndex = 0
        currentLayerIndex = restoreFrameActiveLayer(nextBlock?.frame, currentLayerIndex)
        selectedBlockIds = nextBlock?.let { setOf(it.id) }.orEmpty()
        frameVersion++
        timelineVersion++
        contentVersion++
        scheduleAutosave()
    }

    fun duplicateSelectedBlocks() {
        val scene = getCurrentScene() ?: return
        val selectedBlocks = getSelectedBlocks()
        if (selectedBlocks.isEmpty()) return
        val anchorBlock = selectedBlocks.first()
        val duplicateStartTime = selectedBlocks.maxOf { it.timeIndex + it.frame.durationMultiplier.toInt().coerceAtLeast(1) }
        val duplicateIds = mutableListOf<Long>()
        val duplicatedBlocks = selectedBlocks.map { block ->
            val duplicatedLayers = block.frame.layers.map { cloneLayer(it) }.toMutableList()
            val activeIndex = block.frame.activeLayerId
                ?.let { activeId -> block.frame.layers.indexOfFirst { it.id == activeId } }
                ?.takeIf { it >= 0 }
                ?: 0
            TimelineBlock(
                name = "${block.name} Copy",
                timeIndex = block.timeIndex,
                laneIndex = block.laneIndex,
                zOrder = block.zOrder,
                frame = Frame(
                    layers = duplicatedLayers,
                    activeLayerId = duplicatedLayers.getOrNull(activeIndex)?.id ?: duplicatedLayers.firstOrNull()?.id,
                    durationMs = block.frame.durationMs,
                    durationMultiplier = block.frame.durationMultiplier
                )
            ).also { duplicateIds += it.id }
        }
        scene.blocks.addAll(duplicatedBlocks)
        val newAnchorId = duplicateIds.firstOrNull() ?: return
        val resolvedLayout = TimelineLayoutEngine.resolvePreviewLayout(
            blocks = scene.blocks,
            draggedBlockIds = duplicateIds.toSet(),
            anchorBlockId = newAnchorId,
            targetSlot = duplicateStartTime,
            targetLane = anchorBlock.laneIndex,
            rippleMode = isTimelineRippleMode
        )
        TimelineLayoutEngine.commitResolvedLayout(scene.blocks, resolvedLayout)
        currentBlockId = newAnchorId
        lastFocusedBlockId = newAnchorId
        currentFrameIndex = scene.blocks.firstOrNull { it.id == newAnchorId }?.timeIndex ?: duplicateStartTime
        currentSubFrameIndex = 0
        currentLayerIndex = restoreFrameActiveLayer(scene.blocks.firstOrNull { it.id == newAnchorId }?.frame, currentLayerIndex)
        selectedBlockIds = duplicateIds.toSet()
        frameVersion++
        timelineVersion++
        contentVersion++
        scheduleAutosave()
    }

    /**
     * Moves a frame from one index to another (drag-to-reorder).
     */
    fun moveFrame(fromIndex: Int, toIndex: Int) {
        val block = getCurrentBlock() ?: return
        block.timeIndex = toIndex.coerceAtLeast(0)
        currentFrameIndex = block.timeIndex
        timelineVersion++
        contentVersion++
        scheduleAutosave()
    }

    fun moveBlock(blockId: Long, toTimeIndex: Int, toLaneIndex: Int) {
        val block = getBlocks().firstOrNull { it.id == blockId } ?: return
        val scene = getCurrentScene() ?: return
        val resolvedLayout = TimelineLayoutEngine.resolvePreviewLayout(
            blocks = scene.blocks,
            draggedBlockIds = setOf(blockId),
            anchorBlockId = blockId,
            targetSlot = toTimeIndex.coerceAtLeast(0),
            targetLane = toLaneIndex.coerceAtLeast(0),
            rippleMode = isTimelineRippleMode
        )
        TimelineLayoutEngine.commitResolvedLayout(scene.blocks, resolvedLayout)
        val movedBlock = scene.blocks.firstOrNull { it.id == blockId } ?: return
        if (currentBlockId == blockId) {
            currentFrameIndex = movedBlock.timeIndex
            lastFocusedBlockId = movedBlock.id
        }
        timelineVersion++
        contentVersion++
    }

    private fun tryBeginTimelineInteraction(interaction: TimelineActiveInteraction): Boolean {
        val current = activeTimelineInteraction
        if (current != TimelineActiveInteraction.NONE && current != interaction) {
            return false
        }
        activeTimelineInteraction = interaction
        return true
    }

    private fun endTimelineInteraction(interaction: TimelineActiveInteraction) {
        if (activeTimelineInteraction == interaction) {
            activeTimelineInteraction = TimelineActiveInteraction.NONE
        }
    }

    fun beginTimelineNavigation(): Boolean {
        return tryBeginTimelineInteraction(TimelineActiveInteraction.NAVIGATION_GESTURE)
    }

    fun endTimelineNavigation() {
        endTimelineInteraction(TimelineActiveInteraction.NAVIGATION_GESTURE)
    }

    fun beginBlockResize(
        blockId: Long,
        startTimeIndex: Int,
        initialDurationUnits: Int,
        anchorLeftContentX: Float,
        initialPointerContentX: Float,
        laneIndex: Int
    ): Boolean {
        if (isTimelineRangeMode) return false
        if (isTimelineSelectionMode && !selectedBlockIds.contains(blockId)) return false
        val began = tryBeginTimelineInteraction(TimelineActiveInteraction.BLOCK_RESIZE)
        if (began) {
            val resizedIds = if (isTimelineSelectionMode && selectedBlockIds.contains(blockId)) {
                selectedBlockIds
            } else {
                setOf(blockId)
            }
            blockResizeDirty = false
            timelineResizeSession = TimelineResizeSession(
                blockId = blockId,
                startTimeIndex = startTimeIndex,
                initialDurationUnits = initialDurationUnits.coerceAtLeast(1),
                anchorLeftContentX = anchorLeftContentX,
                initialPointerContentX = initialPointerContentX,
                laneIndex = laneIndex.coerceAtLeast(0),
                resizedBlockIds = resizedIds,
                initialBlockStatesById = getBlocks().associate { block ->
                    block.id to TimelineResizeBlockState(
                        timeIndex = block.timeIndex,
                        laneIndex = block.laneIndex,
                        zOrder = block.zOrder,
                        durationUnits = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
                    )
                }
            )
        }
        return began
    }

    fun updateBlockResize(contentX: Float, slotWidthPx: Float) {
        val session = timelineResizeSession ?: return
        if (slotWidthPx <= 0f) return
        val draggedWidthPx = (contentX - session.anchorLeftContentX).coerceAtLeast(0f)
        val targetRightExclusiveSlot = session.startTimeIndex + ceil(draggedWidthPx / slotWidthPx).toInt().coerceAtLeast(1)
        val newDurationUnits = (targetRightExclusiveSlot - session.startTimeIndex).coerceAtLeast(1)
        val deltaUnits = newDurationUnits - session.initialDurationUnits
        val currentAnchorDuration = getBlockDurationUnits(session.blockId)
        val desiredAnchorDuration = (session.initialDurationUnits + deltaUnits).coerceAtLeast(1)
        if (currentAnchorDuration != desiredAnchorDuration) {
            applyResizeDelta(session, deltaUnits)
        }
    }

    fun endBlockResize() {
        val wasResizing = activeTimelineInteraction == TimelineActiveInteraction.BLOCK_RESIZE
        endTimelineInteraction(TimelineActiveInteraction.BLOCK_RESIZE)
        timelineResizeSession = null
        if (wasResizing) {
            // Reconcile timeline + canvas once at gesture end instead of per micro-step.
            timelineVersion++
            frameVersion++
            if (blockResizeDirty) {
                scheduleAutosave()
            }
        }
        blockResizeDirty = false
    }

    private fun createDragSession(
        draggedBlocks: List<TimelineBlock>,
        anchorBlock: TimelineBlock,
        pointerOffsetInBlock: Offset
    ): TimelineDragSession {
        val rippleMode = isTimelineRippleMode
        return TimelineDragSession(
            draggedBlockId = anchorBlock.id,
            draggedBlockIds = draggedBlocks.map { it.id }.toSet(),
            anchorBlockId = anchorBlock.id,
            originTimeIndex = anchorBlock.timeIndex,
            originLaneIndex = anchorBlock.laneIndex,
            relativeOffsetsByBlockId = draggedBlocks.associate { block ->
                block.id to TimelineBlockRelativeOffset(
                    timeOffset = block.timeIndex - anchorBlock.timeIndex,
                    laneOffset = block.laneIndex - anchorBlock.laneIndex
                )
            },
            pointerOffsetInBlock = pointerOffsetInBlock,
            previewTimeIndex = anchorBlock.timeIndex,
            previewLaneIndex = anchorBlock.laneIndex,
            hoveredSwapTargetBlockId = null,
            previewResolvedLayout = TimelineLayoutEngine.resolvePreviewLayout(
                blocks = getBlocks(),
                draggedBlockIds = draggedBlocks.map { it.id }.toSet(),
                anchorBlockId = anchorBlock.id,
                targetSlot = anchorBlock.timeIndex,
                targetLane = anchorBlock.laneIndex,
                rippleMode = rippleMode,
                explicitSwapTargetBlockId = null
            )
        )
    }

    fun beginMultiBlockDrag(anchorBlockId: Long, pointerOffsetInBlock: Offset = Offset.Zero): Boolean {
        if (isTimelineRangeMode) return false
        if (!isTimelineSelectionMode) return false
        if (!tryBeginTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)) return false
        val draggedBlocks = getSelectedBlocks()
        val anchorBlock = draggedBlocks.firstOrNull { it.id == anchorBlockId }
        if (draggedBlocks.isEmpty() || anchorBlock == null) {
            endTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)
            return false
        }
        timelineDragSession = createDragSession(
            draggedBlocks = draggedBlocks,
            anchorBlock = anchorBlock,
            pointerOffsetInBlock = pointerOffsetInBlock
        )
        timelineVersion++
        return true
    }

    fun beginBlockDrag(blockId: Long, pointerOffsetInBlock: Offset = Offset.Zero): Boolean {
        if (isTimelineRangeMode) return false
        if (isTimelineSelectionMode) {
            return if (selectedBlockIds.contains(blockId)) {
                beginMultiBlockDrag(blockId, pointerOffsetInBlock)
            } else {
                false
            }
        }
        if (!tryBeginTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)) return false
        val block = getBlocks().firstOrNull { it.id == blockId }
        if (block == null) {
            endTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)
            return false
        }
        timelineDragSession = createDragSession(
            draggedBlocks = listOf(block),
            anchorBlock = block,
            pointerOffsetInBlock = pointerOffsetInBlock
        )
        timelineVersion++
        return true
    }

    fun updateBlockDrag(pointerTimeSlot: Float, pointerLane: Float, hoveredTargetBlockId: Long? = null) {
        val session = timelineDragSession ?: return
        val targetTimeIndex = pointerTimeSlot.roundToInt().coerceAtLeast(0)
        val targetLaneIndex = pointerLane.roundToInt().coerceAtLeast(0)
        if (
            targetTimeIndex == session.previewTimeIndex &&
            targetLaneIndex == session.previewLaneIndex &&
            session.hoveredSwapTargetBlockId == null
        ) {
            return
        }
        val rippleMode = isTimelineRippleMode
        timelineDragSession = session.copy(
            previewTimeIndex = targetTimeIndex,
            previewLaneIndex = targetLaneIndex,
            hoveredSwapTargetBlockId = null,
            previewResolvedLayout = TimelineLayoutEngine.resolvePreviewLayout(
                blocks = getBlocks(),
                draggedBlockIds = session.draggedBlockIds,
                anchorBlockId = session.anchorBlockId,
                targetSlot = targetTimeIndex,
                targetLane = targetLaneIndex,
                rippleMode = rippleMode,
                explicitSwapTargetBlockId = null
            )
        )
        timelineVersion++
    }

    fun updateMultiBlockDrag(pointerTimeSlot: Float, pointerLane: Float) {
        updateBlockDrag(pointerTimeSlot, pointerLane, hoveredTargetBlockId = null)
    }

    fun endBlockDrag() {
        val session = timelineDragSession ?: return
        val currentLayoutById = getBlocks().associate { block ->
            block.id to TimelineBlockPlacement(
                blockId = block.id,
                timeIndex = block.timeIndex,
                laneIndex = block.laneIndex,
                zOrder = block.zOrder
            )
        }
        val layoutIsNoOp = session.previewResolvedLayout.size == currentLayoutById.size &&
            session.previewResolvedLayout.all { previewPlacement ->
                val currentPlacement = currentLayoutById[previewPlacement.blockId] ?: return@all false
                previewPlacement.timeIndex == currentPlacement.timeIndex &&
                    previewPlacement.laneIndex == currentPlacement.laneIndex &&
                    previewPlacement.zOrder == currentPlacement.zOrder
            }
        if (!layoutIsNoOp) {
            val sceneId = getCurrentScene()?.id
            val beforeLayout = sceneId?.let { buildTimelineLayoutHistoryEntry(it) }
            TimelineLayoutEngine.commitResolvedLayout(getBlocks(), session.previewResolvedLayout)
            val layoutChanged = beforeLayout?.blockStates?.any { state ->
                val currentBlock = getBlocks().firstOrNull { it.id == state.blockId }
                currentBlock != null &&
                    (
                        currentBlock.timeIndex != state.timeIndex ||
                            currentBlock.laneIndex != state.laneIndex ||
                            currentBlock.zOrder != state.zOrder ||
                            currentBlock.frame.durationMultiplier.toInt().coerceAtLeast(1) != state.durationUnits
                        )
            } == true
            currentBlockId = session.anchorBlockId
            getBlocks().firstOrNull { it.id == session.anchorBlockId }?.let { block ->
                currentFrameIndex = block.timeIndex
                lastFocusedBlockId = block.id
                currentLayerIndex = restoreFrameActiveLayer(block.frame, currentLayerIndex)
            }
            if (isTimelineSelectionMode) {
                selectedBlockIds = session.draggedBlockIds
            }
            contentVersion++
            if (layoutChanged) {
                beforeLayout?.let(::pushHistoryEntry)
            }
            scheduleAutosave()
        }
        timelineDragSession = null
        endTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)
        timelineVersion++
    }

    fun endMultiBlockDrag() {
        endBlockDrag()
    }

    fun cancelBlockDrag() {
        if (timelineDragSession == null) return
        timelineDragSession = null
        endTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)
        timelineVersion++
    }

    fun cancelMultiBlockDrag() {
        cancelBlockDrag()
    }

    fun clearStaleTimelineInteractionLock() {
        when (activeTimelineInteraction) {
            TimelineActiveInteraction.BLOCK_DRAG -> {
                if (timelineDragSession == null) {
                    activeTimelineInteraction = TimelineActiveInteraction.NONE
                }
            }

            TimelineActiveInteraction.BLOCK_RESIZE -> {
                if (timelineResizeSession == null) {
                    activeTimelineInteraction = TimelineActiveInteraction.NONE
                }
            }

            TimelineActiveInteraction.PLAYHEAD_SCRUB -> {
                if (timelineScrubSession == null) {
                    activeTimelineInteraction = TimelineActiveInteraction.NONE
                }
            }

            else -> Unit
        }
    }

    fun beginPlayheadScrub(slot: Float, playheadDragAnchorPx: Float = 0f): Boolean {
        if (!tryBeginTimelineInteraction(TimelineActiveInteraction.PLAYHEAD_SCRUB)) return false
        val clampedSlot = slot.coerceIn(0f, (getFrameCount() - 1).coerceAtLeast(0).toFloat())
        timelineScrubSession = TimelineScrubSession(
            scrubSlot = clampedSlot,
            playheadDragAnchorPx = playheadDragAnchorPx,
            initialSlot = clampedSlot
        )
        selectFrameInternal(frameIndexFromPlayheadSlot(clampedSlot), scrubbing = true)
        return true
    }

    fun updatePlayheadScrub(slot: Float) {
        val clampedSlot = slot.coerceIn(0f, (getFrameCount() - 1).coerceAtLeast(0).toFloat())
        val previousSession = timelineScrubSession
        timelineScrubSession = TimelineScrubSession(
            scrubSlot = clampedSlot,
            playheadDragAnchorPx = previousSession?.playheadDragAnchorPx ?: 0f,
            initialSlot = previousSession?.initialSlot ?: clampedSlot
        )
        selectFrameInternal(frameIndexFromPlayheadSlot(clampedSlot), scrubbing = true)
    }

    fun endPlayheadScrub() {
        val session = timelineScrubSession ?: return
        selectFrameInternal(frameIndexFromPlayheadSlot(session.scrubSlot), scrubbing = false)
        timelineScrubSession = null
        endTimelineInteraction(TimelineActiveInteraction.PLAYHEAD_SCRUB)
    }

    fun getTimelineFrameSlotMultiplier(): Float {
        val fpsFactor = when (project.fps) {
            8 -> 1.15f
            12 -> 1f
            24 -> 0.82f
            30 -> 0.72f
            else -> (12f / project.fps.coerceAtLeast(1)).coerceIn(0.45f, 1.4f)
        }
        return (timelineViewport.zoom * fpsFactor).coerceIn(0.35f, 3.2f)
    }

    fun zoomTimelineBy(delta: Float) {
        updateTimelineViewport(
            scrollX = timelineViewport.scrollX,
            scrollY = timelineViewport.scrollY,
            zoom = timelineViewport.zoom + delta
        )
    }

    fun updateTimelineZoom(zoom: Float) {
        updateTimelineViewport(
            scrollX = timelineViewport.scrollX,
            scrollY = timelineViewport.scrollY,
            zoom = zoom
        )
    }

    fun updateTimelineViewport(scrollX: Float, scrollY: Float, zoom: Float) {
        val next = TimelineViewportState(
            scrollX = max(0f, scrollX),
            scrollY = max(0f, scrollY),
            zoom = zoom.coerceIn(0.35f, 3.2f)
        )
        if (timelineViewport == next) return
        timelineViewport = next
        timelineVersion++
    }

    fun updateCurrentProjectFps(fps: Int) {
        val safeFps = fps.coerceIn(1, 60)
        if (project.fps == safeFps) return
        project.fps = safeFps
        timelineVersion++
        frameVersion++
        contentVersion++
        scheduleAutosave()
    }

    fun getTimelineDurationUnits(frameIndex: Int): Int {
        val index = getTimelineSceneIndex()
        if (frameIndex !in 0 until index.frameCount) return 1
        return index.frameDurationUnits[frameIndex]
    }

    fun getBlockDurationUnits(blockId: Long): Int {
        return getTimelineSceneIndex().durationUnitsByBlockId[blockId] ?: 1
    }

    fun setBlockDurationUnits(blockId: Long, units: Int) {
        val block = getBlocks().firstOrNull { it.id == blockId } ?: return
        val normalizedUnits = units.coerceAtLeast(1)
        val previousUnits = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
        if (previousUnits == normalizedUnits) return
        block.frame.durationMultiplier = normalizedUnits.toFloat()
        if (normalizedUnits > previousUnits) {
            pushForwardFollowingBlocksInLane(block, normalizedUnits)
        }
        timelineDataVersion++
        timelineVersion++
        if (activeTimelineInteraction == TimelineActiveInteraction.BLOCK_RESIZE) {
            blockResizeDirty = true
        } else {
            scheduleAutosave()
        }
    }

    fun addBlockDurationUnits(blockId: Long, deltaUnits: Int) {
        val currentUnits = getBlockDurationUnits(blockId)
        setBlockDurationUnits(blockId, currentUnits + deltaUnits)
    }

    fun addFrameDurationUnits(frameIndex: Int, deltaUnits: Int) {
        getBlocksAtTime(frameIndex).firstOrNull { it.id == currentBlockId }?.let { block ->
            addBlockDurationUnits(block.id, deltaUnits)
        }
    }

    private fun applyResizeDelta(session: TimelineResizeSession, deltaUnits: Int) {
        val scene = getCurrentScene() ?: return
        val initialStatesById = session.initialBlockStatesById
        if (initialStatesById.isEmpty()) return

        scene.blocks.forEach { block ->
            val state = initialStatesById[block.id] ?: return@forEach
            block.timeIndex = state.timeIndex
            block.laneIndex = state.laneIndex
            block.zOrder = state.zOrder
            block.frame.durationMultiplier = state.durationUnits.toFloat()
        }

        session.resizedBlockIds.forEach { blockId ->
            val block = scene.blocks.firstOrNull { it.id == blockId } ?: return@forEach
            val initialState = initialStatesById[blockId] ?: return@forEach
            block.frame.durationMultiplier = (initialState.durationUnits + deltaUnits).coerceAtLeast(1).toFloat()
        }
        if (session.resizedBlockIds.size > 1) {
            reconcileGroupedResizeLanes(
                sceneBlocks = scene.blocks,
                resizedBlockIds = session.resizedBlockIds,
                initialStatesById = initialStatesById
            )
        } else {
            val resizedBlockId = session.resizedBlockIds.firstOrNull()
            val resizedBlock = scene.blocks.firstOrNull { it.id == resizedBlockId }
            if (resizedBlock != null) {
                pushForwardFollowingBlocksInLane(
                    resizedBlock = resizedBlock,
                    resizedUnits = resizedBlock.frame.durationMultiplier.toInt().coerceAtLeast(1)
                )
            }
        }

        timelineDataVersion++
        timelineVersion++
        if (activeTimelineInteraction == TimelineActiveInteraction.BLOCK_RESIZE) {
            blockResizeDirty = true
        } else {
            scheduleAutosave()
        }
    }

    private fun reconcileGroupedResizeLanes(
        sceneBlocks: List<TimelineBlock>,
        resizedBlockIds: Set<Long>,
        initialStatesById: Map<Long, TimelineResizeBlockState>
    ) {
        val affectedLanes = resizedBlockIds
            .mapNotNull { blockId -> initialStatesById[blockId]?.laneIndex }
            .distinct()
            .sorted()

        affectedLanes.forEach { laneIndex ->
            val laneBlocks = sceneBlocks
                .filter { block -> initialStatesById[block.id]?.laneIndex == laneIndex }
                .sortedWith(
                    compareBy<TimelineBlock> { block -> initialStatesById[block.id]?.timeIndex ?: block.timeIndex }
                        .thenBy { it.id }
                )
            val firstSelectedIndex = laneBlocks.indexOfFirst { block -> resizedBlockIds.contains(block.id) }
            if (firstSelectedIndex < 0) {
                return@forEach
            }

            var cursor = 0
            laneBlocks.take(firstSelectedIndex).forEach { block ->
                val state = initialStatesById[block.id] ?: return@forEach
                cursor = max(cursor, state.timeIndex + block.frame.durationMultiplier.toInt().coerceAtLeast(1))
            }

            laneBlocks.drop(firstSelectedIndex).forEach { block ->
                val state = initialStatesById[block.id] ?: return@forEach
                val durationUnits = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
                val resolvedStart = state.timeIndex.coerceAtLeast(cursor)
                block.timeIndex = resolvedStart
                cursor = resolvedStart + durationUnits
            }
        }
    }

    private fun pushForwardFollowingBlocksInLane(resizedBlock: TimelineBlock, resizedUnits: Int) {
        var cursor = resizedBlock.timeIndex + resizedUnits.coerceAtLeast(1)
        val index = getTimelineSceneIndex()
        val laneBlocks = (index.placementsByLane[resizedBlock.laneIndex] ?: emptyList())
            .asSequence()
            .filter { it.blockId != resizedBlock.id }
            .mapNotNull { index.blocksById[it.blockId] }
            .toList()

        laneBlocks.forEach { block ->
            if (block.timeIndex < resizedBlock.timeIndex) {
                return@forEach
            }
            if (block.timeIndex < cursor) {
                block.timeIndex = cursor
            }
            val durationUnits = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
            cursor = block.timeIndex + durationUnits
        }
    }

    private fun findFirstAvailableTimeIndexInLane(
        laneIndex: Int,
        targetTimeIndex: Int,
        durationUnits: Int,
        excludedBlockIds: Set<Long>
    ): Int {
        val normalizedTargetTime = targetTimeIndex.coerceAtLeast(0)
        val normalizedDuration = durationUnits.coerceAtLeast(1)
        val laneBlocks = getBlocks()
            .asSequence()
            .filter { block -> block.laneIndex == laneIndex && !excludedBlockIds.contains(block.id) }
            .sortedWith(compareBy<TimelineBlock> { it.timeIndex }.thenBy { it.id })
            .toList()

        var candidate = normalizedTargetTime
        laneBlocks.forEach { block ->
            val blockDuration = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
            val blockEnd = block.timeIndex + blockDuration
            if (blockEnd <= candidate) {
                return@forEach
            }
            if (candidate + normalizedDuration <= block.timeIndex) {
                return candidate
            }
            candidate = blockEnd
        }
        return candidate
    }



    /**
     * Saves a bitmap to the current frame.
     */
    fun commitCurrentLayerRasterChange() {
        val layer = getCurrentLayer() ?: return
        refreshLayerCaches(layer, currentBlockId)
        scheduleAutosave()
    }

    fun commitLayerRasterChange(layerId: Long) {
        val block = getCurrentBlock() ?: return
        val frame = block.frame
        val target = frame.layers.firstOrNull { it.id == layerId } ?: return
        refreshLayerCaches(target, block.id)
        scheduleAutosave()
    }

    fun replaceCurrentLayerStageBitmap(bitmap: Bitmap) {
        val layer = getCurrentLayer() ?: return
        WorkspaceCompositor.ensureLayerRaster(layer, project)
        val normalized = if (bitmap.width == canvasWidth && bitmap.height == canvasHeight) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, canvasWidth, canvasHeight, true)
        }
        layer.raster?.replaceRect(stageRect(), normalized)
        if (normalized !== bitmap && !normalized.isRecycled) {
            normalized.recycle()
        }
        refreshLayerCaches(layer, currentBlockId)
        scheduleAutosave()
    }

    private fun refreshLayerCaches(layer: Layer, blockId: Long?) {
        WorkspaceCompositor.ensureLayerRaster(layer, project)
        layer.sourceRef = null
        WorkspaceCompositor.refreshLayerStageCache(layer, project)
        markBlockVisualChanged(blockId)
        frameVersion++
        contentVersion++
    }

    /**
     * Ensures the current frame has a bitmap initialized.
     */
    fun ensureCurrentFrameBitmap() {
        val layer = getCurrentLayer() ?: return
        WorkspaceCompositor.ensureLayerRaster(layer, project)
    }

    fun ensureVisibleFrameLayersRasters(frameIndex: Int = currentFrameIndex) {
        getBlocksAtTime(frameIndex).forEach { block ->
            block.frame.layers.forEach { layer ->
                if (layer.isVisible) {
                    WorkspaceCompositor.ensureLayerRaster(layer, project)
                }
            }
        }
    }

    fun setCanvasSize(width: Int, height: Int) {
        canvasWidth = width
        canvasHeight = height
        project = project.copy(
            canvasWidth = width,
            canvasHeight = height,
            workspaceWidth = width * 3,
            workspaceHeight = height * 3,
            stageLeft = width,
            stageTop = height
        )
        project.scenes.forEach { scene ->
            scene.blocks.forEach { block ->
                block.frame.layers.forEach { layer ->
                    WorkspaceCompositor.ensureLayerRaster(layer, project)
                    refreshLayerCaches(layer, block.id)
                }
            }
        }
        scheduleAutosave()
    }

    // ===== Onion Skin =====

    fun toggleOnionSkin() {
        onionSkinSettings = onionSkinSettings.copy(enabled = !onionSkinSettings.enabled)
    }

    fun setOnionSkinEnabled(enabled: Boolean) {
        onionSkinSettings = onionSkinSettings.copy(enabled = enabled)
    }

    fun setOnionSkinPreviousFrames(count: Int) {
        val safe = count.coerceIn(0, 10)
        if (onionSkinSettings.previousFrames == safe) return
        onionSkinSettings = onionSkinSettings.copy(previousFrames = safe)
    }

    fun setOnionSkinNextFrames(count: Int) {
        val safe = count.coerceIn(0, 10)
        if (onionSkinSettings.nextFrames == safe) return
        onionSkinSettings = onionSkinSettings.copy(nextFrames = safe)
    }

    fun setOnionSkinPreviousOpacity(opacity: Float) {
        val safe = opacity.coerceIn(0f, 1f)
        if (onionSkinSettings.previousOpacity == safe) return
        onionSkinSettings = onionSkinSettings.copy(previousOpacity = safe)
    }

    fun setOnionSkinNextOpacity(opacity: Float) {
        val safe = opacity.coerceIn(0f, 1f)
        if (onionSkinSettings.nextOpacity == safe) return
        onionSkinSettings = onionSkinSettings.copy(nextOpacity = safe)
    }

    fun setOnionSkinPreviousColor(color: Int) {
        if (onionSkinSettings.previousColor == color) return
        onionSkinSettings = onionSkinSettings.copy(previousColor = color)
    }

    fun setOnionSkinNextColor(color: Int) {
        if (onionSkinSettings.nextColor == color) return
        onionSkinSettings = onionSkinSettings.copy(nextColor = color)
    }

    /**
     * Returns frames for onion skin rendering (previous frames).
     */
    fun getOnionSkinPreviousFrames(): List<Pair<Frame, Float>> {
        if (!onionSkinSettings.enabled) return emptyList()
        val result = mutableListOf<Pair<Frame, Float>>()
        for (i in 1..onionSkinSettings.previousFrames) {
            val idx = currentFrameIndex - i
            if (idx >= 0) {
                val opacity = onionSkinSettings.previousOpacity * (1f - (i - 1).toFloat() / onionSkinSettings.previousFrames)
                getPrimaryBlockAtFrame(idx)?.frame?.let { result.add(it to opacity) }
            }
        }
        return result
    }

    /**
     * Returns frames for onion skin rendering (next frames).
     */
    fun getOnionSkinNextFrames(): List<Pair<Frame, Float>> {
        if (!onionSkinSettings.enabled) return emptyList()
        val result = mutableListOf<Pair<Frame, Float>>()
        for (i in 1..onionSkinSettings.nextFrames) {
            val idx = currentFrameIndex + i
            if (idx < getFrameCount()) {
                val opacity = onionSkinSettings.nextOpacity * (1f - (i - 1).toFloat() / onionSkinSettings.nextFrames)
                getPrimaryBlockAtFrame(idx)?.frame?.let { result.add(it to opacity) }
            }
        }
        return result
    }

    // ===== Playback =====

    fun togglePlayback() {
        if (isPlaying) {
            stopPlayback()
        } else {
            startPlayback()
        }
    }

    private fun startPlayback() {
        val totalFrames = getFrameCount()
        if (totalFrames <= 1) return
        onionSkinEnabledBeforePlayback = onionSkinSettings.enabled
        shouldRestoreOnionSkinAfterPlayback = true
        if (onionSkinSettings.enabled) {
            onionSkinSettings = onionSkinSettings.copy(enabled = false)
        }
        isPlaying = true
        currentSubFrameIndex = 0
        playbackJob = viewModelScope.launch {
            while (isPlaying) {
                delay((1000L / project.fps).coerceAtLeast(16L))
                currentSubFrameIndex = 0
                currentFrameIndex = (currentFrameIndex + 1) % totalFrames
                val block = getPrimaryBlockAtFrame(currentFrameIndex)
                currentBlockId = block?.id
                if (block != null) {
                    lastFocusedBlockId = block.id
                }
                frameVersion++
                timelineVersion++
            }
        }
    }

    fun stopPlayback() {
        isPlaying = false
        playbackJob?.cancel()
        playbackJob = null
        if (shouldRestoreOnionSkinAfterPlayback) {
            onionSkinSettings = onionSkinSettings.copy(enabled = onionSkinEnabledBeforePlayback)
            shouldRestoreOnionSkinAfterPlayback = false
        }
    }

    fun goToFirstFrame() {
        stopPlayback()
        currentFrameIndex = 0
        currentSubFrameIndex = 0
        val block = getPrimaryBlockAtFrame(currentFrameIndex)
        currentBlockId = block?.id
        if (block != null) lastFocusedBlockId = block.id
        currentLayerIndex = restoreFrameActiveLayer(block?.frame, currentLayerIndex)
        frameVersion++
    }

    fun goToLastFrame() {
        stopPlayback()
        currentFrameIndex = getFrameCount() - 1
        currentSubFrameIndex = 0
        val block = getPrimaryBlockAtFrame(currentFrameIndex)
        currentBlockId = block?.id
        if (block != null) lastFocusedBlockId = block.id
        currentLayerIndex = restoreFrameActiveLayer(block?.frame, currentLayerIndex)
        frameVersion++
    }

    fun goToPreviousFrame() {
        if (isPlaying) {
            stopPlayback()
        }
        if (currentFrameIndex > 0) {
            currentFrameIndex--
            currentSubFrameIndex = 0
            val block = getPrimaryBlockAtFrame(currentFrameIndex)
            currentBlockId = block?.id
            if (block != null) lastFocusedBlockId = block.id
            currentLayerIndex = restoreFrameActiveLayer(block?.frame, currentLayerIndex)
            frameVersion++
        }
    }

    fun goToNextFrame() {
        if (isPlaying) {
            stopPlayback()
        }
        if (currentFrameIndex < getFrameCount() - 1) {
            currentFrameIndex++
            currentSubFrameIndex = 0
            val block = getPrimaryBlockAtFrame(currentFrameIndex)
            currentBlockId = block?.id
            if (block != null) lastFocusedBlockId = block.id
            currentLayerIndex = restoreFrameActiveLayer(block?.frame, currentLayerIndex)
            frameVersion++
        }
    }

    /**
     * Returns the current timestamp string (HH:MM:SS.mmm).
     */
    fun getTimestamp(): String {
        val totalMs = (currentFrameIndex * 1000L) / project.fps
        val hours = (totalMs / 3600000) % 24
        val minutes = (totalMs / 60000) % 60
        val seconds = (totalMs / 1000) % 60
        val millis = totalMs % 1000
        return String.format("%02d:%02d:%02d.%03d", hours, minutes, seconds, millis)
    }

    // ===== Layer Operations =====

    fun toggleLayerVisibility(layerIndex: Int) {
        val frame = getCurrentFrame() ?: return
        val layer = frame.layers.getOrNull(layerIndex) ?: return
        layer.isVisible = !layer.isVisible
        markBlockVisualChanged(currentBlockId)
        frameVersion++
        timelineVersion++
        contentVersion++
        scheduleAutosave()
    }

    fun toggleLayerLock(layerIndex: Int) {
        val frame = getCurrentFrame() ?: return
        val layer = frame.layers.getOrNull(layerIndex) ?: return
        layer.isLocked = !layer.isLocked
        timelineVersion++
        frameVersion++
        scheduleAutosave()
    }

    fun setLayerOpacity(layerIndex: Int, opacity: Float) {
        val frame = getCurrentFrame() ?: return
        val layer = frame.layers.getOrNull(layerIndex) ?: return
        val normalized = opacity.coerceIn(0f, 1f)
        if (layer.opacity == normalized) return
        layer.opacity = normalized
        markBlockVisualChanged(currentBlockId)
        frameVersion++
        timelineVersion++
        contentVersion++
        scheduleAutosave()
    }

    fun addLayer() {
        val newLayerIndex = currentLayerIndex + 1
        val referenceFrame = getCurrentFrame() ?: return
        val insertIndex = newLayerIndex.coerceIn(0, referenceFrame.layers.size)
        val layerName = "Layer ${referenceFrame.layers.size + 1}"
        val newLayer = createEmptyLayer(name = layerName)
        referenceFrame.layers.add(
            insertIndex.coerceIn(0, referenceFrame.layers.size),
            newLayer
        )
        currentLayerIndex = insertIndex.coerceAtMost((getCurrentFrame()?.layers?.lastIndex ?: 0).coerceAtLeast(0))
        referenceFrame.activeLayerId = newLayer.id
        markBlockVisualChanged(currentBlockId)
        timelineVersion++
        frameVersion++
        contentVersion++
        scheduleAutosave()
    }

    fun duplicateCurrentLayer() {
        val frame = getCurrentFrame() ?: return
        val source = getCurrentLayer() ?: return
        val insertIndex = (currentLayerIndex + 1).coerceAtMost(frame.layers.size)
        val duplicatedLayer = cloneLayer(source = source, nameOverride = "${source.name} Copy")
        frame.layers.add(insertIndex.coerceIn(0, frame.layers.size), duplicatedLayer)
        currentLayerIndex = insertIndex
        frame.activeLayerId = duplicatedLayer.id
        markBlockVisualChanged(currentBlockId)
        timelineVersion++
        frameVersion++
        contentVersion++
        scheduleAutosave()
    }

    fun moveCurrentLayerUp() {
        moveLayer(currentLayerIndex, currentLayerIndex - 1)
    }

    fun moveCurrentLayerDown() {
        moveLayer(currentLayerIndex, currentLayerIndex + 1)
    }

    fun moveLayer(fromIndex: Int, toIndex: Int) {
        val currentFrame = getCurrentFrame() ?: return
        if (fromIndex !in currentFrame.layers.indices || toIndex !in currentFrame.layers.indices || fromIndex == toIndex) return
        val layer = currentFrame.layers.removeAt(fromIndex)
        currentFrame.layers.add(toIndex, layer)
        currentLayerIndex = toIndex
        rememberCurrentFrameLayerSelection(currentFrame, toIndex)
        markBlockVisualChanged(currentBlockId)
        timelineVersion++
        frameVersion++
        contentVersion++
        scheduleAutosave()
    }

    fun renameLayer(layerIndex: Int, newName: String) {
        val trimmed = newName.trim()
        val finalName = if (trimmed.isBlank()) "Layer ${layerIndex + 1}" else trimmed
        getCurrentFrame()?.layers?.getOrNull(layerIndex)?.name = finalName
        timelineVersion++
        frameVersion++
        scheduleAutosave()
    }

    fun mergeCurrentLayerDown() {
        val frame = getCurrentFrame() ?: return
        if (frame.layers.size < 2 || currentLayerIndex <= 0) return

        val topLayer = frame.layers[currentLayerIndex]
        val bottomLayer = frame.layers[currentLayerIndex - 1]
        WorkspaceCompositor.ensureLayerRaster(bottomLayer, project)
        WorkspaceCompositor.ensureLayerRaster(topLayer, project)
        if (bottomLayer.raster != null && topLayer.raster != null) {
            mergeRasterOnto(bottomLayer.raster!!, topLayer.raster!!, topLayer.opacity)
        }
        bottomLayer.sourceRef = null
        WorkspaceCompositor.refreshLayerStageCache(bottomLayer, project)
        bottomLayer.opacity = 1f
        topLayer.bitmap?.takeIf { !it.isRecycled }?.recycle()
        topLayer.raster?.recycle()
        frame.layers.removeAt(currentLayerIndex)
        currentLayerIndex = (currentLayerIndex - 1).coerceAtLeast(0)
        rememberCurrentFrameLayerSelection(frame, currentLayerIndex)
        markBlockVisualChanged(currentBlockId)
        timelineVersion++
        frameVersion++
        contentVersion++
        scheduleAutosave()
    }

    // ===== Project persistence (Fase 1) =====

    fun createNewProject(
        name: String = "Nuevo Proyecto",
        fps: Int = 8,
        projectWidth: Int = 1920,
        projectHeight: Int = 1080,
        canvasColor: Int = DEFAULT_CANVAS_COLOR
    ) {
        stopPlayback()
        recycleProjectBitmaps()
        blockPreviewVersions.clear()
        project = AnimationProject(
            name = name,
            fps = fps.coerceIn(1, 60),
            canvasColor = canvasColor,
            canvasWidth = projectWidth.coerceAtLeast(1),
            canvasHeight = projectHeight.coerceAtLeast(1)
        )
        syncBrushFromProject(project)
        ensureProjectScenesInitialized()
        canvasWidth = project.canvasWidth
        canvasHeight = project.canvasHeight
        initializeSceneSelection()
        clearUndoRedoStacks()
        frameVersion++
        timelineVersion++
        contentVersion++
        currentProjectId = projectRepository.generateProjectId()
        saveProjectNow()
        refreshProjectList()
    }

    fun loadProjectThumbnail(
        projectId: String,
        updatedAt: Long,
        maxWidth: Int = 480,
        maxHeight: Int = 270
    ): ImageBitmap? {
        return projectRepository.loadProjectThumbnail(
            projectId = projectId,
            updatedAt = updatedAt,
            maxWidth = maxWidth,
            maxHeight = maxHeight
        )
    }

    fun renameProject(name: String) {
        val finalName = name.trim().ifBlank { "Proyecto" }
        project.name = finalName
        frameVersion++
        updateProjectSummarySnapshot(currentProjectId) {
            it.copy(name = finalName, updatedAt = System.currentTimeMillis())
        }
        if (currentProjectId.isNotBlank() && !projectRepository.renameProject(currentProjectId, finalName)) {
            scheduleAutosave()
        }
    }

    fun updateCurrentProjectCanvasColor(canvasColor: Int) {
        if (project.canvasColor == canvasColor) return
        project.canvasColor = canvasColor
        frameVersion++
        contentVersion++
        updateProjectSummarySnapshot(currentProjectId) {
            it.copy(canvasColor = canvasColor, updatedAt = System.currentTimeMillis())
        }
        if (currentProjectId.isNotBlank() &&
            !projectRepository.updateProjectMetadata(currentProjectId, project.name, project.fps, canvasColor)
        ) {
            scheduleAutosave()
        }
    }

    fun updateCurrentProjectSettings(
        name: String,
        fps: Int,
        canvasColor: Int
    ) {
        val finalName = name.trim().ifBlank { "Proyecto" }
        val safeFps = fps.coerceIn(1, 60)
        val changed = project.name != finalName || project.fps != safeFps || project.canvasColor != canvasColor
        if (!changed) return

        project.name = finalName
        project.fps = safeFps
        project.canvasColor = canvasColor
        frameVersion++
        timelineVersion++
        contentVersion++
        updateProjectSummarySnapshot(currentProjectId) {
            it.copy(
                name = finalName,
                fps = safeFps,
                canvasColor = canvasColor,
                updatedAt = System.currentTimeMillis()
            )
        }
        if (currentProjectId.isNotBlank() &&
            !projectRepository.updateProjectMetadata(currentProjectId, finalName, safeFps, canvasColor)
        ) {
            scheduleAutosave()
        }
    }

    fun renameProjectById(projectId: String, name: String) {
        val finalName = name.trim().ifBlank { "Proyecto" }
        if (projectId == currentProjectId) {
            renameProject(finalName)
            return
        }
        if (projectRepository.renameProject(projectId, finalName)) {
            updateProjectSummarySnapshot(projectId) {
                it.copy(name = finalName, updatedAt = System.currentTimeMillis())
            }
        }
    }

    fun updateProjectFpsById(projectId: String, fps: Int) {
        val safeFps = fps.coerceIn(1, 60)
        if (projectId == currentProjectId) {
            project.fps = safeFps
            frameVersion++
            updateProjectSummarySnapshot(projectId) {
                it.copy(fps = safeFps, updatedAt = System.currentTimeMillis())
            }
            if (currentProjectId.isNotBlank() && !projectRepository.updateProjectFps(currentProjectId, safeFps)) {
                scheduleAutosave()
            }
            return
        }
        if (projectRepository.updateProjectFps(projectId, safeFps)) {
            updateProjectSummarySnapshot(projectId) {
                it.copy(fps = safeFps, updatedAt = System.currentTimeMillis())
            }
        }
    }

    fun updateProjectSettingsById(
        projectId: String,
        name: String,
        fps: Int,
        canvasColor: Int
    ) {
        val finalName = name.trim().ifBlank { "Proyecto" }
        val safeFps = fps.coerceIn(1, 60)
        if (projectId == currentProjectId) {
            updateCurrentProjectSettings(finalName, safeFps, canvasColor)
            return
        }
        if (projectRepository.updateProjectMetadata(projectId, finalName, safeFps, canvasColor)) {
            updateProjectSummarySnapshot(projectId) {
                it.copy(
                    name = finalName,
                    fps = safeFps,
                    canvasColor = canvasColor,
                    updatedAt = System.currentTimeMillis()
                )
            }
        }
    }

    fun deleteProjectById(projectId: String): Boolean {
        val wasCurrent = projectId == currentProjectId
        val deleted = projectRepository.deleteProject(projectId)
        if (!deleted) return false

        refreshProjectList()
        if (wasCurrent) {
            val fallback = availableProjects.firstOrNull()
            if (fallback != null) {
                loadProject(fallback.id)
            } else {
                createNewProject("Nuevo Proyecto")
            }
        }
        return true
    }

    fun saveProjectNow(
        refreshList: Boolean = true,
        projectToSave: AnimationProject = buildPersistenceSnapshot()
    ): Boolean {
        autoSaveJob?.cancel()
        val requestedGeneration = ++saveGeneration
        val ok = runBlocking {
            autoSaveMutex.withLock {
                if (requestedGeneration != saveGeneration) {
                    return@withLock false
                }
                persistProjectSnapshot(projectToSave)
            }
        }
        if (ok && refreshList) {
            refreshProjectList()
        }
        return ok
    }

    fun saveProjectNowAsync(
        refreshList: Boolean = true,
        projectToSave: AnimationProject = buildPersistenceSnapshot(),
        onCompleted: ((Boolean) -> Unit)? = null
    ) {
        autoSaveJob?.cancel()
        val requestedGeneration = ++saveGeneration
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                autoSaveMutex.withLock {
                    if (requestedGeneration != saveGeneration) {
                        return@withLock false
                    }
                    persistProjectSnapshot(projectToSave)
                }
            }
            if (ok && refreshList) {
                availableProjects = withContext(Dispatchers.IO) {
                    projectRepository.listProjects()
                }
            }
            onCompleted?.invoke(ok)
        }
    }

    fun loadProject(projectId: String): Boolean {
        val loadedProject = projectRepository.loadProject(projectId) ?: return false
        return applyLoadedProject(projectId, loadedProject)
    }

    fun loadProjectAsync(
        projectId: String,
        onCompleted: ((Boolean) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val loadedProject = withContext(Dispatchers.IO) {
                projectRepository.loadProject(projectId)
            }
            val ok = loadedProject?.let { applyLoadedProject(projectId, it) } ?: false
            onCompleted?.invoke(ok)
        }
    }

    private fun applyLoadedProject(projectId: String, loadedProject: AnimationProject): Boolean {
        recycleProjectBitmaps()
        stopPlayback()
        clearUndoRedoStacks()
        blockPreviewVersions.clear()
        project = loadedProject
        ensureProjectScenesInitialized()
        currentProjectId = projectId
        canvasWidth = project.canvasWidth
        canvasHeight = project.canvasHeight
        syncBrushFromProject(project)
        initializeSceneSelection()
        frameVersion++
        timelineVersion++
        contentVersion++
        projectRepository.setLastOpenedProjectId(projectId)
        refreshProjectList()
        return true
    }

    fun requestAutosave() {
        scheduleAutosave()
    }

    private fun selectFrameInternal(index: Int, scrubbing: Boolean) {
        if (index !in 0 until getFrameCount()) return
        val frameChanged = index != currentFrameIndex
        if (isPlaying && (!scrubbing || frameChanged)) {
            stopPlayback()
        }
        if (frameChanged) {
            currentFrameIndex = index
            val block = getPrimaryBlockAtFrame(index)
            currentBlockId = block?.id
            block?.let {
                lastFocusedBlockId = it.id
                currentLayerIndex = restoreFrameActiveLayer(it.frame, currentLayerIndex)
            } ?: run {
                currentLayerIndex = 0
            }
            frameVersion++
            timelineVersion++
        }
        currentSubFrameIndex = 0
        if (!scrubbing) {
            timelineScrubSession = null
            timelineVersion++
        }
    }

    fun refreshProjectList() {
        availableProjects = projectRepository.listProjects()
    }

    private fun updateProjectSummarySnapshot(
        projectId: String,
        transform: (ProjectSummary) -> ProjectSummary
    ) {
        if (projectId.isBlank()) return
        availableProjects = availableProjects
            .map { summary -> if (summary.id == projectId) transform(summary) else summary }
            .sortedByDescending { it.updatedAt }
    }

    private fun updateCurrentProjectSceneSummary(markUpdatedAt: Boolean = true) {
        if (currentProjectId.isBlank()) return
        val activeScene = getCurrentScene()
        val timestamp = System.currentTimeMillis()
        updateProjectSummarySnapshot(currentProjectId) { summary ->
            summary.copy(
                activeSceneId = activeScene?.id,
                activeSceneName = activeScene?.name ?: "Scene 1",
                sceneCount = project.scenes.size.coerceAtLeast(1),
                updatedAt = if (markUpdatedAt) timestamp else summary.updatedAt
            )
        }
    }

    fun getExportFrameCount(sceneScope: ExportSceneScope): Int {
        val exportProject = buildExportProject(sceneScope)
        return FrameRenderUtils.getTotalSlots(exportProject).coerceAtLeast(1)
    }

    fun prepareExport(request: PendingExportRequest): PreparedExportRequest? {
        exportError = null
        val resolvedRequest = when {
            request.format == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL &&
                alphaVideoCapability is AlphaVideoCapability.Supported -> {
                val capability = alphaVideoCapability as AlphaVideoCapability.Supported
                request.copy(
                    videoCodecName = capability.codecName,
                    videoColorFormat = capability.colorFormat
                )
            }
            request.format == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL &&
                alphaVideoCapability is AlphaVideoCapability.Checking -> {
                exportError = "Todavia se esta comprobando la compatibilidad de MP4 Transparente"
                return null
            }
            request.format == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL &&
                alphaVideoCapability is AlphaVideoCapability.Unsupported -> {
                exportError = (alphaVideoCapability as AlphaVideoCapability.Unsupported).reason
                return null
            }
            request.format == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL -> {
                exportError = "Este dispositivo no soporta exportacion MP4 con transparencia real"
                return null
            }
            else -> request
        }
        val exportProject = buildExportProject(request.sceneScope)
        val totalFrames = FrameRenderUtils.getTotalSlots(exportProject)
        return ExportRequestValidator.prepare(resolvedRequest, totalFrames)
            .onFailure { error ->
                exportError = error.message ?: "No se pudo preparar la exportación"
            }
            .getOrNull()
    }

    fun startExport(request: PreparedExportRequest, destinationUri: Uri) {
        if (isExporting) return
        isExporting = true
        exportError = null
        lastExportLabel = null

        val finalizedRequest = ExportRequestValidator.finalize(request, destinationUri)
            .onFailure { error ->
                exportError = error.message ?: "Destino de exportación inválido"
                isExporting = false
            }
            .getOrNull()
            ?: return

        viewModelScope.launch {
            val exportProject = buildExportProject(request.sceneScope)
            val result = withContext(Dispatchers.Default) {
                animationExporter.export(exportProject, finalizedRequest)
            }
            if (result.success) {
                lastExportLabel = result.displayName ?: request.suggestedName
            } else {
                exportError = result.errorMessage ?: "Error desconocido exportando"
            }
            isExporting = false
        }
    }

    fun onExportDestinationCancelled() {
        if (isExporting) return
        exportError = null
    }

    fun clearExportFeedback() {
        exportError = null
        lastExportLabel = null
    }

    fun ensureAlphaVideoCapability() {
        if (alphaVideoCapability is AlphaVideoCapability.Checking ||
            alphaVideoCapability is AlphaVideoCapability.Supported ||
            alphaVideoCapability is AlphaVideoCapability.Unsupported
        ) {
            return
        }

        alphaVideoCapability = AlphaVideoCapability.Checking
        viewModelScope.launch {
            alphaVideoCapability = withContext(Dispatchers.IO) {
                alphaVideoCapabilityProbe.probe()
            }
        }
    }

    private fun scheduleAutosave() {
        autoSaveJob?.cancel()
        val requestedGeneration = ++saveGeneration
        autoSaveJob = viewModelScope.launch {
            delay(AUTOSAVE_DELAY_MS)
            if (requestedGeneration != saveGeneration) {
                return@launch
            }
            val snapshot = buildPersistenceSnapshot()
            autoSaveMutex.withLock {
                if (requestedGeneration != saveGeneration) {
                    return@withLock
                }
                withContext(Dispatchers.IO) {
                    persistProjectSnapshot(snapshot)
                }
            }
        }
    }

    private fun persistProjectSnapshot(projectToSave: AnimationProject): Boolean {
        if (currentProjectId.isBlank()) {
            currentProjectId = projectRepository.generateProjectId()
        }
        val ok = projectRepository.saveProject(currentProjectId, projectToSave)
        if (ok) {
            projectRepository.setLastOpenedProjectId(currentProjectId)
        }
        return ok
    }

    private fun buildPersistenceSnapshot(): AnimationProject {
        return project.copy(
            scenes = project.scenes.map { scene ->
                scene.copy(
                    blocks = scene.blocks.map { block ->
                        block.copy(
                            frame = block.frame.copy(
                                layers = block.frame.layers.map { layer ->
                                    layer.copy(strokes = mutableListOf())
                                }.toMutableList()
                            )
                        )
                    }.toMutableList()
                )
            }.toMutableList()
        )
    }

    private fun recycleProjectBitmaps() {
        project.scenes.forEach { scene ->
            recycleSceneBitmaps(scene)
        }
    }

    private fun recycleSceneBitmaps(scene: Scene) {
        scene.blocks.forEach { block ->
            block.frame.layers.forEach { layer ->
                layer.bitmap?.takeIf { !it.isRecycled }?.recycle()
                layer.raster?.recycle()
            }
        }
    }

    private fun ensureProjectScenesInitialized() {
        if (project.scenes.isEmpty()) {
            project.scenes.add(Scene())
        }
        project.scenes.forEach { scene ->
            ensureSceneBlocksInitialized(scene)
            normalizeSceneBlocks(scene)
        }
        resolveActiveScene(project.activeSceneId)?.let(::syncResolvedActiveSceneIds)
    }

    private fun initializeSceneSelection() {
        val selectedScene = resolveActiveScene() ?: return
        syncSceneScopedState(
            scene = selectedScene,
            persistSelection = false,
            clearUndoHistory = false,
            markContentChanged = false
        )
    }

    private fun buildExportProject(sceneScope: ExportSceneScope): AnimationProject {
        return when (sceneScope) {
            ExportSceneScope.CURRENT_SCENE -> {
                val scene = resolveActiveScene()
                    ?: SceneSelectionResolver.resolveActiveScene(project)
                    ?: Scene()
                project.copy(
                    scenes = mutableListOf(scene),
                    activeSceneId = scene.id
                )
            }
            ExportSceneScope.ALL_SCENES -> project
        }
    }

    private fun cloneScene(source: Scene, nameOverride: String): Scene {
        val blocks = source.blocks
            .sortedWith(compareBy<TimelineBlock> { it.timeIndex }.thenBy { it.laneIndex }.thenBy { it.id })
            .map { block ->
                val clonedLayers = block.frame.layers.map { layer -> cloneLayer(layer) }.toMutableList()
                val activeIndex = block.frame.activeLayerId
                    ?.let { activeId -> block.frame.layers.indexOfFirst { it.id == activeId } }
                    ?.takeIf { it >= 0 }
                    ?: 0
                TimelineBlock(
                    name = block.name,
                    timeIndex = block.timeIndex,
                    laneIndex = block.laneIndex,
                    zOrder = block.zOrder,
                    frame = Frame(
                        layers = clonedLayers,
                        activeLayerId = clonedLayers.getOrNull(activeIndex)?.id ?: clonedLayers.firstOrNull()?.id,
                        durationMs = block.frame.durationMs,
                        durationMultiplier = block.frame.durationMultiplier
                    )
                )
            }
            .toMutableList()
        return Scene(
            name = nameOverride.trim().ifBlank { "${source.name} Copy" },
            blocks = blocks
        ).also { scene ->
            ensureSceneBlocksInitialized(scene)
            normalizeSceneBlocks(scene)
        }
    }

    private fun ensureSceneBlocksInitialized(scene: Scene) {
        if (scene.blocks.isEmpty()) {
            scene.blocks.add(
                TimelineBlock(
                    name = "Frame 1",
                    timeIndex = 0,
                    laneIndex = 0,
                    zOrder = 0,
                    frame = Frame(layers = mutableListOf(createEmptyLayer()))
                )
            )
        }
    }

    private fun normalizeSceneBlocks(scene: Scene) {
        if (scene.blocks.isEmpty()) return
        scene.blocks.sortWith(compareBy<TimelineBlock> { it.timeIndex }.thenBy { it.laneIndex }.thenBy { it.id })

        scene.blocks.forEachIndexed { index, block ->
            block.timeIndex = block.timeIndex.coerceAtLeast(0)
            block.laneIndex = block.laneIndex.coerceAtLeast(0)
            block.zOrder = block.laneIndex
            if (block.name.isBlank()) {
                block.name = "Frame ${index + 1}"
            }

            if (block.frame.layers.isEmpty()) {
                block.frame.layers.add(createEmptyLayer())
            }

            block.frame.durationMultiplier = block.frame.durationMultiplier.coerceAtLeast(1f)
            block.frame.layers.forEachIndexed { layerIndex, layer ->
                if (layer.name.isBlank()) {
                    layer.name = if (layerIndex == 0) "Drawing" else "Layer ${layerIndex + 1}"
                }
            }
            block.frame.activeLayerId = block.frame.activeLayerId
                ?.takeIf { activeId -> block.frame.layers.any { it.id == activeId } }
                ?: block.frame.layers.firstOrNull()?.id
        }
    }

    private fun resolveActiveScene(requestedSceneId: Long? = currentSceneId ?: project.activeSceneId): Scene? {
        return SceneSelectionResolver.resolveActiveScene(
            scenes = project.scenes,
            requestedSceneId = requestedSceneId
        )
    }

    private fun syncResolvedActiveSceneIds(scene: Scene) {
        currentSceneId = scene.id
        project.activeSceneId = scene.id
    }

    private fun getFirstBlockInScene(scene: Scene): TimelineBlock? {
        return scene.blocks
            .sortedWith(compareBy<TimelineBlock> { it.timeIndex }.thenBy { it.laneIndex }.thenBy { it.id })
            .firstOrNull()
    }

    private fun resetSceneScopedUiState() {
        timelineDragSession = null
        timelineScrubSession = null
        timelineResizeSession = null
        activeTimelineInteraction = TimelineActiveInteraction.NONE
        blockResizeDirty = false
        selectedBlockIds = emptySet()
        isTimelineSelectionMode = false
        isTimelineRangeMode = false
        rangeStartSlot = null
        rangeEndSlot = null
    }

    private fun syncSceneScopedState(
        scene: Scene,
        persistSelection: Boolean,
        clearUndoHistory: Boolean,
        markContentChanged: Boolean
    ) {
        stopPlayback()
        if (clearUndoHistory) {
            clearUndoRedoStacks()
        }
        syncResolvedActiveSceneIds(scene)
        resetSceneScopedUiState()

        val firstBlock = getFirstBlockInScene(scene)
        currentBlockId = firstBlock?.id
        lastFocusedBlockId = firstBlock?.id
        currentFrameIndex = firstBlock?.timeIndex ?: 0
        currentSubFrameIndex = 0
        currentLayerIndex = restoreFrameActiveLayer(firstBlock?.frame, 0)
        frameVersion++
        timelineVersion++
        if (markContentChanged) {
            contentVersion++
        }
        updateCurrentProjectSceneSummary(markUpdatedAt = persistSelection)
        if (persistSelection) {
            scheduleAutosave()
        }
    }

    fun deleteCurrentLayer() {
        val frame = getCurrentFrame() ?: return
        if (frame.layers.size <= 1) return
        frame.layers.getOrNull(currentLayerIndex)?.let { layer ->
            layer.bitmap?.takeIf { !it.isRecycled }?.recycle()
            layer.raster?.recycle()
        }
        frame.layers.removeAt(currentLayerIndex)
        currentLayerIndex = currentLayerIndex.coerceAtMost((getCurrentFrame()?.layers?.lastIndex ?: 0).coerceAtLeast(0))
        rememberCurrentFrameLayerSelection(frame, currentLayerIndex)
        markBlockVisualChanged(currentBlockId)
        timelineVersion++
        frameVersion++
        contentVersion++
        scheduleAutosave()
    }

    override fun onCleared() {
        super.onCleared()
        stopPlayback()
        autoSaveJob?.cancel()
        saveProjectNow()
        canvasSelectionClipboard?.bitmap?.takeIf { !it.isRecycled }?.recycle()
        canvasSelectionClipboard = null
        recycleProjectBitmaps()
    }

    private companion object {
        const val AUTOSAVE_DELAY_MS = 1500L
        const val BRUSH_PRESET_FEEDBACK_DURATION_MS = 2400L
        const val TIMELINE_EXTRA_COLUMNS = 6
        const val TIMELINE_EXTRA_ROWS = 3
        const val TIMELINE_VIEWPORT_OVERSCAN_COLUMNS = 2
        const val TIMELINE_VIEWPORT_OVERSCAN_ROWS = 1
    }
}
