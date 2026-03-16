package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.animation.libelulart.model.AnimationProject
import com.squareup.gifencoder.FloydSteinbergDitherer
import com.squareup.gifencoder.GifEncoder
import com.squareup.gifencoder.ImageOptions
import com.squareup.gifencoder.MedianCutQuantizer
import com.squareup.gifencoder.NearestColorDitherer
import com.squareup.gifencoder.UniformQuantizer
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

class GifExporter(private val context: Context) {

    fun export(project: AnimationProject, request: ExportRequest): ExportResult {
        val destination = request.destination as? ExportDestination.Document
            ?: return ExportResult(success = false, errorMessage = "El GIF requiere elegir un archivo de destino")

        val scene = project.scenes.firstOrNull()
            ?: return ExportResult(success = false, errorMessage = "No hay escena para exportar")

        return runCatching {
            val startNs = System.nanoTime()
            val scale = ExportSettingsResolver.gifScaleFor(request.quality)
            val scaledWidth = (request.width.coerceAtLeast(1) * scale).roundToInt().coerceAtLeast(1)
            val scaledHeight = (request.height.coerceAtLeast(1) * scale).roundToInt().coerceAtLeast(1)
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
            val reusableFrame = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            var encodedFrames = 0
            var pendingDelayMs = 0L
            var hasPendingFrame = false
            val totalInputFrames = (request.rangeEnd - request.rangeStart + 1).coerceAtLeast(0)

            try {
                DocumentExportUtils.openOutputStream(context, destination.uri).use { output ->
                    val encoder = GifEncoder(output, targetWidth, targetHeight, 0)

                    for (frameIndex in request.rangeStart..request.rangeEnd) {
                        val hasVisibleContent = WorkspaceCompositor.renderSceneFrameStageBitmapInto(
                            scene = scene,
                            frameIndex = frameIndex,
                            project = project,
                            output = reusableFrame
                        )

                        if (hasVisibleContent) {
                            reusableFrame.getPixels(frameBuffer, 0, targetWidth, 0, 0, targetWidth, targetHeight)
                            stripAlpha(frameBuffer)
                        } else {
                            frameBuffer.fill(0)
                        }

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

                        encoder.addImage(
                            pendingBuffer,
                            targetWidth,
                            createImageOptions(qualityProfile, pendingDelayMs)
                        )
                        encodedFrames++
                        System.arraycopy(frameBuffer, 0, pendingBuffer, 0, frameBuffer.size)
                        pendingDelayMs = frameDelayMs
                    }

                    if (hasPendingFrame) {
                        encoder.addImage(
                            pendingBuffer,
                            targetWidth,
                            createImageOptions(qualityProfile, pendingDelayMs)
                        )
                        encodedFrames++
                    }

                    encoder.finishEncoding()
                }
            } finally {
                if (!reusableFrame.isRecycled) {
                    reusableFrame.recycle()
                }
            }

            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            Log.i(
                TAG,
                "GIF export done: inFrames=$totalInputFrames encodedFrames=$encodedFrames " +
                    "size=${targetWidth}x${targetHeight} profile=$qualityProfile timeMs=$elapsedMs"
            )

            ExportResult(
                success = true,
                outputUri = destination.uri.toString(),
                displayName = request.suggestedName
            )
        }.getOrElse {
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
