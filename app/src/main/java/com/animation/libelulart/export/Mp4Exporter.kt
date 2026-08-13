package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.roundToInt

class Mp4Exporter(private val context: Context) {

    fun export(request: ExportRequest, frames: List<Bitmap>): ExportResult {
        if (frames.isEmpty()) {
            return ExportResult(success = false, errorMessage = "No hay frames para exportar")
        }
        return export(
            request = request,
            provider = object : ExportFrameProvider {
                override val frameCount: Int = frames.size
                override fun createFrame(index: Int): Bitmap = frames[index]
            },
            ownsFrames = false
        )
    }

    /**
     * Sprint3 E-6: stream frames from [provider] so only one bitmap lives
     * in RAM at a time (plus codec buffers).
     *
     * Sprint3 E-18: [ExportBitrateMode.TWO_PASS] encodes once to a temp file
     * to measure size, then re-encodes to the destination with adjusted bitrate.
     */
    fun export(
        request: ExportRequest,
        provider: ExportFrameProvider,
        ownsFrames: Boolean = true,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): ExportResult {
        if (provider.frameCount <= 0) {
            return ExportResult(success = false, errorMessage = "No hay frames para exportar")
        }

        val destination = request.destination as? ExportDestination.Document
            ?: return ExportResult(success = false, errorMessage = "El MP4 requiere elegir un archivo de destino")

        val baseBitrate = ExportSettingsResolver.resolvedBitrate(request.quality, request.manualBitrate)
        val collectedWarnings = mutableListOf<String>()

        // Sprint3 E-18: two-pass — measure then adjust.
        var effectiveBitrate = baseBitrate
        if (request.bitrateMode == ExportBitrateMode.TWO_PASS) {
            isCancelled()
            val temp = File(context.cacheDir, "mp4_pass1_${System.nanoTime()}.mp4")
            try {
                onProgress(0, provider.frameCount.coerceAtLeast(1) * 2)
                val pass1 = encodeToFilePath(
                    request = request,
                    provider = provider,
                    ownsFrames = false,
                    outFile = temp,
                    bitrate = baseBitrate,
                    onProgress = { done, total ->
                        onProgress(done, total * 2)
                    },
                    isCancelled = isCancelled
                )
                collectedWarnings.addAll(pass1.warnings)
                if (pass1.bytesWritten > 0L && provider.frameCount > 0) {
                    val fps = request.fps.coerceAtLeast(1)
                    val durationSec = provider.frameCount.toDouble() / fps
                    val targetBytes = (baseBitrate / 8.0) * durationSec
                    val scale = if (targetBytes > 0) {
                        (targetBytes / pass1.bytesWritten).coerceIn(0.55, 1.65)
                    } else {
                        1.0
                    }
                    effectiveBitrate = (baseBitrate * scale).roundToInt()
                        .coerceIn(500_000, 50_000_000)
                    collectedWarnings.add(
                        "2-pass: pass1=${pass1.bytesWritten / 1024}KB → bitrate ${effectiveBitrate / 1000}kbps (×${"%.2f".format(scale)})"
                    )
                }
            } finally {
                temp.delete()
            }
        }

        return encodeToDestination(
            request = request,
            provider = provider,
            ownsFrames = ownsFrames,
            destination = destination,
            bitrate = effectiveBitrate,
            extraWarnings = collectedWarnings,
            onProgress = { done, total ->
                if (request.bitrateMode == ExportBitrateMode.TWO_PASS) {
                    onProgress(total + done, total * 2)
                } else {
                    onProgress(done, total)
                }
            },
            isCancelled = isCancelled
        )
    }

    private data class PassResult(val bytesWritten: Long, val warnings: List<String>)

    private fun encodeToFilePath(
        request: ExportRequest,
        provider: ExportFrameProvider,
        ownsFrames: Boolean,
        outFile: File,
        bitrate: Int,
        onProgress: (done: Int, total: Int) -> Unit,
        isCancelled: () -> Boolean
    ): PassResult {
        val warnings = mutableListOf<String>()
        outFile.parentFile?.mkdirs()
        if (outFile.exists()) outFile.delete()
        val requestWidth = (request.outputWidth ?: request.width).coerceAtLeast(1)
        val requestHeight = (request.outputHeight ?: request.height).coerceAtLeast(1)
        val (width, height) = ExportSettingsResolver.normalizedEvenDimensions(requestWidth, requestHeight)
        val fps = request.fps.coerceAtLeast(1)
        val frameCount = provider.frameCount
        val totalDurationMs = (frameCount * 1000L) / fps

        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        runEncodingLoop(
            request = request,
            provider = provider,
            ownsFrames = ownsFrames,
            muxer = muxer,
            width = width,
            height = height,
            requestWidth = requestWidth,
            requestHeight = requestHeight,
            fps = fps,
            bitrate = bitrate,
            frameCount = frameCount,
            totalDurationMs = totalDurationMs,
            warnings = warnings,
            onProgress = onProgress,
            isCancelled = isCancelled
        )
        return PassResult(bytesWritten = outFile.length().coerceAtLeast(0L), warnings = warnings)
    }

    private fun encodeToDestination(
        request: ExportRequest,
        provider: ExportFrameProvider,
        ownsFrames: Boolean,
        destination: ExportDestination.Document,
        bitrate: Int,
        extraWarnings: List<String>,
        onProgress: (done: Int, total: Int) -> Unit,
        isCancelled: () -> Boolean
    ): ExportResult {
        return runCatching {
            val requestWidth = (request.outputWidth ?: request.width).coerceAtLeast(1)
            val requestHeight = (request.outputHeight ?: request.height).coerceAtLeast(1)
            val fps = request.fps.coerceAtLeast(1)
            val frameCount = provider.frameCount
            val destinationUri = destination.uri
            val collectedWarnings = extraWarnings.toMutableList()
            val tempFile = File(context.cacheDir, "mp4_export_${System.nanoTime()}.mp4")
            try {
                val pass = encodeToFilePath(
                    request = request,
                    provider = provider,
                    ownsFrames = ownsFrames,
                    outFile = tempFile,
                    bitrate = bitrate,
                    onProgress = onProgress,
                    isCancelled = isCancelled
                )
                collectedWarnings.addAll(pass.warnings)
                if (pass.bytesWritten < ExportDocumentPublisher.MIN_VALID_MEDIA_BYTES) {
                    throw IllegalStateException("El MP4 quedó vacío o incompleto")
                }
                val published = ExportDocumentPublisher.publishOrFallbackToMovies(
                    context = context,
                    destinationUri = destinationUri,
                    source = tempFile,
                    displayName = request.suggestedName,
                    mimeType = "video/mp4"
                )
                collectedWarnings.addAll(published.warnings)

                val totalDurationUs = (frameCount * 1_000_000L) / fps
                val meta = ExportSettingsResolver.resolvedExportMetadata(request, request.projectName)
                val publishedUri = android.net.Uri.parse(published.uri)
                if (request.chapters.isNotEmpty() || meta.title.isNotBlank() || meta.author.isNotBlank()) {
                    runCatching {
                        Mp4ChapterSidecarWriter.write(
                            context = context,
                            videoUri = publishedUri,
                            suggestedVideoName = request.suggestedName,
                            chapters = request.chapters,
                            totalDurationUs = totalDurationUs,
                            metadata = meta
                        )
                    }.onSuccess { sidecar ->
                        if (sidecar != null) {
                            collectedWarnings.add(
                                "Capítulos/meta: ${sidecar.chapterCount} → ${sidecar.displayPath}"
                            )
                        }
                    }
                }

                ExportResult(
                    success = true,
                    outputUri = published.uri,
                    displayName = request.suggestedName,
                    warnings = collectedWarnings.toList()
                )
            } finally {
                tempFile.delete()
            }
        }.getOrElse { error ->
            if (error is ExportCancelledException) throw error
            android.util.Log.e("Mp4Exporter", "Fallo exportando MP4", error)
            ExportResult(success = false, errorMessage = error.message ?: error.javaClass.simpleName)
        }
    }

    private fun runEncodingLoop(
        request: ExportRequest,
        provider: ExportFrameProvider,
        ownsFrames: Boolean,
        muxer: MediaMuxer,
        width: Int,
        height: Int,
        requestWidth: Int,
        requestHeight: Int,
        fps: Int,
        bitrate: Int,
        frameCount: Int,
        totalDurationMs: Long,
        warnings: MutableList<String>,
        onProgress: (done: Int, total: Int) -> Unit,
        isCancelled: () -> Boolean
    ) {
                val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                // Sprint3 E-25: try Surface input for HW path when preferred + supported.
                val surfaceCapable = request.preferSurfaceInput && supportsSurfaceInput(codec)
                val colorFormat = if (surfaceCapable) {
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                } else {
                    selectColorFormat(codec)
                }
                if (surfaceCapable) {
                    warnings.add("MP4: entrada Surface (HW scaling)")
                }

                val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat)
                    setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                    setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                }
                warnings += ExportSettingsResolver.applyColorSpaceToFormat(format, request.colorSpace)
                warnings += ExportSettingsResolver.applyBitrateModeToFormat(format, request.bitrateMode)

                var codecStarted = false
                var muxerStarted = false
                var videoTrackIndex = -1
                var audioTrackIndex = -1
                var videoSamplesWritten = 0
                var muxerStopError: Throwable? = null
                var inputSurface: android.view.Surface? = null

                val audioMuxer = AudioTrackMuxer(fps = fps, totalDurationMs = totalDurationMs)
                try {
                    audioTrackIndex = audioMuxer.prepare(muxer, request.audioMix)
                    warnings.addAll(audioMuxer.consumeWarnings())

                    codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    if (surfaceCapable) {
                        inputSurface = codec.createInputSurface()
                    }
                    codec.start()
                    codecStarted = true

                    val bufferInfo = MediaCodec.BufferInfo()

                    var frameIndex = 0
                    while (frameIndex < frameCount) {
                        if (isCancelled()) throw ExportCancelledException()
                        val sourceFrame = provider.createFrame(frameIndex)
                        val normalizedFrame = normalizeFrameBitmap(
                            frame = sourceFrame,
                            requestWidth = requestWidth,
                            requestHeight = requestHeight,
                            targetWidth = width,
                            targetHeight = height,
                            fitMode = request.fitMode,
                            matteColor = request.backgroundColor
                        )
                        try {
                            if (surfaceCapable && inputSurface != null) {
                                // Draw bitmap to encoder Surface (no CPU YUV convert).
                                val canvas = try {
                                    inputSurface.lockHardwareCanvas()
                                } catch (_: Throwable) {
                                    inputSurface.lockCanvas(null)
                                }
                                try {
                                    canvas.drawColor(android.graphics.Color.BLACK)
                                    canvas.drawBitmap(normalizedFrame, 0f, 0f, null)
                                } finally {
                                    inputSurface.unlockCanvasAndPost(canvas)
                                }
                            } else {
                                val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                                if (inputIndex < 0) {
                                    // Drain and retry this frame index.
                                    val state = drainEncoder(codec, muxer, bufferInfo)
                                    if (state.newTrack != null && videoTrackIndex < 0) {
                                        videoTrackIndex = state.newTrack
                                    }
                                    if (!muxerStarted) {
                                        muxerStarted = tryStartMuxer(
                                            muxer, audioMuxer, videoTrackIndex, audioTrackIndex, muxerStarted
                                        )
                                    }
                                    if (state.hasData && muxerStarted && videoTrackIndex >= 0) {
                                        muxer.writeSampleData(videoTrackIndex, state.buffer!!, state.info!!)
                                        videoSamplesWritten++
                                    }
                                    continue
                                }
                                val yuv = toYuv420(normalizedFrame, colorFormat)
                                val inputBuffer = codec.getInputBuffer(inputIndex) ?: ByteBuffer.allocate(0)
                                inputBuffer.clear()
                                inputBuffer.put(yuv)
                                val ptsUs = frameIndex * 1_000_000L / fps
                                codec.queueInputBuffer(inputIndex, 0, yuv.size, ptsUs, 0)
                            }
                        } finally {
                            if (normalizedFrame !== sourceFrame && !normalizedFrame.isRecycled) {
                                normalizedFrame.recycle()
                            }
                            if (ownsFrames && !sourceFrame.isRecycled) {
                                sourceFrame.recycle()
                            }
                        }
                        frameIndex++
                        onProgress(frameIndex, frameCount)

                        while (true) {
                            val state = drainEncoder(codec, muxer, bufferInfo)
                            if (state.newTrack != null && videoTrackIndex < 0) {
                                videoTrackIndex = state.newTrack
                            }
                            if (!muxerStarted) {
                                muxerStarted = tryStartMuxer(
                                    muxer, audioMuxer, videoTrackIndex, audioTrackIndex, muxerStarted
                                )
                            }
                            if (state.hasData && muxerStarted && videoTrackIndex >= 0) {
                                muxer.writeSampleData(videoTrackIndex, state.buffer!!, state.info!!)
                                videoSamplesWritten++
                            }
                            if (state.tryAgainLater || (!state.hasData && state.newTrack == null)) {
                                break
                            }
                        }
                    }

                    if (surfaceCapable) {
                        codec.signalEndOfInputStream()
                    } else {
                        var eosQueued = false
                        // BUG-18.7: bounded loop with idle-recovery to prevent
                        // hanging the export thread forever if the codec
                        // never returns an input buffer.
                        var eosIdleIterations = 0
                        while (!eosQueued) {
                            if (eosIdleIterations > MAX_IDLE_ITERATIONS) {
                                android.util.Log.w("Mp4Exporter", "EOS queue deadlock guard fired")
                                break
                            }
                            val eosIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                            if (eosIndex >= 0) {
                                val ptsUs = (frameCount + 1) * 1_000_000L / fps
                                codec.queueInputBuffer(
                                    eosIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                eosQueued = true
                            } else {
                                eosIdleIterations++
                            }
                        }
                    }

                    var done = false
                    var idleIterations = 0
                    while (!done) {
                        var drainedAny = false
                        while (true) {
                            val state = drainEncoder(codec, muxer, bufferInfo)
                            if (state.newTrack != null && videoTrackIndex < 0) {
                                videoTrackIndex = state.newTrack
                            }
                            if (!muxerStarted) {
                                muxerStarted = tryStartMuxer(
                                    muxer, audioMuxer, videoTrackIndex, audioTrackIndex, muxerStarted
                                )
                            }
                            if (state.hasData && muxerStarted && videoTrackIndex >= 0) {
                                muxer.writeSampleData(videoTrackIndex, state.buffer!!, state.info!!)
                                videoSamplesWritten++
                                drainedAny = true
                                if (state.info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                    done = true
                                }
                            }
                            if (state.tryAgainLater || !state.hasData && state.newTrack == null) {
                                break
                            }
                        }
                        if (done) break
                        if (drainedAny) {
                            idleIterations = 0
                            continue
                        }
                        idleIterations++
                        if (idleIterations > MAX_IDLE_ITERATIONS) {
                            if (videoSamplesWritten > 0 && muxerStarted) {
                                android.util.Log.w(
                                    "Mp4Exporter",
                                    "EOS no llegó; se cierra con $videoSamplesWritten muestras"
                                )
                                break
                            }
                            throw IllegalStateException("Timeout drenando codificador MP4")
                        }
                    }

                    // After the video EOS has been drained, feed the
                    // remaining PCM to the AAC encoder and write every
                    // packet until EOS.
                    if (muxerStarted && audioTrackIndex >= 0) {
                        audioMuxer.muxAll(muxer)
                    }
                    if (!muxerStarted) {
                        throw IllegalStateException("El muxer MP4 no inició (sin pista de video)")
                    }
                    if (videoSamplesWritten <= 0) {
                        throw IllegalStateException("El MP4 no contiene fotogramas")
                    }
                } finally {
                    audioMuxer.release()
                    if (codecStarted) {
                        runCatching { codec.stop() }
                    }
                    runCatching { codec.release() }
                    if (muxerStarted) {
                        muxerStopError = runCatching { muxer.stop() }.exceptionOrNull()
                    }
                    runCatching { muxer.release() }
                    runCatching { inputSurface?.release() }
                }
                muxerStopError?.let { error ->
                    throw IllegalStateException("No se pudo finalizar el MP4: ${error.message}", error)
                }
    }

    /** Sprint3 E-25: encoder advertises COLOR_FormatSurface. */
    private fun supportsSurfaceInput(codec: MediaCodec): Boolean {
        return runCatching {
            val caps = codec.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
            caps.colorFormats.any { it == MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface }
        }.getOrDefault(false)
    }

    private fun tryStartMuxer(
        muxer: MediaMuxer,
        audioMuxer: AudioTrackMuxer,
        videoTrackIndex: Int,
        audioTrackIndex: Int,
        alreadyStarted: Boolean
    ): Boolean {
        if (alreadyStarted) return true
        if (videoTrackIndex < 0) return false
        if (audioTrackIndex >= 0) {
            muxer.start()
            audioMuxer.flushPending(muxer)
            return true
        }
        muxer.start()
        return true
    }

    private data class DrainState(
        val hasData: Boolean,
        val buffer: ByteBuffer? = null,
        val info: MediaCodec.BufferInfo? = null,
        val newTrack: Int? = null,
        val tryAgainLater: Boolean = false
    )

    private fun drainEncoder(
        codec: MediaCodec,
        muxer: MediaMuxer,
        info: MediaCodec.BufferInfo
    ): DrainState {
        val outputIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
        return when {
            outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                DrainState(hasData = false, tryAgainLater = true)
            }
            outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                val track = muxer.addTrack(codec.outputFormat)
                DrainState(hasData = false, newTrack = track)
            }
            outputIndex >= 0 -> {
                val outputBuffer = codec.getOutputBuffer(outputIndex)
                val isCodecConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                if (outputBuffer != null && info.size > 0 && !isCodecConfig) {
                    outputBuffer.position(info.offset)
                    outputBuffer.limit(info.offset + info.size)
                    val bytes = ByteArray(info.size)
                    outputBuffer.get(bytes)
                    val copyInfo = MediaCodec.BufferInfo().apply {
                        set(0, info.size, info.presentationTimeUs, info.flags)
                    }
                    codec.releaseOutputBuffer(outputIndex, false)
                    DrainState(hasData = true, buffer = ByteBuffer.wrap(bytes), info = copyInfo)
                } else {
                    codec.releaseOutputBuffer(outputIndex, false)
                    DrainState(hasData = false)
                }
            }
            else -> DrainState(hasData = false)
        }
    }

    private fun selectColorFormat(codec: MediaCodec): Int {
        val capabilities = codec.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val supportedFormats = capabilities.colorFormats.toSet()
        val preferred = listOf(
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar,
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
        )
        return preferred.firstOrNull(supportedFormats::contains)
            ?: throw IllegalStateException("El dispositivo no soporta un formato YUV420 compatible para MP4")
    }

    private fun normalizeFrameBitmap(
        frame: Bitmap,
        requestWidth: Int,
        requestHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
        fitMode: ExportFitMode = ExportFitMode.FIT_CONTAIN,
        matteColor: Int = DEFAULT_EXPORT_BACKGROUND_COLOR
    ): Bitmap {
        // Sprint3 E-8: fit mode maps source → request box, then pad to even codec dims.
        val fitted = when (fitMode) {
            ExportFitMode.STRETCH -> {
                if (frame.width == requestWidth && frame.height == requestHeight) frame
                else Bitmap.createScaledBitmap(frame, requestWidth, requestHeight, true)
            }
            ExportFitMode.ORIGINAL -> frame
            ExportFitMode.FIT_CONTAIN, ExportFitMode.FIT_COVER -> {
                scaleWithFit(frame, requestWidth, requestHeight, fitMode, matteColor)
            }
        }

        val contentW = fitted.width
        val contentH = fitted.height
        if (contentW == targetWidth && contentH == targetHeight) {
            return fitted
        }

        val padded = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(padded)
        canvas.drawColor(matteColor)
        val left = ((targetWidth - contentW) / 2f).coerceAtLeast(0f)
        val top = ((targetHeight - contentH) / 2f).coerceAtLeast(0f)
        canvas.drawBitmap(fitted, left, top, null)
        if (fitted !== frame && !fitted.isRecycled) {
            fitted.recycle()
        }
        return padded
    }

    private fun scaleWithFit(
        frame: Bitmap,
        boxW: Int,
        boxH: Int,
        fitMode: ExportFitMode,
        matteColor: Int
    ): Bitmap {
        val srcW = frame.width.coerceAtLeast(1).toFloat()
        val srcH = frame.height.coerceAtLeast(1).toFloat()
        val scale = when (fitMode) {
            ExportFitMode.FIT_COVER -> maxOf(boxW / srcW, boxH / srcH)
            else -> minOf(boxW / srcW, boxH / srcH)
        }
        val drawW = (srcW * scale).toInt().coerceAtLeast(1)
        val drawH = (srcH * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(frame, drawW, drawH, true)
        if (fitMode == ExportFitMode.FIT_COVER) {
            // Center-crop into box
            val out = Bitmap.createBitmap(boxW, boxH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val left = (boxW - drawW) / 2f
            val top = (boxH - drawH) / 2f
            canvas.drawBitmap(scaled, left, top, null)
            if (scaled !== frame && !scaled.isRecycled) scaled.recycle()
            return out
        }
        // CONTAIN: letterbox into box
        val out = Bitmap.createBitmap(boxW, boxH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(matteColor)
        val left = (boxW - drawW) / 2f
        val top = (boxH - drawH) / 2f
        canvas.drawBitmap(scaled, left, top, null)
        if (scaled !== frame && !scaled.isRecycled) scaled.recycle()
        return out
    }

    private fun toYuv420(bitmap: Bitmap, colorFormat: Int): ByteArray {
        val width = bitmap.width
        val height = bitmap.height
        val argb = IntArray(width * height)
        bitmap.getPixels(argb, 0, width, 0, 0, width, height)

        val ySize = width * height
        val uvSize = ySize / 4
        val out = ByteArray(ySize + uvSize * 2)

        var yIndex = 0
        var uIndex = ySize
        var vIndex = ySize + uvSize
        var uvIndex = ySize

        for (j in 0 until height) {
            for (i in 0 until width) {
                val c = argb[j * width + i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF

                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128

                out[yIndex++] = y.coerceIn(0, 255).toByte()

                if (j % 2 == 0 && i % 2 == 0) {
                    val cu = u.coerceIn(0, 255).toByte()
                    val cv = v.coerceIn(0, 255).toByte()
                    when (colorFormat) {
                        MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar -> {
                            out[uIndex++] = cu
                            out[vIndex++] = cv
                        }
                        else -> {
                            out[uvIndex++] = cu
                            out[uvIndex++] = cv
                        }
                    }
                }
            }
        }

        return out
    }

    private companion object {
        const val TIMEOUT_US = 20_000L
        const val MAX_IDLE_ITERATIONS = 800
    }
}
