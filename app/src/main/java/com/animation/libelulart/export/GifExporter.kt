package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap

/**
 * Base de export GIF para Fase 2.
 * Nota: requiere integrar un encoder GIF dedicado en el siguiente paso.
 */
class GifExporter(private val context: Context) {

    fun export(request: ExportRequest, frames: List<Bitmap>): ExportResult {
        if (frames.isEmpty()) {
            return ExportResult(success = false, errorMessage = "No hay frames para exportar")
        }
        return ExportResult(
            success = false,
            errorMessage = "Export GIF base creada. Falta integrar encoder GIF en siguiente iteración."
        )
    }
}
