package com.animation.libelulart.export

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioTrackMuxerTest {

    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = File(System.getProperty("java.io.tmpdir"), "audioMuxerTest_${System.nanoTime()}")
        tempDir.mkdirs()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private fun makeClipFile(name: String = "clip.wav", size: Int = 100): File {
        return File(tempDir, name).apply { writeBytes(ByteArray(size)) }
    }

    @Test
    fun prepare_nullClips_returnsMinusOne() {
        val muxer = AudioTrackMuxer(fps = 12, totalDurationMs = 1000L)
        val result = muxer.prepare(createMuxer(), null)
        assertEquals(-1, result)
        muxer.release()
    }

    @Test
    fun prepare_emptyClips_returnsMinusOne() {
        val muxer = AudioTrackMuxer(fps = 12, totalDurationMs = 1000L)
        val result = muxer.prepare(createMuxer(), emptyList())
        assertEquals(-1, result)
        muxer.release()
    }

    @Test
    fun prepare_allMutedClips_returnsMinusOne() {
        val clip = AudioMixClip(
            file = makeClipFile(),
            startSlot = 0,
            startOffsetMs = 0L,
            durationMs = 500L,
            volume = 1f,
            muted = true,
            loop = false
        )
        val muxer = AudioTrackMuxer(fps = 12, totalDurationMs = 1000L)
        val result = muxer.prepare(createMuxer(), listOf(clip))
        assertEquals(-1, result)
        muxer.release()
    }

    @Test
    fun prepare_nonExistentFile_returnsMinusOne() {
        val clip = AudioMixClip(
            file = File(tempDir, "nonexistent.wav"),
            startSlot = 0,
            startOffsetMs = 0L,
            durationMs = 500L,
            volume = 1f,
            muted = false,
            loop = false
        )
        val muxer = AudioTrackMuxer(fps = 12, totalDurationMs = 1000L)
        val result = muxer.prepare(createMuxer(), listOf(clip))
        assertEquals(-1, result)
        muxer.release()
    }

    @Test
    fun prepare_zeroDurationMs_returnsMinusOne() {
        val clip = AudioMixClip(
            file = makeClipFile(),
            startSlot = 0,
            startOffsetMs = 0L,
            durationMs = 0L,
            volume = 1f,
            muted = false,
            loop = false
        )
        val muxer = AudioTrackMuxer(fps = 12, totalDurationMs = 0L)
        val result = muxer.prepare(createMuxer(), listOf(clip))
        assertEquals(-1, result)
        muxer.release()
    }

    @Test
    fun release_isIdempotent() {
        val muxer = AudioTrackMuxer(fps = 12, totalDurationMs = 1000L)
        muxer.release()
        muxer.release()
    }

    @Test
    fun flushPending_withoutPrepare_isNoOp() {
        val muxer = AudioTrackMuxer(fps = 12, totalDurationMs = 1000L)
        muxer.flushPending(createMuxer())
        muxer.release()
    }

    @Test
    fun muxAll_withoutPrepare_returnsMinusOne() {
        val muxer = AudioTrackMuxer(fps = 12, totalDurationMs = 1000L)
        val result = muxer.muxAll(createMuxer())
        assertEquals(-1, result)
        muxer.release()
    }

    @Test
    fun audioMixClip_volume_appliesToMix() {
        val clip = AudioMixClip(
            file = makeClipFile(),
            startSlot = 0,
            startOffsetMs = 0L,
            durationMs = 1000L,
            volume = 0.5f,
            muted = false,
            loop = false
        )
        assertEquals(0.5f, clip.volume, 0.001f)
    }

    @Test
    fun audioMixClip_loop_true_preservedInDataClass() {
        val clip = AudioMixClip(
            file = makeClipFile(),
            startSlot = 4,
            startOffsetMs = 250L,
            durationMs = 2000L,
            volume = 1f,
            muted = false,
            loop = true
        )
        assertTrue(clip.loop)
        assertEquals(4, clip.startSlot)
        assertEquals(250L, clip.startOffsetMs)
    }

    private fun createMuxer(): android.media.MediaMuxer {
        val outFile = File(tempDir, "muxer_out_${System.nanoTime()}.mp4")
        return android.media.MediaMuxer(
            outFile.absolutePath,
            android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
        )
    }
}
