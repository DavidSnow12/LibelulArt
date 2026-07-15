package com.animation.libelulart.export

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Unit tests for the MP4 + audio mix pipeline.
 *
 * Covers the deterministic contract shared by [Mp4Exporter] and
 * [AlphaVideoExporter] concerning [AudioMixClip] resolution, the
 * [ExportRequestValidator.prepare] filtering rules (skips muted clips and
 * files that no longer exist on disk), and propagation of the resolved
 * `audioMix` field through the [PendingExportRequest] →
 * [PreparedExportRequest] → [ExportRequest] chain.
 *
 * Real AAC encoding (which [AudioTrackMuxer] drives via [MediaCodec]) is
 * exercised by the instrumented suite under `androidTest/`; here we keep
 * the JVM suite green by validating every pure-data invariant of the mix
 * contract without instantiating a hardware codec.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioMixTest {

    @Test
    fun audioMixClip_defaults_areReasonable() {
        val tmp = File.createTempFile("clip", ".wav").apply { writeBytes(ByteArray(1)) }
        val clip = AudioMixClip(
            file = tmp,
            startSlot = 0,
            startOffsetMs = 0L,
            durationMs = 1_000L,
            volume = 0.8f,
            muted = false,
            loop = false
        )
        assertEquals(tmp, clip.file)
        assertEquals(0, clip.startSlot)
        assertEquals(0L, clip.startOffsetMs)
        assertEquals(1_000L, clip.durationMs)
        assertEquals(0.8f, clip.volume)
        assertFalse(clip.muted)
        assertFalse(clip.loop)
        tmp.delete()
    }

    @Test
    fun exportRequest_carriesAudioMixField_forMp4H264() {
        val tmp = File.createTempFile("clip", ".wav").apply { writeBytes(ByteArray(1)) }
        val clip = AudioMixClip(
            file = tmp,
            startSlot = 2,
            startOffsetMs = 100L,
            durationMs = 500L,
            volume = 1f,
            muted = false,
            loop = true
        )
        val request = mp4Request(audioMix = listOf(clip), audioProjectIdHint = "proj-1")

        assertEquals(1, request.audioMix?.size)
        assertEquals("proj-1", request.audioProjectIdHint)
        val resolved = request.audioMix!!.first()
        assertEquals(2, resolved.startSlot)
        assertEquals(100L, resolved.startOffsetMs)
        assertEquals(500L, resolved.durationMs)
        assertTrue(resolved.loop)
        tmp.delete()
    }

    @Test
    fun exportRequest_carriesAudioMixField_forVideoAlpha() {
        val tmp = File.createTempFile("clip", ".wav").apply { writeBytes(ByteArray(1)) }
        val clip = AudioMixClip(
            file = tmp,
            startSlot = 0,
            startOffsetMs = 0L,
            durationMs = 250L,
            volume = 0.5f,
            muted = false,
            loop = false
        )
        val request = alphaRequest(audioMix = listOf(clip))

        assertNotNull(request.audioMix)
        assertEquals(1, request.audioMix!!.size)
        assertEquals(0.5f, request.audioMix!!.first().volume)
        tmp.delete()
    }

    @Test
    fun prepare_filtersOutMutedClipsFromAudioMix() {
        val live = File.createTempFile("live", ".wav").apply { writeBytes(ByteArray(1)) }
        val muted = File.createTempFile("muted", ".wav").apply { writeBytes(ByteArray(1)) }
        val pending = PendingExportRequest(
            format = ExportFormat.MP4_H264,
            projectName = "test",
            fps = 12,
            width = 320,
            height = 240,
            audioMix = listOf(
                AudioMixClip(live, startSlot = 0, startOffsetMs = 0L, durationMs = 1_000L, volume = 1f, muted = false, loop = false),
                AudioMixClip(muted, startSlot = 0, startOffsetMs = 0L, durationMs = 1_000L, volume = 1f, muted = true, loop = false)
            )
        )

        val prepared = ExportRequestValidator.prepare(pending, totalFrames = 10).getOrThrow()

        assertEquals(1, prepared.audioMix?.size)
        assertEquals(live, prepared.audioMix!!.first().file)
        live.delete()
        muted.delete()
    }

    @Test
    fun prepare_filtersOutClipsWhoseFileNoLongerExists() {
        val missing = File.createTempFile("ghost", ".wav")
        assertTrue(missing.delete())
        assertFalse(missing.exists())
        val live = File.createTempFile("live", ".wav").apply { writeBytes(ByteArray(1)) }
        val pending = PendingExportRequest(
            format = ExportFormat.MP4_H264,
            projectName = "test",
            fps = 12,
            width = 320,
            height = 240,
            audioMix = listOf(
                AudioMixClip(missing, startSlot = 0, startOffsetMs = 0L, durationMs = 1_000L, volume = 1f, muted = false, loop = false),
                AudioMixClip(live, startSlot = 1, startOffsetMs = 0L, durationMs = 500L, volume = 0.7f, muted = false, loop = false)
            )
        )

        val prepared = ExportRequestValidator.prepare(pending, totalFrames = 6).getOrThrow()

        assertEquals(1, prepared.audioMix?.size)
        assertEquals(live, prepared.audioMix!!.first().file)
        assertEquals(1, prepared.audioMix!!.first().startSlot)
        live.delete()
    }

    @Test
    fun prepare_nullAudioMixPropagatesAsNull() {
        val pending = PendingExportRequest(
            format = ExportFormat.MP4_H264,
            projectName = "test",
            fps = 12,
            width = 320,
            height = 240,
            audioMix = null
        )
        val prepared = ExportRequestValidator.prepare(pending, totalFrames = 4).getOrThrow()
        assertNull(prepared.audioMix)
    }

    @Test
    fun prepare_emptyAudioMixBecomesEmptyAfterFilter() {
        val pending = PendingExportRequest(
            format = ExportFormat.MP4_H264,
            projectName = "test",
            fps = 12,
            width = 320,
            height = 240,
            audioMix = emptyList()
        )
        val prepared = ExportRequestValidator.prepare(pending, totalFrames = 4).getOrThrow()
        assertTrue(prepared.audioMix.isNullOrEmpty())
    }

    @Test
    fun animationExporter_exportRequestForGif_hasNoAudioMixResolution() {
        // GIF path explicitly skips resolveAudioMix in AnimationExporter.
        // Sanity-check that the request type itself allows a null audioMix
        // so the GIF exporter never observes an unexpected mix field.
        val request = ExportRequest(
            format = ExportFormat.GIF,
            projectName = "test",
            sceneScope = ExportSceneScope.CURRENT_SCENE,
            backgroundMode = ExportBackgroundMode.SOLID_COLOR,
            backgroundColor = 0xFFFFFFFF.toInt(),
            videoCodecName = null,
            videoColorFormat = null,
            fps = 12,
            width = 320,
            height = 240,
            quality = ExportQualityPreset.MEDIUM,
            rangeStart = 0,
            rangeEnd = 3,
            destination = ExportDestination.Document(Uri.EMPTY),
            suggestedName = "test.gif"
        )
        // GIF does not carry audio by contract.
        assertNull(request.audioMix)
    }

    private fun mp4Request(
        audioMix: List<AudioMixClip>? = null,
        audioProjectIdHint: String? = null
    ): ExportRequest = ExportRequest(
        format = ExportFormat.MP4_H264,
        projectName = "test",
        sceneScope = ExportSceneScope.CURRENT_SCENE,
        backgroundMode = ExportBackgroundMode.SOLID_COLOR,
        backgroundColor = 0xFFFFFFFF.toInt(),
        videoCodecName = null,
        videoColorFormat = null,
        fps = 12,
        width = 320,
        height = 240,
        quality = ExportQualityPreset.MEDIUM,
        rangeStart = 0,
        rangeEnd = 5,
        destination = ExportDestination.Document(Uri.EMPTY),
        suggestedName = "test.mp4",
        audioMix = audioMix,
        audioProjectIdHint = audioProjectIdHint
    )

    private fun alphaRequest(
        audioMix: List<AudioMixClip>? = null
    ): ExportRequest = ExportRequest(
        format = ExportFormat.VIDEO_ALPHA_EXPERIMENTAL,
        projectName = "test",
        sceneScope = ExportSceneScope.CURRENT_SCENE,
        backgroundMode = ExportBackgroundMode.TRANSPARENT,
        backgroundColor = 0x00000000,
        videoCodecName = "c2.hevc.alpha",
        videoColorFormat = 0,
        fps = 12,
        width = 320,
        height = 240,
        quality = ExportQualityPreset.LOW,
        rangeStart = 0,
        rangeEnd = 5,
        destination = ExportDestination.Document(Uri.EMPTY),
        suggestedName = "test_alpha.mp4",
        audioMix = audioMix
    )
}
