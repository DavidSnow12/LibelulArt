package com.animation.libelulart.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.Layer
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.SceneSelectionResolver
import com.animation.libelulart.model.TimelineBlock

/**
 * Coordinator that encapsulates all scene-related operations previously in AnimationViewModel.
 * Manages scene selection, creation, duplication, renaming, deletion, movement,
 * and handles UI state synchronization related to scene changes.
 */
class SceneCoordinator(
    private val getProject: () -> AnimationProject,
    private val stopPlayback: () -> Unit,
    private val clearUndoRedoStacks: () -> Unit,
    private val resetSceneScopedUiState: () -> Unit,
    private val setCurrentBlockId: (Long?) -> Unit,
    private val setLastFocusedBlockId: (Long?) -> Unit,
    private val setCurrentFrameIndex: (Int) -> Unit,
    private val setCurrentSubFrameIndex: (Int) -> Unit,
    private val restoreFrameActiveLayer: (Frame?, Int) -> Int,
    private val setCurrentLayerIndex: (Int) -> Unit,
    private val incrementFrameVersion: () -> Unit,
    private val incrementTimelineVersion: () -> Unit,
    private val incrementContentVersion: () -> Unit,
    private val updateCurrentProjectSceneSummary: (markUpdatedAt: Boolean) -> Unit,
    private val scheduleAutosave: () -> Unit,
    private val invalidateCachedTimelineSceneIndex: () -> Unit,
    private val createEmptyLayer: () -> Layer,
    private val cloneLayer: (Layer) -> Layer,
    private val onActiveSceneChanged: (Long) -> Unit = {}
) {

    var currentSceneId by mutableStateOf<Long?>(null)
        internal set

    fun getCurrentScene(): Scene? {
        return resolveActiveScene().also { scene ->
            if (scene != null) {
                syncResolvedActiveSceneIds(scene)
            }
        }
    }

    fun getScenes(): List<Scene> = getProject().scenes.toList()

    fun getCurrentSceneIndex(): Int {
        val currentId = getCurrentScene()?.id ?: return 0
        return getProject().scenes.indexOfFirst { it.id == currentId }.takeIf { it >= 0 } ?: 0
    }

    fun getSceneCount(): Int = getProject().scenes.size.coerceAtLeast(1)

    fun getCurrentSceneName(): String = getCurrentScene()?.name ?: "Scene 1"

    fun canSelectPreviousScene(): Boolean = getCurrentSceneIndex() > 0

    fun canSelectNextScene(): Boolean = getCurrentSceneIndex() < getProject().scenes.lastIndex

    fun selectPreviousScene() {
        val currentIndex = getCurrentSceneIndex()
        if (currentIndex <= 0) return
        getProject().scenes.getOrNull(currentIndex - 1)?.let { scene ->
            selectScene(scene.id)
        }
    }

    fun selectNextScene() {
        val currentIndex = getCurrentSceneIndex()
        getProject().scenes.getOrNull(currentIndex + 1)?.let { scene ->
            selectScene(scene.id)
        }
    }

    fun selectScene(sceneId: Long) {
        selectSceneInternal(sceneId, persistSelection = true)
    }

    fun selectSceneInternal(
        sceneId: Long,
        persistSelection: Boolean
    ) {
        val scene = resolveActiveScene(sceneId) ?: return
        val project = getProject()
        if (scene.id == currentSceneId && project.activeSceneId == scene.id) return
        syncSceneScopedState(
            scene = scene,
            persistSelection = persistSelection,
            clearUndoHistory = true,
            markContentChanged = true
        )
    }

    fun createScene(name: String = "Scene ${getProject().scenes.size + 1}") {
        stopPlayback()
        val project = getProject()
        val trimmed = name.trim()
        val scene = Scene(name = trimmed.ifBlank { "Scene ${project.scenes.size + 1}" })
        ensureSceneBlocksInitialized(scene)
        normalizeSceneBlocks(scene)
        project.scenes.add(scene)
        selectSceneInternal(scene.id, persistSelection = false)
        scheduleAutosave()
    }

    fun renameScene(sceneId: Long, name: String) {
        val project = getProject()
        val scene = project.scenes.firstOrNull { it.id == sceneId } ?: return
        val finalName = name.trim().ifBlank { "Scene ${project.scenes.indexOf(scene) + 1}" }
        if (scene.name == finalName) return
        val index = project.scenes.indexOf(scene)
        project.scenes[index] = scene.copy(name = finalName)
        resolveActiveScene()?.let(::syncResolvedActiveSceneIds)
        updateCurrentProjectSceneSummary(false)
        incrementTimelineVersion()
        incrementFrameVersion()
        scheduleAutosave()
    }

    fun duplicateScene(sceneId: Long? = getCurrentScene()?.id) {
        val project = getProject()
        val sourceId = sceneId ?: return
        val source = project.scenes.firstOrNull { it.id == sourceId } ?: return
        stopPlayback()
        val duplicate = cloneScene(source, "${source.name} Copy")
        project.scenes.add(duplicate)
        selectSceneInternal(duplicate.id, persistSelection = false)
        scheduleAutosave()
    }

    fun deleteScene(sceneId: Long? = getCurrentScene()?.id): Boolean {
        val project = getProject()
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

    fun moveScene(fromIndex: Int, toIndex: Int) {
        val project = getProject()
        if (fromIndex !in project.scenes.indices || toIndex !in project.scenes.indices) return
        val scene = project.scenes.removeAt(fromIndex)
        project.scenes.add(toIndex, scene)
        incrementTimelineVersion()
        incrementFrameVersion()
        invalidateCachedTimelineSceneIndex()
        updateCurrentProjectSceneSummary(false)
        scheduleAutosave()
    }

    fun selectSceneDuringPlayback(sceneId: Long) {
        val scene = resolveActiveScene(sceneId) ?: return
        val project = getProject()
        if (scene.id == currentSceneId && project.activeSceneId == scene.id) return
        syncSceneScopedState(
            scene = scene,
            persistSelection = false,
            clearUndoHistory = false,
            markContentChanged = false,
            stopActivePlayback = false
        )
        onActiveSceneChanged(scene.id)
    }

    fun resolveActiveScene(requestedSceneId: Long? = currentSceneId ?: getProject().activeSceneId): Scene? {
        return SceneSelectionResolver.resolveActiveScene(
            scenes = getProject().scenes,
            requestedSceneId = requestedSceneId
        )
    }

    fun syncResolvedActiveSceneIds(scene: Scene) {
        currentSceneId = scene.id
        getProject().activeSceneId = scene.id
    }

    fun recycleProjectBitmaps() {
        getProject().scenes.forEach { scene ->
            recycleSceneBitmaps(scene)
        }
    }

    fun ensureProjectScenesInitialized() {
        val project = getProject()
        if (project.scenes.isEmpty()) {
            project.scenes.add(Scene())
        }
        project.scenes.forEach { scene ->
            ensureSceneBlocksInitialized(scene)
            normalizeSceneBlocks(scene)
        }
        resolveActiveScene(project.activeSceneId)?.let(::syncResolvedActiveSceneIds)
    }

    fun initializeSceneSelection() {
        val selectedScene = resolveActiveScene() ?: return
        syncSceneScopedState(
            scene = selectedScene,
            persistSelection = false,
            clearUndoHistory = false,
            markContentChanged = false
        )
    }

    private fun recycleSceneBitmaps(scene: Scene) {
        scene.blocks.forEach { block ->
            block.frame.layers.forEach { layer ->
                layer.bitmap?.takeIf { !it.isRecycled }?.recycle()
                layer.raster?.recycle()
            }
        }
    }

    private fun getFirstBlockInScene(scene: Scene): TimelineBlock? {
        return scene.blocks
            .sortedWith(compareBy<TimelineBlock> { it.timeIndex }.thenBy { it.laneIndex }.thenBy { it.id })
            .firstOrNull()
    }

    private fun syncSceneScopedState(
        scene: Scene,
        persistSelection: Boolean,
        clearUndoHistory: Boolean,
        markContentChanged: Boolean,
        stopActivePlayback: Boolean = true
    ) {
        if (stopActivePlayback) {
            stopPlayback()
        }
        if (clearUndoHistory) {
            clearUndoRedoStacks()
        }
        syncResolvedActiveSceneIds(scene)
        onActiveSceneChanged(scene.id)
        resetSceneScopedUiState()

        val firstBlock = getFirstBlockInScene(scene)
        setCurrentBlockId(firstBlock?.id)
        setLastFocusedBlockId(firstBlock?.id)
        setCurrentFrameIndex(firstBlock?.timeIndex ?: 0)
        setCurrentSubFrameIndex(0)
        setCurrentLayerIndex(restoreFrameActiveLayer(firstBlock?.frame, 0))
        incrementFrameVersion()
        incrementTimelineVersion()
        if (markContentChanged) {
            incrementContentVersion()
        }
        updateCurrentProjectSceneSummary(persistSelection)
        if (persistSelection) {
            scheduleAutosave()
        }
    }

    private fun cloneScene(source: Scene, nameOverride: String): Scene {
        var nextClipId = System.nanoTime()
        val audioIdMap = LinkedHashMap<Long, Long>(source.audioClips.size)
        val clonedClips = source.audioClips.map { clip ->
            val newId = nextClipId++
            audioIdMap[clip.id] = newId
            clip.copy(id = newId)
        }.toMutableList()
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
                    ),
                    isAudio = block.isAudio,
                    audioClipId = block.audioClipId?.let { audioIdMap[it] },
                    labelColor = block.labelColor
                )
            }
            .toMutableList()
        return Scene(
            name = nameOverride.trim().ifBlank { "${source.name} Copy" },
            blocks = blocks,
            markers = source.markers.map { it.copy(id = System.nanoTime()) }.toMutableList(),
            audioClips = clonedClips,
            cameraKeyframes = source.cameraKeyframes.map { it.copy(id = System.nanoTime()) }.toMutableList(),
            // Sprint2 T-5: duplicate per-scene onion settings
            onionSkinSettings = source.onionSkinSettings.copy()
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
}
