package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

class Mp4Exporter(private val context: Context) {

    fun export(request: ExportRequest, frames: List<Bitmap>): ExportResult {
        if (frames.isEmpty()) {
            return ExportResult(success = false, errorMessage = "No hay frames para exportar")
        }

        return runCatching {
            val width = request.width
            val height = request.height
            val fps = request.fps.coerceAtLeast(1)
            val rawTarget = (width.toLong() * height.toLong() * fps.toLong() / 2L).toInt()
            val bitrate = rawTarget.coerceIn(2_000_000, 20_000_000)

            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val colorFormat = selectColorFormat(codec)

            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            val exportBase = context.getExternalFilesDir(null) ?: context.filesDir
            val root = File(exportBase, "exports")
            if (!root.exists()) root.mkdirs()
            val output = File(root, "${request.projectName}_mp4_${System.currentTimeMillis()}.mp4")

            val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var codecStarted = false
            var muxerStarted = false
            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec.start()
                codecStarted = true

                val bufferInfo = MediaCodec.BufferInfo()
                var trackIndex = -1

                var frameIndex = 0
                while (frameIndex < frames.size) {
                    val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val frame = frames[frameIndex]
                        val scaled = if (frame.width != width || frame.height != height) {
                            Bitmap.createScaledBitmap(frame, width, height, true)
                        } else frame

                        val yuv = toYuv420(scaled, colorFormat)
                        val inputBuffer = codec.getInputBuffer(inputIndex) ?: ByteBuffer.allocate(0)
                        inputBuffer.clear()
                        inputBuffer.put(yuv)

                        val ptsUs = frameIndex * 1_000_000L / fps
                        codec.queueInputBuffer(inputIndex, 0, yuv.size, ptsUs, 0)
                        if (scaled !== frame) scaled.recycle()
                        frameIndex++
                    }

                    val state = drainEncoder(codec, muxer, bufferInfo)
                    if (state.newTrack != null && trackIndex < 0) {
                        trackIndex = state.newTrack
                        if (!muxerStarted) {
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    if (state.hasData && muxerStarted && trackIndex >= 0) {
                        muxer.writeSampleData(trackIndex, state.buffer!!, state.info!!)
                    }
                }

                // EOS
                var eosQueued = false
                while (!eosQueued) {
                    val eosIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (eosIndex >= 0) {
                        val ptsUs = frames.size * 1_000_000L / fps
                        codec.queueInputBuffer(eosIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        eosQueued = true
                    }
                }

                var done = false
                var idleIterations = 0
                while (!done) {
                    val state = drainEncoder(codec, muxer, bufferInfo)
                    if (state.newTrack != null && trackIndex < 0) {
                        trackIndex = state.newTrack
                        if (!muxerStarted) {
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    if (state.hasData && muxerStarted && trackIndex >= 0) {
                        muxer.writeSampleData(trackIndex, state.buffer!!, state.info!!)
                        if (state.info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            done = true
                        }
                        idleIterations = 0
                    }
                    if (state.tryAgainLater && !state.hasData) {
                        idleIterations++
                        if (idleIterations > 300) {
                            throw IllegalStateException("Timeout drenando codificador MP4")
                        }
                    }
                }
            } finally {
                if (codecStarted) {
                    runCatching { codec.stop() }
                }
                runCatching { codec.release() }
                if (muxerStarted) {
                    runCatching { muxer.stop() }
                }
                runCatching { muxer.release() }
            }

            ExportResult(success = true, outputPath = output.absolutePath)
        }.getOrElse {
            ExportResult(success = false, errorMessage = it.message)
        }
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
                val format = codec.outputFormat
                val track = muxer.addTrack(format)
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
        val preferred = listOf(
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar,
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
        )
        return preferred.firstOrNull { pref -> capabilities.colorFormats.contains(pref) }
            ?: MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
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
                            // SemiPlanar / Flexible => NV12 (UV interleaved)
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
        const val TIMEOUT_US = 10_000L
    }
}
