package com.animation.libelulart.model

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import java.io.File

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

enum class LayerBlendMode {
    NORMAL,
    MULTIPLY,
    SCREEN,
    ADD
}

/**
 * Per-layer visual filter (Fase 10).
 * - [NONE]: passthrough
 * - [GRAYSCALE]: desaturate fully (amount ignored / treated as 1)
 * - [SATURATION]: 0 = gray, 1 = original, >1 boosts (clamped in UI to 0..2)
 * - [CONTRAST]: 0 = flat mid-gray, 1 = original, >1 higher contrast
 * - [BRIGHTNESS]: additive lift; 0 = black crush, 0.5 = original, 1 = white crush (mapped -1..+1)
 * - [PIXELATE]: block size grows with amount (0 = off, 1 = large blocks)
 * - [BLUR]: box-blur radius grows with amount
 */
enum class LayerFilterType {
    NONE,
    GRAYSCALE,
    SATURATION,
    CONTRAST,
    BRIGHTNESS,
    PIXELATE,
    BLUR
}

/**
 * Serializable filter settings on a [Layer] (Fase 10).
 * [amount] is typically 0f..1f (SATURATION/CONTRAST may use 0f..2f).
 */
data class LayerFilter(
    val type: LayerFilterType = LayerFilterType.NONE,
    val amount: Float = 1f
) {
    val isActive: Boolean
        get() = type != LayerFilterType.NONE &&
            (type == LayerFilterType.GRAYSCALE || amount > 0.001f)

    companion object {
        val NONE: LayerFilter = LayerFilter()
    }
}

/**
 * Horizontal text alignment for editable text layers (Fase 17).
 */
enum class TextAlignMode {
    LEFT,
    CENTER,
    RIGHT
}

/**
 * Vector bubble shapes drawn behind text content (Fase 17).
 * - [NONE]: no bubble, bare text only.
 * - [SPEECH]: classic oval bubble with tail pointing to the speaker.
 * - [THOUGHT]: cloud-like bubble with small tail dots.
 * - [SHOUT]: starburst/explosion bubble for yelling.
 */
enum class BubbleShape {
    NONE,
    SPEECH,
    THOUGHT,
    SHOUT
}

/**
 * Position of the bubble tail relative to the bubble's bounding box.
 * Values are fractions in [0f, 1f] where 0 is left/top, 1 is right/bottom.
 */
data class BubbleTailAnchor(
    val xRatio: Float = 0.5f,
    val yRatio: Float = 1f
)

/**
 * Editable, serializable text content attached to a [Layer] (Fase 17).
 *
 * When non-null, the layer's raster bitmap is re-baked from this content
 * by [TextLayerRenderer.render], so the text stays vector-crisp at any zoom
 * and survives round-trips through JSON. The raster remains the source of
 * truth for paint/blend/export so the existing pipeline is untouched.
 *
 * [fontPathRelativeToProject] points to a `.ttf`/`.otf` inside the project
 * directory (when non-null). A null value means "use [fontFamily] from the
 * Android system stack".
 */
data class TextLayerContent(
    val text: String = "",
    val fontFamily: String = "sans-serif",
    val fontPathRelativeToProject: String? = null,
    val fontStyle: Int = Typeface.NORMAL,
    val sizeSp: Float = 48f,
    val color: Int = 0xFF000000.toInt(),
    val align: TextAlignMode = TextAlignMode.LEFT,
    val backgroundBubble: BubbleShape = BubbleShape.NONE,
    val bubbleColor: Int = 0xFFFFFFFF.toInt(),
    val bubbleStrokeColor: Int = 0xFF000000.toInt(),
    val bubbleStrokeWidth: Float = 4f,
    val bubblePadding: Float = 24f,
    val tailAnchor: BubbleTailAnchor = BubbleTailAnchor(),
    val maxLines: Int = 0
)

data class CompositedLayer(
    val raster: TiledLayerRaster,
    val opacity: Float,
    val blendMode: LayerBlendMode,
    val filter: LayerFilter = LayerFilter.NONE
)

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
    var sourceRef: LayerSourceRef? = null,
    var blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    var textContent: TextLayerContent? = null,
    var filter: LayerFilter = LayerFilter.NONE
) {
    fun deepCopy(): Layer = copy(
        strokes = strokes.toMutableList(),
        bitmap = bitmap?.takeIf { !it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, true),
        raster = raster?.deepCopy(),
        textContent = textContent,
        filter = filter
    )
}


/**
 * Represents a single frame in the animation.
 */
data class Frame(
    val id: Long = System.nanoTime(),
    val layers: MutableList<Layer> = mutableListOf(Layer()),
    var activeLayerId: Long? = layers.firstOrNull()?.id,
    val durationMs: Long = 125L, // 8 FPS default
    var durationMultiplier: Float = 1f // 1 = normal width, 2 = double, etc.
) {
    fun deepCopy(): Frame = copy(
        layers = layers.map { it.deepCopy() }.toMutableList(),
        activeLayerId = activeLayerId
    )
}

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
 *
 * When [isAudio] is true, this block references an audio clip (by
 * [audioClipId]) instead of a drawing frame. The [frame] still exists
 * (legacy structural requirement and export pipeline) but is treated as
 * a silent placeholder: it carries no visible layer raster at runtime
 * and its [Frame.durationMultiplier] dictates how many slots the audio
 * block occupies in the timeline grid (so existing resize/drag logic
 * works unchanged).
 */
data class TimelineBlock(
    val id: Long = System.nanoTime(),
    var name: String = "Frame",
    var timeIndex: Int = 0,
    var laneIndex: Int = 0,
    var zOrder: Int = 0,
    var frame: Frame = Frame(),
    var isAudio: Boolean = false,
    var audioClipId: Long? = null
)

/**
 * Represents a scene with free timeline blocks.
 */
data class Scene(
    val id: Long = System.nanoTime(),
    val name: String = "Scene 1",
    val blocks: MutableList<TimelineBlock> = mutableListOf(TimelineBlock()),
    val markers: MutableList<TimelineMarker> = mutableListOf(),
    val audioClips: MutableList<AudioClip> = mutableListOf(),
    /** Fase 9: cinematic camera keyframes (empty = identity / full stage). */
    val cameraKeyframes: MutableList<CameraKeyframe> = mutableListOf()
)

data class TimelineMarker(
    val id: Long = System.nanoTime(),
    var name: String = "",
    var timeSlot: Int = 0,
    var color: Int = 0xFFFFD700.toInt()
)

/**
 * A single camera pose on the timeline (Fase 9).
 *
 * [panX]/[panY] are stage-pixel offsets of the camera center from the stage
 * center (positive X = camera looks right / content shifts left).
 * [zoom] is 1f for full stage; >1 zooms in; <1 zooms out.
 * [rotationDeg] is clockwise degrees around the stage center.
 */
data class CameraKeyframe(
    val id: Long = System.nanoTime(),
    var timeSlot: Int = 0,
    var panX: Float = 0f,
    var panY: Float = 0f,
    var zoom: Float = 1f,
    var rotationDeg: Float = 0f
)

/**
 * Interpolated camera sample at a given frame index (Fase 9).
 */
data class CameraSample(
    val panX: Float = 0f,
    val panY: Float = 0f,
    val zoom: Float = 1f,
    val rotationDeg: Float = 0f
) {
    val isIdentity: Boolean
        get() = panX == 0f && panY == 0f &&
            zoom == 1f && rotationDeg == 0f
}

/**
 * Represents an audio clip attached to a scene's timeline.
 *
 * The audio file is stored on disk under the project's `audio/` directory
 * using [fileName] as its relative path. The [startSlot] is the timeline
 * slot (column) where playback should begin, mirroring [TimelineMarker.timeSlot]
 * semantics so the waveform lane aligns with the existing ruler grid.
 *
 * [peakSamples] is an optional pre-computed list of normalized amplitude
 * peaks (in `[-1f, 1f]`) used to render the waveform without re-decoding
 * the audio on every render pass. May be empty until first decoded.
 *
 * [peakSamplesHigh] is a higher-resolution variant (more buckets) used by
 * the timeline lane when zoomed in so the waveform stays sharp at any
 * viewport scale. May be empty until first decoded.
 */
data class AudioClip(
    val id: Long = System.nanoTime(),
    var name: String = "Audio",
    var fileName: String = "",
    var startSlot: Int = 0,
    var startOffsetMs: Long = 0L,
    var volume: Float = 1f,
    var muted: Boolean = false,
    var loop: Boolean = false,
    var durationMs: Long = 0L,
    var peakSamples: FloatArray = FloatArray(0),
    var peakSamplesHigh: FloatArray = FloatArray(0)
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AudioClip) return false
        return id == other.id &&
            name == other.name &&
            fileName == other.fileName &&
            startSlot == other.startSlot &&
            startOffsetMs == other.startOffsetMs &&
            volume == other.volume &&
            muted == other.muted &&
            loop == other.loop &&
            durationMs == other.durationMs &&
            peakSamples.contentEquals(other.peakSamples) &&
            peakSamplesHigh.contentEquals(other.peakSamplesHigh)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + fileName.hashCode()
        result = 31 * result + startSlot
        result = 31 * result + startOffsetMs.hashCode()
        result = 31 * result + volume.hashCode()
        result = 31 * result + muted.hashCode()
        result = 31 * result + loop.hashCode()
        result = 31 * result + durationMs.hashCode()
        result = 31 * result + peakSamples.contentHashCode()
        result = 31 * result + peakSamplesHigh.contentHashCode()
        return result
    }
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

/**
 * Brush/pen configuration.
 */
data class BrushSettings(
    var color: Int = Color.Black.toArgb(),
    var size: Float = 8f,
    var opacity: Float = 1f,
    var tool: DrawingTool = DrawingTool.PEN,
    var pressureSizeEnabled: Boolean = true,
    var pressureOpacityEnabled: Boolean = true,
    var stabilization: Float = 0f,
    var smoothing: Float = 0f,
    var shape: BrushShape = BrushShape.ROUND,
    var spacing: Float = 0f,
    var customTexturePath: String? = null,
    var pressureCurveX: Float = 0.5f,
    var pressureCurveY: Float = 0.5f
)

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

// --- Immutable copy helpers for safe state updates ---

/**
 * Returns a copy of the project with the targeted scene transformed.
 * Other scenes are left unmodified.
 */
fun AnimationProject.withScene(sceneId: Long, transform: (Scene) -> Scene): AnimationProject {
    return copy(scenes = scenes.map { if (it.id == sceneId) transform(it) else it }.toMutableList())
}

/**
 * Returns a copy of the scene with the targeted block transformed.
 * Other blocks are left unmodified.
 */
fun Scene.withBlock(blockId: Long, transform: (TimelineBlock) -> TimelineBlock): Scene {
    return copy(blocks = blocks.map { if (it.id == blockId) transform(it) else it }.toMutableList())
}

/**
 * Returns a copy of the project with ALL scenes transformed.
 */
fun AnimationProject.mapScenes(transform: (Scene) -> Scene): AnimationProject {
    return copy(scenes = scenes.map(transform).toMutableList())
}

