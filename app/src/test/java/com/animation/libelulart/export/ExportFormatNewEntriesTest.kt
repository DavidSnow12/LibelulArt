package com.animation.libelulart.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportFormatNewEntriesTest {

    @Test
    fun newFormats_haveExpectedDestinationKinds() {
        assertEquals(ExportDestinationKind.DOCUMENT, ExportFormat.WEBP_ANIMATED.destinationKind)
        assertEquals(ExportDestinationKind.DOCUMENT, ExportFormat.SPRITE_SHEET.destinationKind)
        assertEquals(ExportDestinationKind.DIRECTORY, ExportFormat.EXPORT_BUNDLE.destinationKind)
        assertEquals("webp", ExportFormat.WEBP_ANIMATED.extension)
        assertEquals("png", ExportFormat.SPRITE_SHEET.extension)
    }

    @Test
    fun prepare_buildsNamesForNewFormats() {
        val webp = ExportRequestValidator.prepare(
            PendingExportRequest(
                format = ExportFormat.WEBP_ANIMATED,
                projectName = "Demo",
                fps = 12,
                width = 100,
                height = 100
            ),
            totalFrames = 5
        ).getOrThrow()
        assertTrue(webp.suggestedName.contains("webp"))
        assertTrue(webp.suggestedName.endsWith(".webp"))

        val sprite = ExportRequestValidator.prepare(
            PendingExportRequest(
                format = ExportFormat.SPRITE_SHEET,
                projectName = "Demo",
                fps = 12,
                width = 100,
                height = 100,
                spriteColumns = 4
            ),
            totalFrames = 5
        ).getOrThrow()
        assertEquals(4, sprite.spriteColumns)
        assertTrue(sprite.suggestedName.contains("sprites"))

        val bundle = ExportRequestValidator.prepare(
            PendingExportRequest(
                format = ExportFormat.EXPORT_BUNDLE,
                projectName = "Demo",
                fps = 12,
                width = 100,
                height = 100
            ),
            totalFrames = 5
        ).getOrThrow()
        assertEquals(ExportDestinationKind.DIRECTORY, bundle.destinationKind)
        assertTrue(bundle.suggestedName.contains("bundle"))
    }

    @Test
    fun lockFrameSize_forcesCanvasAndSolidBackground() {
        val prepared = ExportRequestValidator.prepare(
            PendingExportRequest(
                format = ExportFormat.MP4_H264,
                projectName = "Demo",
                fps = 24,
                width = 1920,
                height = 1080,
                outputWidth = 640,
                outputHeight = 360,
                backgroundMode = ExportBackgroundMode.TRANSPARENT,
                lockFrameSize = true
            ),
            totalFrames = 10
        ).getOrThrow()
        assertEquals(1920, prepared.outputWidth)
        assertEquals(1080, prepared.outputHeight)
        assertEquals(ExportBackgroundMode.SOLID_COLOR, prepared.backgroundMode)
        assertEquals(ExportFitMode.FIT_CONTAIN, prepared.fitMode)
        assertTrue(prepared.lockFrameSize)
    }

    @Test
    fun supportsTransparent_bundleFalse() {
        assertFalse(ExportSettingsResolver.supportsTransparentBackground(ExportFormat.EXPORT_BUNDLE))
        assertTrue(ExportSettingsResolver.supportsTransparentBackground(ExportFormat.WEBP_ANIMATED))
        assertTrue(ExportSettingsResolver.supportsTransparentBackground(ExportFormat.SPRITE_SHEET))
    }
}
