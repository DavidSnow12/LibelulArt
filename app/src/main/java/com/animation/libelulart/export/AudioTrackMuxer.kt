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
 * 2. Sums all decoded PCM samples into a single timeline-padded buffer,
 *    aligning each clip at `(startSlot * 1000 / fps) + startOffsetMs`
 *    microseconds. When [loop] is set the clip's PCM is tiled across the
 *    whole export; otherwise silence is appended past its duration.
 * 3. Re-encodes the summed PCM buffer to AAC using [MediaCodec] in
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
    private var mixedPcm: ShortArray = ShortArray(0)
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
            val pcm = mixToPcm(clips)
            if (pcm.isEmpty()) {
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
            mixedPcm = pcm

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

        val pcmBytes = ByteBuffer
            .allocateDirect(mixedPcm.size * 2)
            .order(ByteOrder.nativeOrder())
        pcmBytes.asShortBuffer().put(mixedPcm)
        pcmBytes.rewind()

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
                        codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputEosQueued = true
                    } else {
                        inBuf.clear()
                        val remainingBytes = pcmBytes.limit() - inputBytesFed
                        if (remainingBytes <= 0) {
                            val bytesPerSec = sampleRate * channelCount * 2L
                            codec.queueInputBuffer(
                                inIdx, 0, 0,
                                (inputBytesFed.toLong() * 1_000_000L) / bytesPerSec,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputEosQueued = true
                        } else {
                            val chunkBytes = minOf(inBuf.capacity(), remainingBytes)
                            pcmBytes.position(inputBytesFed)
                            pcmBytes.limit(inputBytesFed + chunkBytes)
                            inBuf.put(pcmBytes)
                            // bytes per second = sampleRate * channels * sizeof(short)
                            val bytesPerSec = sampleRate * channelCount * 2L
                            val ptsUs = (inputBytesFed.toLong() * 1_000_000L) / bytesPerSec
                            codec.queueInputBuffer(inIdx, 0, chunkBytes, ptsUs, 0)
                            inputBytesFed += chunkBytes
                            pcmBytes.limit(pcmBytes.capacity())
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
        mixedPcm = ShortArray(0)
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
        // Feed up to one buffer's worth of PCM bytes. We track the
        // position so [muxAll] can resume feeding from this offset.
        val pcmBytesAvailable = mixedPcm.size * 2
        val chunkBytes = minOf(inBuf.capacity(), pcmBytesAvailable)
        val temp = ByteBuffer.allocate(chunkBytes).order(ByteOrder.nativeOrder())
        val sampleCount = chunkBytes / 2
        for (i in 0 until sampleCount) {
            temp.putShort(mixedPcm[i])
        }
        temp.flip()
        inBuf.put(temp)
        val bytesPerSec = sampleRate * channelCount * 2L
        val ptsUs = 0L
        codec.queueInputBuffer(inIdx, 0, chunkBytes, ptsUs, 0)
        inputBytesFed = chunkBytes
        // silence unused
        @Suppress("UNUSED_VARIABLE")
        val _bps = bytesPerSec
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

    private fun mixToPcm(clips: List<AudioMixClip>): ShortArray {
        // Interleaved stereo: [L0,R0,L1,R1,…] — totalSamplesNeeded is frames.
        val totalFramesNeeded = ((totalDurationMs * sampleRate) / 1000L)
            .coerceAtLeast(0L)
            .toInt()
        if (totalFramesNeeded <= 0) return ShortArray(0)
        val mix = ShortArray(totalFramesNeeded * channelCount)
        var anyContribution = false
        clips.forEach { clip ->
            if (clip.muted) return@forEach
            if (!clip.file.exists()) {
                warnings.add("Audio ausente: ${clip.file.name}")
                return@forEach
            }
            val pcm = decodeClipToPcm(clip) // mono samples
            if (pcm == null) {
                warnings.add("No se pudo decodificar: ${clip.file.name}")
                return@forEach
            }
            if (pcm.isEmpty()) return@forEach
            val clipStartMs = (clip.startSlot * 1000L) / max(1, fps) + clip.startOffsetMs
            val startFrame = ((clipStartMs * sampleRate) / 1000L).toInt().coerceAtLeast(0)
            val fadeInFrames = ((clip.fadeInMs.coerceAtLeast(0L) * sampleRate) / 1000L)
                .toInt()
                .coerceAtLeast(0)
            val fadeOutFrames = ((clip.fadeOutMs.coerceAtLeast(0L) * sampleRate) / 1000L)
                .toInt()
                .coerceAtLeast(0)

            fun gainAt(localFrame: Int, totalLocal: Int): Float {
                var g = clip.volume.coerceIn(0f, 1f)
                // Sprint3 E-16: linear fade in/out envelopes.
                if (fadeInFrames > 0 && localFrame < fadeInFrames) {
                    g *= (localFrame + 1).toFloat() / fadeInFrames
                }
                if (fadeOutFrames > 0 && localFrame >= totalLocal - fadeOutFrames) {
                    val remain = (totalLocal - localFrame).coerceAtLeast(0)
                    g *= remain.toFloat() / fadeOutFrames
                }
                return g
            }

            if (clip.loop) {
                var pos = startFrame
                while (pos < totalFramesNeeded) {
                    val chunk = minOf(pcm.size, totalFramesNeeded - pos)
                    for (i in 0 until chunk) {
                        val g = gainAt(i, pcm.size)
                        val sample = (pcm[i] * g).toInt()
                        val idx = (pos + i) * channelCount
                        val mixedL = mix[idx].toInt() + sample
                        val mixedR = mix[idx + 1].toInt() + sample
                        mix[idx] = mixedL.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                        mix[idx + 1] = mixedR.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    }
                    pos += pcm.size
                    anyContribution = true
                }
            } else {
                val chunk = minOf(pcm.size, totalFramesNeeded - startFrame).coerceAtLeast(0)
                for (i in 0 until chunk) {
                    val g = gainAt(i, pcm.size)
                    val sample = (pcm[i] * g).toInt()
                    val idx = (startFrame + i) * channelCount
                    val mixedL = mix[idx].toInt() + sample
                    val mixedR = mix[idx + 1].toInt() + sample
                    mix[idx] = mixedL.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    mix[idx + 1] = mixedR.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                if (chunk > 0) anyContribution = true
            }
        }
        return if (anyContribution) mix else ShortArray(0)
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
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            val chunks = mutableListOf<ShortArray>()
            var totalSamples = 0
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx) ?: continue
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
                when (val outIdx = codec.dequeueOutputBuffer(info, TIMEOUT_US)) {
                    MediaCodec.INFO_TRY_AGAIN_LATER -> {}
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {}
                    else -> if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            if (!isConfig) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                val shortCount = info.size / 2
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
            out
        } catch (e: Exception) {
            null
        } finally {
            runCatching { codec?.stop(); codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private companion object {
        const val TIMEOUT_US = 10_000L
    }
}
