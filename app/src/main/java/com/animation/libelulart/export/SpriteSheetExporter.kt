package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt
// Sprint3 E-14

/**
 * Sprint3 E-14: packs animation frames into a single NxM PNG atlas.
 *
 * Columns: [ExportRequest.spriteColumns] if > 0, else auto √N (rounded up).
 * Each cell is [cellW]×[cellH] from request output size (or source frame size).
 */
class SpriteSheetExporter(
    private val context: Context,
    private val documentGateway: DocumentExportGateway = DocumentExportUtils
) {

    fun export(request: ExportRequest, frames: List<Bitmap>): ExportResult {
        return export(request, bitmapListAsFrameProvider(frames), ownsFrames = false)
    }

    fun export(
        request: ExportRequest,
        provider: ExportFrameProvider,
        ownsFrames: Boolean = true,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): ExportResult {
        val destination = request.destination as? ExportDestination.Document
            ?: return ExportResult(success = false, errorMessage = "Sprite sheet requiere un archivo de destino")
        if (provider.frameCount <= 0) {
            return ExportResult(success = false, errorMessage = "No hay frames para exportar")
        }

        return runCatching {
            val cellW = (request.outputWidth ?: request.width).coerceAtLeast(1)
            val cellH = (request.outputHeight ?: request.height).coerceAtLeast(1)
            val count = provider.frameCount
            val columns = if (request.spriteColumns > 0) {
                request.spriteColumns.coerceIn(1, count)
            } else {
                ceil(sqrt(count.toDouble())).toInt().coerceAtLeast(1)
            }
            val rows = ceil(count.toDouble() / columns).toInt().coerceAtLeast(1)
            val sheetW = cellW * columns
            val sheetH = cellH * rows
            // Soft guard against absurd atlases (e.g. 4K × 200 frames).
            if (sheetW.toLong() * sheetH > 64L * 1024 * 1024) {
                return ExportResult(
                    success = false,
                    errorMessage = "Sprite sheet demasiado grande (${sheetW}x$sheetH). Reduce resolución o rango."
                )
            }

            val useAlpha = request.backgroundMode == ExportBackgroundMode.TRANSPARENT
            val sheet = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sheet)
            if (useAlpha) {
                canvas.drawColor(Color.TRANSPARENT)
            } else {
                canvas.drawColor(request.backgroundColor or 0xFF000000.toInt())
            }
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

            for (index in 0 until count) {
                val frame = provider.createFrame(index)
                try {
                    val col = index % columns
                    val row = index / columns
                    val left = col * cellW
                    val top = row * cellH
                    val src = Rect(0, 0, frame.width, frame.height)
                    val scale = minOf(cellW.toFloat() / frame.width, cellH.toFloat() / frame.height)
                    val dw = (frame.width * scale).roundToInt().coerceAtLeast(1)
                    val dh = (frame.height * scale).roundToInt().coerceAtLeast(1)
                    val dx = left + (cellW - dw) / 2
                    val dy = top + (cellH - dh) / 2
                    canvas.drawBitmap(frame, src, Rect(dx, dy, dx + dw, dy + dh), paint)
                } finally {
                    if (ownsFrames && !frame.isRecycled) frame.recycle()
                }
                onProgress(index + 1, count)
            }

            documentGateway.openOutputStream(context, destination.uri).use { out ->
                if (!sheet.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw IllegalStateException("No se pudo escribir el sprite sheet")
                }
            }
            if (!sheet.isRecycled) sheet.recycle()

            ExportResult(
                success = true,
                outputUri = destination.uri.toString(),
                displayName = request.suggestedName,
                warnings = listOf("Sprite sheet ${columns}x$rows · $count frames · celda ${cellW}x$cellH")
            )
        }.getOrElse {
            ExportResult(success = false, errorMessage = it.message)
        }
    }
}
