package com.animation.libelulart.model

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import java.io.File
import kotlin.math.abs

/**
 * Represents a single stroke drawn on the canvas.
 */
data class DrawStroke(
    val path: Path,
    val paint: Paint
)

sealed interface LayerSourceRef

data class LayerBitmapSource(
    val file: File,
    val relativePath: String
) : LayerSourceRef

data class LayerTileSourceEntry(
    val column: Int,
    val row: Int,
    val file: File,
    val relativePath: String
)

data class LayerTileSource(
    val tiles: List<LayerTileSourceEntry>
) : LayerSourceRef

/**
 * Represents a layer inside a specific frame.
 * Layers are frame-local, so names/count/order can differ per frame.
 */
data class Layer(
    val id: Long = System.nanoTime(),
    var name: String = "Drawing",
    val strokes: MutableList<DrawStroke> = mutableListOf(),
    var bitmap: Bitmap? = null,
    var raster: TiledLayerRaster? = null,
    var opacity: Float = 1f,
    var isVisible: Boolean = true,
    var isLocked: Boolean = false,
    var sourceRef: LayerSourceRef? = null
)

/**
 * Represents a single frame in the animation.
 */
data class Frame(
    val id: Long = System.nanoTime(),
    val layers: MutableList<Layer> = mutableListOf(Layer()),
    var activeLayerId: Long? = layers.firstOrNull()?.id,
    val durationMs: Long = 125L, // 8 FPS default
    var durationMultiplier: Float = 1f // 1 = normal width, 2 = double, etc.
)

/**
 * Legacy timeline track kept for migration only.
 */
data class Track(
    val id: Long = System.nanoTime(),
    var name: String = "Track 1",
    val frames: MutableList<Frame> = mutableListOf(Frame()),
    var isVisible: Boolean = true,
    var isLocked: Boolean = false
)

/**
 * Represents a single free block/cel in the timeline.
 */
data class TimelineBlock(
    val id: Long = System.nanoTime(),
    var name: String = "Frame",
    var timeIndex: Int = 0,
    var laneIndex: Int = 0,
    var zOrder: Int = 0,
    var frame: Frame = Frame(),
    var clip: AnimationClip? = null,
    var clipDurationUnitsOverride: Int? = null,
    var instanceTransform: ClipInstanceTransform = ClipInstanceTransform()
)

data class AnimationClip(
    val id: Long = System.nanoTime(),
    var name: String = "Clip",
    val blocks: MutableList<TimelineBlock> = mutableListOf()
)

data class ClipInstanceTransform(
    val translationX: Float = 0f,
    val translationY: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val rotationDegrees: Float = 0f,
    val pivotX: Float = 0.5f,
    val pivotY: Float = 0.5f,
    val deformQuad: List<Float> = emptyList()
) {
    val isIdentity: Boolean
        get() {
            val eps = 1e-4f
            return abs(translationX) < eps &&
                abs(translationY) < eps &&
                abs(scaleX - 1f) < eps &&
                abs(scaleY - 1f) < eps &&
                abs(rotationDegrees) < eps &&
                abs(pivotX - 0.5f) < eps &&
                abs(pivotY - 0.5f) < eps &&
                deformQuad.isEmpty()
        }
}

/**
 * Represents a scene with free timeline blocks.
 */
data class Scene(
    val id: Long = System.nanoTime(),
    val name: String = "Scene 1",
    val blocks: MutableList<TimelineBlock> = mutableListOf(TimelineBlock())
)

fun TimelineBlock.isClipBlock(): Boolean = clip != null

fun TimelineBlock.durationUnits(): Int {
    val nestedDuration = clipInternalDurationUnits()
    return when {
        clip != null -> clipDurationUnitsOverride?.coerceAtLeast(1) ?: nestedDuration
        else -> frame.durationMultiplier.toInt().coerceAtLeast(1)
    }
}

fun TimelineBlock.clipInternalDurationUnits(): Int {
    return clip
        ?.blocks
        ?.maxOfOrNull { nested -> nested.timeIndex + nested.durationUnits() }
        ?.coerceAtLeast(1)
        ?: 1
}

/**
 * Represents the entire animation project.
 */
data class AnimationProject(
    val id: Long = System.nanoTime(),
    var name: String = "Dream 2",
    val scenes: MutableList<Scene> = mutableListOf(Scene()),
    var activeSceneId: Long? = scenes.firstOrNull()?.id,
    var fps: Int = 8,
    var canvasColor: Int = DEFAULT_CANVAS_COLOR,
    var canvasWidth: Int = 1920,
    var canvasHeight: Int = 1080,
    var workspaceWidth: Int = canvasWidth * 3,
    var workspaceHeight: Int = canvasHeight * 3,
    var stageLeft: Int = canvasWidth,
    var stageTop: Int = canvasHeight,
    var brushSettings: BrushSettings = BrushSettings(),
    var penToolSettings: BrushSettings = brushSettings.copy(tool = DrawingTool.PEN),
    var brushToolSettings: BrushSettings = brushSettings.copy(tool = DrawingTool.BRUSH),
    var eraserToolSettings: BrushSettings = brushSettings.copy(tool = DrawingTool.ERASER)
)

/**
 * Available drawing tools.
 */
enum class DrawingTool {
    PEN,
    BRUSH,
    ERASER,
    FILL,
    LASSO,
    TRANSFORM
}

enum class BrushShape {
    ROUND,
    SQUARE,
    CALLIGRAPHY,
    MARKER,
    PENCIL,
    AIRBRUSH
}

enum class BrushEngineProfile {
    HB_SKETCH,
    DRAFT_2B,
    REAL_PENCIL,
    DRY_PENCIL,
    CHARCOAL,
    CLEAN_LINER,
    TECHNICAL_PEN,
    G_PEN,
    TURNIP_PEN,
    BRUSH_PEN,
    STUDIO_BRUSH,
    SCRIPT_NIB,
    MARKER_FILL,
    DRY_MARKER
}

enum class BrushTextureApplicationMode {
    PER_STAMP,
    PER_STROKE
}

enum class BrushTextureBlendMode {
    MULTIPLY,
    COMPARE,
    SUBTRACT,
    NORMAL
}

enum class BrushTiltResponseProfile {
    NONE,
    GRAPHITE_SHADE
}

enum class BrushStrokeIntervalMode {
    FIXED,
    NARROW,
    NORMAL,
    WIDE
}

enum class BrushTipAngleMode {
    FIXED,
    STROKE_DIRECTION,
    TILT
}

enum class BrushTipRepeatMethod {
    REPEAT,
    REVERSE,
    RANDOM
}

fun BrushEngineProfile.isSketchProfile(): Boolean {
    return this == BrushEngineProfile.HB_SKETCH ||
        this == BrushEngineProfile.DRAFT_2B ||
        this == BrushEngineProfile.REAL_PENCIL ||
        this == BrushEngineProfile.DRY_PENCIL
}

fun brushEngineProfileForFactoryKey(factoryKey: String?): BrushEngineProfile? {
    return when (factoryKey) {
        "hb_sketch" -> BrushEngineProfile.HB_SKETCH
        "draft_2b" -> BrushEngineProfile.DRAFT_2B
        "real_pencil" -> BrushEngineProfile.REAL_PENCIL
        "dry_pencil" -> BrushEngineProfile.DRY_PENCIL
        "charcoal_edge" -> BrushEngineProfile.CHARCOAL
        "clean_liner" -> BrushEngineProfile.CLEAN_LINER
        "technical_pen" -> BrushEngineProfile.TECHNICAL_PEN
        "g_pen" -> BrushEngineProfile.G_PEN
        "turnip_pen" -> BrushEngineProfile.TURNIP_PEN
        "brush_pen" -> BrushEngineProfile.BRUSH_PEN
        "studio_brush" -> BrushEngineProfile.STUDIO_BRUSH
        "script_nib" -> BrushEngineProfile.SCRIPT_NIB
        "marker_fill" -> BrushEngineProfile.MARKER_FILL
        "dry_marker" -> BrushEngineProfile.DRY_MARKER
        else -> null
    }
}

fun legacyBrushEngineProfile(
    tool: DrawingTool,
    shape: BrushShape
): BrushEngineProfile {
    return when (shape) {
        BrushShape.PENCIL -> BrushEngineProfile.REAL_PENCIL
        BrushShape.MARKER -> if (tool == DrawingTool.BRUSH) {
            BrushEngineProfile.MARKER_FILL
        } else {
            BrushEngineProfile.DRY_MARKER
        }
        BrushShape.CALLIGRAPHY -> if (tool == DrawingTool.BRUSH) {
            BrushEngineProfile.BRUSH_PEN
        } else {
            BrushEngineProfile.SCRIPT_NIB
        }
        BrushShape.AIRBRUSH -> BrushEngineProfile.STUDIO_BRUSH
        BrushShape.SQUARE -> BrushEngineProfile.TECHNICAL_PEN
        BrushShape.ROUND -> when (tool) {
            DrawingTool.BRUSH -> BrushEngineProfile.STUDIO_BRUSH
            DrawingTool.ERASER -> BrushEngineProfile.TECHNICAL_PEN
            else -> BrushEngineProfile.CLEAN_LINER
        }
    }
}

fun resolveBrushEngineProfile(
    engineProfile: BrushEngineProfile?,
    factoryKey: String? = null,
    tool: DrawingTool,
    shape: BrushShape
): BrushEngineProfile {
    return engineProfile
        ?: brushEngineProfileForFactoryKey(factoryKey)
        ?: legacyBrushEngineProfile(tool, shape)
}

/**
 * Brush/pen configuration.
 */
data class BrushSettings(
    var color: Int = Color.Black.toArgb(),
    var size: Float = 8f,
    var opacity: Float = 1f,
    var flow: Float = 1f,
    var hardness: Float = 1f,
    var textureStrength: Float = 1f,
    var tool: DrawingTool = DrawingTool.PEN,
    var pressureSizeEnabled: Boolean = true,
    var pressureOpacityEnabled: Boolean = true,
    var stabilization: Float = 0f,
    var smoothing: Float = 0f,
    var shape: BrushShape = BrushShape.ROUND,
    var spacing: Float = 0f,
    var customTexturePath: String? = null,
    var brushTipReference: String? = null,
    var paperTextureReference: String? = null,
    var textureApplicationMode: BrushTextureApplicationMode = BrushTextureApplicationMode.PER_STROKE,
    var textureBlendMode: BrushTextureBlendMode = BrushTextureBlendMode.NORMAL,
    var tipDensity: Float = 1f,
    var tiltResponseProfile: BrushTiltResponseProfile = BrushTiltResponseProfile.NONE,
    var adjustDensityByGap: Boolean = false,
    var textureDensity: Float = 1f,
    var textureEmphasizeDensity: Boolean = false,
    var textureBrightness: Float = 0f,
    var textureContrast: Float = 0f,
    var textureScaleRatio: Float = 1f,
    var textureRotationAngle: Float = 0f,
    var strokeIntervalMode: BrushStrokeIntervalMode = BrushStrokeIntervalMode.NORMAL,
    var fixedStrokeInterval: Float = 0.08f,
    var continuousSpraying: Boolean = false,
    var tipAngleMode: BrushTipAngleMode = BrushTipAngleMode.STROKE_DIRECTION,
    var tipRepeatMethod: BrushTipRepeatMethod = BrushTipRepeatMethod.REPEAT,
    var engineProfile: BrushEngineProfile = legacyBrushEngineProfile(tool, shape)
)

fun BrushSettings.effectiveBrushTipReference(): String? {
    return brushTipReference?.takeIf { it.isNotBlank() }
        ?: customTexturePath?.takeIf { it.isNotBlank() }
}

fun BrushSettings.effectivePaperTextureReference(): String? {
    return paperTextureReference?.takeIf { it.isNotBlank() }
        ?: if (engineProfile.isSketchProfile()) {
            customTexturePath?.takeIf { it.isNotBlank() }
        } else {
            null
        }
}

/**
 * Onion skin configuration.
 */
data class OnionSkinSettings(
    var enabled: Boolean = false,
    var previousFrames: Int = 2,
    var nextFrames: Int = 1,
    var previousOpacity: Float = 0.3f,
    var nextOpacity: Float = 0.2f,
    var previousColor: Int = Color(0xFFFF6B8A).toArgb(), // pinkish-red
    var nextColor: Int = Color(0xFF6BCB77).toArgb()      // green
)

const val DEFAULT_CANVAS_COLOR: Int = 0xFFFFFFFF.toInt()
