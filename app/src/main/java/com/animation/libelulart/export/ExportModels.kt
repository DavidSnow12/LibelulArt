package com.animation.libelulart.export

import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExportResult(
    val success: Boolean,
    val outputUri: String? = null,
    val displayName: String? = null,
    val errorMessage: String? = null
)

enum class ExportFormat(
    val label: String,
    val mimeType: String?,
    val extension: String?,
    val destinationKind: ExportDestinationKind
) {
    PNG_SEQUENCE(
        label = "Secuencia PNG",
        mimeType = null,
        extension = null,
        destinationKind = ExportDestinationKind.DIRECTORY
    ),
    MP4_H264(
        label = "MP4",
        mimeType = "video/mp4",
        extension = "mp4",
        destinationKind = ExportDestinationKind.DOCUMENT
    ),
    VIDEO_ALPHA_EXPERIMENTAL(
        label = "MP4 Transparente",
        mimeType = "video/mp4",
        extension = "mp4",
        destinationKind = ExportDestinationKind.DOCUMENT
    ),
    GIF(
        label = "GIF",
        mimeType = "image/gif",
        extension = "gif",
        destinationKind = ExportDestinationKind.DOCUMENT
    )
}

enum class ExportQualityPreset(val label: String) {
    LOW("Baja"),
    MEDIUM("Media"),
    HIGH("Alta")
}

enum class ExportDestinationKind {
    DOCUMENT,
    DIRECTORY
}

enum class ExportSceneScope(val label: String) {
    CURRENT_SCENE("Escena actual"),
    ALL_SCENES("Todas las escenas")
}

enum class ExportBackgroundMode(val label: String) {
    SOLID_COLOR("Color"),
    TRANSPARENT("Transparente")
}

/**
 * A single audio clip destined to be mixed into the exported video.
 *
 * [file] is the resolved on-disk path of the audio. [startSlot] and
 * [startOffsetMs] mirror [com.animation.libelulart.model.AudioClip]'s
 * semantics so the mixer can align each clip to the same fps-grid as
 * the exported video frames. [volume] (0..1) and [muted] come from
 * the user's per-clip settings in the timeline.
 *
 * [peakSamples] are NOT carried here — they're a render-time concern
 * for the UI lane and would bloat the in-memory export snapshot.
 */
data class AudioMixClip(
    val file: java.io.File,
    val startSlot: Int,
    val startOffsetMs: Long,
    val durationMs: Long,
    val volume: Float,
    val muted: Boolean,
    val loop: Boolean
)

sealed interface ExportDestination {
    val uri: Uri

    data class Document(override val uri: Uri) : ExportDestination

    data class Directory(override val uri: Uri) : ExportDestination
}

data class PendingExportRequest(
    val format: ExportFormat,
    val projectName: String,
    val sceneScope: ExportSceneScope = ExportSceneScope.CURRENT_SCENE,
    val backgroundMode: ExportBackgroundMode = ExportBackgroundMode.SOLID_COLOR,
    val backgroundColor: Int = DEFAULT_EXPORT_BACKGROUND_COLOR,
    val videoCodecName: String? = null,
    val videoColorFormat: Int? = null,
    val fps: Int,
    val width: Int,
    val height: Int,
    val quality: ExportQualityPreset = ExportQualityPreset.MEDIUM,
    val exportAllFrames: Boolean = true,
    val rangeStart: Int = 0,
    val rangeEnd: Int = 0,
    val gifLoopCount: Int = 0,
    val manualBitrate: Int? = null,
    val outputWidth: Int? = null,
    val outputHeight: Int? = null,
    val audioMix: List<AudioMixClip>? = null,
    val audioProjectIdHint: String? = null
)

data class PreparedExportRequest(
    val format: ExportFormat,
    val projectName: String,
    val sceneScope: ExportSceneScope,
    val backgroundMode: ExportBackgroundMode,
    val backgroundColor: Int,
    val videoCodecName: String?,
    val videoColorFormat: Int?,
    val fps: Int,
    val width: Int,
    val height: Int,
    val quality: ExportQualityPreset,
    val rangeStart: Int,
    val rangeEnd: Int,
    val destinationKind: ExportDestinationKind,
    val suggestedName: String,
    val mimeType: String?,
    val gifLoopCount: Int = 0,
    val manualBitrate: Int? = null,
    val outputWidth: Int? = null,
    val outputHeight: Int? = null,
    val audioMix: List<AudioMixClip>? = null,
    val audioProjectIdHint: String? = null
)

data class ExportRequest(
    val format: ExportFormat,
    val projectName: String,
    val sceneScope: ExportSceneScope,
    val backgroundMode: ExportBackgroundMode,
    val backgroundColor: Int,
    val videoCodecName: String?,
    val videoColorFormat: Int?,
    val fps: Int,
    val width: Int,
    val height: Int,
    val quality: ExportQualityPreset,
    val rangeStart: Int,
    val rangeEnd: Int,
    val destination: ExportDestination,
    val suggestedName: String,
    val gifLoopCount: Int = 0,
    val manualBitrate: Int? = null,
    val outputWidth: Int? = null,
    val outputHeight: Int? = null,
    val audioMix: List<AudioMixClip>? = null,
    val audioProjectIdHint: String? = null
)

object ExportRequestValidator {

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw
            .trim()
            .replace(FILE_NAME_INVALID_CHARS, "_")
            .replace(WHITESPACE_REGEX, "_")
            .replace(MULTIPLE_UNDERSCORES_REGEX, "_")
            .trim('_', '.')

        return cleaned.ifBlank { "project" }
    }

    fun clampFps(fps: Int): Int = fps.coerceIn(1, 60)

    fun prepare(
        request: PendingExportRequest,
        totalFrames: Int
    ): Result<PreparedExportRequest> {
        if (totalFrames <= 0) {
            return Result.failure(IllegalArgumentException("No hay frames para exportar"))
        }

        val safeProjectName = sanitizeFileName(request.projectName)
        val safeWidth = request.width.coerceAtLeast(1)
        val safeHeight = request.height.coerceAtLeast(1)
        val safeFps = clampFps(request.fps)
        val lastFrameIndex = totalFrames - 1
        val safeBackgroundMode = ExportSettingsResolver.normalizedBackgroundMode(
            format = request.format,
            requested = request.backgroundMode
        )
        if (request.format == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL) {
            if (request.videoCodecName.isNullOrBlank() || request.videoColorFormat == null) {
                return Result.failure(
                    IllegalArgumentException("Este dispositivo no soporta exportacion MP4 con transparencia real")
                )
            }
        }
        val safeQuality = if (request.format == ExportFormat.PNG_SEQUENCE) {
            ExportQualityPreset.MEDIUM
        } else {
            request.quality
        }

        val shouldExportFullRange = request.sceneScope == ExportSceneScope.ALL_SCENES || request.exportAllFrames
        val (rangeStart, rangeEnd) = if (shouldExportFullRange) {
            0 to lastFrameIndex
        } else {
            val safeStart = request.rangeStart.coerceIn(0, lastFrameIndex)
            val safeEnd = request.rangeEnd.coerceIn(0, lastFrameIndex)
            if (safeStart > safeEnd) {
                return Result.failure(IllegalArgumentException("El rango de exportación es inválido"))
            }
            safeStart to safeEnd
        }

        val suggestedName = buildSuggestedName(
            projectName = safeProjectName,
            format = request.format,
            sceneScope = request.sceneScope
        )

        return Result.success(
            PreparedExportRequest(
                format = request.format,
                projectName = safeProjectName,
                sceneScope = request.sceneScope,
                backgroundMode = safeBackgroundMode,
                backgroundColor = request.backgroundColor,
                videoCodecName = request.videoCodecName,
                videoColorFormat = request.videoColorFormat,
                fps = safeFps,
                width = safeWidth,
                height = safeHeight,
                quality = safeQuality,
                rangeStart = rangeStart,
                rangeEnd = rangeEnd,
                destinationKind = request.format.destinationKind,
                suggestedName = suggestedName,
                mimeType = request.format.mimeType,
                gifLoopCount = request.gifLoopCount.coerceAtLeast(0),
                manualBitrate = request.manualBitrate?.coerceIn(500_000, 50_000_000),
                outputWidth = request.outputWidth?.coerceAtLeast(1),
                outputHeight = request.outputHeight?.coerceAtLeast(1),
                audioMix = request.audioMix?.filter { it.file.exists() && !it.muted },
                audioProjectIdHint = request.audioProjectIdHint
            )
        )
    }

    fun finalize(
        request: PreparedExportRequest,
        destinationUri: Uri
    ): Result<ExportRequest> {
        val destination = when (request.destinationKind) {
            ExportDestinationKind.DOCUMENT -> ExportDestination.Document(destinationUri)
            ExportDestinationKind.DIRECTORY -> ExportDestination.Directory(destinationUri)
        }

        return when {
            request.destinationKind == ExportDestinationKind.DOCUMENT &&
                destination !is ExportDestination.Document -> {
                Result.failure(IllegalArgumentException("Se esperaba un archivo de destino"))
            }
            request.destinationKind == ExportDestinationKind.DIRECTORY &&
                destination !is ExportDestination.Directory -> {
                Result.failure(IllegalArgumentException("Se esperaba una carpeta de destino"))
            }
            else -> Result.success(
                ExportRequest(
                    format = request.format,
                    projectName = request.projectName,
                    sceneScope = request.sceneScope,
                    backgroundMode = request.backgroundMode,
                    backgroundColor = request.backgroundColor,
                    videoCodecName = request.videoCodecName,
                    videoColorFormat = request.videoColorFormat,
                    fps = request.fps,
                    width = request.width,
                    height = request.height,
                    quality = request.quality,
                    rangeStart = request.rangeStart,
                    rangeEnd = request.rangeEnd,
                    destination = destination,
                    suggestedName = request.suggestedName,
                    gifLoopCount = request.gifLoopCount,
                    manualBitrate = request.manualBitrate,
                    outputWidth = request.outputWidth,
                    outputHeight = request.outputHeight,
                    audioMix = request.audioMix,
                    audioProjectIdHint = request.audioProjectIdHint
                )
            )
        }
    }

    private fun buildSuggestedName(
        projectName: String,
        format: ExportFormat,
        sceneScope: ExportSceneScope
    ): String {
        val timestamp = TIMESTAMP_FORMAT.format(Date())
        val scopeStem = if (sceneScope == ExportSceneScope.ALL_SCENES) {
            "${projectName}_all_scenes"
        } else {
            projectName
        }
        val stem = when (format) {
            ExportFormat.PNG_SEQUENCE -> "${scopeStem}_png_$timestamp"
            ExportFormat.MP4_H264 -> "${scopeStem}_mp4_$timestamp"
            ExportFormat.VIDEO_ALPHA_EXPERIMENTAL -> "${scopeStem}_alpha_video_$timestamp"
            ExportFormat.GIF -> "${scopeStem}_gif_$timestamp"
        }
        val extension = format.extension ?: return stem
        return "$stem.$extension"
    }

    private val TIMESTAMP_FORMAT = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    private val FILE_NAME_INVALID_CHARS = Regex("[\\\\/:*?\"<>|]")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val MULTIPLE_UNDERSCORES_REGEX = Regex("_+")
}

object ExportSettingsResolver {

    fun supportsTransparentBackground(format: ExportFormat): Boolean {
        return format != ExportFormat.MP4_H264
    }

    fun normalizedBackgroundMode(
        format: ExportFormat,
        requested: ExportBackgroundMode
    ): ExportBackgroundMode {
        return if (requested == ExportBackgroundMode.TRANSPARENT && !supportsTransparentBackground(format)) {
            ExportBackgroundMode.SOLID_COLOR
        } else {
            requested
        }
    }

    fun bitrateFor(preset: ExportQualityPreset): Int = when (preset) {
        ExportQualityPreset.LOW -> 2_000_000
        ExportQualityPreset.MEDIUM -> 6_000_000
        ExportQualityPreset.HIGH -> 12_000_000
    }

    fun resolvedBitrate(preset: ExportQualityPreset, manual: Int?): Int {
        return manual?.coerceIn(500_000, 50_000_000) ?: bitrateFor(preset)
    }

    fun gifScaleFor(preset: ExportQualityPreset): Float = when (preset) {
        ExportQualityPreset.LOW -> 0.5f
        ExportQualityPreset.MEDIUM -> 0.75f
        ExportQualityPreset.HIGH -> 1f
    }

    fun gifMaxLongSideFor(preset: ExportQualityPreset): Int = when (preset) {
        ExportQualityPreset.LOW -> 480
        ExportQualityPreset.MEDIUM -> 720
        ExportQualityPreset.HIGH -> 960
    }

    fun normalizedEvenDimensions(width: Int, height: Int): Pair<Int, Int> {
        val safeWidth = width.coerceAtLeast(1)
        val safeHeight = height.coerceAtLeast(1)
        val evenWidth = if (safeWidth % 2 == 0) safeWidth else safeWidth + 1
        val evenHeight = if (safeHeight % 2 == 0) safeHeight else safeHeight + 1
        return evenWidth to evenHeight
    }
}

const val DEFAULT_EXPORT_BACKGROUND_COLOR: Int = 0xFFFFFFFF.toInt()
