package com.animation.libelulart.export

/**
 * PCM helpers for export mixing. All mix/encode math is mono-frame based
 * at a target sample rate; source files may be stereo and/or 48 kHz.
 */
internal object AudioPcmMath {

    fun downmixToMono(interleaved: ShortArray, channelCount: Int): ShortArray {
        val channels = channelCount.coerceAtLeast(1)
        if (channels == 1 || interleaved.isEmpty()) return interleaved
        val frames = interleaved.size / channels
        if (frames <= 0) return ShortArray(0)
        val out = ShortArray(frames)
        var cursor = 0
        for (frame in 0 until frames) {
            var acc = 0
            repeat(channels) {
                acc += interleaved[cursor++]
            }
            out[frame] = (acc / channels).toShort()
        }
        return out
    }

    fun resample(input: ShortArray, fromRate: Int, toRate: Int): ShortArray {
        if (input.isEmpty() || fromRate <= 0 || toRate <= 0 || fromRate == toRate) {
            return input
        }
        val outLen = ((input.size.toLong() * toRate) / fromRate)
            .toInt()
            .coerceAtLeast(1)
        val out = ShortArray(outLen)
        val ratio = fromRate.toDouble() / toRate.toDouble()
        val last = input.lastIndex
        for (i in 0 until outLen) {
            val src = i * ratio
            val i0 = src.toInt().coerceIn(0, last)
            val i1 = (i0 + 1).coerceAtMost(last)
            val frac = (src - i0).toFloat()
            val mixed = input[i0] * (1f - frac) + input[i1] * frac
            out[i] = mixed.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    fun trim(
        input: ShortArray,
        sampleRate: Int,
        startOffsetMs: Long,
        durationMs: Long
    ): ShortArray {
        if (input.isEmpty() || sampleRate <= 0) return input
        val start = ((startOffsetMs.coerceAtLeast(0L) * sampleRate) / 1000L)
            .toInt()
            .coerceIn(0, input.size)
        val end = if (durationMs > 0L) {
            (start + ((durationMs * sampleRate) / 1000L).toInt()).coerceIn(start, input.size)
        } else {
            input.size
        }
        return if (start == 0 && end == input.size) input else input.copyOfRange(start, end)
    }

    fun timelineStartFrame(startSlot: Int, fps: Int, sampleRate: Int): Int {
        val startMs = (startSlot.coerceAtLeast(0) * 1000L) / fps.coerceAtLeast(1)
        return ((startMs * sampleRate) / 1000L).toInt().coerceAtLeast(0)
    }

    data class PlayheadHit(
        val audible: Boolean,
        val sourceOffsetMs: Long
    )

    /**
     * Maps a playhead frame onto a clip. [startSlot] is the timeline
     * column; [startOffsetMs] is the trim into the source file.
     */
    fun playheadHit(
        playheadFrame: Int,
        fps: Int,
        startSlot: Int,
        startOffsetMs: Long,
        durationMs: Long
    ): PlayheadHit = playheadHitSlot(
        playheadSlot = playheadFrame.toFloat(),
        fps = fps,
        startSlot = startSlot,
        startOffsetMs = startOffsetMs,
        durationMs = durationMs
    )

    /**
     * Same as [playheadHit] but follows a fractional playhead so scrub
     * audition tracks the finger between integer frames.
     */
    fun playheadHitSlot(
        playheadSlot: Float,
        fps: Int,
        startSlot: Int,
        startOffsetMs: Long,
        durationMs: Long
    ): PlayheadHit {
        val safeFps = fps.coerceAtLeast(1)
        val playheadMs = playheadSlot.coerceAtLeast(0f) * 1000.0 / safeFps
        val clipStartMs = startSlot.coerceAtLeast(0) * 1000.0 / safeFps
        val offsetInClipMs = playheadMs - clipStartMs
        if (offsetInClipMs < 0.0) return PlayheadHit(false, 0L)
        if (durationMs > 0L && offsetInClipMs >= durationMs) return PlayheadHit(false, 0L)
        return PlayheadHit(true, startOffsetMs.coerceAtLeast(0L) + offsetInClipMs.toLong())
    }

    data class MixStem(
        val pcm: ShortArray,
        val startFrame: Int,
        val volume: Float,
        val loop: Boolean,
        val fadeInFrames: Int,
        val fadeOutFrames: Int
    )

    /**
     * Mixes [stems] into [dest] as interleaved stereo (or [channelCount]
     * channels, L=R when the stem is mono). Writes [frameCount] frames
     * starting at timeline frame [destStartFrame]. [dest] must hold at
     * least `frameCount * channelCount` samples; only that prefix is used.
     */
    fun mixRange(
        stems: List<MixStem>,
        dest: ShortArray,
        destStartFrame: Int,
        frameCount: Int,
        channelCount: Int = 2
    ): Boolean {
        val channels = channelCount.coerceAtLeast(1)
        val needed = frameCount.coerceAtLeast(0) * channels
        if (needed <= 0 || dest.size < needed) return false
        dest.fill(0, 0, needed)
        var any = false
        for (stem in stems) {
            if (stem.pcm.isEmpty()) continue
            val start = stem.startFrame
            val pcmSize = stem.pcm.size
            for (i in 0 until frameCount) {
                val timelineFrame = destStartFrame + i
                val local = localStemFrame(stem, timelineFrame) ?: continue
                val g = stemGain(stem, local, pcmSize)
                val sample = (stem.pcm[local] * g).toInt()
                val idx = i * channels
                for (ch in 0 until channels) {
                    val mixed = dest[idx + ch].toInt() + sample
                    dest[idx + ch] = mixed.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                any = true
            }
        }
        return any
    }

    fun mixDurationFrames(durationMs: Long, sampleRate: Int, maxDurationMs: Long): Int {
        val capped = durationMs.coerceIn(0L, maxDurationMs.coerceAtLeast(0L))
        val rate = sampleRate.coerceAtLeast(1)
        val frames = (capped * rate) / 1000L
        return frames.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    private fun localStemFrame(stem: MixStem, timelineFrame: Int): Int? {
        if (timelineFrame < stem.startFrame) return null
        val offset = timelineFrame - stem.startFrame
        return if (stem.loop) {
            if (stem.pcm.isEmpty()) null else offset % stem.pcm.size
        } else {
            if (offset < 0 || offset >= stem.pcm.size) null else offset
        }
    }

    private fun stemGain(stem: MixStem, localFrame: Int, totalLocal: Int): Float {
        var g = stem.volume.coerceIn(0f, 1f)
        val fadeIn = stem.fadeInFrames.coerceAtLeast(0)
        val fadeOut = stem.fadeOutFrames.coerceAtLeast(0)
        if (fadeIn > 0 && localFrame < fadeIn) {
            g *= (localFrame + 1).toFloat() / fadeIn
        }
        if (fadeOut > 0 && localFrame >= totalLocal - fadeOut) {
            val remain = (totalLocal - localFrame).coerceAtLeast(0)
            g *= remain.toFloat() / fadeOut
        }
        return g
    }
}
