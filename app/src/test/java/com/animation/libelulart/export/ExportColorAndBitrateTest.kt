package com.animation.libelulart.export

import android.media.MediaFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExportColorAndBitrateTest {

    @Test
    fun prepare_preservesColorSpaceAndBitrateMode() {
        val prepared = ExportRequestValidator.prepare(
            PendingExportRequest(
                format = ExportFormat.MP4_H264,
                projectName = "ColorQA",
                fps = 24,
                width = 1280,
                height = 720,
                colorSpace = ExportColorSpace.DISPLAY_P3,
                bitrateMode = ExportBitrateMode.TWO_PASS
            ),
            totalFrames = 12
        ).getOrThrow()
        assertEquals(ExportColorSpace.DISPLAY_P3, prepared.colorSpace)
        assertEquals(ExportBitrateMode.TWO_PASS, prepared.bitrateMode)

        val finalized = ExportRequestValidator.finalize(
            prepared,
            android.net.Uri.parse("content://test/out.mp4")
        ).getOrThrow()
        assertEquals(ExportColorSpace.DISPLAY_P3, finalized.colorSpace)
        assertEquals(ExportBitrateMode.TWO_PASS, finalized.bitrateMode)
    }

    @Test
    fun applyColorSpace_srgbSetsBt709Tags() {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, 64, 64)
        val warnings = ExportSettingsResolver.applyColorSpaceToFormat(format, ExportColorSpace.SRGB)
        assertEquals(
            MediaFormat.COLOR_STANDARD_BT709,
            format.getInteger(MediaFormat.KEY_COLOR_STANDARD)
        )
        assertTrue(warnings.isEmpty() || warnings.none { it.contains("no aplicado", ignoreCase = true) })
    }

    @Test
    fun applyBitrateMode_cbrSetsMode() {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, 64, 64)
        ExportSettingsResolver.applyBitrateModeToFormat(format, ExportBitrateMode.CBR)
        assertTrue(format.containsKey(MediaFormat.KEY_BITRATE_MODE))
    }
}
