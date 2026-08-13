package com.animation.libelulart.model

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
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
 * Per-layer blend modes (Sprint4 U-6). Mapped to Android [android.graphics.BlendMode]
 * (minSdk 29) for compositor + live canvas parity with Photoshop/Procreate sets.
 */
enum class LayerBlendMode {
    NORMAL,
    MULTIPLY,
    SCREEN,
    ADD,
    OVERLAY,
    DARKEN,
    LIGHTEN,
    COLOR_DODGE,
    COLOR_BURN,
    HARD_LIGHT,
    SOFT_LIGHT,
    DIFFERENCE,
    EXCLUSION,
    HUE,
    SATURATION,
    COLOR,
    LUMINOSITY;

    val labelEs: String
        get() = when (this) {
            NORMAL -> "Normal"
            MULTIPLY -> "Multi"
            SCREEN -> "Trama"
            ADD -> "Suma"
            OVERLAY -> "Superp."
            DARKEN -> "Oscur."
            LIGHTEN -> "Aclar."
            COLOR_DODGE -> "Sobreexp."
            COLOR_BURN -> "Subexp."
            HARD_LIGHT -> "Luz dura"
            SOFT_LIGHT -> "Luz suave"
            DIFFERENCE -> "Difer."
            EXCLUSION -> "Excl."
            HUE -> "Tono"
            SATURATION -> "Satur."
            COLOR -> "Color"
            LUMINOSITY -> "Lumin."
        }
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
    val maxLines: Int = 0,
    /**
     * Non-uniform stretch relative to natural glyph metrics (1 = no stretch).
     * Applied at bake time via canvas scale so quality stays crisp.
     */
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    /**
     * Clockwise rotation in degrees baked around the text center.
     * Accumulated across transform gestures so re-edits keep the angle.
     */
    val rotationDeg: Float = 0f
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
    /**
     * Sprint5 D-15: when true, painting only affects already-opaque pixels
     * (PorterDuff SRC_ATOP on the layer raster).
     */
    var isAlphaLocked: Boolean = false,
    var sourceRef: LayerSourceRef? = null,
    var blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    var textContent: TextLayerContent? = null,
    var filter: LayerFilter = LayerFilter.NONE,
    /**
     * Sprint4 U-5 / Fase 3: layer groups (folders).
     * - [isGroupFolder] true → organizational folder (no drawing target).
     * - [parentGroupId] non-null → this layer is nested under that folder id.
     * - [isGroupExpanded] UI collapse state for folders (persisted).
     */
    var parentGroupId: Long? = null,
    var isGroupFolder: Boolean = false,
    var isGroupExpanded: Boolean = true
) {
    fun deepCopy(): Layer = copy(
        strokes = strokes.toMutableList(),
        bitmap = bitmap?.takeIf { !it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, true),
        raster = raster?.deepCopy(),
        textContent = textContent,
        filter = filter,
        parentGroupId = parentGroupId,
        isGroupFolder = isGroupFolder,
        isGroupExpanded = isGroupExpanded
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
    var audioClipId: Long? = null,
    /**
     * Sprint2 T-10: optional color label for the block chip in the timeline
     * (0 = use default palette by type).
     */
    var labelColor: Int = 0
) {
    fun deepCopy(): TimelineBlock = copy(frame = frame.deepCopy())
}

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
    val cameraKeyframes: MutableList<CameraKeyframe> = mutableListOf(),
    /**
     * Sprint2 T-5: onion-skin settings scoped per scene (legacy projects
     * without the field load as defaults via repository migration).
     */
    var onionSkinSettings: OnionSkinSettings = OnionSkinSettings()
) {
    fun deepCopy(): Scene = copy(
        blocks = blocks.map { it.deepCopy() }.toMutableList(),
        markers = markers.map { it.copy() }.toMutableList(),
        audioClips = audioClips.map { it.copy() }.toMutableList(),
        cameraKeyframes = cameraKeyframes.map { it.copy() }.toMutableList(),
        onionSkinSettings = onionSkinSettings.copy()
    )
}

data class TimelineMarker(
    val id: Long = System.nanoTime(),
    var name: String = "",
    var timeSlot: Int = 0,
    var color: Int = 0xFFFFD700.toInt()
)

/**
 * How the camera interpolates from this key to the next (Dreams-like).
 * Controls the segment starting at this keyframe.
 */
enum class CameraInterpolation {
    /** Ease-in/out (smoothstep) — default natural camera move. */
    SMOOTH,
    /** Constant speed between keys. */
    LINEAR,
    /** Cut / hold: stay on this pose until the next key, then jump. */
    HOLD,
    /** Slow start, accelerate into the next key. */
    EASE_IN,
    /** Fast start, decelerate into the next key. */
    EASE_OUT,
    /**
     * Sprint T-6: custom cubic Bézier unit curve using
     * [CameraKeyframe.easeX1]/[CameraKeyframe.easeY1]/[CameraKeyframe.easeX2]/[CameraKeyframe.easeY2]
     * (CSS `cubic-bezier` semantics).
     */
    BEZIER;

    companion object {
        fun fromStorage(raw: String?): CameraInterpolation {
            if (raw.isNullOrBlank()) return SMOOTH
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SMOOTH
        }
    }
}

/**
 * A single camera pose on the timeline (Fase 9 / Dreams-like camera v2).
 *
 * The camera is modelled as a **framing window** over the stage, like
 * Procreate Dreams 2: the window's centre is at the stage centre plus
 * [panX]/[panY], its size is the stage divided by [zoom], and it is
 * rotated clockwise by [rotationDeg] degrees around its own centre
 * before being mapped to the output frame.
 *
 * Gesture convention (Dreams "Perform"): dragging the finger to the right
 * moves the framing window to the right (positive panX), so the artist
 * "drags the content" follow-the-finger without an inverted mental model.
 *
 * [zoom] is 1f for full stage; >1 zooms in (window smaller); <1 zooms out.
 * [interpolation] is the curve used from this key toward the next one.
 */
data class CameraKeyframe(
    val id: Long = System.nanoTime(),
    var timeSlot: Int = 0,
    var panX: Float = 0f,
    var panY: Float = 0f,
    var zoom: Float = 1f,
    var rotationDeg: Float = 0f,
    var interpolation: CameraInterpolation = CameraInterpolation.SMOOTH,
    /**
     * T-6: cubic-bezier control points for [CameraInterpolation.BEZIER]
     * (and for any axis override set to BEZIER). Defaults match CSS `ease-in-out`.
     */
    var easeX1: Float = 0.42f,
    var easeY1: Float = 0f,
    var easeX2: Float = 0.58f,
    var easeY2: Float = 1f,
    /**
     * T-6: optional per-axis curve overrides. `null` inherits [interpolation].
     * Pan always uses [interpolation]; zoom/rotation may diverge (e.g. smooth pan + hold zoom).
     */
    var zoomInterpolation: CameraInterpolation? = null,
    var rotationInterpolation: CameraInterpolation? = null
)

/**
 * Interpolated camera sample at a given frame index.
 *
 * [isIdentity] uses an epsilon tolerance rather than exact equality so a
 * sub-pixel lerp (e.g. panX = 1e-7) doesn't accidentally trigger the
 * camera path — that was the cause of the previous "tentative clipping"
 * during scrubbing.
 */
data class CameraSample(
    val panX: Float = 0f,
    val panY: Float = 0f,
    val zoom: Float = 1f,
    val rotationDeg: Float = 0f
) {
    val isIdentity: Boolean
        get() = abs(panX) < EPS &&
            abs(panY) < EPS &&
            abs(zoom - 1f) < EPS &&
            abs(rotationDeg) < EPS

    private companion object {
        private const val EPS = 1e-4f
    }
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
    var peakSamplesHigh: FloatArray = FloatArray(0),
    /** Sprint3 E-16: fade-in milliseconds at clip start (0 = none / export default). */
    var fadeInMs: Long = 0L,
    /** Sprint3 E-16: fade-out milliseconds at clip end. */
    var fadeOutMs: Long = 0L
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
            peakSamplesHigh.contentEquals(other.peakSamplesHigh) &&
            fadeInMs == other.fadeInMs &&
            fadeOutMs == other.fadeOutMs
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
        result = 31 * result + fadeInMs.hashCode()
        result = 31 * result + fadeOutMs.hashCode()
        return result
    }
}

/**
 * Sprint3 E-24: creator / rights metadata embedded in exports (XMP/JSON sidecars).
 */
data class ProjectMetadata(
    var title: String = "",
    var author: String = "",
    var license: String = "",
    var description: String = "",
    var copyright: String = "",
    var software: String = "LibelulArt"
)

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
    var eraserToolSettings: BrushSettings = brushSettings.copy(tool = DrawingTool.ERASER),
    /** Sprint3 E-24 */
    var metadata: ProjectMetadata = ProjectMetadata(),
    /** U-11: tracing overlay placement (editor-only). */
    var referenceOverlay: ReferenceOverlayState = ReferenceOverlayState()
) {
    /** Isolated copy of scenes/rasters so export can run while the user keeps drawing. */
    fun deepCopyForExport(): AnimationProject = copy(
        scenes = scenes.map { it.deepCopy() }.toMutableList()
    )
}

/**
 * Available drawing tools.
 */
enum class DrawingTool {
    PEN,
    BRUSH,
    ERASER,
    /** Sprint5 D-14: finger-smudge / blur-push along stroke. */
    SMUDGE,
    FILL,
    /** Sprint5 D-17: flood-select by color into floating selection. */
    MAGIC_WAND,
    LASSO,
    TRANSFORM
}

/** Sprint5 D-16: how a new lasso / wand path combines with an existing selection. */
enum class SelectionCombineMode(val labelEs: String) {
    REPLACE("Nuevo"),
    ADD("Sumar"),
    SUBTRACT("Restar"),
    INTERSECT("Intersección")
}

/** Sprint5 D-18: fill tool paint style. */
enum class FillStyle(val labelEs: String) {
    SOLID("Sólido"),
    LINEAR_GRADIENT("Lineal"),
    RADIAL_GRADIENT("Radial")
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
 * Sprint1 D-3: geometric lasso variants. FREEHAND is the legacy free-draw path.
 */
enum class LassoShape {
    FREEHAND,
    RECTANGLE,
    ELLIPSE,
    POLYGON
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
    /**
     * Legacy size/pressure curve control point. Kept for schema v1 presets;
     * also seeds [sizeCurveX]/[sizeCurveY] when those are missing on load.
     */
    var pressureCurveX: Float = 0.5f,
    var pressureCurveY: Float = 0.5f,
    // Sprint5 D-8: multi-channel dynamics (default mirrors pressure curve).
    var sizeCurveX: Float = 0.5f,
    var sizeCurveY: Float = 0.5f,
    var opacityCurveX: Float = 0.5f,
    var opacityCurveY: Float = 0.5f,
    var flowCurveX: Float = 0.5f,
    var flowCurveY: Float = 0.5f,
    var scatterCurveX: Float = 0.5f,
    var scatterCurveY: Float = 0.5f,
    var rotationCurveX: Float = 0.5f,
    var rotationCurveY: Float = 0.5f,
    /** Sprint5 D-9: 0 = off, 1 = strong size response to stroke velocity. */
    var velocitySizeAmount: Float = 0f,
    /** Sprint5 D-10: 0 = off, 1 = strong size response to stylus tilt. */
    var tiltSizeAmount: Float = 0f,
    /** Sprint5 D-13: scatter amplitude 0..1 (position jitter along stamp). */
    var scatterAmount: Float = 0f,
    /** Sprint5 D-13: size jitter 0..1 (±% of stamp size). */
    var sizeJitter: Float = 0f,
    /** Sprint5 D-13: rotation jitter 0..1 (±π at full). */
    var rotationJitter: Float = 0f,
    /** Sprint5 D-13: stamps deposited per spacing step (1..8). */
    var stampCount: Int = 1,
    /**
     * Sprint5 D-34: dual-brush second stamp strength 0..1 (0 = off).
     * Second stamp is smaller/softer and offset by scatter.
     */
    var dualBrushAmount: Float = 0f,
    /**
     * Sprint5 D-33: wet-edge softness 0..1 (extra soft radial halo on stamps).
     */
    var wetEdge: Float = 0f,
    /**
     * Sprint5 D-28: when true with PEN, taps place editable Bézier nodes
     * (commit stamps the curve).
     */
    var bezierPenMode: Boolean = false,
    /**
     * Sprint5 D-32: extra Catmull-Rom densify + RDP on stroke samples 0..1.
     */
    var pathSmoothAmount: Float = 0f,
    /** Sprint5 D-12: hue jitter 0..1 (±180° at full). */
    var hueJitter: Float = 0f,
    /** Sprint5 D-12: saturation jitter 0..1. */
    var satJitter: Float = 0f,
    /** Sprint5 D-12: luminance/value jitter 0..1. */
    var lumJitter: Float = 0f,
    /**
     * Sprint5 D-11: blend applied to stamps of this stroke (not the layer).
     * [LayerBlendMode.NORMAL] is plain SRC_OVER.
     */
    var strokeBlendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    /**
     * Sprint5 D-14: smudge pick-up strength 0..1 (how much of the sampled
     * paint is re-deposited along the stroke).
     */
    var smudgeStrength: Float = 0.55f,
    /**
     * Sprint1 D-2: flood-fill tolerance in 0..255 (color distance). Default
     * 30 preserves the previous hard-coded behaviour. 0 = exact-match only,
     * 255 = fill everything regardless of source. Exposed in `BrushTuningPanel`
     * (only relevant when [tool] == [DrawingTool.FILL]) and serialized
     * alongside the rest of the preset so each preset can carry its own fill
     * feel. Persisted in `ProjectFileRepository` with a default fallback
     * (legacy projects without the field decode as 30).
     */
    var fillTolerance: Int = 30,
    /**
     * Sprint1 D-7: when true, flood-fill samples the merged visible stack
     * (layers below + current + above) for color matching, but writes only
     * into the active layer. Default false preserves current-layer-only fill.
     */
    var fillSampleMerged: Boolean = false,
    /**
     * Sprint1 D-7: when true, flood-fill expands diagonally (8-connected).
     * Default false keeps the historical 4-connected scanline behaviour.
     */
    var fillEightConnected: Boolean = false,
    /**
     * Sprint1 D-5: eraser edge hardness in 0..1. 1 = hard DST_OUT edge
     * (legacy CLEAR feel), 0 = fully soft radial falloff. Intermediate values
     * blend soft stamps with partial alpha flow from [opacity].
     */
    var eraserHardness: Float = 1f,
    /**
     * Sprint1 D-3: active lasso geometry when [tool] == [DrawingTool.LASSO].
     */
    var lassoShape: LassoShape = LassoShape.FREEHAND,
    /** Sprint5 D-16: lasso/wand combine mode with existing selection. */
    var selectionCombineMode: SelectionCombineMode = SelectionCombineMode.REPLACE,
    /** Sprint5 D-18: solid flood fill vs drag gradient. */
    var fillStyle: FillStyle = FillStyle.SOLID,
    /** Sprint5 D-18: second color for gradients (start = [color]). */
    var gradientColorEnd: Int = android.graphics.Color.WHITE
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
    var nextColor: Int = Color(0xFF6BCB77).toArgb(),      // green
    /**
     * When false, the Dreams-like camera silhouette (dim outside the framing
     * window) is hidden so onion skins are not visually mixed with camera moves.
     */
    var showCameraSilhouette: Boolean = true,
    /**
     * Sprint2 T-5: when true, onion skins are drawn above the current layer
     * (always-on-top pose reference). Default false preserves legacy underlay.
     */
    var alwaysOnTop: Boolean = false,
    /**
     * Sprint2 T-5: when true, tint onion skins toward matching line colours
     * instead of solid previous/next tints (lighter wash).
     */
    var colorMatchLine: Boolean = false,
    /**
     * Sprint2 T-18: when true, onion walks previous/next **key cels**
     * (distinct drawing blocks) instead of consecutive time slots.
     */
    var keyframesOnly: Boolean = false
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

