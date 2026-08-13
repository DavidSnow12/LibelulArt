package com.animation.libelulart.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import com.animation.libelulart.data.project.LibelulartPackager
import com.animation.libelulart.data.project.PackageImportResult
import com.animation.libelulart.data.project.ProjectFileRepository
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.data.project.ProjectSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

/**
 * Coordinator that encapsulates all project persistence and packaging operations.
 * Manages project lists, metadata updates, project loading/saving, and SAF import/export of package files.
 */
class ProjectPersistenceCoordinator(
    private val projectRepository: ProjectFileRepository,
    private val libelulartPackager: LibelulartPackager,
    private val coroutineScope: CoroutineScope,
    private val getProject: () -> AnimationProject,
    private val setProject: (AnimationProject) -> Unit,
    private val getAutosaveCoordinator: () -> AutosaveCoordinator,
    private val getBrushCoordinator: () -> BrushStateCoordinator,
    private val getSceneCoordinator: () -> SceneCoordinator,
    private val stopPlayback: () -> Unit,
    private val clearUndoRedoStacks: () -> Unit,
    private val setCanvasWidth: (Int) -> Unit,
    private val setCanvasHeight: (Int) -> Unit,
    private val incrementFrameVersion: () -> Unit,
    private val incrementTimelineVersion: () -> Unit,
    private val incrementContentVersion: () -> Unit,
    private val clearBlockPreviewVersions: () -> Unit,
    private val defaultCanvasColor: Int
) {

    var currentProjectId by mutableStateOf("")
        internal set

    /**
     * True only after [createNewProject] or [applyLoadedProject] in this
     * process. Home may remember [currentProjectId] for highlighting
     * without hydrating rasters — persist/exit must not write that empty
     * in-memory model over the last official file.
     */
    var hasActiveEditorSession: Boolean = false
        internal set

    var availableProjects by mutableStateOf<List<ProjectSummary>>(emptyList())
        internal set

    var isOpeningProject by mutableStateOf(false)
        internal set

    var packageExportFeedback by mutableStateOf<String?>(null)
        internal set

    var packageImportFeedback by mutableStateOf<String?>(null)
        internal set

    fun clearPackageFeedback() {
        packageExportFeedback = null
        packageImportFeedback = null
    }

    fun createNewProject(
        name: String = "Nuevo Proyecto",
        fps: Int = 8,
        projectWidth: Int = 1920,
        projectHeight: Int = 1080,
        canvasColor: Int = defaultCanvasColor
    ) {
        stopPlayback()
        getSceneCoordinator().recycleProjectBitmaps()
        clearBlockPreviewVersions()
        val newProj = AnimationProject(
            name = name,
            fps = fps.coerceIn(1, 60),
            canvasColor = canvasColor,
            canvasWidth = projectWidth.coerceAtLeast(1),
            canvasHeight = projectHeight.coerceAtLeast(1)
        )
        setProject(newProj)
        getBrushCoordinator().syncBrushFromProject(newProj)
        getSceneCoordinator().ensureProjectScenesInitialized()
        setCanvasWidth(newProj.canvasWidth)
        setCanvasHeight(newProj.canvasHeight)
        getSceneCoordinator().initializeSceneSelection()
        clearUndoRedoStacks()
        incrementFrameVersion()
        incrementTimelineVersion()
        incrementContentVersion()
        currentProjectId = projectRepository.generateProjectId()
        hasActiveEditorSession = true
        @Suppress("DEPRECATION") saveProjectNow()
        projectRepository.setEditorSessionOpen(currentProjectId, true)
        getAutosaveCoordinator().markProjectDirty(currentProjectId)
        getAutosaveCoordinator().clearPendingRestore()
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

    fun loadProjectFrames(
        projectId: String,
        updatedAt: Long,
        maxWidth: Int = 480,
        maxHeight: Int = 270
    ): List<ImageBitmap> {
        return projectRepository.loadProjectFrames(
            projectId = projectId,
            updatedAt = updatedAt,
            maxWidth = maxWidth,
            maxHeight = maxHeight
        )
    }

    suspend fun exportProject(projectId: String, outputStream: OutputStream): Boolean = withContext(Dispatchers.IO) {
        @Suppress("DEPRECATION") saveProjectNow(refreshList = false)
        libelulartPackager.exportProject(projectId, outputStream)
    }

    suspend fun importProject(inputStream: InputStream): Boolean = withContext(Dispatchers.IO) {
        val result = libelulartPackager.importProject(inputStream)
        if (result is PackageImportResult.Success) {
            refreshProjectList()
            true
        } else {
            false
        }
    }

    fun renameProject(name: String) {
        val project = getProject()
        val finalName = name.trim().ifBlank { "Proyecto" }
        project.name = finalName
        incrementFrameVersion()
        updateProjectSummarySnapshot(currentProjectId) {
            it.copy(name = finalName, updatedAt = System.currentTimeMillis())
        }
        if (currentProjectId.isNotBlank() && !projectRepository.renameProject(currentProjectId, finalName)) {
            getAutosaveCoordinator().scheduleAutosave()
        }
    }

    fun updateCurrentProjectCanvasColor(canvasColor: Int) {
        val project = getProject()
        if (project.canvasColor == canvasColor) return
        project.canvasColor = canvasColor
        incrementFrameVersion()
        incrementContentVersion()
        updateProjectSummarySnapshot(currentProjectId) {
            it.copy(canvasColor = canvasColor, updatedAt = System.currentTimeMillis())
        }
        if (currentProjectId.isNotBlank() &&
            !projectRepository.updateProjectMetadata(currentProjectId, project.name, project.fps, canvasColor)
        ) {
            getAutosaveCoordinator().scheduleAutosave()
        }
    }

    fun updateCurrentProjectSettings(
        name: String,
        fps: Int,
        canvasColor: Int
    ) {
        val project = getProject()
        val finalName = name.trim().ifBlank { "Proyecto" }
        val safeFps = fps.coerceIn(1, 60)
        val changed = project.name != finalName || project.fps != safeFps || project.canvasColor != canvasColor
        if (!changed) return

        project.name = finalName
        project.fps = safeFps
        project.canvasColor = canvasColor
        incrementFrameVersion()
        incrementTimelineVersion()
        incrementContentVersion()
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
            getAutosaveCoordinator().scheduleAutosave()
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
        val project = getProject()
        val safeFps = fps.coerceIn(1, 60)
        if (projectId == currentProjectId) {
            project.fps = safeFps
            incrementFrameVersion()
            updateProjectSummarySnapshot(projectId) {
                it.copy(fps = safeFps, updatedAt = System.currentTimeMillis())
            }
            if (currentProjectId.isNotBlank() && !projectRepository.updateProjectFps(currentProjectId, safeFps)) {
                getAutosaveCoordinator().scheduleAutosave()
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

    fun exportProjectPackage(
        projectId: String,
        outputStream: OutputStream,
        onCompleted: ((Boolean) -> Unit)? = null
    ) {
        coroutineScope.launch {
            val saveOk = withContext(Dispatchers.IO) {
                @Suppress("DEPRECATION") saveProjectNow(refreshList = false)
            }
            if (!saveOk) {
                packageExportFeedback = "Error al guardar el proyecto antes de exportar."
                onCompleted?.invoke(false)
                return@launch
            }
            val exportOk = withContext(Dispatchers.IO) {
                libelulartPackager.exportProject(projectId, outputStream)
            }
            packageExportFeedback = if (exportOk) {
                "Proyecto exportado correctamente."
            } else {
                "Error al exportar el proyecto."
            }
            onCompleted?.invoke(exportOk)
        }
    }

    fun importProjectPackage(
        inputStream: InputStream,
        openAfterImport: Boolean = true,
        onCompleted: ((PackageImportResult) -> Unit)? = null
    ) {
        coroutineScope.launch {
            val result = withContext(Dispatchers.IO) {
                libelulartPackager.importProject(inputStream)
            }
            when (result) {
                is PackageImportResult.Success -> {
                    packageImportFeedback = "Proyecto \"${result.projectName}\" importado correctamente."
                    refreshProjectList()
                    if (openAfterImport) {
                        loadProject(result.projectId)
                    }
                }
                is PackageImportResult.Error -> {
                    packageImportFeedback = result.message
                }
            }
            onCompleted?.invoke(result)
        }
    }

    /**
     * Synchronous save. Retained for test compatibility and for callers
     * already on a non-Main thread (e.g. inside `withContext(Dispatchers.IO)`).
     *
     * BUG-18.2: This method previously ran `runBlocking { ... }` on the
     * caller's thread, which blocks the Main looper when invoked from a
     * Compose/UI handler and can produce ANRs. The body is now a plain
     * synchronous write (no `runBlocking`) — callers on the Main thread
     * must switch to [saveProjectNowAsync] to keep the UI responsive.
     */
    @Deprecated(
        message = "Use saveProjectNowAsync on the Main thread; this sync " +
            "variant is kept for JVM tests and IO-context callers.",
        replaceWith = ReplaceWith("saveProjectNowAsync(refreshList, projectToSave)")
    )
    fun saveProjectNow(
        refreshList: Boolean = true,
        projectToSave: AnimationProject = buildPersistenceSnapshot()
    ): Boolean {
        getAutosaveCoordinator().cancelPendingAutosave()
        val requestedGeneration = getAutosaveCoordinator().nextSaveGeneration()
        val ok = getAutosaveCoordinator().withAutoSaveLockBlocking {
            if (requestedGeneration != getAutosaveCoordinator().currentSaveGeneration()) {
                return@withAutoSaveLockBlocking false
            }
            persistProjectSnapshot(projectToSave)
        } ?: false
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
        getAutosaveCoordinator().cancelPendingAutosave()
        val requestedGeneration = getAutosaveCoordinator().nextSaveGeneration()
        coroutineScope.launch {
            val ok = withContext(Dispatchers.IO) {
                getAutosaveCoordinator().withAutoSaveLock {
                    if (requestedGeneration != getAutosaveCoordinator().currentSaveGeneration()) {
                        return@withAutoSaveLock false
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
        val loadedProject = resolveProjectForOpen(projectId) ?: return false
        return applyLoadedProject(projectId, loadedProject)
    }

    fun loadProjectAsync(
        projectId: String,
        onCompleted: ((Boolean) -> Unit)? = null
    ) {
        isOpeningProject = true
        coroutineScope.launch {
            val loadedProject = withContext(Dispatchers.IO) {
                resolveProjectForOpen(projectId)
            }
            val ok = if (loadedProject != null) {
                applyLoadedProject(projectId, loadedProject)
            } else {
                false
            }
            isOpeningProject = false
            onCompleted?.invoke(ok)
        }
    }

    /**
     * Load the official file. A leftover crash autosave is offered via
     * [AutosaveCoordinator.checkForPendingRestore] — never overwrite
     * official until the user confirms Restore.
     */
    private fun resolveProjectForOpen(projectId: String): AnimationProject? {
        projectRepository.loadProject(projectId)?.let { return it }
        if (projectRepository.hasAutosaveBackup(projectId)) {
            return projectRepository.loadProjectAutosave(projectId)
        }
        return null
    }

    fun applyLoadedProject(projectId: String, loadedProject: AnimationProject): Boolean {
        getSceneCoordinator().recycleProjectBitmaps()
        stopPlayback()
        clearUndoRedoStacks()
        clearBlockPreviewVersions()
        setProject(loadedProject)
        getSceneCoordinator().ensureProjectScenesInitialized()
        currentProjectId = projectId
        hasActiveEditorSession = true
        setCanvasWidth(loadedProject.canvasWidth)
        setCanvasHeight(loadedProject.canvasHeight)
        getBrushCoordinator().syncBrushFromProject(loadedProject)
        getSceneCoordinator().initializeSceneSelection()
        incrementFrameVersion()
        incrementTimelineVersion()
        incrementContentVersion()
        // Inspect the previous session lock before marking this one open.
        getAutosaveCoordinator().checkForPendingRestore(projectId, loadedProject.name)
        projectRepository.setLastOpenedProjectId(projectId)
        projectRepository.setEditorSessionOpen(projectId, true)
        return true
    }

    fun persistProjectSnapshot(projectToSave: AnimationProject): Boolean {
        if (!hasActiveEditorSession) return false
        if (currentProjectId.isBlank()) {
            currentProjectId = projectRepository.generateProjectId()
        }
        val ok = projectRepository.saveProject(currentProjectId, projectToSave)
        if (ok) {
            projectRepository.setLastOpenedProjectId(currentProjectId)
        }
        return ok
    }

    fun buildPersistenceSnapshot(): AnimationProject {
        val project = getProject()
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

    fun refreshProjectList() {
        availableProjects = projectRepository.listProjects()
    }

    fun updateProjectSummarySnapshot(
        projectId: String,
        transform: (ProjectSummary) -> ProjectSummary
    ) {
        if (projectId.isBlank()) return
        availableProjects = availableProjects
            .map { summary -> if (summary.id == projectId) transform(summary) else summary }
            .sortedByDescending { it.updatedAt }
    }

    fun updateCurrentProjectSceneSummary(markUpdatedAt: Boolean = true) {
        if (currentProjectId.isBlank()) return
        val activeScene = getSceneCoordinator().getCurrentScene()
        val timestamp = System.currentTimeMillis()
        val project = getProject()
        updateProjectSummarySnapshot(currentProjectId) { summary ->
            summary.copy(
                activeSceneId = activeScene?.id,
                activeSceneName = activeScene?.name ?: "Scene 1",
                sceneCount = project.scenes.size.coerceAtLeast(1),
                updatedAt = if (markUpdatedAt) timestamp else summary.updatedAt
            )
        }
    }
}
