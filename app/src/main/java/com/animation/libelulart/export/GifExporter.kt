package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.squareup.gifencoder.FloydSteinbergDitherer
import com.squareup.gifencoder.GifEncoder
import com.squareup.gifencoder.ImageOptions
import com.squareup.gifencoder.MedianCutQuantizer
import com.squareup.gifencoder.NearestColorDitherer
import com.squareup.gifencoder.TransparentGifEncoder
import com.squareup.gifencoder.UniformQuantizer
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

class GifExporter(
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
            ?: return ExportResult(success = false, errorMessage = "El GIF requiere elegir un archivo de destino")
        if (provider.frameCount <= 0) {
            return ExportResult(success = false, errorMessage = "No hay frames para exportar")
        }

        return runCatching {
            val startNs = System.nanoTime()
            val scale = ExportSettingsResolver.gifScaleFor(request.quality)
            val baseWidth = (request.outputWidth ?: request.width).coerceAtLeast(1)
            val baseHeight = (request.outputHeight ?: request.height).coerceAtLeast(1)
            val scaledWidth = (baseWidth * scale).roundToInt().coerceAtLeast(1)
            val scaledHeight = (baseHeight * scale).roundToInt().coerceAtLeast(1)
            val maxLongSide = ExportSettingsResolver.gifMaxLongSideFor(request.quality)
            val (targetWidth, targetHeight) = clampDimensionsByLongSide(
                width = scaledWidth,
                height = scaledHeight,
                maxLongSide = maxLongSide
            )
            val frameDelayMs = (1_000L / request.fps.coerceAtLeast(1)).coerceAtLeast(20L)
            val pixelCount = targetWidth * targetHeight
            val qualityProfile = resolveQualityProfile(
                quality = request.quality,
                pixelCount = pixelCount
            )

            val frameBuffer = IntArray(pixelCount)
            val pendingBuffer = IntArray(pixelCount)
            var encodedFrames = 0
            var pendingDelayMs = 0L
            var hasPendingFrame = false
            val tempFile = File(context.cacheDir, "gif_export_${System.nanoTime()}.gif")

            try {
            FileOutputStream(tempFile).use { output ->
                val useTransparentBackground = request.backgroundMode == ExportBackgroundMode.TRANSPARENT
                val loopCount = request.gifLoopCount.coerceAtLeast(0)
                val opaqueEncoder = if (useTransparentBackground) null else GifEncoder(output, targetWidth, targetHeight, loopCount)
                val transparentEncoder = if (useTransparentBackground) {
                    TransparentGifEncoder(output, targetWidth, targetHeight, loopCount)
                } else {
                    null
                }

                for (frameIndex in 0 until provider.frameCount) {
                    val sourceFrame = provider.createFrame(frameIndex)
                    val normalizedFrame = normalizeFrame(
                        frame = sourceFrame,
                        targetWidth = targetWidth,
                        targetHeight = targetHeight
                    )
                    try {
                        normalizedFrame.getPixels(frameBuffer, 0, targetWidth, 0, 0, targetWidth, targetHeight)
                        if (!useTransparentBackground) {
                            stripAlpha(frameBuffer)
                        }
                    } finally {
                        if (normalizedFrame !== sourceFrame && !normalizedFrame.isRecycled) {
                            normalizedFrame.recycle()
                        }
                        if (ownsFrames && !sourceFrame.isRecycled) {
                            sourceFrame.recycle()
                        }
                    }
                    onProgress(frameIndex + 1, provider.frameCount)

                    if (!hasPendingFrame) {
                        System.arraycopy(frameBuffer, 0, pendingBuffer, 0, frameBuffer.size)
                        pendingDelayMs = frameDelayMs
                        hasPendingFrame = true
                        continue
                    }

                    if (isSameFrame(pendingBuffer, frameBuffer)) {
                        pendingDelayMs += frameDelayMs
                        continue
                    }

                    val options = createImageOptions(qualityProfile, pendingDelayMs)
                    if (useTransparentBackground) {
                        transparentEncoder?.addImage(pendingBuffer, targetWidth, options)
                    } else {
                        opaqueEncoder?.addImage(pendingBuffer, targetWidth, options)
                    }
                    encodedFrames++
                    System.arraycopy(frameBuffer, 0, pendingBuffer, 0, frameBuffer.size)
                    pendingDelayMs = frameDelayMs
                }

                if (hasPendingFrame) {
                    val options = createImageOptions(qualityProfile, pendingDelayMs)
                    if (useTransparentBackground) {
                        transparentEncoder?.addImage(pendingBuffer, targetWidth, options)
                    } else {
                        opaqueEncoder?.addImage(pendingBuffer, targetWidth, options)
                    }
                    encodedFrames++
                }

                if (useTransparentBackground) {
                    transparentEncoder?.finishEncoding()
                } else {
                    opaqueEncoder?.finishEncoding()
                }
            }

            if (encodedFrames <= 0) {
                throw IllegalStateException("El GIF no contiene fotogramas")
            }
            ExportDocumentPublisher.requireLocalFile(tempFile)
            documentGateway.openOutputStream(context, destination.uri).use { dest ->
                tempFile.inputStream().use { input -> input.copyTo(dest) }
            }

            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            Log.i(
                TAG,
                "GIF export done: inFrames=${provider.frameCount} encodedFrames=$encodedFrames " +
                    "size=${targetWidth}x${targetHeight} profile=$qualityProfile timeMs=$elapsedMs"
            )

            ExportResult(
                success = true,
                outputUri = destination.uri.toString(),
                displayName = request.suggestedName
            )
            } finally {
                tempFile.delete()
            }
        }.getOrElse {
            if (it is ExportCancelledException) throw it
            ExportResult(success = false, errorMessage = it.message)
        }
    }

    private enum class GifQualityProfile {
        FAST,
        MEDIUM,
        HIGH
    }

    private fun resolveQualityProfile(
        quality: ExportQualityPreset,
        pixelCount: Int
    ): GifQualityProfile {
        val forceFast = pixelCount > FAST_GIF_PIXEL_THRESHOLD
        return when (quality) {
            ExportQualityPreset.LOW -> GifQualityProfile.FAST
            ExportQualityPreset.MEDIUM -> if (forceFast) GifQualityProfile.FAST else GifQualityProfile.MEDIUM
            ExportQualityPreset.HIGH -> if (forceFast) GifQualityProfile.FAST else GifQualityProfile.HIGH
        }
    }

    private fun createImageOptions(
        profile: GifQualityProfile,
        delayMs: Long
    ): ImageOptions {
        return ImageOptions()
            .setDelay(delayMs, TimeUnit.MILLISECONDS)
            .applyProfile(profile)
    }

    private fun ImageOptions.applyProfile(profile: GifQualityProfile): ImageOptions {
        return when (profile) {
            GifQualityProfile.FAST -> {
                setColorQuantizer(UniformQuantizer.INSTANCE)
                setDitherer(NearestColorDitherer.INSTANCE)
            }
            GifQualityProfile.MEDIUM -> {
                setColorQuantizer(MedianCutQuantizer.INSTANCE)
                setDitherer(NearestColorDitherer.INSTANCE)
            }
            GifQualityProfile.HIGH -> {
                setColorQuantizer(MedianCutQuantizer.INSTANCE)
                setDitherer(FloydSteinbergDitherer.INSTANCE)
            }
        }
    }

    private fun normalizeFrame(
        frame: Bitmap,
        targetWidth: Int,
        targetHeight: Int
    ): Bitmap {
        if (frame.width == targetWidth && frame.height == targetHeight) {
            return frame
        }
        return Bitmap.createScaledBitmap(frame, targetWidth, targetHeight, true)
    }

    private fun stripAlpha(rgb: IntArray) {
        for (index in rgb.indices) {
            rgb[index] = rgb[index] and 0x00FFFFFF
        }
    }

    private fun isSameFrame(a: IntArray, b: IntArray): Boolean {
        if (a.size != b.size) return false
        for (index in a.indices) {
            if (a[index] != b[index]) return false
        }
        return true
    }

    private fun clampDimensionsByLongSide(
        width: Int,
        height: Int,
        maxLongSide: Int
    ): Pair<Int, Int> {
        val safeWidth = width.coerceAtLeast(1)
        val safeHeight = height.coerceAtLeast(1)
        val longSide = maxOf(safeWidth, safeHeight)
        if (longSide <= maxLongSide) return safeWidth to safeHeight

        val ratio = maxLongSide.toFloat() / longSide.toFloat()
        val outWidth = (safeWidth * ratio).roundToInt().coerceAtLeast(1)
        val outHeight = (safeHeight * ratio).roundToInt().coerceAtLeast(1)
        return outWidth to outHeight
    }

    private companion object {
        const val FAST_GIF_PIXEL_THRESHOLD = 400_000
        const val TAG = "GifExporter"
    }
}
