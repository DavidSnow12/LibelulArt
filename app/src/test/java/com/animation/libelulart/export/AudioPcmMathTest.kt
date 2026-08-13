package com.animation.libelulart.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioPcmMathTest {

    @Test
    fun downmixToMono_averagesStereoPairs() {
        val stereo = shortArrayOf(100, 300, 200, 400, -100, 100)
        val mono = AudioPcmMath.downmixToMono(stereo, channelCount = 2)
        assertEquals(3, mono.size)
        assertEquals(200.toShort(), mono[0])
        assertEquals(300.toShort(), mono[1])
        assertEquals(0.toShort(), mono[2])
    }

    @Test
    fun downmixToMono_leavesMonoUnchanged() {
        val mono = shortArrayOf(1, 2, 3, 4)
        assertTrue(AudioPcmMath.downmixToMono(mono, 1).contentEquals(mono))
    }

    @Test
    fun stereoOneSecond_doesNotDoubleDurationAfterDownmix() {
        val frames = 44_100
        val stereo = ShortArray(frames * 2) { 1 }
        val mono = AudioPcmMath.downmixToMono(stereo, 2)
        assertEquals(
            "stereo must not be treated as twice as many frames",
            frames,
            mono.size
        )
    }

    @Test
    fun resample_48000To44100_keepsDuration() {
        val fromRate = 48_000
        val toRate = 44_100
        val oneSecond = ShortArray(fromRate) { 1 }
        val resampled = AudioPcmMath.resample(oneSecond, fromRate, toRate)
        assertEquals(toRate, resampled.size)
    }

    @Test
    fun resample_sameRate_isIdentity() {
        val input = shortArrayOf(7, 8, 9)
        assertTrue(AudioPcmMath.resample(input, 44_100, 44_100).contentEquals(input))
    }

    @Test
    fun trim_skipsOffsetAndHonorsDuration() {
        val rate = 1_000
        val input = ShortArray(2_000) { it.toShort() }
        val trimmed = AudioPcmMath.trim(input, rate, startOffsetMs = 200L, durationMs = 300L)
        assertEquals(300, trimmed.size)
        assertEquals(200.toShort(), trimmed.first())
        assertEquals(499.toShort(), trimmed.last())
    }

    @Test
    fun timelineStartFrame_usesSlotNotSourceOffset() {
        assertEquals(0, AudioPcmMath.timelineStartFrame(0, fps = 12, sampleRate = 44_100))
        assertEquals(44_100, AudioPcmMath.timelineStartFrame(12, fps = 12, sampleRate = 44_100))
    }

    @Test
    fun playheadHit_isAudibleOnlyWhileOverTheClip() {
        val fps = 12
        val missBefore = AudioPcmMath.playheadHit(0, fps, startSlot = 12, startOffsetMs = 0, durationMs = 1000)
        assertEquals(false, missBefore.audible)
        val hit = AudioPcmMath.playheadHit(12, fps, startSlot = 12, startOffsetMs = 250, durationMs = 1000)
        assertEquals(true, hit.audible)
        assertEquals(250L, hit.sourceOffsetMs)
        val later = AudioPcmMath.playheadHit(18, fps, startSlot = 12, startOffsetMs = 250, durationMs = 1000)
        assertEquals(true, later.audible)
        assertEquals(750L, later.sourceOffsetMs)
        val missAfter = AudioPcmMath.playheadHit(24, fps, startSlot = 12, startOffsetMs = 250, durationMs = 1000)
        assertEquals(false, missAfter.audible)
    }

    @Test
    fun mixRange_placesClipAtStartFrameAndDuplicatesToStereo() {
        val stem = AudioPcmMath.MixStem(
            pcm = shortArrayOf(100, 200, 300),
            startFrame = 2,
            volume = 1f,
            loop = false,
            fadeInFrames = 0,
            fadeOutFrames = 0
        )
        val dest = ShortArray(10)
        assertTrue(AudioPcmMath.mixRange(listOf(stem), dest, destStartFrame = 0, frameCount = 5))
        assertEquals(0.toShort(), dest[0])
        assertEquals(0.toShort(), dest[1])
        assertEquals(0.toShort(), dest[2])
        assertEquals(0.toShort(), dest[3])
        assertEquals(100.toShort(), dest[4])
        assertEquals(100.toShort(), dest[5])
        assertEquals(200.toShort(), dest[6])
        assertEquals(200.toShort(), dest[7])
        assertEquals(300.toShort(), dest[8])
        assertEquals(300.toShort(), dest[9])
    }

    @Test
    fun mixRange_loopTilesSourceAndAppliesVolume() {
        val stem = AudioPcmMath.MixStem(
            pcm = shortArrayOf(10, 20),
            startFrame = 0,
            volume = 0.5f,
            loop = true,
            fadeInFrames = 0,
            fadeOutFrames = 0
        )
        val dest = ShortArray(8)
        AudioPcmMath.mixRange(listOf(stem), dest, destStartFrame = 0, frameCount = 4)
        assertEquals(5.toShort(), dest[0])
        assertEquals(5.toShort(), dest[1])
        assertEquals(10.toShort(), dest[2])
        assertEquals(10.toShort(), dest[3])
        assertEquals(5.toShort(), dest[4])
        assertEquals(10.toShort(), dest[6])
    }

    @Test
    fun mixRange_sumsOverlappingStemsWithoutOverflow() {
        val a = AudioPcmMath.MixStem(
            pcm = shortArrayOf(20_000),
            startFrame = 0,
            volume = 1f,
            loop = false,
            fadeInFrames = 0,
            fadeOutFrames = 0
        )
        val b = AudioPcmMath.MixStem(
            pcm = shortArrayOf(20_000),
            startFrame = 0,
            volume = 1f,
            loop = false,
            fadeInFrames = 0,
            fadeOutFrames = 0
        )
        val dest = ShortArray(2)
        AudioPcmMath.mixRange(listOf(a, b), dest, destStartFrame = 0, frameCount = 1)
        assertEquals(Short.MAX_VALUE, dest[0])
        assertEquals(Short.MAX_VALUE, dest[1])
    }

    @Test
    fun mixDurationFrames_capsAndDoesNotWrap() {
        assertEquals(0, AudioPcmMath.mixDurationFrames(0, 44_100, 3_600_000L))
        assertEquals(44_100, AudioPcmMath.mixDurationFrames(1_000L, 44_100, 3_600_000L))
        val twoHours = AudioPcmMath.mixDurationFrames(
            durationMs = 10L * 60L * 60L * 1_000L,
            sampleRate = 44_100,
            maxDurationMs = 2L * 60L * 60L * 1_000L
        )
        assertEquals(44_100 * 2 * 3600, twoHours)
    }

    @Test
    fun playheadHitSlot_followsFractionalPlayhead() {
        val fps = 12
        val mid = AudioPcmMath.playheadHitSlot(
            playheadSlot = 12.5f,
            fps = fps,
            startSlot = 12,
            startOffsetMs = 250,
            durationMs = 1000
        )
        assertEquals(true, mid.audible)
        assertEquals(291L, mid.sourceOffsetMs)
        val before = AudioPcmMath.playheadHitSlot(
            playheadSlot = 11.9f,
            fps = fps,
            startSlot = 12,
            startOffsetMs = 0,
            durationMs = 1000
        )
        assertEquals(false, before.audible)
    }
}
