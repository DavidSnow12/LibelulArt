package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.io.FileOutputStream

class PngSequenceExporter(private val context: Context) {

    fun export(request: ExportRequest, frames: List<Bitmap>): ExportResult {
        return runCatching {
            if (frames.isEmpty()) {
                return ExportResult(success = false, errorMessage = "No hay frames para exportar")
            }

            val exportBase = context.getExternalFilesDir(null) ?: context.filesDir
            val root = File(exportBase, "exports")
            val dir = File(root, "${request.projectName}_png_${System.currentTimeMillis()}")
            dir.mkdirs()

            frames.forEachIndexed { index, bitmap ->
                val out = File(dir, "frame_${index.toString().padStart(4, '0')}.png")
                FileOutputStream(out).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
                }
            }

            ExportResult(success = true, outputPath = dir.absolutePath)
        }.getOrElse {
            ExportResult(success = false, errorMessage = it.message)
        }
    }
}
