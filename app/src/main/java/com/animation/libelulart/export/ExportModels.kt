package com.animation.libelulart.export

import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class ExportResult(
    val success: Boolean,
    val outputUri: String? = null,
    val displayName: String? = null,
    val errorMessage: String? = null,
    /**
     * Sprint3 E-3: non-fatal issues (missing audio clips, silent decode, etc.).
     * Empty when the export completed cleanly.
     */
    val warnings: List<String> = emptyList()
)

/**
 * Sprint3 E-8: how the stage is mapped into the export frame when aspect
 * ratios differ from the project canvas.
 */
enum class ExportFitMode(val label: String) {
    /** Letterbox/pillarbox preserving aspect (default). */
    FIT_CONTAIN("Contain"),
    /** Fill the frame, cropping overflow. */
    FIT_COVER("Cover"),
    /** Stretch to fill (may distort). */
    STRETCH("Stretch"),
    /** Keep source pixel size; pad to even codec dims only. */
    ORIGINAL("Original")
}

/**
 * Sprint3 E-7: one-tap export dimension / quality recipes.
 */
enum class ExportQuickPreset(val label: String) {
    ORIGINAL("Original"),
    HD_720("720p"),
    FULL_HD("1080p"),
    UHD_4K("4K"),
    INSTAGRAM_SQUARE("IG 1080²"),
    YOUTUBE_4K60("YT 4K60"),
    GIF_COMPACT("GIF 480"),
    MP4_PROXY("Proxy 540")
}

/**
 * Sprint3 E-17: color tagging for MP4 / Alpha export containers.
 * Applied via MediaFormat KEY_COLOR_* when the codec accepts them.
 */
enum class ExportColorSpace(val label: String) {
    /** Standard Rec.709 / sRGB SDR (default, maximum compatibility). */
    SRGB("sRGB"),
    /** Display-P3 wide gamut (tagged as BT.2020-ish where supported). */
    DISPLAY_P3("Display-P3"),
    /** HDR10 / BT.2100 PQ transfer (device + player dependent). */
    BT2100_PQ("HDR PQ")
}

/**
 * Sprint3 E-18: bitrate control strategy for MP4 / Alpha.
 */
enum class ExportBitrateMode(val label: String) {
    /** Constant bitrate (stable size, less flexible quality). */
    CBR("CBR"),
    /** Variable bitrate (quality-oriented single pass). */
    VBR("VBR"),
    /**
     * Two-pass VBR: first pass encodes to a temp file to measure size,
     * second pass re-encodes to the destination with adjusted target bitrate.
     */
    TWO_PASS("2-pass")
}

/**
 * Sprint3 E-6: pull frames one-by-one so exporters never hold the full
 * animation in RAM. [createFrame] transfers ownership to the caller.
 */
interface ExportFrameProvider {
    val frameCount: Int
    fun createFrame(index: Int): android.graphics.Bitmap
}

fun bitmapListAsFrameProvider(frames: List<android.graphics.Bitmap>): ExportFrameProvider =
    object : ExportFrameProvider {
        override val frameCount: Int = frames.size
        override fun createFrame(index: Int): android.graphics.Bitmap = frames[index]
    }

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
    ),
    /** Sprint3 E-13: animated WebP (single file). */
    WEBP_ANIMATED(
        label = "WebP",
        mimeType = "image/webp",
        extension = "webp",
        destinationKind = ExportDestinationKind.DOCUMENT
    ),
    /** Sprint3 E-14: NxM sprite sheet / atlas as PNG. */
    SPRITE_SHEET(
        label = "Sprite sheet",
        mimeType = "image/png",
        extension = "png",
        destinationKind = ExportDestinationKind.DOCUMENT
    ),
    /**
     * Sprint3 E-10: folder bundle with manifest + per-scene thumbnail +
     * MP4 (when possible) + frame strip preview.
     */
    EXPORT_BUNDLE(
        label = "Bundle",
        mimeType = null,
        extension = null,
        destinationKind = ExportDestinationKind.DIRECTORY
    ),
    /**
     * Sprint3 E-20: Lottie-compatible JSON (shape/text layers from project
     * structure — not full raster Lottie).
     */
    LOTTIE_JSON(
        label = "Lottie",
        mimeType = "application/json",
        extension = "json",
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
    val loop: Boolean,
    /** Sprint3 E-16: linear fade-in length (ms) applied at clip start. */
    val fadeInMs: Long = 0L,
    /** Sprint3 E-16: linear fade-out length (ms) applied at clip end. */
    val fadeOutMs: Long = 0L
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
    val audioProjectIdHint: String? = null,
    /** Sprint3 E-8 */
    val fitMode: ExportFitMode = ExportFitMode.FIT_CONTAIN,
    /** Sprint3 E-7 */
    val quickPreset: ExportQuickPreset = ExportQuickPreset.ORIGINAL,
    /** Project timeline fps (source). Used for E-11 oversampling when ≠ [fps]. */
    val sourceFps: Int = 0,
    /**
     * Sprint3 E-14: sprite sheet columns (0 = auto √N).
     * Ignored for other formats.
     */
    val spriteColumns: Int = 0,
    /**
     * Sprint3 E-19: when true, force output size = project canvas and
     * solid background (stable batch renders).
     */
    val lockFrameSize: Boolean = false,
    /** Sprint3 E-17 */
    val colorSpace: ExportColorSpace = ExportColorSpace.SRGB,
    /** Sprint3 E-18 */
    val bitrateMode: ExportBitrateMode = ExportBitrateMode.VBR,
    /** Sprint3 E-24: optional override; empty fields fall back to project metadata. */
    val metadataTitle: String = "",
    val metadataAuthor: String = "",
    val metadataLicense: String = "",
    val metadataDescription: String = "",
    val metadataCopyright: String = "",
    /** Sprint3 E-25: prefer Surface input path when the encoder supports it. */
    val preferSurfaceInput: Boolean = false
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
    val audioProjectIdHint: String? = null,
    val fitMode: ExportFitMode = ExportFitMode.FIT_CONTAIN,
    val quickPreset: ExportQuickPreset = ExportQuickPreset.ORIGINAL,
    val sourceFps: Int = 0,
    val spriteColumns: Int = 0,
    val lockFrameSize: Boolean = false,
    val colorSpace: ExportColorSpace = ExportColorSpace.SRGB,
    val bitrateMode: ExportBitrateMode = ExportBitrateMode.VBR,
    val metadataTitle: String = "",
    val metadataAuthor: String = "",
    val metadataLicense: String = "",
    val metadataDescription: String = "",
    val metadataCopyright: String = "",
    val preferSurfaceInput: Boolean = false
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
    val audioProjectIdHint: String? = null,
    val fitMode: ExportFitMode = ExportFitMode.FIT_CONTAIN,
    val quickPreset: ExportQuickPreset = ExportQuickPreset.ORIGINAL,
    val sourceFps: Int = 0,
    /** Sprint3 E-12: chapters from timeline markers (written as FFMETADATA sidecar). */
    val chapters: List<ExportChapter> = emptyList(),
    val spriteColumns: Int = 0,
    val lockFrameSize: Boolean = false,
    val colorSpace: ExportColorSpace = ExportColorSpace.SRGB,
    val bitrateMode: ExportBitrateMode = ExportBitrateMode.VBR,
    val metadataTitle: String = "",
    val metadataAuthor: String = "",
    val metadataLicense: String = "",
    val metadataDescription: String = "",
    val metadataCopyright: String = "",
    val preferSurfaceInput: Boolean = false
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
        val safeQuality = if (
            request.format == ExportFormat.PNG_SEQUENCE ||
            request.format == ExportFormat.EXPORT_BUNDLE
        ) {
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

        // Sprint3 E-19: lock to canvas size + solid bg for deterministic batch.
        val locked = request.lockFrameSize
        val outW = if (locked) safeWidth else request.outputWidth?.coerceAtLeast(1)
        val outH = if (locked) safeHeight else request.outputHeight?.coerceAtLeast(1)
        val fit = if (locked) ExportFitMode.FIT_CONTAIN else request.fitMode
        val bgMode = if (locked) {
            ExportBackgroundMode.SOLID_COLOR
        } else {
            safeBackgroundMode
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
                backgroundMode = bgMode,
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
                outputWidth = outW,
                outputHeight = outH,
                audioMix = request.audioMix?.filter { it.file.exists() && !it.muted },
                audioProjectIdHint = request.audioProjectIdHint,
                fitMode = fit,
                quickPreset = request.quickPreset,
                sourceFps = request.sourceFps.coerceAtLeast(0),
                spriteColumns = request.spriteColumns.coerceAtLeast(0),
                lockFrameSize = locked,
                colorSpace = request.colorSpace,
                bitrateMode = request.bitrateMode,
                metadataTitle = request.metadataTitle.trim(),
                metadataAuthor = request.metadataAuthor.trim(),
                metadataLicense = request.metadataLicense.trim(),
                metadataDescription = request.metadataDescription.trim(),
                metadataCopyright = request.metadataCopyright.trim(),
                preferSurfaceInput = request.preferSurfaceInput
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
                    chapters = emptyList(),
                    audioMix = request.audioMix,
                    audioProjectIdHint = request.audioProjectIdHint,
                    fitMode = request.fitMode,
                    quickPreset = request.quickPreset,
                    sourceFps = request.sourceFps,
                    spriteColumns = request.spriteColumns,
                    lockFrameSize = request.lockFrameSize,
                    colorSpace = request.colorSpace,
                    bitrateMode = request.bitrateMode,
                    metadataTitle = request.metadataTitle,
                    metadataAuthor = request.metadataAuthor,
                    metadataLicense = request.metadataLicense,
                    metadataDescription = request.metadataDescription,
                    metadataCopyright = request.metadataCopyright,
                    preferSurfaceInput = request.preferSurfaceInput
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
            ExportFormat.WEBP_ANIMATED -> "${scopeStem}_webp_$timestamp"
            ExportFormat.SPRITE_SHEET -> "${scopeStem}_sprites_$timestamp"
            ExportFormat.EXPORT_BUNDLE -> "${scopeStem}_bundle_$timestamp"
            ExportFormat.LOTTIE_JSON -> "${scopeStem}_lottie_$timestamp"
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
        return when (format) {
            ExportFormat.MP4_H264,
            ExportFormat.EXPORT_BUNDLE,
            ExportFormat.LOTTIE_JSON -> false
            else -> true
        }
    }

    /**
     * Sprint3 E-24: resolved export metadata (request overrides project fields).
     */
    fun resolvedExportMetadata(
        request: ExportRequest,
        projectTitleFallback: String
    ): ResolvedExportMetadata {
        return ResolvedExportMetadata(
            title = request.metadataTitle.ifBlank { projectTitleFallback },
            author = request.metadataAuthor,
            license = request.metadataLicense,
            description = request.metadataDescription,
            copyright = request.metadataCopyright,
            software = "LibelulArt"
        )
    }

    data class ResolvedExportMetadata(
        val title: String,
        val author: String,
        val license: String,
        val description: String,
        val copyright: String,
        val software: String
    )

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

    /**
     * Sprint3 E-17: apply MediaFormat color tags. Returns warnings when
     * the device/API rejects a tag (export continues with defaults).
     */
    fun applyColorSpaceToFormat(
        format: android.media.MediaFormat,
        colorSpace: ExportColorSpace
    ): List<String> {
        val warnings = mutableListOf<String>()
        // Constants available from API 24+.
        try {
            when (colorSpace) {
                ExportColorSpace.SRGB -> {
                    format.setInteger(
                        android.media.MediaFormat.KEY_COLOR_STANDARD,
                        android.media.MediaFormat.COLOR_STANDARD_BT709
                    )
                    format.setInteger(
                        android.media.MediaFormat.KEY_COLOR_TRANSFER,
                        android.media.MediaFormat.COLOR_TRANSFER_SDR_VIDEO
                    )
                    format.setInteger(
                        android.media.MediaFormat.KEY_COLOR_RANGE,
                        android.media.MediaFormat.COLOR_RANGE_LIMITED
                    )
                }
                ExportColorSpace.DISPLAY_P3 -> {
                    format.setInteger(
                        android.media.MediaFormat.KEY_COLOR_STANDARD,
                        android.media.MediaFormat.COLOR_STANDARD_BT2020
                    )
                    format.setInteger(
                        android.media.MediaFormat.KEY_COLOR_TRANSFER,
                        android.media.MediaFormat.COLOR_TRANSFER_SDR_VIDEO
                    )
                    format.setInteger(
                        android.media.MediaFormat.KEY_COLOR_RANGE,
                        android.media.MediaFormat.COLOR_RANGE_FULL
                    )
                    warnings.add("Display-P3: tagged as BT.2020 SDR (playback-dependent)")
                }
                ExportColorSpace.BT2100_PQ -> {
                    format.setInteger(
                        android.media.MediaFormat.KEY_COLOR_STANDARD,
                        android.media.MediaFormat.COLOR_STANDARD_BT2020
                    )
                    format.setInteger(
                        android.media.MediaFormat.KEY_COLOR_TRANSFER,
                        android.media.MediaFormat.COLOR_TRANSFER_ST2084
                    )
                    format.setInteger(
                        android.media.MediaFormat.KEY_COLOR_RANGE,
                        android.media.MediaFormat.COLOR_RANGE_LIMITED
                    )
                    warnings.add("HDR PQ: requiere dispositivo/player HDR10 compatible")
                }
            }
        } catch (e: Exception) {
            warnings.add("Color space no aplicado: ${e.message ?: "error"}")
        }
        return warnings
    }

    /**
     * Sprint3 E-18: map bitrate mode to MediaCodec KEY_BITRATE_MODE.
     */
    fun applyBitrateModeToFormat(
        format: android.media.MediaFormat,
        mode: ExportBitrateMode
    ): List<String> {
        val warnings = mutableListOf<String>()
        try {
            val codecMode = when (mode) {
                ExportBitrateMode.CBR -> android.media.MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
                ExportBitrateMode.VBR,
                ExportBitrateMode.TWO_PASS -> android.media.MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
            }
            format.setInteger(android.media.MediaFormat.KEY_BITRATE_MODE, codecMode)
        } catch (e: Exception) {
            warnings.add("Bitrate mode no aplicado: ${e.message ?: "error"}")
        }
        return warnings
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

    /**
     * Sprint3 E-7: resolve canvas + optional override dims for a quick preset.
     * Returns (width, height, fpsOverride nullable, quality).
     */
    fun applyQuickPreset(
        preset: ExportQuickPreset,
        canvasWidth: Int,
        canvasHeight: Int
    ): QuickPresetResolution {
        val cw = canvasWidth.coerceAtLeast(1)
        val ch = canvasHeight.coerceAtLeast(1)
        return when (preset) {
            ExportQuickPreset.ORIGINAL -> QuickPresetResolution(null, null, null, ExportQualityPreset.MEDIUM)
            ExportQuickPreset.HD_720 -> fitLongSide(cw, ch, 1280).let {
                QuickPresetResolution(it.first, it.second, null, ExportQualityPreset.MEDIUM)
            }
            ExportQuickPreset.FULL_HD -> fitLongSide(cw, ch, 1920).let {
                QuickPresetResolution(it.first, it.second, null, ExportQualityPreset.HIGH)
            }
            ExportQuickPreset.UHD_4K -> fitLongSide(cw, ch, 3840).let {
                QuickPresetResolution(it.first, it.second, null, ExportQualityPreset.HIGH)
            }
            ExportQuickPreset.INSTAGRAM_SQUARE ->
                QuickPresetResolution(1080, 1080, null, ExportQualityPreset.HIGH)
            ExportQuickPreset.YOUTUBE_4K60 ->
                QuickPresetResolution(3840, 2160, 60, ExportQualityPreset.HIGH)
            ExportQuickPreset.GIF_COMPACT ->
                fitLongSide(cw, ch, 480).let {
                    QuickPresetResolution(it.first, it.second, 12, ExportQualityPreset.LOW)
                }
            ExportQuickPreset.MP4_PROXY ->
                fitLongSide(cw, ch, 960).let {
                    QuickPresetResolution(it.first, it.second, null, ExportQualityPreset.LOW)
                }
        }
    }

    private fun fitLongSide(w: Int, h: Int, longSide: Int): Pair<Int, Int> {
        return if (w >= h) {
            val nh = (h * longSide / w.toFloat()).roundToInt().coerceAtLeast(1)
            longSide to nh
        } else {
            val nw = (w * longSide / h.toFloat()).roundToInt().coerceAtLeast(1)
            nw to longSide
        }
    }

    data class QuickPresetResolution(
        val outputWidth: Int?,
        val outputHeight: Int?,
        val fpsOverride: Int?,
        val quality: ExportQualityPreset
    )
}

const val DEFAULT_EXPORT_BACKGROUND_COLOR: Int = 0xFFFFFFFF.toInt()
