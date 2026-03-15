package com.animation.libelulart.export

import android.content.Context
import com.animation.libelulart.model.AnimationProject

class AnimationExporter(context: Context) {

    private val pngSequenceExporter = PngSequenceExporter(context)
    private val mp4Exporter = Mp4Exporter(context)
    private val gifExporter = GifExporter(context)

    fun export(project: AnimationProject, request: ExportRequest): ExportResult {
        val frames = FrameRenderUtils.renderCompositedFrames(project)
        if (frames.isEmpty()) {
            return ExportResult(success = false, errorMessage = "No se pudieron generar frames")
        }

        return try {
            when (request.format) {
                ExportFormat.PNG_SEQUENCE -> pngSequenceExporter.export(request, frames)
                ExportFormat.MP4_H264 -> mp4Exporter.export(request, frames)
                ExportFormat.GIF -> gifExporter.export(request, frames)
            }
        } finally {
            frames.forEach { if (!it.isRecycled) it.recycle() }
        }
    }
}
