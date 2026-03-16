package com.animation.libelulart.viewmodel

import android.app.Application
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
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
import com.animation.libelulart.data.project.ProjectFileRepository
import com.animation.libelulart.data.project.ProjectSummary
import com.animation.libelulart.export.AnimationExporter
import com.animation.libelulart.export.ExportRequestValidator
import com.animation.libelulart.export.ExportRequest
import com.animation.libelulart.export.PendingExportRequest
import com.animation.libelulart.export.PreparedExportRequest
import com.animation.libelulart.export.WorkspaceCompositor
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.BrushSettings
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.Layer
import com.animation.libelulart.model.OnionSkinSettings
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.TiledLayerRaster
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.timeline.TimelineActiveInteraction
import com.animation.libelulart.timeline.TimelineBlockPlacement
import com.animation.libelulart.timeline.TimelineDragSession
import com.animation.libelulart.timeline.TimelineLayoutEngine
import com.animation.libelulart.timeline.TimelineResizeSession
import com.animation.libelulart.timeline.TimelineRenderState
import com.animation.libelulart.timeline.TimelineScrubSession
import com.animation.libelulart.timeline.TimelineViewportState
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

class AnimationViewModel(application: Application) : AndroidViewModel(application) {

    private val projectRepository = ProjectFileRepository(application.applicationContext)
    private val animationExporter = AnimationExporter(application.applicationContext)

    var currentProjectId by mutableStateOf("")
        private set

    var availableProjects by mutableStateOf<List<ProjectSummary>>(emptyList())
        private set

    private var autoSaveJob: Job? = null
    private var lastAddFrameTime = 0L

    // Project state
    var project by mutableStateOf(AnimationProject())
        private set

    // Current selections
    var currentBlockId by mutableStateOf<Long?>(null)
        private set
    private var lastFocusedBlockId: Long? = null
    var currentLayerIndex by mutableIntStateOf(0)
        private set
    var currentFrameIndex by mutableIntStateOf(0)
        private set

    // Drawing tools
    var brushSettings by mutableStateOf(BrushSettings())
        private set
    var currentTool by mutableStateOf(DrawingTool.PEN)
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

    fun updateTimelineOverviewScaleX(scale: Float) {
        timelineOverviewScaleX = scale.coerceIn(0.22f, 1f)
    }

    fun updateTimelineOverviewScaleY(scale: Float) {
        timelineOverviewScaleY = scale.coerceIn(0.35f, 1f)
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

    private val undoStack = ArrayDeque<TiledLayerRaster>()
    private val redoStack = ArrayDeque<TiledLayerRaster>()
    private val maxUndoSteps = 20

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

    init {
        val loaded = projectRepository.loadLastOpenedProject()
        if (loaded != null) {
            currentProjectId = loaded.first
            project = loaded.second
            getCurrentScene()?.let {
                ensureSceneBlocksInitialized(it)
                normalizeSceneBlocks(it)
            }
            canvasWidth = project.canvasWidth
            canvasHeight = project.canvasHeight
            syncBrushFromProject(project)
            val firstBlock = getSortedBlocks().firstOrNull()
            currentBlockId = firstBlock?.id
            lastFocusedBlockId = firstBlock?.id
            currentFrameIndex = firstBlock?.timeIndex ?: 0
            contentVersion++
        } else {
            createNewProject(project.name)
        }
        refreshProjectList()
    }

    private fun normalizeBrushDefaults(settings: BrushSettings): BrushSettings {
        return settings.copy(
            stabilization = settings.stabilization.coerceIn(0f, 1f).takeIf { it >= 0.02f } ?: 0f,
            smoothing = settings.smoothing.coerceIn(0f, 1f).takeIf { it >= 0.02f } ?: 0f,
            spacing = settings.spacing.coerceIn(0f, 1f).takeIf { it >= 0.02f } ?: 0f
        )
    }

    private fun syncBrushFromProject(targetProject: AnimationProject) {
        val normalized = normalizeBrushDefaults(targetProject.brushSettings)
        brushSettings = normalized
        brushSize = normalized.size
        brushOpacity = normalized.opacity
        currentTool = normalized.tool
        if (targetProject.brushSettings != normalized) {
            project = targetProject.copy(brushSettings = normalized)
            scheduleAutosave()
        }
    }

    private fun syncBrushToProject() {
        project = project.copy(brushSettings = brushSettings)
        scheduleAutosave()
    }

    private fun stageRect(): Rect = WorkspaceCompositor.stageRect(project)

    private fun createEmptyLayer(
        name: String = "Drawing",
        opacity: Float = 1f,
        isVisible: Boolean = true,
        isLocked: Boolean = false
    ): Layer {
        val layer = Layer(
            name = name,
            raster = TiledLayerRaster(
                width = project.workspaceWidth,
                height = project.workspaceHeight,
                tileSize = TiledLayerRaster.DEFAULT_TILE_SIZE
            ),
            opacity = opacity,
            isVisible = isVisible,
            isLocked = isLocked
        )
        WorkspaceCompositor.refreshLayerStageCache(layer, project)
        return layer
    }

    private fun cloneLayer(source: Layer, nameOverride: String = source.name): Layer {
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
        val layer = getCurrentLayer() ?: return
        val raster = layer.raster ?: return
        undoStack.addLast(raster.deepCopy())
        if (undoStack.size > maxUndoSteps) {
            undoStack.removeFirst().recycle()
        }
        // New stroke clears redo history
        redoStack.forEach { it.recycle() }
        redoStack.clear()
        canUndo = undoStack.isNotEmpty()
        canRedo = false
    }

    /** Undo: restore previous raster from the undo stack. */
    fun undo(): Layer? {
        if (undoStack.isEmpty()) return null
        val layer = getCurrentLayer() ?: return null
        // Push current state to redo
        layer.raster?.let { current ->
            redoStack.addLast(current.deepCopy())
        }
        // Restore from undo stack
        val restored = undoStack.removeLast()
        layer.raster?.recycle()
        layer.raster = restored
        WorkspaceCompositor.refreshLayerStageCache(layer, project)
        canUndo = undoStack.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
        frameVersion++
        contentVersion++
        return layer
    }

    /** Redo: restore next raster from the redo stack. */
    fun redo(): Layer? {
        if (redoStack.isEmpty()) return null
        val layer = getCurrentLayer() ?: return null
        // Push current state to undo
        layer.raster?.let { current ->
            undoStack.addLast(current.deepCopy())
        }
        val restored = redoStack.removeLast()
        layer.raster?.recycle()
        layer.raster = restored
        WorkspaceCompositor.refreshLayerStageCache(layer, project)
        canUndo = undoStack.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
        frameVersion++
        contentVersion++
        return layer
    }

    /** Clears undo/redo stacks (e.g., when switching frames). */
    private fun clearUndoRedoStacks() {
        val pendingRecycle = ArrayList<TiledLayerRaster>(undoStack.size + redoStack.size)
        undoStack.forEach { pendingRecycle.add(it) }
        undoStack.clear()
        redoStack.forEach { pendingRecycle.add(it) }
        redoStack.clear()
        canUndo = false
        canRedo = false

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
        currentTool = tool
        brushSettings = brushSettings.copy(tool = tool)
        syncBrushToProject()
    }

    fun setBrushColor(color: Int) {
        brushSettings = brushSettings.copy(color = color)
        syncBrushToProject()
    }

    fun updateBrushSize(size: Float) {
        brushSize = size
        brushSettings = brushSettings.copy(size = size)
        syncBrushToProject()
    }

    fun updateBrushOpacity(opacity: Float) {
        brushOpacity = opacity
        brushSettings = brushSettings.copy(opacity = opacity)
        syncBrushToProject()
    }

    fun setPressureSizeEnabled(enabled: Boolean) {
        brushSettings = brushSettings.copy(pressureSizeEnabled = enabled)
        syncBrushToProject()
    }

    fun setPressureOpacityEnabled(enabled: Boolean) {
        brushSettings = brushSettings.copy(pressureOpacityEnabled = enabled)
        syncBrushToProject()
    }

    fun updateBrushStabilization(value: Float) {
        val snapped = if (value < 0.02f) 0f else value
        brushSettings = brushSettings.copy(stabilization = snapped.coerceIn(0f, 1f))
        syncBrushToProject()
    }

    fun updateBrushSmoothing(value: Float) {
        val snapped = if (value < 0.02f) 0f else value
        brushSettings = brushSettings.copy(smoothing = snapped.coerceIn(0f, 1f))
        syncBrushToProject()
    }

    fun setBrushShape(shape: BrushShape) {
        brushSettings = brushSettings.copy(shape = shape)
        syncBrushToProject()
    }

    fun updateBrushSpacing(value: Float) {
        val snapped = if (value < 0.02f) 0f else value
        brushSettings = brushSettings.copy(spacing = snapped.coerceIn(0f, 1f))
        syncBrushToProject()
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
            }
        }
    }

    // ===== Frame Operations =====

    fun getCurrentScene() = project.scenes.firstOrNull()

    fun getBlocks(): MutableList<TimelineBlock> {
        return getCurrentScene()?.blocks ?: mutableListOf()
    }

    fun getSortedBlocks(): List<TimelineBlock> {
        return getBlocks()
            .sortedWith(compareBy<TimelineBlock> { it.timeIndex }.thenBy { it.laneIndex }.thenBy { it.zOrder }.thenBy { it.id })
    }

    fun getTimelineRenderState(): TimelineRenderState {
        return TimelineRenderState(
            placements = timelineDragSession?.previewResolvedLayout ?: getSortedBlocks().map { block ->
                TimelineBlockPlacement(
                    blockId = block.id,
                    timeIndex = block.timeIndex,
                    laneIndex = block.laneIndex,
                    zOrder = block.zOrder
                )
            },
            viewport = timelineViewport,
            playheadSlot = getEffectivePlayheadSlot()
        )
    }

    fun getTimelineRenderPlacements(): List<TimelineBlockPlacement> {
        return getTimelineRenderState().placements
    }

    fun getTimelinePlacement(blockId: Long): TimelineBlockPlacement? {
        return getTimelineRenderPlacements().firstOrNull { it.blockId == blockId }
    }

    fun isBlockInDragPreview(blockId: Long): Boolean {
        return timelineDragSession?.draggedBlockId == blockId
    }

    fun getEffectivePlayheadSlot(): Float {
        return timelineScrubSession?.scrubSlot ?: currentFrameIndex.toFloat()
    }

    fun getBlocksAtTime(frameIndex: Int): List<TimelineBlock> {
        return getBlocks()
            .filter { block ->
                val durationUnits = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
                frameIndex >= block.timeIndex && frameIndex < block.timeIndex + durationUnits
            }
            .sortedWith(compareBy<TimelineBlock> { it.laneIndex }.thenBy { it.zOrder }.thenBy { it.id })
    }

    fun getCurrentBlock(): TimelineBlock? {
        val selectedId = currentBlockId ?: return null
        return getBlocks().firstOrNull { block ->
            block.id == selectedId &&
                currentFrameIndex >= block.timeIndex &&
                currentFrameIndex < block.timeIndex + block.frame.durationMultiplier.toInt().coerceAtLeast(1)
        }
    }

    fun getCurrentFrame(): Frame? {
        return getCurrentBlock()?.frame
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
        return buildString {
            append(currentProjectId.ifBlank { project.id.toString() })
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

    fun getBlockPreviewCacheKey(blockId: Long): String {
        val block = getBlocks().firstOrNull { it.id == blockId }
        return buildString {
            append(currentProjectId.ifBlank { project.id.toString() })
            append('_')
            append(block?.id ?: blockId)
            append('_')
            append(contentVersion)
            append('_')
            append(canvasWidth)
            append('x')
            append(canvasHeight)
        }
    }

    fun renderBlockComposite(blockId: Long): Bitmap? {
        val block = getBlocks().firstOrNull { it.id == blockId } ?: return null
        block.frame.layers.forEach { layer -> WorkspaceCompositor.ensureLayerRaster(layer, project) }
        return WorkspaceCompositor.renderBlockStageBitmap(block, project)
    }

    fun getCurrentLayer(): Layer? {
        return getCurrentFrame()?.layers?.getOrNull(currentLayerIndex)
    }

    fun getLayerCount(): Int = getCurrentFrame()?.layers?.size ?: 0

    fun getLaneCount(): Int = ((getBlocks().maxOfOrNull { it.laneIndex } ?: 0) + 1).coerceAtLeast(3)

    fun getFrameCount(): Int {
        val maxEnd = getBlocks().maxOfOrNull { block ->
            block.timeIndex + block.frame.durationMultiplier.toInt().coerceAtLeast(1)
        } ?: 0
        return maxEnd.coerceAtLeast(1)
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
        clearUndoRedoStacks()
        currentLayerIndex = index
        timelineVersion++
        frameVersion++
    }

    fun selectBlock(blockId: Long) {
        val block = getBlocks().firstOrNull { it.id == blockId } ?: return
        clearUndoRedoStacks()
        currentBlockId = block.id
        lastFocusedBlockId = block.id
        currentFrameIndex = block.timeIndex
        currentSubFrameIndex = 0
        currentLayerIndex = currentLayerIndex.coerceIn(0, block.frame.layers.lastIndex.coerceAtLeast(0))
        timelineVersion++
        frameVersion++
    }

    fun addFrame() {
        val now = System.currentTimeMillis()
        if (now - lastAddFrameTime < 300L) return
        lastAddFrameTime = now
        val scene = getCurrentScene() ?: return
        val referenceBlock = getCurrentBlock() ?: getBlocks().firstOrNull { it.id == lastFocusedBlockId }
        val templateLayers = referenceBlock?.frame?.layers?.map { layer ->
            createEmptyLayer(
                name = layer.name,
                opacity = layer.opacity,
                isVisible = layer.isVisible,
                isLocked = layer.isLocked
            )
        }?.toMutableList() ?: mutableListOf(createEmptyLayer())
        val hasSelectedBlock = getCurrentBlock() != null
        val targetTimeIndex = if (hasSelectedBlock) {
            ((referenceBlock?.timeIndex ?: currentFrameIndex) +
                (referenceBlock?.frame?.durationMultiplier?.toInt()?.coerceAtLeast(1) ?: 1))
                .coerceAtLeast(currentFrameIndex + 1)
        } else {
            currentFrameIndex.coerceAtLeast(0)
        }
        val newBlock = TimelineBlock(
            name = "Frame ${scene.blocks.size + 1}",
            timeIndex = targetTimeIndex,
            laneIndex = referenceBlock?.laneIndex ?: 0,
            zOrder = referenceBlock?.laneIndex ?: 0,
            frame = Frame(
                layers = templateLayers,
                durationMs = referenceBlock?.frame?.durationMs ?: 125L,
                durationMultiplier = 1f
            )
        )
        scene.blocks.add(newBlock)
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

    fun deleteFrame() {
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
        currentLayerIndex = currentLayerIndex.coerceIn(0, (nextBlock?.frame?.layers?.lastIndex ?: 0).coerceAtLeast(0))
        frameVersion++
        timelineVersion++
        contentVersion++
        scheduleAutosave()
    }

    fun duplicateFrame() {
        val scene = getCurrentScene() ?: return
        val currentBlock = getCurrentBlock() ?: return
        val duplicatedLayers = currentBlock.frame.layers.map { layer ->
            cloneLayer(layer)
        }.toMutableList()
        val newBlock = TimelineBlock(
            name = "${currentBlock.name} Copy",
            timeIndex = currentBlock.timeIndex + currentBlock.frame.durationMultiplier.toInt().coerceAtLeast(1),
            laneIndex = currentBlock.laneIndex,
            zOrder = currentBlock.zOrder,
            frame = Frame(
                layers = duplicatedLayers,
                durationMs = currentBlock.frame.durationMs,
                durationMultiplier = currentBlock.frame.durationMultiplier
            )
        )
        scene.blocks.add(newBlock)
        currentBlockId = newBlock.id
        lastFocusedBlockId = newBlock.id
        currentFrameIndex = newBlock.timeIndex
        currentSubFrameIndex = 0
        currentLayerIndex = currentLayerIndex.coerceIn(0, newBlock.frame.layers.lastIndex.coerceAtLeast(0))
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
        block.timeIndex = toTimeIndex.coerceAtLeast(0)
        block.laneIndex = toLaneIndex.coerceAtLeast(0)
        block.zOrder = block.laneIndex
        if (currentBlockId == blockId) {
            currentFrameIndex = block.timeIndex
            lastFocusedBlockId = block.id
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

    fun beginTimelineTransform(): Boolean {
        return tryBeginTimelineInteraction(TimelineActiveInteraction.TRANSFORM_2_FINGERS)
    }

    fun endTimelineTransform() {
        endTimelineInteraction(TimelineActiveInteraction.TRANSFORM_2_FINGERS)
    }

    fun beginBlockResize(
        blockId: Long,
        startTimeIndex: Int,
        initialDurationUnits: Int,
        anchorLeftContentX: Float,
        initialPointerContentX: Float,
        laneIndex: Int
    ): Boolean {
        val began = tryBeginTimelineInteraction(TimelineActiveInteraction.BLOCK_RESIZE)
        if (began) {
            blockResizeDirty = false
            timelineResizeSession = TimelineResizeSession(
                blockId = blockId,
                startTimeIndex = startTimeIndex,
                initialDurationUnits = initialDurationUnits.coerceAtLeast(1),
                anchorLeftContentX = anchorLeftContentX,
                initialPointerContentX = initialPointerContentX,
                laneIndex = laneIndex.coerceAtLeast(0)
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
        if (newDurationUnits != getBlockDurationUnits(session.blockId)) {
            setBlockDurationUnits(session.blockId, newDurationUnits)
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

    fun beginBlockDrag(blockId: Long, pointerOffsetInBlock: Offset = Offset.Zero): Boolean {
        if (!tryBeginTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)) return false
        val block = getBlocks().firstOrNull { it.id == blockId }
        if (block == null) {
            endTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)
            return false
        }
        timelineDragSession = TimelineDragSession(
            draggedBlockId = block.id,
            originTimeIndex = block.timeIndex,
            originLaneIndex = block.laneIndex,
            pointerOffsetInBlock = pointerOffsetInBlock,
            previewTimeIndex = block.timeIndex,
            previewLaneIndex = block.laneIndex,
            previewResolvedLayout = TimelineLayoutEngine.resolvePreviewLayout(
                blocks = getBlocks(),
                draggedBlockId = block.id,
                targetSlot = block.timeIndex,
                targetLane = block.laneIndex
            )
        )
        timelineVersion++
        return true
    }

    fun updateBlockDrag(pointerTimeSlot: Float, pointerLane: Float) {
        val session = timelineDragSession ?: return
        val targetTimeIndex = pointerTimeSlot.roundToInt().coerceAtLeast(0)
        val targetLaneIndex = pointerLane.roundToInt().coerceAtLeast(0)
        if (targetTimeIndex == session.previewTimeIndex && targetLaneIndex == session.previewLaneIndex) return
        timelineDragSession = session.copy(
            previewTimeIndex = targetTimeIndex,
            previewLaneIndex = targetLaneIndex,
            previewResolvedLayout = TimelineLayoutEngine.resolvePreviewLayout(
                blocks = getBlocks(),
                draggedBlockId = session.draggedBlockId,
                targetSlot = targetTimeIndex,
                targetLane = targetLaneIndex
            )
        )
        timelineVersion++
    }

    fun endBlockDrag() {
        val session = timelineDragSession ?: return
        TimelineLayoutEngine.commitResolvedLayout(getBlocks(), session.previewResolvedLayout)
        currentBlockId = session.draggedBlockId
        getBlocks().firstOrNull { it.id == session.draggedBlockId }?.let { block ->
            currentFrameIndex = block.timeIndex
            lastFocusedBlockId = block.id
            currentLayerIndex = currentLayerIndex.coerceIn(0, block.frame.layers.lastIndex.coerceAtLeast(0))
        }
        timelineDragSession = null
        endTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)
        timelineVersion++
        contentVersion++
        scheduleAutosave()
    }

    fun cancelBlockDrag() {
        if (timelineDragSession == null) return
        timelineDragSession = null
        endTimelineInteraction(TimelineActiveInteraction.BLOCK_DRAG)
        timelineVersion++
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
        return getBlocksAtTime(frameIndex).maxOfOrNull { it.frame.durationMultiplier.toInt().coerceAtLeast(1) } ?: 1
    }

    fun getBlockDurationUnits(blockId: Long): Int {
        return getBlocks().firstOrNull { it.id == blockId }?.frame?.durationMultiplier?.toInt()?.coerceAtLeast(1) ?: 1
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

    private fun pushForwardFollowingBlocksInLane(resizedBlock: TimelineBlock, resizedUnits: Int) {
        var cursor = resizedBlock.timeIndex + resizedUnits.coerceAtLeast(1)
        val laneBlocks = getBlocks()
            .asSequence()
            .filter { it.id != resizedBlock.id && it.laneIndex == resizedBlock.laneIndex }
            .sortedWith(compareBy<TimelineBlock> { it.timeIndex }.thenBy { it.id })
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



    /**
     * Saves a bitmap to the current frame.
     */
    fun commitCurrentLayerRasterChange() {
        val layer = getCurrentLayer() ?: return
        refreshLayerCaches(layer)
        scheduleAutosave()
    }

    fun commitLayerRasterChange(layerId: Long) {
        val frame = getCurrentFrame() ?: return
        val target = frame.layers.firstOrNull { it.id == layerId } ?: return
        refreshLayerCaches(target)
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
        refreshLayerCaches(layer)
        scheduleAutosave()
    }

    private fun refreshLayerCaches(layer: Layer) {
        WorkspaceCompositor.ensureLayerRaster(layer, project)
        WorkspaceCompositor.refreshLayerStageCache(layer, project)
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
                    refreshLayerCaches(layer)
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
                getBlocksAtTime(idx).minByOrNull { it.laneIndex }?.frame?.let { result.add(it to opacity) }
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
                getBlocksAtTime(idx).minByOrNull { it.laneIndex }?.frame?.let { result.add(it to opacity) }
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
                val block = getBlocksAtTime(currentFrameIndex).minByOrNull { it.laneIndex }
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
        val block = getBlocksAtTime(currentFrameIndex).minByOrNull { it.laneIndex }
        currentBlockId = block?.id
        if (block != null) lastFocusedBlockId = block.id
        frameVersion++
    }

    fun goToLastFrame() {
        stopPlayback()
        currentFrameIndex = getFrameCount() - 1
        currentSubFrameIndex = 0
        val block = getBlocksAtTime(currentFrameIndex).minByOrNull { it.laneIndex }
        currentBlockId = block?.id
        if (block != null) lastFocusedBlockId = block.id
        frameVersion++
    }

    fun goToPreviousFrame() {
        if (currentFrameIndex > 0) {
            currentFrameIndex--
            currentSubFrameIndex = 0
            val block = getBlocksAtTime(currentFrameIndex).minByOrNull { it.laneIndex }
            currentBlockId = block?.id
            if (block != null) lastFocusedBlockId = block.id
            frameVersion++
        }
    }

    fun goToNextFrame() {
        if (currentFrameIndex < getFrameCount() - 1) {
            currentFrameIndex++
            currentSubFrameIndex = 0
            val block = getBlocksAtTime(currentFrameIndex).minByOrNull { it.laneIndex }
            currentBlockId = block?.id
            if (block != null) lastFocusedBlockId = block.id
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
        referenceFrame.layers.add(
            insertIndex.coerceIn(0, referenceFrame.layers.size),
            createEmptyLayer(name = layerName)
        )
        currentLayerIndex = insertIndex.coerceAtMost((getCurrentFrame()?.layers?.lastIndex ?: 0).coerceAtLeast(0))
        timelineVersion++
        frameVersion++
        contentVersion++
        scheduleAutosave()
    }

    fun duplicateCurrentLayer() {
        val source = getCurrentLayer() ?: return
        val insertIndex = (currentLayerIndex + 1).coerceAtMost(getCurrentFrame()?.layers?.size ?: 0)
        getCurrentFrame()?.layers?.add(
            insertIndex.coerceIn(0, getCurrentFrame()?.layers?.size ?: 0),
            cloneLayer(source = source, nameOverride = "${source.name} Copy")
        )
        currentLayerIndex = insertIndex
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
        WorkspaceCompositor.refreshLayerStageCache(bottomLayer, project)
        bottomLayer.opacity = 1f
        topLayer.bitmap?.takeIf { !it.isRecycled }?.recycle()
        topLayer.raster?.recycle()
        frame.layers.removeAt(currentLayerIndex)
        currentLayerIndex = (currentLayerIndex - 1).coerceAtLeast(0)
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
        projectHeight: Int = 1080
    ) {
        stopPlayback()
        recycleProjectBitmaps()
        project = AnimationProject(
            name = name,
            fps = fps.coerceIn(1, 60),
            canvasWidth = projectWidth.coerceAtLeast(1),
            canvasHeight = projectHeight.coerceAtLeast(1)
        )
        syncBrushFromProject(project)
        ensureSceneBlocksInitialized(project.scenes.first())
        normalizeSceneBlocks(project.scenes.first())
        canvasWidth = project.canvasWidth
        canvasHeight = project.canvasHeight
        val firstBlock = getSortedBlocks().firstOrNull()
        currentBlockId = firstBlock?.id
        lastFocusedBlockId = firstBlock?.id
        currentLayerIndex = 0
        currentFrameIndex = firstBlock?.timeIndex ?: 0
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

    fun saveProjectNow(refreshList: Boolean = true): Boolean {
        if (currentProjectId.isBlank()) {
            currentProjectId = projectRepository.generateProjectId()
        }
        val ok = projectRepository.saveProject(currentProjectId, project)
        if (ok) {
            projectRepository.setLastOpenedProjectId(currentProjectId)
            if (refreshList) {
                refreshProjectList()
            }
        }
        return ok
    }

    fun loadProject(projectId: String): Boolean {
        val loadedProject = projectRepository.loadProject(projectId) ?: return false
        recycleProjectBitmaps()
        stopPlayback()
        clearUndoRedoStacks()
        project = loadedProject
        getCurrentScene()?.let {
            ensureSceneBlocksInitialized(it)
            normalizeSceneBlocks(it)
        }
        currentProjectId = projectId
        canvasWidth = project.canvasWidth
        canvasHeight = project.canvasHeight
        syncBrushFromProject(project)
        val firstBlock = getSortedBlocks().firstOrNull()
        currentBlockId = firstBlock?.id
        lastFocusedBlockId = firstBlock?.id
        currentLayerIndex = 0
        currentFrameIndex = firstBlock?.timeIndex ?: 0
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
        if (frameChanged) {
            clearUndoRedoStacks()
            currentFrameIndex = index
            val block = getBlocksAtTime(index).minByOrNull { it.laneIndex }
            currentBlockId = block?.id
            block?.let {
                lastFocusedBlockId = it.id
                currentLayerIndex = currentLayerIndex.coerceIn(0, it.frame.layers.lastIndex.coerceAtLeast(0))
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

    fun prepareExport(request: PendingExportRequest): PreparedExportRequest? {
        exportError = null
        return ExportRequestValidator.prepare(request, getFrameCount())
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
            val result = withContext(Dispatchers.Default) {
                animationExporter.export(project, finalizedRequest)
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

    private fun scheduleAutosave() {
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(AUTOSAVE_DELAY_MS)
            withContext(Dispatchers.IO) {
                saveProjectNow(refreshList = false)
            }
        }
    }

    private fun recycleProjectBitmaps() {
        project.scenes.forEach { scene ->
            scene.blocks.forEach { block ->
                block.frame.layers.forEach { layer ->
                    layer.bitmap?.takeIf { !it.isRecycled }?.recycle()
                    layer.raster?.recycle()
                }
            }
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
                WorkspaceCompositor.ensureLayerRaster(layer, project)
            }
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
        recycleProjectBitmaps()
    }

    private companion object {
        const val AUTOSAVE_DELAY_MS = 1500L
    }
}
