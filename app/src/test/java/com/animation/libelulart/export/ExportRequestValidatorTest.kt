package com.animation.libelulart.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportRequestValidatorTest {

    @Test
    fun prepare_clampsFpsAndBuildsMp4Name() {
        val result = ExportRequestValidator.prepare(
            request = PendingExportRequest(
                format = ExportFormat.MP4_H264,
                projectName = "Mi Proyecto:/Demo",
                fps = 120,
                width = 1920,
                height = 1080,
                quality = ExportQualityPreset.HIGH,
                exportAllFrames = true
            ),
            totalFrames = 24
        ).getOrThrow()

        assertEquals(60, result.fps)
        assertEquals("Mi_Proyecto_Demo", result.projectName)
        assertTrue(result.suggestedName.startsWith("Mi_Proyecto_Demo_mp4_"))
        assertTrue(result.suggestedName.endsWith(".mp4"))
        assertEquals(0, result.rangeStart)
        assertEquals(23, result.rangeEnd)
    }

    @Test
    fun prepare_rejectsInvalidManualRange() {
        val result = ExportRequestValidator.prepare(
            request = PendingExportRequest(
                format = ExportFormat.GIF,
                projectName = "Test",
                fps = 12,
                width = 1280,
                height = 720,
                quality = ExportQualityPreset.MEDIUM,
                exportAllFrames = false,
                rangeStart = 10,
                rangeEnd = 3
            ),
            totalFrames = 20
        )

        assertTrue(result.isFailure)
        assertEquals("El rango de exportación es inválido", result.exceptionOrNull()?.message)
    }

    @Test
    fun prepare_forPngUsesDirectoryAndNormalizesQuality() {
        val result = ExportRequestValidator.prepare(
            request = PendingExportRequest(
                format = ExportFormat.PNG_SEQUENCE,
                projectName = "Anim test",
                fps = 8,
                width = 800,
                height = 600,
                quality = ExportQualityPreset.LOW,
                exportAllFrames = false,
                rangeStart = 1,
                rangeEnd = 4
            ),
            totalFrames = 10
        ).getOrThrow()

        assertEquals(ExportDestinationKind.DIRECTORY, result.destinationKind)
        assertEquals(ExportQualityPreset.MEDIUM, result.quality)
        assertTrue(result.suggestedName.startsWith("Anim_test_png_"))
        assertFalse(result.suggestedName.endsWith(".png"))
        assertEquals(1, result.rangeStart)
        assertEquals(4, result.rangeEnd)
    }

    @Test
    fun settingsResolver_mapsPresetsAndEvenDimensions() {
        assertEquals(2_000_000, ExportSettingsResolver.bitrateFor(ExportQualityPreset.LOW))
        assertEquals(6_000_000, ExportSettingsResolver.bitrateFor(ExportQualityPreset.MEDIUM))
        assertEquals(12_000_000, ExportSettingsResolver.bitrateFor(ExportQualityPreset.HIGH))
        assertEquals(0.5f, ExportSettingsResolver.gifScaleFor(ExportQualityPreset.LOW))
        assertEquals(0.75f, ExportSettingsResolver.gifScaleFor(ExportQualityPreset.MEDIUM))
        assertEquals(1f, ExportSettingsResolver.gifScaleFor(ExportQualityPreset.HIGH))
        assertEquals(1920 to 1080, ExportSettingsResolver.normalizedEvenDimensions(1919, 1079))
    }
}
