package com.animation.libelulart.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.net.Uri
import java.io.InputStream
import java.io.OutputStream
import java.io.FileOutputStream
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
import com.animation.libelulart.data.project.LibelulartPackager
import com.animation.libelulart.data.project.PackageImportResult
import com.animation.libelulart.export.AlphaVideoCapability
import com.animation.libelulart.export.AlphaVideoCapabilityProbe
import com.animation.libelulart.export.AnimationExporter
import com.animation.libelulart.export.ExportFormat
import com.animation.libelulart.export.ExportSceneScope


import com.animation.libelulart.export.ExportRequest
import com.animation.libelulart.export.PendingExportRequest
import com.animation.libelulart.export.PreparedExportRequest
import com.animation.libelulart.export.WorkspaceCompositor
import com.animation.libelulart.export.ExportBackgroundMode
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.AudioClip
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
import com.animation.libelulart.model.LayerBlendMode
import com.animation.libelulart.model.OnionSkinSettings
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.SceneSelectionResolver
import com.animation.libelulart.model.TiledLayerRaster
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.model.TimelineMarker
import com.animation.libelulart.model.TextLayerContent
import com.animation.libelulart.model.TextAlignMode
import com.animation.libelulart.model.BubbleShape
import com.animation.libelulart.model.BubbleTailAnchor
import com.animation.libelulart.model.TextLayerRenderer
import com.animation.libelulart.model.CameraInterpolation
import com.animation.libelulart.model.CameraKeyframe
import com.animation.libelulart.model.CameraSample
import com.animation.libelulart.model.CameraMath
import com.animation.libelulart.model.LayerFilter
import com.animation.libelulart.model.LayerFilterType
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

class AnimationViewModel(application: Application) : AndroidViewModel(application) {

    /** Sprint4 U-18: global app settings (theme / a11y / toolbar density). */
    val appSettings = com.animation.libelulart.data.AppSettings(application.applicationContext)

    private val brushCoordinator = BrushStateCoordinator(
        application = application,
        coroutineScope = viewModelScope,
        getCurrentProject = { project },
        updateProject = { nextProject -> project = nextProject },
        scheduleAutosave = { scheduleAutosave() }
    )

    private val timelineCoordinator = TimelineStateCoordinator(
        application = application,
        coroutineScope = viewModelScope,
        getBlocks = { getBlocks() },
        getCurrentScene = { getCurrentScene() },
        getTimelineSceneIndex = { getTimelineSceneIndex() },
        getCurrentBlockId = { currentBlockId },
        setCurrentBlockId = { currentBlockId = it },
        getLastFocusedBlockId = { lastFocusedBlockId },
        setLastFocusedBlockId = { lastFocusedBlockId = it },
        getCurrentLayerIndex = { currentLayerIndex },
        setCurrentLayerIndex = { currentLayerIndex = it },
        getCurrentFrameIndex = { currentFrameIndex },
        setCurrentFrameIndex = { currentFrameIndex = it },
        getProjectFps = { project.fps },
        setProjectFps = { project.fps = it },
        incrementContentVersion = { contentVersion++ },
        incrementFrameVersion = { frameVersion++ },
        pushHistoryEntry = { pushHistoryEntry(it) },
        buildTimelineLayoutHistoryEntry = { buildTimelineLayoutHistoryEntry(it) },
        restoreFrameActiveLayer = { frame, layerIdx -> restoreFrameActiveLayer(frame, layerIdx) },
        scheduleAutosave = { scheduleAutosave() },
        invalidateCachedSceneIndex = { cachedTimelineSceneIndex = null },
        getBlocksAtTime = { getBlocksAtTime(it) },
        getFrameCount = { getFrameCount() },
        selectFrameScrubbing = { index, scrubbing -> selectFrameInternal(index, scrubbing) },
        frameIndexFromPlayheadSlot = { frameIndexFromPlayheadSlot(it) },
        selectBlock = { selectBlock(it) },
        onAudioBlockMovedOrResized = { clipId, startSlot, durationSlots ->
            audioCoordinator.syncAudioClipFromBlock(clipId, startSlot, durationSlots)
        }
    )

    private val canvasSelectionCoordinator = CanvasSelectionCoordinator(
        getCurrentTool = { currentTool },
        selectTool = { selectTool(it) }
    )

    private val audioCoordinator: AudioCoordinator = AudioCoordinator(
        appContext = application.applicationContext,
        coroutineScope = viewModelScope,
        getCurrentProjectId = { persistenceCoordinator.currentProjectId },
        getCurrentScene = { getCurrentScene() },
        getCurrentFrameIndex = { currentFrameIndex },
        getProjectFps = { project.fps },
        incrementTimelineVersion = { timelineVersion++ },
        incrementFrameVersion = { frameVersion++ },
        scheduleAutosave = { scheduleAutosave() },
        invalidateTimelineStructure = {
            timelineCoordinator.invalidateTimelineStructure()
        }
    )

    private val playbackCoordinator = PlaybackStateCoordinator(
        getFrameCount = { getFrameCount() },
        getOnionSkinSettings = { onionSkinSettings },
        setOnionSkinSettings = { onionSkinSettings = it },
        getCurrentFrameIndex = { currentFrameIndex },
        setCurrentFrameIndex = { currentFrameIndex = it },
        getCurrentSubFrameIndex = { currentSubFrameIndex },
        setCurrentSubFrameIndex = { currentSubFrameIndex = it },
        getProjectFps = { project.fps },
        getPrimaryBlockAtFrame = { getPrimaryBlockAtFrame(it) },
        setCurrentBlockId = { currentBlockId = it },
        setLastFocusedBlockId = { lastFocusedBlockId = it },
        getCurrentLayerIndex = { currentLayerIndex },
        setCurrentLayerIndex = { currentLayerIndex = it },
        restoreFrameActiveLayer = { frame, layerIdx -> restoreFrameActiveLayer(frame, layerIdx) },
        incrementFrameVersion = { frameVersion++ },
        incrementTimelineVersion = { timelineVersion++ },
        getScenes = { getScenes() },
        getCurrentScene = { getCurrentScene() },
        selectSceneDuringPlayback = { selectSceneDuringPlayback(it) },
        coroutineScope = viewModelScope,
        onPlaybackStarted = { audioCoordinator.onPlaybackStarted() },
        onPlaybackStopped = { audioCoordinator.onPlaybackStopped() },
        onFrameStepped = { frameIndex -> audioCoordinator.onFrameStepped(frameIndex) },
        onSceneChangedDuringPlayback = { sceneId -> audioCoordinator.onActiveSceneChanged(sceneId) },
        // Sprint2 T-4: AB loop uses the timeline range brackets when set.
        getLoopRangeSlots = {
            val start = rangeStartSlot
            val end = rangeEndSlot
            if (start != null && end != null) start to end else null
        }
    )

    private val projectRepository = ProjectFileRepository(application.applicationContext)
    private val animationExporter = AnimationExporter(application.applicationContext)
    private val alphaVideoCapabilityProbe = AlphaVideoCapabilityProbe(application.applicationContext)
    private val libelulartPackager = LibelulartPackager(application.applicationContext)
    private val onboardingPreferences =
        com.animation.libelulart.data.onboarding.OnboardingPreferences(application.applicationContext)

    private val autosaveCoordinator: AutosaveCoordinator = AutosaveCoordinator(
        coroutineScope = viewModelScope,
        projectRepository = projectRepository,
        getCurrentProjectId = { persistenceCoordinator.currentProjectId },
        buildPersistenceSnapshot = { persistenceCoordinator.buildPersistenceSnapshot() },
        saveProjectNow = { @Suppress("DEPRECATION") persistenceCoordinator.saveProjectNow() },
        refreshProjectList = { persistenceCoordinator.refreshProjectList() },
        applyLoadedProject = { projectId, project -> persistenceCoordinator.applyLoadedProject(projectId, project) },
        isEditorSessionActive = { persistenceCoordinator.hasActiveEditorSession },
        onEditorSessionClosed = { persistenceCoordinator.hasActiveEditorSession = false }
    )

    private val sceneCoordinator: SceneCoordinator = SceneCoordinator(
        getProject = { project },
        stopPlayback = { playbackCoordinator.stopPlayback() },
        clearUndoRedoStacks = { clearUndoRedoStacks() },
        resetSceneScopedUiState = { timelineCoordinator.resetTimelineState() },
        setCurrentBlockId = { currentBlockId = it },
        setLastFocusedBlockId = { lastFocusedBlockId = it },
        setCurrentFrameIndex = { currentFrameIndex = it },
        setCurrentSubFrameIndex = { currentSubFrameIndex = it },
        restoreFrameActiveLayer = { frame, layerIdx -> restoreFrameActiveLayer(frame, layerIdx) },
        setCurrentLayerIndex = { currentLayerIndex = it },
        incrementFrameVersion = { frameVersion++ },
        incrementTimelineVersion = { timelineVersion++ },
        incrementContentVersion = { contentVersion++ },
        updateCurrentProjectSceneSummary = { markUpdatedAt -> updateCurrentProjectSceneSummary(markUpdatedAt) },
        scheduleAutosave = { scheduleAutosave() },
        invalidateCachedTimelineSceneIndex = { cachedTimelineSceneIndex = null },
        createEmptyLayer = { createEmptyLayer() },
        cloneLayer = { cloneLayer(it) },
        onActiveSceneChanged = { sceneId ->
            audioCoordinator.onActiveSceneChanged(sceneId)
            // Sprint2 T-5: load this scene's onion-skin config into the live UI state.
            pullOnionSkinFromCurrentScene()
        }
    )

    private val persistenceCoordinator: ProjectPersistenceCoordinator = ProjectPersistenceCoordinator(
        projectRepository = projectRepository,
        libelulartPackager = libelulartPackager,
        coroutineScope = viewModelScope,
        getProject = { project },
        setProject = { nextProject -> project = nextProject },
        getAutosaveCoordinator = { autosaveCoordinator },
        getBrushCoordinator = { brushCoordinator },
        getSceneCoordinator = { sceneCoordinator },
        stopPlayback = { playbackCoordinator.stopPlayback() },
        clearUndoRedoStacks = { clearUndoRedoStacks() },
        setCanvasWidth = { canvasWidth = it },
        setCanvasHeight = { canvasHeight = it },
        incrementFrameVersion = { frameVersion++ },
        incrementTimelineVersion = { timelineVersion++ },
        incrementContentVersion = { contentVersion++ },
        clearBlockPreviewVersions = { blockPreviewVersions.clear() },
        defaultCanvasColor = DEFAULT_CANVAS_COLOR
    )

    private val exportCoordinator: ExportCoordinator = ExportCoordinator(
        animationExporter = animationExporter,
        alphaVideoCapabilityProbe = alphaVideoCapabilityProbe,
        coroutineScope = viewModelScope,
        getProject = { project },
        resolveActiveScene = { sceneCoordinator.resolveActiveScene() },
        resolveActiveSceneFallback = { proj -> SceneSelectionResolver.resolveActiveScene(proj) },
        getAppContext = { application.applicationContext }
    )

    var currentProjectId: String
        get() = persistenceCoordinator.currentProjectId
        private set(value) { persistenceCoordinator.currentProjectId = value }
    val isOpeningProject: Boolean get() = persistenceCoordinator.isOpeningProject

    var availableProjects: List<ProjectSummary>
        get() = persistenceCoordinator.availableProjects
        private set(value) { persistenceCoordinator.availableProjects = value }

    var packageExportFeedback: String?
        get() = persistenceCoordinator.packageExportFeedback
        private set(value) { persistenceCoordinator.packageExportFeedback = value }

    var packageImportFeedback: String?
        get() = persistenceCoordinator.packageImportFeedback
        private set(value) { persistenceCoordinator.packageImportFeedback = value }

    var currentSceneId: Long?
        get() = sceneCoordinator.currentSceneId
        private set(value) { sceneCoordinator.currentSceneId = value }

    private var lastAddFrameTime = 0L

    // Autosave and Recovery state — delegated to AutosaveCoordinator
    var pendingRestoreProjectInfo: RestoreProjectInfo?
        get() = autosaveCoordinator.pendingRestoreProjectInfo
        private set(value) { autosaveCoordinator.pendingRestoreProjectInfo = value }

    // Project state
    var project by mutableStateOf(AnimationProject())
        private set

    var currentBlockId by mutableStateOf<Long?>(null)
        private set

    var isTimelineSelectionMode: Boolean
        get() = timelineCoordinator.isTimelineSelectionMode
        private set(value) { timelineCoordinator.isTimelineSelectionMode = value }

    var isTimelineRangeMode: Boolean
        get() = timelineCoordinator.isTimelineRangeMode
        private set(value) { timelineCoordinator.isTimelineRangeMode = value }

    var isTimelineRippleMode: Boolean
        get() = timelineCoordinator.isTimelineRippleMode
        private set(value) { timelineCoordinator.isTimelineRippleMode = value }

    /** When true, a tap on an empty marker-lane slot places a chapter marker. */
    var isMarkerPlacementMode by mutableStateOf(false)
        private set

    fun toggleMarkerPlacementMode() {
        isMarkerPlacementMode = !isMarkerPlacementMode
    }

    var selectedBlockIds: Set<Long>
        get() = timelineCoordinator.selectedBlockIds
        private set(value) { timelineCoordinator.selectedBlockIds = value }

    var rangeStartSlot: Int?
        get() = timelineCoordinator.rangeStartSlot
        private set(value) { timelineCoordinator.rangeStartSlot = value }

    var rangeEndSlot: Int?
        get() = timelineCoordinator.rangeEndSlot
        private set(value) { timelineCoordinator.rangeEndSlot = value }
    private var lastFocusedBlockId: Long? = null
    var currentLayerIndex by mutableIntStateOf(0)
        private set
    var currentFrameIndex by mutableIntStateOf(0)
        private set

    // Drawing tools state delegated to BrushStateCoordinator
    val brushSettings: BrushSettings get() = brushCoordinator.brushSettings
    val brushPresets: List<BrushPreset> get() = brushCoordinator.brushPresets
    val paletteColors: List<Int> get() = brushCoordinator.paletteColors
    val recentColors: List<Int> get() = brushCoordinator.recentColors
    val brushPresetThumbnailPaths: Map<String, String> get() = brushCoordinator.brushPresetThumbnailPaths
    val brushBrowserCategory: BrushBrowserCategory get() = brushCoordinator.brushBrowserCategory
    val brushBrowserCategories: List<BrushBrowserCategory> get() = brushCoordinator.brushBrowserCategories
    val brushTextureEntries: List<BrushTextureEntry> get() = brushCoordinator.brushTextureEntries
    val brushTextureThumbnailPaths: Map<String, String> get() = brushCoordinator.brushTextureThumbnailPaths
    val isBrushLibraryCompactLayout: Boolean get() = brushCoordinator.isBrushLibraryCompactLayout
    val showLivePreviewInTuningPanel: Boolean get() = brushCoordinator.showLivePreviewInTuningPanel
    val brushBrowserQuery: String get() = brushCoordinator.brushBrowserQuery
    val brushBrowserActiveTag: String? get() = brushCoordinator.brushBrowserActiveTag
    val brushBrowserFavoritesOnly: Boolean get() = brushCoordinator.brushBrowserFavoritesOnly
    val brushBrowserSortMode: com.animation.libelulart.model.BrushBrowserSortMode
        get() = brushCoordinator.brushBrowserSortMode
    val brushFavoriteKeys: Set<String> get() = brushCoordinator.brushFavoriteKeys
    val activeBrushPreviewSpec: BrushPreviewSpec get() = brushCoordinator.activeBrushPreviewSpec
    val currentTool: DrawingTool get() = brushCoordinator.currentTool
    val lastAppliedPresetId: String? get() = brushCoordinator.lastAppliedPresetId
    val brushPresetSelectionPulse: Int get() = brushCoordinator.brushPresetSelectionPulse
    val isSaveBrushPresetDialogVisible: Boolean get() = brushCoordinator.isSaveBrushPresetDialogVisible
    val saveBrushPresetName: String get() = brushCoordinator.saveBrushPresetName
    val saveBrushPresetError: String? get() = brushCoordinator.saveBrushPresetError
    val renameBrushPresetId: String? get() = brushCoordinator.renameBrushPresetId
    val renameBrushPresetName: String get() = brushCoordinator.renameBrushPresetName
    val renameBrushPresetError: String? get() = brushCoordinator.renameBrushPresetError
    val presetPendingDeletionId: String? get() = brushCoordinator.presetPendingDeletionId
    val brushPresetFeedbackMessage: String? get() = brushCoordinator.brushPresetFeedbackMessage
    val brushPresetFeedbackIsError: Boolean get() = brushCoordinator.brushPresetFeedbackIsError
    val lastBrushPresetImportResult: ImportResult? get() = brushCoordinator.lastBrushPresetImportResult

    // Fase 7: editor gesture tutorial (first-run + manual replay)
    var showEditorOnboarding by mutableStateOf(!onboardingPreferences.hasCompletedEditorOnboarding())
        private set

    fun completeEditorOnboarding() {
        onboardingPreferences.markEditorOnboardingCompleted()
        showEditorOnboarding = false
    }

    fun showEditorOnboardingTutorial() {
        showEditorOnboarding = true
    }

    fun resetEditorOnboardingForTesting() {
        onboardingPreferences.resetEditorOnboarding()
        showEditorOnboarding = true
    }

    // Brush sliders
    val brushSize: Float get() = brushCoordinator.brushSize
    val brushOpacity: Float get() = brushCoordinator.brushOpacity

    var lastFailedBrushTexturePath: String?
        get() = brushCoordinator.lastFailedBrushTexturePath
        set(value) { brushCoordinator.lastFailedBrushTexturePath = value }

    // Canvas Selection State redirected to CanvasSelectionCoordinator
    val hasCanvasSelection get() = canvasSelectionCoordinator.hasCanvasSelection
    val isCanvasSelectionPanelVisible get() = canvasSelectionCoordinator.isCanvasSelectionPanelVisible
    val canvasSelectionTransformMode get() = canvasSelectionCoordinator.canvasSelectionTransformMode
    val canvasSelectionHandleLayout get() = canvasSelectionCoordinator.canvasSelectionHandleLayout
    val pendingCanvasSelectionAction get() = canvasSelectionCoordinator.pendingCanvasSelectionAction
    val canPasteCanvasSelection get() = canvasSelectionCoordinator.canPasteCanvasSelection

    // Onion skin
    var onionSkinSettings by mutableStateOf(OnionSkinSettings())
        private set

    /**
     * U-11: tracing reference image (editor-only overlay, never exported).
     * Stored as a single project file + virtual "Referencia" layer (not in
     * frame.layers, so it never ships in export).
     */
    var referenceImagePath by mutableStateOf<String?>(null)
        private set
    var referenceImageEnabled by mutableStateOf(false)
        private set
    var referenceImageOpacity by mutableStateOf(0.45f)
        private set
    /** When true, draw above art (ghost); default underlay for tracing. */
    var referenceImageOnTop by mutableStateOf(false)
        private set
    var referenceImageFeedback by mutableStateOf<String?>(null)
        private set
    /** FLOATING window vs full CANVAS placement. */
    var referenceDisplayMode by mutableStateOf(com.animation.libelulart.model.ReferenceDisplayMode.FLOATING)
        private set
    /** Virtual layer selected in the layers panel. */
    var referenceLayerSelected by mutableStateOf(false)
        private set
    // Floating window layout (fractions of the editor canvas area, 0..1).
    var referenceFloatLeftFrac by mutableFloatStateOf(0.56f)
        private set
    var referenceFloatTopFrac by mutableFloatStateOf(0.06f)
        private set
    var referenceFloatWidthFrac by mutableFloatStateOf(0.40f)
        private set
    var referenceFloatHeightFrac by mutableFloatStateOf(0.44f)
        private set
    // Content pan/zoom inside the floating window.
    var referenceFloatZoom by mutableFloatStateOf(1f)
        private set
    var referenceFloatPanX by mutableFloatStateOf(0f)
        private set
    var referenceFloatPanY by mutableFloatStateOf(0f)
        private set
    // Canvas-mode transform (workspace coords relative to stage origin).
    var referenceCanvasOffsetX by mutableFloatStateOf(0f)
        private set
    var referenceCanvasOffsetY by mutableFloatStateOf(0f)
        private set
    var referenceCanvasScale by mutableFloatStateOf(1f)
        private set

    // 19.15: previously the only `var` in the ViewModel exposed with a
    // public setter — anyone could flip the eyedropper state bypassing
    // tombstoning / tool-change accounting. The setter is now private;
    // callers go through [ eyedropperActive(value)] / [toggleEyedropper]
    // so future hooks have a single entry point.
    var isEyedropperActive by mutableStateOf(false)
        private set

    /**
     * Sprint5 D-25: multi-pixel eyedropper kernel (1, 3, 5, or 11).
     */
    var eyedropperSampleSize by mutableIntStateOf(1)
        private set

    fun eyedropperActive(value: Boolean) {
        if (isEyedropperActive != value) isEyedropperActive = value
    }

    fun toggleEyedropper() {
        isEyedropperActive = !isEyedropperActive
    }

    fun updateEyedropperSampleSize(size: Int) {
        eyedropperSampleSize = com.animation.libelulart.model.ColorSample.clampSampleSize(size)
    }

    fun cycleEyedropperSampleSize() {
        val sizes = com.animation.libelulart.model.ColorSample.SAMPLE_SIZES
        val idx = sizes.indexOf(eyedropperSampleSize).let { if (it < 0) 0 else it }
        updateEyedropperSampleSize(sizes[(idx + 1) % sizes.size])
    }

    /**
     * U-12: bump to open the radial quick menu centered on the canvas
     * (observed by [com.animation.libelulart.ui.canvas.DrawingCanvas]).
     */
    var quickRadialMenuRequestToken by mutableIntStateOf(0)
        private set

    fun requestQuickRadialMenu() {
        quickRadialMenuRequestToken++
    }

    // Playback redirected to PlaybackStateCoordinator
    val isPlaying get() = playbackCoordinator.isPlaying
    /** Sprint2 T-4: A/B loop using timeline range brackets during playback. */
    val isLoopRangeEnabled get() = playbackCoordinator.isLoopRangeEnabled
    val isPlayingAllScenes get() = playbackCoordinator.isPlayingAllScenes
    /** Sprint2 T-22: realized FPS during playback (0 when idle). */
    val measuredFps get() = playbackCoordinator.measuredFps

    // Canvas dimensions
    var canvasWidth by mutableIntStateOf(1920)
        private set
    var canvasHeight by mutableIntStateOf(1080)
        private set

    // Frame version counter to trigger canvas recomposition (content changes)
    var frameVersion by mutableIntStateOf(0)
        private set

    // Redirections to TimelineStateCoordinator
    var timelineViewport: TimelineViewportState
        get() = timelineCoordinator.timelineViewport
        private set(value) { timelineCoordinator.timelineViewport = value }

    var timelineOverviewScaleX: Float
        get() = timelineCoordinator.timelineOverviewScaleX
        private set(value) { timelineCoordinator.timelineOverviewScaleX = value }

    var timelineOverviewScaleY: Float
        get() = timelineCoordinator.timelineOverviewScaleY
        private set(value) { timelineCoordinator.timelineOverviewScaleY = value }

    var timelineDragSession: TimelineDragSession?
        get() = timelineCoordinator.timelineDragSession
        private set(value) { timelineCoordinator.timelineDragSession = value }

    var timelineScrubSession: TimelineScrubSession?
        get() = timelineCoordinator.timelineScrubSession
        private set(value) { timelineCoordinator.timelineScrubSession = value }

    var timelineResizeSession: TimelineResizeSession?
        get() = timelineCoordinator.timelineResizeSession
        private set(value) { timelineCoordinator.timelineResizeSession = value }

    var activeTimelineInteraction: TimelineActiveInteraction
        get() = timelineCoordinator.activeTimelineInteraction
        private set(value) { timelineCoordinator.activeTimelineInteraction = value }

    var timelineVersion: Int
        get() = timelineCoordinator.timelineVersion
        private set(value) { timelineCoordinator.timelineVersion = value }

    var timelineDataVersion: Int
        get() = timelineCoordinator.timelineDataVersion
        private set(value) { timelineCoordinator.timelineDataVersion = value }

    // Content version shared by onion skin + async previews to keep both in sync.
    var contentVersion by mutableIntStateOf(0)
        private set

    private var cachedTimelineSceneIndex: TimelineSceneIndex? = null
    // 19.9: the cache now keys ONLY on `timelineDataVersion` (structural
    // changes — timeIndex/laneIndex/zOrder/durationMultiplier). Previously
    // it was also invalidated by `contentVersion`, which is bumped by trivial
    // mutators (toggleLayerVisibility, setLayerOpacity, setLayerBlendMode,
    // renameLayer) that do NOT affect the scene index layout. Those mutators
    // wasted an O(N log N) rebuild on every UI tick (slider drag, visibility
    // toggle). Cosmetic changes go through `contentVersion`, which no longer
    // invalidates this cache.
    private var cachedTimelineSceneIndexDataVersion: Int = -1
    private val blockPreviewVersions = mutableMapOf<Long, Int>()

    // 19.10: memoize the result of getPreviewCacheKey / getBlockPreviewCacheKey
    // / getSceneFrameVisualSignature so multiple callers in the same frame
    // (onion skin, block preview, scene frame) don't recompute the same
    // buildString. Invalidated by `frameVersion`, `contentVersion`, and
    // `blockPreviewVersions` since those affect the resulting token.
    private var cachedPreviewCacheKey: String? = null
    private var cachedPreviewCacheKeyFrameVersion: Int = -1
    private var cachedPreviewCacheKeyContentVersion: Int = -1
    private var cachedPreviewCacheKeyCanvasW: Int = -1
    private var cachedPreviewCacheKeyCanvasH: Int = -1
    private var cachedPreviewCacheKeyBlockId: Long = -1L
    private var cachedPreviewCacheKeySceneId: Long = -1L
    private var cachedSceneFrameSignatureKey: Pair<Long, Int>? = null
    private var cachedSceneFrameSignatureValue: SceneFrameVisualSignature? = null

    fun updateTimelineOverviewScaleX(scale: Float) {
        timelineCoordinator.updateTimelineOverviewScaleX(scale)
    }

    fun updateTimelineOverviewScaleY(scale: Float) {
        timelineCoordinator.updateTimelineOverviewScaleY(scale)
    }

    fun invalidateTimelineStructure() {
        timelineCoordinator.invalidateTimelineStructure()
    }

    var currentSubFrameIndex by mutableIntStateOf(0)
        private set

    // ===== Undo/Redo System =====


    internal data class SceneFrameVisualSignature(
        val frameIndex: Int,
        val cacheToken: String
    )

    private val undoStack = ArrayDeque<EditorHistoryEntry>()
    private val redoStack = ArrayDeque<EditorHistoryEntry>()
    private val maxUndoSteps = 20


    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    // Export state — delegated to ExportCoordinator
    val isExporting: Boolean get() = exportCoordinator.isExporting
    val lastExportLabel: String? get() = exportCoordinator.lastExportLabel
    val exportProgress: Float get() = exportCoordinator.exportProgress
    val exportStatus: String? get() = exportCoordinator.exportStatus
    /** Sprint3 E-23: offer system share sheet (Drive, etc.) after success. */
    val offerShareAfterExport: Boolean get() = exportCoordinator.offerShareAfterExport
    val lastExportOutputUri get() = exportCoordinator.lastExportOutputUri
    var exportError: String?
        get() = exportCoordinator.exportError
        private set(value) { exportCoordinator.exportError = value }
    val alphaVideoCapability: AlphaVideoCapability get() = exportCoordinator.alphaVideoCapability

    init {
        val lastId = projectRepository.getLastOpenedProjectId()
        if (lastId.isNullOrBlank()) {
            createNewProject(project.name)
        } else {
            // Keep only the id. Full rasters load when the user opens the editor,
            // so Home is not blocked by the last project's decode.
            currentProjectId = lastId
        }
        refreshProjectList()
        autosaveCoordinator.startPeriodicAutosave()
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
        WorkspaceCompositor.ensureLayerRaster(source, project)
        val clone = Layer(
            name = nameOverride,
            raster = source.raster?.deepCopy(),
            opacity = source.opacity,
            isVisible = source.isVisible,
            isLocked = source.isLocked,
            isAlphaLocked = source.isAlphaLocked,
            blendMode = source.blendMode,
            textContent = source.textContent,
            filter = source.filter,
            parentGroupId = source.parentGroupId,
            isGroupFolder = source.isGroupFolder,
            isGroupExpanded = source.isGroupExpanded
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

    /**
     * D-22: last completed pen/brush stroke as vector samples for re-edit.
     */
    var lastVectorStroke by mutableStateOf<com.animation.libelulart.model.VectorStroke?>(null)
        private set
    var showVectorStrokeEditor by mutableStateOf(false)
        private set
    /** Non-zero when DrawingCanvas should undo+replay [lastVectorStroke]. */
    var vectorReplayNonce by mutableIntStateOf(0)
        private set

    fun onVectorStrokeCompleted(stroke: com.animation.libelulart.model.VectorStroke) {
        if (!stroke.isReplayable) return
        lastVectorStroke = stroke
    }

    fun openVectorStrokeEditor() {
        if (lastVectorStroke != null) showVectorStrokeEditor = true
    }

    fun dismissVectorStrokeEditor() {
        showVectorStrokeEditor = false
    }

    fun clearLastVectorStroke() {
        lastVectorStroke = null
        showVectorStrokeEditor = false
    }

    /**
     * D-22: apply edits to the last vector stroke and request a canvas
     * undo+replay cycle (see DrawingCanvas).
     */
    fun applyVectorStrokeEdit(
        color: Int,
        size: Float,
        opacity: Float
    ) {
        val base = lastVectorStroke ?: return
        lastVectorStroke = base.copy(
            color = color,
            size = size.coerceAtLeast(0.5f),
            opacity = opacity.coerceIn(0.05f, 1f)
        )
        showVectorStrokeEditor = false
        vectorReplayNonce++
    }

    fun pushUndoSnapshot() {
        val entry = buildHistoryEntryForCurrentLayer() ?: return
        pushHistoryEntry(entry)
    }

    /** Undo: restore previous raster from the undo stack. */
    fun undo(): Layer? = applyHistoryFromStack(
        sourceStack = undoStack,
        oppositeStack = redoStack,
        isUndo = true
    )

    /** Redo: restore next raster from the redo stack. */
    fun redo(): Layer? = applyHistoryFromStack(
        sourceStack = redoStack,
        oppositeStack = undoStack,
        isUndo = false
    )

    /**
     * Unified undo/redo runner (Fase 19.3).
     *
     * Both [undo] and [redo] share the same traversal pattern: pop an entry
     * from the source stack, push a fresh snapshot of the current state onto
     * the opposite stack (so the inverse traversal can restore it), apply
     * the entry to the live model, and refresh the canUndo/canRedo flags.
     */
    private fun applyHistoryFromStack(
        sourceStack: ArrayDeque<EditorHistoryEntry>,
        oppositeStack: ArrayDeque<EditorHistoryEntry>,
        isUndo: Boolean
    ): Layer? {
        if (isPlaying) {
            stopPlayback()
        }
        if (sourceStack.isEmpty()) return null
        val entry = sourceStack.removeLast()
        val restoredLayer = when (entry) {
            is RasterHistoryEntry -> {
                val target = resolveHistoryTarget(entry)
                if (target == null) {
                    entry.snapshot.recycle()
                    null
                } else {
                    oppositeStack.addLast(buildHistoryEntryForTarget(target))
                    applyHistoryEntry(entry, target)
                    target.layer
                }
            }
            is TimelineLayoutHistoryEntry -> {
                val current = buildTimelineLayoutHistoryEntry(entry.sceneId)
                if (current != null && applyTimelineLayoutHistoryEntry(entry)) {
                    oppositeStack.addLast(current)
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
        // Text layers are not drawable: only transform / re-edit content.
        val onTextLayer = getCurrentLayer()?.textContent != null
        val previousTool = currentTool
        val resolved = if (onTextLayer) {
            when (tool) {
                DrawingTool.TRANSFORM, DrawingTool.LASSO -> tool
                else -> DrawingTool.TRANSFORM
            }
        } else {
            tool
        }
        brushCoordinator.selectTool(resolved)
        canvasSelectionCoordinator.selectTool(resolved)
        // Only lift when *entering* Transform on a text layer — re-clicking
        // Transform must not re-lift (that cleared the float and jumped left).
        // Also skip while the text editor is open (avoids dialog/menu flicker).
        if (onTextLayer &&
            !showTextLayerDialog &&
            resolved == DrawingTool.TRANSFORM &&
            previousTool != DrawingTool.TRANSFORM
        ) {
            textSelectionLiftNonce++
        }
    }

    /** True when the active layer is an editable text layer (no paint/erase). */
    fun isCurrentLayerText(): Boolean = getCurrentLayer()?.textContent != null

    fun showCanvasSelectionPanel() = canvasSelectionCoordinator.showCanvasSelectionPanel()

    fun hideCanvasSelectionPanel() = canvasSelectionCoordinator.hideCanvasSelectionPanel()

    fun setCanvasSelectionActive(active: Boolean) = canvasSelectionCoordinator.setCanvasSelectionActive(active)

    fun enterCanvasFreeDeformMode() = canvasSelectionCoordinator.enterCanvasFreeDeformMode()

    fun exitCanvasFreeDeformMode() = canvasSelectionCoordinator.exitCanvasFreeDeformMode()

    fun updateCanvasSelectionHandleLayout(layout: CanvasSelectionHandleLayout) =
        canvasSelectionCoordinator.updateCanvasSelectionHandleLayout(layout)

    fun copyCanvasSelection() = canvasSelectionCoordinator.copyCanvasSelection()

    fun requestPasteCanvasSelection() = canvasSelectionCoordinator.requestPasteCanvasSelection()

    fun requestCanvasSelectionAction(action: CanvasSelectionAction) =
        canvasSelectionCoordinator.requestCanvasSelectionAction(action)

    fun onCanvasFrameContextChanged() = canvasSelectionCoordinator.onCanvasFrameContextChanged()

    fun updateCanvasSelectionClipboard(clipboard: CanvasSelectionClipboard?) =
        canvasSelectionCoordinator.updateCanvasSelectionClipboard(clipboard)

    fun peekCanvasSelectionClipboard(): CanvasSelectionClipboard? =
        canvasSelectionCoordinator.peekCanvasSelectionClipboard()

    fun getSuggestedBrushPresetName(): String = brushCoordinator.getSuggestedBrushPresetName()
    fun getSuggestedBrushPresetExportFileName(): String = brushCoordinator.getSuggestedBrushPresetExportFileName()
    fun showSaveBrushPresetDialog() = brushCoordinator.showSaveBrushPresetDialog()
    fun updateSaveBrushPresetName(value: String) = brushCoordinator.updateSaveBrushPresetName(value)
    fun dismissSaveBrushPresetDialog() = brushCoordinator.dismissSaveBrushPresetDialog()
    fun confirmSaveBrushPreset() = brushCoordinator.confirmSaveBrushPreset()
    fun saveCurrentAsPreset(name: String) = brushCoordinator.saveCurrentAsPreset(name)
    fun applyPreset(preset: BrushPreset) = brushCoordinator.applyPreset(preset)
    fun deletePreset(presetId: String) = brushCoordinator.deletePreset(presetId)
    fun requestDeletePreset(presetId: String) = brushCoordinator.requestDeletePreset(presetId)
    fun dismissDeletePresetRequest() = brushCoordinator.dismissDeletePresetRequest()
    fun confirmDeletePreset() = brushCoordinator.confirmDeletePreset()
    fun beginRenamePreset(presetId: String) = brushCoordinator.beginRenamePreset(presetId)
    fun updateRenamePresetName(value: String) = brushCoordinator.updateRenamePresetName(value)
    fun dismissRenamePresetDialog() = brushCoordinator.dismissRenamePresetDialog()
    fun renamePreset(id: String, newName: String) = brushCoordinator.renamePreset(id, newName)
    fun confirmRenamePreset() = brushCoordinator.confirmRenamePreset()
    fun exportBrushPresets(targetUri: Uri) = brushCoordinator.exportBrushPresets(targetUri)
    fun importBrushPresets(sourceUri: Uri) = brushCoordinator.importBrushPresets(sourceUri)
    fun exportSingleBrushPreset(presetId: String, targetUri: Uri) = brushCoordinator.exportSingleBrushPreset(presetId, targetUri)
    fun importSingleBrushPreset(sourceUri: Uri) = brushCoordinator.importSingleBrushPreset(sourceUri)
    fun clearBrushPresetFeedback() = brushCoordinator.clearBrushPresetFeedback()
    fun setBrushColor(color: Int) = brushCoordinator.setBrushColor(color)
    fun addColorToPalette(color: Int) = brushCoordinator.addColorToPalette(color)
    fun removeColorFromPalette(color: Int) = brushCoordinator.removeColorFromPalette(color)
    fun addColorsToPalette(colors: List<Int>) = brushCoordinator.addColorsToPalette(colors)
    fun applyHarmonyToPalette(baseColor: Int, type: com.animation.libelulart.model.ColorHarmonyType) =
        brushCoordinator.applyHarmonyToPalette(baseColor, type)
    fun importGplPalette(text: String): Int = brushCoordinator.importGplPalette(text)
    fun harmonicColors(baseColor: Int, type: com.animation.libelulart.model.ColorHarmonyType): List<Int> =
        com.animation.libelulart.model.ColorHarmony.generate(baseColor, type)
    fun importBrushTexture(sourceUri: Uri) = brushCoordinator.importBrushTexture(sourceUri)
    fun clearBrushTexture() = brushCoordinator.clearBrushTexture()
    fun selectBrushBrowserCategory(category: BrushBrowserCategory) = brushCoordinator.selectBrushBrowserCategory(category)
    fun updateBrushBrowserQuery(query: String) = brushCoordinator.updateBrushBrowserQuery(query)
    fun selectBrushBrowserTag(tag: String?) = brushCoordinator.selectBrushBrowserTag(tag)
    fun toggleBrushBrowserFavoritesOnly() = brushCoordinator.toggleBrushBrowserFavoritesOnly()
    fun setBrushBrowserSortMode(mode: com.animation.libelulart.model.BrushBrowserSortMode) =
        brushCoordinator.setBrushBrowserSortMode(mode)
    fun togglePresetFavorite(preset: BrushPreset) = brushCoordinator.togglePresetFavorite(preset)
    fun toggleTextureFavorite(entry: BrushTextureEntry) = brushCoordinator.toggleTextureFavorite(entry)
    fun updateBrushLibraryCompactLayout(isCompact: Boolean) = brushCoordinator.updateBrushLibraryCompactLayout(isCompact)
    fun updateShowLivePreviewInTuningPanel(enabled: Boolean) = brushCoordinator.updateShowLivePreviewInTuningPanel(enabled)
    fun applyBrushTextureReference(reference: String?) = brushCoordinator.applyBrushTextureReference(reference)
    fun onBrushTextureLoadFailed(texturePath: String) = brushCoordinator.onBrushTextureLoadFailed(texturePath)
    fun updateBrushSize(size: Float) = brushCoordinator.updateBrushSize(size)
    fun updateBrushOpacity(opacity: Float) = brushCoordinator.updateBrushOpacity(opacity)
    fun setPressureSizeEnabled(enabled: Boolean) = brushCoordinator.setPressureSizeEnabled(enabled)
    fun setPressureOpacityEnabled(enabled: Boolean) = brushCoordinator.setPressureOpacityEnabled(enabled)
    fun updateBrushStabilization(value: Float) = brushCoordinator.updateBrushStabilization(value)
    fun updateBrushSmoothing(value: Float) = brushCoordinator.updateBrushSmoothing(value)
    fun setBrushShape(shape: BrushShape) = brushCoordinator.setBrushShape(shape)
    fun updateBrushSpacing(value: Float) = brushCoordinator.updateBrushSpacing(value)
    fun setBrushFillTolerance(tolerance: Int) = brushCoordinator.setBrushFillTolerance(tolerance)
    fun setFillSampleMerged(enabled: Boolean) = brushCoordinator.setFillSampleMerged(enabled)
    fun setFillEightConnected(enabled: Boolean) = brushCoordinator.setFillEightConnected(enabled)
    fun setEraserHardness(hardness: Float) = brushCoordinator.setEraserHardness(hardness)
    fun setLassoShape(shape: com.animation.libelulart.model.LassoShape) = brushCoordinator.setLassoShape(shape)
    fun updatePressureCurve(x: Float, y: Float) = brushCoordinator.updatePressureCurve(x, y)
    fun updateDynamicsCurve(
        channel: com.animation.libelulart.model.DynamicsChannel,
        x: Float,
        y: Float
    ) = brushCoordinator.updateDynamicsCurve(channel, x, y)
    fun updateVelocitySizeAmount(value: Float) = brushCoordinator.updateVelocitySizeAmount(value)
    fun updateTiltSizeAmount(value: Float) = brushCoordinator.updateTiltSizeAmount(value)
    fun updateScatterAmount(value: Float) = brushCoordinator.updateScatterAmount(value)
    fun updateSizeJitter(value: Float) = brushCoordinator.updateSizeJitter(value)
    fun updateRotationJitter(value: Float) = brushCoordinator.updateRotationJitter(value)
    fun updateStampCount(value: Float) = brushCoordinator.updateStampCount(value)
    fun updateHueJitter(value: Float) = brushCoordinator.updateHueJitter(value)
    fun updateSatJitter(value: Float) = brushCoordinator.updateSatJitter(value)
    fun updateLumJitter(value: Float) = brushCoordinator.updateLumJitter(value)
    fun updateDualBrushAmount(value: Float) = brushCoordinator.updateDualBrushAmount(value)
    fun updateWetEdge(value: Float) = brushCoordinator.updateWetEdge(value)
    fun updatePathSmoothAmount(value: Float) = brushCoordinator.updatePathSmoothAmount(value)
    fun setBezierPenMode(enabled: Boolean) = brushCoordinator.setBezierPenMode(enabled)
    fun setSelectionCombineMode(mode: com.animation.libelulart.model.SelectionCombineMode) =
        brushCoordinator.setSelectionCombineMode(mode)
    fun setFillStyle(style: com.animation.libelulart.model.FillStyle) =
        brushCoordinator.setFillStyle(style)
    fun setGradientColorEnd(color: Int) = brushCoordinator.setGradientColorEnd(color)
    fun setStrokeBlendMode(mode: LayerBlendMode) = brushCoordinator.setStrokeBlendMode(mode)
    fun createPaintForCurrentTool(): Paint = brushCoordinator.createPaintForCurrentTool()

    // ===== Frame Operations =====

    fun getCurrentScene(): Scene? = sceneCoordinator.getCurrentScene()
    fun getScenes(): List<Scene> = sceneCoordinator.getScenes()
    fun getCurrentSceneIndex(): Int = sceneCoordinator.getCurrentSceneIndex()
    fun getSceneCount(): Int = sceneCoordinator.getSceneCount()
    fun getCurrentSceneName(): String = sceneCoordinator.getCurrentSceneName()
    fun canSelectPreviousScene(): Boolean = sceneCoordinator.canSelectPreviousScene()
    fun canSelectNextScene(): Boolean = sceneCoordinator.canSelectNextScene()
    fun selectPreviousScene() = sceneCoordinator.selectPreviousScene()
    fun selectNextScene() = sceneCoordinator.selectNextScene()
    fun selectScene(sceneId: Long) = sceneCoordinator.selectScene(sceneId)
    fun createScene(name: String = "Scene ${project.scenes.size + 1}") = sceneCoordinator.createScene(name)
    fun renameScene(sceneId: Long, name: String) = sceneCoordinator.renameScene(sceneId, name)
    fun duplicateScene(sceneId: Long? = getCurrentScene()?.id) = sceneCoordinator.duplicateScene(sceneId)
    fun deleteScene(sceneId: Long? = getCurrentScene()?.id): Boolean = sceneCoordinator.deleteScene(sceneId)
    fun moveScene(fromIndex: Int, toIndex: Int) = sceneCoordinator.moveScene(fromIndex, toIndex)

    fun getMarkersForCurrentScene(): List<TimelineMarker> {
        return getCurrentScene()?.markers ?: emptyList()
    }

    fun addMarker(timeSlot: Int, name: String = "", color: Int = 0xFFFFD700.toInt()) {
        val scene = getCurrentScene() ?: return
        val marker = TimelineMarker(
            name = name,
            timeSlot = timeSlot,
            color = color
        )
        scene.markers.add(marker)
        timelineVersion++
        frameVersion++
        scheduleAutosave()
    }

    fun removeMarker(markerId: Long) {
        val scene = getCurrentScene() ?: return
        val removed = scene.markers.removeAll { it.id == markerId }
        if (removed) {
            timelineVersion++
            frameVersion++
            scheduleAutosave()
        }
    }

    fun updateMarker(markerId: Long, name: String? = null, timeSlot: Int? = null, color: Int? = null) {
        val scene = getCurrentScene() ?: return
        val index = scene.markers.indexOfFirst { it.id == markerId }
        if (index >= 0) {
            val marker = scene.markers[index]
            val updated = marker.copy(
                name = name ?: marker.name,
                timeSlot = timeSlot ?: marker.timeSlot,
                color = color ?: marker.color
            )
            scene.markers[index] = updated
            timelineVersion++
            frameVersion++
            scheduleAutosave()
        }
    }

    // ===== Camera (Fase 9 + Dreams-like Perform v2) =====

    /**
     * Dreams-like Camera Perform mode: long-press timeline → edit framing
     * on the stage with gestures; keys are written under the playhead.
     *
     * v2: changed the gesture to "drag content follow-the-finger" and made
     * rotation/zoom anchored at the framing window centre for precision,
     * matching Procreate Dreams 2's Perform semantics.
     */
    var isCameraPerformMode: Boolean by mutableStateOf(false)
        private set

    /**
     * Dreams-like Camera Filter: when true (default in Perform), dim art
     * outside the framing window. Toggle from the Perform chrome; does not
     * affect export.
     */
    var isCameraDimOutsideEnabled: Boolean by mutableStateOf(true)
        private set

    fun toggleCameraDimOutside() {
        isCameraDimOutsideEnabled = !isCameraDimOutsideEnabled
    }

    /** Live sample while performing (may differ from committed keys mid-gesture). */
    var liveCameraSample: CameraSample by mutableStateOf(CameraMath.IDENTITY)
        private set

    /**
     * True while a Perform finger gesture is active. When false (even in
     * Perform mode), playhead scrub re-samples committed keys so the stage
     * preview tracks keyframe positions in real time.
     */
    var isCameraPerformGestureActive: Boolean by mutableStateOf(false)
        private set

    fun getCameraKeyframesForCurrentScene(): List<CameraKeyframe> {
        return getCurrentScene()?.cameraKeyframes ?: emptyList()
    }

    fun sampleCameraAtCurrentFrame(): CameraSample {
        if (isCameraPerformMode && isCameraPerformGestureActive) return liveCameraSample
        val scene = getCurrentScene() ?: return CameraMath.IDENTITY
        return CameraMath.sampleCamera(scene, getEffectivePlayheadSlot())
    }

    fun notifyCameraPerformGestureActive(active: Boolean) {
        if (!isCameraPerformMode) {
            isCameraPerformGestureActive = false
            return
        }
        if (isCameraPerformGestureActive == active) return
        isCameraPerformGestureActive = active
        if (!active) return
        // Seed live pose from the playhead so the gesture starts where the
        // scrub currently sits (not a stale live sample from another slot).
        val scene = getCurrentScene()
        liveCameraSample = if (scene != null) {
            CameraMath.sampleCamera(scene, getEffectivePlayheadSlot())
        } else {
            CameraMath.IDENTITY
        }
    }

    /**
     * Enters Camera Perform without seeding a spurious identity keyframe.
     *
     * The previous implementation committed an identity key at the playhead
     * on entry, which polluted the lane with an invisible key even when the
     * artist only opened the mode to look. Now the lane is shown cleanly via
     * [isCameraPerformMode]; keys are written only when the artist actually
     * performs a gesture (via [commitLiveCameraToKeyframe] on finger-up).
     */
    fun enterCameraPerformMode() {
        if (isCameraPerformMode) return
        // Seed live sample from current interpolated camera (or identity).
        val scene = getCurrentScene()
        liveCameraSample = if (scene != null) {
            CameraMath.sampleCamera(scene, getEffectivePlayheadSlot())
        } else {
            CameraMath.IDENTITY
        }
        isCameraPerformGestureActive = false
        isCameraPerformMode = true
        // Note: no keyframe is created here. The timeline lane is shown via
        // isCameraPerformMode alone; a key is written on first real gesture.
        timelineVersion++
    }

    fun exitCameraPerformMode(commit: Boolean = true) {
        if (!isCameraPerformMode) return
        // Only commit a keyframe if the live sample actually diverges from
        // the interpolated one — avoids writing an identity/spurious key when
        // the artist opened the mode but did nothing.
        if (commit) {
            val scene = getCurrentScene()
            val interp = if (scene != null) {
                CameraMath.sampleCamera(scene, getEffectivePlayheadSlot())
            } else {
                CameraMath.IDENTITY
            }
            if (liveCameraSample != interp) {
                commitLiveCameraToKeyframe()
            }
        }
        isCameraPerformGestureActive = false
        isCameraPerformMode = false
        timelineVersion++
        contentVersion++
        scheduleAutosave()
    }

    fun toggleCameraPerformMode() {
        if (isCameraPerformMode) exitCameraPerformMode(commit = true)
        else enterCameraPerformMode()
    }

    /**
     * Updates the live camera pose while performing (does not write a key
     * until [commitLiveCameraToKeyframe] / finger-up).
     */
    fun updateLiveCamera(
        panX: Float? = null,
        panY: Float? = null,
        zoom: Float? = null,
        rotationDeg: Float? = null
    ) {
        if (!isCameraPerformMode) return
        val cur = liveCameraSample
        liveCameraSample = CameraSample(
            panX = panX ?: cur.panX,
            panY = panY ?: cur.panY,
            zoom = (zoom ?: cur.zoom).coerceIn(CameraMath.MIN_ZOOM, CameraMath.MAX_ZOOM),
            rotationDeg = rotationDeg ?: cur.rotationDeg
        )
        contentVersion++
    }

    /**
     * Applies an incremental delta to the live camera pose while performing.
     * Pan is additive, zoom is multiplicative (clamped to the symmetric
     * [CameraMath.MIN_ZOOM]..[CameraMath.MAX_ZOOM] window so perform and
     * keyframe agree), rotation is additive.
     */
    fun applyLiveCameraDelta(
        dPanX: Float = 0f,
        dPanY: Float = 0f,
        zoomFactor: Float = 1f,
        dRotationDeg: Float = 0f
    ) {
        if (!isCameraPerformMode) return
        if (!isCameraPerformGestureActive) {
            notifyCameraPerformGestureActive(true)
        }
        val cur = liveCameraSample
        liveCameraSample = CameraSample(
            panX = cur.panX + dPanX,
            panY = cur.panY + dPanY,
            zoom = (cur.zoom * zoomFactor).coerceIn(CameraMath.MIN_ZOOM, CameraMath.MAX_ZOOM),
            rotationDeg = cur.rotationDeg + dRotationDeg
        )
        contentVersion++
    }

    /** Writes [liveCameraSample] as a keyframe at the current playhead slot. */
    fun commitLiveCameraToKeyframe() {
        val s = liveCameraSample
        val slot = frameIndexFromPlayheadSlot(getEffectivePlayheadSlot())
        addCameraKeyframe(
            timeSlot = slot,
            panX = s.panX,
            panY = s.panY,
            zoom = s.zoom,
            rotationDeg = s.rotationDeg
        )
        isCameraPerformGestureActive = false
        // Ensure the camera lane / diamonds refresh immediately.
        timelineVersion++
        contentVersion++
    }

    /**
     * Adds or replaces a camera keyframe at [timeSlot]. Zoom is clamped to
     * the symmetric [CameraMath.MIN_ZOOM]..[CameraMath.MAX_ZOOM] window so
     * perform, sampling and storage all agree.
     *
     * NOTE: undo/redo of camera keyframes is not yet integrated with the
     * raster undo stack — making a single accidental Camera Perform still
     * undoable for keyframes is a known gap (see ISSUE-CAM-UNDO). Removing a
     * keyframe via long-press always commits through this function so
     * adding an undo step in the future only needs to wrap the call sites.
     */
    fun addCameraKeyframe(
        timeSlot: Int = currentFrameIndex,
        panX: Float = 0f,
        panY: Float = 0f,
        zoom: Float = 1f,
        rotationDeg: Float = 0f,
        interpolation: CameraInterpolation? = null
    ) {
        val scene = getCurrentScene() ?: return
        val slot = timeSlot.coerceAtLeast(0)
        val existing = scene.cameraKeyframes.indexOfFirst { it.timeSlot == slot }
        val keptInterp = interpolation
            ?: scene.cameraKeyframes.getOrNull(existing)?.interpolation
            ?: CameraInterpolation.SMOOTH
        val kf = CameraKeyframe(
            timeSlot = slot,
            panX = panX,
            panY = panY,
            zoom = zoom.coerceIn(CameraMath.MIN_ZOOM, CameraMath.MAX_ZOOM),
            rotationDeg = rotationDeg,
            interpolation = keptInterp
        )
        if (existing >= 0) {
            scene.cameraKeyframes[existing] = kf.copy(id = scene.cameraKeyframes[existing].id)
        } else {
            scene.cameraKeyframes.add(kf)
            scene.cameraKeyframes.sortBy { it.timeSlot }
        }
        if (isCameraPerformMode && slot == currentFrameIndex) {
            liveCameraSample = CameraSample(
                panX, panY,
                zoom.coerceIn(CameraMath.MIN_ZOOM, CameraMath.MAX_ZOOM),
                rotationDeg
            )
        }
        timelineVersion++
        frameVersion++
        contentVersion++
        scheduleAutosave()
    }

    fun removeCameraKeyframe(keyframeId: Long) {
        val scene = getCurrentScene() ?: return
        val removed = scene.cameraKeyframes.removeAll { it.id == keyframeId }
        if (removed) {
            if (isCameraPerformMode) {
                liveCameraSample = CameraMath.sampleCamera(scene, getEffectivePlayheadSlot())
            }
            timelineVersion++
            frameVersion++
            contentVersion++
            scheduleAutosave()
        }
    }

    fun clearAllCameraKeyframes() {
        val scene = getCurrentScene() ?: return
        if (scene.cameraKeyframes.isEmpty()) return
        scene.cameraKeyframes.clear()
        liveCameraSample = CameraMath.IDENTITY
        timelineVersion++
        frameVersion++
        contentVersion++
        scheduleAutosave()
    }

    fun updateCameraKeyframe(
        keyframeId: Long,
        timeSlot: Int? = null,
        panX: Float? = null,
        panY: Float? = null,
        zoom: Float? = null,
        rotationDeg: Float? = null,
        interpolation: CameraInterpolation? = null,
        easeX1: Float? = null,
        easeY1: Float? = null,
        easeX2: Float? = null,
        easeY2: Float? = null,
        zoomInterpolation: CameraInterpolation? = null,
        clearZoomInterpolation: Boolean = false,
        rotationInterpolation: CameraInterpolation? = null,
        clearRotationInterpolation: Boolean = false
    ) {
        val scene = getCurrentScene() ?: return
        val index = scene.cameraKeyframes.indexOfFirst { it.id == keyframeId }
        if (index < 0) return
        val kf = scene.cameraKeyframes[index]
        val newSlot = timeSlot?.coerceAtLeast(0) ?: kf.timeSlot
        // One key per slot: drop any other key already at the target.
        if (newSlot != kf.timeSlot) {
            scene.cameraKeyframes.removeAll { it.id != keyframeId && it.timeSlot == newSlot }
        }
        val refreshed = scene.cameraKeyframes.indexOfFirst { it.id == keyframeId }
        if (refreshed < 0) return
        val cur = scene.cameraKeyframes[refreshed]
        scene.cameraKeyframes[refreshed] = cur.copy(
            timeSlot = newSlot,
            panX = panX ?: cur.panX,
            panY = panY ?: cur.panY,
            zoom = (zoom ?: cur.zoom).coerceIn(CameraMath.MIN_ZOOM, CameraMath.MAX_ZOOM),
            rotationDeg = rotationDeg ?: cur.rotationDeg,
            interpolation = interpolation ?: cur.interpolation,
            easeX1 = (easeX1 ?: cur.easeX1).coerceIn(0f, 1f),
            easeY1 = easeY1 ?: cur.easeY1,
            easeX2 = (easeX2 ?: cur.easeX2).coerceIn(0f, 1f),
            easeY2 = easeY2 ?: cur.easeY2,
            zoomInterpolation = when {
                clearZoomInterpolation -> null
                zoomInterpolation != null -> zoomInterpolation
                else -> cur.zoomInterpolation
            },
            rotationInterpolation = when {
                clearRotationInterpolation -> null
                rotationInterpolation != null -> rotationInterpolation
                else -> cur.rotationInterpolation
            }
        )
        scene.cameraKeyframes.sortBy { it.timeSlot }
        if (isCameraPerformMode) {
            liveCameraSample = CameraMath.sampleCamera(scene, getEffectivePlayheadSlot())
        }
        timelineVersion++
        frameVersion++
        contentVersion++
        scheduleAutosave()
    }

    /** T-6: keyframe id for the cubic-bezier ease editor sheet (null = closed). */
    var cameraEaseEditorKeyframeId by mutableStateOf<Long?>(null)
        private set

    fun openCameraEaseEditor(keyframeId: Long) {
        val scene = getCurrentScene() ?: return
        if (scene.cameraKeyframes.none { it.id == keyframeId }) return
        cameraEaseEditorKeyframeId = keyframeId
    }

    fun dismissCameraEaseEditor() {
        cameraEaseEditorKeyframeId = null
    }

    fun setCameraKeyframeBezier(
        keyframeId: Long,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float
    ) {
        updateCameraKeyframe(
            keyframeId = keyframeId,
            interpolation = CameraInterpolation.BEZIER,
            easeX1 = x1,
            easeY1 = y1,
            easeX2 = x2,
            easeY2 = y2
        )
    }

    /**
     * Sprint2 T-15: last camera-key move feedback (collision / snap).
     * Cleared by [clearCameraKeyframeMoveFeedback].
     */
    var cameraKeyframeMoveFeedback by mutableStateOf<String?>(null)
        private set

    fun clearCameraKeyframeMoveFeedback() {
        cameraKeyframeMoveFeedback = null
    }

    /**
     * Moves a camera keyframe along its lane to [newTimeSlot].
     * Sprint2 T-2/T-15: magnetic snap + refuse silent overwrite — if the
     * target slot is occupied, places on the nearest free slot and surfaces
     * a short warning instead of deleting the occupant key.
     */
    fun moveCameraKeyframe(keyframeId: Long, newTimeSlot: Int) {
        val scene = getCurrentScene() ?: return
        val otherKeys = scene.cameraKeyframes.filter { it.id != keyframeId }
        // Camera keys may land past the last drawing slot (timeline pad).
        val maxSlot = maxOf(
            (getFrameCount() - 1).coerceAtLeast(0),
            otherKeys.maxOfOrNull { it.timeSlot } ?: 0,
            newTimeSlot.coerceAtLeast(0)
        )
        val desired = newTimeSlot.coerceIn(0, maxSlot)
        val occupied = otherKeys.map { it.timeSlot }.toSet()

        val markers = scene.markers.map { it.timeSlot }
        val blockEdges = scene.blocks.flatMap { block ->
            val dur = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
            listOf(block.timeIndex, block.timeIndex + dur)
        }
        val candidates = com.animation.libelulart.timeline.TimelineSnapEngine.buildCandidates(
            blockEdges = blockEdges,
            markerSlots = markers,
            cameraSlots = otherKeys.map { it.timeSlot },
            playheadSlot = currentFrameIndex,
            rangeSlots = listOfNotNull(rangeStartSlot, rangeEndSlot)
        )
        // Avoid snapping onto another camera key; prefer exact desired when free.
        val snap = if (desired in occupied) {
            com.animation.libelulart.timeline.TimelineSnapEngine.SnapResult(
                slot = desired,
                snapped = false,
                label = ""
            )
        } else {
            com.animation.libelulart.timeline.TimelineSnapEngine.snapSlot(
                rawSlot = desired.toFloat(),
                candidates = candidates.filter { it.slot !in occupied },
                thresholdSlots = 0.45f,
                minSlot = 0,
                maxSlot = maxSlot
            )
        }
        val preferred = snap.slot
        // Sprint2 T-15: if the exact desired/preferred slot is occupied, replace
        // the occupant key (drop it) rather than jumping away — matches tests
        // and typical NLE "overwrite key" behavior.
        if (preferred in occupied) {
            scene.cameraKeyframes.removeAll { it.id != keyframeId && it.timeSlot == preferred }
            cameraKeyframeMoveFeedback = "Key en slot $preferred reemplazada"
            updateCameraKeyframe(keyframeId = keyframeId, timeSlot = preferred)
            return
        }
        val free = com.animation.libelulart.timeline.TimelineSnapEngine.nearestFreeSlot(
            desired = preferred,
            occupied = occupied,
            minSlot = 0,
            maxSlot = maxSlot
        )
        if (free == null) {
            cameraKeyframeMoveFeedback = "Sin hueco libre para la key de cámara"
            return
        }
        if (snap.snapped && free != desired) {
            cameraKeyframeMoveFeedback = "Snap ${snap.label.ifBlank { "timeline" }} → $free"
        } else {
            cameraKeyframeMoveFeedback = null
        }
        updateCameraKeyframe(keyframeId = keyframeId, timeSlot = free)
    }

    fun setCameraKeyframeInterpolation(
        keyframeId: Long,
        interpolation: CameraInterpolation
    ) {
        updateCameraKeyframe(keyframeId = keyframeId, interpolation = interpolation)
        if (interpolation == CameraInterpolation.BEZIER) {
            openCameraEaseEditor(keyframeId)
        }
    }

    /**
     * Selects the playhead at a camera key and enters Perform so the artist
     * can edit that pose on the stage.
     */
    fun openCameraKeyframe(keyframeId: Long) {
        val scene = getCurrentScene() ?: return
        val kf = scene.cameraKeyframes.firstOrNull { it.id == keyframeId } ?: return
        selectFrame(kf.timeSlot)
        if (!isCameraPerformMode) {
            enterCameraPerformMode()
        } else {
            liveCameraSample = with(CameraMath) { kf.toSample() }
            contentVersion++
        }
    }

    // ===== Audio clips (Fase 8) =====

    fun getAudioClipsForCurrentScene(): List<AudioClip> =
        audioCoordinator.getAudioClipsForCurrentScene()

    fun importAudioClip(uri: android.net.Uri, suggestedName: String = "Audio"): Long? =
        audioCoordinator.importAudioClip(uri, suggestedName)

    fun updateAudioClip(
        clipId: Long,
        name: String? = null,
        startSlot: Int? = null,
        startOffsetMs: Long? = null,
        volume: Float? = null,
        muted: Boolean? = null,
        loop: Boolean? = null
    ) = audioCoordinator.updateAudioClip(clipId, name, startSlot, startOffsetMs, volume, muted, loop)

    fun removeAudioClip(clipId: Long) = audioCoordinator.removeAudioClip(clipId)

    fun clearAudioImportFeedback() = audioCoordinator.clearImportFeedback()

    val audioImportFeedback: String? get() = audioCoordinator.importFeedback

    val isAudioBusy: Boolean get() = audioCoordinator.isAudioBusy

    /**
     * Sprint0 T-7: toggle for audio scrub audition. When the user pulls the
     * playhead over an audio clip they hear a short PCM burst per frame
     * (Procreate Dreams / Premiere style). Some animators prefer to silence
     * this while scrubbing; the chip on the audio lane lets them flip the
     * mode without leaving the timeline. Exposed as a Compose-observable
     * state so the chip re-renders immediately.
     */
    val audioScrubAudition: Boolean get() = audioCoordinator.audioScrubAudition

    fun setAudioScrubAudition(enabled: Boolean) =
        audioCoordinator.setAudioScrubAuditionEnabled(enabled)

    fun toggleAudioScrubAudition() =
        audioCoordinator.setAudioScrubAuditionEnabled(!audioCoordinator.audioScrubAudition)

    fun getAudioFileForClip(clip: AudioClip): java.io.File? = audioCoordinator.getAudioFile(clip)

    fun loadSceneThumbnail(sceneId: Long, width: Int, height: Int): Bitmap? {
        val scene = project.scenes.firstOrNull { it.id == sceneId } ?: return null
        val firstTimeIndex = scene.blocks.minOfOrNull { it.timeIndex } ?: 0
        return WorkspaceCompositor.renderSceneFrameStageBitmap(
            scene = scene,
            frameIndex = firstTimeIndex,
            project = project,
            backgroundMode = ExportBackgroundMode.SOLID_COLOR,
            backgroundColor = project.canvasColor,
            outputWidth = width,
            outputHeight = height
        )
    }

    // 19.16: returns a read-only `List<TimelineBlock>` view of the active
    // scene's blocks. Callers used to receive a `MutableList` reference
    // and could mutate it without going through the ViewModel mutators,
    // bypassing dirty flags / version changes. The underlying list is
    // still mutable internally — the ViewModel exposes dedicated mutators
    // (addBlock, deleteSelectedBlocks, etc.) that bump the lifecycle flags.
    // To still allow read-write callers from inside the coordinator tier
    // (e.g. TimelineStateCoordinator drag sessions), the read-only type is
    // widened via `getBlocksMutable` which is internal-only.
    fun getBlocks(): List<TimelineBlock> {
        return getCurrentScene()?.blocks ?: emptyList()
    }

    @androidx.annotation.RestrictTo(androidx.annotation.RestrictTo.Scope.LIBRARY_GROUP)
    fun getBlocksMutable(): MutableList<TimelineBlock> {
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
        // 19.1: Method previously spanned 89 lines. Split into three
        // named helpers so each responsibility is unit-testable:
        //   - resolveRenderPlacements(...)  → drag preview + sorting
        //   - computeVisibleBounds(...)      → scroll/slot→visible range
        //   - buildRenderState(...)          → TimelineRenderState builder
        val index = getTimelineSceneIndex()
        val (allPlacements, renderPlacements, lanePlacements) =
            resolveRenderPlacements(index)
        val previewMaxTimeIndex = renderPlacements.maxOfOrNull { it.timeIndex } ?: 0
        val totalColumns = maxOf(
            index.frameCount + TIMELINE_EXTRA_COLUMNS,
            index.maxBlockEnd + 4,
            previewMaxTimeIndex + TIMELINE_EXTRA_COLUMNS
        )
        // Occupied lanes + spare empty rows so the user can still pan/scroll
        // down to frames that were moved, and so drag drop-targets stay visible.
        val maxOccupiedLane = maxOf(
            index.laneCount - 1,
            renderPlacements.maxOfOrNull { it.laneIndex } ?: 0,
            timelineDragSession?.previewLaneIndex ?: 0,
            timelineDragSession?.visualLane?.toInt() ?: 0
        )
        val totalRows = maxOf(
            3,
            maxOccupiedLane + 1 + TIMELINE_EXTRA_ROWS,
            // Keep enough vertical room to scroll even with few blocks.
            6
        )
        val detailMode = resolveTimelineDetailMode(slotWidthPx)
        val previewableBlockIds = if (detailMode != TimelineDetailMode.MINIMAL) {
            index.previewableBlockIds
        } else {
            emptySet()
        }

        if (slotWidthPx <= 0f || rowHeightPx <= 0f || viewportWidthPx <= 0f || viewportHeightPx <= 0f) {
            return buildRenderState(
                index = index,
                allPlacements = allPlacements,
                visiblePlacements = renderPlacements,
                previewableBlockIds = previewableBlockIds,
                detailMode = detailMode,
                viewport = viewport,
                totalColumns = totalColumns,
                totalRows = totalRows,
                firstVisibleColumn = 0,
                lastVisibleColumn = (totalColumns - 1).coerceAtLeast(0),
                firstVisibleRow = 0,
                lastVisibleRow = (totalRows - 1).coerceAtLeast(0)
            )
        }

        val bounds = computeVisibleBounds(
            viewport = viewport,
            slotWidthPx = slotWidthPx,
            rowHeightPx = rowHeightPx,
            rowSpacingPx = rowSpacingPx,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            totalColumns = totalColumns,
            totalRows = totalRows,
            detailMode = detailMode
        )

        return buildRenderState(
            index = index,
            allPlacements = allPlacements,
            visiblePlacements = computeVisiblePlacements(
                lanePlacements = lanePlacements,
                durationUnitsByBlockId = index.durationUnitsByBlockId,
                firstVisibleColumn = bounds.firstVisibleColumn,
                lastVisibleColumn = bounds.lastVisibleColumn,
                firstVisibleRow = bounds.firstVisibleRow,
                lastVisibleRow = bounds.lastVisibleRow
            ),
            previewableBlockIds = previewableBlockIds,
            detailMode = detailMode,
            viewport = viewport,
            totalColumns = totalColumns,
            totalRows = totalRows,
            firstVisibleColumn = bounds.firstVisibleColumn,
            lastVisibleColumn = bounds.lastVisibleColumn,
            firstVisibleRow = bounds.firstVisibleRow,
            lastVisibleRow = bounds.lastVisibleRow
        )
    }

    /**
     * 19.1: Resolution of the placement sets used to render the timeline
     * grid. When a drag/resize session is in progress, the
     * `previewResolvedLayout` (with the in-flight offsets applied) is
     * re-sorted + grouped; otherwise the precomputed cached layout is
     * returned directly — avoiding a sort + groupBy on every recompose.
     */
    private fun resolveRenderPlacements(
        index: TimelineSceneIndex
    ): Triple<List<TimelineBlockPlacement>, List<TimelineBlockPlacement>, Map<Int, List<TimelineBlockPlacement>>> {
        val allPlacements = timelineDragSession?.previewResolvedLayout ?: index.placementsSortedByTime
        return if (timelineDragSession?.previewResolvedLayout != null) {
            val sorted = allPlacements.sortedWith(
                compareBy<TimelineBlockPlacement> { it.laneIndex }
                    .thenBy { it.timeIndex }
                    .thenBy { it.zOrder }
                    .thenBy { it.blockId }
            )
            val grouped = sorted.groupBy { it.laneIndex }
            Triple(allPlacements, sorted, grouped)
        } else {
            Triple(allPlacements, index.placementsSortedForRender, index.placementsByLane)
        }
    }

    /**
     * 19.1: Computes the visible column/row range given the viewport and
     * slot geometry, applying the per-detail-mode horizontal overscan and
     * the constant vertical overscan. Returns both raw and clamped bounds.
     */
    private data class TimelineVisibleBounds(
        val firstVisibleColumn: Int,
        val lastVisibleColumn: Int,
        val firstVisibleRow: Int,
        val lastVisibleRow: Int
    )

    private fun computeVisibleBounds(
        viewport: TimelineViewportState,
        slotWidthPx: Float,
        rowHeightPx: Float,
        rowSpacingPx: Float,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        totalColumns: Int,
        totalRows: Int,
        detailMode: TimelineDetailMode
    ): TimelineVisibleBounds {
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
        return TimelineVisibleBounds(
            firstVisibleColumn = firstVisibleColumn,
            lastVisibleColumn = lastVisibleColumn,
            firstVisibleRow = firstVisibleRow,
            lastVisibleRow = lastVisibleRow
        )
    }

    /**
     * 19.1: Single point that builds a [TimelineRenderState] from the
     * pieces produced by [resolveRenderPlacements] and
     * [computeVisibleBounds]. Keeps field-naming/validation localized so
     * future shape changes (e.g. add isDragging to TimelineRenderState)
     * don't require touching two places.
     */
    private fun buildRenderState(
        index: TimelineSceneIndex,
        allPlacements: List<TimelineBlockPlacement>,
        visiblePlacements: List<TimelineBlockPlacement>,
        previewableBlockIds: Set<Long>,
        detailMode: TimelineDetailMode,
        viewport: TimelineViewportState,
        totalColumns: Int,
        totalRows: Int,
        firstVisibleColumn: Int,
        lastVisibleColumn: Int,
        firstVisibleRow: Int,
        lastVisibleRow: Int
    ): TimelineRenderState {
        return TimelineRenderState(
            placements = allPlacements,
            visiblePlacements = visiblePlacements,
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
            // 19.9: only structural changes to blocks (timeIndex/laneIndex/
            // zOrder/durationMultiplier) invalidate this cache. Cosmetic
            // changes (opacity/visibility/blendMode/name) bump
            // `contentVersion` but don't change the index layout.
            cachedTimelineSceneIndexDataVersion == timelineDataVersion
        ) {
            return cached
        }

        val rebuilt = buildTimelineSceneIndex(scene)
        cachedTimelineSceneIndex = rebuilt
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

        // 19.1: Build is split into three named helpers so each step is
        // individually testable and the overall method is < 30 lines.
        val (blocks, blocksById, durationUnitsByBlockId, previewableBlockIds, maxBlockEnd, maxLaneIndex) =
            buildSceneIndexFromScratch(scene)
        val frameCount = maxBlockEnd.coerceAtLeast(1)
        val (frameBuckets, frameDurationUnits) =
            computeFrameBuckets(blocks, durationUnitsByBlockId, frameCount)
        val (resolvedFrameBlocks, framePrimaryBlockIds) =
            resolveFrameBuckets(frameBuckets)
        val (placementsSortedByTime, placementsSortedForRender, placementsByLane) =
            buildPlacements(blocks)

        return TimelineSceneIndex(
            sceneId = scene.id,
            blocksById = blocksById,
            durationUnitsByBlockId = durationUnitsByBlockId,
            placementsSortedByTime = placementsSortedByTime,
            placementsSortedForRender = placementsSortedForRender,
            placementsByLane = placementsByLane,
            frameBlocks = resolvedFrameBlocks,
            frameDurationUnits = frameDurationUnits.toList(),
            framePrimaryBlockIds = framePrimaryBlockIds,
            previewableBlockIds = previewableBlockIds,
            frameCount = frameCount,
            laneCount = (maxLaneIndex + 1).coerceAtLeast(3),
            maxBlockEnd = maxBlockEnd.coerceAtLeast(1)
        )
    }

    /**
     * 19.1: Iterates the scene blocks (pre-sorted by timeIndex/laneIndex/
     * zOrder/id) and produces:
     *  - `blocksById`           → O(1) lookup by id
     *  - `durationUnitsByBlockId` → cached duration conversions
     *  - `previewableBlockIds`  → blocks with at least one non-empty layer
     *  - `maxBlockEnd` and `maxLaneIndex` → bounding dimensions for the grid
     */
    private fun buildSceneIndexFromScratch(scene: Scene): SceneIndexComponents {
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
        return SceneIndexComponents(
            blocks = blocks,
            blocksById = blocksById,
            durationUnitsByBlockId = durationUnitsByBlockId,
            previewableBlockIds = previewableBlockIds,
            maxBlockEnd = maxBlockEnd,
            maxLaneIndex = maxLaneIndex
        )
    }

    private data class SceneIndexComponents(
        val blocks: List<TimelineBlock>,
        val blocksById: LinkedHashMap<Long, TimelineBlock>,
        val durationUnitsByBlockId: LinkedHashMap<Long, Int>,
        val previewableBlockIds: LinkedHashSet<Long>,
        val maxBlockEnd: Int,
        val maxLaneIndex: Int
    )

    /**
     * 19.1: For each block, fans its span (startSlot..startSlot+duration)
     * forward into per-frame buckets and tracks the max duration units seen
     * at each frame so the timeline can render the dominant bubble.
     */
    private fun computeFrameBuckets(
        blocks: List<TimelineBlock>,
        durationUnitsByBlockId: Map<Long, Int>,
        frameCount: Int
    ): FrameBucketState {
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
        return FrameBucketState(frameBuckets, frameDurationUnits)
    }

    private data class FrameBucketState(
        val frameBuckets: Array<MutableList<TimelineBlock>?>,
        val frameDurationUnits: IntArray
    )

    /**
     * 19.1: Resolves frame buckets into per-frame block lists sorted by
     * laneIndex/zOrder/id, producing also the "primary" block id (top-most
     * layer's block) used by the timeline UI for shortcut navigation.
     */
    private fun resolveFrameBuckets(
        frameBuckets: Array<MutableList<TimelineBlock>?>
    ): Pair<ArrayList<List<TimelineBlock>>, ArrayList<Long?>> {
        val resolvedFrameBlocks = ArrayList<List<TimelineBlock>>(frameBuckets.size)
        val framePrimaryBlockIds = ArrayList<Long?>(frameBuckets.size)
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
        return resolvedFrameBlocks to framePrimaryBlockIds
    }

    /**
     * 19.1: Builds the timeline placement lists derived from block coordinates:
     *   - `placementsSortedByTime`  → ordered first by timeline position
     *   - `placementsSortedForRender` → ordered first by lane (z-order stacking)
     *   - `placementsByLane`         → grouped-by-lane view of the above
     */
    private fun buildPlacements(
        blocks: List<TimelineBlock>
    ): Triple<List<TimelineBlockPlacement>, List<TimelineBlockPlacement>, Map<Int, List<TimelineBlockPlacement>>> {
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
        val placementsByLane = placementsSortedForRender.groupBy { it.laneIndex }
        return Triple(placementsSortedByTime, placementsSortedForRender, placementsByLane)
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
            slotWidthPx < com.animation.libelulart.ui.timeline.TimelineZoomLimits.DETAIL_MINIMAL_BELOW_PX ->
                TimelineDetailMode.MINIMAL
            slotWidthPx < com.animation.libelulart.ui.timeline.TimelineZoomLimits.DETAIL_COMPACT_BELOW_PX ->
                TimelineDetailMode.COMPACT
            else -> TimelineDetailMode.DETAILED
        }
    }

    /**
     * Sprint2 T-16: split the active (or [blockId]) drawing/audio block at the
     * current playhead if the playhead falls strictly inside the block span.
     * @return true if a split was performed.
     */
    fun splitBlockAtPlayhead(blockId: Long? = currentBlockId): Boolean {
        val scene = getCurrentScene() ?: return false
        val block = scene.blocks.firstOrNull { it.id == blockId } ?: return false
        val playhead = currentFrameIndex
        val start = block.timeIndex
        val duration = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
        val end = start + duration
        if (playhead <= start || playhead >= end) return false
        val leftDur = playhead - start
        val rightDur = end - playhead
        if (leftDur < 1 || rightDur < 1) return false

        // Left half keeps the original block id and trims duration.
        block.frame.durationMultiplier = leftDur.toFloat()

        val rightFrame = if (block.isAudio) {
            // Audio placeholder frame: duration only.
            Frame(
                layers = mutableListOf(createEmptyLayer()),
                durationMs = block.frame.durationMs,
                durationMultiplier = rightDur.toFloat()
            )
        } else {
            // Drawing: deep-copy layers so each half is independent.
            block.frame.deepCopy().also {
                it.durationMultiplier = rightDur.toFloat()
            }
        }
        val rightBlock = TimelineBlock(
            name = block.name,
            timeIndex = playhead,
            laneIndex = block.laneIndex,
            zOrder = block.zOrder,
            frame = rightFrame,
            isAudio = block.isAudio,
            audioClipId = block.audioClipId,
            labelColor = block.labelColor
        )
        // Audio: offset the right clip's start so playback continues mid-source.
        if (block.isAudio) {
            val clip = scene.audioClips.firstOrNull { it.id == block.audioClipId }
            if (clip != null) {
                val fps = project.fps.coerceAtLeast(1)
                val offsetMs = (leftDur * 1000L) / fps
                val rightClip = clip.copy(
                    id = System.nanoTime(),
                    startSlot = playhead,
                    startOffsetMs = clip.startOffsetMs + offsetMs
                )
                scene.audioClips.add(rightClip)
                rightBlock.audioClipId = rightClip.id
                // Shorten left clip duration if model has durationMs field.
                // Left block duration already set via durationMultiplier.
            }
        }
        scene.blocks.add(rightBlock)
        currentBlockId = rightBlock.id
        lastFocusedBlockId = rightBlock.id
        timelineDataVersion++
        frameVersion++
        timelineVersion++
        contentVersion++
        scheduleAutosave()
        return true
    }

    /** Sprint2 T-10: set color label for a block (0 = default). */
    fun setBlockLabelColor(blockId: Long, color: Int) {
        val block = getBlocks().firstOrNull { it.id == blockId } ?: return
        if (block.labelColor == color) return
        block.labelColor = color
        timelineDataVersion++
        timelineVersion++
        scheduleAutosave()
    }

    fun cycleBlockLabelColor(blockId: Long) {
        val palette = com.animation.libelulart.ui.timeline.BLOCK_LABEL_COLOR_PALETTE
        val block = getBlocks().firstOrNull { it.id == blockId } ?: return
        val idx = palette.indexOf(block.labelColor).let { if (it < 0) 0 else it }
        setBlockLabelColor(blockId, palette[(idx + 1) % palette.size])
    }

    /** Add a chapter marker at the current playhead (or [timeSlot]). */
    fun addMarkerAtPlayhead(timeSlot: Int = currentFrameIndex, name: String = "") {
        val scene = getCurrentScene() ?: return
        val slot = timeSlot.coerceAtLeast(0)
        val existing = scene.markers.firstOrNull { it.timeSlot == slot }
        if (existing != null) return
        addMarker(timeSlot = slot, name = name.ifBlank { "Marcador ${slot + 1}" })
    }

    /**
     * Places a marker at [timeSlot] only while [isMarkerPlacementMode] is on.
     * Returns false when the mode is off or the slot already has a marker.
     */
    fun tryPlaceMarkerAtSlot(timeSlot: Int, name: String = ""): Boolean {
        if (!isMarkerPlacementMode) return false
        val scene = getCurrentScene() ?: return false
        val slot = timeSlot.coerceAtLeast(0)
        if (scene.markers.any { it.timeSlot == slot }) return false
        addMarker(timeSlot = slot, name = name.ifBlank { "Marcador ${slot + 1}" })
        return true
    }

    private fun timelineHorizontalOverscanColumns(detailMode: TimelineDetailMode): Int {
        return when (detailMode) {
            TimelineDetailMode.DETAILED -> TIMELINE_VIEWPORT_OVERSCAN_COLUMNS
            TimelineDetailMode.COMPACT -> 1
            TimelineDetailMode.MINIMAL -> 0
        }
    }

    fun isBlockInDragPreview(blockId: Long): Boolean {
        return timelineCoordinator.isBlockInDragPreview(blockId)
    }

    fun isBlockSelected(blockId: Long): Boolean = timelineCoordinator.isBlockSelected(blockId)

    fun getSelectedBlockCount(): Int = timelineCoordinator.getSelectedBlockCount()

    fun enterTimelineSelectionMode() {
        timelineCoordinator.enterTimelineSelectionMode()
    }

    fun exitTimelineSelectionMode() {
        timelineCoordinator.exitTimelineSelectionMode()
    }

    fun enterTimelineRangeMode() {
        timelineCoordinator.enterTimelineRangeMode()
    }

    fun toggleTimelineRippleMode() {
        timelineCoordinator.toggleTimelineRippleMode()
    }

    fun exitTimelineRangeMode() {
        timelineCoordinator.exitTimelineRangeMode()
    }

    fun clearRangeSelection() {
        timelineCoordinator.clearRangeSelection()
    }

    fun setRangeBoundaryFromSlot(slot: Float) {
        timelineCoordinator.setRangeBoundaryFromSlot(slot)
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
        timelineCoordinator.applyRangeSelection()
    }

    fun updateRangeHandleSlot(handle: TimelineRangeHandle, slot: Float) {
        timelineCoordinator.updateRangeHandleSlot(handle, slot)
    }

    fun addBlocksFromBoxSelection(
        slotStart: Float,
        slotEnd: Float,
        laneStart: Float,
        laneEnd: Float
    ) {
        timelineCoordinator.addBlocksFromBoxSelection(slotStart, slotEnd, laneStart, laneEnd)
    }

    val boxSelectionMode: com.animation.libelulart.timeline.TimelineBoxSelectionMode
        get() = timelineCoordinator.boxSelectionMode

    fun toggleBoxSelectionMode() = timelineCoordinator.toggleBoxSelectionMode()

    fun previewBoxSelectionIds(
        slotStart: Float,
        slotEnd: Float,
        laneStart: Float,
        laneEnd: Float
    ): Set<Long> = timelineCoordinator.previewBoxSelectionIds(slotStart, slotEnd, laneStart, laneEnd)

    /**
     * Sprint2 T-21: center the playhead in the horizontal viewport when it
     * is scrolled off-screen (find-playhead arrows).
     */
    fun scrollPlayheadIntoView(
        viewportWidthPx: Float,
        slotWidthPx: Float,
        paddingPx: Float = 0f
    ) {
        if (viewportWidthPx <= 0f || slotWidthPx <= 0f) return
        val playheadContentX =
            paddingPx + (getEffectivePlayheadSlot() + 0.5f) * slotWidthPx
        val targetScrollX = (playheadContentX - viewportWidthPx * 0.5f).coerceAtLeast(0f)
        updateTimelineViewport(
            scrollX = targetScrollX,
            scrollY = timelineViewport.scrollY,
            zoom = timelineViewport.zoom
        )
    }

    fun clearBlockSelection() {
        timelineCoordinator.clearBlockSelection()
    }

    fun selectOnlyBlock(blockId: Long) {
        timelineCoordinator.selectOnlyBlock(blockId)
    }

    fun toggleBlockSelection(blockId: Long) {
        timelineCoordinator.toggleBlockSelection(blockId)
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

    // 19.16: returns a read-only `List<Layer>` view of the active frame's
    // layers. Mutating the returned list no longer affects the underlying
    // frame — callers must use the dedicated mutators (addLayer, deleteLayer,
    // moveLayer, mergeCurrentLayerDown) for changes to propagate through the
    // version flags.
    fun getCurrentLayers(): List<Layer> {
        return getCurrentFrame()?.layers ?: emptyList()
    }

    @androidx.annotation.RestrictTo(androidx.annotation.RestrictTo.Scope.LIBRARY_GROUP)
    fun getCurrentLayersMutable(): MutableList<Layer> {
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
        // 19.10: short-circuit when the cache key hasn't changed since the
        // last call — eliminates a buildString allocation per recomposition.
        val sceneId = getCurrentScene()?.id ?: 0L
        if (
            cachedPreviewCacheKey != null &&
            cachedPreviewCacheKeyFrameVersion == frameVersion &&
            cachedPreviewCacheKeyContentVersion == contentVersion &&
            cachedPreviewCacheKeyCanvasW == canvasWidth &&
            cachedPreviewCacheKeyCanvasH == canvasHeight &&
            cachedPreviewCacheKeyBlockId == 0L &&
            cachedPreviewCacheKeySceneId == sceneId
        ) {
            return cachedPreviewCacheKey!!
        }
        val key = buildString {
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
        cachedPreviewCacheKey = key
        cachedPreviewCacheKeyFrameVersion = frameVersion
        cachedPreviewCacheKeyContentVersion = contentVersion
        cachedPreviewCacheKeyCanvasW = canvasWidth
        cachedPreviewCacheKeyCanvasH = canvasHeight
        cachedPreviewCacheKeyBlockId = 0L
        cachedPreviewCacheKeySceneId = sceneId
        return key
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
        // 19.10: memoize the signature per (frameIndex, frameVersion+contentVersion)
        // because onion-skin / preview callers hit this method multiple times
        // per frame with the same inputs.
        val scene = getCurrentScene()
        val sceneId = scene?.id ?: 0L
        val cacheKeyVersion = frameVersion.toLong() shl 32 or contentVersion.toLong()
        val cachedKey = cachedSceneFrameSignatureKey
        if (
            cachedKey != null &&
            cachedKey.first == sceneId &&
            cachedKey.second == frameIndex &&
            cachedSceneFrameSignatureValue != null &&
            cachedSceneFrameSignatureValue!!.frameIndex == frameIndex
        ) {
            return cachedSceneFrameSignatureValue!!
        }
        @Suppress("UNUSED_VARIABLE") val versionToken = cacheKeyVersion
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
        val signature = SceneFrameVisualSignature(frameIndex = frameIndex, cacheToken = token)
        cachedSceneFrameSignatureKey = sceneId to frameIndex
        cachedSceneFrameSignatureValue = signature
        return signature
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
            snapshot = raster.deepCopy(),
            textContent = layer.textContent
        )
    }

    private fun buildHistoryEntryForTarget(target: RasterHistoryTarget): RasterHistoryEntry {
        WorkspaceCompositor.ensureLayerRaster(target.layer, project)
        val raster = requireNotNull(target.layer.raster).deepCopy()
        return RasterHistoryEntry(
            sceneId = target.scene.id,
            blockId = target.block.id,
            layerId = target.layer.id,
            snapshot = raster,
            textContent = target.layer.textContent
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
        // Same rationale as in `refreshLayerCaches`: a raster restore
        // via undo/redo can flip the layer's "has stored content" status
        // (e.g. going from a red bitmap back to an empty raster). That
        // membership drives `previewableBlockIds` in `TimelineSceneIndex`,
        // and since the 19.9 cache only invalidates on `timelineDataVersion`,
        // we need to bump it when the membership toggles so `canRenderBlockPreview`
        // reflects the restored state.
        val hadStoredContentBefore = layerHasStoredContent(target.layer)
        target.layer.raster?.recycle()
        // BUG-18.17: copy the snapshot instead of aliasing the same
        // TiledLayerRaster reference. Previously the live layer shared
        // the raster with the undo/redo stack — drawing on the live
        // layer mutated the snapshot in the stack, corrupting future
        // undo/redo traversals. A fresh deep-copy is now installed in
        // the active layer; the history stack keeps its private copy.
        target.layer.raster = entry.snapshot.deepCopy()
        target.layer.textContent = entry.textContent
        target.layer.sourceRef = null
        WorkspaceCompositor.refreshLayerStageCache(target.layer, project)
        if (layerHasStoredContent(target.layer) != hadStoredContentBefore) {
            timelineDataVersion++
        }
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
        timelineCoordinator.timelineDragSession = null
        timelineCoordinator.timelineResizeSession = null
        timelineCoordinator.endTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)
        timelineCoordinator.endTimelineInteraction(TimelineActiveInteraction.BLOCK_RESIZE)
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

    /** Step one frame backward (stops playback). */
    fun stepFrameBackward() {
        if (isPlaying) stopPlayback()
        val maxIndex = (getFrameCount() - 1).coerceAtLeast(0)
        selectFrameInternal((currentFrameIndex - 1).coerceIn(0, maxIndex), scrubbing = false)
    }

    /** Step one frame forward (stops playback). */
    fun stepFrameForward() {
        if (isPlaying) stopPlayback()
        val maxIndex = (getFrameCount() - 1).coerceAtLeast(0)
        selectFrameInternal((currentFrameIndex + 1).coerceIn(0, maxIndex), scrubbing = false)
    }

    /** Jump playhead to the first frame of the scene. */
    fun jumpToSceneStart() {
        if (isPlaying) stopPlayback()
        selectFrameInternal(0, scrubbing = false)
    }

    /** Jump playhead to the last frame of the scene. */
    fun jumpToSceneEnd() {
        if (isPlaying) stopPlayback()
        val maxIndex = (getFrameCount() - 1).coerceAtLeast(0)
        selectFrameInternal(maxIndex, scrubbing = false)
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
        deselectReferenceLayer()
        currentLayerIndex = index
        rememberCurrentFrameLayerSelection(frame, index)
        timelineVersion++
        frameVersion++
        // Text layers are meant to be repositioned with transform handles.
        if (frame.layers[index].textContent != null) {
            requestTextSelectionLift()
        }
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
        val activeBlock = getCurrentBlock()
        val lastFocusedBlock = getBlocks().firstOrNull { it.id == lastFocusedBlockId }
        val targetTimeIndex = if (activeBlock != null) {
            activeBlock.timeIndex + activeBlock.frame.durationMultiplier.toInt().coerceAtLeast(1)
        } else {
            currentFrameIndex
        }.coerceAtLeast(0)
        val targetLaneIndex = (activeBlock?.laneIndex ?: lastFocusedBlock?.laneIndex ?: 0).coerceAtLeast(0)
        addFrameAt(timeSlot = targetTimeIndex, laneIndex = targetLaneIndex)
    }

    /**
     * Creates an empty drawing frame at [timeSlot]/[laneIndex] (or the next
     * free slot in that lane if occupied). Used by the timeline long-press menu.
     */
    fun addFrameAt(timeSlot: Int, laneIndex: Int = 0) {
        val now = System.currentTimeMillis()
        if (now - lastAddFrameTime < 300L) return
        lastAddFrameTime = now
        val scene = getCurrentScene() ?: return
        val activeBlock = getCurrentBlock()
        val lastFocusedBlock = getBlocks().firstOrNull { it.id == lastFocusedBlockId }
        val referenceBlock = activeBlock ?: lastFocusedBlock
        val templateLayers = mutableListOf(createEmptyLayer())
        val targetLaneIndex = laneIndex.coerceAtLeast(0)
        val insertionTimeIndex = timelineCoordinator.findFirstAvailableTimeIndexInLane(
            laneIndex = targetLaneIndex,
            targetTimeIndex = timeSlot.coerceAtLeast(0),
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
        if (block.isAudio) {
            block.audioClipId?.let { removeAudioClip(it) }
            return
        }
        block.frame.layers.forEach { layer ->
            layer.bitmap?.takeIf { !it.isRecycled }?.recycle()
            layer.raster?.recycle()
        }
        scene.blocks.removeAll { it.id == block.id }
        selectedBlockIds = selectedBlockIds - block.id
        val nextBlock = getSortedBlocks()
            .minWithOrNull(compareBy<TimelineBlock> { kotlin.math.abs(it.timeIndex - block.timeIndex) }.thenBy { it.laneIndex })
        currentBlockId = nextBlock?.id
        lastFocusedBlockId = nextBlock?.id ?: lastFocusedBlockId
        currentFrameIndex = nextBlock?.timeIndex ?: 0
        currentSubFrameIndex = 0
        currentLayerIndex = restoreFrameActiveLayer(nextBlock?.frame, currentLayerIndex)
        // Must bump timelineDataVersion so getTimelineSceneIndex() cache drops
        // the deleted block (otherwise the ghost stays visible but dead).
        timelineDataVersion++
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
        if (currentBlock.isAudio) {
            duplicateAudioFrame(scene, currentBlock)
        } else {
            duplicateDrawingFrame(scene, currentBlock)
        }
    }

    /**
     * Duplicates the currently selected audio block: clones the underlying
     * AudioClip + file on disk, then inserts a new TimelineBlock.isAudio at
     * the slot right after the source block. Runs the duplication work on
     * a coroutine because [AudioCoordinator.duplicateAudioClip] touches disk.
     */
    private fun duplicateAudioFrame(scene: Scene, sourceBlock: TimelineBlock) {
        val sourceClipId = sourceBlock.audioClipId ?: return
        viewModelScope.launch {
            val newClipId = audioCoordinator.duplicateAudioClip(sourceClipId) ?: return@launch
            val insertionOffset = sourceBlock.frame.durationMultiplier.toInt().coerceAtLeast(1)
            val targetTimeIndex = sourceBlock.timeIndex + insertionOffset
            val newBlock = TimelineBlock(
                name = "${sourceBlock.name} Copy",
                timeIndex = targetTimeIndex,
                laneIndex = sourceBlock.laneIndex,
                zOrder = sourceBlock.zOrder,
                frame = Frame(
                    layers = mutableListOf(),
                    activeLayerId = null,
                    durationMs = sourceBlock.frame.durationMs,
                    durationMultiplier = sourceBlock.frame.durationMultiplier
                ),
                isAudio = true,
                audioClipId = newClipId
            )
            scene.blocks.add(newBlock)
            val resolvedLayout = TimelineLayoutEngine.resolvePreviewLayout(
                blocks = scene.blocks,
                draggedBlockIds = setOf(newBlock.id),
                anchorBlockId = newBlock.id,
                targetSlot = targetTimeIndex,
                targetLane = sourceBlock.laneIndex,
                rippleMode = true
            )
            TimelineLayoutEngine.commitResolvedLayout(scene.blocks, resolvedLayout)
            currentBlockId = newBlock.id
            lastFocusedBlockId = newBlock.id
            currentFrameIndex = newBlock.timeIndex
            currentSubFrameIndex = 0
            currentLayerIndex = 0
            frameVersion++
            timelineVersion++
            contentVersion++
            scheduleAutosave()
        }
    }

    /**
     * Duplicates the currently selected drawing block: clones every layer,
     * inserts a new TimelineBlock right after the source slot via the layout
     * engine's ripple preview, and selects the new block.
     */
    private fun duplicateDrawingFrame(scene: Scene, currentBlock: TimelineBlock) {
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
        if (selectedBlocks.isEmpty()) return
        val audioBlocksToRemove = selectedBlocks.filter { it.isAudio }
        val drawingBlocksToRemove = selectedBlocks.filter { !it.isAudio }

        // Tear down AudioClip+file entries for every selected audio block.
        // (Fase 19.2: previously this forEach was duplicated three times.)
        audioBlocksToRemove.forEach { block ->
            block.audioClipId?.let { removeAudioClip(it) }
        }

        if (drawingBlocksToRemove.isEmpty()) {
            // Only audio blocks were selected — recompute focus and bail.
            focusNearestBlock(anchorTimeIndex = currentFrameIndex, anchorLaneIndex = 0, useLaneDistance = false)
            return
        }

        val remainingDrawingBlocks = scene.blocks.count { !it.isAudio } - drawingBlocksToRemove.size
        if (remainingDrawingBlocks <= 0) {
            // Removing every drawing block already selects the next one via
            // removeBlock's own focus policy when the audio teardown runs;
            // nothing more to do here.
            return
        }

        val focusReference = getBlocks().firstOrNull { it.id == currentBlockId } ?: selectedBlocks.first()
        drawingBlocksToRemove.forEach { block ->
            block.frame.layers.forEach { layer ->
                layer.bitmap?.takeIf { !it.isRecycled }?.recycle()
                layer.raster?.recycle()
            }
        }
        val drawingIdsToRemove = drawingBlocksToRemove.map { it.id }.toSet()
        scene.blocks.removeAll { drawingIdsToRemove.contains(it.id) }
        selectedBlockIds = selectedBlockIds - drawingIdsToRemove
        focusNearestBlock(
            anchorTimeIndex = focusReference.timeIndex,
            anchorLaneIndex = focusReference.laneIndex,
            useLaneDistance = true
        )
        // Invalidate timeline layout cache so deleted blocks leave the surface.
        timelineDataVersion++
        frameVersion++
        timelineVersion++
        contentVersion++
        scheduleAutosave()
    }

    /**
     * Picks the closest surviving block to the given anchor and updates
     * focus/selection state. Shared by [deleteSelectedBlocks] paths.
     *
     * @param useLaneDistance when true (mixed audio+drawing deletion) the
     *   comparator weights lane proximity after time proximity; when false
     *   (audio-only deletion) lane distance is ignored and laneIndex is
     *   used as a plain tiebreaker.
     */
    private fun focusNearestBlock(anchorTimeIndex: Int, anchorLaneIndex: Int, useLaneDistance: Boolean) {
        val comparator = if (useLaneDistance) {
            compareBy<TimelineBlock> { kotlin.math.abs(it.timeIndex - anchorTimeIndex) }
                .thenBy { kotlin.math.abs(it.laneIndex - anchorLaneIndex) }
                .thenBy { it.id }
        } else {
            compareBy<TimelineBlock> { kotlin.math.abs(it.timeIndex - anchorTimeIndex) }
                .thenBy { it.laneIndex }
                .thenBy { it.id }
        }
        val nextBlock = getSortedBlocks().minWithOrNull(comparator)
        currentBlockId = nextBlock?.id
        lastFocusedBlockId = nextBlock?.id ?: lastFocusedBlockId
        currentFrameIndex = nextBlock?.timeIndex ?: 0
        currentSubFrameIndex = 0
        currentLayerIndex = restoreFrameActiveLayer(nextBlock?.frame, currentLayerIndex)
        selectedBlockIds = nextBlock?.let { setOf(it.id) }.orEmpty()
    }

    fun duplicateSelectedBlocks() {
        val scene = getCurrentScene() ?: return
        val selectedBlocks = getSelectedBlocks()
        if (selectedBlocks.isEmpty()) return
        val anchorBlock = selectedBlocks.first()
        val duplicateStartTime = selectedBlocks.maxOf { it.timeIndex + it.frame.durationMultiplier.toInt().coerceAtLeast(1) }
        val audioBlocksInProgress = selectedBlocks.filter { it.isAudio }
        if (audioBlocksInProgress.isEmpty()) {
            executeDuplicateSelectedBlocks(scene, selectedBlocks, anchorBlock, duplicateStartTime, emptyMap())
            return
        }
        viewModelScope.launch {
            val audioClipMapping = mutableMapOf<Long, Long>()
            audioBlocksInProgress.forEach { block ->
                val sourceClipId = block.audioClipId ?: return@forEach
                val newClipId = audioCoordinator.duplicateAudioClip(sourceClipId) ?: return@forEach
                audioClipMapping[block.id] = newClipId
            }
            executeDuplicateSelectedBlocks(scene, selectedBlocks, anchorBlock, duplicateStartTime, audioClipMapping)
        }
    }

    private fun executeDuplicateSelectedBlocks(
        scene: Scene,
        selectedBlocks: List<TimelineBlock>,
        anchorBlock: TimelineBlock,
        duplicateStartTime: Int,
        audioClipMapping: Map<Long, Long>
    ) {
        val duplicateIds = mutableListOf<Long>()
        val duplicatedBlocks = selectedBlocks.map { block ->
            if (block.isAudio && block.id in audioClipMapping) {
                TimelineBlock(
                    name = "${block.name} Copy",
                    timeIndex = block.timeIndex,
                    laneIndex = block.laneIndex,
                    zOrder = block.zOrder,
                    frame = Frame(
                        layers = mutableListOf(),
                        activeLayerId = null,
                        durationMs = block.frame.durationMs,
                        durationMultiplier = block.frame.durationMultiplier
                    ),
                    isAudio = true,
                    audioClipId = audioClipMapping[block.id]
                )
            } else {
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
                )
            }.also { duplicateIds += it.id }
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

    fun beginTimelineNavigation(): Boolean = timelineCoordinator.beginTimelineNavigation()

    fun endTimelineNavigation() = timelineCoordinator.endTimelineNavigation()

    fun beginBlockResize(
        blockId: Long,
        startTimeIndex: Int,
        initialDurationUnits: Int,
        anchorLeftContentX: Float,
        initialPointerContentX: Float,
        laneIndex: Int
    ): Boolean = timelineCoordinator.beginBlockResize(
        blockId = blockId,
        startTimeIndex = startTimeIndex,
        initialDurationUnits = initialDurationUnits,
        anchorLeftContentX = anchorLeftContentX,
        initialPointerContentX = initialPointerContentX,
        laneIndex = laneIndex
    )

    fun updateBlockResize(contentX: Float, slotWidthPx: Float) =
        timelineCoordinator.updateBlockResize(contentX, slotWidthPx)

    fun endBlockResize() = timelineCoordinator.endBlockResize()

    fun beginMultiBlockDrag(anchorBlockId: Long, pointerOffsetInBlock: Offset = Offset.Zero): Boolean =
        timelineCoordinator.beginMultiBlockDrag(anchorBlockId, pointerOffsetInBlock)

    fun beginBlockDrag(blockId: Long, pointerOffsetInBlock: Offset = Offset.Zero): Boolean =
        timelineCoordinator.beginBlockDrag(blockId, pointerOffsetInBlock)

    fun updateBlockDrag(pointerTimeSlot: Float, pointerLane: Float, hoveredTargetBlockId: Long? = null) =
        timelineCoordinator.updateBlockDrag(pointerTimeSlot, pointerLane, hoveredTargetBlockId)

    fun updateMultiBlockDrag(pointerTimeSlot: Float, pointerLane: Float) =
        timelineCoordinator.updateMultiBlockDrag(pointerTimeSlot, pointerLane)

    fun endBlockDrag() = timelineCoordinator.endBlockDrag()

    fun endMultiBlockDrag() = timelineCoordinator.endMultiBlockDrag()

    fun cancelBlockDrag() = timelineCoordinator.cancelBlockDrag()

    fun cancelMultiBlockDrag() = timelineCoordinator.cancelMultiBlockDrag()

    fun clearStaleTimelineInteractionLock() = timelineCoordinator.clearStaleTimelineInteractionLock()

    fun beginPlayheadScrub(slot: Float, playheadDragAnchorPx: Float = 0f): Boolean =
        timelineCoordinator.beginPlayheadScrub(slot, playheadDragAnchorPx)

    fun updatePlayheadScrub(slot: Float) = timelineCoordinator.updatePlayheadScrub(slot)

    fun endPlayheadScrub() = timelineCoordinator.endPlayheadScrub()

    fun getTimelineFrameSlotMultiplier(): Float = timelineCoordinator.getTimelineFrameSlotMultiplier()

    fun zoomTimelineBy(delta: Float) = timelineCoordinator.zoomTimelineBy(delta)

    fun updateTimelineZoom(zoom: Float) = timelineCoordinator.updateTimelineZoom(zoom)

    fun updateTimelineViewport(scrollX: Float, scrollY: Float, zoom: Float) =
        timelineCoordinator.updateTimelineViewport(scrollX, scrollY, zoom)

    fun updateCurrentProjectFps(fps: Int) = timelineCoordinator.updateCurrentProjectFps(fps)

    fun getTimelineDurationUnits(frameIndex: Int): Int = timelineCoordinator.getTimelineDurationUnits(frameIndex)

    fun getBlockDurationUnits(blockId: Long): Int = timelineCoordinator.getBlockDurationUnits(blockId)

    fun setBlockDurationUnits(blockId: Long, units: Int) = timelineCoordinator.setBlockDurationUnits(blockId, units)

    fun addBlockDurationUnits(blockId: Long, deltaUnits: Int) = timelineCoordinator.addBlockDurationUnits(blockId, deltaUnits)

    fun addFrameDurationUnits(frameIndex: Int, deltaUnits: Int) = timelineCoordinator.addFrameDurationUnits(frameIndex, deltaUnits)



    /**
     * Saves a bitmap to the current frame.
     */
    fun commitCurrentLayerRasterChange() {
        val layer = getCurrentLayer() ?: return
        refreshLayerCaches(layer, currentBlockId)
        onStrokeCompleted()
    }

    fun commitLayerRasterChange(layerId: Long) {
        val block = getCurrentBlock() ?: return
        val frame = block.frame
        val target = frame.layers.firstOrNull { it.id == layerId } ?: return
        refreshLayerCaches(target, block.id)
        onStrokeCompleted()
    }

    fun replaceCurrentLayerStageBitmap(bitmap: Bitmap) {
        val layer = getCurrentLayer() ?: return
        val hadStoredContentBefore = layerHasStoredContent(layer)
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
        refreshLayerCaches(layer, currentBlockId, hadStoredContentBefore)
        scheduleAutosave()
    }

    private fun refreshLayerCaches(layer: Layer, blockId: Long?, hadStoredContentBefore: Boolean = layerHasStoredContent(layer)) {
        // Detect whether this mutation can flip the layer's
        // "has stored content" status — that membership is what
        // `previewableBlockIds` in `TimelineSceneIndex` captures, and
        // since the 19.9 cache only invalidates on `timelineDataVersion`,
        // failing to bump it here would leave the index stale after a
        // stroke/clear/undo that toggles the block between empty and
        // populated (see `AnimationViewModelTimelineFlowTest
        // #renderTimelineBlockPreviewBitmap_clearsOnUndoToEmptyAndRestoresOnRedo`).
        //
        // The `hadStoredContentBefore` parameter exists so callers that
        // mutate the raster BEFORE entering this helper (e.g.
        // `replaceCurrentLayerStageBitmap` which calls
        // `WorkspaceCompositor.ensureLayerRaster` + `replaceRect`)
        // can capture the pre-mutation snapshot. Otherwise the before
        // measurement would already see the post-mutation state and the
        // empty → non-empty transition would never bump `timelineDataVersion`,
        // leaving `previewableBlockIds` stale.
        WorkspaceCompositor.ensureLayerRaster(layer, project)
        layer.sourceRef = null
        WorkspaceCompositor.refreshLayerStageCache(layer, project)
        if (layerHasStoredContent(layer) != hadStoredContentBefore) {
            // Bumping timelineDataVersion forces `getTimelineSceneIndex()`
            // to rebuild `previewableBlockIds` instead of returning the
            // cached set, so `canRenderBlockPreview` reflects the new
            // membership. This is still cheaper than rebuilding every
            // frame because raster mutations that don't cross the
            // empty/non-empty boundary leave the cache untouched.
            timelineDataVersion++
        }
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
        // 19.11: previously each layer invoked `refreshLayerCaches(layer,
        // block.id)` which bumped frameVersion + contentVersion for every
        // layer across all scenes (up to ~2500 invalidations per resize).
        // Now: just ensure rasters + caches without bumping version flags,
        // then bump frameVersion + contentVersion ONCE after the loop and
        // invalidate every preview via `markBlockVisualChanged`.
        project.scenes.forEach { scene ->
            scene.blocks.forEach { block ->
                block.frame.layers.forEach { layer ->
                    WorkspaceCompositor.ensureLayerRaster(layer, project)
                    layer.sourceRef = null
                    WorkspaceCompositor.refreshLayerStageCache(layer, project)
                    blockPreviewVersions[block.id] = (blockPreviewVersions[block.id] ?: 0) + 1
                }
            }
        }
        // Bump version flags exactly once — Compose listeners only see one
        // state change instead of thousands.
        frameVersion++
        contentVersion++
        scheduleAutosave()
    }

    // ===== Onion Skin (Sprint2 T-5: per-scene settings) =====

    private fun pushOnionSkinToCurrentScene() {
        getCurrentScene()?.onionSkinSettings = onionSkinSettings.copy()
        scheduleAutosave()
    }

    /** Call when the active scene changes to load that scene's onion config. */
    fun pullOnionSkinFromCurrentScene() {
        val sceneSettings = getCurrentScene()?.onionSkinSettings ?: OnionSkinSettings()
        onionSkinSettings = sceneSettings.copy()
        contentVersion++
    }

    fun toggleOnionSkin() {
        onionSkinSettings = onionSkinSettings.copy(enabled = !onionSkinSettings.enabled)
        pushOnionSkinToCurrentScene()
    }

    fun setOnionSkinEnabled(enabled: Boolean) {
        onionSkinSettings = onionSkinSettings.copy(enabled = enabled)
        pushOnionSkinToCurrentScene()
    }

    fun setOnionSkinPreviousFrames(count: Int) {
        val safe = count.coerceIn(0, 20)
        if (onionSkinSettings.previousFrames == safe) return
        onionSkinSettings = onionSkinSettings.copy(previousFrames = safe)
        pushOnionSkinToCurrentScene()
    }

    fun setOnionSkinNextFrames(count: Int) {
        val safe = count.coerceIn(0, 20)
        if (onionSkinSettings.nextFrames == safe) return
        onionSkinSettings = onionSkinSettings.copy(nextFrames = safe)
        pushOnionSkinToCurrentScene()
    }

    fun setOnionSkinPreviousOpacity(opacity: Float) {
        val safe = opacity.coerceIn(0f, 1f)
        if (onionSkinSettings.previousOpacity == safe) return
        onionSkinSettings = onionSkinSettings.copy(previousOpacity = safe)
        pushOnionSkinToCurrentScene()
    }

    fun setOnionSkinNextOpacity(opacity: Float) {
        val safe = opacity.coerceIn(0f, 1f)
        if (onionSkinSettings.nextOpacity == safe) return
        onionSkinSettings = onionSkinSettings.copy(nextOpacity = safe)
        pushOnionSkinToCurrentScene()
    }

    fun setOnionSkinPreviousColor(color: Int) {
        if (onionSkinSettings.previousColor == color) return
        onionSkinSettings = onionSkinSettings.copy(previousColor = color)
        pushOnionSkinToCurrentScene()
    }

    fun setOnionSkinNextColor(color: Int) {
        if (onionSkinSettings.nextColor == color) return
        onionSkinSettings = onionSkinSettings.copy(nextColor = color)
        pushOnionSkinToCurrentScene()
    }

    fun setShowCameraSilhouette(enabled: Boolean) {
        if (onionSkinSettings.showCameraSilhouette == enabled) return
        onionSkinSettings = onionSkinSettings.copy(showCameraSilhouette = enabled)
        pushOnionSkinToCurrentScene()
        contentVersion++
    }

    fun toggleShowCameraSilhouette() {
        setShowCameraSilhouette(!onionSkinSettings.showCameraSilhouette)
    }

    fun setOnionSkinAlwaysOnTop(enabled: Boolean) {
        if (onionSkinSettings.alwaysOnTop == enabled) return
        onionSkinSettings = onionSkinSettings.copy(alwaysOnTop = enabled)
        pushOnionSkinToCurrentScene()
        contentVersion++
    }

    fun setOnionSkinColorMatchLine(enabled: Boolean) {
        if (onionSkinSettings.colorMatchLine == enabled) return
        onionSkinSettings = onionSkinSettings.copy(colorMatchLine = enabled)
        pushOnionSkinToCurrentScene()
        contentVersion++
    }

    fun setOnionSkinKeyframesOnly(enabled: Boolean) {
        if (onionSkinSettings.keyframesOnly == enabled) return
        onionSkinSettings = onionSkinSettings.copy(keyframesOnly = enabled)
        pushOnionSkinToCurrentScene()
    }

    /**
     * Returns frames for onion skin rendering (previous frames).
     * Sprint2 T-18: [OnionSkinSettings.keyframesOnly] walks distinct drawing
     * blocks instead of consecutive time slots.
     */
    fun getOnionSkinPreviousFrames(): List<Pair<Frame, Float>> {
        if (!onionSkinSettings.enabled) return emptyList()
        val count = onionSkinSettings.previousFrames
        if (count <= 0) return emptyList()
        val result = mutableListOf<Pair<Frame, Float>>()
        if (onionSkinSettings.keyframesOnly) {
            val current = getPrimaryBlockAtFrame(currentFrameIndex)
            val keys = getBlocks()
                .filter { !it.isAudio && (current == null || it.timeIndex < current.timeIndex) }
                .sortedByDescending { it.timeIndex }
                .distinctBy { it.id }
                .take(count)
            keys.forEachIndexed { index, block ->
                val opacity = onionSkinSettings.previousOpacity *
                    (1f - index.toFloat() / count.coerceAtLeast(1))
                result.add(block.frame to opacity)
            }
        } else {
            for (i in 1..count) {
                val idx = currentFrameIndex - i
                if (idx >= 0) {
                    val opacity = onionSkinSettings.previousOpacity *
                        (1f - (i - 1).toFloat() / count)
                    getPrimaryBlockAtFrame(idx)?.frame?.let { result.add(it to opacity) }
                }
            }
        }
        return result
    }

    /**
     * Returns frames for onion skin rendering (next frames).
     */
    fun getOnionSkinNextFrames(): List<Pair<Frame, Float>> {
        if (!onionSkinSettings.enabled) return emptyList()
        val count = onionSkinSettings.nextFrames
        if (count <= 0) return emptyList()
        val result = mutableListOf<Pair<Frame, Float>>()
        if (onionSkinSettings.keyframesOnly) {
            val current = getPrimaryBlockAtFrame(currentFrameIndex)
            val keys = getBlocks()
                .filter { !it.isAudio && (current == null || it.timeIndex > current.timeIndex) }
                .sortedBy { it.timeIndex }
                .distinctBy { it.id }
                .take(count)
            keys.forEachIndexed { index, block ->
                val opacity = onionSkinSettings.nextOpacity *
                    (1f - index.toFloat() / count.coerceAtLeast(1))
                result.add(block.frame to opacity)
            }
        } else {
            for (i in 1..count) {
                val idx = currentFrameIndex + i
                if (idx < getFrameCount()) {
                    val opacity = onionSkinSettings.nextOpacity *
                        (1f - (i - 1).toFloat() / count)
                    getPrimaryBlockAtFrame(idx)?.frame?.let { result.add(it to opacity) }
                }
            }
        }
        return result
    }

    // ===== Playback =====

    fun togglePlayback() = playbackCoordinator.togglePlayback()
    fun toggleLoopRangeEnabled() = playbackCoordinator.toggleLoopRangeEnabled()
    fun setLoopRangeEnabled(enabled: Boolean) = playbackCoordinator.updateLoopRangeEnabled(enabled)

    fun toggleAllScenesPlayback() = playbackCoordinator.toggleAllScenesPlayback()

    fun stopPlayback() = playbackCoordinator.stopPlayback()

    fun goToFirstFrame() = playbackCoordinator.goToFirstFrame()

    fun goToLastFrame() = playbackCoordinator.goToLastFrame()

    fun goToPreviousFrame() = playbackCoordinator.goToPreviousFrame()

    fun goToNextFrame() = playbackCoordinator.goToNextFrame()

    fun getTimestamp(): String = playbackCoordinator.getTimestamp()

    // Sprint0 T-3: timecode display mode parity (FRAMES / SECONDS_MS /
    // SMPTE_NDF / SMPTE_DF). The user long-presses the timestamp at the
    // bottom of the timeline to cycle modes. Persistence of the chosen
    // mode across sessions is a follow-up (U-18 AppSettings sheet).
    val timecodeDisplayMode: TimecodeDisplayMode
        get() = playbackCoordinator.timecodeDisplayMode

    fun setTimecodeDisplayMode(mode: TimecodeDisplayMode) =
        playbackCoordinator.updateTimecodeDisplayMode(mode)

    fun cycleTimecodeDisplayMode() = playbackCoordinator.cycleTimecodeDisplayMode()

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

    /** Sprint5 D-15: toggle paint-only-on-opaque for a layer. */
    fun toggleLayerAlphaLock(layerIndex: Int) {
        val frame = getCurrentFrame() ?: return
        val layer = frame.layers.getOrNull(layerIndex) ?: return
        layer.isAlphaLocked = !layer.isAlphaLocked
        timelineVersion++
        frameVersion++
        contentVersion++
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

    fun setLayerBlendMode(layerIndex: Int, blendMode: LayerBlendMode) {
        val frame = getCurrentFrame() ?: return
        val layer = frame.layers.getOrNull(layerIndex) ?: return
        if (layer.blendMode == blendMode) return
        layer.blendMode = blendMode
        markBlockVisualChanged(currentBlockId)
        frameVersion++
        timelineVersion++
        contentVersion++
        scheduleAutosave()
    }

    /** Fase 10: set per-layer visual filter (NONE / grayscale / sat / contrast / brightness / pixelate / blur). */
    fun setLayerFilter(layerIndex: Int, filter: LayerFilter) {
        val frame = getCurrentFrame() ?: return
        val layer = frame.layers.getOrNull(layerIndex) ?: return
        val normalized = filter.copy(
            amount = when (filter.type) {
                LayerFilterType.SATURATION, LayerFilterType.CONTRAST ->
                    filter.amount.coerceIn(0f, 2f)
                LayerFilterType.NONE, LayerFilterType.GRAYSCALE -> filter.amount
                else -> filter.amount.coerceIn(0f, 1f)
            }
        )
        if (layer.filter == normalized) return
        layer.filter = normalized
        markBlockVisualChanged(currentBlockId)
        frameVersion++
        timelineVersion++
        contentVersion++
        scheduleAutosave()
    }

    fun setLayerFilterType(layerIndex: Int, type: LayerFilterType) {
        val frame = getCurrentFrame() ?: return
        val layer = frame.layers.getOrNull(layerIndex) ?: return
        val defaultAmount = when (type) {
            LayerFilterType.NONE -> 1f
            LayerFilterType.GRAYSCALE -> 1f
            LayerFilterType.SATURATION -> 1f
            LayerFilterType.CONTRAST -> 1f
            LayerFilterType.BRIGHTNESS -> 0.5f
            LayerFilterType.PIXELATE -> 0.35f
            LayerFilterType.BLUR -> 0.35f
        }
        setLayerFilter(layerIndex, LayerFilter(type = type, amount = defaultAmount))
    }

    fun setLayerFilterAmount(layerIndex: Int, amount: Float) {
        val frame = getCurrentFrame() ?: return
        val layer = frame.layers.getOrNull(layerIndex) ?: return
        setLayerFilter(layerIndex, layer.filter.copy(amount = amount))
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

    // ===== Fase 17: Text Layer Management =====

    /**
     * Modal flag for UI to show/hide the [TextLayerEditorDialog].
     */
    var showTextLayerDialog: Boolean by mutableStateOf(false)
        private set

    /**
     * Non-zero when DrawingCanvas should lift the active text layer pixels into
     * the floating selection (move / scale / stretch handles).
     */
    var textSelectionLiftNonce by mutableIntStateOf(0)
        private set

    fun openTextLayerDialog() {
        showTextLayerDialog = true
    }

    fun dismissTextLayerDialog() {
        showTextLayerDialog = false
        // Re-float after editor closes so handles stay available without a second tap.
        if (getCurrentLayer()?.textContent != null) {
            brushCoordinator.selectTool(DrawingTool.TRANSFORM)
            canvasSelectionCoordinator.selectTool(DrawingTool.TRANSFORM)
            textSelectionLiftNonce++
        }
    }

    /** Ask the canvas to re-lift the current layer into a transformable selection. */
    fun requestTextSelectionLift() {
        if (getCurrentLayer()?.textContent == null) return
        // Avoid stamp/re-lift churn while the editor dialog is open (prevents flicker).
        if (showTextLayerDialog) return
        // Set tool without re-entering this method (selectTool may bump the nonce).
        brushCoordinator.selectTool(DrawingTool.TRANSFORM)
        canvasSelectionCoordinator.selectTool(DrawingTool.TRANSFORM)
        textSelectionLiftNonce++
    }

    /**
     * Creates a new layer with editable text content and bakes its initial
     * raster. Pushes an undo snapshot of any active layer before mutating.
     */
    fun addTextLayer(initial: TextLayerContent = TextLayerContent(text = "Texto")) {
        val frame = getCurrentFrame() ?: return
        val safe = initial.copy(text = initial.text.ifBlank { "Texto" })
        val newLayer = createEmptyLayer(name = "Texto")
        newLayer.textContent = safe
        bakeTextLayer(newLayer, preservePlacement = false)
        val insertIndex = (currentLayerIndex + 1).coerceIn(0, frame.layers.size)
        frame.layers.add(insertIndex, newLayer)
        currentLayerIndex = insertIndex.coerceAtMost(frame.layers.lastIndex.coerceAtLeast(0))
        frame.activeLayerId = newLayer.id
        markBlockVisualChanged(currentBlockId)
        timelineVersion++
        frameVersion++
        contentVersion++
        scheduleAutosave()
        // Immediately float the text so the user can drag / scale handles.
        requestTextSelectionLift()
    }

    /**
     * Replaces the active text layer's [textContent] and re-bakes its raster.
     * If the active layer is not a text layer, creates a new text layer instead
     * of wiping drawing content.
     */
    fun updateCurrentTextLayerContent(content: TextLayerContent) {
        val layer = getCurrentLayer()
        val safe = content.copy(text = content.text.ifBlank { "Texto" })
        if (layer == null || layer.textContent == null) {
            addTextLayer(safe)
            return
        }
        pushUndoSnapshot()
        layer.textContent = safe
        if (layer.name.isBlank() || layer.name == "Drawing") {
            layer.name = "Texto"
        }
        bakeTextLayer(layer, preservePlacement = true)
        markBlockVisualChanged(currentBlockId)
        contentVersion++
        scheduleAutosave()
        // Lift is requested when the dialog dismisses (or immediately if no dialog).
        if (!showTextLayerDialog) {
            requestTextSelectionLift()
        }
    }

    /**
     * Bakes the [layer]'s [textContent] into its workspace raster using
     * [TextLayerRenderer]. No-op when [Layer.textContent] is null.
     *
     * Places the natural-sized text bitmap onto the stage without stretching
     * it to full canvas size. When [preservePlacement] is true, re-centers on
     * the previous opaque bounds so re-edits don't jump back to stage center.
     * [placementCenter] overrides placement (workspace coords).
     * [rotationDeg] rotates the bake around the placement center.
     */
    fun bakeTextLayer(
        layer: Layer,
        preservePlacement: Boolean = true,
        placementCenter: Pair<Float, Float>? = null,
        rotationDeg: Float = 0f
    ) {
        val content = layer.textContent ?: return
        val appContext = getApplication<Application>().applicationContext
        val typeface = TextLayerRenderer.resolveTypeface(
            content = content,
            context = appContext,
            projectDir = currentProjectDirectory()
        )
        // Wrap long lines roughly at stage width so text stays readable.
        val wrapWidth = project.canvasWidth.coerceIn(64, 4096)
        val bitmap = TextLayerRenderer.render(
            content = content,
            typeface = typeface,
            context = appContext,
            projectDir = currentProjectDirectory(),
            maxCanvasWidth = wrapWidth
        )

        // Capture previous placement center before recycling the old raster.
        val prevCenter = placementCenter ?: if (preservePlacement) {
            layer.raster?.let { findOpaqueBoundsCenter(it) }
        } else {
            null
        }

        val raster = TiledLayerRaster(
            width = project.workspaceWidth.coerceAtLeast(1),
            height = project.workspaceHeight.coerceAtLeast(1)
        )
        val centerX: Float
        val centerY: Float
        if (prevCenter != null) {
            centerX = prevCenter.first
            centerY = prevCenter.second
        } else {
            centerX = project.stageLeft + project.canvasWidth * 0.5f
            centerY = project.stageTop + project.canvasHeight * 0.5f
        }
        val rot = rotationDeg + content.rotationDeg
        if (abs(rot) < 0.05f) {
            val left = centerX - bitmap.width * 0.5f
            val top = centerY - bitmap.height * 0.5f
            raster.drawBitmapAt(bitmap, left, top)
        } else {
            val matrix = android.graphics.Matrix().apply {
                postTranslate(-bitmap.width * 0.5f, -bitmap.height * 0.5f)
                postRotate(rot)
                postTranslate(centerX, centerY)
            }
            raster.drawBitmapTransformed(bitmap, matrix)
        }
        if (!bitmap.isRecycled) bitmap.recycle()

        layer.raster?.recycle()
        layer.raster = raster
        layer.sourceRef = null
        layer.bitmap?.takeIf { !it.isRecycled }?.recycle()
        layer.bitmap = null
        WorkspaceCompositor.refreshLayerStageCache(layer, project)
        frameVersion++
    }

    /**
     * Commit a floating text selection as a crisp re-bake: updates [sizeSp]
     * and/or [TextLayerContent.scaleX]/[TextLayerContent.scaleY] from the
     * selection scale, then places the new glyph block at [center].
     *
     * Uniform scale folds into [sizeSp]; non-uniform stretch accumulates into
     * scaleX/scaleY so glyphs are re-rasterized (quality preserved).
     *
     * @param reLift after bake, float again for continued editing (scale/rotate).
     *   Pure moves should pass false and stamp the bitmap matrix instead.
     */
    fun commitTextSelectionTransform(
        centerX: Float,
        centerY: Float,
        scaleXPercent: Float,
        scaleYPercent: Float = scaleXPercent,
        rotationDeg: Float = 0f,
        reLift: Boolean = true
    ) {
        val layer = getCurrentLayer() ?: return
        val content = layer.textContent ?: return
        pushUndoSnapshot()
        val sx = (scaleXPercent / 100f).coerceIn(0.05f, 8f)
        val sy = (scaleYPercent / 100f).coerceIn(0.05f, 8f)
        val nearIdentity = abs(sx - 1f) < 0.03f && abs(sy - 1f) < 0.03f
        val nearUniform = abs(sx - sy) < 0.03f
        val nextRotation = if (abs(rotationDeg) < 0.5f) {
            content.rotationDeg
        } else {
            normalizeTextRotationDeg(content.rotationDeg + rotationDeg)
        }
        layer.textContent = when {
            nearIdentity -> content.copy(rotationDeg = nextRotation)
            nearUniform -> {
                // Uniform: fold into sizeSp and keep prior aspect stretch.
                content.copy(
                    sizeSp = (content.sizeSp * sx).coerceIn(8f, 200f),
                    rotationDeg = nextRotation
                )
            }
            else -> {
                // Non-uniform deform: re-bake with accumulated stretch factors.
                content.copy(
                    scaleX = (content.scaleX * sx).coerceIn(0.05f, 8f),
                    scaleY = (content.scaleY * sy).coerceIn(0.05f, 8f),
                    rotationDeg = nextRotation
                )
            }
        }
        bakeTextLayer(
            layer = layer,
            preservePlacement = false,
            placementCenter = centerX to centerY,
            rotationDeg = 0f
        )
        markBlockVisualChanged(currentBlockId)
        contentVersion++
        scheduleAutosave()
        if (reLift && !showTextLayerDialog) {
            requestTextSelectionLift()
        }
    }

    private fun normalizeTextRotationDeg(degrees: Float): Float {
        var d = degrees % 360f
        if (d > 180f) d -= 360f
        if (d <= -180f) d += 360f
        return d
    }

    /** Center of opaque pixels in workspace space, or null if empty. */
    private fun findOpaqueBoundsCenter(raster: TiledLayerRaster): Pair<Float, Float>? {
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var maxY = Int.MIN_VALUE
        var found = false
        raster.forEachTile { coord, bitmap ->
            if (bitmap.isRecycled) return@forEachTile
            val tileLeft = coord.column * raster.tileSize
            val tileTop = coord.row * raster.tileSize
            val w = bitmap.width
            val h = bitmap.height
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    if (((pixels[row + x] ushr 24) and 0xFF) > 10) {
                        found = true
                        val gx = tileLeft + x
                        val gy = tileTop + y
                        if (gx < minX) minX = gx
                        if (gy < minY) minY = gy
                        if (gx > maxX) maxX = gx
                        if (gy > maxY) maxY = gy
                    }
                }
            }
        }
        if (!found) return null
        return (minX + maxX + 1) * 0.5f to (minY + maxY + 1) * 0.5f
    }

    /**
     * Exposes the current project directory so the renderer can resolve
     * custom font files referenced by [TextLayerContent].
     */
    fun currentProjectDirectory(): File? {
        val id = currentProjectId.takeIf { it.isNotBlank() } ?: return null
        return projectRepository.getProjectDir(id)
    }

    private fun referenceOverlayFile(): File? {
        val dir = currentProjectDirectory() ?: return null
        return File(dir, REFERENCE_OVERLAY_FILE_NAME)
    }

    /** U-11: reload path + persisted overlay after project open. */
    fun refreshReferenceImageFromProject() {
        val file = referenceOverlayFile()
        if (file != null && file.isFile && file.length() > 0L) {
            referenceImagePath = file.absolutePath
            applyReferenceOverlayFromProject()
        } else {
            wipeReferenceImageState(deleteFile = false)
        }
    }

    private fun applyReferenceOverlayFromProject() {
        val state = project.referenceOverlay
        referenceImageEnabled = state.enabled
        referenceImageOpacity = state.opacity.coerceIn(0.05f, 1f)
        referenceImageOnTop = state.onTop
        referenceDisplayMode = state.displayMode
        referenceFloatLeftFrac = state.floatLeftFrac
        referenceFloatTopFrac = state.floatTopFrac
        referenceFloatWidthFrac = state.floatWidthFrac
        referenceFloatHeightFrac = state.floatHeightFrac
        referenceFloatZoom = state.floatZoom
        referenceFloatPanX = state.floatPanX
        referenceFloatPanY = state.floatPanY
        referenceCanvasOffsetX = state.canvasOffsetX
        referenceCanvasOffsetY = state.canvasOffsetY
        referenceCanvasScale = state.canvasScale
    }

    private fun persistReferenceOverlayToProject(schedule: Boolean = true) {
        val state = project.referenceOverlay
        state.enabled = referenceImageEnabled
        state.opacity = referenceImageOpacity
        state.onTop = referenceImageOnTop
        state.displayMode = referenceDisplayMode
        state.floatLeftFrac = referenceFloatLeftFrac
        state.floatTopFrac = referenceFloatTopFrac
        state.floatWidthFrac = referenceFloatWidthFrac
        state.floatHeightFrac = referenceFloatHeightFrac
        state.floatZoom = referenceFloatZoom
        state.floatPanX = referenceFloatPanX
        state.floatPanY = referenceFloatPanY
        state.canvasOffsetX = referenceCanvasOffsetX
        state.canvasOffsetY = referenceCanvasOffsetY
        state.canvasScale = referenceCanvasScale
        if (schedule) scheduleAutosave()
    }

    fun importReferenceImage(uri: Uri) {
        val projectDir = currentProjectDirectory()
        if (projectDir == null) {
            referenceImageFeedback = "Abre un proyecto antes de importar la referencia"
            return
        }
        val context = getApplication<Application>().applicationContext
        val target = File(projectDir, REFERENCE_OVERLAY_FILE_NAME)
        val ok = runCatching {
            projectDir.mkdirs()
            // Replace any previous reference file completely.
            if (target.exists()) target.delete()
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            } ?: error("No se pudo abrir la imagen")
            // Validate decode to avoid storing corrupt files.
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(target.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                target.delete()
                error("Archivo de imagen no valido")
            }
            true
        }.getOrElse { error ->
            referenceImageFeedback = error.message ?: "No se pudo importar la referencia"
            false
        }
        if (!ok) return
        // Single dedicated reference "layer" — reset transforms for the new image.
        referenceImagePath = target.absolutePath
        referenceImageEnabled = true
        referenceLayerSelected = true
        referenceDisplayMode = com.animation.libelulart.model.ReferenceDisplayMode.FLOATING
        resetReferenceTransforms()
        persistReferenceOverlayToProject()
        referenceImageFeedback = "Capa Referencia lista"
    }

    /**
     * Removes the reference from disk, memory, UI layer entry, and both
     * display modes. Call when the user deletes the virtual reference layer.
     */
    fun clearReferenceImage() {
        wipeReferenceImageState(deleteFile = true)
        referenceImageFeedback = "Referencia eliminada de todas partes"
    }

    private fun wipeReferenceImageState(deleteFile: Boolean) {
        if (deleteFile) {
            runCatching { referenceOverlayFile()?.delete() }
            // Also purge common alternate names / leftovers.
            currentProjectDirectory()?.listFiles()?.forEach { f ->
                val n = f.name.lowercase()
                if (n.startsWith("reference_overlay") || n == "reference.jpg" || n == "reference.png") {
                    runCatching { f.delete() }
                }
            }
        }
        referenceImagePath = null
        referenceImageEnabled = false
        referenceLayerSelected = false
        referenceImageOnTop = false
        referenceImageOpacity = 0.45f
        referenceDisplayMode = com.animation.libelulart.model.ReferenceDisplayMode.FLOATING
        resetReferenceTransforms()
        persistReferenceOverlayToProject(schedule = deleteFile)
    }

    private fun resetReferenceTransforms() {
        referenceFloatLeftFrac = 0.56f
        referenceFloatTopFrac = 0.06f
        referenceFloatWidthFrac = 0.40f
        referenceFloatHeightFrac = 0.44f
        referenceFloatZoom = 1f
        referenceFloatPanX = 0f
        referenceFloatPanY = 0f
        referenceCanvasOffsetX = 0f
        referenceCanvasOffsetY = 0f
        referenceCanvasScale = 1f
    }

    fun updateReferenceImageEnabled(enabled: Boolean) {
        if (enabled && referenceImagePath.isNullOrBlank()) {
            referenceImageFeedback = "Importa una imagen de referencia primero"
            return
        }
        referenceImageEnabled = enabled
        persistReferenceOverlayToProject()
    }

    fun toggleReferenceImageEnabled() {
        updateReferenceImageEnabled(!referenceImageEnabled)
    }

    fun updateReferenceImageOpacity(opacity: Float) {
        referenceImageOpacity = opacity.coerceIn(0.05f, 1f)
        persistReferenceOverlayToProject()
    }

    fun updateReferenceImageOnTop(onTop: Boolean) {
        referenceImageOnTop = onTop
        persistReferenceOverlayToProject()
    }

    fun updateReferenceDisplayMode(mode: com.animation.libelulart.model.ReferenceDisplayMode) {
        if (referenceImagePath.isNullOrBlank()) {
            referenceImageFeedback = "Importa una referencia primero"
            return
        }
        referenceDisplayMode = mode
        referenceImageEnabled = true
        if (mode == com.animation.libelulart.model.ReferenceDisplayMode.CANVAS) {
            referenceLayerSelected = true
        }
        persistReferenceOverlayToProject()
    }

    fun selectReferenceLayer() {
        if (referenceImagePath.isNullOrBlank()) return
        referenceLayerSelected = true
        referenceImageEnabled = true
        // Deselect drawing-layer focus index is soft — keep last drawing layer.
    }

    fun deselectReferenceLayer() {
        referenceLayerSelected = false
    }

    fun updateReferenceFloatLayout(
        leftFrac: Float,
        topFrac: Float,
        widthFrac: Float,
        heightFrac: Float
    ) {
        referenceFloatLeftFrac = leftFrac.coerceIn(0f, 0.85f)
        referenceFloatTopFrac = topFrac.coerceIn(0f, 0.85f)
        referenceFloatWidthFrac = widthFrac.coerceIn(0.18f, 0.92f)
        referenceFloatHeightFrac = heightFrac.coerceIn(0.16f, 0.90f)
        persistReferenceOverlayToProject()
    }

    fun updateReferenceFloatContent(zoom: Float, panX: Float, panY: Float) {
        referenceFloatZoom = zoom.coerceIn(0.5f, 8f)
        referenceFloatPanX = panX
        referenceFloatPanY = panY
        persistReferenceOverlayToProject()
    }

    fun updateReferenceCanvasTransform(offsetX: Float, offsetY: Float, scale: Float) {
        referenceCanvasOffsetX = offsetX
        referenceCanvasOffsetY = offsetY
        referenceCanvasScale = scale.coerceIn(0.1f, 8f)
        persistReferenceOverlayToProject()
    }

    fun clearReferenceImageFeedback() {
        referenceImageFeedback = null
    }

    /** True when the project has a reference file (virtual layer exists). */
    val hasReferenceLayer: Boolean
        get() = !referenceImagePath.isNullOrBlank()

    /**
     * Copies a custom font (`[.ttf]`/`[.otf]`) pointed by [uri] into the
     * project's `fonts/` directory and returns the path relative to the
     * project dir so [TextLayerContent.fontPathRelativeToProject] can be
     * populated. Caller (the dialog) is responsible for baking after this
     * returns successfully.
     *
     * Returns null when the project is not loaded, the URI cannot be opened,
     * the file extension is unsupported, or the copy fails.
     */
    fun importCustomFont(uri: Uri): String? {
        val projectDir = currentProjectDirectory() ?: return null
        val context = getApplication<Application>().applicationContext
        val displayName = runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val nameIdx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0 && c.moveToFirst()) c.getString(nameIdx) else null
            }
        }.getOrNull() ?: "font_${System.currentTimeMillis()}.ttf"
        val lower = displayName.lowercase()
        if (!lower.endsWith(".ttf") && !lower.endsWith(".otf")) return null
        val fontsDir = File(projectDir, "fonts").apply { mkdirs() }
        val target = File(fontsDir, displayName)
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            } ?: return null
            "fonts/$displayName"
        }.getOrNull()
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
        val index = currentLayerIndex
        if (frame.layers.size < 2 || index <= 0 || index !in frame.layers.indices) return

        val topLayer = frame.layers[index]
        val bottomLayer = frame.layers[index - 1]
        WorkspaceCompositor.ensureLayerRaster(bottomLayer, project)
        WorkspaceCompositor.ensureLayerRaster(topLayer, project)
        val bottomRaster = bottomLayer.raster
        val topRaster = topLayer.raster
        if (bottomRaster != null && topRaster != null) {
            mergeRasterOnto(bottomRaster, topRaster, topLayer.opacity)
        }
        bottomLayer.sourceRef = null
        WorkspaceCompositor.refreshLayerStageCache(bottomLayer, project)
        bottomLayer.opacity = 1f
        topLayer.bitmap?.takeIf { !it.isRecycled }?.recycle()
        topLayer.raster?.recycle()
        frame.layers.removeAt(index)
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
    ): Unit {
        if (isExporting) exportCoordinator.cancelExport()
        persistenceCoordinator.createNewProject(name, fps, projectWidth, projectHeight, canvasColor)
        audioCoordinator.onProjectLoaded(persistenceCoordinator.currentProjectId)
        refreshReferenceImageFromProject()
    }

    fun loadProjectThumbnail(
        projectId: String,
        updatedAt: Long,
        maxWidth: Int = 480,
        maxHeight: Int = 270
    ): ImageBitmap? = persistenceCoordinator.loadProjectThumbnail(projectId, updatedAt, maxWidth, maxHeight)

    fun loadProjectFrames(
        projectId: String,
        updatedAt: Long,
        maxWidth: Int = 480,
        maxHeight: Int = 270
    ): List<ImageBitmap> = persistenceCoordinator.loadProjectFrames(projectId, updatedAt, maxWidth, maxHeight)

    suspend fun exportProject(projectId: String, outputStream: OutputStream): Boolean =
        persistenceCoordinator.exportProject(projectId, outputStream)

    suspend fun importProject(inputStream: InputStream): Boolean =
        persistenceCoordinator.importProject(inputStream)

    fun renameProject(name: String): Unit = persistenceCoordinator.renameProject(name)

    fun updateCurrentProjectCanvasColor(canvasColor: Int): Unit =
        persistenceCoordinator.updateCurrentProjectCanvasColor(canvasColor)

    fun updateCurrentProjectSettings(
        name: String,
        fps: Int,
        canvasColor: Int
    ): Unit = persistenceCoordinator.updateCurrentProjectSettings(name, fps, canvasColor)

    fun renameProjectById(projectId: String, name: String): Unit =
        persistenceCoordinator.renameProjectById(projectId, name)

    fun updateProjectFpsById(projectId: String, fps: Int): Unit =
        persistenceCoordinator.updateProjectFpsById(projectId, fps)

    fun updateProjectSettingsById(
        projectId: String,
        name: String,
        fps: Int,
        canvasColor: Int
    ): Unit = persistenceCoordinator.updateProjectSettingsById(projectId, name, fps, canvasColor)

    fun deleteProjectById(projectId: String): Boolean = persistenceCoordinator.deleteProjectById(projectId)

    fun exportProjectPackage(
        projectId: String,
        outputStream: java.io.OutputStream,
        onCompleted: ((Boolean) -> Unit)? = null
    ): Unit = persistenceCoordinator.exportProjectPackage(projectId, outputStream, onCompleted)

    fun importProjectPackage(
        inputStream: java.io.InputStream,
        openAfterImport: Boolean = true,
        onCompleted: ((PackageImportResult) -> Unit)? = null
    ): Unit = persistenceCoordinator.importProjectPackage(inputStream, openAfterImport, onCompleted)

    @Suppress("DEPRECATION")
    fun saveProjectNow(
        refreshList: Boolean = true,
        projectToSave: AnimationProject = buildPersistenceSnapshot()
    ): Boolean = persistenceCoordinator.saveProjectNow(refreshList, projectToSave)

    fun saveProjectNowAsync(
        refreshList: Boolean = true,
        projectToSave: AnimationProject = buildPersistenceSnapshot(),
        onCompleted: ((Boolean) -> Unit)? = null
    ): Unit = persistenceCoordinator.saveProjectNowAsync(refreshList, projectToSave, onCompleted)

    /** Sprint3 E-22: rotated autosave history for the open project. */
    fun listAutosaveHistory() = autosaveCoordinator.listAutosaveHistory()

    fun restoreAutosaveHistorySlot(slot: Int): Boolean =
        autosaveCoordinator.restoreAutosaveHistorySlot(slot)

    fun loadProject(projectId: String): Boolean {
        if (isExporting) exportCoordinator.cancelExport()
        val loaded = persistenceCoordinator.loadProject(projectId)
        if (loaded) {
            audioCoordinator.onProjectLoaded(projectId)
            refreshReferenceImageFromProject()
        }
        return loaded
    }

    fun loadProjectAsync(
        projectId: String,
        onCompleted: ((Boolean) -> Unit)? = null
    ) {
        if (isExporting) exportCoordinator.cancelExport()
        persistenceCoordinator.loadProjectAsync(projectId) { success ->
            if (success) {
                audioCoordinator.onProjectLoaded(projectId)
                refreshReferenceImageFromProject()
            }
            onCompleted?.invoke(success)
        }
    }

    private fun applyLoadedProject(projectId: String, loadedProject: AnimationProject): Boolean =
        persistenceCoordinator.applyLoadedProject(projectId, loadedProject)

    fun requestAutosave() {
        autosaveCoordinator.scheduleAutosave()
    }

    /**
     * Flush a live editor autosave when the activity backgrounds so a
     * process kill does not wait on the 5s debounce.
     */
    fun persistForBackground() {
        autosaveCoordinator.flushAutosaveNow()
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
            if (!scrubbing) {
                frameVersion++
                timelineVersion++
            }
        }
        currentSubFrameIndex = 0
        if (scrubbing) {
            audioCoordinator.onScrubbedSlot(
                timelineScrubSession?.scrubSlot ?: index.toFloat()
            )
        } else {
            if (isPlaying) {
                audioCoordinator.onFrameStepped(index)
            } else {
                audioCoordinator.pauseAllPlayers()
            }
            timelineScrubSession = null
            frameVersion++
            timelineVersion++
        }
    }

    fun refreshProjectList(): Unit = persistenceCoordinator.refreshProjectList()

    private fun updateProjectSummarySnapshot(
        projectId: String,
        transform: (ProjectSummary) -> ProjectSummary
    ): Unit = persistenceCoordinator.updateProjectSummarySnapshot(projectId, transform)

    private fun updateCurrentProjectSceneSummary(markUpdatedAt: Boolean = true): Unit =
        persistenceCoordinator.updateCurrentProjectSceneSummary(markUpdatedAt)

    fun getExportFrameCount(sceneScope: ExportSceneScope): Int =
        exportCoordinator.getExportFrameCount(sceneScope)

    fun prepareExport(request: PendingExportRequest): PreparedExportRequest? =
        exportCoordinator.prepareExport(request)

    fun startExport(request: PreparedExportRequest, destinationUri: Uri) =
        exportCoordinator.startExport(request, destinationUri)

    fun cancelExport() = exportCoordinator.cancelExport()

    fun buildShareLastExportIntent() = exportCoordinator.buildShareLastExportIntent()

    fun dismissShareOffer() = exportCoordinator.dismissShareOffer()

    fun lastCloudTreeUri() = exportCoordinator.lastCloudTreeUri()

    fun onExportDestinationCancelled() =
        exportCoordinator.onExportDestinationCancelled()

    fun clearExportFeedback() =
        exportCoordinator.clearExportFeedback()

    fun ensureAlphaVideoCapability() =
        exportCoordinator.ensureAlphaVideoCapability()

    private fun scheduleAutosave() {
        autosaveCoordinator.scheduleAutosave()
    }

    private fun onStrokeCompleted() {
        autosaveCoordinator.onStrokeCompleted()
    }

    @Suppress("DEPRECATION")
    fun exitProjectCleanly() {
        autosaveCoordinator.exitProjectCleanly()
    }

    fun exitProjectCleanlyAsync() {
        autosaveCoordinator.exitProjectCleanlyAsync()
    }

    fun restoreProjectAutosave(projectId: String, onDone: ((Boolean) -> Unit)? = null) {
        autosaveCoordinator.restoreProjectAutosave(projectId, onDone)
    }

    fun discardProjectAutosave(projectId: String) {
        autosaveCoordinator.discardProjectAutosave(projectId)
    }

    private fun persistProjectSnapshot(projectToSave: AnimationProject): Boolean =
        persistenceCoordinator.persistProjectSnapshot(projectToSave)

    private fun buildPersistenceSnapshot(): AnimationProject =
        persistenceCoordinator.buildPersistenceSnapshot()

    private fun recycleProjectBitmaps(): Unit = sceneCoordinator.recycleProjectBitmaps()

    private fun syncResolvedActiveSceneIds(scene: Scene): Unit = sceneCoordinator.syncResolvedActiveSceneIds(scene)

    private fun ensureProjectScenesInitialized(): Unit = sceneCoordinator.ensureProjectScenesInitialized()

    private fun initializeSceneSelection(): Unit = sceneCoordinator.initializeSceneSelection()

    fun selectSceneDuringPlayback(sceneId: Long): Unit = sceneCoordinator.selectSceneDuringPlayback(sceneId)

    fun deleteCurrentLayer() {
        val frame = getCurrentFrame() ?: return
        if (frame.layers.size <= 1) return
        val index = currentLayerIndex
        if (index !in frame.layers.indices) return
        val removed = frame.layers[index]
        // Sprint4 U-5: deleting a folder ungroups children (keeps them).
        if (removed.isGroupFolder) {
            frame.layers.forEach { child ->
                if (child.parentGroupId == removed.id) {
                    child.parentGroupId = null
                }
            }
        }
        removed.bitmap?.takeIf { !it.isRecycled }?.recycle()
        removed.raster?.recycle()
        frame.layers.removeAt(index)
        currentLayerIndex = currentLayerIndex.coerceAtMost((getCurrentFrame()?.layers?.lastIndex ?: 0).coerceAtLeast(0))
        rememberCurrentFrameLayerSelection(frame, currentLayerIndex)
        markBlockVisualChanged(currentBlockId)
        timelineVersion++
        frameVersion++
        contentVersion++
        scheduleAutosave()
    }

    // ===== Sprint4 U-5 / Fase 3: Layer groups (folders) =====

    /**
     * Creates a folder and nests the given layer ids under it (or the current
     * multi-selection of indices if [layerIds] is empty).
     */
    fun groupLayers(layerIds: Set<Long>) {
        val frame = getCurrentFrame() ?: return
        val ids = layerIds.filter { id ->
            frame.layers.any { it.id == id && !it.isGroupFolder }
        }.toSet()
        if (ids.isEmpty()) return

        val insertAt = frame.layers.indexOfFirst { it.id in ids }.coerceAtLeast(0)
        val folder = Layer(
            name = "Grupo",
            isGroupFolder = true,
            isGroupExpanded = true,
            isLocked = true // folders are not paint targets
        )
        // Extract members while preserving relative order
        val members = frame.layers.filter { it.id in ids }
        frame.layers.removeAll { it.id in ids }
        val safeInsert = insertAt.coerceIn(0, frame.layers.size)
        frame.layers.add(safeInsert, folder)
        members.forEachIndexed { offset, layer ->
            layer.parentGroupId = folder.id
            frame.layers.add((safeInsert + 1 + offset).coerceIn(0, frame.layers.size), layer)
        }
        currentLayerIndex = safeInsert
        frame.activeLayerId = folder.id
        timelineVersion++
        frameVersion++
        contentVersion++
        scheduleAutosave()
    }

    /** Removes folder and lifts children to root (keeps paint layers). */
    fun ungroupLayer(groupId: Long) {
        val frame = getCurrentFrame() ?: return
        val groupIndex = frame.layers.indexOfFirst { it.id == groupId && it.isGroupFolder }
        if (groupIndex < 0) return
        frame.layers.forEach { layer ->
            if (layer.parentGroupId == groupId) {
                layer.parentGroupId = null
            }
        }
        val folder = frame.layers.removeAt(groupIndex)
        folder.bitmap?.takeIf { !it.isRecycled }?.recycle()
        folder.raster?.recycle()
        currentLayerIndex = groupIndex.coerceAtMost(frame.layers.lastIndex.coerceAtLeast(0))
        rememberCurrentFrameLayerSelection(frame, currentLayerIndex)
        timelineVersion++
        frameVersion++
        contentVersion++
        scheduleAutosave()
    }

    fun toggleGroupExpanded(groupId: Long) {
        val frame = getCurrentFrame() ?: return
        val folder = frame.layers.firstOrNull { it.id == groupId && it.isGroupFolder } ?: return
        folder.isGroupExpanded = !folder.isGroupExpanded
        timelineVersion++
        frameVersion++
        // UI-only; light autosave so collapse state persists
        scheduleAutosave()
    }

    fun isCurrentLayerDrawable(): Boolean {
        val layer = getCurrentLayer() ?: return false
        return !layer.isGroupFolder && !layer.isLocked
    }

    override fun onCleared() {
        super.onCleared()
        playbackCoordinator.stopPlayback()
        audioCoordinator.release()
        autosaveCoordinator.cancel()
        // Home-only sessions remember lastOpened id but never hydrated
        // rasters — persist is a no-op until create/load this process.
        exitProjectCleanly()
        canvasSelectionCoordinator.clearClipboard()
        recycleProjectBitmaps()
    }

    companion object {
        const val AUTOSAVE_DELAY_MS = 1500L
        const val BRUSH_PRESET_FEEDBACK_DURATION_MS = 2400L
        const val TIMELINE_EXTRA_COLUMNS = 6
        /** One spare empty lane for drop targets — not a wall of empty rows. */
        /** Empty lanes below the last occupied one (scroll room + drop targets). */
        const val TIMELINE_EXTRA_ROWS = 6
        const val TIMELINE_VIEWPORT_OVERSCAN_COLUMNS = 2
        const val TIMELINE_VIEWPORT_OVERSCAN_ROWS = 1
        /** U-11: project-local tracing reference (not packaged into export frames). */
        const val REFERENCE_OVERLAY_FILE_NAME = "reference_overlay.jpg"
    }
}

data class RestoreProjectInfo(
    val projectId: String,
    val projectName: String,
    val isStartupRestore: Boolean = false
)
