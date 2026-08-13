package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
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
class GifExporterTest {

    private lateinit var context: Context
    private lateinit var gateway: FakeDocumentExportGateway
    private lateinit var exporter: GifExporter

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        gateway = FakeDocumentExportGateway()
        exporter = GifExporter(context, gateway)
    }

    @After
    fun tearDown() {
        gateway.cleanup()
    }

    @Test
    fun export_writesValidGifHeaderToDocumentUri() {
        val destinationUri = gateway.createDocument(
            context = context,
            parentDocumentUri = gateway.rootTreeUri(),
            mimeType = "image/gif",
            displayName = "test.gif"
        )

        val result = exporter.export(
            request = ExportRequest(
                format = ExportFormat.GIF,
                projectName = "Test",
                sceneScope = ExportSceneScope.CURRENT_SCENE,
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
                destination = ExportDestination.Document(destinationUri),
                suggestedName = "test.gif"
            ),
            frames = listOf(solidBitmap(0xFFFF0000.toInt()), solidBitmap(0x00000000))
        )

        assertTrue(result.success)
        val bytes = gateway.fileFor(destinationUri).readBytes()
        assertTrue(bytes.size > 6)
        val header = bytes.copyOfRange(0, 6).toString(Charsets.US_ASCII)
        assertEquals("GIF89a", header)
    }

    @Test
    fun export_returnsFailureWhenDestinationFails() {
        val destinationUri = gateway.createDocument(
            context = context,
            parentDocumentUri = gateway.rootTreeUri(),
            mimeType = "image/gif",
            displayName = "broken.gif"
        )
        gateway.failOnOpenOutputStream = true

        val result = exporter.export(
            request = ExportRequest(
                format = ExportFormat.GIF,
                projectName = "Test",
                sceneScope = ExportSceneScope.CURRENT_SCENE,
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
                destination = ExportDestination.Document(destinationUri),
                suggestedName = "broken.gif"
            ),
            frames = listOf(solidBitmap(0xFFFF0000.toInt()))
        )

        assertFalse(result.success)
        assertTrue(result.errorMessage?.contains("failure", ignoreCase = true) == true)
    }

    @Test
    fun export_cancelDoesNotWriteDestination() {
        val destinationUri = gateway.createDocument(
            context = context,
            parentDocumentUri = gateway.rootTreeUri(),
            mimeType = "image/gif",
            displayName = "cancelled.gif"
        )
        val destFile = gateway.fileFor(destinationUri)
        destFile.writeText("keep-me")

        val frames = listOf(solidBitmap(0xFFFF0000.toInt()), solidBitmap(0xFF00FF00.toInt()))
        try {
            exporter.export(
                request = ExportRequest(
                    format = ExportFormat.GIF,
                    projectName = "Test",
                    sceneScope = ExportSceneScope.CURRENT_SCENE,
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
                    destination = ExportDestination.Document(destinationUri),
                    suggestedName = "cancelled.gif"
                ),
                provider = bitmapListAsFrameProvider(frames),
                ownsFrames = false,
                onProgress = { done, _ ->
                    if (done >= 1) throw ExportCancelledException()
                }
            )
            org.junit.Assert.fail("Expected ExportCancelledException")
        } catch (_: ExportCancelledException) {
        }

        assertEquals("keep-me", destFile.readText())
    }

    @Test
    fun export_fromProvider_recyclesOwnedFrames() {
        val destinationUri = gateway.createDocument(
            context = context,
            parentDocumentUri = gateway.rootTreeUri(),
            mimeType = "image/gif",
            displayName = "stream.gif"
        )
        val frames = listOf(solidBitmap(0xFFFF0000.toInt()), solidBitmap(0xFF00FF00.toInt()))
        var created = 0
        val provider = object : ExportFrameProvider {
            override val frameCount: Int = frames.size
            override fun createFrame(index: Int): Bitmap {
                created++
                return frames[index]
            }
        }
        val result = exporter.export(
            request = ExportRequest(
                format = ExportFormat.GIF,
                projectName = "Test",
                sceneScope = ExportSceneScope.CURRENT_SCENE,
                backgroundMode = ExportBackgroundMode.SOLID_COLOR,
                backgroundColor = DEFAULT_EXPORT_BACKGROUND_COLOR,
                videoCodecName = null,
                videoColorFormat = null,
                fps = 8,
                width = 4,
                height = 4,
                quality = ExportQualityPreset.LOW,
                rangeStart = 0,
                rangeEnd = 1,
                destination = ExportDestination.Document(destinationUri),
                suggestedName = "stream.gif"
            ),
            provider = provider,
            ownsFrames = true
        )
        assertTrue(result.success)
        assertEquals(2, created)
        assertTrue(frames.all { it.isRecycled })
    }

    private fun solidBitmap(color: Int): Bitmap {
        return Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).also { it.eraseColor(color) }
    }
}
