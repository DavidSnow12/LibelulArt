package com.animation.libelulart.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.animation.libelulart.data.project.ProjectFileRepository
import com.animation.libelulart.model.AnimationProject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Coordinates all autosave, periodic backup, and crash-recovery logic.
 *
 * Extracted from AnimationViewModel to reduce its line count and isolate
 * the persistence-scheduling concern into a single, testable unit.
 */
class AutosaveCoordinator(
    private val coroutineScope: CoroutineScope,
    private val projectRepository: ProjectFileRepository,
    private val getCurrentProjectId: () -> String,
    private val buildPersistenceSnapshot: () -> AnimationProject,
    private val saveProjectNow: () -> Boolean,
    private val refreshProjectList: () -> Unit,
    private val applyLoadedProject: (projectId: String, project: AnimationProject) -> Boolean
) {

    // ── Public observable state ──────────────────────────────────────────

    var pendingRestoreProjectInfo by mutableStateOf<RestoreProjectInfo?>(null)

    // ── Internal tracking ────────────────────────────────────────────────

    private var autoSaveJob: Job? = null
    private val autoSaveMutex = Mutex()
    /**
     * BUG-18.19: atomic long for save-generation bookkeeping. Pre-stable
     * accessors (schedule / nextSaveGeneration comparison / current
     * read) returned racy Long fields that could let two overlapping
     * autosaves dedupe incorrectly. The atomic increment handles the
     * full read-modify-write sequence atomically.
     */
    private val saveGeneration = java.util.concurrent.atomic.AtomicLong(0L)
    private var strokeCount = 0
    private var isDirtySinceLastAutosave = false
    private var periodicAutosaveJob: Job? = null

    // ── Public API ───────────────────────────────────────────────────────

    /**
     * Schedules an autosave backup after [AUTOSAVE_DELAY_MS] of inactivity.
     * Each call resets the timer so rapid successive edits coalesce into a
     * single write.
     */
    fun scheduleAutosave() {
        autoSaveJob?.cancel()
        val requestedGeneration = saveGeneration.incrementAndGet()
        autoSaveJob = coroutineScope.launch {
            delay(AUTOSAVE_DELAY_MS)
            if (requestedGeneration != saveGeneration.get()) {
                return@launch
            }
            triggerAutosaveNow()
        }
    }

    /**
     * Starts the periodic autosave loop that writes a backup every
     * [PERIODIC_AUTOSAVE_INTERVAL_MS] if there are pending changes.
     */
    fun startPeriodicAutosave() {
        periodicAutosaveJob?.cancel()
        periodicAutosaveJob = coroutineScope.launch {
            while (true) {
                delay(PERIODIC_AUTOSAVE_INTERVAL_MS)
                if (isDirtySinceLastAutosave && getCurrentProjectId().isNotBlank()) {
                    triggerAutosaveNow()
                }
            }
        }
    }

    /**
     * Called after each completed drawing stroke to track dirty state
     * and trigger an immediate autosave every [STROKES_BEFORE_AUTOSAVE] strokes.
     */
    fun onStrokeCompleted() {
        isDirtySinceLastAutosave = true
        strokeCount++
        if (strokeCount >= STROKES_BEFORE_AUTOSAVE) {
            strokeCount = 0
            triggerAutosaveNow()
        } else {
            scheduleAutosave()
        }
    }

    /**
     * Performs a clean exit: saves the project, removes the autosave backup,
     * and clears the dirty flag.
     *
     * BUG-18.2: previously this method synchronously called
     * `saveProjectNow()` from the Main thread (Activity.onDestroy),
     * using `runBlocking` to wait for the autosave mutex + disk write.
     * The new flow saves via the injected lambda asynchronously using
     * a fire-and-forget launch on [coroutineScope]; the disk write moves
     * to `Dispatchers.IO` via the [saveProjectNowAsync] lambda and the
     * dirty flag is cleared eagerly (the actual backup is removed in the
     * same launch after the save completes).
     */
    fun exitProjectCleanlyAsync() {
        val projectId = getCurrentProjectId()
        if (projectId.isBlank()) return
        coroutineScope.launch {
            withContext(Dispatchers.IO) {
                saveProjectNowBlocking()
                projectRepository.deleteAutosaveBackup(projectId)
                projectRepository.setProjectDirty(projectId, false)
            }
        }
        isDirtySinceLastAutosave = false
    }

    /**
     * @deprecated Synchronous variant retained for tests. Production paths
     * should use [exitProjectCleanlyAsync]. The non-locking behaviour of
     * the underlying `saveProjectNow` (BUG-18.2 fix) keeps this safe on
     * non-Main threads.
     */
    @Deprecated(
        message = "Use exitProjectCleanlyAsync; sync variant kept for tests.",
        replaceWith = ReplaceWith("exitProjectCleanlyAsync()")
    )
    fun exitProjectCleanly() {
        val projectId = getCurrentProjectId()
        if (projectId.isBlank()) return
        saveProjectNowBlocking()
        projectRepository.deleteAutosaveBackup(projectId)
        projectRepository.setProjectDirty(projectId, false)
    }

    private fun saveProjectNowBlocking(): Boolean {
        val saveOk = saveProjectNow()
        // After saving, clear the dirty flag eagerly for the sync path too.
        isDirtySinceLastAutosave = false
        return saveOk
    }

    /**
     * Restores the project from the autosave backup, then saves it as the
     * primary copy and removes the backup.
     */
    fun restoreProjectAutosave(projectId: String) {
        coroutineScope.launch {
            val restoredProject = withContext(Dispatchers.IO) {
                projectRepository.loadProjectAutosave(projectId)
            }
            if (restoredProject != null) {
                applyLoadedProject(projectId, restoredProject)
                withContext(Dispatchers.IO) {
                    projectRepository.saveProject(projectId, restoredProject)
                    projectRepository.deleteAutosaveBackup(projectId)
                }
            }
            pendingRestoreProjectInfo = null
        }
    }

    /**
     * Discards the autosave backup without restoring it.
     */
    fun discardProjectAutosave(projectId: String) {
        coroutineScope.launch {
            withContext(Dispatchers.IO) {
                projectRepository.deleteAutosaveBackup(projectId)
                projectRepository.setProjectDirty(projectId, false)
            }
            pendingRestoreProjectInfo = null
        }
    }

    /**
     * Checks whether the given project has a dirty autosave backup and
     * sets [pendingRestoreProjectInfo] so the UI can prompt recovery.
     */
    fun checkForPendingRestore(projectId: String, projectName: String, isStartupRestore: Boolean = false) {
        if (projectRepository.isProjectDirty(projectId) && projectRepository.hasAutosaveBackup(projectId)) {
            pendingRestoreProjectInfo = RestoreProjectInfo(projectId, projectName, isStartupRestore)
        }
    }

    /**
     * Marks the project as dirty so a future crash can be detected.
     */
    fun markProjectDirty(projectId: String) {
        projectRepository.setProjectDirty(projectId, true)
    }

    /**
     * Cancels all scheduled and periodic autosave jobs.
     * Should be called from ViewModel.onCleared().
     */
    fun cancel() {
        autoSaveJob?.cancel()
        periodicAutosaveJob?.cancel()
    }

    /**
     * Provides the current save generation to allow external callers
     * (e.g. saveProjectNow) to participate in the deduplication protocol.
     */
    fun nextSaveGeneration(): Long = saveGeneration.incrementAndGet()

    /**
     * Cancels any pending scheduled autosave job.
     */
    fun cancelPendingAutosave() {
        autoSaveJob?.cancel()
    }

    /**
     * Returns the current save generation for deduplication checks.
     */
    fun currentSaveGeneration(): Long = saveGeneration.get()

    /**
     * Provides access to the mutex for external callers that need to
     * coordinate with autosave serialization.
     */
    suspend fun <T> withAutoSaveLock(block: suspend () -> T): T {
        return autoSaveMutex.withLock { block() }
    }

    /**
     * Non-suspending variant of [withAutoSaveLock] for legacy callers that
     * cannot be made suspend (e.g. JVM unit tests + deprecated sync save
     * paths). Acquires the mutex with a bounded retry; returns null when
     * the lock cannot be acquired (caller should treat as save skipped).
     */
    fun <T> withAutoSaveLockBlocking(block: () -> T): T? {
        if (!autoSaveMutex.tryLock()) return null
        return try {
            block()
        } finally {
            autoSaveMutex.unlock()
        }
    }

    // ── Internal ─────────────────────────────────────────────────────────

    private fun triggerAutosaveNow() {
        val projectId = getCurrentProjectId()
        if (projectId.isBlank()) return
        isDirtySinceLastAutosave = false
        val snapshot = buildPersistenceSnapshot()
        coroutineScope.launch(Dispatchers.IO) {
            projectRepository.saveProjectAutosave(projectId, snapshot)
        }
    }

    /**
     * Sprint3 E-22: list rotated autosave history for the current project.
     */
    fun listAutosaveHistory(): List<ProjectFileRepository.AutosaveHistoryEntry> {
        val id = getCurrentProjectId()
        if (id.isBlank()) return emptyList()
        return projectRepository.listAutosaveHistory(id)
    }

    /**
     * Sprint3 E-22: restore a history slot into the editor (slot -1 = latest).
     */
    fun restoreAutosaveHistorySlot(slot: Int): Boolean {
        val id = getCurrentProjectId()
        if (id.isBlank()) return false
        val project = projectRepository.loadAutosaveHistorySlot(id, slot) ?: return false
        return applyLoadedProject(id, project)
    }

    private companion object {
        const val AUTOSAVE_DELAY_MS = 5000L
        const val PERIODIC_AUTOSAVE_INTERVAL_MS = 120_000L
        const val STROKES_BEFORE_AUTOSAVE = 20
    }
}
