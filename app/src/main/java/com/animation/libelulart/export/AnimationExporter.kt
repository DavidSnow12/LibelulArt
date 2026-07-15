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
    private val appContext = context.applicationContext

    fun export(project: AnimationProject, request: ExportRequest): ExportResult {
        if (request.format == ExportFormat.PNG_SEQUENCE && request.sceneScope == ExportSceneScope.ALL_SCENES) {
            val sceneBatches = FrameRenderUtils.renderSceneFrameBatches(
                project = project,
                backgroundMode = request.backgroundMode,
                backgroundColor = request.backgroundColor
            )
            if (sceneBatches.isEmpty()) {
                return ExportResult(success = false, errorMessage = "No se pudieron generar frames")
            }
            return try {
                pngSequenceExporter.exportSceneBatches(request, sceneBatches)
            } finally {
                sceneBatches.forEach { batch ->
                    batch.frames.forEach { if (!it.isRecycled) it.recycle() }
                }
            }
        }

        val frames = FrameRenderUtils.renderCompositedFrames(
            project = project,
            backgroundMode = request.backgroundMode,
            backgroundColor = request.backgroundColor,
            rangeStart = request.rangeStart,
            rangeEnd = request.rangeEnd
        )
        if (frames.isEmpty()) {
            return ExportResult(success = false, errorMessage = "No se pudieron generar frames")
        }

        // Build the audio mix (only used by MP4 and Alpha MP4) by resolving
        // each AudioClip in the scenes being exported to its on-disk file.
        val requestWithAudio = if (request.format == ExportFormat.MP4_H264 ||
            request.format == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL
        ) {
            val audioMix = resolveAudioMix(
                project = project,
                sceneScope = request.sceneScope,
                projectIdHint = request.audioProjectIdHint
            )
            if (audioMix.isNullOrEmpty()) request
            else request.copy(audioMix = audioMix)
        } else {
            request
        }

        return try {
            when (request.format) {
                ExportFormat.PNG_SEQUENCE -> pngSequenceExporter.export(request, frames)
                ExportFormat.MP4_H264 -> mp4Exporter.export(requestWithAudio, frames)
                ExportFormat.VIDEO_ALPHA_EXPERIMENTAL -> alphaVideoExporter.export(requestWithAudio, frames)
                ExportFormat.GIF -> gifExporter.export(request, frames)
            }
        } finally {
            frames.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    /**
     * Resolves every non-muted AudioClip in the exportable scenes to an
     * [AudioMixClip] pointing at the file on disk inside the project's
     * `audio/` directory. Returns null if none of the clips are available
     * (so the caller can skip the audioMix field entirely and avoid
     * touching the AAC pipeline).
     */
    private fun resolveAudioMix(
        project: AnimationProject,
        sceneScope: ExportSceneScope,
        projectIdHint: String?
    ): List<AudioMixClip>? {
        val scenes: List<Scene> = when (sceneScope) {
            ExportSceneScope.CURRENT_SCENE -> {
                val activeScene = project.scenes.firstOrNull { it.id == project.activeSceneId }
                    ?: project.scenes.firstOrNull()
                    ?: return null
                listOf(activeScene)
            }
            ExportSceneScope.ALL_SCENES -> project.scenes
        }
        val projectsRoot = File(appContext.filesDir, "projects")
        val audioClips = mutableListOf<AudioMixClip>()
        scenes.flatMap { it.audioClips }.forEach { clip ->
            if (clip.muted) return@forEach
            if (clip.fileName.isBlank()) return@forEach
            val resolved = if (!projectIdHint.isNullOrBlank()) {
                File(File(projectsRoot, projectIdHint), "audio").let { audioDir ->
                    File(audioDir, clip.fileName)
                }
            } else {
                findClipFile(projectsRoot, clip.fileName)
            }
            if (resolved != null && resolved.exists()) {
                audioClips.add(
                    AudioMixClip(
                        file = resolved,
                        startSlot = clip.startSlot,
                        startOffsetMs = clip.startOffsetMs,
                        durationMs = clip.durationMs,
                        volume = clip.volume.coerceIn(0f, 1f),
                        muted = clip.muted,
                        loop = clip.loop
                    )
                )
            }
        }
        return audioClips.ifEmpty { null }
    }

    /**
     * Searches every project directory's `audio/` folder for a file with
     * the given [fileName]. The first match wins. This is O(N) over the
     * projects but N is typically small (< 50) and the lookup only runs
     * once per export.
     */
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
