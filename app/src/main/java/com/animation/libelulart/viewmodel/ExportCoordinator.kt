package com.animation.libelulart.viewmodel

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.animation.libelulart.export.AlphaVideoCapability
import com.animation.libelulart.export.AlphaVideoCapabilityProbe
import com.animation.libelulart.export.AnimationExporter
import com.animation.libelulart.export.ExportFormat
import com.animation.libelulart.export.ExportRequestValidator
import com.animation.libelulart.export.ExportSceneScope
import com.animation.libelulart.export.FrameRenderUtils
import com.animation.libelulart.export.PendingExportRequest
import com.animation.libelulart.export.PreparedExportRequest
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.Scene
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Coordinator that encapsulates all export-related logic previously in AnimationViewModel.
 * Manages export state, request preparation, alpha video capability probing,
 * and export execution lifecycle.
 */
class ExportCoordinator(
    private val animationExporter: AnimationExporter,
    private val alphaVideoCapabilityProbe: AlphaVideoCapabilityProbe,
    private val coroutineScope: CoroutineScope,
    private val getProject: () -> AnimationProject,
    private val resolveActiveScene: () -> Scene?,
    private val resolveActiveSceneFallback: (AnimationProject) -> Scene?
) {

    var isExporting by mutableStateOf(false)
        private set

    var lastExportLabel by mutableStateOf<String?>(null)
        private set

    var exportError by mutableStateOf<String?>(null)

    var alphaVideoCapability by mutableStateOf<AlphaVideoCapability>(AlphaVideoCapability.Unknown)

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

        coroutineScope.launch {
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
                    scenes = mutableListOf(scene),
                    activeSceneId = scene.id
                )
            }
            ExportSceneScope.ALL_SCENES -> project
        }
    }
}
