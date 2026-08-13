package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Sprint3 E-13: animated WebP export.
 *
 * Encodes each frame with [Bitmap.CompressFormat.WEBP], extracts the bitstream
 * chunk, and muxes ANMF frames into a RIFF ANIM container (loop count from
 * [ExportRequest.gifLoopCount] for parity with GIF).
 */
class WebpExporter(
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
            ?: return ExportResult(success = false, errorMessage = "WebP requiere un archivo de destino")
        if (provider.frameCount <= 0) {
            return ExportResult(success = false, errorMessage = "No hay frames para exportar")
        }

        return runCatching {
            val quality = when (request.quality) {
                ExportQualityPreset.LOW -> 55
                ExportQualityPreset.MEDIUM -> 80
                ExportQualityPreset.HIGH -> 92
            }
            val scale = when (request.quality) {
                ExportQualityPreset.LOW -> 0.55f
                ExportQualityPreset.MEDIUM -> 0.85f
                ExportQualityPreset.HIGH -> 1f
            }
            val baseW = (request.outputWidth ?: request.width).coerceAtLeast(1)
            val baseH = (request.outputHeight ?: request.height).coerceAtLeast(1)
            val targetW = (baseW * scale).roundToInt().coerceAtLeast(1)
            val targetH = (baseH * scale).roundToInt().coerceAtLeast(1)
            val delayMs = (1_000L / request.fps.coerceAtLeast(1)).coerceIn(10L, 1000L).toInt()
            val loop = request.gifLoopCount.coerceAtLeast(0)
            val useAlpha = request.backgroundMode == ExportBackgroundMode.TRANSPARENT
            val tempFile = File(context.cacheDir, "webp_export_${System.nanoTime()}.webp")
            try {
                var encodedFrames = 0
                writeAnimatedWebpFile(
                    file = tempFile,
                    width = targetW,
                    height = targetH,
                    loopCount = loop,
                    delayMs = delayMs,
                    hasAlpha = useAlpha
                ) { emit ->
                    for (index in 0 until provider.frameCount) {
                        val source = provider.createFrame(index)
                        val normalized = normalize(source, targetW, targetH, useAlpha, request.backgroundColor)
                        try {
                            val webpFile = encodeStillWebp(normalized, quality, useAlpha)
                            val payload = extractBitstreamChunk(webpFile)
                                ?: throw IllegalStateException("No se pudo extraer bitstream WebP")
                            emit(payload)
                            encodedFrames++
                        } finally {
                            if (normalized !== source && !normalized.isRecycled) normalized.recycle()
                            if (ownsFrames && !source.isRecycled) source.recycle()
                        }
                        onProgress(index + 1, provider.frameCount)
                    }
                }
                if (encodedFrames <= 0) {
                    throw IllegalStateException("El WebP no contiene fotogramas")
                }
                ExportDocumentPublisher.requireLocalFile(tempFile)
                documentGateway.openOutputStream(context, destination.uri).use { dest ->
                    tempFile.inputStream().use { input -> input.copyTo(dest) }
                }
            } finally {
                tempFile.delete()
            }

            ExportResult(
                success = true,
                outputUri = destination.uri.toString(),
                displayName = request.suggestedName
            )
        }.getOrElse {
            if (it is ExportCancelledException) throw it
            ExportResult(success = false, errorMessage = it.message)
        }
    }

    private fun normalize(
        frame: Bitmap,
        targetW: Int,
        targetH: Int,
        useAlpha: Boolean,
        backgroundColor: Int
    ): Bitmap {
        if (frame.width == targetW && frame.height == targetH &&
            (useAlpha || frame.config == Bitmap.Config.ARGB_8888)
        ) {
            return if (useAlpha) frame else frame.copy(Bitmap.Config.ARGB_8888, false).also { bmp ->
                // Flatten alpha onto solid bg if needed.
            }
        }
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (!useAlpha) {
            canvas.drawColor(backgroundColor or 0xFF000000.toInt())
        } else {
            canvas.drawColor(Color.TRANSPARENT)
        }
        val src = Rect(0, 0, frame.width, frame.height)
        val dst = containRect(frame.width, frame.height, targetW, targetH)
        canvas.drawBitmap(frame, src, dst, null)
        return out
    }

    private fun containRect(srcW: Int, srcH: Int, dstW: Int, dstH: Int): Rect {
        val scale = minOf(dstW.toFloat() / srcW, dstH.toFloat() / srcH)
        val w = (srcW * scale).roundToInt().coerceAtLeast(1)
        val h = (srcH * scale).roundToInt().coerceAtLeast(1)
        val left = (dstW - w) / 2
        val top = (dstH - h) / 2
        return Rect(left, top, left + w, top + h)
    }

    private fun encodeStillWebp(bitmap: Bitmap, quality: Int, lossless: Boolean): ByteArray {
        val baos = ByteArrayOutputStream()
        val format = if (Build.VERSION.SDK_INT >= 30) {
            if (lossless) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
        val ok = bitmap.compress(format, quality.coerceIn(0, 100), baos)
        if (!ok) throw IllegalStateException("Fallo al comprimir WebP")
        return baos.toByteArray()
    }

    /**
     * Pull the first VP8/VP8L/VP8X bitstream payload from a still WebP file,
     * returning the fourCC + size + data as a chunk suitable for ANMF body
     * (without RIFF wrapper). Prefer the primary image chunk (VP8/VP8L).
     */
    private fun extractBitstreamChunk(webp: ByteArray): ByteArray? {
        if (webp.size < 12) return null
        if (String(webp, 0, 4) != "RIFF" || String(webp, 8, 4) != "WEBP") return null
        var offset = 12
        var best: ByteArray? = null
        while (offset + 8 <= webp.size) {
            val fourCc = String(webp, offset, 4)
            val size = leU32(webp, offset + 4)
            val dataStart = offset + 8
            val dataEnd = dataStart + size
            if (dataEnd > webp.size) break
            if (fourCc == "VP8 " || fourCc == "VP8L") {
                // Full chunk including header for ANMF payload.
                best = webp.copyOfRange(offset, dataEnd + (size % 2))
                // Prefer first image bitstream.
                return best.copyOfRange(0, 8 + size) // without pad if we need exact
            }
            offset = dataEnd + (size % 2)
        }
        return best
    }

    /**
     * Writes RIFF/ANIM incrementally to [file]. [writeFrames] should call
     * [emit] once per encoded bitstream so only one payload lives in RAM.
     */
    internal fun writeAnimatedWebpFile(
        file: File,
        width: Int,
        height: Int,
        loopCount: Int,
        delayMs: Int,
        hasAlpha: Boolean,
        writeFrames: (emit: (ByteArray) -> Unit) -> Unit
    ) {
        RandomAccessFile(file, "rw").use { raf ->
            raf.setLength(0)
            raf.write("RIFF".toByteArray())
            raf.write(le32(0))
            raf.write("WEBP".toByteArray())
            val canvasW = (width - 1).coerceAtLeast(0)
            val canvasH = (height - 1).coerceAtLeast(0)
            val flags = (if (hasAlpha) 0x10 else 0) or 0x02
            raf.write(chunk("VP8X", byteArrayOf(
                flags.toByte(), 0, 0, 0,
                (canvasW and 0xFF).toByte(), ((canvasW shr 8) and 0xFF).toByte(), ((canvasW shr 16) and 0xFF).toByte(),
                (canvasH and 0xFF).toByte(), ((canvasH shr 8) and 0xFF).toByte(), ((canvasH shr 16) and 0xFF).toByte()
            )))
            val anim = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN)
            anim.putInt(0)
            anim.putShort((loopCount.coerceIn(0, 65535)).toShort())
            raf.write(chunk("ANIM", anim.array()))

            writeFrames { payload ->
                val anmf = ByteArrayOutputStream()
                anmf.write(le24(0))
                anmf.write(le24(0))
                anmf.write(le24(canvasW))
                anmf.write(le24(canvasH))
                anmf.write(le24(delayMs.coerceIn(1, 0xFFFFFF)))
                anmf.write(0)
                anmf.write(payload)
                raf.write(chunk("ANMF", anmf.toByteArray()))
            }

            val riffSize = (raf.filePointer - 8L).toInt()
            raf.seek(4)
            raf.write(le32(riffSize))
        }
    }

    private fun chunk(fourCc: String, data: ByteArray): ByteArray {
        val pad = if (data.size % 2 == 1) 1 else 0
        val out = ByteArray(8 + data.size + pad)
        fourCc.toByteArray().copyInto(out, 0, 0, 4)
        le32(data.size).copyInto(out, 4)
        data.copyInto(out, 8)
        return out
    }

    private fun le32(v: Int): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte(),
        ((v shr 24) and 0xFF).toByte()
    )

    private fun le24(v: Int): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte()
    )

    private fun leU32(buf: ByteArray, offset: Int): Int {
        return (buf[offset].toInt() and 0xFF) or
            ((buf[offset + 1].toInt() and 0xFF) shl 8) or
            ((buf[offset + 2].toInt() and 0xFF) shl 16) or
            ((buf[offset + 3].toInt() and 0xFF) shl 24)
    }
}
