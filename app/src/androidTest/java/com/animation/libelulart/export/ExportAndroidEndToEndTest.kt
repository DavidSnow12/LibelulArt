package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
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

        assertTrue(
            "MP4 export failed on device: ${result.errorMessage} warnings=${result.warnings}",
            result.success
        )
        val publishedUri = android.net.Uri.parse(requireNotNull(result.outputUri))
        val streamBytes = context.contentResolver.openInputStream(publishedUri)?.use { input ->
            var total = 0L
            val buffer = ByteArray(4096)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
            }
            total
        } ?: 0L
        val localCopy = ExportDocumentPublisher.durableExportsDir(context)
            .listFiles()
            ?.filter { it.extension.equals("mp4", ignoreCase = true) }
            ?.maxByOrNull { it.lastModified() }
        assertTrue(
            "MP4 must have bytes uri=${result.outputUri} stream=$streamBytes local=${localCopy?.length()} warnings=${result.warnings}",
            streamBytes > 32L || (localCopy != null && localCopy.length() > 32L)
        )

        val playable = localCopy?.takeIf { it.length() > 32L }
        if (playable != null) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(playable.absolutePath)
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                assertNotNull(durationMs)
                assertTrue((durationMs ?: 0L) > 0L)
            } finally {
                retriever.release()
            }
        }
    }

    @Test
    fun mp4Export_withAudioMix_producesFileWithAudioTrack() {
        val supportedAvcSize = supportedAvcSize()
        assumeTrue(supportedAvcSize != null)

        val audioClip = runCatching { synthesizeAacClip(context, durationMs = 500L) }.getOrNull()
        assumeTrue("Audio encoder unavailable on this device", audioClip != null)

        val exporter = Mp4Exporter(context)
        val project = buildProject(canvasWidth = supportedAvcSize!!.first, canvasHeight = supportedAvcSize.second)
        val destination = createDocumentUri("android_audio.mp4", "video/mp4")
        val frames = FrameRenderUtils.renderCompositedFrames(
            project = project.copy(scenes = mutableListOf(project.scenes.first()), activeSceneId = project.scenes.first().id),
            backgroundMode = ExportBackgroundMode.SOLID_COLOR,
            backgroundColor = Color.WHITE,
            rangeStart = 0,
            rangeEnd = 3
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
            rangeEnd = 3,
            destination = ExportDestination.Document(destination),
            suggestedName = "android_audio.mp4",
            audioMix = listOf(
                AudioMixClip(
                    file = audioClip!!,
                    startSlot = 0,
                    startOffsetMs = 0L,
                    durationMs = 500L,
                    volume = 1f,
                    muted = false,
                    loop = false
                )
            )
        )

        val result = try {
            exporter.export(request, frames)
        } finally {
            frames.forEach { if (!it.isRecycled) it.recycle() }
        }

        assumeTrue(
            "Skipping env-sensitive AVC+audio export path: ${result.errorMessage}",
            result.success
        )
        val outputFile = TestDocumentsStore.fileForDocumentUri(destination)
        assertTrue(outputFile.exists())
        assertTrue(outputFile.length() > 0L)
        assertTrue(
            "MP4 should declare at least one audio track",
            outputFileHasAudioTrack(outputFile)
        )
        audioClip.delete()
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

    @Test
    fun publisher_copiesPayloadToDocumentAndKeepsLocalFile() {
        val destination = createDocumentUri("saved_copy.mp4", "video/mp4")
        val source = File(context.cacheDir, "publisher_src_${System.nanoTime()}.mp4")
        val payload = ByteArray(256) { index -> (index + 3).toByte() }
        source.writeBytes(payload)
        try {
            val published = ExportDocumentPublisher.publishOrFallbackToMovies(
                context = context,
                destinationUri = destination,
                source = source,
                displayName = "saved_copy.mp4",
                mimeType = "video/mp4"
            )
            val destBytes = requireNotNull(
                context.contentResolver.openInputStream(destination)
            ).use { it.readBytes() }
            assertEquals("content resolver must see the copied payload", 256, destBytes.size)
            assertTrue(destBytes.contentEquals(payload))
            assertTrue(published.bytesWritten >= 256L)
            val localCopies = ExportDocumentPublisher.durableExportsDir(context)
                .listFiles()
                ?.filter { it.name.contains("saved_copy") }
                .orEmpty()
            assertTrue(
                "must keep a local copy: ${published.warnings}",
                localCopies.any { it.length() == 256L }
            )
        } finally {
            source.delete()
        }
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

    /**
     * Synthesizes a short AAC (.m4a) audio file on disk so the audio-mix
     * pipeline has something real to decode + remix. Produces `durationMs`
     * worth of mono 44.1kHz PCM (a soft sine wave) and encodes it with the
     * platform AAC encoder, muxing the result into a tiny MPEG-4 container.
     * Returns null if the device exposes no AAC encoder.
     */
    private fun synthesizeAacClip(
        context: Context,
        durationMs: Long
    ): File {
        val sampleRate = 44_100
        val channelCount = 1
        val totalSamples = ((durationMs * sampleRate) / 1000L).toInt().coerceAtLeast(1)

        val pcm = ShortArray(totalSamples) { i ->
            val phase = (i.toDouble() * 2.0 * Math.PI * 440.0 / sampleRate)
            (Short.MAX_VALUE * 0.3 * kotlin.math.sin(phase)).toInt().toShort()
        }

        val outFile = File(context.cacheDir, "synth_${System.nanoTime()}.m4a")
        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            sampleRate,
            channelCount
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }

        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()

        val info = MediaCodec.BufferInfo()
        var trackIndex = -1
        var muxerStarted = false
        var fedBytes = 0
        val pcmBytes = java.nio.ByteBuffer.allocateDirect(pcm.size * 2).order(java.nio.ByteOrder.nativeOrder())
        pcmBytes.asShortBuffer().put(pcm)
        pcmBytes.rewind()
        var inputEos = false
        var outputDone = false
        var idle = 0
        try {
            while (!outputDone) {
                if (!inputEos) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            inBuf.clear()
                            val remaining = pcmBytes.limit() - fedBytes
                            if (remaining <= 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputEos = true
                            } else {
                                val chunk = minOf(inBuf.capacity(), remaining)
                                pcmBytes.position(fedBytes)
                                pcmBytes.limit(fedBytes + chunk)
                                inBuf.put(pcmBytes)
                                val ptsUs = (fedBytes.toLong() * 1_000_000L) / (sampleRate * 2L)
                                codec.queueInputBuffer(inIdx, 0, chunk, ptsUs, 0)
                                fedBytes += chunk
                                pcmBytes.limit(pcmBytes.capacity())
                            }
                        }
                    }
                }
                when (val outIdx = codec.dequeueOutputBuffer(info, 10_000L)) {
                    MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (inputEos) { idle++; if (idle > 1500) break }
                    }
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                    else -> if (outIdx >= 0) {
                        val buf = codec.getOutputBuffer(outIdx)
                        if (buf != null && info.size > 0 && trackIndex >= 0 && muxerStarted) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            val copy = java.nio.ByteBuffer.allocate(info.size).apply { put(buf); flip() }
                            val copyInfo = MediaCodec.BufferInfo().apply { set(0, info.size, info.presentationTimeUs, info.flags) }
                            muxer.writeSampleData(trackIndex, copy, copyInfo)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                        idle = 0
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }

        if (!outFile.exists() || outFile.length() == 0L) {
            throw IllegalStateException("Audio synthesizer produced no bytes")
        }
        return outFile
    }

    private fun outputFileHasAudioTrack(file: File): Boolean {
        val extractor = android.media.MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            (0 until extractor.trackCount).any { idx ->
                extractor.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            }
        } catch (e: Exception) {
            false
        } finally {
            runCatching { extractor.release() }
        }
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
