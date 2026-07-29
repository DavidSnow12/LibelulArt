package com.animation.libelulart.export

import android.content.Context
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.Scene
import java.io.File

class AnimationExporter(context: Context) {

    private val pngSequenceExporter = PngSequenceExporter(context)
    private val mp4Exporter = Mp4Exporter(context)
    private val alphaVideoExporter = AlphaVideoExporter(context)
    private val gifExporter = GifExporter(context)
    private val webpExporter = WebpExporter(context)
    private val spriteSheetExporter = SpriteSheetExporter(context)
    private val exportBundleExporter = ExportBundleExporter(context)
    private val lottieExporter = LottieExporter(context)
    private val appContext = context.applicationContext

    /**
     * @param onProgress fraction 0..1 + status label (Sprint3 E-1).
     * @param isCancelled when true mid-export, throws [ExportCancelledException].
     */
    fun export(
        project: AnimationProject,
        request: ExportRequest,
        onProgress: (fraction: Float, status: String) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): ExportResult {
        fun checkCancel() {
            if (isCancelled()) throw ExportCancelledException()
        }
        val warnings = mutableListOf<String>()
        onProgress(0.02f, "Preparando…")
        checkCancel()

        if (request.format == ExportFormat.PNG_SEQUENCE && request.sceneScope == ExportSceneScope.ALL_SCENES) {
            onProgress(0.1f, "Renderizando escenas…")
            val sceneBatches = FrameRenderUtils.renderSceneFrameBatches(
                project = project,
                backgroundMode = request.backgroundMode,
                backgroundColor = request.backgroundColor
            )
            if (sceneBatches.isEmpty()) {
                return ExportResult(success = false, errorMessage = "No se pudieron generar frames")
            }
            return try {
                checkCancel()
                onProgress(0.55f, "Escribiendo PNG…")
                pngSequenceExporter.exportSceneBatches(request, sceneBatches).also {
                    onProgress(1f, "Listo")
                }
            } finally {
                sceneBatches.forEach { batch ->
                    batch.frames.forEach { if (!it.isRecycled) it.recycle() }
                }
            }
        }

        // Sprint3 E-10: multi-scene bundle has its own provider loop.
        if (request.format == ExportFormat.EXPORT_BUNDLE) {
            return exportBundleExporter.export(
                project = project,
                request = request,
                onProgress = onProgress,
                isCancelled = isCancelled
            )
        }

        // Sprint3 E-20: Lottie JSON does not need raster frames.
        if (request.format == ExportFormat.LOTTIE_JSON) {
            onProgress(0.2f, "Generando Lottie…")
            val withMeta = enrichRequestMetadata(request, project)
            val result = lottieExporter.export(project, withMeta)
            onProgress(1f, "Listo")
            return result
        }

        // Sprint3 E-4: always resolve audio via storage project id (string folder name).
        val projectId = request.audioProjectIdHint?.takeIf { it.isNotBlank() }
            ?: project.id.toString()
        val (audioMix, audioWarnings) = if (
            request.format == ExportFormat.MP4_H264 ||
            request.format == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL
        ) {
            resolveAudioMixWithWarnings(
                project = project,
                sceneScope = request.sceneScope,
                projectIdHint = projectId
            )
        } else {
            null to emptyList()
        }
        warnings.addAll(audioWarnings)

        val sourceFps = request.sourceFps.takeIf { it > 0 } ?: project.fps.coerceAtLeast(1)
        val outputFps = request.fps.coerceAtLeast(1)

        // Sprint3 E-12: map timeline markers → presentation times for MP4 sidecar.
        val chapters = if (
            request.format == ExportFormat.MP4_H264 ||
            request.format == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL
        ) {
            ExportChapterBuilder.build(
                project = project,
                rangeStart = request.rangeStart,
                rangeEnd = request.rangeEnd,
                sourceFps = sourceFps,
                outputFps = outputFps
            )
        } else {
            emptyList()
        }

        val requestWithAudio = enrichRequestMetadata(
            if (audioMix.isNullOrEmpty()) {
                request.copy(audioProjectIdHint = projectId, chapters = chapters)
            } else {
                request.copy(
                    audioMix = audioMix,
                    audioProjectIdHint = projectId,
                    chapters = chapters
                )
            },
            project
        )

        // Sprint3 E-6: stream frames for video formats; GIF/PNG still use list
        // for encoders that need random access / multi-pass.
        val provider = FrameRenderUtils.createFrameProvider(
            project = project,
            backgroundMode = request.backgroundMode,
            backgroundColor = request.backgroundColor,
            rangeStart = request.rangeStart,
            rangeEnd = request.rangeEnd,
            outputFps = outputFps,
            sourceFps = sourceFps
        )
        if (provider.frameCount <= 0) {
            return ExportResult(
                success = false,
                errorMessage = "No se pudieron generar frames",
                warnings = warnings
            )
        }

        checkCancel()
        onProgress(0.08f, "Codificando…")

        val result = when (request.format) {
            ExportFormat.PNG_SEQUENCE -> {
                val frames = materialize(provider) { done, total ->
                    checkCancel()
                    onProgress(0.1f + 0.7f * done / total.coerceAtLeast(1), "PNG $done/$total")
                }
                try {
                    onProgress(0.85f, "Escribiendo PNG…")
                    pngSequenceExporter.export(requestWithAudio, frames)
                } finally {
                    frames.forEach { if (!it.isRecycled) it.recycle() }
                }
            }
            ExportFormat.MP4_H264 -> mp4Exporter.export(
                request = requestWithAudio,
                provider = provider,
                onProgress = { done, total ->
                    checkCancel()
                    onProgress(0.1f + 0.85f * done / total.coerceAtLeast(1), "MP4 $done/$total")
                },
                isCancelled = isCancelled
            )
            ExportFormat.VIDEO_ALPHA_EXPERIMENTAL -> {
                val frames = materialize(provider) { done, total ->
                    checkCancel()
                    onProgress(0.1f + 0.6f * done / total.coerceAtLeast(1), "Frames $done/$total")
                }
                try {
                    onProgress(0.75f, "Codificando Alpha…")
                    alphaVideoExporter.export(requestWithAudio, frames)
                } finally {
                    frames.forEach { if (!it.isRecycled) it.recycle() }
                }
            }
            ExportFormat.GIF -> {
                val frames = materialize(provider) { done, total ->
                    checkCancel()
                    onProgress(0.1f + 0.7f * done / total.coerceAtLeast(1), "GIF $done/$total")
                }
                try {
                    onProgress(0.85f, "Escribiendo GIF…")
                    gifExporter.export(requestWithAudio, frames)
                } finally {
                    frames.forEach { if (!it.isRecycled) it.recycle() }
                }
            }
            ExportFormat.WEBP_ANIMATED -> {
                val frames = materialize(provider) { done, total ->
                    checkCancel()
                    onProgress(0.1f + 0.7f * done / total.coerceAtLeast(1), "WebP $done/$total")
                }
                try {
                    onProgress(0.85f, "Escribiendo WebP…")
                    webpExporter.export(requestWithAudio, frames)
                } finally {
                    frames.forEach { if (!it.isRecycled) it.recycle() }
                }
            }
            ExportFormat.SPRITE_SHEET -> {
                val frames = materialize(provider) { done, total ->
                    checkCancel()
                    onProgress(0.1f + 0.7f * done / total.coerceAtLeast(1), "Sprite $done/$total")
                }
                try {
                    onProgress(0.85f, "Escribiendo sprite sheet…")
                    spriteSheetExporter.export(requestWithAudio, frames)
                } finally {
                    frames.forEach { if (!it.isRecycled) it.recycle() }
                }
            }
            ExportFormat.EXPORT_BUNDLE -> {
                // Handled above; keep branch for exhaustiveness.
                exportBundleExporter.export(project, requestWithAudio, onProgress, isCancelled)
            }
            ExportFormat.LOTTIE_JSON -> lottieExporter.export(project, requestWithAudio)
        }
        checkCancel()
        // Sprint3 E-24: metadata sidecars for document destinations.
        val withMeta = if (result.success && result.outputUri != null) {
            val dest = requestWithAudio.destination
            if (dest is ExportDestination.Document) {
                val meta = ExportSettingsResolver.resolvedExportMetadata(
                    requestWithAudio,
                    project.name
                )
                val side = ExportMetadataWriter.writeSidecars(
                    context = appContext,
                    primaryUri = dest.uri,
                    suggestedName = requestWithAudio.suggestedName,
                    meta = meta,
                    extra = mapOf(
                        "exportFormat" to requestWithAudio.format.name,
                        "fps" to requestWithAudio.fps,
                        "width" to (requestWithAudio.outputWidth ?: requestWithAudio.width),
                        "height" to (requestWithAudio.outputHeight ?: requestWithAudio.height)
                    )
                )
                result.copy(warnings = result.warnings + side.warnings + listOfNotNull(
                    side.jsonPath?.let { "Meta JSON: $it" },
                    side.xmpPath?.let { "XMP: $it" }
                ))
            } else {
                result
            }
        } else {
            result
        }
        onProgress(1f, "Listo")
        return if (warnings.isEmpty()) {
            withMeta
        } else {
            withMeta.copy(warnings = withMeta.warnings + warnings)
        }
    }

    /** Sprint3 E-24: fill blank metadata fields from [AnimationProject.metadata]. */
    private fun enrichRequestMetadata(
        request: ExportRequest,
        project: AnimationProject
    ): ExportRequest {
        val m = project.metadata
        return request.copy(
            metadataTitle = request.metadataTitle.ifBlank { m.title.ifBlank { project.name } },
            metadataAuthor = request.metadataAuthor.ifBlank { m.author },
            metadataLicense = request.metadataLicense.ifBlank { m.license },
            metadataDescription = request.metadataDescription.ifBlank { m.description },
            metadataCopyright = request.metadataCopyright.ifBlank { m.copyright }
        )
    }

    private fun materialize(
        provider: ExportFrameProvider,
        onFrame: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): List<android.graphics.Bitmap> {
        val total = provider.frameCount
        return List(total) { index ->
            onFrame(index + 1, total)
            provider.createFrame(index)
        }
    }

    /**
     * Sprint3 E-3/E-4: resolve clips with mandatory projectId and structured
     * warnings when files are missing (no silent drop).
     */
    private fun resolveAudioMixWithWarnings(
        project: AnimationProject,
        sceneScope: ExportSceneScope,
        projectIdHint: String
    ): Pair<List<AudioMixClip>?, List<String>> {
        val scenes: List<Scene> = when (sceneScope) {
            ExportSceneScope.CURRENT_SCENE -> {
                val activeScene = project.scenes.firstOrNull { it.id == project.activeSceneId }
                    ?: project.scenes.firstOrNull()
                    ?: return null to emptyList()
                listOf(activeScene)
            }
            ExportSceneScope.ALL_SCENES -> project.scenes
        }
        val projectsRoot = File(appContext.filesDir, "projects")
        val audioDir = File(File(projectsRoot, projectIdHint), "audio")
        val audioClips = mutableListOf<AudioMixClip>()
        val warnings = mutableListOf<String>()
        scenes.flatMap { it.audioClips }.forEach { clip ->
            if (clip.muted) return@forEach
            if (clip.fileName.isBlank()) {
                warnings.add("Clip de audio sin archivo: ${clip.name.ifBlank { clip.id.toString() }}")
                return@forEach
            }
            val resolved = File(audioDir, clip.fileName)
            if (!resolved.exists()) {
                // Fallback search only when the mandatory project dir misses the file.
                val fallback = findClipFile(projectsRoot, clip.fileName)
                if (fallback == null) {
                    warnings.add("Audio no encontrado: ${clip.name.ifBlank { clip.fileName }}")
                    return@forEach
                }
                warnings.add("Audio resuelto por búsqueda: ${clip.fileName}")
                audioClips.add(
                    AudioMixClip(
                        file = fallback,
                        startSlot = clip.startSlot,
                        startOffsetMs = clip.startOffsetMs,
                        durationMs = clip.durationMs,
                        volume = clip.volume.coerceIn(0f, 1f),
                        muted = clip.muted,
                        loop = clip.loop,
                        // Sprint3 E-16: soft default fades when clip has none.
                        fadeInMs = clip.fadeInMs.coerceAtLeast(0L).takeIf { it > 0 } ?: 40L,
                        fadeOutMs = clip.fadeOutMs.coerceAtLeast(0L).takeIf { it > 0 } ?: 40L
                    )
                )
                return@forEach
            }
            audioClips.add(
                AudioMixClip(
                    file = resolved,
                    startSlot = clip.startSlot,
                    startOffsetMs = clip.startOffsetMs,
                    durationMs = clip.durationMs,
                    volume = clip.volume.coerceIn(0f, 1f),
                    muted = clip.muted,
                    loop = clip.loop,
                    fadeInMs = clip.fadeInMs.coerceAtLeast(0L).takeIf { it > 0 } ?: 40L,
                    fadeOutMs = clip.fadeOutMs.coerceAtLeast(0L).takeIf { it > 0 } ?: 40L
                )
            )
        }
        return (audioClips.ifEmpty { null }) to warnings
    }

    private fun findClipFile(projectsRoot: File, fileName: String): File? {
        if (!projectsRoot.exists()) return null
        val dirs = projectsRoot.listFiles { f -> f.isDirectory } ?: return null
        for (dir in dirs) {
            val candidate = File(File(dir, "audio"), fileName)
            if (candidate.exists()) return candidate
        }
        return null
    }
}
