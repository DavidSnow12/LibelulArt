package com.animation.libelulart.export

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

/**
 * Mixes a set of [AudioMixClip]s into a single AAC audio track added
 * to a [MediaMuxer].
 *
 * The mixer:
 * 1. Decodes each clip to raw PCM 16-bit via [MediaExtractor] + [MediaCodec]
 *    (mixing happens in PCM space because summing encoded AAC packets is
 *    not a valid operation).
 * 2. Keeps each decoded clip as a mono stem. Mixes only a small PCM
 *    chunk at a time (no full-timeline ShortArray / DirectByteBuffer)
 *    so a long MP4 does not allocate ~1 GB just for the mix.
 *    Clips still align at `startSlot` and honor trim / fade / loop.
 * 3. Re-encodes mixed PCM chunks to AAC using [MediaCodec] in
 *    `MIMETYPE_AUDIO_AAC` mode. Encoded packets produced BEFORE
 *    [muxer][MediaMuxer] is started are buffered internally and flushed
 *    via [flushPending]; packets produced AFTER are written directly.
 *
 * Lifecycle contract with the caller ([Mp4Exporter]):
 *
 * 1. [prepare] is called BEFORE the video codec has produced its output
 *    format. It decodes + mixes PCM, configures + starts the AAC encoder,
 *    feeds a primer chunk of PCM, drains the encoder until it emits
 *    `INFO_OUTPUT_FORMAT_CHANGED`, and calls
 *    `muxer.addTrack(encoderOutputFormat)` to register the AAC track.
 *    Packets produced during the primer feed are buffered in
 *    [pendingPackets]. Returns the AAC track index (or -1 if audio is
 *    not usable — caller should skip audio entirely).
 * 2. The caller adds the VIDEO track via `muxer.addTrack(...)` when the
 *    video codec emits its own `INFO_OUTPUT_FORMAT_CHANGED`.
 * 3. Once BOTH track indices are known, the caller invokes
 *    [MediaMuxer.start].
 * 4. After [MediaMuxer.start] has fired, the caller invokes
 *    [flushPending] to write all AAC packets buffered during step 1.
 * 5. Finally, the caller invokes [muxAll] which feeds the remaining PCM,
 *    drains every AAC packet until EOS, and writes each one to the muxer.
 *
 * All resources are released in [release]. Failure paths zero-fill the
 * mix but do NOT throw — the caller's export should still complete with
 * a silent audio track rather than aborting the entire MP4.
 */
class AudioTrackMuxer(
    private val fps: Int,
    private val totalDurationMs: Long
) {

    /**
     * AAC configuration. Sprint3 E-15: stereo (2-ch) mix at 44.1 kHz —
     * still a single mixed stem, but dual-channel so external editors
     * and players treat the track as stereo (L=R when source is mono).
     */
    private val sampleRate = 44_100
    private val channelCount = 2
    private val bitrate = 160_000

    private var aacCodec: MediaCodec? = null
    private var aacStarted = false
    private var stems: List<AudioPcmMath.MixStem> = emptyList()
    private var totalMixFrames: Int = 0
    private var aacTrackIndex = -1
    private val pendingPackets = mutableListOf<AacPacket>()
    private var inputBytesFed = 0
    // Sprint3 E-3: structured warnings (missing files, decode failures).
    private val warnings = mutableListOf<String>()

    fun consumeWarnings(): List<String> {
        val out = warnings.toList()
        warnings.clear()
        return out
    }

    /**
     * Decodes all clips, sums them into PCM, configures + starts the AAC
     * encoder, primes it with the first chunk of PCM, drains until
     * `INFO_OUTPUT_FORMAT_CHANGED` arrives, and registers the AAC track
     * with [muxer]. Returns the audio track index, or -1 if audio is
     * not usable (no clips, no audible contribution, encoder init
     * failure). Encoded packets produced during the primer feed are
     * buffered in [pendingPackets] for later flush.
     */
    fun prepare(muxer: MediaMuxer, clips: List<AudioMixClip>?): Int {
        if (clips.isNullOrEmpty()) return -1
        return runCatching {
            stems = decodeStems(clips)
            totalMixFrames = AudioPcmMath.mixDurationFrames(
                durationMs = totalDurationMs,
                sampleRate = sampleRate,
                maxDurationMs = MAX_EXPORT_AUDIO_MS
            )
            if (totalDurationMs > MAX_EXPORT_AUDIO_MS) {
                warnings.add("Audio recortado a ${MAX_EXPORT_AUDIO_MS / 60_000L} min para evitar OOM")
            }
            if (stems.isEmpty() || totalMixFrames <= 0) {
                if (warnings.isEmpty()) {
                    warnings.add("Mezcla de audio vacía (clips silenciosos o ilegibles)")
                }
                return -1
            }
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            val format = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                sampleRate,
                channelCount
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
            }
            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec.start()
                aacStarted = true
            } catch (e: Exception) {
                runCatching { codec.release() }
                warnings.add("No se pudo iniciar codificador AAC: ${e.message ?: "error"}")
                return -1
            }
            aacCodec = codec

            // Feed a primer chunk (one input buffer's worth) to coax
            // the encoder into emitting its output format so we can
            // call muxer.addTrack now, before the video track is known.
            feedPrimerChunk(codec)
            drainUntilFormatKnown(muxer, codec)
            if (aacTrackIndex < 0) {
                // Even if the format hasn't arrived yet, we'll lazily
                // add the track in [muxAll] once we feed more PCM.
                return@runCatching -1
            }
            // Drain any additional packets that came out after the
            // format-change (these are valid AAC frames that must be
            // written to the muxer once it's started — buffer them).
            drainAndBuffer(codec)
            aacTrackIndex
        }.getOrDefault(-1)
    }

    /**
     * Writes all AAC packets buffered in [pendingPackets] to [muxer].
     * Must be called AFTER the caller has invoked [MediaMuxer.start].
     * Clears the buffer.
     */
    fun flushPending(muxer: MediaMuxer) {
        if (aacTrackIndex < 0) return
        pendingPackets.forEach { pkt ->
            muxer.writeSampleData(aacTrackIndex, pkt.buffer, pkt.info)
        }
        pendingPackets.clear()
    }

    /**
     * Feeds the remaining PCM (excluding the primer chunk already fed
     * during [prepare]) to the AAC encoder, drains every encoded packet
     * until EOS, and writes each one to [muxer]. Returns the audio track
     * index actually written to (could be -1 if prepare failed and the
     * caller insisted on calling muxAll anyway).
     *
     * **MUST** be called AFTER the caller has invoked [MediaMuxer.start]
     * and then [flushPending].
     */
    fun muxAll(muxer: MediaMuxer): Int {
        val codec = aacCodec ?: return -1
        if (aacTrackIndex < 0) return -1

        val bytesPerFrame = channelCount * 2
        val bytesPerSec = sampleRate * bytesPerFrame.toLong()
        val mixChunk = ShortArray(MIX_CHUNK_FRAMES * channelCount)
        val pcmBytes = ByteBuffer
            .allocateDirect(mixChunk.size * 2)
            .order(ByteOrder.nativeOrder())

        val info = MediaCodec.BufferInfo()
        var inputEosQueued = false
        var outputDone = false
        var idleIterations = 0

        while (!outputDone) {
            if (!inputEosQueued) {
                val inIdx = codec.dequeueInputBuffer(TIMEOUT_US)
                if (inIdx >= 0) {
                    val inBuf = codec.getInputBuffer(inIdx)
                    if (inBuf == null) {
                        codec.queueInputBuffer(inIdx, 0, 0, 0L, 0)
                    } else {
                        inBuf.clear()
                        val framesFed = inputBytesFed / bytesPerFrame
                        val remainingFrames = (totalMixFrames - framesFed).coerceAtLeast(0)
                        if (remainingFrames <= 0) {
                            codec.queueInputBuffer(
                                inIdx, 0, 0,
                                (inputBytesFed.toLong() * 1_000_000L) / bytesPerSec,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputEosQueued = true
                        } else {
                            val maxFrames = minOf(
                                remainingFrames,
                                MIX_CHUNK_FRAMES,
                                (inBuf.capacity() / bytesPerFrame).coerceAtLeast(0)
                            )
                            if (maxFrames <= 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, 0)
                            } else {
                            AudioPcmMath.mixRange(
                                stems = stems,
                                dest = mixChunk,
                                destStartFrame = framesFed,
                                frameCount = maxFrames,
                                channelCount = channelCount
                            )
                            val chunkBytes = maxFrames * bytesPerFrame
                            pcmBytes.clear()
                            pcmBytes.asShortBuffer().put(mixChunk, 0, maxFrames * channelCount)
                            pcmBytes.limit(chunkBytes)
                            inBuf.put(pcmBytes)
                            val ptsUs = (inputBytesFed.toLong() * 1_000_000L) / bytesPerSec
                            codec.queueInputBuffer(inIdx, 0, chunkBytes, ptsUs, 0)
                            inputBytesFed += chunkBytes
                            }
                        }
                    }
                }
            }

            when (val outIdx = codec.dequeueOutputBuffer(info, TIMEOUT_US)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (inputEosQueued) {
                        idleIterations++
                        if (idleIterations > 1500) return aacTrackIndex
                    }
                }
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    // Format already registered via prepare(); safe to ignore.
                }
                else -> if (outIdx >= 0) {
                    val buf = codec.getOutputBuffer(outIdx)
                    val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (buf != null && info.size > 0 && !isConfig) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val copy = ByteBuffer.allocate(info.size).apply {
                            put(buf)
                            flip()
                        }
                        muxer.writeSampleData(aacTrackIndex, copy, info)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        outputDone = true
                    }
                    idleIterations = 0
                }
            }
        }
        return aacTrackIndex
    }

    /** Releases the AAC encoder if one was created. Idempotent. */
    fun release() {
        val codec = aacCodec ?: return
        runCatching {
            if (aacStarted) codec.stop()
        }
        runCatching { codec.release() }
        aacCodec = null
        aacStarted = false
        stems = emptyList()
        totalMixFrames = 0
        pendingPackets.clear()
        inputBytesFed = 0
    }

    // ── Internal PCM mixing + AAC priming ──────────────────────────────

    private data class AacPacket(val buffer: ByteBuffer, val info: MediaCodec.BufferInfo)

    private fun feedPrimerChunk(codec: MediaCodec) {
        val inIdx = codec.dequeueInputBuffer(TIMEOUT_US)
        if (inIdx < 0) return
        val inBuf = codec.getInputBuffer(inIdx) ?: return
        inBuf.clear()
        val bytesPerFrame = channelCount * 2
        val maxFrames = minOf(
            totalMixFrames,
            MIX_CHUNK_FRAMES,
            (inBuf.capacity() / bytesPerFrame).coerceAtLeast(0)
        )
        if (maxFrames <= 0) return
        val mixChunk = ShortArray(maxFrames * channelCount)
        AudioPcmMath.mixRange(
            stems = stems,
            dest = mixChunk,
            destStartFrame = 0,
            frameCount = maxFrames,
            channelCount = channelCount
        )
        val chunkBytes = maxFrames * bytesPerFrame
        val temp = ByteBuffer.allocate(chunkBytes).order(ByteOrder.nativeOrder())
        temp.asShortBuffer().put(mixChunk)
        temp.limit(chunkBytes)
        inBuf.put(temp)
        codec.queueInputBuffer(inIdx, 0, chunkBytes, 0L, 0)
        inputBytesFed = chunkBytes
    }

    private fun drainUntilFormatKnown(muxer: MediaMuxer, codec: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        var iterations = 0
        while (aacTrackIndex < 0 && iterations < 200) {
            iterations++
            when (val outIdx = codec.dequeueOutputBuffer(info, TIMEOUT_US)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> {}
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    aacTrackIndex = muxer.addTrack(codec.outputFormat)
                    return
                }
                else -> if (outIdx >= 0) {
                    val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    val buf = codec.getOutputBuffer(outIdx)
                    if (!isConfig && buf != null && info.size > 0) {
                        // A real AAC packet arrived before the format-change
                        // signal — treat the codec output format as the
                        // source of truth (some Android encoders do this).
                        aacTrackIndex = muxer.addTrack(codec.outputFormat)
                        bufferPacket(buf, info)
                        codec.releaseOutputBuffer(outIdx, false)
                        return
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                }
            }
        }
    }

    private fun drainAndBuffer(codec: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        var iterations = 0
        while (iterations < 50) {
            iterations++
            when (val outIdx = codec.dequeueOutputBuffer(info, TIMEOUT_US)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> return
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {}
                else -> if (outIdx >= 0) {
                    val buf = codec.getOutputBuffer(outIdx)
                    val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (!isConfig && buf != null && info.size > 0) {
                        bufferPacket(buf, info)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    private fun bufferPacket(buf: ByteBuffer, info: MediaCodec.BufferInfo) {
        buf.position(info.offset)
        buf.limit(info.offset + info.size)
        val copy = ByteBuffer.allocate(info.size).apply {
            put(buf)
            flip()
        }
        val copiedInfo = MediaCodec.BufferInfo().apply {
            set(0, info.size, info.presentationTimeUs, info.flags)
        }
        pendingPackets.add(AacPacket(copy, copiedInfo))
    }

    private fun decodeStems(clips: List<AudioMixClip>): List<AudioPcmMath.MixStem> {
        val out = mutableListOf<AudioPcmMath.MixStem>()
        clips.forEach { clip ->
            if (clip.muted) return@forEach
            if (!clip.file.exists()) {
                warnings.add("Audio ausente: ${clip.file.name}")
                return@forEach
            }
            val decoded = decodeClipToPcm(clip)
            if (decoded == null) {
                warnings.add("No se pudo decodificar: ${clip.file.name}")
                return@forEach
            }
            val pcm = AudioPcmMath.trim(
                input = decoded,
                sampleRate = sampleRate,
                startOffsetMs = clip.startOffsetMs,
                durationMs = clip.durationMs
            )
            if (pcm.isEmpty()) return@forEach
            out.add(
                AudioPcmMath.MixStem(
                    pcm = pcm,
                    startFrame = AudioPcmMath.timelineStartFrame(clip.startSlot, fps, sampleRate),
                    volume = clip.volume,
                    loop = clip.loop,
                    fadeInFrames = ((clip.fadeInMs.coerceAtLeast(0L) * sampleRate) / 1000L).toInt().coerceAtLeast(0),
                    fadeOutFrames = ((clip.fadeOutMs.coerceAtLeast(0L) * sampleRate) / 1000L).toInt().coerceAtLeast(0)
                )
            )
        }
        return out
    }

    private fun decodeClipToPcm(clip: AudioMixClip): ShortArray? {
        if (!clip.file.exists()) return null
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(clip.file.absolutePath)
            val audioTrack = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(audioTrack)
            val format = extractor.getTrackFormat(audioTrack)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            var channels = format.intOr(MediaFormat.KEY_CHANNEL_COUNT, 1).coerceAtLeast(1)
            var srcRate = format.intOr(MediaFormat.KEY_SAMPLE_RATE, sampleRate).coerceAtLeast(1)
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            val chunks = mutableListOf<ShortArray>()
            var totalSamples = 0
            var inputDone = false
            var outputDone = false
            var idleIterations = 0
            val maxShorts = MAX_DECODE_SHORTS
            while (!outputDone && idleIterations < MAX_DECODE_IDLE) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf == null) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, 0)
                        } else if (totalSamples >= maxShorts) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                            warnings.add("Audio recortado al decodificar ${clip.file.name}")
                        } else {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }
                when (val outIdx = codec.dequeueOutputBuffer(info, TIMEOUT_US)) {
                    MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        idleIterations++
                    }
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        idleIterations = 0
                        val outFormat = codec.outputFormat
                        channels = outFormat.intOr(MediaFormat.KEY_CHANNEL_COUNT, channels).coerceAtLeast(1)
                        srcRate = outFormat.intOr(MediaFormat.KEY_SAMPLE_RATE, srcRate).coerceAtLeast(1)
                    }
                    else -> if (outIdx >= 0) {
                        idleIterations = 0
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            if (!isConfig && totalSamples < maxShorts) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                val shortCount = minOf(info.size / 2, maxShorts - totalSamples)
                                val shortArr = ShortArray(shortCount)
                                outBuf.asShortBuffer().get(shortArr)
                                chunks.add(shortArr)
                                totalSamples += shortCount
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            outputDone = true
                        }
                    }
                }
            }
            val out = ShortArray(totalSamples)
            var pos = 0
            chunks.forEach { chunk ->
                System.arraycopy(chunk, 0, out, pos, chunk.size)
                pos += chunk.size
            }
            val mono = AudioPcmMath.downmixToMono(out, channels)
            AudioPcmMath.resample(mono, srcRate, sampleRate)
        } catch (e: Exception) {
            null
        } finally {
            runCatching { codec?.stop(); codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun MediaFormat.intOr(key: String, fallback: Int): Int {
        return if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(fallback) else fallback
    }

    private companion object {
        const val TIMEOUT_US = 10_000L
        const val MIX_CHUNK_FRAMES = 4_096
        const val MAX_EXPORT_AUDIO_MS = 2L * 60L * 60L * 1_000L
        const val MAX_DECODE_SHORTS = 250_000_000
        const val MAX_DECODE_IDLE = 400
    }
}
