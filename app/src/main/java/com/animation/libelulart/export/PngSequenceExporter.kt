package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap

class PngSequenceExporter(private val context: Context) {

    fun export(request: ExportRequest, frames: List<Bitmap>): ExportResult {
        return runCatching {
            if (frames.isEmpty()) {
                return ExportResult(success = false, errorMessage = "No hay frames para exportar")
            }

            val destination = request.destination as? ExportDestination.Directory
                ?: return ExportResult(success = false, errorMessage = "La secuencia PNG requiere elegir una carpeta")

            val exportDirUri = DocumentExportUtils.createDirectory(
                context = context,
                parentTreeUri = destination.uri,
                displayName = request.suggestedName
            )

            frames.forEachIndexed { index, bitmap ->
                val fileName = "frame_${(index + 1).toString().padStart(4, '0')}.png"
                val out = DocumentExportUtils.createDocument(
                    context = context,
                    parentDocumentUri = exportDirUri,
                    mimeType = "image/png",
                    displayName = fileName
                )
                DocumentExportUtils.openOutputStream(context, out).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
                }
            }

            ExportResult(
                success = true,
                outputUri = exportDirUri.toString(),
                displayName = request.suggestedName
            )
        }.getOrElse {
            ExportResult(success = false, errorMessage = it.message)
        }
    }
}
