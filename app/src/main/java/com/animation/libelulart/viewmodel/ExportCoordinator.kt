package com.animation.libelulart.viewmodel

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Observer
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.animation.libelulart.export.AlphaVideoCapability
import com.animation.libelulart.export.AlphaVideoCapabilityProbe
import com.animation.libelulart.export.AnimationExporter
import com.animation.libelulart.export.ExportFormat
import com.animation.libelulart.export.ExportRequestValidator
import com.animation.libelulart.export.ExportSceneScope
import com.animation.libelulart.export.ExportSessionStore
import com.animation.libelulart.export.ExportWorker
import com.animation.libelulart.export.FrameRenderUtils
import com.animation.libelulart.export.PendingExportRequest
import com.animation.libelulart.export.PreparedExportRequest
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.Scene
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Coordinator that encapsulates all export-related logic previously in AnimationViewModel.
 * Manages export state, request preparation, alpha video capability probing,
 * and export execution lifecycle.
 *
 * Sprint3 E-1: exports run via [ExportWorker] (WorkManager + foreground
 * notification) with progress and cancel support.
 */
class ExportCoordinator(
    private val animationExporter: AnimationExporter,
    private val alphaVideoCapabilityProbe: AlphaVideoCapabilityProbe,
    private val coroutineScope: CoroutineScope,
    private val getProject: () -> AnimationProject,
    private val resolveActiveScene: () -> Scene?,
    private val resolveActiveSceneFallback: (AnimationProject) -> Scene?,
    private val getAppContext: () -> android.content.Context? = { null }
) {

    var isExporting by mutableStateOf(false)
        private set

    var lastExportLabel by mutableStateOf<String?>(null)
        private set

    var exportError by mutableStateOf<String?>(null)

    /** Sprint3 E-3: last non-fatal export warnings (audio missing, etc.). */
    var lastExportWarnings by mutableStateOf<List<String>>(emptyList())
        private set

    /** Sprint3 E-1: 0..1 export progress for UI. */
    var exportProgress by mutableFloatStateOf(0f)
        private set

    /** Sprint3 E-1: short status under the progress indicator. */
    var exportStatus by mutableStateOf<String?>(null)
        private set

    var alphaVideoCapability by mutableStateOf<AlphaVideoCapability>(AlphaVideoCapability.Unknown)

    /** Sprint3 E-9: last successful pending request for Quick Export. */
    var lastPendingExportRequest by mutableStateOf<PendingExportRequest?>(null)
        private set

    /**
     * Sprint3 E-23: last successful export document/folder URI (content://)
     * for share / open-with cloud providers (Drive, Dropbox via SAF).
     */
    var lastExportOutputUri by mutableStateOf<Uri?>(null)
        private set

    var lastExportMimeType by mutableStateOf<String?>(null)
        private set

    /** When true, UI should offer share sheet after a successful export. */
    var offerShareAfterExport by mutableStateOf(false)
        private set

    private var activeSessionId: String? = null
    private var workInfoObserver: Observer<List<WorkInfo>>? = null
    private var inProcessExportJob: Job? = null
    private val cancelRequested = AtomicBoolean(false)

    fun getExportFrameCount(sceneScope: ExportSceneScope): Int {
        val exportProject = buildExportProject(sceneScope)
        return FrameRenderUtils.getTotalSlots(exportProject).coerceAtLeast(1)
    }

    fun prepareExport(request: PendingExportRequest): PreparedExportRequest? {
        exportError = null
        lastExportWarnings = emptyList()
        val project = getProject()
        // Sprint3 E-4: always attach storage project id for audio resolution.
        val withProjectId = request.copy(
            audioProjectIdHint = request.audioProjectIdHint?.takeIf { it.isNotBlank() }
                ?: project.id.toString(),
            sourceFps = request.sourceFps.takeIf { it > 0 } ?: project.fps
        )
        val resolvedRequest = when {
            withProjectId.format == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL &&
                alphaVideoCapability is AlphaVideoCapability.Supported -> {
                val capability = alphaVideoCapability as AlphaVideoCapability.Supported
                withProjectId.copy(
                    videoCodecName = capability.codecName,
                    videoColorFormat = capability.colorFormat
                )
            }
            withProjectId.format == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL &&
                alphaVideoCapability is AlphaVideoCapability.Checking -> {
                exportError = "Todavia se esta comprobando la compatibilidad de MP4 Transparente"
                return null
            }
            withProjectId.format == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL &&
                alphaVideoCapability is AlphaVideoCapability.Unsupported -> {
                exportError = (alphaVideoCapability as AlphaVideoCapability.Unsupported).reason
                return null
            }
            withProjectId.format == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL -> {
                exportError = "Este dispositivo no soporta exportacion MP4 con transparencia real"
                return null
            }
            else -> withProjectId
        }
        val exportProject = buildExportProject(resolvedRequest.sceneScope)
        val totalFrames = FrameRenderUtils.getTotalSlots(exportProject)
        return ExportRequestValidator.prepare(resolvedRequest, totalFrames)
            .onSuccess {
                // Sprint3 E-9: remember for Quick Export
                lastPendingExportRequest = withProjectId
                persistLastRequest(withProjectId)
            }
            .onFailure { error ->
                exportError = error.message ?: "No se pudo preparar la exportación"
            }
            .getOrNull()
    }

    fun startExport(request: PreparedExportRequest, destinationUri: Uri) {
        if (isExporting) return
        val context = getAppContext()
        if (context == null) {
            exportError = "Contexto no disponible para exportar"
            return
        }

        val finalizedRequest = ExportRequestValidator.finalize(request, destinationUri)
            .onFailure { error ->
                exportError = error.message ?: "Destino de exportación inválido"
            }
            .getOrNull()
            ?: return

        // Persist write access for the worker after the activity may pause.
        // Sprint3 E-23: also remembers tree URIs so Drive/cloud folders stay usable.
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(destinationUri, flags)
            rememberCloudDestination(context, destinationUri, request.destinationKind.name)
        }

        val sceneScope = request.sceneScope
        cancelRequested.set(false)
        inProcessExportJob?.cancel()
        isExporting = true
        exportError = null
        lastExportLabel = null
        lastExportWarnings = emptyList()
        exportProgress = 0f
        exportStatus = "Preparando…"

        // Encode in-process so the SAF write grant stays valid. WorkManager
        // can finish "successfully" after losing the session or URI access
        // and leave an empty document.
        inProcessExportJob = coroutineScope.launch {
            val result = try {
                withContext(Dispatchers.Default) {
                    val exportProject = buildExportProject(sceneScope)
                    animationExporter.export(
                        project = exportProject,
                        request = finalizedRequest,
                        onProgress = { fraction, status ->
                            coroutineScope.launch(Dispatchers.Main.immediate) {
                                exportProgress = fraction.coerceIn(0f, 1f)
                                exportStatus = status
                            }
                        },
                        isCancelled = { cancelRequested.get() }
                    )
                }
            } catch (_: com.animation.libelulart.export.ExportCancelledException) {
                exportError = "Exportación cancelada"
                isExporting = false
                exportStatus = null
                return@launch
            } catch (error: Throwable) {
                exportError = error.message ?: "Error exportando"
                isExporting = false
                exportStatus = null
                return@launch
            }

            lastExportWarnings = result.warnings
            if (result.success) {
                lastExportLabel = result.displayName
                lastExportOutputUri = result.outputUri?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                lastExportMimeType = request.format.mimeType
                offerShareAfterExport = lastExportOutputUri != null
                exportProgress = 1f
                exportStatus = "Listo"
                if (result.warnings.isNotEmpty()) {
                    exportError = "Exportado: ${result.warnings.take(2).joinToString("; ")}"
                }
            } else {
                exportError = result.errorMessage ?: "Error exportando"
                exportStatus = null
            }
            isExporting = false
        }
    }

    fun cancelExport() {
        cancelRequested.set(true)
        inProcessExportJob?.cancel()
        val context = getAppContext()
        activeSessionId?.let { ExportSessionStore.requestCancel(it) }
        if (context != null) {
            runCatching {
                WorkManager.getInstance(context).cancelUniqueWork(ExportWorker.UNIQUE_WORK_NAME)
            }
        }
        exportStatus = "Cancelando…"
    }

    private fun observeExportWork(workManager: WorkManager) {
        // Drop previous observer to avoid double-callbacks.
        workInfoObserver?.let { prev ->
            runCatching {
                workManager.getWorkInfosForUniqueWorkLiveData(ExportWorker.UNIQUE_WORK_NAME)
                    .removeObserver(prev)
            }
        }
        val liveData = workManager.getWorkInfosForUniqueWorkLiveData(ExportWorker.UNIQUE_WORK_NAME)
        val observer = Observer<List<WorkInfo>> { infos ->
            val info = infos.firstOrNull() ?: return@Observer
            val progress = info.progress.getInt(ExportWorker.KEY_PROGRESS, -1)
            if (progress >= 0) {
                exportProgress = progress / 100f
            }
            info.progress.getString(ExportWorker.KEY_STATUS)?.let { exportStatus = it }

            when (info.state) {
                WorkInfo.State.SUCCEEDED -> {
                    lastExportLabel = info.outputData.getString(ExportWorker.KEY_DISPLAY_NAME)
                    val warningsRaw = info.outputData.getString(ExportWorker.KEY_WARNINGS).orEmpty()
                    lastExportWarnings = warningsRaw.lines().filter { it.isNotBlank() }
                    if (lastExportWarnings.isNotEmpty()) {
                        exportError = "Exportado con avisos: ${lastExportWarnings.take(2).joinToString("; ")}"
                    }
                    val outUriRaw = info.outputData.getString(ExportWorker.KEY_OUTPUT_URI).orEmpty()
                    lastExportOutputUri = outUriRaw.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                    lastExportMimeType = info.outputData.getString(ExportWorker.KEY_MIME)
                        ?.takeIf { it.isNotBlank() }
                    offerShareAfterExport = lastExportOutputUri != null
                    exportProgress = 1f
                    exportStatus = "Listo"
                    isExporting = false
                    activeSessionId = null
                }
                WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> {
                    val err = info.outputData.getString(ExportWorker.KEY_ERROR)
                        ?: if (info.state == WorkInfo.State.CANCELLED) "Exportación cancelada" else "Error exportando"
                    exportError = err
                    val warningsRaw = info.outputData.getString(ExportWorker.KEY_WARNINGS).orEmpty()
                    lastExportWarnings = warningsRaw.lines().filter { it.isNotBlank() }
                    isExporting = false
                    exportStatus = null
                    activeSessionId?.let { ExportSessionStore.discard(it) }
                    activeSessionId = null
                }
                WorkInfo.State.RUNNING, WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> {
                    isExporting = true
                }
            }
        }
        workInfoObserver = observer
        liveData.observeForever(observer)
    }

    /** Sprint3 E-9: restore last pending request for this project if any. */
    fun restoreLastPendingExportRequest(): PendingExportRequest? {
        lastPendingExportRequest?.let { return it }
        val projectId = getProject().id.toString()
        val prefs = getAppContext()?.getSharedPreferences(PREFS_LAST_EXPORT, android.content.Context.MODE_PRIVATE)
            ?: return null
        val formatName = prefs.getString(keyFormat(projectId), null) ?: return null
        val format = runCatching { ExportFormat.valueOf(formatName) }.getOrNull() ?: return null
        val restored = PendingExportRequest(
            format = format,
            projectName = getProject().name,
            sceneScope = runCatching {
                ExportSceneScope.valueOf(prefs.getString(keyScope(projectId), ExportSceneScope.CURRENT_SCENE.name)!!)
            }.getOrDefault(ExportSceneScope.CURRENT_SCENE),
            fps = prefs.getInt(keyFps(projectId), getProject().fps).coerceIn(1, 60),
            width = getProject().canvasWidth,
            height = getProject().canvasHeight,
            quality = runCatching {
                com.animation.libelulart.export.ExportQualityPreset.valueOf(
                    prefs.getString(keyQuality(projectId), com.animation.libelulart.export.ExportQualityPreset.MEDIUM.name)!!
                )
            }.getOrDefault(com.animation.libelulart.export.ExportQualityPreset.MEDIUM),
            outputWidth = prefs.getInt(keyOutW(projectId), -1).takeIf { it > 0 },
            outputHeight = prefs.getInt(keyOutH(projectId), -1).takeIf { it > 0 },
            audioProjectIdHint = projectId,
            sourceFps = getProject().fps
        )
        lastPendingExportRequest = restored
        return restored
    }

    private fun persistLastRequest(request: PendingExportRequest) {
        val prefs = getAppContext()?.getSharedPreferences(PREFS_LAST_EXPORT, android.content.Context.MODE_PRIVATE)
            ?: return
        val projectId = request.audioProjectIdHint?.takeIf { it.isNotBlank() } ?: getProject().id.toString()
        prefs.edit()
            .putString(keyFormat(projectId), request.format.name)
            .putString(keyScope(projectId), request.sceneScope.name)
            .putInt(keyFps(projectId), request.fps)
            .putString(keyQuality(projectId), request.quality.name)
            .putInt(keyOutW(projectId), request.outputWidth ?: -1)
            .putInt(keyOutH(projectId), request.outputHeight ?: -1)
            .apply()
    }

    private fun keyFormat(id: String) = "format_$id"
    private fun keyScope(id: String) = "scope_$id"
    private fun keyFps(id: String) = "fps_$id"
    private fun keyQuality(id: String) = "quality_$id"
    private fun keyOutW(id: String) = "outW_$id"
    private fun keyOutH(id: String) = "outH_$id"

    private companion object {
        const val PREFS_LAST_EXPORT = "libelulart_last_export"
        /** Sprint3 E-23: remembered SAF tree (Drive / cloud folders). */
        const val PREFS_CLOUD = "libelulart_cloud_export"
        const val KEY_CLOUD_TREE = "cloud_tree_uri"
    }

    /**
     * Sprint3 E-23: build a system share/open intent for the last export
     * so the user can push it to Drive, Gmail, Nearby, etc. without an SDK.
     */
    fun buildShareLastExportIntent(): Intent? {
        val uri = lastExportOutputUri ?: return null
        val mime = lastExportMimeType?.takeIf { it.isNotBlank() } ?: "*/*"
        return Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, lastExportLabel ?: "LibelulArt export")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun dismissShareOffer() {
        offerShareAfterExport = false
    }

    /** Last remembered cloud/SAF tree for directory exports (nullable). */
    fun lastCloudTreeUri(): Uri? {
        val context = getAppContext() ?: return null
        val prefs = context.getSharedPreferences(PREFS_CLOUD, android.content.Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_CLOUD_TREE, null) ?: return null
        return runCatching { Uri.parse(raw) }.getOrNull()
    }

    private fun rememberCloudDestination(
        context: android.content.Context,
        uri: Uri,
        destinationKind: String
    ) {
        // Tree URIs (folders) are the reusable "cloud root"; document URIs still
        // get persistable permission above for re-open.
        if (!destinationKind.contains("DIRECTORY", ignoreCase = true) &&
            !uri.toString().contains("/tree/")
        ) {
            return
        }
        context.getSharedPreferences(PREFS_CLOUD, android.content.Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CLOUD_TREE, uri.toString())
            .apply()
    }

    fun onExportDestinationCancelled() {
        if (isExporting) return
        exportError = null
    }

    fun clearExportFeedback() {
        exportError = null
        lastExportLabel = null
        lastExportWarnings = emptyList()
        exportProgress = 0f
        exportStatus = null
        offerShareAfterExport = false
    }

    fun ensureAlphaVideoCapability() {
        if (alphaVideoCapability is AlphaVideoCapability.Checking ||
            alphaVideoCapability is AlphaVideoCapability.Supported ||
            alphaVideoCapability is AlphaVideoCapability.Unsupported
        ) {
            return
        }

        alphaVideoCapability = AlphaVideoCapability.Checking
        coroutineScope.launch {
            alphaVideoCapability = withContext(Dispatchers.IO) {
                alphaVideoCapabilityProbe.probe()
            }
        }
    }

    private fun buildExportProject(sceneScope: ExportSceneScope): AnimationProject {
        val project = getProject()
        return when (sceneScope) {
            ExportSceneScope.CURRENT_SCENE -> {
                val scene = resolveActiveScene()
                    ?: resolveActiveSceneFallback(project)
                    ?: Scene()
                project.copy(
                    scenes = mutableListOf(scene.deepCopy()),
                    activeSceneId = scene.id
                )
            }
            ExportSceneScope.ALL_SCENES -> project.deepCopyForExport()
        }
    }
}
