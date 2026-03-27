package com.animation.libelulart.model

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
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
    var frame: Frame = Frame()
)

/**
 * Represents a scene with free timeline blocks.
 */
data class Scene(
    val id: Long = System.nanoTime(),
    val name: String = "Scene 1",
    val blocks: MutableList<TimelineBlock> = mutableListOf(TimelineBlock())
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
    var customTexturePath: String? = null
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
