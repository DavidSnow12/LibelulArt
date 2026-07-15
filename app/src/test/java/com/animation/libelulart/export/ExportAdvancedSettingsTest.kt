package com.animation.libelulart.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests for the advanced export settings: gifLoopCount, manualBitrate,
 * outputWidth, outputHeight propagation through the export pipeline.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExportAdvancedSettingsTest {

    @Test
    fun resolvedBitrate_withManualOverride_usesManualValue() {
        val bitrate = ExportSettingsResolver.resolvedBitrate(
            preset = ExportQualityPreset.LOW,
            manual = 8_000_000
        )
        assertEquals(8_000_000, bitrate)
    }

    @Test
    fun resolvedBitrate_withoutManual_usesPreset() {
        val bitrate = ExportSettingsResolver.resolvedBitrate(
            preset = ExportQualityPreset.HIGH,
            manual = null
        )
        assertEquals(12_000_000, bitrate)
    }

    @Test
    fun resolvedBitrate_clampsManualToMinimum() {
        val bitrate = ExportSettingsResolver.resolvedBitrate(
            preset = ExportQualityPreset.MEDIUM,
            manual = 100_000 // below minimum
        )
        assertEquals(500_000, bitrate)
    }

    @Test
    fun resolvedBitrate_clampsManualToMaximum() {
        val bitrate = ExportSettingsResolver.resolvedBitrate(
            preset = ExportQualityPreset.MEDIUM,
            manual = 100_000_000 // above maximum
        )
        assertEquals(50_000_000, bitrate)
    }

    @Test
    fun pendingExportRequest_defaultValues_newFieldsAreDefaults() {
        val request = PendingExportRequest(
            format = ExportFormat.GIF,
            projectName = "Test",
            fps = 12,
            width = 1920,
            height = 1080
        )
        assertEquals(0, request.gifLoopCount)
        assertNull(request.manualBitrate)
        assertNull(request.outputWidth)
        assertNull(request.outputHeight)
    }

    @Test
    fun pendingExportRequest_withAdvancedFields_preservesValues() {
        val request = PendingExportRequest(
            format = ExportFormat.GIF,
            projectName = "Test",
            fps = 12,
            width = 1920,
            height = 1080,
            gifLoopCount = 3,
            manualBitrate = 8_000_000,
            outputWidth = 1280,
            outputHeight = 720
        )
        assertEquals(3, request.gifLoopCount)
        assertEquals(8_000_000, request.manualBitrate)
        assertEquals(1280, request.outputWidth)
        assertEquals(720, request.outputHeight)
    }

    @Test
    fun prepare_propagatesNewFieldsToPreparedRequest() {
        val pending = PendingExportRequest(
            format = ExportFormat.MP4_H264,
            projectName = "test_project",
            fps = 24,
            width = 1920,
            height = 1080,
            gifLoopCount = 5,
            manualBitrate = 10_000_000,
            outputWidth = 1280,
            outputHeight = 720
        )
        val result = ExportRequestValidator.prepare(pending, totalFrames = 10)
        val prepared = result.getOrThrow()

        assertEquals(5, prepared.gifLoopCount)
        assertEquals(10_000_000, prepared.manualBitrate)
        assertEquals(1280, prepared.outputWidth)
        assertEquals(720, prepared.outputHeight)
    }

    @Test
    fun prepare_clampsManualBitrateInPreparedRequest() {
        val pending = PendingExportRequest(
            format = ExportFormat.MP4_H264,
            projectName = "test",
            fps = 24,
            width = 1920,
            height = 1080,
            manualBitrate = 200_000 // too low, should be clamped to 500_000
        )
        val prepared = ExportRequestValidator.prepare(pending, totalFrames = 5).getOrThrow()
        assertEquals(500_000, prepared.manualBitrate)
    }

    @Test
    fun prepare_nullManualBitrate_staysNull() {
        val pending = PendingExportRequest(
            format = ExportFormat.MP4_H264,
            projectName = "test",
            fps = 24,
            width = 1920,
            height = 1080,
            manualBitrate = null
        )
        val prepared = ExportRequestValidator.prepare(pending, totalFrames = 5).getOrThrow()
        assertNull(prepared.manualBitrate)
    }

    @Test
    fun prepare_negativeGifLoop_clampedToZero() {
        val pending = PendingExportRequest(
            format = ExportFormat.GIF,
            projectName = "test",
            fps = 12,
            width = 800,
            height = 600,
            gifLoopCount = -3
        )
        val prepared = ExportRequestValidator.prepare(pending, totalFrames = 5).getOrThrow()
        assertEquals(0, prepared.gifLoopCount)
    }

    @Test
    fun exportRequest_defaultValues_backwardCompatible() {
        // Simulates old code that doesn't pass the new fields
        val request = ExportRequest(
            format = ExportFormat.MP4_H264,
            projectName = "test",
            sceneScope = ExportSceneScope.CURRENT_SCENE,
            backgroundMode = ExportBackgroundMode.SOLID_COLOR,
            backgroundColor = 0xFFFFFFFF.toInt(),
            videoCodecName = null,
            videoColorFormat = null,
            fps = 24,
            width = 1920,
            height = 1080,
            quality = ExportQualityPreset.MEDIUM,
            rangeStart = 0,
            rangeEnd = 9,
            destination = ExportDestination.Document(android.net.Uri.EMPTY),
            suggestedName = "test.mp4"
        )
        assertEquals(0, request.gifLoopCount)
        assertNull(request.manualBitrate)
        assertNull(request.outputWidth)
        assertNull(request.outputHeight)
    }
}
