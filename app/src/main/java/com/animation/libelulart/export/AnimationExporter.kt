package com.animation.libelulart.export

import android.content.Context
import com.animation.libelulart.model.AnimationProject

class AnimationExporter(context: Context) {

    private val pngSequenceExporter = PngSequenceExporter(context)
    private val mp4Exporter = Mp4Exporter(context)
    private val alphaVideoExporter = AlphaVideoExporter(context)
    private val gifExporter = GifExporter(context)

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

        return try {
            when (request.format) {
                ExportFormat.PNG_SEQUENCE -> pngSequenceExporter.export(request, frames)
                ExportFormat.MP4_H264 -> mp4Exporter.export(request, frames)
                ExportFormat.VIDEO_ALPHA_EXPERIMENTAL -> alphaVideoExporter.export(request, frames)
                ExportFormat.GIF -> gifExporter.export(request, frames)
            }
        } finally {
            frames.forEach { if (!it.isRecycled) it.recycle() }
        }
    }
}
