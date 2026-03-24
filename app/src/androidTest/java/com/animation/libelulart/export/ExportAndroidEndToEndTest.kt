package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.Layer
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.TiledLayerRaster
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.test.TestDocumentGateway
import com.animation.libelulart.test.TestDocumentsStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File

@RunWith(AndroidJUnit4::class)
class ExportAndroidEndToEndTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        TestDocumentsStore.clear(context)
    }

    @Test
    fun pngSequenceExport_allScenes_writesFoldersAndPngFramesThroughDocumentsProvider() {
        val exporter = PngSequenceExporter(context, TestDocumentGateway)
        val project = buildProject()
        val sceneBatches = FrameRenderUtils.renderSceneFrameBatches(
            project = project,
            backgroundMode = ExportBackgroundMode.TRANSPARENT,
            backgroundColor = Color.WHITE
        )
        val request = ExportRequest(
            format = ExportFormat.PNG_SEQUENCE,
            projectName = project.name,
            sceneScope = ExportSceneScope.ALL_SCENES,
            backgroundMode = ExportBackgroundMode.TRANSPARENT,
            backgroundColor = Color.WHITE,
            videoCodecName = null,
            videoColorFormat = null,
            fps = project.fps,
            width = project.canvasWidth,
            height = project.canvasHeight,
            quality = ExportQualityPreset.MEDIUM,
            rangeStart = 0,
            rangeEnd = 0,
            destination = ExportDestination.Directory(TestDocumentsStore.treeUri()),
            suggestedName = "android_png_suite"
        )

        val result = try {
            exporter.exportSceneBatches(request, sceneBatches)
        } finally {
            sceneBatches.forEach { batch ->
                batch.frames.forEach { if (!it.isRecycled) it.recycle() }
            }
        }

        assertTrue(result.errorMessage, result.success)
        val exportDir = TestDocumentsStore.fileForDocumentUri(android.net.Uri.parse(result.outputUri))
        assertTrue(exportDir.isDirectory)
        val sceneFolders = exportDir.listFiles()?.sortedBy { it.name }.orEmpty()
        assertEquals(2, sceneFolders.size)
        assertEquals("01_Intro", sceneFolders[0].name)
        assertEquals("02_Outro", sceneFolders[1].name)
        assertEquals(listOf("frame_0001.png", "frame_0002.png"), sceneFolders[0].list()?.sorted())
        assertEquals(listOf("frame_0001.png"), sceneFolders[1].list()?.sorted())
        assertPngDocument(sceneFolders[0].resolve("frame_0001.png"))
        assertPngDocument(sceneFolders[1].resolve("frame_0001.png"))
    }

    @Test
    fun pngSequenceExport_returnsFailureWhenProviderWriteFails() {
        val exporter = PngSequenceExporter(context, TestDocumentGateway)
        val project = buildProject()
        TestDocumentsStore.setFailOnOpenDisplayName("frame_0001.png")
        val frames = FrameRenderUtils.renderCompositedFrames(
            project = project.copy(scenes = mutableListOf(project.scenes.first()), activeSceneId = project.scenes.first().id),
            backgroundMode = ExportBackgroundMode.SOLID_COLOR,
            backgroundColor = Color.WHITE,
            rangeStart = 0,
            rangeEnd = 1
        )
        val request = ExportRequest(
            format = ExportFormat.PNG_SEQUENCE,
            projectName = project.name,
            sceneScope = ExportSceneScope.CURRENT_SCENE,
            backgroundMode = ExportBackgroundMode.SOLID_COLOR,
            backgroundColor = Color.WHITE,
            videoCodecName = null,
            videoColorFormat = null,
            fps = project.fps,
            width = project.canvasWidth,
            height = project.canvasHeight,
            quality = ExportQualityPreset.MEDIUM,
            rangeStart = 0,
            rangeEnd = 1,
            destination = ExportDestination.Directory(TestDocumentsStore.treeUri()),
            suggestedName = "android_png_fail"
        )

        val result = try {
            exporter.export(request, frames)
        } finally {
            frames.forEach { if (!it.isRecycled) it.recycle() }
        }

        assertFalse(result.success)
        assertTrue(result.errorMessage?.contains("Simulated write failure") == true)
    }

    @Test
    fun gifExport_writesRealGifDocumentThroughContentResolver() {
        val exporter = GifExporter(context, TestDocumentGateway)
        val project = buildProject()
        val destination = createDocumentUri("android_anim.gif", "image/gif")
        val frames = FrameRenderUtils.renderCompositedFrames(
            project = project.copy(scenes = mutableListOf(project.scenes.first()), activeSceneId = project.scenes.first().id),
            backgroundMode = ExportBackgroundMode.TRANSPARENT,
            backgroundColor = Color.WHITE,
            rangeStart = 0,
            rangeEnd = 1
        )
        val request = ExportRequest(
            format = ExportFormat.GIF,
            projectName = project.name,
            sceneScope = ExportSceneScope.CURRENT_SCENE,
            backgroundMode = ExportBackgroundMode.TRANSPARENT,
            backgroundColor = Color.WHITE,
            videoCodecName = null,
            videoColorFormat = null,
            fps = project.fps,
            width = project.canvasWidth,
            height = project.canvasHeight,
            quality = ExportQualityPreset.MEDIUM,
            rangeStart = 0,
            rangeEnd = 1,
            destination = ExportDestination.Document(destination),
            suggestedName = "android_anim.gif"
        )

        val result = try {
            exporter.export(request, frames)
        } finally {
            frames.forEach { if (!it.isRecycled) it.recycle() }
        }

        assertTrue(result.errorMessage, result.success)
        val outputFile = TestDocumentsStore.fileForDocumentUri(destination)
        assertTrue(outputFile.exists())
        val header = requireNotNull(context.contentResolver.openInputStream(destination)).buffered().use { input ->
            ByteArray(6).also { input.read(it) }
        }.decodeToString()
        assertTrue(header == "GIF89a" || header == "GIF87a")
    }

    @Ignore("Codec/file-descriptor path remains environment-sensitive on connected-device orchestration")
    @Test
    fun mp4Export_writesPlayableFileWhenAvcEncoderIsAvailable() {
        val supportedAvcSize = supportedAvcSize()
        assumeTrue(supportedAvcSize != null)

        val exporter = Mp4Exporter(context)
        val project = buildProject(canvasWidth = supportedAvcSize!!.first, canvasHeight = supportedAvcSize.second)
        val destination = createDocumentUri("android_anim.mp4", "video/mp4")
        val frames = FrameRenderUtils.renderCompositedFrames(
            project = project.copy(scenes = mutableListOf(project.scenes.first()), activeSceneId = project.scenes.first().id),
            backgroundMode = ExportBackgroundMode.SOLID_COLOR,
            backgroundColor = Color.WHITE,
            rangeStart = 0,
            rangeEnd = 1
        )
        val request = ExportRequest(
            format = ExportFormat.MP4_H264,
            projectName = project.name,
            sceneScope = ExportSceneScope.CURRENT_SCENE,
            backgroundMode = ExportBackgroundMode.SOLID_COLOR,
            backgroundColor = Color.WHITE,
            videoCodecName = null,
            videoColorFormat = null,
            fps = project.fps,
            width = project.canvasWidth,
            height = project.canvasHeight,
            quality = ExportQualityPreset.LOW,
            rangeStart = 0,
            rangeEnd = 1,
            destination = ExportDestination.Document(destination),
            suggestedName = "android_anim.mp4"
        )

        val result = try {
            exporter.export(request, frames)
        } finally {
            frames.forEach { if (!it.isRecycled) it.recycle() }
        }

        assertTrue(result.errorMessage, result.success)
        val outputFile = TestDocumentsStore.fileForDocumentUri(destination)
        assertTrue(outputFile.exists())
        assertTrue(outputFile.length() > 0L)

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(outputFile.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            assertNotNull(durationMs)
            assertTrue((durationMs ?: 0L) > 0L)
        } finally {
            retriever.release()
        }
    }

    @Test
    fun alphaVideoProbe_resolvesAndAlphaExportRunsOnlyWhenSupported() {
        val capability = runBlocking {
            AlphaVideoCapabilityProbe(context).probe(force = true)
        }

        assertFalse(capability is AlphaVideoCapability.Unknown)
        assertFalse(capability is AlphaVideoCapability.Checking)

        if (capability !is AlphaVideoCapability.Supported) return

        val exporter = AlphaVideoExporter(context)
        val project = buildProject()
        val destination = createDocumentUri("android_alpha.mp4", "video/mp4")
        val frames = FrameRenderUtils.renderCompositedFrames(
            project = project.copy(scenes = mutableListOf(project.scenes.first()), activeSceneId = project.scenes.first().id),
            backgroundMode = ExportBackgroundMode.TRANSPARENT,
            backgroundColor = Color.WHITE,
            rangeStart = 0,
            rangeEnd = 1
        )
        val request = ExportRequest(
            format = ExportFormat.VIDEO_ALPHA_EXPERIMENTAL,
            projectName = project.name,
            sceneScope = ExportSceneScope.CURRENT_SCENE,
            backgroundMode = ExportBackgroundMode.TRANSPARENT,
            backgroundColor = Color.WHITE,
            videoCodecName = capability.codecName,
            videoColorFormat = capability.colorFormat,
            fps = project.fps,
            width = project.canvasWidth,
            height = project.canvasHeight,
            quality = ExportQualityPreset.LOW,
            rangeStart = 0,
            rangeEnd = 1,
            destination = ExportDestination.Document(destination),
            suggestedName = "android_alpha.mp4"
        )

        val result = try {
            exporter.export(request, frames)
        } finally {
            frames.forEach { if (!it.isRecycled) it.recycle() }
        }

        assertTrue(result.errorMessage, result.success)
        val outputFile = TestDocumentsStore.fileForDocumentUri(destination)
        assertTrue(outputFile.exists())
        assertTrue(outputFile.length() > 0L)
    }

    private fun createDocumentUri(displayName: String, mimeType: String): android.net.Uri {
        return TestDocumentGateway.createDocument(
            context = context,
            parentDocumentUri = TestDocumentsStore.rootDocumentUri(),
            mimeType = mimeType,
            displayName = displayName
        )
    }

    private fun supportedAvcSize(): Pair<Int, Int>? {
        val candidateSizes = listOf(128, 192, 256, 320, 480, 640)
        return MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.asSequence()
            .filter { info -> info.isEncoder && info.supportedTypes.any { it == MediaFormat.MIMETYPE_VIDEO_AVC } }
            .mapNotNull { info ->
                runCatching { info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities }.getOrNull()
            }
            .mapNotNull { capabilities ->
                candidateSizes.firstOrNull { size ->
                    capabilities.supportedWidths.contains(size) &&
                        capabilities.supportedHeights.contains(size) &&
                        capabilities.areSizeAndRateSupported(size, size, 8.0)
                }?.let { size -> size to size }
            }
            .firstOrNull()
    }

    private fun hasAvcSurfaceEncoder(): Boolean {
        return MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.any { info ->
            info.isEncoder &&
                info.supportedTypes.any { it == MediaFormat.MIMETYPE_VIDEO_AVC } &&
                runCatching {
                    info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                        .colorFormats
                        .contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                }.getOrDefault(false)
        }
    }

    private fun assertPngDocument(file: File) {
        assertTrue(file.exists())
        val documentUri = TestDocumentsStore.documentUri(TestDocumentsStore.documentIdForFile(file, context))
        val decoded = requireNotNull(context.contentResolver.openInputStream(documentUri)).use { stream ->
            android.graphics.BitmapFactory.decodeStream(stream)
        }
        assertNotNull(decoded)
        decoded?.recycle()
    }

    private fun buildProject(
        canvasWidth: Int = 32,
        canvasHeight: Int = 32
    ): AnimationProject {
        val introScene = Scene(
            name = "Intro",
            blocks = mutableListOf(
                buildBlock(
                    timeIndex = 0,
                    color = Color.RED,
                    rect = Rect(
                        canvasWidth / 8,
                        canvasHeight / 8,
                        canvasWidth / 2,
                        canvasHeight / 2
                    ),
                    name = "Intro 1",
                    canvasWidth = canvasWidth,
                    canvasHeight = canvasHeight
                ),
                buildBlock(
                    timeIndex = 1,
                    color = Color.BLUE,
                    rect = Rect(
                        canvasWidth / 2,
                        canvasHeight / 2,
                        (canvasWidth * 15) / 16,
                        (canvasHeight * 15) / 16
                    ),
                    name = "Intro 2",
                    canvasWidth = canvasWidth,
                    canvasHeight = canvasHeight
                )
            )
        )
        val outroScene = Scene(
            name = "Outro",
            blocks = mutableListOf(
                buildBlock(
                    timeIndex = 0,
                    color = Color.GREEN,
                    rect = Rect(
                        canvasWidth / 4,
                        canvasHeight / 4,
                        (canvasWidth * 3) / 4,
                        (canvasHeight * 3) / 4
                    ),
                    name = "Outro 1",
                    canvasWidth = canvasWidth,
                    canvasHeight = canvasHeight
                )
            )
        )
        return AnimationProject(
            name = "Android Export QA",
            scenes = mutableListOf(introScene, outroScene),
            activeSceneId = introScene.id,
            fps = 8,
            canvasColor = Color.WHITE,
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            workspaceWidth = canvasWidth,
            workspaceHeight = canvasHeight,
            stageLeft = 0,
            stageTop = 0
        )
    }

    private fun buildBlock(
        timeIndex: Int,
        color: Int,
        rect: Rect,
        name: String,
        canvasWidth: Int,
        canvasHeight: Int
    ): TimelineBlock {
        return TimelineBlock(
            name = name,
            timeIndex = timeIndex,
            laneIndex = 0,
            zOrder = 0,
            frame = Frame(
                layers = mutableListOf(
                    Layer(
                        name = "Drawing",
                        raster = buildRaster(rect, color, canvasWidth, canvasHeight)
                    )
                )
            )
        )
    }

    private fun buildRaster(rect: Rect, color: Int, canvasWidth: Int, canvasHeight: Int): TiledLayerRaster {
        val raster = TiledLayerRaster(width = canvasWidth, height = canvasHeight)
        val bitmap = Bitmap.createBitmap(rect.width().coerceAtLeast(1), rect.height().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        raster.drawBitmapAt(bitmap, rect.left.toFloat(), rect.top.toFloat())
        bitmap.recycle()
        return raster
    }
}
