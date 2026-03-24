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
                sceneScope = ExportSceneScope.CURRENT_SCENE,
                backgroundMode = ExportBackgroundMode.SOLID_COLOR,
                backgroundColor = 0xFF101010.toInt(),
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
        assertEquals(ExportSceneScope.CURRENT_SCENE, result.sceneScope)
        assertEquals(ExportBackgroundMode.SOLID_COLOR, result.backgroundMode)
        assertEquals(0xFF101010.toInt(), result.backgroundColor)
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
                sceneScope = ExportSceneScope.CURRENT_SCENE,
                backgroundMode = ExportBackgroundMode.TRANSPARENT,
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
        assertTrue(result.exceptionOrNull()?.message?.contains("rango", ignoreCase = true) == true)
    }

    @Test
    fun prepare_forPngUsesDirectoryAndNormalizesQuality() {
        val result = ExportRequestValidator.prepare(
            request = PendingExportRequest(
                format = ExportFormat.PNG_SEQUENCE,
                projectName = "Anim test",
                sceneScope = ExportSceneScope.CURRENT_SCENE,
                backgroundMode = ExportBackgroundMode.TRANSPARENT,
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
        assertEquals(ExportBackgroundMode.TRANSPARENT, result.backgroundMode)
        assertTrue(result.suggestedName.startsWith("Anim_test_png_"))
        assertFalse(result.suggestedName.endsWith(".png"))
        assertEquals(1, result.rangeStart)
        assertEquals(4, result.rangeEnd)
    }

    @Test
    fun prepare_allScenesForcesFullRangeAndAddsNameSuffix() {
        val result = ExportRequestValidator.prepare(
            request = PendingExportRequest(
                format = ExportFormat.MP4_H264,
                projectName = "Anim test",
                sceneScope = ExportSceneScope.ALL_SCENES,
                backgroundMode = ExportBackgroundMode.TRANSPARENT,
                fps = 8,
                width = 800,
                height = 600,
                quality = ExportQualityPreset.MEDIUM,
                exportAllFrames = false,
                rangeStart = 5,
                rangeEnd = 6
            ),
            totalFrames = 18
        ).getOrThrow()

        assertEquals(ExportSceneScope.ALL_SCENES, result.sceneScope)
        assertEquals(ExportBackgroundMode.SOLID_COLOR, result.backgroundMode)
        assertEquals(0, result.rangeStart)
        assertEquals(17, result.rangeEnd)
        assertTrue(result.suggestedName.startsWith("Anim_test_all_scenes_mp4_"))
        assertTrue(result.suggestedName.endsWith(".mp4"))
    }

    @Test
    fun prepare_alphaVideoPreservesTransparentBackgroundAndAddsSuffix() {
        val result = ExportRequestValidator.prepare(
            request = PendingExportRequest(
                format = ExportFormat.VIDEO_ALPHA_EXPERIMENTAL,
                projectName = "Anim test",
                sceneScope = ExportSceneScope.CURRENT_SCENE,
                backgroundMode = ExportBackgroundMode.TRANSPARENT,
                videoCodecName = "codec.alpha.test",
                videoColorFormat = 1234,
                fps = 12,
                width = 640,
                height = 480,
                quality = ExportQualityPreset.MEDIUM,
                exportAllFrames = true
            ),
            totalFrames = 6
        ).getOrThrow()

        assertEquals(ExportBackgroundMode.TRANSPARENT, result.backgroundMode)
        assertEquals("codec.alpha.test", result.videoCodecName)
        assertEquals(1234, result.videoColorFormat)
        assertTrue(result.suggestedName.startsWith("Anim_test_alpha_video_"))
        assertTrue(result.suggestedName.endsWith(".mp4"))
    }

    @Test
    fun settingsResolver_normalizesBackgroundByFormat() {
        assertTrue(ExportSettingsResolver.supportsTransparentBackground(ExportFormat.PNG_SEQUENCE))
        assertTrue(ExportSettingsResolver.supportsTransparentBackground(ExportFormat.GIF))
        assertTrue(ExportSettingsResolver.supportsTransparentBackground(ExportFormat.VIDEO_ALPHA_EXPERIMENTAL))
        assertFalse(ExportSettingsResolver.supportsTransparentBackground(ExportFormat.MP4_H264))
        assertEquals(
            ExportBackgroundMode.SOLID_COLOR,
            ExportSettingsResolver.normalizedBackgroundMode(
                format = ExportFormat.MP4_H264,
                requested = ExportBackgroundMode.TRANSPARENT
            )
        )
        assertEquals(
            ExportBackgroundMode.TRANSPARENT,
            ExportSettingsResolver.normalizedBackgroundMode(
                format = ExportFormat.GIF,
                requested = ExportBackgroundMode.TRANSPARENT
            )
        )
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
