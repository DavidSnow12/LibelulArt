package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PngSequenceExporterTest {

    private lateinit var context: Context
    private lateinit var gateway: FakeDocumentExportGateway
    private lateinit var exporter: PngSequenceExporter

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        gateway = FakeDocumentExportGateway()
        exporter = PngSequenceExporter(context, gateway)
    }

    @After
    fun tearDown() {
        gateway.cleanup()
    }

    @Test
    fun exportSceneBatches_createsSceneFoldersAndFrameFiles() {
        val request = exportRequest()
        val result = exporter.exportSceneBatches(
            request = request,
            sceneBatches = listOf(
                FrameRenderUtils.SceneFrameBatch(
                    sceneIndex = 0,
                    sceneName = "Intro",
                    frames = listOf(solidBitmap(0xFFFF0000.toInt()), solidBitmap(0xFF00FF00.toInt()))
                ),
                FrameRenderUtils.SceneFrameBatch(
                    sceneIndex = 1,
                    sceneName = "Outro",
                    frames = listOf(solidBitmap(0xFF0000FF.toInt()))
                )
            )
        )

        assertTrue(result.success)
        val exportDir = gateway.fileFor(android.net.Uri.parse(result.outputUri))
        assertTrue(File(exportDir, "01_Intro/frame_0001.png").exists())
        assertTrue(File(exportDir, "01_Intro/frame_0002.png").exists())
        assertTrue(File(exportDir, "02_Outro/frame_0001.png").exists())
    }

    @Test
    fun export_returnsFailureWhenOutputStreamFails() {
        gateway.failOnOpenOutputStream = true

        val result = exporter.export(
            request = exportRequest(),
            frames = listOf(solidBitmap(0xFFFF0000.toInt()))
        )

        assertFalse(result.success)
        assertTrue(result.errorMessage?.contains("failure", ignoreCase = true) == true)
        assertFalse(
            "failed export must not leave the destination folder",
            File(gateway.fileFor(gateway.rootTreeUri()), "png_export").exists()
        )
    }

    @Test
    fun export_cancelRemovesPartialFolder() {
        val frames = listOf(solidBitmap(0xFFFF0000.toInt()), solidBitmap(0xFF00FF00.toInt()))
        try {
            exporter.export(
                request = exportRequest(),
                provider = bitmapListAsFrameProvider(frames),
                ownsFrames = false,
                onProgress = { done, _ ->
                    if (done >= 1) throw ExportCancelledException()
                }
            )
            org.junit.Assert.fail("Expected ExportCancelledException")
        } catch (_: ExportCancelledException) {
        }
        assertFalse(File(gateway.fileFor(gateway.rootTreeUri()), "png_export").exists())
    }

    private fun exportRequest(): ExportRequest {
        return ExportRequest(
            format = ExportFormat.PNG_SEQUENCE,
            projectName = "Test",
            sceneScope = ExportSceneScope.ALL_SCENES,
            backgroundMode = ExportBackgroundMode.TRANSPARENT,
            backgroundColor = DEFAULT_EXPORT_BACKGROUND_COLOR,
            videoCodecName = null,
            videoColorFormat = null,
            fps = 8,
            width = 4,
            height = 4,
            quality = ExportQualityPreset.MEDIUM,
            rangeStart = 0,
            rangeEnd = 1,
            destination = ExportDestination.Directory(gateway.rootTreeUri()),
            suggestedName = "png_export"
        )
    }

    private fun solidBitmap(color: Int): Bitmap {
        return Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).also { it.eraseColor(color) }
    }
}
