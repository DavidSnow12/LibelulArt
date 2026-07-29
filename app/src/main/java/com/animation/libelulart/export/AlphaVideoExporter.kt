package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.FileDescriptor
import java.nio.ByteBuffer

class AlphaVideoExporter(private val context: Context) {

    fun export(request: ExportRequest, frames: List<Bitmap>): ExportResult {
        if (frames.isEmpty()) {
            return ExportResult(success = false, errorMessage = "No hay frames para exportar")
        }

        val destination = request.destination as? ExportDestination.Document
            ?: return ExportResult(success = false, errorMessage = "MP4 Transparente requiere elegir un archivo de destino")
        val codecName = request.videoCodecName
            ?: return ExportResult(
                success = false,
                errorMessage = "Este dispositivo no soporta exportacion MP4 con transparencia real"
            )
        val colorFormat = request.videoColorFormat
            ?: return ExportResult(
                success = false,
                errorMessage = "Este dispositivo no soporta exportacion MP4 con transparencia real"
            )

        val totalDurationMs = (frames.size * 1000L) / request.fps.coerceAtLeast(1)

        return runCatching {
            context.contentResolver.openFileDescriptor(destination.uri, "rwt")?.use { pfd ->
                encodeFramesToFileDescriptor(
                    fileDescriptor = pfd.fileDescriptor,
                    codecName = codecName,
                    colorFormat = colorFormat,
                    frames = frames,
                    requestWidth = (request.outputWidth ?: request.width),
                    requestHeight = (request.outputHeight ?: request.height),
                    fps = request.fps,
                    bitrate = ExportSettingsResolver.resolvedBitrate(request.quality, request.manualBitrate),
                    audioMix = request.audioMix,
                    totalDurationMs = totalDurationMs
                )
            } ?: throw IllegalStateException("No se pudo abrir el archivo de destino para MP4 Transparente")

            ExportResult(
                success = true,
                outputUri = destination.uri.toString(),
                displayName = request.suggestedName
            )
        }.getOrElse { error ->
            // Sprint0 E-2: delete the partial HEVC alpha MP4 so the user is
            // not left with a corrupt-but-present .mp4 (mirrors Mp4Exporter).
            runCatching {
                android.provider.DocumentsContract.deleteDocument(
                    context.contentResolver,
                    destination.uri
                )
            }.onFailure { delErr ->
                android.util.Log.w(
                    "AlphaVideoExporter",
                    "No se pudo borrar MP4-alpha parcial tras error: ${delErr.message}"
                )
            }
            ExportResult(success = false, errorMessage = error.message)
        }
    }

    internal fun probeEncoderSupport(
        codecName: String,
        colorFormat: Int
    ): Boolean {
        val tempFile = File.createTempFile("alpha_probe", ".mp4", context.cacheDir)
        return try {
            // BUG-18.12: tempFile is now deleted in a `finally` block that
            // wraps the entire probe body, so any exception (process kill
            // mid-probe notwithstanding) is guaranteed to clean up the file
            // from cacheDir. Previously the cleanup lived on a `.also { }`
            // chained after the runCatching, which could be skipped if the
            // consumer process was interrupted between the two.
            runCatching {
                val frameA = createProbeFrame()
                val frameB = createProbeFrame()
                try {
                    tempFile.outputStream().use { output ->
                        encodeFramesToFileDescriptor(
                            fileDescriptor = output.fd,
                            codecName = codecName,
                            colorFormat = colorFormat,
                            frames = listOf(frameA, frameB),
                            requestWidth = PROBE_SIZE,
                            requestHeight = PROBE_SIZE,
                            fps = PROBE_FPS,
                            bitrate = PROBE_BITRATE,
                            audioMix = null,
                            totalDurationMs = (PROBE_SIZE * 1000L) / PROBE_FPS
                        )
                    }
                } finally {
                    if (!frameA.isRecycled) frameA.recycle()
                    if (!frameB.isRecycled) frameB.recycle()
                }

                AlphaVideoProbeDecoder(context).retainsTransparency(tempFile)
            }.getOrDefault(false)
        } finally {
            tempFile.delete()
        }
    }

    internal fun findCandidateEncoders(): List<AlphaVideoCapability.Supported> {
        val codecList = MediaCodecList(MediaCodecList.ALL_CODECS)
        return codecList.codecInfos
            .asSequence()
            .filter { info -> info.isEncoder && info.supportedTypes.any { it == MediaFormat.MIMETYPE_VIDEO_HEVC } }
            .mapNotNull { info ->
                val capabilities = runCatching {
                    info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_HEVC)
                }.getOrNull() ?: return@mapNotNull null

                val supportedColorFormat = PREFERRED_COLOR_FORMATS.firstOrNull(capabilities.colorFormats.toSet()::contains)
                    ?: return@mapNotNull null

                AlphaVideoCapability.Supported(
                    codecName = info.name,
                    colorFormat = supportedColorFormat
                )
            }
            .toList()
    }

    private fun encodeFramesToFileDescriptor(
        fileDescriptor: FileDescriptor,
        codecName: String,
        colorFormat: Int,
        frames: List<Bitmap>,
        requestWidth: Int,
        requestHeight: Int,
        fps: Int,
        bitrate: Int,
        audioMix: List<AudioMixClip>? = null,
        totalDurationMs: Long = 0L
    ) {
        val (width, height) = ExportSettingsResolver.normalizedEvenDimensions(requestWidth, requestHeight)
        val safeFps = fps.coerceAtLeast(1)
        val codec = MediaCodec.createByCodecName(codecName)
        val muxer = MediaMuxer(fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var codecStarted = false
        var muxerStarted = false
        var videoTrackIndex = -1
        var audioTrackIndex = -1

        // Prepare the optional audio track BEFORE queuing any video input
        // buffers — see Mp4Exporter for the rationale behind the lifecycle
        // contract with MediaMuxer (all addTrack calls must happen before
        // start()).
        val audioMuxer = AudioTrackMuxer(fps = safeFps, totalDurationMs = totalDurationMs)

        try {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_HEVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, safeFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            audioTrackIndex = audioMuxer.prepare(muxer, audioMix)

            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            codecStarted = true

            val bufferInfo = MediaCodec.BufferInfo()
            var frameIndex = 0

            while (frameIndex < frames.size) {
                val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                if (inputIndex >= 0) {
                    val normalizedFrame = normalizeFrameBitmap(
                        frame = frames[frameIndex],
                        requestWidth = requestWidth,
                        requestHeight = requestHeight,
                        targetWidth = width,
                        targetHeight = height
                    )

                    val bytes = try {
                        toEncodedColorBytes(normalizedFrame, colorFormat)
                    } finally {
                        if (normalizedFrame !== frames[frameIndex]) {
                            normalizedFrame.recycle()
                        }
                    }

                    val inputBuffer = codec.getInputBuffer(inputIndex) ?: ByteBuffer.allocate(0)
                    inputBuffer.clear()
                    inputBuffer.put(bytes)
                    val ptsUs = frameIndex * 1_000_000L / safeFps
                    codec.queueInputBuffer(inputIndex, 0, bytes.size, ptsUs, 0)
                    frameIndex++
                }

                val state = drainEncoder(codec, muxer, bufferInfo)
                if (state.newTrack != null && videoTrackIndex < 0) {
                    videoTrackIndex = state.newTrack
                }
                if (videoTrackIndex >= 0 && audioTrackIndex >= 0 && !muxerStarted) {
                    muxer.start()
                    muxerStarted = true
                    // Flush AAC packets buffered during prepare() now
                    // that we can legally write them.
                    audioMuxer.flushPending(muxer)
                } else if (videoTrackIndex >= 0 && audioTrackIndex < 0 && !muxerStarted) {
                    muxer.start()
                    muxerStarted = true
                }
                if (state.hasData && muxerStarted && videoTrackIndex >= 0) {
                    muxer.writeSampleData(videoTrackIndex, state.buffer!!, state.info!!)
                }
            }

            var eosQueued = false
            // BUG-18.7: bounded loop with idle-recovery to prevent
            // hanging the export thread forever if the codec never
            // returns an input buffer.
            var eosIdleIterations = 0
            while (!eosQueued) {
                if (eosIdleIterations > MAX_IDLE_ITERATIONS) {
                    android.util.Log.w("AlphaVideoExporter", "EOS queue deadlock guard fired")
                    break
                }
                val eosIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                if (eosIndex >= 0) {
                    // BUG-18.9: extend the last frame's duration by one
                    // frame interval so trailing still isn't dropped by
                    // strict players (some decoders treat PTS-duration=0
                    // as invisible).
                    val ptsUs = (frames.size + 1) * 1_000_000L / safeFps
                    codec.queueInputBuffer(eosIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    eosQueued = true
                } else {
                    eosIdleIterations++
                }
            }

            var done = false
            var idleIterations = 0
            while (!done) {
                val state = drainEncoder(codec, muxer, bufferInfo)
                if (state.newTrack != null && videoTrackIndex < 0) {
                    videoTrackIndex = state.newTrack
                    if (!muxerStarted && audioTrackIndex < 0) {
                        muxer.start()
                        muxerStarted = true
                    }
                }
                if (videoTrackIndex >= 0 && audioTrackIndex >= 0 && !muxerStarted) {
                    muxer.start()
                    muxerStarted = true
                    audioMuxer.flushPending(muxer)
                }
                if (state.hasData && muxerStarted && videoTrackIndex >= 0) {
                    muxer.writeSampleData(videoTrackIndex, state.buffer!!, state.info!!)
                    if (state.info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        done = true
                    }
                    idleIterations = 0
                }
                if (state.tryAgainLater && !state.hasData) {
                    idleIterations++
                    if (idleIterations > MAX_IDLE_ITERATIONS) {
                        throw IllegalStateException("Timeout drenando el codificador de MP4 Transparente")
                    }
                }
            }

            // After the video EOS has been drained, feed the remaining PCM to
            // the AAC encoder and write every packet until EOS.
            if (muxerStarted && audioTrackIndex >= 0) {
                audioMuxer.muxAll(muxer)
            }
        } finally {
            audioMuxer.release()
            if (codecStarted) {
                runCatching { codec.stop() }
            }
            runCatching { codec.release() }
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
        }
    }

    private fun normalizeFrameBitmap(
        frame: Bitmap,
        requestWidth: Int,
        requestHeight: Int,
        targetWidth: Int,
        targetHeight: Int
    ): Bitmap {
        val scaled = if (frame.width != requestWidth || frame.height != requestHeight) {
            Bitmap.createScaledBitmap(frame, requestWidth, requestHeight, true)
        } else {
            frame
        }

        if (requestWidth == targetWidth && requestHeight == targetHeight) {
            return scaled
        }

        val padded = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(padded)
        canvas.drawColor(android.graphics.Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
        canvas.drawBitmap(scaled, 0f, 0f, null)
        if (scaled !== frame) {
            scaled.recycle()
        }
        return padded
    }

    private fun toEncodedColorBytes(
        bitmap: Bitmap,
        colorFormat: Int
    ): ByteArray {
        val width = bitmap.width
        val height = bitmap.height
        val argb = IntArray(width * height)
        bitmap.getPixels(argb, 0, width, 0, 0, width, height)
        val out = ByteArray(width * height * 4)
        var offset = 0

        argb.forEach { color ->
            val a = (color ushr 24) and 0xFF
            val r = (color ushr 16) and 0xFF
            val g = (color ushr 8) and 0xFF
            val b = color and 0xFF

            when (colorFormat) {
                MediaCodecInfo.CodecCapabilities.COLOR_Format32bitARGB8888 -> {
                    out[offset++] = a.toByte()
                    out[offset++] = r.toByte()
                    out[offset++] = g.toByte()
                    out[offset++] = b.toByte()
                }
                MediaCodecInfo.CodecCapabilities.COLOR_Format32bitBGRA8888 -> {
                    out[offset++] = b.toByte()
                    out[offset++] = g.toByte()
                    out[offset++] = r.toByte()
                    out[offset++] = a.toByte()
                }
                MediaCodecInfo.CodecCapabilities.COLOR_Format32bitABGR8888 -> {
                    out[offset++] = a.toByte()
                    out[offset++] = b.toByte()
                    out[offset++] = g.toByte()
                    out[offset++] = r.toByte()
                }
                else -> {
                    out[offset++] = r.toByte()
                    out[offset++] = g.toByte()
                    out[offset++] = b.toByte()
                    out[offset++] = a.toByte()
                }
            }
        }

        return out
    }

    private fun createProbeFrame(): Bitmap {
        val bitmap = Bitmap.createBitmap(PROBE_SIZE, PROBE_SIZE, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(PROBE_SIZE * PROBE_SIZE) { 0xFF00AA66.toInt() }

        val transparentStart = PROBE_SIZE / 4
        val transparentEnd = PROBE_SIZE - transparentStart
        for (y in transparentStart until transparentEnd) {
            for (x in transparentStart until transparentEnd) {
                pixels[y * PROBE_SIZE + x] = 0x00000000
            }
        }

        bitmap.setPixels(pixels, 0, PROBE_SIZE, 0, 0, PROBE_SIZE, PROBE_SIZE)
        return bitmap
    }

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

    private data class DrainState(
        val hasData: Boolean,
        val buffer: ByteBuffer? = null,
        val info: MediaCodec.BufferInfo? = null,
        val newTrack: Int? = null,
        val tryAgainLater: Boolean = false
    )

    private companion object {
        const val TIMEOUT_US = 10_000L
        const val MAX_IDLE_ITERATIONS = 300
        const val PROBE_SIZE = 64
        const val PROBE_FPS = 6
        const val PROBE_BITRATE = 750_000

        val PREFERRED_COLOR_FORMATS = listOf(
            MediaCodecInfo.CodecCapabilities.COLOR_FormatRGBAFlexible,
            MediaCodecInfo.CodecCapabilities.COLOR_Format32bitARGB8888,
            MediaCodecInfo.CodecCapabilities.COLOR_Format32bitBGRA8888,
            MediaCodecInfo.CodecCapabilities.COLOR_Format32bitABGR8888
        )
    }
}
