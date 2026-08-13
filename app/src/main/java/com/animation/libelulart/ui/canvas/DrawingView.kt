package com.animation.libelulart.ui.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.CanvasSelectionClipboard
import com.animation.libelulart.model.CanvasSelectionHandleLayout
import com.animation.libelulart.model.CanvasSelectionTransformMode
import com.animation.libelulart.model.SelectionNumericTransform
import com.animation.libelulart.model.CameraMath
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.FillStyle
import com.animation.libelulart.model.LassoShape
import com.animation.libelulart.model.SelectionCombineMode
import com.animation.libelulart.model.TiledLayerRaster
import com.animation.libelulart.model.LayerBlendMode
import com.animation.libelulart.model.LayerFilter
import com.animation.libelulart.model.LayerFilterRenderer
import com.animation.libelulart.model.CompositedLayer
import com.animation.libelulart.export.WorkspaceCompositor
import java.util.ArrayDeque
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.atan2
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private const val MAX_SELECTION_SCALE_FACTOR = 8f
private const val MIN_SIGNED_SCALE_MAGNITUDE = 0.02f
private const val FREE_DEFORM_MESH_WIDTH = 8
private const val FREE_DEFORM_MESH_HEIGHT = 8
private const val ROTATE_HANDLE_SCREEN_OFFSET_PX = 34f
// Dreams v2: on-screen radius (px) for camera viewfinder corner handles.
private const val CAME_HANDLE_RADIUS_PX = 12f
private const val LASSO_ROTATE_HANDLE_RADIUS_PX = 22f
private const val LASSO_SCALE_HANDLE_RADIUS_PX = 20f
private const val LASSO_PIVOT_HIT_RADIUS_PX = 18f
private const val LASSO_ROTATE_HIT_RADIUS_PX = 76f
private const val LASSO_SCALE_HIT_RADIUS_PX = 72f
private const val LASSO_ROTATE_VISUAL_TOUCH_PADDING_PX = 4f
private const val LASSO_SCALE_VISUAL_TOUCH_PADDING_PX = 4f
private const val MIN_LASSO_SCALE_FACTOR = 0.05f
private const val MIN_FREE_DEFORM_AREA = 4f
private const val MIN_FREE_DEFORM_EDGE = 2f

/** U-14 / D-26: half-size of the workspace sample captured into the loupe (pixels). */
private const val LOUPE_SRC_HALF_PX = 18
/** U-14 / D-26: on-screen radius of the magnifier circle. */
private const val LOUPE_DISPLAY_RADIUS_PX = 96f
/** U-14: vertical offset so the loupe stays clear of the fingertip. */
private const val LOUPE_FINGER_GAP_PX = 52f
/** U-12: hold duration for two-finger radial quick menu. */
private const val QUICK_MENU_HOLD_MS = 380L
/** Two-finger tap undo/redo only if the lift is this quick. Longer holds are nav or the radial menu. */
private const val TWO_FINGER_TAP_MAX_MS = 220L
/** Centroid travel that counts as a two-finger move, not a tap. */
private const val TWO_FINGER_MOVED_PX = 16f
/** Pinch span change that locks the gesture as viewport zoom. */
private const val TWO_FINGER_PINCH_COMMIT_PX = 16f
/** Twist from start before viewport rotation engages (avoids pinch/pan jitter). */
private const val VIEWPORT_ROTATE_COMMIT_DEG = 16f
/** Ignore ScaleGestureDetector noise around 1.0. */
private const val SCALE_FACTOR_DEADZONE = 0.004f

private enum class BrushRenderProfile {
    SKETCH_PENCIL,
    CLEAN_INKER,
    TECHNICAL_PEN,
    BRUSH_PEN,
    MARKER_FILL,
    CALLIGRAPHY_NIB,
    AIRBRUSH_SOFT
}

/**
 * Custom native Android View for high-performance drawing with zoom/pan.
 *
 * Architecture:
 * - viewportMatrix: maps bitmap coords → screen coords (used in onDraw via canvas.concat)
 * - inverseMatrix: maps screen coords → bitmap coords (used for touch input)
 * - Single finger = draw, Two fingers = zoom + pan
 * - Matrix is accumulated directly (postScale/postTranslate) for maximum precision
 */
class DrawingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    // Drawing state
    private var currentLayerRaster: TiledLayerRaster? = null
    private var drawingBitmap: Bitmap? = null
    private var drawingCanvas: Canvas? = null
    private var visibleLayersBelowCurrent: List<CompositedLayer> = emptyList()
    private var visibleLayersAboveCurrent: List<CompositedLayer> = emptyList()
    private var showCurrentLayerBitmap: Boolean = true
    private var currentLayerOpacity: Float = 1f
    private var currentLayerBlendMode: LayerBlendMode = LayerBlendMode.NORMAL
    private var currentLayerFilter: LayerFilter = LayerFilter.NONE
    private var currentPath = Path()
    private var currentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    // D-31: reusable paints (avoid alloc-per-stamp / per-frame).
    private val dynamicPaintPool = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stampFillPaintPool = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wetEdgePaintPool = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dualStampPaintPool = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hoverCursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
        color = android.graphics.Color.argb(180, 255, 255, 255)
    }
    private val hoverCursorPaintInner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = android.graphics.Color.argb(140, 0, 0, 0)
    }
    private val bezierPreviewPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = android.graphics.Color.argb(220, 255, 105, 180)
    }
    private val bezierNodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = android.graphics.Color.argb(230, 255, 214, 0)
    }
    private var projectCanvasWidth: Int = 0
    private var projectCanvasHeight: Int = 0
    private var workspaceWidth: Int = 0
    private var workspaceHeight: Int = 0
    private var stageLeft: Int = 0
    private var stageTop: Int = 0
    private var layerLocked: Boolean = false
    /** Sprint5 D-15: paint only on existing opaque pixels (SRC_ATOP). */
    private var layerAlphaLocked: Boolean = false

    // Tool configuration
    private var brushColor: Int = android.graphics.Color.BLACK
    private var brushSize: Float = 8f
    private var brushOpacity: Float = 1f
    // Sprint1 D-2: flood-fill tolerance propagated from BrushSettings via
    // setToolConfig. Default 30 preserves the previous hard-coded behaviour.
    private var fillToleranceValue: Int = 30
    // Sprint1 D-7
    private var fillSampleMerged: Boolean = false
    private var fillEightConnected: Boolean = false
    // Sprint1 D-5
    private var eraserHardness: Float = 1f
    // Sprint1 D-3
    private var lassoShape: LassoShape = LassoShape.FREEHAND
    // Sprint5 D-16 / D-18
    private var selectionCombineMode: SelectionCombineMode = SelectionCombineMode.REPLACE
    private var fillStyle: FillStyle = FillStyle.SOLID
    private var gradientColorEnd: Int = android.graphics.Color.WHITE
    private var gradientDragging = false
    private var gradientStartX = 0f
    private var gradientStartY = 0f
    private var gradientEndX = 0f
    private var gradientEndY = 0f
    private var lassoAnchorBitmap: PointF = PointF()
    private var polygonClosedThisStroke: Boolean = false
    // Sprint1 D-19: ignore finger while stylus recently active
    private var lastStylusEventUptimeMs: Long = 0L
    private val palmRejectionWindowMs: Long = 900L
    // Sprint1 D-20: temporary tool override while stylus side-button held
    private var sideButtonToolOverride: DrawingTool? = null
    private var toolBeforeSideButton: DrawingTool? = null
    // Sprint1 D-21: min distance between stroke samples (bitmap px).
    // Kept low so fast/stylus streams keep enough points for smooth curves.
    private val pathSimplifyMinDistancePx: Float = 0.45f
    // Two-finger drag is viewport nav (pan/zoom/rotate). Undo is a quick tap only.
    private enum class TwoFingerGestureMode { UNDECIDED, PAN_ZOOM }
    private var twoFingerGestureMode = TwoFingerGestureMode.UNDECIDED
    private var twoFingerDownTimeMs: Long = 0L
    private var pressureSizeEnabled: Boolean = true
    private var pressureOpacityEnabled: Boolean = true
    private var stabilizationAmount: Float = 0f
    private var smoothingAmount: Float = 0f
    private var brushShape: BrushShape = BrushShape.ROUND
    private var brushSpacing: Float = 0f
    private var brushTextureBitmap: Bitmap? = null
    private var brushTextureShader: BitmapShader? = null
    private val brushTextureMatrix = Matrix()
    private var currentTool: DrawingTool = DrawingTool.PEN
    fun setEyedropperSampleSize(size: Int) {
        eyedropperSampleSize = com.animation.libelulart.model.ColorSample.clampSampleSize(size)
    }

    fun getEyedropperSampleSizeForTesting(): Int = eyedropperSampleSize

    var isEyedropperActive: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (!value) clearLoupe()
            invalidate()
        }
    var onColorPicked: ((Int) -> Unit)? = null
    /** Fired when eyedropper ends (lift / cancel) so the ViewModel can clear its flag. */
    var onEyedropperFinished: (() -> Unit)? = null
    /** Fired when long-press or other local path activates the eyedropper (sync toolbar). */
    var onEyedropperActivated: (() -> Unit)? = null
    /**
     * U-12: two-finger long-press (held still) requests a radial quick menu
     * at the centroid of the two fingers (screen coords).
     */
    var onQuickMenuRequested: ((screenX: Float, screenY: Float) -> Unit)? = null
    /** D-22: emitted when a pen/brush stroke finishes with enough samples. */
    var onVectorStrokeCompleted: ((com.animation.libelulart.model.VectorStroke) -> Unit)? = null

    // D-22: sample log for the in-progress stroke (bitmap space).
    private val vectorSamplePoints =
        ArrayList<com.animation.libelulart.model.VectorStrokePoint>(256)

    // U-12: arm two-finger hold → radial menu
    private var quickMenuArmed = false
    private var quickMenuFired = false
    private val quickMenuRunnable = Runnable {
        if (!quickMenuArmed || quickMenuFired || multiTouchMoved || activePointerCount < 2) return@Runnable
        quickMenuFired = true
        isPanZooming = false
        twoFingerGestureMode = TwoFingerGestureMode.PAN_ZOOM
        val cx = (multiTouchStartX[0] + multiTouchStartX.getOrElse(1) { multiTouchStartX[0] }) * 0.5f
        val cy = (multiTouchStartY[0] + multiTouchStartY.getOrElse(1) { multiTouchStartY[0] }) * 0.5f
        onQuickMenuRequested?.invoke(cx, cy)
    }

    // U-14: magnifier loupe for eyedropper / detail color picking.
    private var loupeActive: Boolean = false
    private var loupeScreenX: Float = 0f
    private var loupeScreenY: Float = 0f
    private var loupeSampleColor: Int = android.graphics.Color.WHITE
    private var loupeContent: Bitmap? = null
    // D-26: nearest-neighbor magnifier (sharp pixels) — no FILTER_BITMAP.
    private val loupeBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    /** Sprint5 D-25: odd kernel size 1/3/5/11 for multi-pixel average pick. */
    private var eyedropperSampleSize: Int = 1
    private val loupeRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    private val loupeInnerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
        color = android.graphics.Color.WHITE
    }
    private val loupeCrossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f
        color = android.graphics.Color.WHITE
    }
    private val loupeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = 26f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        setShadowLayer(3f, 0f, 1f, android.graphics.Color.BLACK)
    }
    private val loupeSwatchPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val loupeClipPath = Path()
    private val loupeDstRect = RectF()
    /** Dreams-like Camera Perform: stage gestures drive scene camera keys. */
    var isCameraPerformMode: Boolean = false
        set(value) {
            field = value
            if (!value) {
                cameraPerformPointerActive = false
            }
            invalidate()
        }
    var onCameraPerformDelta: ((dPanX: Float, dPanY: Float, zoomFactor: Float, dRotationDeg: Float) -> Unit)? = null
    var onCameraPerformCommit: (() -> Unit)? = null
    var onCameraPerformGestureActive: ((Boolean) -> Unit)? = null
    private var cameraPerformPointerActive = false
    /** True when the gesture started inside the framing rect (camera edit). */
    private var cameraPerformInsideFrame = false
    /** Two-finger viewport nav while Perform is on but touch is outside frame. */
    private var cameraOutsideViewportNav = false
    /** True once a real camera delta was applied this gesture (commit on up). */
    private var cameraPerformDirty = false
    private var cameraPerformLastX = 0f
    private var cameraPerformLastY = 0f
    private var cameraPerformLastSpan = 0f
    private var cameraPerformLastAngleDeg = 0f
    private var cameraRotateAccumDeg = 0f
    private var cameraRotateCommitted = false
    private var pressureCurveX: Float = 0.5f
    private var pressureCurveY: Float = 0.5f
    // Sprint5 D-8 multi-channel curves
    private var sizeCurveX: Float = 0.5f
    private var sizeCurveY: Float = 0.5f
    private var opacityCurveX: Float = 0.5f
    private var opacityCurveY: Float = 0.5f
    private var flowCurveX: Float = 0.5f
    private var flowCurveY: Float = 0.5f
    private var scatterCurveX: Float = 0.5f
    private var scatterCurveY: Float = 0.5f
    private var rotationCurveX: Float = 0.5f
    private var rotationCurveY: Float = 0.5f
    // Sprint5 D-9 / D-10 / D-12 / D-13
    private var velocitySizeAmount: Float = 0f
    private var tiltSizeAmount: Float = 0f
    private var scatterAmount: Float = 0f
    private var sizeJitter: Float = 0f
    private var rotationJitter: Float = 0f
    private var stampCount: Int = 1
    private var hueJitter: Float = 0f
    private var satJitter: Float = 0f
    private var lumJitter: Float = 0f
    private var dualBrushAmount: Float = 0f
    private var wetEdge: Float = 0f
    private var bezierPenMode: Boolean = false
    private var pathSmoothAmount: Float = 0f
    private val stampRandom = java.util.Random()
    // D-36: mouse/stylus hover brush cursor (screen space).
    private var hoverCursorVisible = false
    private var hoverScreenX = 0f
    private var hoverScreenY = 0f
    // D-37: long-press during stroke → eyedropper
    private var drawLongPressArmed = false
    private var drawLongPressX = 0f
    private var drawLongPressY = 0f
    private val drawLongPressRunnable = Runnable {
        if (!isDrawing || !drawLongPressArmed) return@Runnable
        // Cancel in-progress stroke: only undo if we already took a snapshot
        // (otherwise undo would revert an unrelated previous action).
        if (strokeUndoSaved) {
            onUndoRequested?.invoke()
        }
        isDrawing = false
        strokeUndoSaved = false
        lazyMouseGuideVisible = false
        strokeHasInitialStamp = false
        lastStampRemainder = 0f
        vectorSamplePoints.clear()
        strokeSmoothPoints.clear()
        currentPath.reset()
        val bp = screenToBitmap(drawLongPressX, drawLongPressY)
        val color = sampleRegionColor(bp.x.roundToInt(), bp.y.roundToInt(), eyedropperSampleSize)
        onColorPicked?.invoke(color)
        drawLongPressArmed = false
        activateEyedropperFromGesture(drawLongPressX, drawLongPressY)
    }
    // D-28: Bézier pen nodes (bitmap space).
    private val bezierNodes = ArrayList<PointF>(32)
    private var bezierPreviewPath = Path()
    // D-32: raw stroke points for optional smooth re-pass
    private val strokeSmoothPoints = ArrayList<com.animation.libelulart.model.StrokePathMath.Pt>(256)
    private var strokeBlendMode: LayerBlendMode = LayerBlendMode.NORMAL
    private var smudgeStrength: Float = 0.55f
    private var lastVelocityNorm: Float = 0f
    private var lastEventUptimeMs: Long = 0L
    private var lastEventScreenX: Float = 0f
    private var lastEventScreenY: Float = 0f
    private var lastTiltNorm: Float = 0f
    // Sprint5 D-14: pickup sample for smudge tool.
    private var smudgePickup: Bitmap? = null
    private var smudgePickupSize: Int = 0

    // === Viewport Matrix (the single source of truth for zoom/pan) ===
    private val viewportMatrix = Matrix()
    private val inverseMatrix = Matrix()
    private val matrixValues = FloatArray(9)
    private val minScale = 0.3f
    private val maxScale = 10f
    private var pendingHomeViewport = true
    // Sprint5 D-29: two-finger twist rotates the editor viewport.
    private var lastViewportAngleDeg = 0f
    private var viewportRotateActive = false
    private var viewportRotateCommitted = false
    private var viewportRotateAccumDeg = 0f
    private var lastTwoFingerSpan = 0f

    // Scale gesture detector
    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean = true

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                var sf = detector.scaleFactor
                val focusX = detector.focusX
                val focusY = detector.focusY
                if (!sf.isFinite() || sf <= 0f || !focusX.isFinite() || !focusY.isFinite()) {
                    return true
                }
                if (abs(sf - 1f) < SCALE_FACTOR_DEADZONE) return true

                // Clamp to min/max scale (rotation-aware magnitude)
                val currentScale = getCurrentScale()
                val newScale = currentScale * sf
                if (newScale < minScale) sf = minScale / currentScale
                if (newScale > maxScale) sf = maxScale / currentScale

                // Scale around the pinch focal point (screen space)
                viewportMatrix.postScale(sf, sf, focusX, focusY)
                updateInverse()
                invalidate()
                return true
            }
        }
    ).also { it.isQuickScaleEnabled = false }

    // Touch state
    private var isDrawing = false
    private var isPanZooming = false
    private var lastDrawX = 0f
    private var lastDrawY = 0f
    private var lastRawDrawX = 0f
    private var lastRawDrawY = 0f
    // Fase 16 Lazy Mouse: raw pointer tip (bitmap space) while drawing with
    // stabilization/smoothing active. Used only for the visual guide line
    // from the filtered stroke tip to the finger/stylus — never baked into
    // the raster. Cleared on stroke end / cancel.
    private var lazyMouseGuideVisible = false
    private var lazyMouseRawX = 0f
    private var lazyMouseRawY = 0f
    private var lazyMouseTipX = 0f
    private var lazyMouseTipY = 0f
    private var lastDrawPressure = 1f
    private var lastStampRemainder = 0f
    private var strokeHasInitialStamp = false
    private var fillExecutor: ExecutorService = newFillExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var fillRequestVersion = 0
    @Volatile private var fillInProgress = false
    private var lastPanFocusX = 0f
    private var lastPanFocusY = 0f
    private var activePointerCount = 0
    private var strokeUndoSaved = false  // true once undo snapshot is saved for current stroke

    // Onion skin
    private var onionSkinPrevious: List<Bitmap> = emptyList()
    private var onionSkinNext: List<Bitmap> = emptyList()
    private var onionSkinPreviousOpacities: List<Float> = emptyList()
    private var onionSkinNextOpacities: List<Float> = emptyList()
    private var onionSkinPreviousColor: Int = android.graphics.Color.argb(255, 255, 107, 138)
    private var onionSkinNextColor: Int = android.graphics.Color.argb(255, 107, 203, 119)
    private var onionSkinEnabled: Boolean = false
    // Sprint2 T-5
    private var onionSkinAlwaysOnTop: Boolean = false
    private var onionSkinColorMatchLine: Boolean = false
    private val onionSkinPreviousPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
        colorFilter = PorterDuffColorFilter(onionSkinPreviousColor, PorterDuff.Mode.SRC_IN)
    }
    private val onionSkinNextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
        colorFilter = PorterDuffColorFilter(onionSkinNextColor, PorterDuff.Mode.SRC_IN)
    }

    // U-11: tracing reference image (non-destructive stage overlay).
    private var referenceBitmap: Bitmap? = null
    private var referenceEnabled: Boolean = false
    private var referenceOpacity: Float = 0.45f
    private var referenceOnTop: Boolean = false
    /** When true, draw on stage with pan/scale (CANVAS mode); false = skip (FLOATING uses Compose). */
    private var referenceCanvasMode: Boolean = false
    private var referenceCanvasOffsetX: Float = 0f
    private var referenceCanvasOffsetY: Float = 0f
    private var referenceCanvasScale: Float = 1f
    private var referenceCanvasInteractive: Boolean = false
    var onReferenceCanvasTransformChanged: ((offsetX: Float, offsetY: Float, scale: Float) -> Unit)? = null
    private val referencePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var referenceGestureActive = false
    private var referenceLastFocusX = 0f
    private var referenceLastFocusY = 0f
    private var referenceLastSpan = 0f

    // Paint objects
    private val canvasBgPaint = Paint().apply {
        color = android.graphics.Color.parseColor("#F5F5F5")
        style = Paint.Style.FILL
    }
    private val viewBgPaint = Paint().apply {
        color = android.graphics.Color.parseColor("#2C2C2E")
        style = Paint.Style.FILL
    }
    private val pasteboardGuideMinorPaint = Paint().apply {
        color = android.graphics.Color.argb(42, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 1f
        isAntiAlias = false
    }
    private val pasteboardGuideMajorPaint = Paint().apply {
        color = android.graphics.Color.argb(72, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
        isAntiAlias = false
    }
    private val workspaceLimitPaint = Paint().apply {
        color = android.graphics.Color.argb(210, 255, 78, 132)
        style = Paint.Style.STROKE
        strokeWidth = 3f
        isAntiAlias = true
    }

    // Drawing completed callback
    var onDrawingFinished: (() -> Unit)? = null

    // Undo/Redo callbacks
    var onUndoRequested: (() -> Unit)? = null
    var onRedoRequested: (() -> Unit)? = null
    var onStrokeStarting: (() -> Unit)? = null
    var onSelectionStateChanged: ((Boolean) -> Unit)? = null
    var onSelectionBoundsChanged: ((RectF?) -> Unit)? = null
    /**
     * When true, [stampSelection] re-bakes crisp text via [onTextSelectionCommitted]
     * instead of stamping a stretched bitmap (text layers).
     */
    var isTextSelectionMode: Boolean = false
    /** Layer id whose pixels are currently floating, or null. */
    var liftedLayerId: Long? = null
    /**
     * When true, paint/erase/fill tools are ignored on this layer — only
     * transform + text-edit actions apply (text layers).
     */
    var textLayerPaintLocked: Boolean = false
    /** Single-tap (no drag) on floating text selection → open the text editor. */
    var onTextEditRequested: (() -> Unit)? = null
    /**
     * Commit text selection as a crisp re-bake at [centerX]/[centerY] with
     * independent [scaleXPercent]/[scaleYPercent] (100 = original) and [rotationDeg].
     */
    var onTextSelectionCommitted: ((
        centerX: Float,
        centerY: Float,
        scaleXPercent: Float,
        scaleYPercent: Float,
        rotationDeg: Float
    ) -> Unit)? = null

    // Multi-finger tap detection for undo/redo
    private var multiTouchStartX = FloatArray(5)
    private var multiTouchStartY = FloatArray(5)
    private var multiTouchMaxFingers = 0
    private var multiTouchMoved = false
    private val tapThreshold = 30f // pixels
    // Single-tap (no drag) on text selection body → edit dialog
    private var textSelectionBodyTapCandidate = false
    private var textSelectionTapStartX = 0f
    private var textSelectionTapStartY = 0f
    private val textTapSlopPx = 28f

    // ===== Lasso Selection State =====
    private var lassoPath = Path()
    private var lassoPoints = mutableListOf<PointF>() // bitmap-space points
    private var isDrawingLasso = false

    // Selection state (after lasso path is closed)
    private var selectionBitmap: Bitmap? = null    // captured region
    private var selectionMatrix = Matrix()         // current transform
    private var selectionBounds = RectF()          // original bounds in bitmap space
    private var hasSelection = false
    private var selectionTransformMode = CanvasSelectionTransformMode.NORMAL
    private var transformHandleLayout = CanvasSelectionHandleLayout.FOUR
    private var selectionCornerStartPoints = FloatArray(8)
    private var selectionMoveStartCorners = FloatArray(8)
    private var rotationPivotLocal = PointF()

    // Transform handle dragging
    enum class LassoHandle {
        NONE,
        MOVE,
        PIVOT,
        SCALE,
        ROTATE,
        TOP_LEFT,
        TOP_RIGHT,
        BOTTOM_RIGHT,
        BOTTOM_LEFT,
        TOP,
        RIGHT,
        BOTTOM,
        LEFT
    }
    private var activeHandle = LassoHandle.NONE
    private var handleStartMatrix = Matrix()
    private var handleTouchStart = PointF()
    private var handleAnchorBitmap = PointF()
    private var handleStartDistance = 1f
    private var handleStartAngle = 0f
    /** For non-uniform text stretch: start vector from pivot (bitmap space). */
    private var handleStartVectorX = 1f
    private var handleStartVectorY = 1f

    // Two-finger selection transform gesture state
    private var isSelectionMultiTransforming = false
    private var selectionGesturePointerIdA = -1
    private var selectionGesturePointerIdB = -1
    private var selectionGestureStartMatrix = Matrix()
    private var selectionGestureStartMid = PointF()
    private var selectionGestureStartDistance = 1f
    private var selectionGestureStartAngle = 0f
    private var pendingOutsideSelectionTouch = false
    private var pendingOutsideSelectionMoved = false
    private var pendingOutsideSelectionStartBitmap = PointF()
    private var pendingOutsideSelectionStartScreen = PointF()
    // Lasso outline paint (dashed)
    private val lassoPaint = Paint().apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 3f
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(12f, 8f), 0f)
        isAntiAlias = true
    }
    private val lassoFillPaint = Paint().apply {
        color = android.graphics.Color.argb(40, 100, 180, 255)
        style = Paint.Style.FILL
    }
    private val handlePaint = Paint().apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.FILL
        isAntiAlias = true
    }
    private val handleStrokePaint = Paint().apply {
        color = android.graphics.Color.argb(200, 60, 140, 255)
        style = Paint.Style.STROKE
        strokeWidth = 3f
        isAntiAlias = true
    }
    // Fase 16: Lazy Mouse guide (thin dashed line + tip dot). Preallocated
    // so onDraw does not allocate Paint/Path per frame while drawing.
    private val lazyMouseGuidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(170, 255, 120, 170)
        style = Paint.Style.STROKE
        strokeWidth = 2f
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(8f, 6f), 0f)
        strokeCap = Paint.Cap.ROUND
    }
    private val lazyMouseTipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(210, 255, 120, 170)
        style = Paint.Style.FILL
    }
    private val lazyMouseGuidePath = Path()

    // Fase 9: Dreams-like camera silhouette (dim outside framing window).
    private var cameraPreviewPanX: Float = 0f
    private var cameraPreviewPanY: Float = 0f
    private var cameraPreviewZoom: Float = 1f
    private var cameraPreviewRotationDeg: Float = 0f
    private var cameraPreviewEnabled: Boolean = false
    /**
     * Dim everything outside the framing window (Camera Filter / silhouette).
     * Interior stays full brightness — no dashed rule box.
     */
    var cameraDimOutsideEnabled: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    /** Thin clean edge + corner grips only while actively performing. */
    var cameraShowPerformChrome: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    private val cameraFramePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(200, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
        // Solid hairline — no dashed "ruler" look.
        pathEffect = null
    }
    private val cameraFramePath = Path()
    private val cameraDimOuterPath = Path()
    private val cameraDimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        // Soft black veil outside the shot (Dreams-like).
        color = android.graphics.Color.argb(165, 0, 0, 0)
        style = Paint.Style.FILL
    }

    // 19.8: Reusable Paint instances for layer compositing in onDraw.
    // Previously a new Paint was allocated per layer per frame (up to 3
    // allocations x N layers x 60fps), bubbling up to ~300 allocs/sec.
    // These paints are reconfigured with alpha/xfermode on each render and
    // never shared across threads (DrawingView.onDraw runs on the UI thread).
    private val layerBelowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val currentLayerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val layerAbovePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Sprint0 D-1: Pre-allocated Paint used when stamping a transformed
    // selection back into the raster. ANTI_ALIAS + FILTER_BITMAP eliminate
    // pixelation/shimmer on scaled/rotated selections — the previous path
    // passed `null` to drawBitmapTransformed / drawBitmapMeshTransformed,
    // which left the bilinear filter off, producing aliased edges even at
    // fractional transforms. Pre-allocated once at view init: no per-stamp
    // allocation, thread-safe because stampSelection runs on the UI thread.
    private val selectionStampPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    // 19.8: Reusable Path for the selection outline drawn in onDraw.
    // Avoids allocating a new Path and FloatArray(8) every frame while a
    // selection is active. Rewritten in place via reset() + moveTo/lineTo.
    private val selectionOutlinePath = Path()
    private val selectionOutlineCorners = FloatArray(10)

    // 19.8: Reusable buffer for viewportMatrix.getValues so we don't
    // allocate a new FloatArray(9) on every onDraw invocation.
    private val viewportMatrixValues = FloatArray(9)

    private data class FillResult(val rect: Rect, val bitmap: Bitmap)

    // ===== Public API =====

    fun setProjectCanvasSize(width: Int, height: Int) {
        if (width > 0 && height > 0) {
            projectCanvasWidth = width
            projectCanvasHeight = height
        }
    }

    fun setWorkspaceConfig(
        stageWidth: Int,
        stageHeight: Int,
        workspaceWidth: Int,
        workspaceHeight: Int,
        stageLeft: Int,
        stageTop: Int
    ) {
        setProjectCanvasSize(stageWidth, stageHeight)
        this.workspaceWidth = workspaceWidth
        this.workspaceHeight = workspaceHeight
        this.stageLeft = stageLeft
        this.stageTop = stageTop
    }

    fun setCanvasBackgroundColor(color: Int) {
        if (canvasBgPaint.color == color) return
        canvasBgPaint.color = color
        invalidate()
    }

    fun setLayerLocked(locked: Boolean) {
        layerLocked = locked
    }

    fun setLayerAlphaLocked(locked: Boolean) {
        layerAlphaLocked = locked
    }

    fun setCurrentLayerRaster(
        raster: TiledLayerRaster?,
        commitPendingSelection: Boolean = true
    ) {
        // A lasso transform is only temporary until stamped. If the editor switches to a
        // different frame/layer/block raster, commit the pending transform into the current
        // raster first so the result survives navigation and does not leak into the next target.
        if (currentLayerRaster !== raster && hasSelection) {
            if (commitPendingSelection) {
                stampSelection()
            } else {
                // Rebinding raster after undo/redo/frame sync must not restamp into stale content.
                clearSelection()
            }
        }
        currentLayerRaster = raster
        invalidate()
    }

    fun setSelectionTransformMode(mode: CanvasSelectionTransformMode) {
        if (!hasSelection) {
            selectionTransformMode = CanvasSelectionTransformMode.NORMAL
            return
        }
        if (mode == CanvasSelectionTransformMode.FREE_DEFORM_4_POINT && currentTool != DrawingTool.TRANSFORM) {
            return
        }
        if (selectionTransformMode == mode) return
        if (mode == CanvasSelectionTransformMode.NORMAL) {
            normalizeSelectionFromCurrentTransform()
        }
        selectionTransformMode = mode
        activeHandle = LassoHandle.NONE
        notifySelectionBoundsChanged()
        invalidate()
    }

    fun setTransformHandleLayout(layout: CanvasSelectionHandleLayout) {
        if (transformHandleLayout == layout) return
        transformHandleLayout = layout
        if (currentTool == DrawingTool.TRANSFORM && selectionTransformMode == CanvasSelectionTransformMode.FREE_DEFORM_4_POINT) {
            activeHandle = LassoHandle.NONE
            invalidate()
        }
    }

    fun rotateSelectionBy(degrees: Float) {
        if (!hasSelection || degrees == 0f) return
        val corners = buildSelectionCornerPointsInBitmapSpace()
        val center = currentSelectionBitmapBounds().let { PointF(it.centerX(), it.centerY()) }
        val radians = Math.toRadians(degrees.toDouble()).toFloat()
        val sinValue = sin(radians)
        val cosValue = cos(radians)
        for (index in corners.indices step 2) {
            val dx = corners[index] - center.x
            val dy = corners[index + 1] - center.y
            corners[index] = center.x + (dx * cosValue) - (dy * sinValue)
            corners[index + 1] = center.y + (dx * sinValue) + (dy * cosValue)
        }
        updateSelectionFromDestinationCorners(corners)
    }

    fun flipSelection(horizontal: Boolean) {
        val corners = buildSelectionCornerPointsInBitmapSpace()
        val bounds = currentSelectionBitmapBounds()
        val pivot = if (horizontal) bounds.centerX() else bounds.centerY()
        for (index in corners.indices step 2) {
            if (horizontal) {
                corners[index] = pivot - (corners[index] - pivot)
            } else {
                corners[index + 1] = pivot - (corners[index + 1] - pivot)
            }
        }
        updateSelectionFromDestinationCorners(corners)
    }

    /**
     * Sprint5 D-23: read position / size / rotation of the floating selection.
     */
    fun getSelectionNumericTransform(): SelectionNumericTransform? {
        if (!hasSelection) return null
        val bounds = currentSelectionBitmapBounds()
        val values = FloatArray(9)
        selectionMatrix.getValues(values)
        val scaleX = hypot(values[Matrix.MSCALE_X], values[Matrix.MSKEW_Y]).coerceAtLeast(0.01f)
        val scaleY = hypot(values[Matrix.MSKEW_X], values[Matrix.MSCALE_Y]).coerceAtLeast(0.01f)
        val uniformScale = ((scaleX + scaleY) * 0.5f).coerceAtLeast(0.01f)
        // Android Matrix: x' = sx*x + kx*y + tx; y' = ky*x + sy*y + ty
        // pure rotation → sx=cos, kx=-sin, ky=sin, sy=cos.
        val rotationDeg = Math.toDegrees(
            atan2(values[Matrix.MSKEW_Y].toDouble(), values[Matrix.MSCALE_X].toDouble())
        ).toFloat()
        return SelectionNumericTransform(
            x = bounds.left,
            y = bounds.top,
            width = bounds.width(),
            height = bounds.height(),
            scalePercent = uniformScale * 100f,
            rotationDeg = rotationDeg,
            scaleXPercent = scaleX * 100f,
            scaleYPercent = scaleY * 100f
        )
    }

    /** Sprint5 D-23: nudge position in bitmap space. */
    fun translateSelectionBy(dx: Float, dy: Float) {
        if (!hasSelection) return
        if (dx == 0f && dy == 0f) return
        if (selectionTransformMode == CanvasSelectionTransformMode.FREE_DEFORM_4_POINT) {
            val corners = buildSelectionCornerPointsInBitmapSpace()
            for (i in corners.indices step 2) {
                corners[i] += dx
                corners[i + 1] += dy
            }
            updateSelectionFromDestinationCorners(corners)
        } else {
            selectionMatrix.postTranslate(dx, dy)
            notifySelectionBoundsChanged()
            invalidate()
        }
    }

    /**
     * Sprint5 D-23: set top-left of AABB (moves selection, keeps size/rotation).
     */
    fun setSelectionTopLeft(x: Float, y: Float) {
        if (!hasSelection) return
        val bounds = currentSelectionBitmapBounds()
        translateSelectionBy(x - bounds.left, y - bounds.top)
    }

    /**
     * Sprint5 D-23: scale uniformly around selection center.
     * [factor] 1 = no change, 1.1 = +10%.
     */
    fun scaleSelectionBy(factor: Float) {
        if (!hasSelection) return
        val f = factor.coerceIn(0.05f, 8f)
        if (abs(f - 1f) < 0.0001f) return
        val center = currentSelectionBitmapBounds().let { PointF(it.centerX(), it.centerY()) }
        if (selectionTransformMode == CanvasSelectionTransformMode.FREE_DEFORM_4_POINT) {
            val corners = buildSelectionCornerPointsInBitmapSpace()
            for (i in corners.indices step 2) {
                corners[i] = center.x + (corners[i] - center.x) * f
                corners[i + 1] = center.y + (corners[i + 1] - center.y) * f
            }
            updateSelectionFromDestinationCorners(corners)
        } else {
            selectionMatrix.postScale(f, f, center.x, center.y)
            notifySelectionBoundsChanged()
            invalidate()
        }
    }

    /**
     * Sprint5 D-23: set scale as percent of original local width (100 = identity size).
     */
    fun setSelectionScalePercent(percent: Float) {
        if (!hasSelection) return
        val current = getSelectionNumericTransform() ?: return
        val target = percent.coerceIn(5f, 800f)
        val factor = target / current.scalePercent.coerceAtLeast(1f)
        scaleSelectionBy(factor)
    }

    /**
     * Sprint5 D-23: rotate so matrix rotation becomes [degrees] (absolute).
     */
    fun setSelectionRotationDeg(degrees: Float) {
        if (!hasSelection) return
        val current = getSelectionNumericTransform() ?: return
        var delta = degrees - current.rotationDeg
        // Normalize to [-180, 180] for shorter path.
        while (delta > 180f) delta -= 360f
        while (delta < -180f) delta += 360f
        rotateSelectionBy(delta)
    }

    /**
     * Sprint5 D-27: expand (dilate) the floating selection alpha by [pixels].
     * Grows bounds with transparent padding so the kernel fits.
     */
    fun expandSelectionMask(pixels: Int) {
        morphSelectionMask(pixels.coerceIn(1, 64), expand = true)
    }

    /**
     * Sprint5 D-27: contract (erode) the floating selection alpha by [pixels].
     * Clears selection if nothing remains.
     */
    fun contractSelectionMask(pixels: Int) {
        morphSelectionMask(pixels.coerceIn(1, 64), expand = false)
    }

    private fun morphSelectionMask(radius: Int, expand: Boolean) {
        val sel = selectionBitmap ?: return
        if (sel.isRecycled || !hasSelection) return
        // Bake current transform into a flat bitmap so morph is in bitmap space.
        val rendered = renderSelectionSnapshot() ?: return
        val flat = rendered.bitmap
        val pad = if (expand) radius else 0
        val w = flat.width
        val h = flat.height
        val paddedW = w + pad * 2
        val paddedH = h + pad * 2
        val srcPixels = IntArray(paddedW * paddedH)
        // Copy flat into center of padded buffer.
        val row = IntArray(w)
        for (y in 0 until h) {
            flat.getPixels(row, 0, w, 0, y, w, 1)
            val destRow = (y + pad) * paddedW + pad
            System.arraycopy(row, 0, srcPixels, destRow, w)
        }
        val outPixels = if (expand) {
            com.animation.libelulart.model.SelectionMaskMorph.expand(
                srcPixels, paddedW, paddedH, radius
            )
        } else {
            com.animation.libelulart.model.SelectionMaskMorph.contract(
                srcPixels, paddedW, paddedH, radius
            )
        }
        if (!com.animation.libelulart.model.SelectionMaskMorph.hasVisiblePixels(outPixels)) {
            if (flat !== sel && !flat.isRecycled) flat.recycle()
            clearSelection()
            return
        }
        // Tight crop to visible alpha.
        var minX = paddedW
        var minY = paddedH
        var maxX = -1
        var maxY = -1
        for (y in 0 until paddedH) {
            for (x in 0 until paddedW) {
                val a = (outPixels[y * paddedW + x] ushr 24) and 0xFF
                if (a > 5) {
                    if (x < minX) minX = x
                    if (y < minY) minY = y
                    if (x > maxX) maxX = x
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) {
            if (flat !== sel && !flat.isRecycled) flat.recycle()
            clearSelection()
            return
        }
        val cw = maxX - minX + 1
        val ch = maxY - minY + 1
        val cropped = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        val cropRow = IntArray(cw)
        for (y in 0 until ch) {
            val srcOff = (y + minY) * paddedW + minX
            System.arraycopy(outPixels, srcOff, cropRow, 0, cw)
            cropped.setPixels(cropRow, 0, cw, 0, y, cw, 1)
        }
        val originLeft = rendered.originLeft - pad + minX
        val originTop = rendered.originTop - pad + minY
        if (flat !== sel && !flat.isRecycled) flat.recycle()
        selectionBitmap?.takeIf { it !== cropped && !it.isRecycled }?.recycle()
        selectionBitmap = cropped
        selectionBounds = RectF(0f, 0f, cw.toFloat(), ch.toFloat())
        selectionMatrix = Matrix().apply { setTranslate(originLeft, originTop) }
        resetRotationPivotToSelectionCenter()
        selectionTransformMode = CanvasSelectionTransformMode.NORMAL
        activeHandle = LassoHandle.NONE
        notifySelectionBoundsChanged()
        invalidate()
    }

    fun copySelectionSnapshot(): CanvasSelectionClipboard? {
        if (!hasSelection) return null
        val rendered = renderSelectionSnapshot() ?: return null
        return CanvasSelectionClipboard(
            bitmap = rendered.bitmap.copy(Bitmap.Config.ARGB_8888, false),
            originLeft = rendered.originLeft,
            originTop = rendered.originTop
        )
    }

    fun pasteSelectionSnapshot(clipboard: CanvasSelectionClipboard, offsetPx: Float = 24f): Boolean {
        val targetRaster = currentLayerRaster ?: return false
        if (clipboard.bitmap.isRecycled) return false
        if (hasSelection) {
            stampSelection()
        }
        if (targetRaster !== currentLayerRaster) return false
        val pastedBitmap = clipboard.bitmap.copy(Bitmap.Config.ARGB_8888, false)
        selectionBitmap?.takeIf { !it.isRecycled }?.recycle()
        selectionBitmap = pastedBitmap
        selectionBounds = RectF(0f, 0f, pastedBitmap.width.toFloat(), pastedBitmap.height.toFloat())
        selectionMatrix = Matrix().apply {
            setTranslate(
                (clipboard.originLeft + offsetPx).coerceIn(0f, max(0, workspaceWidth - pastedBitmap.width).toFloat()),
                (clipboard.originTop + offsetPx).coerceIn(0f, max(0, workspaceHeight - pastedBitmap.height).toFloat())
            )
        }
        resetRotationPivotToSelectionCenter()
        hasSelection = true
        selectionTransformMode = CanvasSelectionTransformMode.NORMAL
        activeHandle = LassoHandle.NONE
        notifySelectionStateChanged()
        notifySelectionBoundsChanged()
        invalidate()
        return true
    }

    private fun legacySetFrameBitmapForMigration(bitmap: Bitmap?) {
        val targetW = when {
            projectCanvasWidth > 0 -> projectCanvasWidth
            bitmap != null -> bitmap.width
            drawingBitmap != null -> drawingBitmap!!.width
            width > 0 -> width
            else -> 1
        }
        val targetH = when {
            projectCanvasHeight > 0 -> projectCanvasHeight
            bitmap != null -> bitmap.height
            drawingBitmap != null -> drawingBitmap!!.height
            height > 0 -> height
            else -> 1
        }

        if (bitmap != null && !bitmap.isRecycled) {
            val mutable = when {
                bitmap.isMutable && bitmap.config == Bitmap.Config.ARGB_8888 && bitmap.width == targetW && bitmap.height == targetH -> bitmap
                bitmap.width == targetW && bitmap.height == targetH ->
                    bitmap.copy(Bitmap.Config.ARGB_8888, true)
                else -> bitmap.copy(Bitmap.Config.ARGB_8888, true)
                    ?: Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888).also { copy ->
                        Canvas(copy).drawBitmap(bitmap, 0f, 0f, null)
                    }
            }

            val normalized = if (mutable.width == targetW && mutable.height == targetH) {
                mutable
            } else {
                Bitmap.createScaledBitmap(mutable, targetW, targetH, true)
            }

            drawingBitmap = normalized
            drawingCanvas = Canvas(normalized)
        } else {
            // Frame vacío: usar bitmap temporal interno
            val w = targetW
            val h = targetH
            if (drawingBitmap == null || drawingBitmap?.isRecycled == true || drawingBitmap?.width != w || drawingBitmap?.height != h) {
                drawingBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                drawingCanvas = Canvas(drawingBitmap!!)
            } else {
                drawingCanvas?.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            }
        }
        invalidate()
    }

    fun setToolConfig(
        tool: DrawingTool,
        color: Int,
        size: Float,
        opacity: Float,
        pressureSizeEnabled: Boolean,
        pressureOpacityEnabled: Boolean,
        stabilization: Float,
        smoothing: Float,
        brushShape: BrushShape,
        spacing: Float,
        textureBitmap: Bitmap? = null,
        pressureCurveX: Float = 0.5f,
        pressureCurveY: Float = 0.5f,
        sizeCurveX: Float = pressureCurveX,
        sizeCurveY: Float = pressureCurveY,
        opacityCurveX: Float = pressureCurveX,
        opacityCurveY: Float = pressureCurveY,
        flowCurveX: Float = 0.5f,
        flowCurveY: Float = 0.5f,
        scatterCurveX: Float = 0.5f,
        scatterCurveY: Float = 0.5f,
        rotationCurveX: Float = 0.5f,
        rotationCurveY: Float = 0.5f,
        velocitySizeAmount: Float = 0f,
        tiltSizeAmount: Float = 0f,
        scatterAmount: Float = 0f,
        sizeJitter: Float = 0f,
        rotationJitter: Float = 0f,
        stampCount: Int = 1,
        hueJitter: Float = 0f,
        satJitter: Float = 0f,
        lumJitter: Float = 0f,
        dualBrushAmount: Float = 0f,
        wetEdge: Float = 0f,
        bezierPenMode: Boolean = false,
        pathSmoothAmount: Float = 0f,
        strokeBlendMode: LayerBlendMode = LayerBlendMode.NORMAL,
        smudgeStrength: Float = 0.55f,
        // Sprint1 D-2: flood-fill tolerance from BrushSettings (was
        // hard-coded to 30 in floodFillFast / isObviouslyOpenOutsideFill /
        // the dead `floodFill`).
        fillTolerance: Int = 30,
        // Sprint1 D-7
        fillSampleMerged: Boolean = false,
        fillEightConnected: Boolean = false,
        // Sprint1 D-5
        eraserHardness: Float = 1f,
        // Sprint1 D-3
        lassoShape: LassoShape = LassoShape.FREEHAND,
        // Sprint5 D-16 / D-18
        selectionCombineMode: SelectionCombineMode = SelectionCombineMode.REPLACE,
        fillStyle: FillStyle = FillStyle.SOLID,
        gradientColorEnd: Int = android.graphics.Color.WHITE
    ) {
        currentTool = tool
        brushColor = color
        brushSize = size
        brushOpacity = opacity
        this.pressureSizeEnabled = pressureSizeEnabled
        this.pressureOpacityEnabled = pressureOpacityEnabled
        stabilizationAmount = stabilization
        smoothingAmount = smoothing
        this.brushShape = brushShape
        brushSpacing = spacing.coerceIn(0f, 1f)
        brushTextureBitmap = textureBitmap?.takeUnless { it.isRecycled }
        brushTextureShader = brushTextureBitmap?.let {
            BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        this.pressureCurveX = pressureCurveX
        this.pressureCurveY = pressureCurveY
        this.sizeCurveX = sizeCurveX
        this.sizeCurveY = sizeCurveY
        this.opacityCurveX = opacityCurveX
        this.opacityCurveY = opacityCurveY
        this.flowCurveX = flowCurveX
        this.flowCurveY = flowCurveY
        this.scatterCurveX = scatterCurveX
        this.scatterCurveY = scatterCurveY
        this.rotationCurveX = rotationCurveX
        this.rotationCurveY = rotationCurveY
        this.velocitySizeAmount = velocitySizeAmount.coerceIn(0f, 1f)
        this.tiltSizeAmount = tiltSizeAmount.coerceIn(0f, 1f)
        this.scatterAmount = scatterAmount.coerceIn(0f, 1f)
        this.sizeJitter = sizeJitter.coerceIn(0f, 1f)
        this.rotationJitter = rotationJitter.coerceIn(0f, 1f)
        this.stampCount = com.animation.libelulart.model.StampJitter.clampStampCount(stampCount)
        this.hueJitter = hueJitter.coerceIn(0f, 1f)
        this.satJitter = satJitter.coerceIn(0f, 1f)
        this.lumJitter = lumJitter.coerceIn(0f, 1f)
        this.dualBrushAmount = dualBrushAmount.coerceIn(0f, 1f)
        this.wetEdge = wetEdge.coerceIn(0f, 1f)
        this.bezierPenMode = bezierPenMode
        this.pathSmoothAmount = pathSmoothAmount.coerceIn(0f, 1f)
        this.strokeBlendMode = strokeBlendMode
        this.smudgeStrength = smudgeStrength.coerceIn(0.05f, 1f)
        // Sprint1 D-2: clamp 0..255 so a corrupted value never breaks
        // the flood-fill comparison loop. Stored as a member so the three
        // call-sites (`floodFillFast`, `isObviouslyOpenOutsideFill`, dead
        // `floodFill`) read the same value without having to thread it
        // through every fill-method parameter list.
        fillToleranceValue = fillTolerance.coerceIn(0, 255)
        this.fillSampleMerged = fillSampleMerged
        this.fillEightConnected = fillEightConnected
        this.eraserHardness = eraserHardness.coerceIn(0f, 1f)
        this.lassoShape = lassoShape
        this.selectionCombineMode = selectionCombineMode
        this.fillStyle = fillStyle
        this.gradientColorEnd = gradientColorEnd
        if (tool != DrawingTool.SMUDGE) {
            clearSmudgePickup()
        }
        // BUG-BR.3: clear any stale Lazy Mouse guide when the tool changes.
        // Without this, switching from a stabilized brush to PEN keeps the
        // old dotted guide visible (drawn at the previous tool's last tip/raw
        // positions) until the user starts a new stroke, because
        // lazyMouseGuideVisible stays true across setToolConfig and the stored
        // coordinates are no longer valid for the new tool's EMA state.
        clearLazyMouseGuide()
        updatePaint()
    }

    fun setOnionSkinMasks(
        previous: List<Bitmap>,
        next: List<Bitmap>
    ) {
        onionSkinPrevious = previous
        onionSkinNext = next
        invalidate()
    }

    /**
     * U-11: non-exporting reference image for tracing.
     * [canvasMode] draws on the stage with offset/scale; when false the Compose
     * floating window owns presentation and DrawingView skips drawing.
     * [bitmap] is owned by the caller; DrawingView does not recycle it.
     */
    fun setReferenceOverlay(
        bitmap: Bitmap?,
        enabled: Boolean,
        opacity: Float,
        onTop: Boolean,
        canvasMode: Boolean = false,
        canvasOffsetX: Float = 0f,
        canvasOffsetY: Float = 0f,
        canvasScale: Float = 1f,
        interactive: Boolean = false
    ) {
        referenceBitmap = bitmap?.takeUnless { it.isRecycled }
        referenceEnabled = enabled && referenceBitmap != null
        referenceOpacity = opacity.coerceIn(0.05f, 1f)
        referenceOnTop = onTop
        referenceCanvasMode = canvasMode
        referenceCanvasOffsetX = canvasOffsetX
        referenceCanvasOffsetY = canvasOffsetY
        referenceCanvasScale = canvasScale.coerceIn(0.1f, 8f)
        referenceCanvasInteractive = interactive && referenceCanvasMode && referenceEnabled
        invalidate()
    }

    private fun drawReferenceOverlay(canvas: Canvas, stageRect: RectF) {
        if (!referenceEnabled || !referenceCanvasMode) return
        val bitmap = referenceBitmap ?: return
        if (bitmap.isRecycled) return
        referencePaint.alpha = (referenceOpacity * 255f).roundToInt().coerceIn(0, 255)
        // Fit image into stage, then apply user scale/offset around stage center.
        val bw = bitmap.width.toFloat().coerceAtLeast(1f)
        val bh = bitmap.height.toFloat().coerceAtLeast(1f)
        val sw = stageRect.width().coerceAtLeast(1f)
        val sh = stageRect.height().coerceAtLeast(1f)
        val fit = min(sw / bw, sh / bh)
        val scale = fit * referenceCanvasScale
        val dw = bw * scale
        val dh = bh * scale
        val cx = stageRect.centerX() + referenceCanvasOffsetX
        val cy = stageRect.centerY() + referenceCanvasOffsetY
        val dst = RectF(cx - dw * 0.5f, cy - dh * 0.5f, cx + dw * 0.5f, cy + dh * 0.5f)
        canvas.drawBitmap(bitmap, null, dst, referencePaint)
        // Selection chrome when interactive.
        if (referenceCanvasInteractive) {
            val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f / getCurrentScale().coerceAtLeast(0.05f)
                color = android.graphics.Color.argb(220, 233, 30, 140)
            }
            canvas.drawRect(dst, stroke)
            val handle = 10f / getCurrentScale().coerceAtLeast(0.05f)
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = android.graphics.Color.argb(240, 233, 30, 140)
            }
            // Corner handles
            listOf(
                dst.left to dst.top,
                dst.right to dst.top,
                dst.right to dst.bottom,
                dst.left to dst.bottom
            ).forEach { (hx, hy) ->
                canvas.drawRect(hx - handle, hy - handle, hx + handle, hy + handle, fill)
            }
        }
        referencePaint.alpha = 255
    }

    /** Hit-test reference rect in screen space for interactive canvas mode. */
    private fun referenceCanvasDstInBitmapSpace(): RectF? {
        if (!referenceCanvasInteractive) return null
        val bitmap = referenceBitmap?.takeUnless { it.isRecycled } ?: return null
        val stage = RectF(
            stageLeft.toFloat(),
            stageTop.toFloat(),
            (stageLeft + projectCanvasWidth).toFloat(),
            (stageTop + projectCanvasHeight).toFloat()
        )
        val bw = bitmap.width.toFloat().coerceAtLeast(1f)
        val bh = bitmap.height.toFloat().coerceAtLeast(1f)
        val sw = stage.width().coerceAtLeast(1f)
        val sh = stage.height().coerceAtLeast(1f)
        val fit = min(sw / bw, sh / bh)
        val scale = fit * referenceCanvasScale
        val dw = bw * scale
        val dh = bh * scale
        val cx = stage.centerX() + referenceCanvasOffsetX
        val cy = stage.centerY() + referenceCanvasOffsetY
        return RectF(cx - dw * 0.5f, cy - dh * 0.5f, cx + dw * 0.5f, cy + dh * 0.5f)
    }

    private fun handleReferenceCanvasTouch(event: MotionEvent): Boolean {
        if (!referenceCanvasInteractive) return false
        val dst = referenceCanvasDstInBitmapSpace() ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val bp = screenToBitmap(event.x, event.y)
                if (!dst.contains(bp.x, bp.y)) {
                    referenceGestureActive = false
                    return false
                }
                referenceGestureActive = true
                referenceLastFocusX = bp.x
                referenceLastFocusY = bp.y
                referenceLastSpan = 0f
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (!referenceGestureActive && event.pointerCount >= 2) {
                    val a = screenToBitmap(event.getX(0), event.getY(0))
                    val b = screenToBitmap(event.getX(1), event.getY(1))
                    if (dst.contains(a.x, a.y) || dst.contains(b.x, b.y)) {
                        referenceGestureActive = true
                    }
                }
                if (referenceGestureActive && event.pointerCount >= 2) {
                    val a = screenToBitmap(event.getX(0), event.getY(0))
                    val b = screenToBitmap(event.getX(1), event.getY(1))
                    referenceLastFocusX = (a.x + b.x) * 0.5f
                    referenceLastFocusY = (a.y + b.y) * 0.5f
                    referenceLastSpan = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1f)
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (!referenceGestureActive) return false
                if (event.pointerCount >= 2) {
                    val a = screenToBitmap(event.getX(0), event.getY(0))
                    val b = screenToBitmap(event.getX(1), event.getY(1))
                    val fx = (a.x + b.x) * 0.5f
                    val fy = (a.y + b.y) * 0.5f
                    val span = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1f)
                    val scaleFactor = span / referenceLastSpan.coerceAtLeast(1f)
                    referenceCanvasScale =
                        (referenceCanvasScale * scaleFactor).coerceIn(0.1f, 8f)
                    referenceCanvasOffsetX += fx - referenceLastFocusX
                    referenceCanvasOffsetY += fy - referenceLastFocusY
                    referenceLastFocusX = fx
                    referenceLastFocusY = fy
                    referenceLastSpan = span
                } else {
                    val bp = screenToBitmap(event.x, event.y)
                    referenceCanvasOffsetX += bp.x - referenceLastFocusX
                    referenceCanvasOffsetY += bp.y - referenceLastFocusY
                    referenceLastFocusX = bp.x
                    referenceLastFocusY = bp.y
                }
                onReferenceCanvasTransformChanged?.invoke(
                    referenceCanvasOffsetX,
                    referenceCanvasOffsetY,
                    referenceCanvasScale
                )
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_UP -> {
                if (referenceGestureActive) {
                    if (event.actionMasked == MotionEvent.ACTION_UP ||
                        event.actionMasked == MotionEvent.ACTION_CANCEL
                    ) {
                        referenceGestureActive = false
                    } else if (event.pointerCount <= 2) {
                        // One finger left after pinch — keep dragging.
                        val idx = if (event.actionIndex == 0) 1 else 0
                        if (idx < event.pointerCount) {
                            val bp = screenToBitmap(event.getX(idx), event.getY(idx))
                            referenceLastFocusX = bp.x
                            referenceLastFocusY = bp.y
                        }
                    }
                    return true
                }
            }
        }
        return referenceGestureActive
    }

    fun setOnionSkinStyle(
        enabled: Boolean,
        previousOpacities: List<Float>,
        nextOpacities: List<Float>,
        previousColor: Int,
        nextColor: Int,
        alwaysOnTop: Boolean = false,
        colorMatchLine: Boolean = false
    ) {
        onionSkinEnabled = enabled
        onionSkinPreviousOpacities = previousOpacities
        onionSkinNextOpacities = nextOpacities
        onionSkinPreviousColor = previousColor
        onionSkinNextColor = nextColor
        onionSkinAlwaysOnTop = alwaysOnTop
        onionSkinColorMatchLine = colorMatchLine
        applyOnionSkinColorFilters()
        invalidate()
    }

    private fun applyOnionSkinColorFilters() {
        // Sprint2 T-5 color-match-line: lighter wash (no hard SRC_IN recolor).
        if (onionSkinColorMatchLine) {
            onionSkinPreviousPaint.colorFilter = null
            onionSkinNextPaint.colorFilter = null
        } else {
            onionSkinPreviousPaint.colorFilter =
                PorterDuffColorFilter(onionSkinPreviousColor, PorterDuff.Mode.SRC_IN)
            onionSkinNextPaint.colorFilter =
                PorterDuffColorFilter(onionSkinNextColor, PorterDuff.Mode.SRC_IN)
        }
    }

    private fun drawOnionSkinMasks(canvas: Canvas, stageRect: RectF) {
        if (!onionSkinEnabled) return
        onionSkinPrevious.forEachIndexed { index, bitmap ->
            val opacity = onionSkinPreviousOpacities.getOrNull(index)?.coerceIn(0f, 1f) ?: return@forEachIndexed
            if (!bitmap.isRecycled && opacity > 0f) {
                val alphaScale = if (onionSkinColorMatchLine) 0.72f else 1f
                onionSkinPreviousPaint.alpha = (opacity * alphaScale * 255).roundToInt()
                drawBitmapFit(canvas, bitmap, onionSkinPreviousPaint, stageRect)
            }
        }
        onionSkinNext.forEachIndexed { index, bitmap ->
            val opacity = onionSkinNextOpacities.getOrNull(index)?.coerceIn(0f, 1f) ?: return@forEachIndexed
            if (!bitmap.isRecycled && opacity > 0f) {
                val alphaScale = if (onionSkinColorMatchLine) 0.72f else 1f
                onionSkinNextPaint.alpha = (opacity * alphaScale * 255).roundToInt()
                drawBitmapFit(canvas, bitmap, onionSkinNextPaint, stageRect)
            }
        }
        onionSkinPreviousPaint.alpha = 255
        onionSkinNextPaint.alpha = 255
    }

    fun setVisibleLayerRasters(
        layersBelowCurrent: List<CompositedLayer>,
        layersAboveCurrent: List<CompositedLayer>,
        showCurrentLayer: Boolean
    ) {
        visibleLayersBelowCurrent = layersBelowCurrent
        visibleLayersAboveCurrent = layersAboveCurrent
        showCurrentLayerBitmap = showCurrentLayer
        invalidate()
    }

    fun setCurrentLayerOpacity(opacity: Float) {
        currentLayerOpacity = opacity.coerceIn(0f, 1f)
        invalidate()
    }

    fun setCurrentLayerBlendMode(blendMode: LayerBlendMode) {
        currentLayerBlendMode = blendMode
    }

    fun setCurrentLayerFilter(filter: LayerFilter) {
        currentLayerFilter = filter
        invalidate()
    }

    fun clearCanvas() {
        currentLayerRaster?.clearRect(Rect(0, 0, workspaceWidth.coerceAtLeast(1), workspaceHeight.coerceAtLeast(1)))
        invalidate()
        notifyDrawingFinished()
    }

    fun getCurrentBitmap(): Bitmap? {
        val raster = currentLayerRaster ?: return null
        val stageRect = Rect(stageLeft, stageTop, stageLeft + projectCanvasWidth, stageTop + projectCanvasHeight)
        return raster.snapshot(stageRect)
    }

    fun getCanvasBackgroundColorForTesting(): Int = canvasBgPaint.color

    fun isLayerLockedForTesting(): Boolean = layerLocked

    fun getCurrentToolForTesting(): DrawingTool = currentTool

    fun getOnionSkinMaskCountsForTesting(): Pair<Int, Int> = onionSkinPrevious.size to onionSkinNext.size

    fun isOnionSkinEnabledForTesting(): Boolean = onionSkinEnabled

    fun getVisibleLayerOverlayCountsForTesting(): Pair<Int, Int> {
        return visibleLayersBelowCurrent.size to visibleLayersAboveCurrent.size
    }

    fun isCurrentLayerShownForTesting(): Boolean = showCurrentLayerBitmap

    fun getCurrentLayerOpacityForTesting(): Float = currentLayerOpacity

    fun hasBrushTextureForTesting(): Boolean = brushTextureBitmap != null

    fun getCurrentScaleForTesting(): Float = getCurrentScale()

    fun getViewportTranslationForTesting(): PointF {
        viewportMatrix.getValues(matrixValues)
        return PointF(matrixValues[Matrix.MTRANS_X], matrixValues[Matrix.MTRANS_Y])
    }

    fun mapBitmapPointToScreenForTesting(x: Float, y: Float): PointF {
        val pts = floatArrayOf(x, y)
        viewportMatrix.mapPoints(pts)
        return PointF(pts[0], pts[1])
    }

    fun mapScreenPointToBitmapForTesting(x: Float, y: Float): PointF {
        return screenToBitmap(x, y)
    }

    fun hasSelectionForTesting(): Boolean = hasSelection

    fun getSelectionBoundsForTesting(): RectF? {
        if (!hasSelection) return null
        return currentSelectionBitmapBounds()
    }

    fun getSelectionTransformModeForTesting(): CanvasSelectionTransformMode = selectionTransformMode

    fun getSelectionHandleScreenPointsForTesting(): Triple<PointF, PointF, PointF>? {
        if (!hasSelection) return null
        val handles = buildSelectionHandlePointsInBitmapSpace().associateBy { it.type }
        val center = mapSelectionLocalPointToScreen(
            x = (selectionBounds.left + selectionBounds.right) / 2f,
            y = (selectionBounds.top + selectionBounds.bottom) / 2f
        )
        val scaleHandle = handles[LassoHandle.SCALE] ?: return null
        val rotateHandle = handles[LassoHandle.ROTATE] ?: return null
        val bottomRight = mapBitmapPointToScreenForTesting(scaleHandle.x, scaleHandle.y)
        val topRight = mapBitmapPointToScreenForTesting(rotateHandle.x, rotateHandle.y)
        return Triple(
            center,
            bottomRight,
            topRight
        )
    }

    fun getSelectionDetailedHandlesForTesting(): Map<String, PointF>? {
        if (!hasSelection) return null
        val handles = buildSelectionHandlePointsInBitmapSpace()
        val points = LinkedHashMap<String, PointF>(handles.size + 1)
        handles.forEach { handle ->
            val pts = floatArrayOf(handle.x, handle.y)
            viewportMatrix.mapPoints(pts)
            points[handle.type.name.lowercase()] = PointF(pts[0], pts[1])
        }
        val center = mapSelectionLocalPointToScreen(
            x = (selectionBounds.left + selectionBounds.right) / 2f,
            y = (selectionBounds.top + selectionBounds.bottom) / 2f
        )
        points["center"] = center
        return points
    }

    fun getSelectionPanelAnchorForTesting(): RectF? = selectionPanelAnchorRect()

    fun isFillInProgressForTesting(): Boolean = fillInProgress

    fun isLazyMouseGuideVisibleForTesting(): Boolean = lazyMouseGuideVisible

    fun getLazyMouseGuideEndpointsForTesting(): Pair<PointF, PointF>? {
        if (!lazyMouseGuideVisible) return null
        return PointF(lazyMouseTipX, lazyMouseTipY) to PointF(lazyMouseRawX, lazyMouseRawY)
    }

    fun getStabilizationAmountForTesting(): Float = stabilizationAmount

    fun getSmoothingAmountForTesting(): Float = smoothingAmount

    fun getLassoShapeForTesting(): LassoShape = lassoShape

    fun getEraserHardnessForTesting(): Float = eraserHardness

    fun getFillSampleMergedForTesting(): Boolean = fillSampleMerged

    fun getFillEightConnectedForTesting(): Boolean = fillEightConnected

    fun getFillToleranceForTesting(): Int = fillToleranceValue

    /**
     * Exposes [filteredStrokePoint] for JVM tests of the EMA stabilizer /
     * Lazy Mouse lag without going through the full touch pipeline.
     */
    fun filteredStrokePointForTesting(rawX: Float, rawY: Float, finishing: Boolean = false): PointF {
        return filteredStrokePoint(rawX, rawY, finishing)
    }

    fun seedStrokeFilterStateForTesting(x: Float, y: Float) {
        lastDrawX = x
        lastDrawY = y
        lastRawDrawX = x
        lastRawDrawY = y
    }

    fun resetZoom() {
        viewportMatrix.reset()
        lastViewportAngleDeg = 0f
        viewportRotateActive = false
        updateInverse()
        invalidate()
    }

    fun positionCanvasAtHome() {
        if (width <= 0 || height <= 0) {
            pendingHomeViewport = true
            return
        }

        val artW = projectCanvasWidth.takeIf { it > 0 }?.toFloat() ?: return
        val artH = projectCanvasHeight.takeIf { it > 0 }?.toFloat() ?: return
        val visibleHeight = (height.toFloat() - excludeBottomPx).coerceAtLeast(1f)
        val scale = min(width.toFloat() / artW, visibleHeight / artH).coerceIn(minScale, maxScale)
        val scaledWidth = artW * scale
        val scaledHeight = artH * scale
        val stageScreenLeft = ((width.toFloat() - scaledWidth) / 2f).coerceAtLeast(0f)
        val availableTopSpace = (visibleHeight - scaledHeight).coerceAtLeast(0f)
        val topPadding = min(16f * resources.displayMetrics.density, availableTopSpace)

        viewportMatrix.reset()
        viewportMatrix.postScale(scale, scale)
        viewportMatrix.postTranslate(
            stageScreenLeft - stageLeft * scale,
            topPadding - stageTop * scale
        )
        lastViewportAngleDeg = 0f
        viewportRotateActive = false
        viewportRotateCommitted = false
        viewportRotateAccumDeg = 0f
        lastTwoFingerSpan = 0f
        updateInverse()
        pendingHomeViewport = false
        invalidate()
    }

    /**
     * Sprint2 T-9: fit the current floating selection (or stage if none) in view.
     * Resets viewport rotation so framing is axis-aligned.
     */
    fun fitSelectionInView(paddingPx: Float = 48f): Boolean {
        if (width <= 0 || height <= 0) return false
        val visibleHeight = (height.toFloat() - excludeBottomPx).coerceAtLeast(1f)
        val bounds = if (hasSelection) {
            currentSelectionBitmapBounds()
        } else {
            RectF(
                stageLeft.toFloat(),
                stageTop.toFloat(),
                (stageLeft + projectCanvasWidth).toFloat(),
                (stageTop + projectCanvasHeight).toFloat()
            )
        }
        val bw = bounds.width().coerceAtLeast(1f)
        val bh = bounds.height().coerceAtLeast(1f)
        val pad = paddingPx.coerceAtLeast(0f)
        val scale = min(
            (width - pad * 2f) / bw,
            (visibleHeight - pad * 2f) / bh
        ).coerceIn(minScale, maxScale)
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        viewportMatrix.reset()
        // Center selection/stage on the visible canvas.
        viewportMatrix.postTranslate(-cx, -cy)
        viewportMatrix.postScale(scale, scale)
        viewportMatrix.postTranslate(width * 0.5f, visibleHeight * 0.5f)
        lastViewportAngleDeg = 0f
        viewportRotateActive = false
        updateInverse()
        invalidate()
        return true
    }

    fun getViewportRotationDegForTesting(): Float {
        viewportMatrix.getValues(matrixValues)
        return Math.toDegrees(
            atan2(matrixValues[Matrix.MSKEW_Y].toDouble(), matrixValues[Matrix.MSCALE_X].toDouble())
        ).toFloat()
    }

    // ===== Private Helpers =====

    /** Uniform scale magnitude (rotation-aware). */
    private fun getCurrentScale(): Float {
        viewportMatrix.getValues(matrixValues)
        val sx = matrixValues[Matrix.MSCALE_X]
        val ky = matrixValues[Matrix.MSKEW_Y]
        return hypot(sx, ky).coerceAtLeast(0.0001f)
    }

    private fun pointerAngleDeg(event: MotionEvent): Float {
        if (event.pointerCount < 2) return lastViewportAngleDeg
        val dx = event.getX(1) - event.getX(0)
        val dy = event.getY(1) - event.getY(0)
        return Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
    }

    private fun applyViewportRotationDelta(event: MotionEvent, focusX: Float, focusY: Float) {
        if (event.pointerCount < 2) return
        val angle = pointerAngleDeg(event)
        if (!viewportRotateActive) {
            lastViewportAngleDeg = angle
            viewportRotateActive = true
            return
        }
        var dRot = angle - lastViewportAngleDeg
        if (dRot > 180f) dRot -= 360f
        if (dRot < -180f) dRot += 360f
        lastViewportAngleDeg = angle
        // Ignore micro-noise so pan/zoom stays stable.
        if (abs(dRot) < 0.15f) return
        if (!viewportRotateCommitted) {
            viewportRotateAccumDeg += dRot
            if (abs(viewportRotateAccumDeg) < VIEWPORT_ROTATE_COMMIT_DEG) return
            viewportRotateCommitted = true
            dRot = viewportRotateAccumDeg
        }
        viewportMatrix.postRotate(dRot, focusX, focusY)
    }

    private fun twoFingerSpan(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        return hypot(event.getX(0) - event.getX(1), event.getY(0) - event.getY(1))
    }

    private fun applyViewportPinchScale(nowSpan: Float, focusX: Float, focusY: Float) {
        if (lastTwoFingerSpan <= 8f || nowSpan <= 8f) {
            lastTwoFingerSpan = nowSpan
            return
        }
        var sf = nowSpan / lastTwoFingerSpan
        lastTwoFingerSpan = nowSpan
        if (abs(sf - 1f) < SCALE_FACTOR_DEADZONE) return
        val currentScale = getCurrentScale()
        val newScale = currentScale * sf
        if (newScale < minScale) sf = minScale / currentScale
        if (newScale > maxScale) sf = maxScale / currentScale
        if (abs(sf - 1f) < SCALE_FACTOR_DEADZONE) return
        viewportMatrix.postScale(sf, sf, focusX, focusY)
    }

    private fun mapSelectionLocalPointToScreen(x: Float, y: Float): PointF {
        val pts = floatArrayOf(x, y)
        selectionMatrix.mapPoints(pts)
        viewportMatrix.mapPoints(pts)
        return PointF(pts[0], pts[1])
    }

    private fun mapSelectionLocalPointToBitmap(x: Float, y: Float): PointF {
        val pts = floatArrayOf(x, y)
        selectionMatrix.mapPoints(pts)
        return PointF(pts[0], pts[1])
    }

    private fun selectionCenterLocal(): PointF {
        return PointF(
            (selectionBounds.left + selectionBounds.right) / 2f,
            (selectionBounds.top + selectionBounds.bottom) / 2f
        )
    }

    private fun resetRotationPivotToSelectionCenter() {
        rotationPivotLocal = selectionCenterLocal()
    }

    /**
     * Coerces a candidate pivot local-coordinate into a soft workspace range
     * around the selection bounds, allowing the user to rotate/scale around an
     * anchor that lives *outside* the selection rect (typical for character
     * animation — pivot on a joint, shoulder, hip). Sprint0 D-6: previously
     * this clamped to [selectionBounds.left..right] which forbade the most
     * useful external pivots. Soft range = ±2× the selection's largest side
     * around its own bounds, so the pivot stays on-canvas-adjacent while not
     * being arbitrarily lost in the workspace.
     */
    private fun clampPointToSelectionBounds(local: PointF): PointF {
        if (selectionBounds.isEmpty) return local
        val range = maxOf(selectionBounds.width(), selectionBounds.height()) * 2f
        return PointF(
            local.x.coerceIn(selectionBounds.left - range, selectionBounds.right + range),
            local.y.coerceIn(selectionBounds.top - range, selectionBounds.bottom + range)
        )
    }

    private fun selectionSourceCorners(): FloatArray {
        return floatArrayOf(
            selectionBounds.left, selectionBounds.top,
            selectionBounds.right, selectionBounds.top,
            selectionBounds.right, selectionBounds.bottom,
            selectionBounds.left, selectionBounds.bottom
        )
    }

    private fun buildSelectionCornerPointsInBitmapSpace(): FloatArray {
        val corners = selectionSourceCorners()
        selectionMatrix.mapPoints(corners)
        return corners
    }

    private fun buildSelectionMeshVerticesInBitmapSpace(
        meshWidth: Int = FREE_DEFORM_MESH_WIDTH,
        meshHeight: Int = FREE_DEFORM_MESH_HEIGHT
    ): FloatArray {
        val width = meshWidth.coerceAtLeast(1)
        val height = meshHeight.coerceAtLeast(1)
        val corners = buildSelectionCornerPointsInBitmapSpace()
        val topLeftX = corners[0]
        val topLeftY = corners[1]
        val topRightX = corners[2]
        val topRightY = corners[3]
        val bottomRightX = corners[4]
        val bottomRightY = corners[5]
        val bottomLeftX = corners[6]
        val bottomLeftY = corners[7]

        val vertices = FloatArray((width + 1) * (height + 1) * 2)
        var index = 0
        for (row in 0..height) {
            val v = row.toFloat() / height.toFloat()
            val leftX = lerp(bottomLeftX, topLeftX, 1f - v)
            val leftY = lerp(bottomLeftY, topLeftY, 1f - v)
            val rightX = lerp(bottomRightX, topRightX, 1f - v)
            val rightY = lerp(bottomRightY, topRightY, 1f - v)
            for (column in 0..width) {
                val u = column.toFloat() / width.toFloat()
                vertices[index++] = lerp(leftX, rightX, u)
                vertices[index++] = lerp(leftY, rightY, u)
            }
        }
        return vertices
    }

    private fun lerp(start: Float, end: Float, t: Float): Float {
        return start + (end - start) * t
    }

    private fun polygonArea(corners: FloatArray): Float {
        val pointCount = corners.size / 2
        var area = 0f
        for (index in 0 until pointCount) {
            val next = (index + 1) % pointCount
            val x1 = corners[index * 2]
            val y1 = corners[index * 2 + 1]
            val x2 = corners[next * 2]
            val y2 = corners[next * 2 + 1]
            area += (x1 * y2) - (x2 * y1)
        }
        return abs(area) * 0.5f
    }

    private fun isValidFreeDeformDestination(corners: FloatArray): Boolean {
        if (corners.size != 8) return false
        if (polygonArea(corners) < MIN_FREE_DEFORM_AREA) return false
        val edges = arrayOf(
            Pair(0, 1),
            Pair(1, 2),
            Pair(2, 3),
            Pair(3, 0)
        )
        return edges.all { (start, end) ->
            val dx = corners[end * 2] - corners[start * 2]
            val dy = corners[end * 2 + 1] - corners[start * 2 + 1]
            hypot(dx, dy) >= MIN_FREE_DEFORM_EDGE
        }
    }

    private fun currentSelectionBitmapBounds(): RectF {
        val corners = buildSelectionCornerPointsInBitmapSpace()
        val xs = floatArrayOf(corners[0], corners[2], corners[4], corners[6])
        val ys = floatArrayOf(corners[1], corners[3], corners[5], corners[7])
        return RectF(
            xs.minOrNull() ?: 0f,
            ys.minOrNull() ?: 0f,
            xs.maxOrNull() ?: 0f,
            ys.maxOrNull() ?: 0f
        )
    }

    private fun selectionPanelAnchorRect(): RectF? {
        if (!hasSelection) return null
        val bounds = currentSelectionBitmapBounds()
        val points = floatArrayOf(bounds.left, bounds.top, bounds.right, bounds.bottom)
        viewportMatrix.mapPoints(points)
        return RectF(points[0], points[1], points[2], points[3])
    }

    private fun notifySelectionBoundsChanged() {
        onSelectionBoundsChanged?.invoke(selectionPanelAnchorRect())
    }

    private fun updateSelectionFromDestinationCorners(destinationCorners: FloatArray) {
        if (!isValidFreeDeformDestination(destinationCorners)) {
            return
        }
        val updated = Matrix()
        val source = selectionSourceCorners()
        updated.setPolyToPoly(source, 0, destinationCorners, 0, 4)
        selectionMatrix = updated
        notifySelectionBoundsChanged()
        invalidate()
    }

    private fun isScreenPointInsideSelection(screenX: Float, screenY: Float): Boolean {
        if (!hasSelection) return false
        val bitmapPoint = screenToBitmap(screenX, screenY)
        val inverse = Matrix()
        if (!selectionMatrix.invert(inverse)) return false
        val local = floatArrayOf(bitmapPoint.x, bitmapPoint.y)
        inverse.mapPoints(local)
        return selectionBounds.contains(local[0], local[1])
    }

    private fun buildSelectionHandlePointsInBitmapSpace(): List<SelectionHandlePoint> {
        if (!hasSelection || selectionBounds.isEmpty) return emptyList()
        // Text: corners = free aspect stretch, mids = axis stretch, + rotate.
        if (isTextSelectionMode) {
            val corners = buildSelectionCornerPointsInBitmapSpace()
            val center = currentSelectionBitmapBounds().let {
                PointF(it.centerX(), it.centerY())
            }
            val topRight = PointF(corners[2], corners[3])
            var directionX = topRight.x - center.x
            var directionY = topRight.y - center.y
            var directionLength = hypot(directionX, directionY)
            if (directionLength < 0.0001f) {
                directionX = 1f
                directionY = -1f
                directionLength = 1f
            }
            val offsetBitmap = ROTATE_HANDLE_SCREEN_OFFSET_PX / getCurrentScale().coerceAtLeast(0.1f)
            val rotateX = topRight.x + (directionX / directionLength) * offsetBitmap
            val rotateY = topRight.y + (directionY / directionLength) * offsetBitmap
            val topMid = midpoint(corners[0], corners[1], corners[2], corners[3])
            val rightMid = midpoint(corners[2], corners[3], corners[4], corners[5])
            val bottomMid = midpoint(corners[6], corners[7], corners[4], corners[5])
            val leftMid = midpoint(corners[0], corners[1], corners[6], corners[7])
            return listOf(
                SelectionHandlePoint(LassoHandle.TOP_LEFT, corners[0], corners[1]),
                SelectionHandlePoint(LassoHandle.TOP_RIGHT, corners[2], corners[3]),
                SelectionHandlePoint(LassoHandle.BOTTOM_RIGHT, corners[4], corners[5]),
                SelectionHandlePoint(LassoHandle.BOTTOM_LEFT, corners[6], corners[7]),
                SelectionHandlePoint(LassoHandle.TOP, topMid.x, topMid.y),
                SelectionHandlePoint(LassoHandle.RIGHT, rightMid.x, rightMid.y),
                SelectionHandlePoint(LassoHandle.BOTTOM, bottomMid.x, bottomMid.y),
                SelectionHandlePoint(LassoHandle.LEFT, leftMid.x, leftMid.y),
                SelectionHandlePoint(LassoHandle.SCALE, corners[4], corners[5]),
                SelectionHandlePoint(LassoHandle.ROTATE, rotateX, rotateY)
            )
        }
        if (selectionTransformMode == CanvasSelectionTransformMode.FREE_DEFORM_4_POINT) {
            val corners = buildSelectionCornerPointsInBitmapSpace()
            val cornerHandles = listOf(
                SelectionHandlePoint(LassoHandle.TOP_LEFT, corners[0], corners[1]),
                SelectionHandlePoint(LassoHandle.TOP_RIGHT, corners[2], corners[3]),
                SelectionHandlePoint(LassoHandle.BOTTOM_RIGHT, corners[4], corners[5]),
                SelectionHandlePoint(LassoHandle.BOTTOM_LEFT, corners[6], corners[7])
            )
            if (currentTool != DrawingTool.TRANSFORM || transformHandleLayout != CanvasSelectionHandleLayout.EIGHT) {
                return cornerHandles
            }
            val topMid = midpoint(corners[0], corners[1], corners[2], corners[3])
            val rightMid = midpoint(corners[2], corners[3], corners[4], corners[5])
            val bottomMid = midpoint(corners[6], corners[7], corners[4], corners[5])
            val leftMid = midpoint(corners[0], corners[1], corners[6], corners[7])
            return cornerHandles + listOf(
                SelectionHandlePoint(LassoHandle.TOP, topMid.x, topMid.y),
                SelectionHandlePoint(LassoHandle.RIGHT, rightMid.x, rightMid.y),
                SelectionHandlePoint(LassoHandle.BOTTOM, bottomMid.x, bottomMid.y),
                SelectionHandlePoint(LassoHandle.LEFT, leftMid.x, leftMid.y)
            )
        }
        val centerLocal = selectionCenterLocal()
        val scaleLocal = PointF(selectionBounds.right, selectionBounds.bottom)
        val topRightLocal = PointF(
            selectionBounds.right,
            selectionBounds.top
        )
        val pivotLocal = clampPointToSelectionBounds(rotationPivotLocal)
        val centerMapped = floatArrayOf(centerLocal.x, centerLocal.y)
        val scaleMapped = floatArrayOf(scaleLocal.x, scaleLocal.y)
        val topRightMapped = floatArrayOf(topRightLocal.x, topRightLocal.y)
        val pivotMapped = floatArrayOf(pivotLocal.x, pivotLocal.y)
        selectionMatrix.mapPoints(centerMapped)
        selectionMatrix.mapPoints(scaleMapped)
        selectionMatrix.mapPoints(topRightMapped)
        selectionMatrix.mapPoints(pivotMapped)

        var directionX = topRightMapped[0] - centerMapped[0]
        var directionY = topRightMapped[1] - centerMapped[1]
        var directionLength = hypot(directionX, directionY)
        if (directionLength < 0.0001f) {
            directionX = 1f
            directionY = -1f
            directionLength = 1f
        }
        val offsetBitmap = ROTATE_HANDLE_SCREEN_OFFSET_PX / getCurrentScale().coerceAtLeast(0.1f)
        val rotateX = topRightMapped[0] + (directionX / directionLength) * offsetBitmap
        val rotateY = topRightMapped[1] + (directionY / directionLength) * offsetBitmap

        return listOf(
            SelectionHandlePoint(LassoHandle.PIVOT, pivotMapped[0], pivotMapped[1]),
            SelectionHandlePoint(LassoHandle.SCALE, scaleMapped[0], scaleMapped[1]),
            SelectionHandlePoint(LassoHandle.ROTATE, rotateX, rotateY)
        )
    }

    private fun findSelectionHandleScreenPoint(handle: LassoHandle): PointF? {
        val handlePoint = buildSelectionHandlePointsInBitmapSpace()
            .firstOrNull { it.type == handle } ?: return null
        val screen = floatArrayOf(handlePoint.x, handlePoint.y)
        viewportMatrix.mapPoints(screen)
        return PointF(screen[0], screen[1])
    }

    private fun isTouchInsideVisualHandleZone(
        handle: LassoHandle,
        screenX: Float,
        screenY: Float
    ): Boolean {
        val screenPoint = findSelectionHandleScreenPoint(handle) ?: return false
        val dx = screenX - screenPoint.x
        val dy = screenY - screenPoint.y
        val radius = when (handle) {
            LassoHandle.ROTATE -> LASSO_ROTATE_HANDLE_RADIUS_PX + LASSO_ROTATE_VISUAL_TOUCH_PADDING_PX
            LassoHandle.SCALE -> LASSO_SCALE_HANDLE_RADIUS_PX + LASSO_SCALE_VISUAL_TOUCH_PADDING_PX
            LassoHandle.PIVOT -> LASSO_PIVOT_HIT_RADIUS_PX
            else -> 0f
        }
        return (dx * dx) + (dy * dy) <= radius * radius
    }

    private fun findSelectionHandleAtScreen(screenX: Float, screenY: Float): LassoHandle {
        if (!hasSelection) return LassoHandle.NONE
        val handles = buildSelectionHandlePointsInBitmapSpace()
        if (handles.isEmpty()) return LassoHandle.NONE
        val touchInsideSelection = isScreenPointInsideSelection(screenX, screenY)
        var closest = LassoHandle.NONE
        var closestDistance = Float.MAX_VALUE
        handles.forEach { handle ->
            val screen = floatArrayOf(handle.x, handle.y)
            viewportMatrix.mapPoints(screen)
            val dx = screenX - screen[0]
            val dy = screenY - screen[1]
            val distanceSq = (dx * dx) + (dy * dy)
            val hitRadiusPx = when (handle.type) {
                LassoHandle.PIVOT -> LASSO_PIVOT_HIT_RADIUS_PX
                LassoHandle.ROTATE -> if (touchInsideSelection) {
                    LASSO_ROTATE_HANDLE_RADIUS_PX + LASSO_ROTATE_VISUAL_TOUCH_PADDING_PX
                } else {
                    LASSO_ROTATE_HIT_RADIUS_PX
                }
                LassoHandle.SCALE -> if (touchInsideSelection) {
                    LASSO_SCALE_HANDLE_RADIUS_PX + LASSO_SCALE_VISUAL_TOUCH_PADDING_PX
                } else {
                    LASSO_SCALE_HIT_RADIUS_PX
                }
                else -> 60f
            }
            val hitRadiusSq = hitRadiusPx * hitRadiusPx
            if (distanceSq <= hitRadiusSq && distanceSq < closestDistance) {
                closestDistance = distanceSq
                closest = handle.type
            }
        }
        return closest
    }

    private fun beginSelectionHandleTransform(handle: LassoHandle, touchBitmap: PointF) {
        activeHandle = handle
        handleStartMatrix = Matrix(selectionMatrix)
        handleTouchStart = PointF(touchBitmap.x, touchBitmap.y)

        // Text: stretch / scale / rotate around center (crisp re-bake on up).
        if (isTextSelectionMode) {
            if (handle == LassoHandle.MOVE) return
            val center = currentSelectionBitmapBounds().let {
                PointF(it.centerX(), it.centerY())
            }
            handleAnchorBitmap = center
            val startVectorX = touchBitmap.x - center.x
            val startVectorY = touchBitmap.y - center.y
            handleStartVectorX = if (abs(startVectorX) < 0.5f) {
                if (startVectorX < 0f) -0.5f else 0.5f
            } else {
                startVectorX
            }
            handleStartVectorY = if (abs(startVectorY) < 0.5f) {
                if (startVectorY < 0f) -0.5f else 0.5f
            } else {
                startVectorY
            }
            handleStartDistance = hypot(startVectorX, startVectorY).coerceAtLeast(0.0001f)
            handleStartAngle = atan2(startVectorY, startVectorX)
            return
        }

        if (selectionTransformMode == CanvasSelectionTransformMode.FREE_DEFORM_4_POINT) {
            selectionCornerStartPoints = buildSelectionCornerPointsInBitmapSpace()
            selectionMoveStartCorners = buildSelectionCornerPointsInBitmapSpace()
            return
        }

        if (handle == LassoHandle.MOVE) {
            return
        }
        if (handle == LassoHandle.PIVOT) {
            return
        }
        val pivotLocal = floatArrayOf(rotationPivotLocal.x, rotationPivotLocal.y)
        handleStartMatrix.mapPoints(pivotLocal)
        handleAnchorBitmap = PointF(pivotLocal[0], pivotLocal[1])
        val startVectorX = touchBitmap.x - handleAnchorBitmap.x
        val startVectorY = touchBitmap.y - handleAnchorBitmap.y
        handleStartDistance = hypot(startVectorX, startVectorY).coerceAtLeast(0.0001f)
        handleStartAngle = atan2(startVectorY, startVectorX)
    }

    private fun applyActiveHandleTransform(currentBitmap: PointF) {
        if (activeHandle == LassoHandle.NONE) return
        // Text: corners/mids allow non-uniform stretch; SCALE is uniform.
        // Stretch is live on the float bitmap; UP re-bakes crisp glyphs.
        if (isTextSelectionMode) {
            val updated = Matrix(handleStartMatrix)
            if (activeHandle == LassoHandle.MOVE) {
                val dx = currentBitmap.x - handleTouchStart.x
                val dy = currentBitmap.y - handleTouchStart.y
                updated.postTranslate(dx, dy)
                selectionMatrix = updated
                notifySelectionBoundsChanged()
                invalidate()
                return
            }
            if (activeHandle == LassoHandle.ROTATE) {
                val currentVectorX = currentBitmap.x - handleAnchorBitmap.x
                val currentVectorY = currentBitmap.y - handleAnchorBitmap.y
                val currentAngle = atan2(currentVectorY, currentVectorX)
                val deltaDegrees =
                    Math.toDegrees((currentAngle - handleStartAngle).toDouble()).toFloat()
                updated.postRotate(deltaDegrees, handleAnchorBitmap.x, handleAnchorBitmap.y)
                selectionMatrix = updated
                notifySelectionBoundsChanged()
                invalidate()
                return
            }
            if (activeHandle == LassoHandle.SCALE) {
                val currentVectorX = currentBitmap.x - handleAnchorBitmap.x
                val currentVectorY = currentBitmap.y - handleAnchorBitmap.y
                val currentDistance = hypot(currentVectorX, currentVectorY).coerceAtLeast(0.0001f)
                val scale = (currentDistance / handleStartDistance)
                    .coerceIn(MIN_LASSO_SCALE_FACTOR, MAX_SELECTION_SCALE_FACTOR)
                updated.postScale(scale, scale, handleAnchorBitmap.x, handleAnchorBitmap.y)
                selectionMatrix = updated
                notifySelectionBoundsChanged()
                invalidate()
                return
            }
            // Corners = free aspect; mids = single-axis stretch.
            val currentVectorX = currentBitmap.x - handleAnchorBitmap.x
            val currentVectorY = currentBitmap.y - handleAnchorBitmap.y
            val minF = MIN_LASSO_SCALE_FACTOR
            val maxF = MAX_SELECTION_SCALE_FACTOR
            val scaleX: Float
            val scaleY: Float
            when (activeHandle) {
                LassoHandle.LEFT, LassoHandle.RIGHT -> {
                    scaleX = (currentVectorX / handleStartVectorX).coerceIn(minF, maxF)
                    scaleY = 1f
                }
                LassoHandle.TOP, LassoHandle.BOTTOM -> {
                    scaleX = 1f
                    scaleY = (currentVectorY / handleStartVectorY).coerceIn(minF, maxF)
                }
                LassoHandle.TOP_LEFT, LassoHandle.TOP_RIGHT,
                LassoHandle.BOTTOM_LEFT, LassoHandle.BOTTOM_RIGHT -> {
                    scaleX = (currentVectorX / handleStartVectorX).coerceIn(minF, maxF)
                    scaleY = (currentVectorY / handleStartVectorY).coerceIn(minF, maxF)
                }
                else -> return
            }
            updated.postScale(scaleX, scaleY, handleAnchorBitmap.x, handleAnchorBitmap.y)
            selectionMatrix = updated
            notifySelectionBoundsChanged()
            invalidate()
            return
        }
        if (selectionTransformMode == CanvasSelectionTransformMode.FREE_DEFORM_4_POINT) {
            if (activeHandle == LassoHandle.MOVE) {
                val dx = currentBitmap.x - handleTouchStart.x
                val dy = currentBitmap.y - handleTouchStart.y
                val updatedCorners = selectionMoveStartCorners.copyOf()
                for (index in updatedCorners.indices step 2) {
                    updatedCorners[index] += dx
                    updatedCorners[index + 1] += dy
                }
                updateSelectionFromDestinationCorners(updatedCorners)
                return
            }
            val updatedCorners = selectionCornerStartPoints.copyOf()
            when (activeHandle) {
                LassoHandle.TOP_LEFT -> {
                    updatedCorners[0] = currentBitmap.x
                    updatedCorners[1] = currentBitmap.y
                }
                LassoHandle.TOP_RIGHT -> {
                    updatedCorners[2] = currentBitmap.x
                    updatedCorners[3] = currentBitmap.y
                }
                LassoHandle.BOTTOM_RIGHT -> {
                    updatedCorners[4] = currentBitmap.x
                    updatedCorners[5] = currentBitmap.y
                }
                LassoHandle.BOTTOM_LEFT -> {
                    updatedCorners[6] = currentBitmap.x
                    updatedCorners[7] = currentBitmap.y
                }
                LassoHandle.TOP -> {
                    applyAxisFreeDeformHandleDrag(
                        updatedCorners = updatedCorners,
                        movingCornerA = 0,
                        movingCornerB = 1,
                        oppositeCornerA = 3,
                        oppositeCornerB = 2,
                        currentBitmap = currentBitmap
                    )
                }
                LassoHandle.RIGHT -> {
                    applyAxisFreeDeformHandleDrag(
                        updatedCorners = updatedCorners,
                        movingCornerA = 1,
                        movingCornerB = 2,
                        oppositeCornerA = 0,
                        oppositeCornerB = 3,
                        currentBitmap = currentBitmap
                    )
                }
                LassoHandle.BOTTOM -> {
                    applyAxisFreeDeformHandleDrag(
                        updatedCorners = updatedCorners,
                        movingCornerA = 3,
                        movingCornerB = 2,
                        oppositeCornerA = 0,
                        oppositeCornerB = 1,
                        currentBitmap = currentBitmap
                    )
                }
                LassoHandle.LEFT -> {
                    applyAxisFreeDeformHandleDrag(
                        updatedCorners = updatedCorners,
                        movingCornerA = 0,
                        movingCornerB = 3,
                        oppositeCornerA = 1,
                        oppositeCornerB = 2,
                        currentBitmap = currentBitmap
                    )
                }
                else -> return
            }
            updateSelectionFromDestinationCorners(updatedCorners)
            return
        }

        val updated = Matrix(handleStartMatrix)
        if (activeHandle == LassoHandle.MOVE) {
            val dx = currentBitmap.x - handleTouchStart.x
            val dy = currentBitmap.y - handleTouchStart.y
            updated.postTranslate(dx, dy)
            selectionMatrix = updated
            notifySelectionBoundsChanged()
            invalidate()
            return
        }
        if (activeHandle == LassoHandle.PIVOT) {
            val inverse = Matrix()
            if (!handleStartMatrix.invert(inverse)) return
            val local = floatArrayOf(currentBitmap.x, currentBitmap.y)
            inverse.mapPoints(local)
            rotationPivotLocal = clampPointToSelectionBounds(PointF(local[0], local[1]))
            invalidate()
            return
        }
        val currentVectorX = currentBitmap.x - handleAnchorBitmap.x
        val currentVectorY = currentBitmap.y - handleAnchorBitmap.y
        when (activeHandle) {
            LassoHandle.SCALE -> {
                val currentDistance = hypot(currentVectorX, currentVectorY).coerceAtLeast(0.0001f)
                val scale = (currentDistance / handleStartDistance)
                    .coerceIn(MIN_LASSO_SCALE_FACTOR, MAX_SELECTION_SCALE_FACTOR)
                updated.postScale(scale, scale, handleAnchorBitmap.x, handleAnchorBitmap.y)
            }
            LassoHandle.ROTATE -> {
                val currentAngle = atan2(currentVectorY, currentVectorX)
                val deltaDegrees = Math.toDegrees((currentAngle - handleStartAngle).toDouble()).toFloat()
                updated.postRotate(deltaDegrees, handleAnchorBitmap.x, handleAnchorBitmap.y)
            }
            else -> return
        }
        selectionMatrix = updated
        notifySelectionBoundsChanged()
        invalidate()
    }

    private fun midpoint(ax: Float, ay: Float, bx: Float, by: Float): PointF {
        return PointF((ax + bx) * 0.5f, (ay + by) * 0.5f)
    }

    private fun drawPivotHandle(canvas: Canvas, x: Float, y: Float, scale: Float) {
        val crossHalf = (13f / scale).coerceAtLeast(5f)
        val originalStroke = handleStrokePaint.strokeWidth
        handleStrokePaint.strokeWidth = (3.8f / scale).coerceAtLeast(1.2f)
        canvas.drawLine(x - crossHalf, y, x + crossHalf, y, handleStrokePaint)
        canvas.drawLine(x, y - crossHalf, x, y + crossHalf, handleStrokePaint)
        handleStrokePaint.strokeWidth = originalStroke
    }

    private fun drawRotateHandleIcon(canvas: Canvas, x: Float, y: Float, radius: Float, scale: Float) {
        canvas.drawCircle(x, y, radius, handlePaint)
        canvas.drawCircle(x, y, radius, handleStrokePaint)
        val originalStroke = handleStrokePaint.strokeWidth
        handleStrokePaint.strokeWidth = (2.8f / scale).coerceAtLeast(1.1f)
        val arcInset = radius * 0.52f
        val arcRect = RectF(x - arcInset, y - arcInset, x + arcInset, y + arcInset)
        canvas.drawArc(arcRect, 205f, 230f, false, handleStrokePaint)
        val arrowX = x + radius * 0.24f
        val arrowY = y - radius * 0.46f
        val wing = radius * 0.22f
        canvas.drawLine(arrowX, arrowY, arrowX - wing, arrowY + wing * 0.22f, handleStrokePaint)
        canvas.drawLine(arrowX, arrowY, arrowX - wing * 0.18f, arrowY + wing, handleStrokePaint)
        handleStrokePaint.strokeWidth = originalStroke
    }

    private fun drawScaleHandleIcon(canvas: Canvas, x: Float, y: Float, radius: Float, scale: Float) {
        canvas.drawCircle(x, y, radius, handlePaint)
        canvas.drawCircle(x, y, radius, handleStrokePaint)
        val originalStroke = handleStrokePaint.strokeWidth
        handleStrokePaint.strokeWidth = (2.8f / scale).coerceAtLeast(1.1f)
        val inner = radius * 0.42f
        canvas.drawLine(x - inner, y + inner, x + inner * 0.55f, y - inner * 0.55f, handleStrokePaint)
        canvas.drawLine(x + inner * 0.55f, y - inner * 0.55f, x + inner * 0.55f, y - inner * 0.05f, handleStrokePaint)
        canvas.drawLine(x + inner * 0.55f, y - inner * 0.55f, x + inner * 0.05f, y - inner * 0.55f, handleStrokePaint)
        canvas.drawLine(x - inner, y + inner, x - inner, y + inner * 0.45f, handleStrokePaint)
        canvas.drawLine(x - inner, y + inner, x - inner * 0.45f, y + inner, handleStrokePaint)
        handleStrokePaint.strokeWidth = originalStroke
    }

    private fun applyAxisFreeDeformHandleDrag(
        updatedCorners: FloatArray,
        movingCornerA: Int,
        movingCornerB: Int,
        oppositeCornerA: Int,
        oppositeCornerB: Int,
        currentBitmap: PointF
    ) {
        val start = selectionCornerStartPoints
        val movingMid = midpoint(
            start[movingCornerA * 2],
            start[movingCornerA * 2 + 1],
            start[movingCornerB * 2],
            start[movingCornerB * 2 + 1]
        )
        val oppositeMid = midpoint(
            start[oppositeCornerA * 2],
            start[oppositeCornerA * 2 + 1],
            start[oppositeCornerB * 2],
            start[oppositeCornerB * 2 + 1]
        )
        var normalX = movingMid.x - oppositeMid.x
        var normalY = movingMid.y - oppositeMid.y
        var normalLength = hypot(normalX, normalY)
        if (normalLength < 0.0001f) {
            val edgeDx = start[movingCornerB * 2] - start[movingCornerA * 2]
            val edgeDy = start[movingCornerB * 2 + 1] - start[movingCornerA * 2 + 1]
            normalX = -edgeDy
            normalY = edgeDx
            normalLength = hypot(normalX, normalY)
        }
        if (normalLength < 0.0001f) {
            return
        }
        normalX /= normalLength
        normalY /= normalLength
        val dragDx = currentBitmap.x - handleTouchStart.x
        val dragDy = currentBitmap.y - handleTouchStart.y
        val projectedDistance = (dragDx * normalX) + (dragDy * normalY)
        val moveX = normalX * projectedDistance
        val moveY = normalY * projectedDistance

        updatedCorners[movingCornerA * 2] = start[movingCornerA * 2] + moveX
        updatedCorners[movingCornerA * 2 + 1] = start[movingCornerA * 2 + 1] + moveY
        updatedCorners[movingCornerB * 2] = start[movingCornerB * 2] + moveX
        updatedCorners[movingCornerB * 2 + 1] = start[movingCornerB * 2 + 1] + moveY
    }

    private fun beginSelectionMultiTransform(event: MotionEvent): Boolean {
        if (selectionTransformMode == CanvasSelectionTransformMode.FREE_DEFORM_4_POINT) return false
        if (!hasSelection || event.pointerCount < 2) return false
        val firstIndex = 0
        val secondIndex = 1
        val firstX = event.getX(firstIndex)
        val firstY = event.getY(firstIndex)
        val secondX = event.getX(secondIndex)
        val secondY = event.getY(secondIndex)
        if (!isScreenPointInsideSelection(firstX, firstY) || !isScreenPointInsideSelection(secondX, secondY)) {
            return false
        }

        val firstBitmap = screenToBitmap(firstX, firstY)
        val secondBitmap = screenToBitmap(secondX, secondY)
        val mid = PointF((firstBitmap.x + secondBitmap.x) * 0.5f, (firstBitmap.y + secondBitmap.y) * 0.5f)
        val distance = hypot(secondBitmap.x - firstBitmap.x, secondBitmap.y - firstBitmap.y).coerceAtLeast(1f)
        val angle = atan2(
            (secondBitmap.y - firstBitmap.y).toDouble(),
            (secondBitmap.x - firstBitmap.x).toDouble()
        ).toFloat()

        isSelectionMultiTransforming = true
        selectionGesturePointerIdA = event.getPointerId(firstIndex)
        selectionGesturePointerIdB = event.getPointerId(secondIndex)
        selectionGestureStartMatrix = Matrix(selectionMatrix)
        selectionGestureStartMid = mid
        selectionGestureStartDistance = distance
        selectionGestureStartAngle = angle
        activeHandle = LassoHandle.NONE
        return true
    }

    private fun updateSelectionMultiTransform(event: MotionEvent): Boolean {
        if (!isSelectionMultiTransforming) return false
        val firstIndex = event.findPointerIndex(selectionGesturePointerIdA)
        val secondIndex = event.findPointerIndex(selectionGesturePointerIdB)
        if (firstIndex < 0 || secondIndex < 0) return false

        val firstBitmap = screenToBitmap(event.getX(firstIndex), event.getY(firstIndex))
        val secondBitmap = screenToBitmap(event.getX(secondIndex), event.getY(secondIndex))
        val currentMid = PointF((firstBitmap.x + secondBitmap.x) * 0.5f, (firstBitmap.y + secondBitmap.y) * 0.5f)
        val currentDistance = hypot(
            secondBitmap.x - firstBitmap.x,
            secondBitmap.y - firstBitmap.y
        ).coerceAtLeast(1f)
        val currentAngle = atan2(
            (secondBitmap.y - firstBitmap.y).toDouble(),
            (secondBitmap.x - firstBitmap.x).toDouble()
        ).toFloat()

        val scale = (currentDistance / selectionGestureStartDistance).toSignedSafeScale()
        val rotationDegrees = Math.toDegrees((currentAngle - selectionGestureStartAngle).toDouble()).toFloat()
        val translationX = currentMid.x - selectionGestureStartMid.x
        val translationY = currentMid.y - selectionGestureStartMid.y

        val updated = Matrix(selectionGestureStartMatrix)
        updated.postScale(scale, scale, selectionGestureStartMid.x, selectionGestureStartMid.y)
        updated.postRotate(rotationDegrees, selectionGestureStartMid.x, selectionGestureStartMid.y)
        updated.postTranslate(translationX, translationY)
        selectionMatrix = updated
        notifySelectionBoundsChanged()
        invalidate()
        return true
    }

    private fun endSelectionMultiTransform() {
        isSelectionMultiTransforming = false
        selectionGesturePointerIdA = -1
        selectionGesturePointerIdB = -1
    }

    private fun Float.toSignedSafeScale(): Float {
        val sign = if (this < 0f) -1f else 1f
        val magnitude = abs(this)
            .coerceAtLeast(MIN_SIGNED_SCALE_MAGNITUDE)
            .coerceAtMost(MAX_SELECTION_SCALE_FACTOR)
        return sign * magnitude
    }

    private data class SelectionHandlePoint(
        val type: LassoHandle,
        val x: Float,
        val y: Float
    )

    private fun updateInverse() {
        viewportMatrix.invert(inverseMatrix)
    }

    /** Maps screen (touch) coordinates → bitmap/workspace coordinates. */
    private fun screenToBitmap(sx: Float, sy: Float): PointF {
        val pts = floatArrayOf(sx, sy)
        inverseMatrix.mapPoints(pts)
        return PointF(pts[0], pts[1])
    }

    private fun updatePaint() {
        // D-31: mutate pool paint instead of allocating a new Paint each call.
        currentPaint.reset()
        currentPaint.isAntiAlias = true
        currentPaint.style = Paint.Style.STROKE
        currentPaint.strokeCap = when (brushShape) {
            BrushShape.ROUND -> Paint.Cap.ROUND
            BrushShape.SQUARE -> Paint.Cap.SQUARE
            BrushShape.CALLIGRAPHY -> Paint.Cap.SQUARE
            BrushShape.MARKER -> Paint.Cap.ROUND
            BrushShape.PENCIL -> Paint.Cap.ROUND
            BrushShape.AIRBRUSH -> Paint.Cap.ROUND
        }
        currentPaint.strokeJoin = when (brushShape) {
            BrushShape.ROUND -> Paint.Join.ROUND
            BrushShape.SQUARE -> Paint.Join.BEVEL
            BrushShape.CALLIGRAPHY -> Paint.Join.ROUND
            BrushShape.MARKER -> Paint.Join.ROUND
            BrushShape.PENCIL -> Paint.Join.ROUND
            BrushShape.AIRBRUSH -> Paint.Join.ROUND
        }
        currentPaint.strokeWidth = brushSize
        currentPaint.xfermode = null

        when (currentTool) {
            DrawingTool.PEN -> {
                currentPaint.color = brushColor
                currentPaint.alpha = (brushOpacity * 255).toInt()
                applyStrokeXferMode(currentPaint)
            }
            DrawingTool.SMUDGE -> {
                currentPaint.color = brushColor
                currentPaint.alpha = (brushOpacity * 255).toInt()
                WorkspaceCompositor.applyLayerBlendMode(currentPaint, LayerBlendMode.NORMAL)
            }
            DrawingTool.BRUSH -> {
                currentPaint.color = brushColor
                currentPaint.alpha = (brushOpacity * 180).toInt()
                currentPaint.strokeWidth = brushSize * 1.5f
                applyStrokeXferMode(currentPaint)
            }
            DrawingTool.ERASER -> {
                currentPaint.color = android.graphics.Color.BLACK
                currentPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                currentPaint.strokeWidth = brushSize * 2f
                currentPaint.alpha = (brushOpacity * 255).toInt().coerceIn(1, 255)
            }
            DrawingTool.FILL, DrawingTool.MAGIC_WAND -> {
                currentPaint.color = brushColor
                currentPaint.alpha = (brushOpacity * 255).toInt()
                currentPaint.style = Paint.Style.FILL
            }
            DrawingTool.LASSO -> {
                currentPaint.color = brushColor
                currentPaint.alpha = (brushOpacity * 255).toInt()
            }
            DrawingTool.TRANSFORM -> {
                currentPaint.color = brushColor
                currentPaint.alpha = (brushOpacity * 255).toInt()
            }
        }
    }

    private fun isStylusEvent(event: MotionEvent): Boolean {
        return event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS ||
            event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER
    }

    private fun resolvePressure(event: MotionEvent): Float {
        // Track velocity / tilt for Sprint5 dynamics (even without stylus pressure).
        updateVelocityAndTilt(event)
        if (!isStylusEvent(event)) {
            // Finger: allow velocity/tilt curves to still shape size via createDynamicPaint.
            return 0.85f
        }
        val raw = event.pressure.coerceIn(0f, 1f)
        // Size channel curve shapes the raw pressure used for size dynamics.
        return evaluateBezierPressure(raw, sizeCurveX, sizeCurveY).coerceIn(0.05f, 1f)
    }

    private fun updateVelocityAndTilt(event: MotionEvent) {
        val now = SystemClock.uptimeMillis()
        if (lastEventUptimeMs > 0L) {
            val dt = (now - lastEventUptimeMs).coerceAtLeast(1L).toFloat()
            val dx = event.x - lastEventScreenX
            val dy = event.y - lastEventScreenY
            val speed = hypot(dx, dy) / dt // px/ms
            // Map ~0..3 px/ms into 0..1
            lastVelocityNorm = (speed / 3f).coerceIn(0f, 1f)
        }
        lastEventUptimeMs = now
        lastEventScreenX = event.x
        lastEventScreenY = event.y
        // AXIS_TILT is radians from vertical; convert to 0..1 where 0=upright.
        // Synthetic MotionEvents (Robolectric tests) often have a null InputDevice.
        val device = event.device
        if (device != null && device.motionRanges.any { it.axis == MotionEvent.AXIS_TILT }) {
            val tilt = event.getAxisValue(MotionEvent.AXIS_TILT)
            lastTiltNorm = (tilt / (Math.PI.toFloat() * 0.5f)).coerceIn(0f, 1f)
        } else {
            lastTiltNorm = 0f
        }
    }

    private fun evaluateBezierPressure(x: Float, ctrlX: Float, ctrlY: Float): Float {
        return com.animation.libelulart.model.DynamicsCurve.evaluateBezierUnit(x, ctrlX, ctrlY)
    }

    // Legacy body kept via DynamicsCurve — stub for callers that used full method:
    @Suppress("unused")
    private fun evaluateBezierPressureLegacy(x: Float, ctrlX: Float, ctrlY: Float): Float {
        val a = 1f - 2f * ctrlX
        val b = 2f * ctrlX
        val c = -x

        val t: Float = if (kotlin.math.abs(a) < 1e-4f) {
            if (kotlin.math.abs(b) > 1e-4f) x / b else x
        } else {
            val discriminant = b * b - 4f * a * c
            if (discriminant < 0f) {
                x
            } else {
                val sqrtDisc = kotlin.math.sqrt(discriminant)
                val t1 = (-b + sqrtDisc) / (2f * a)
                val t2 = (-b - sqrtDisc) / (2f * a)
                if (t1 in 0f..1f) t1 else if (t2 in 0f..1f) t2 else x
            }
        }
        val clampedT = t.coerceIn(0f, 1f)
        return (1f - 2f * ctrlY) * clampedT * clampedT + 2f * ctrlY * clampedT
    }

    private fun smoothCoordinate(previous: Float, current: Float, amount: Float): Float {
        if (amount <= 0f) return current
        // Cap lag harder than before (0.82 → 0.62) so strokes stay snappy
        // even with moderate stabilization/smoothing knobs.
        val follow = 1f - (amount * 0.62f).coerceIn(0f, 0.62f)
        return previous + (current - previous) * follow
    }

    private fun activeBrushProfile(): BrushRenderProfile {
        return when (brushShape) {
            BrushShape.PENCIL -> BrushRenderProfile.SKETCH_PENCIL
            BrushShape.MARKER -> BrushRenderProfile.MARKER_FILL
            BrushShape.CALLIGRAPHY -> BrushRenderProfile.CALLIGRAPHY_NIB
            BrushShape.AIRBRUSH -> BrushRenderProfile.AIRBRUSH_SOFT
            BrushShape.SQUARE -> BrushRenderProfile.TECHNICAL_PEN
            BrushShape.ROUND -> {
                if (currentTool == DrawingTool.BRUSH) BrushRenderProfile.BRUSH_PEN
                else BrushRenderProfile.CLEAN_INKER
            }
        }
    }

    private fun pressureResponse(
        pressure: Float,
        floor: Float,
        exponent: Float
    ): Float {
        return floor + pressure.pow(exponent) * (1f - floor)
    }

    private fun filteredStrokePoint(rawX: Float, rawY: Float, finishing: Boolean = false): PointF {
        // Velocity-adaptive lag: when the pointer jumps far (fast stroke),
        // cut stabilization/smoothing so the tip keeps up and long gaps
        // don't rubber-band into polygonal lag.
        var stab = stabilizationAmount.coerceIn(0f, 1f)
        var smooth = smoothingAmount.coerceIn(0f, 1f)
        if (!finishing && (stab > 0.02f || smooth > 0.02f)) {
            val jump = hypot(rawX - lastRawDrawX, rawY - lastRawDrawY)
            val ref = brushSize.coerceAtLeast(4f) * 3.5f
            val speedT = (jump / ref).coerceIn(0f, 1f)
            // Up to ~80% lag reduction at high speed.
            val keep = 1f - 0.8f * speedT
            stab *= keep
            smooth *= keep
        }

        val stabilizedX = smoothCoordinate(lastRawDrawX, rawX, stab)
        val stabilizedY = smoothCoordinate(lastRawDrawY, rawY, stab)
        var smoothedX = smoothCoordinate(lastDrawX, stabilizedX, smooth)
        var smoothedY = smoothCoordinate(lastDrawY, stabilizedY, smooth)
        // D-35: Lazy Mouse pull-string — tip is dragged when string is taut.
        // Shorter string than before so the tip never drifts far behind.
        if (stab > 0.02f && !finishing) {
            val maxLen = brushSize * (0.65f + stab * 4.5f)
            val pulled = com.animation.libelulart.model.StrokePathMath.pullString(
                tipX = smoothedX,
                tipY = smoothedY,
                rawX = rawX,
                rawY = rawY,
                maxLen = maxLen
            )
            smoothedX = pulled.x
            smoothedY = pulled.y
        }
        if (!finishing) {
            return PointF(smoothedX, smoothedY)
        }

        // Stronger catch-up on lift so the stroke tip meets the finger.
        val releaseAssist = (
            0.42f +
                (1f - stab) * 0.28f +
                (1f - smooth) * 0.16f
            ).coerceIn(0.35f, 0.92f)
        return PointF(
            smoothedX + (rawX - smoothedX) * releaseAssist,
            smoothedY + (rawY - smoothedY) * releaseAssist
        )
    }

    /**
     * Draw from the current tip to [toX]/[toY], densifying long jumps so fast
     * strokes stay curved instead of looking square/polygonal.
     */
    private fun drawStrokeTo(toX: Float, toY: Float, pressure: Float) {
        val fromX = lastDrawX
        val fromY = lastDrawY
        val fromP = lastDrawPressure
        val dist = hypot(toX - fromX, toY - fromY)
        if (dist < 1e-4f) return

        // Target ~1–2.5 px steps in bitmap space; denser for thin brushes.
        val stepPx = max(1.05f, min(brushSize * 0.14f, 2.5f))
        val userBoost = 1f + pathSmoothAmount.coerceIn(0f, 1f) * 2.2f
        val n = ((dist / stepPx) * userBoost).roundToInt().coerceIn(1, 40)

        val p1 = com.animation.libelulart.model.StrokePathMath.Pt(fromX, fromY)
        val p2 = com.animation.libelulart.model.StrokePathMath.Pt(toX, toY)
        // Previous sample (before lastDraw) for Catmull tangent; fallback = p1.
        val p0 = strokeSmoothPoints.getOrNull(strokeSmoothPoints.lastIndex - 1) ?: p1

        val samples = when {
            n <= 1 -> listOf(p2)
            // Curve-fit the latest segment when we have direction history or a long jump.
            strokeSmoothPoints.isNotEmpty() && dist > stepPx * 1.15f -> {
                com.animation.libelulart.model.StrokePathMath.catmullSegment(
                    p0 = p0,
                    p1 = p1,
                    p2 = p2,
                    p3 = p2,
                    samples = n
                )
            }
            n > 1 -> com.animation.libelulart.model.StrokePathMath.linearDensify(p1, p2, n)
            else -> listOf(p2)
        }

        var prevX = fromX
        var prevY = fromY
        var prevP = fromP
        val count = samples.size.coerceAtLeast(1)
        samples.forEachIndexed { index, p ->
            val frac = (index + 1).toFloat() / count.toFloat()
            val pr = interpolatePressure(fromP, pressure, frac)
            drawSegment(prevX, prevY, p.x, p.y, prevP, pr)
            prevX = p.x
            prevY = p.y
            prevP = pr
        }

        strokeSmoothPoints.add(p2)
        // Bound history so long strokes don't grow unbounded.
        if (strokeSmoothPoints.size > 256) {
            strokeSmoothPoints.subList(0, strokeSmoothPoints.size - 128).clear()
        }
    }

    private fun createDynamicPaint(pressure: Float): Paint {
        val normalizedPressure = pressure.coerceIn(0.05f, 1f)
        // Sprint5 D-8: opacity uses its own curve on raw pressure input.
        val opacityInput = evaluateBezierPressure(normalizedPressure, opacityCurveX, opacityCurveY)
        // Sprint5 D-9 / D-10: velocity & tilt modulate size (after pressure curve).
        val velocityMod = if (velocitySizeAmount > 0.001f) {
            val v = evaluateBezierPressure(lastVelocityNorm, sizeCurveX, sizeCurveY)
            // Faster → thinner (ink-like) when amount high: lerp(1, 1-v, amount)
            1f - velocitySizeAmount * v * 0.55f
        } else {
            1f
        }
        val tiltMod = if (tiltSizeAmount > 0.001f) {
            val t = evaluateBezierPressure(lastTiltNorm, sizeCurveX, sizeCurveY)
            // Tilt toward surface → thicker chisel feel
            1f + tiltSizeAmount * t * 0.65f
        } else {
            1f
        }
        val profile = activeBrushProfile()
        // D-31: reuse pooled paint
        dynamicPaintPool.set(currentPaint)
        return dynamicPaintPool.apply {
            val sizePressureFactor = if (pressureSizeEnabled && currentTool != DrawingTool.ERASER) {
                when (profile) {
                    BrushRenderProfile.SKETCH_PENCIL -> pressureResponse(normalizedPressure, floor = 0.22f, exponent = 1.18f)
                    BrushRenderProfile.CLEAN_INKER -> pressureResponse(normalizedPressure, floor = 0.18f, exponent = 0.82f)
                    BrushRenderProfile.TECHNICAL_PEN -> pressureResponse(normalizedPressure, floor = 0.72f, exponent = 0.95f)
                    BrushRenderProfile.BRUSH_PEN -> pressureResponse(normalizedPressure, floor = 0.16f, exponent = 0.72f)
                    BrushRenderProfile.MARKER_FILL -> pressureResponse(normalizedPressure, floor = 0.58f, exponent = 0.68f)
                    BrushRenderProfile.CALLIGRAPHY_NIB -> pressureResponse(normalizedPressure, floor = 0.32f, exponent = 0.78f)
                    BrushRenderProfile.AIRBRUSH_SOFT -> pressureResponse(normalizedPressure, floor = 0.74f, exponent = 1.32f)
                }
            } else {
                1f
            }
            val sizeDynamics = (sizePressureFactor * velocityMod * tiltMod).coerceIn(0.12f, 2.4f)
            if (currentTool == DrawingTool.ERASER) {
                strokeWidth = brushSize * 2f * sizeDynamics.coerceAtLeast(0.5f)
            } else {
                val baseWidthMultiplier = when (profile) {
                    BrushRenderProfile.SKETCH_PENCIL -> 0.84f
                    BrushRenderProfile.CLEAN_INKER -> 0.98f
                    BrushRenderProfile.TECHNICAL_PEN -> 0.9f
                    BrushRenderProfile.BRUSH_PEN -> 1.24f
                    BrushRenderProfile.MARKER_FILL -> 1.18f
                    BrushRenderProfile.CALLIGRAPHY_NIB -> 1.08f
                    BrushRenderProfile.AIRBRUSH_SOFT -> 1.62f
                }
                strokeWidth = (brushSize * sizeDynamics * baseWidthMultiplier).coerceAtLeast(1f)
            }

            val opacityPressureFactor = when {
                currentTool == DrawingTool.ERASER -> 1f
                !pressureOpacityEnabled -> 1f
                else -> {
                    val base = when (profile) {
                        BrushRenderProfile.SKETCH_PENCIL -> pressureResponse(opacityInput, floor = 0.18f, exponent = 1.35f)
                        BrushRenderProfile.CLEAN_INKER -> pressureResponse(opacityInput, floor = 0.76f, exponent = 0.9f)
                        BrushRenderProfile.TECHNICAL_PEN -> pressureResponse(opacityInput, floor = 0.92f, exponent = 1f)
                        BrushRenderProfile.BRUSH_PEN -> pressureResponse(opacityInput, floor = 0.38f, exponent = 0.78f)
                        BrushRenderProfile.MARKER_FILL -> pressureResponse(opacityInput, floor = 0.54f, exponent = 0.62f)
                        BrushRenderProfile.CALLIGRAPHY_NIB -> pressureResponse(opacityInput, floor = 0.58f, exponent = 0.82f)
                        BrushRenderProfile.AIRBRUSH_SOFT -> pressureResponse(opacityInput, floor = 0.12f, exponent = 1.58f)
                    }
                    // Flow channel soft-multiplies peak alpha.
                    val flow = evaluateBezierPressure(normalizedPressure, flowCurveX, flowCurveY)
                    base * (0.55f + 0.45f * flow)
                }
            }
            val alphaBase = when (currentTool) {
                DrawingTool.BRUSH -> brushOpacity * 228f
                DrawingTool.SMUDGE -> brushOpacity * 200f
                // Sprint1 D-5: eraser opacity drives DST_OUT strength; hardness
                // softens the edge in drawStamp, not the peak alpha alone.
                DrawingTool.ERASER -> brushOpacity * 255f
                else -> brushOpacity * 255f
            }
            when (currentTool) {
                DrawingTool.ERASER -> {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                    color = android.graphics.Color.BLACK
                }
                DrawingTool.SMUDGE -> {
                    // Deposit uses soft SRC_OVER of sampled paint.
                    WorkspaceCompositor.applyLayerBlendMode(this, LayerBlendMode.NORMAL)
                }
                else -> applyStrokeXferMode(this)
            }
            val alphaProfileScale = when (profile) {
                BrushRenderProfile.SKETCH_PENCIL -> 0.82f
                BrushRenderProfile.CLEAN_INKER -> 1f
                BrushRenderProfile.TECHNICAL_PEN -> 0.96f
                BrushRenderProfile.BRUSH_PEN -> 0.94f
                BrushRenderProfile.MARKER_FILL -> 0.88f
                BrushRenderProfile.CALLIGRAPHY_NIB -> 0.92f
                BrushRenderProfile.AIRBRUSH_SOFT -> 0.48f
            }
            alpha = (alphaBase * opacityPressureFactor * alphaProfileScale)
                .toInt()
                .coerceIn(1, 255)
        }
    }

    private fun clearSmudgePickup() {
        smudgePickup?.takeIf { !it.isRecycled }?.recycle()
        smudgePickup = null
        smudgePickupSize = 0
    }

    private fun spacingDistance(paint: Paint): Float {
        val spacing = effectiveBrushSpacing()
        if (spacing <= 0f) return 0f

        val profile = activeBrushProfile()
        val footprint = effectiveStampFootprint(paint)
        val curve = spacing.pow(0.9f)
        val baseFactor = when (profile) {
            BrushRenderProfile.SKETCH_PENCIL -> if (hasCustomTexture()) 0.08f else 0.06f
            BrushRenderProfile.CLEAN_INKER -> if (hasCustomTexture()) 0.06f else 0.05f
            BrushRenderProfile.TECHNICAL_PEN -> if (hasCustomTexture()) 0.07f else 0.06f
            BrushRenderProfile.BRUSH_PEN -> if (hasCustomTexture()) 0.08f else 0.07f
            BrushRenderProfile.MARKER_FILL -> if (hasCustomTexture()) 0.1f else 0.09f
            BrushRenderProfile.CALLIGRAPHY_NIB -> if (hasCustomTexture()) 0.09f else 0.08f
            BrushRenderProfile.AIRBRUSH_SOFT -> if (hasCustomTexture()) 0.14f else 0.12f
        }
        val maxFactor = when (profile) {
            BrushRenderProfile.SKETCH_PENCIL -> if (hasCustomTexture()) 1.18f else 0.56f
            BrushRenderProfile.CLEAN_INKER -> if (hasCustomTexture()) 1.28f else 0.5f
            BrushRenderProfile.TECHNICAL_PEN -> if (hasCustomTexture()) 1.14f else 0.48f
            BrushRenderProfile.BRUSH_PEN -> if (hasCustomTexture()) 1.52f else 0.58f
            BrushRenderProfile.MARKER_FILL -> if (hasCustomTexture()) 1.35f else 0.68f
            BrushRenderProfile.CALLIGRAPHY_NIB -> if (hasCustomTexture()) 1.18f else 0.62f
            BrushRenderProfile.AIRBRUSH_SOFT -> if (hasCustomTexture()) 1.3f else 0.84f
        }
        val spacingFactor = baseFactor + (maxFactor - baseFactor) * curve
        return (footprint * spacingFactor)
            .coerceAtLeast(footprint * baseFactor)
            .coerceAtMost(footprint * maxFactor)
    }

    private fun drawSegment(
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        fromPressure: Float,
        toPressure: Float
    ) {
        val raster = currentLayerRaster ?: return
        if (hasCustomTexture()) {
            drawTexturedSegment(raster, fromX, fromY, toX, toY, fromPressure, toPressure)
            return
        }

        // Sprint1 D-5: soft eraser must stamp with radial falloff (line stroke
        // cannot express hardness). Temporarily force stamp spacing.
        val forceSoftEraserStamps =
            currentTool == DrawingTool.ERASER && eraserHardness < 0.985f

        val paint = createDynamicPaint(((fromPressure + toPressure) * 0.5f).coerceIn(0.05f, 1f))
        val margin = paint.strokeWidth * 2f
        val bounds = RectF(
            minOf(fromX, toX) - margin,
            minOf(fromY, toY) - margin,
            maxOf(fromX, toX) + margin,
            maxOf(fromY, toY) + margin
        )

        val spacing = if (forceSoftEraserStamps) {
            max(effectiveBrushSpacing(), 0.12f)
        } else {
            effectiveBrushSpacing()
        }
        if (spacing <= 0.0f) {
            raster.drawOperation(bounds) { tileCanvas ->
                when (brushShape) {
                    BrushShape.ROUND, BrushShape.SQUARE, BrushShape.MARKER, BrushShape.PENCIL, BrushShape.AIRBRUSH -> {
                        tileCanvas.drawLine(fromX, fromY, toX, toY, paint)
                    }
                    BrushShape.CALLIGRAPHY -> {
                        drawCalligraphySegment(tileCanvas, fromX, fromY, toX, toY, paint)
                    }
                }
            }
            return
        }

        val dx = toX - fromX
        val dy = toY - fromY
        val dist = hypot(dx, dy).coerceAtLeast(0.1f)
        val step = spacingDistance(paint).coerceAtLeast(effectiveStampFootprint(paint) * 0.12f)
        val dirX = dx / dist
        val dirY = dy / dist
        var remaining = dist
        var traveled = 0f

        if (!strokeHasInitialStamp) {
            drawStamp(raster, fromX, fromY, paint, atan2(dy, dx))
            strokeHasInitialStamp = true
        }

        if (lastStampRemainder > 0f) {
            val needed = step - lastStampRemainder
            if (needed <= dist) {
                traveled = needed
                val stampX = fromX + dirX * traveled
                val stampY = fromY + dirY * traveled
                drawStamp(raster, stampX, stampY, paint, atan2(dy, dx))
                remaining = dist - needed
                lastStampRemainder = 0f
            } else {
                lastStampRemainder += dist
                return
            }
        }

        while (remaining >= step) {
            traveled += step
            val stampX = fromX + dirX * traveled
            val stampY = fromY + dirY * traveled
            drawStamp(raster, stampX, stampY, paint, atan2(dy, dx))
            remaining -= step
        }
        lastStampRemainder = remaining
    }

    private fun drawTexturedSegment(
        raster: TiledLayerRaster,
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        fromPressure: Float,
        toPressure: Float
    ) {
        val dx = toX - fromX
        val dy = toY - fromY
        val distance = hypot(dx, dy)
        val angle = if (distance > 0.001f) atan2(dy, dx) else 0f
        val maxPressure = max(fromPressure, toPressure).coerceIn(0.05f, 1f)
        val maxPaint = createDynamicPaint(maxPressure)
        val step = if (effectiveBrushSpacing() > 0f) {
            spacingDistance(maxPaint)
        } else {
            (effectiveStampFootprint(maxPaint) * texturedContinuityStepFactor()).coerceAtLeast(1f)
        }.coerceAtLeast(effectiveStampFootprint(maxPaint) * 0.08f)

        if (distance <= 0.001f) {
            drawStamp(raster, fromX, fromY, createDynamicPaint(toPressure), angle)
            strokeHasInitialStamp = true
            lastStampRemainder = 0f
            return
        }

        val dirX = dx / distance
        val dirY = dy / distance
        var remaining = distance
        var traveled = 0f

        if (!strokeHasInitialStamp) {
            drawStamp(raster, fromX, fromY, createDynamicPaint(fromPressure), angle)
            strokeHasInitialStamp = true
        }

        if (lastStampRemainder > 0f) {
            val needed = step - lastStampRemainder
            if (needed <= distance) {
                traveled = needed
                val fraction = (traveled / distance).coerceIn(0f, 1f)
                drawStamp(
                    raster,
                    fromX + dirX * traveled,
                    fromY + dirY * traveled,
                    createDynamicPaint(interpolatePressure(fromPressure, toPressure, fraction)),
                    angle
                )
                remaining = distance - needed
                lastStampRemainder = 0f
            } else {
                lastStampRemainder += distance
                return
            }
        }

        while (remaining >= step) {
            traveled += step
            val fraction = (traveled / distance).coerceIn(0f, 1f)
            drawStamp(
                raster,
                fromX + dirX * traveled,
                fromY + dirY * traveled,
                createDynamicPaint(interpolatePressure(fromPressure, toPressure, fraction)),
                angle
            )
            remaining -= step
        }
        lastStampRemainder = remaining
    }

    private fun interpolatePressure(start: Float, end: Float, fraction: Float): Float {
        return (start + (end - start) * fraction).coerceIn(0.05f, 1f)
    }

    private fun effectiveBrushSpacing(): Float {
        return if (brushSpacing <= 0.02f) 0f else brushSpacing
    }

    private fun effectiveStampFootprint(paint: Paint): Float {
        val base = paint.strokeWidth.coerceAtLeast(1f)
        return when (activeBrushProfile()) {
            BrushRenderProfile.SKETCH_PENCIL -> base * 0.72f
            BrushRenderProfile.CLEAN_INKER -> base * 0.84f
            BrushRenderProfile.TECHNICAL_PEN -> base * 0.78f
            BrushRenderProfile.BRUSH_PEN -> base * 0.9f
            BrushRenderProfile.MARKER_FILL -> base * 1.02f
            BrushRenderProfile.CALLIGRAPHY_NIB -> base * 0.84f
            BrushRenderProfile.AIRBRUSH_SOFT -> base * 1.08f
        }.coerceAtLeast(1f)
    }

    private fun texturedContinuityStepFactor(): Float {
        return when (activeBrushProfile()) {
            BrushRenderProfile.SKETCH_PENCIL -> 0.12f
            BrushRenderProfile.CLEAN_INKER -> 0.1f
            BrushRenderProfile.TECHNICAL_PEN -> 0.1f
            BrushRenderProfile.BRUSH_PEN -> 0.11f
            BrushRenderProfile.MARKER_FILL -> 0.14f
            BrushRenderProfile.CALLIGRAPHY_NIB -> 0.12f
            BrushRenderProfile.AIRBRUSH_SOFT -> 0.18f
        }
    }

    private fun drawStamp(raster: TiledLayerRaster, x: Float, y: Float, paint: Paint, angle: Float) {
        // Sprint5 D-14: smudge samples the layer and redeposits along the stroke.
        if (currentTool == DrawingTool.SMUDGE) {
            drawSmudgeStamp(raster, x, y, paint, angle)
            return
        }

        // Sprint5 D-12 / D-13: optional multi-stamp with color/shape jitter.
        val count = if (currentTool == DrawingTool.PEN || currentTool == DrawingTool.BRUSH) {
            com.animation.libelulart.model.StampJitter.clampStampCount(stampCount)
        } else {
            1
        }
        val dynamicsActive = count > 1 ||
            scatterAmount > 0.001f ||
            sizeJitter > 0.001f ||
            rotationJitter > 0.001f ||
            ((currentTool == DrawingTool.PEN || currentTool == DrawingTool.BRUSH) &&
                (hueJitter > 0.001f || satJitter > 0.001f || lumJitter > 0.001f))

        if (!dynamicsActive) {
            drawStampOnce(raster, x, y, paint, angle)
            return
        }

        val scatterDynamics = evaluateBezierPressure(
            lastDrawPressure.coerceIn(0.05f, 1f),
            scatterCurveX,
            scatterCurveY
        )
        val rotDynamics = evaluateBezierPressure(
            lastDrawPressure.coerceIn(0.05f, 1f),
            rotationCurveX,
            rotationCurveY
        )
        val maxScatter = paint.strokeWidth * scatterAmount.coerceIn(0f, 1f) * 1.25f
        val margin = paint.strokeWidth * 2.5f * (1f + sizeJitter) + maxScatter
        val bounds = RectF(x - margin, y - margin, x + margin, y + margin)
        // Draw all sub-stamps inside one tiled op for fewer lock cycles.
        raster.drawOperation(bounds) { canvas ->
            for (i in 0 until count) {
                val (ox, oy) = com.animation.libelulart.model.StampJitter.scatterOffset(
                    scatterAmount = scatterAmount,
                    scatterDynamics = scatterDynamics,
                    brushWidth = paint.strokeWidth,
                    rX = stampRandom.nextFloat(),
                    rY = stampRandom.nextFloat()
                )
                val sizeScale = com.animation.libelulart.model.StampJitter.sizeScale(
                    sizeJitter,
                    stampRandom.nextFloat()
                )
                val ang = angle + com.animation.libelulart.model.StampJitter.angleOffsetRad(
                    rotationJitter * rotDynamics,
                    stampRandom.nextFloat()
                )
                val stampPaint = Paint(paint).apply {
                    strokeWidth = (paint.strokeWidth * sizeScale).coerceAtLeast(0.5f)
                    if (currentTool == DrawingTool.PEN || currentTool == DrawingTool.BRUSH) {
                        if (hueJitter > 0.001f || satJitter > 0.001f || lumJitter > 0.001f) {
                            val hsv = FloatArray(3)
                            android.graphics.Color.colorToHSV(paint.color, hsv)
                            val jittered = com.animation.libelulart.model.StampJitter.jitterHsv(
                                hue = hsv[0],
                                sat = hsv[1],
                                value = hsv[2],
                                hueJitter = hueJitter,
                                satJitter = satJitter,
                                lumJitter = lumJitter,
                                rHue = stampRandom.nextFloat(),
                                rSat = stampRandom.nextFloat(),
                                rLum = stampRandom.nextFloat()
                            )
                            val a = android.graphics.Color.alpha(paint.color)
                            color = android.graphics.Color.HSVToColor(a, jittered)
                        }
                    }
                }
                drawStampPrimitive(canvas, x + ox, y + oy, stampPaint, ang)
            }
        }
    }

    private fun drawStampOnce(
        raster: TiledLayerRaster,
        x: Float,
        y: Float,
        paint: Paint,
        angle: Float
    ) {
        val half = paint.strokeWidth
        val bounds = RectF(x - half, y - half, x + half, y + half)
        raster.drawOperation(bounds) { canvas ->
            drawStampPrimitive(canvas, x, y, paint, angle)
        }
    }

    private fun drawStampPrimitive(canvas: Canvas, x: Float, y: Float, paint: Paint, angle: Float) {
        // Sprint1 D-5: soft eraser uses a radial DST_OUT falloff.
        if (currentTool == DrawingTool.ERASER && eraserHardness < 0.985f) {
            drawSoftEraserStamp(canvas, x, y, paint)
            return
        }
        if (hasCustomTexture()) {
            drawTextureStamp(canvas, x, y, paint, angle)
            // D-34: dual brush still applies a soft companion stamp when amount > 0
            if (dualBrushAmount > 0.02f &&
                (currentTool == DrawingTool.PEN || currentTool == DrawingTool.BRUSH)
            ) {
                drawDualCompanionStamp(canvas, x, y, paint, angle)
            }
            return
        }
        // D-31: reuse fill paint pool
        stampFillPaintPool.set(paint)
        stampFillPaintPool.style = Paint.Style.FILL
        stampFillPaintPool.shader = null
        when (brushShape) {
            BrushShape.ROUND, BrushShape.MARKER, BrushShape.PENCIL, BrushShape.AIRBRUSH -> {
                val radius = paint.strokeWidth * 0.5f
                // D-33: wet edge soft halo for brushy profiles / explicit wetEdge
                val wet = wetEdge.coerceIn(0f, 1f)
                val profileWet = when (activeBrushProfile()) {
                    BrushRenderProfile.AIRBRUSH_SOFT -> 0.55f
                    BrushRenderProfile.BRUSH_PEN -> 0.35f
                    else -> 0f
                }
                val wetAmt = max(wet, profileWet)
                if (wetAmt > 0.05f && currentTool != DrawingTool.ERASER) {
                    drawWetEdgeStamp(canvas, x, y, paint, radius, wetAmt)
                } else {
                    canvas.drawCircle(x, y, radius, stampFillPaintPool)
                }
            }
            BrushShape.SQUARE -> {
                val squareHalf = paint.strokeWidth * 0.5f
                canvas.save()
                canvas.rotate(Math.toDegrees(angle.toDouble()).toFloat(), x, y)
                canvas.drawRect(
                    x - squareHalf,
                    y - squareHalf,
                    x + squareHalf,
                    y + squareHalf,
                    stampFillPaintPool
                )
                canvas.restore()
            }
            BrushShape.CALLIGRAPHY -> {
                drawCalligraphyStamp(canvas, x, y, paint, angle)
            }
        }
        // D-34: dual companion stamp
        if (dualBrushAmount > 0.02f &&
            (currentTool == DrawingTool.PEN || currentTool == DrawingTool.BRUSH)
        ) {
            drawDualCompanionStamp(canvas, x, y, paint, angle)
        }
    }

    /** D-33: soft radial stamp (wet edge / airbrush feel). */
    private fun drawWetEdgeStamp(
        canvas: Canvas,
        x: Float,
        y: Float,
        paint: Paint,
        radius: Float,
        wetAmt: Float
    ) {
        val r = radius.coerceAtLeast(1f)
        val outer = r * (1f + wetAmt * 0.85f)
        val peak = paint.alpha.coerceIn(1, 255)
        val solidStop = (1f - wetAmt * 0.65f).coerceIn(0.15f, 0.95f)
        val baseColor = paint.color
        val a = android.graphics.Color.alpha(baseColor).coerceAtLeast(peak)
        val rC = android.graphics.Color.red(baseColor)
        val gC = android.graphics.Color.green(baseColor)
        val bC = android.graphics.Color.blue(baseColor)
        wetEdgePaintPool.reset()
        wetEdgePaintPool.isAntiAlias = true
        wetEdgePaintPool.style = Paint.Style.FILL
        wetEdgePaintPool.xfermode = paint.xfermode
        wetEdgePaintPool.shader = RadialGradient(
            x, y, outer,
            intArrayOf(
                android.graphics.Color.argb(peak, rC, gC, bC),
                android.graphics.Color.argb((peak * 0.55f).toInt().coerceAtLeast(1), rC, gC, bC),
                android.graphics.Color.argb(0, rC, gC, bC)
            ),
            floatArrayOf(0f, solidStop, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(x, y, outer, wetEdgePaintPool)
        wetEdgePaintPool.shader = null
        wetEdgePaintPool.xfermode = null
    }

    /** D-34: second softer/smaller stamp offset from primary. */
    private fun drawDualCompanionStamp(
        canvas: Canvas,
        x: Float,
        y: Float,
        paint: Paint,
        angle: Float
    ) {
        val amt = dualBrushAmount.coerceIn(0f, 1f)
        val offset = paint.strokeWidth * 0.35f * amt
        val ox = x + cos(angle + 0.7f) * offset
        val oy = y + sin(angle + 0.7f) * offset
        dualStampPaintPool.set(paint)
        dualStampPaintPool.style = Paint.Style.FILL
        dualStampPaintPool.alpha = (paint.alpha * (0.25f + 0.45f * amt)).toInt().coerceIn(1, 255)
        dualStampPaintPool.strokeWidth = (paint.strokeWidth * (0.45f + 0.35f * (1f - amt)))
            .coerceAtLeast(0.5f)
        canvas.drawCircle(ox, oy, dualStampPaintPool.strokeWidth * 0.5f, dualStampPaintPool)
    }

    /**
     * Sprint5 D-14: pick paint under the tip and push it forward along [angle].
     * Strength controls deposit alpha; size is [paint.strokeWidth].
     */
    private fun drawSmudgeStamp(
        raster: TiledLayerRaster,
        x: Float,
        y: Float,
        paint: Paint,
        angle: Float
    ) {
        val radius = (paint.strokeWidth * 0.5f).coerceAtLeast(2f)
        val size = (radius * 2f).roundToInt().coerceIn(4, 96)
        val left = (x - radius).roundToInt()
        val top = (y - radius).roundToInt()
        val sampleRect = Rect(left, top, left + size, top + size)

        // Deposit previous pickup first (if any).
        val pickup = smudgePickup
        if (pickup != null && !pickup.isRecycled && smudgePickupSize > 0) {
            val strength = smudgeStrength.coerceIn(0.05f, 1f)
            val depositAlpha = (paint.alpha * (0.35f + 0.65f * strength)).toInt().coerceIn(8, 255)
            val push = radius * 0.28f * strength
            val dx = cos(angle) * push
            val dy = sin(angle) * push
            val destLeft = x - radius + dx
            val destTop = y - radius + dy
            val destBounds = RectF(destLeft, destTop, destLeft + size, destTop + size)
            raster.drawOperation(destBounds) { canvas ->
                val soft = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = depositAlpha
                    // Soft circular mask via DST_IN after draw would need layer;
                    // approximate with lower alpha + SRC_OVER.
                    WorkspaceCompositor.applyLayerBlendMode(this, LayerBlendMode.NORMAL)
                }
                canvas.save()
                // Clip to brush circle so deposit is round.
                val clip = Path().apply {
                    addCircle(x + dx, y + dy, radius * 0.92f, Path.Direction.CW)
                }
                canvas.clipPath(clip)
                canvas.drawBitmap(pickup, null, destBounds, soft)
                canvas.restore()
            }
        }

        // Refresh pickup from the surface under the tip (after deposit).
        val fresh = runCatching { raster.snapshot(sampleRect) }.getOrNull()
        if (fresh != null) {
            smudgePickup?.takeIf { !it.isRecycled && it !== fresh }?.recycle()
            smudgePickup = fresh
            smudgePickupSize = size
        }
    }

    /** Sprint1 D-5: soft radial eraser stamp (DST_OUT with alpha falloff). */
    private fun drawSoftEraserStamp(canvas: Canvas, x: Float, y: Float, paint: Paint) {
        val radius = (paint.strokeWidth * 0.5f).coerceAtLeast(0.5f)
        // hardness 1 → solid core almost to edge; hardness 0 → pure soft disc
        val hard = eraserHardness.coerceIn(0f, 1f)
        val solidStop = (0.08f + hard * 0.88f).coerceIn(0.05f, 0.96f)
        val peakAlpha = paint.alpha.coerceIn(1, 255)
        val softPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            shader = RadialGradient(
                x,
                y,
                radius,
                intArrayOf(
                    android.graphics.Color.argb(peakAlpha, 0, 0, 0),
                    android.graphics.Color.argb(peakAlpha, 0, 0, 0),
                    android.graphics.Color.argb(0, 0, 0, 0)
                ),
                floatArrayOf(0f, solidStop, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(x, y, radius, softPaint)
    }

    private fun hasCustomTexture(): Boolean {
        return brushTextureBitmap != null &&
            brushTextureShader != null &&
            currentTool != DrawingTool.ERASER &&
            currentTool != DrawingTool.SMUDGE &&
            currentTool != DrawingTool.FILL &&
            currentTool != DrawingTool.MAGIC_WAND &&
            currentTool != DrawingTool.LASSO &&
            currentTool != DrawingTool.TRANSFORM
    }

    private fun drawTextureStamp(canvas: Canvas, x: Float, y: Float, paint: Paint, angle: Float) {
        val texture = brushTextureBitmap ?: return
        val shader = brushTextureShader ?: return
        val stampSize = paint.strokeWidth.coerceAtLeast(1f)
        val half = stampSize * 0.5f
        val scale = stampSize / max(texture.width, texture.height).toFloat().coerceAtLeast(1f)
        val scaledWidth = texture.width * scale
        val scaledHeight = texture.height * scale

        brushTextureMatrix.reset()
        brushTextureMatrix.setScale(scale, scale)
        brushTextureMatrix.postTranslate(x - scaledWidth * 0.5f, y - scaledHeight * 0.5f)
        if (angle != 0f) {
            brushTextureMatrix.postRotate(Math.toDegrees(angle.toDouble()).toFloat(), x, y)
        }
        shader.setLocalMatrix(brushTextureMatrix)

        val stampPaint = Paint(paint).apply {
            style = Paint.Style.FILL
            strokeWidth = 0f
            this.shader = shader
            colorFilter = PorterDuffColorFilter(brushColor, PorterDuff.Mode.SRC_IN)
        }
        canvas.drawOval(x - half, y - half, x + half, y + half, stampPaint)
    }

    private fun drawCalligraphyStamp(canvas: Canvas, x: Float, y: Float, paint: Paint, angle: Float) {
        val nibAngle = angle + Math.toRadians(45.0).toFloat()
        val halfWidth = (paint.strokeWidth * 0.45f).coerceAtLeast(0.75f)
        val offsetX = cos(nibAngle) * halfWidth
        val offsetY = sin(nibAngle) * halfWidth
        val shapePath = Path().apply {
            moveTo(x - offsetX, y - offsetY)
            lineTo(x + offsetX, y + offsetY)
            lineTo(x + offsetX * 0.4f, y + offsetY * 0.4f)
            lineTo(x - offsetX * 0.4f, y - offsetY * 0.4f)
            close()
        }
        val fillPaint = Paint(paint).apply { style = Paint.Style.FILL; strokeWidth = 0f }
        canvas.drawPath(shapePath, fillPaint)
    }

    private fun drawCalligraphySegment(
        canvas: Canvas,
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        paint: Paint
    ) {
        val dx = toX - fromX
        val dy = toY - fromY
        val distance = hypot(dx, dy).coerceAtLeast(1f)
        val angle = atan2(dy, dx)
        val nibAngle = angle + Math.toRadians(45.0).toFloat()
        val halfWidth = (paint.strokeWidth * 0.45f).coerceAtLeast(0.75f)
        val offsetX = cos(nibAngle) * halfWidth
        val offsetY = sin(nibAngle) * halfWidth

        val shapePath = Path().apply {
            moveTo(fromX - offsetX, fromY - offsetY)
            lineTo(fromX + offsetX, fromY + offsetY)
            lineTo(toX + offsetX, toY + offsetY)
            lineTo(toX - offsetX, toY - offsetY)
            close()
        }

        val fillPaint = Paint(paint).apply {
            style = Paint.Style.FILL
            strokeWidth = 0f
        }
        canvas.drawPath(shapePath, fillPaint)

        if (distance < paint.strokeWidth * 0.65f) {
            canvas.drawCircle(toX, toY, halfWidth, fillPaint)
        }
    }

    // ===== View Lifecycle =====

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            updateInverse()
            if (pendingHomeViewport) {
                positionCanvasAtHome()
            }
        }
    }

    private fun newFillExecutor(): ExecutorService {
        return Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "libelulart-fill").apply { isDaemon = true }
        }
    }

    private fun fillExecutorOrRecreate(): ExecutorService {
        if (fillExecutor.isShutdown) {
            fillExecutor = newFillExecutor()
        }
        return fillExecutor
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        fillExecutorOrRecreate()
    }

    override fun onDetachedFromWindow() {
        fillRequestVersion++
        fillInProgress = false
        onionSkinPrevious = emptyList()
        onionSkinNext = emptyList()
        clearLoupe()
        removeCallbacks(drawLongPressRunnable)
        removeCallbacks(quickMenuRunnable)
        // Compose AndroidView can detach and reattach the same instance.
        // Recreate on attach instead of leaving a permanently shut-down pool.
        fillExecutor.shutdownNow()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val artW = workspaceWidth.takeIf { it > 0 }?.toFloat() ?: width.toFloat()
        val artH = workspaceHeight.takeIf { it > 0 }?.toFloat() ?: height.toFloat()
        val stageRect = RectF(
            stageLeft.toFloat(),
            stageTop.toFloat(),
            (stageLeft + projectCanvasWidth).toFloat(),
            (stageTop + projectCanvasHeight).toFloat()
        )

        // Dark background fills entire view
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), viewBgPaint)

        // Apply viewport transform for everything below
        canvas.save()
        canvas.concat(viewportMatrix)

        // Pasteboard background and guides live behind the stage and all drawings.
        canvas.drawRect(0f, 0f, artW, artH, viewBgPaint)
        drawPasteboardGrid(canvas, artW, artH, stageRect)
        drawWorkspaceLimit(canvas, artW, artH)
        canvas.drawRect(stageRect, canvasBgPaint)

        // Editor: layers stay fixed in workspace. The camera is a framing
        // window (cyan overlay) that slides over the art — content must not
        // move when the camera is performed. Export still applies CameraMath.

        // U-11: reference underlay (default) so strokes paint over the photo.
        if (!referenceOnTop) {
            drawReferenceOverlay(canvas, stageRect)
        }

        // Sprint2 T-5: onion underlay (default) vs always-on-top after layers.
        if (!onionSkinAlwaysOnTop) {
            drawOnionSkinMasks(canvas, stageRect)
        }

        // 19.8: reuse preallocated Paint instances instead of allocating
        // a new Paint per layer per frame (~300 allocs/seg eliminated).
        visibleLayersBelowCurrent.forEach { layer ->
            layerBelowPaint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255).toInt()
            WorkspaceCompositor.applyLayerBlendMode(layerBelowPaint, layer.blendMode)
            // Fase 10: ColorMatrix filters on paint (spatial filters apply fully in export)
            layerBelowPaint.colorFilter = LayerFilterRenderer.colorFilterFor(layer.filter)
            layer.raster.renderOnto(canvas, paint = layerBelowPaint)
        }

        if (showCurrentLayerBitmap) {
            currentLayerPaint.alpha = (currentLayerOpacity.coerceIn(0f, 1f) * 255).toInt()
            WorkspaceCompositor.applyLayerBlendMode(currentLayerPaint, currentLayerBlendMode)
            currentLayerPaint.colorFilter = LayerFilterRenderer.colorFilterFor(currentLayerFilter)
            currentLayerRaster?.renderOnto(canvas, paint = currentLayerPaint)
        }

        visibleLayersAboveCurrent.forEach { layer ->
            layerAbovePaint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255).toInt()
            WorkspaceCompositor.applyLayerBlendMode(layerAbovePaint, layer.blendMode)
            layerAbovePaint.colorFilter = LayerFilterRenderer.colorFilterFor(layer.filter)
            layer.raster.renderOnto(canvas, paint = layerAbovePaint)
        }
        // Reset blend/colorFilter for subsequent draws in the same onDraw pass
        WorkspaceCompositor.applyLayerBlendMode(layerBelowPaint, LayerBlendMode.NORMAL)
        layerBelowPaint.colorFilter = null
        WorkspaceCompositor.applyLayerBlendMode(currentLayerPaint, LayerBlendMode.NORMAL)
        currentLayerPaint.colorFilter = null
        WorkspaceCompositor.applyLayerBlendMode(layerAbovePaint, LayerBlendMode.NORMAL)
        layerAbovePaint.colorFilter = null

        if (onionSkinAlwaysOnTop) {
            drawOnionSkinMasks(canvas, stageRect)
        }

        // U-11: reference on top of art (ghost overlay / proportion check).
        if (referenceOnTop) {
            drawReferenceOverlay(canvas, stageRect)
        }

        // Sprint5 D-18: gradient drag guide
        if (gradientDragging && currentTool == DrawingTool.FILL) {
            canvas.drawLine(
                gradientStartX,
                gradientStartY,
                gradientEndX,
                gradientEndY,
                lassoPaint
            )
            canvas.drawCircle(gradientStartX, gradientStartY, 6f, handlePaint)
            canvas.drawCircle(gradientEndX, gradientEndY, 6f, handlePaint)
        }

        // Lasso overlay (in viewport/bitmap space, drawn inside viewportMatrix)
        if (isSelectionToolActive() || hasSelection) {
            if (isDrawingLasso) {
                canvas.drawPath(lassoPath, lassoFillPaint)
                canvas.drawPath(lassoPath, lassoPaint)
            } else if (hasSelection) {
                // Draw transformed selection bitmap
                selectionBitmap?.let { sel ->
                    if (!sel.isRecycled) {
                        if (selectionTransformMode == CanvasSelectionTransformMode.FREE_DEFORM_4_POINT) {
                            canvas.drawBitmapMesh(
                                sel,
                                FREE_DEFORM_MESH_WIDTH,
                                FREE_DEFORM_MESH_HEIGHT,
                                buildSelectionMeshVerticesInBitmapSpace(),
                                0,
                                null,
                                0,
                                null
                            )
                        } else {
                            canvas.save()
                            canvas.concat(selectionMatrix)
                            canvas.drawBitmap(sel, 0f, 0f, null)
                            canvas.restore()
                        }
                    }
                }
                // Selection outline in bitmap space (transformed by selectionMatrix, then viewportMatrix)
                val mappedCorners = buildSelectionCornerPointsInBitmapSpace()
                // 19.8: reuse selectionOutlineCorners FloatArray(10) instead
                // of allocating a new one per frame.
                selectionOutlineCorners[0] = mappedCorners[0]
                selectionOutlineCorners[1] = mappedCorners[1]
                selectionOutlineCorners[2] = mappedCorners[2]
                selectionOutlineCorners[3] = mappedCorners[3]
                selectionOutlineCorners[4] = mappedCorners[4]
                selectionOutlineCorners[5] = mappedCorners[5]
                selectionOutlineCorners[6] = mappedCorners[6]
                selectionOutlineCorners[7] = mappedCorners[7]
                selectionOutlineCorners[8] = mappedCorners[0]
                selectionOutlineCorners[9] = mappedCorners[1]
                // 19.8: reuse selectionOutlinePath via reset() — no Path
                // allocation per frame.
                selectionOutlinePath.reset()
                selectionOutlinePath.moveTo(selectionOutlineCorners[0], selectionOutlineCorners[1])
                for (i in 1..4) {
                    selectionOutlinePath.lineTo(
                        selectionOutlineCorners[i * 2],
                        selectionOutlineCorners[i * 2 + 1]
                    )
                }
                selectionOutlinePath.close()
                canvas.drawPath(selectionOutlinePath, lassoFillPaint)
                canvas.drawPath(selectionOutlinePath, lassoPaint)

                // Draw selection handles for the active selection tool.
                val handles = buildSelectionHandlePointsInBitmapSpace()
                // Keep handles visually stable across zoom levels
                // 19.8: reuse viewportMatrixValues FloatArray(9)
                viewportMatrix.getValues(viewportMatrixValues)
                val vScale = viewportMatrixValues[android.graphics.Matrix.MSCALE_X].coerceAtLeast(0.1f)
                val strokeW = handleStrokePaint.strokeWidth
                handleStrokePaint.strokeWidth = strokeW / vScale
                handles.forEach { handle ->
                    when (handle.type) {
                        LassoHandle.PIVOT -> drawPivotHandle(canvas, handle.x, handle.y, vScale)
                        LassoHandle.ROTATE -> drawRotateHandleIcon(
                            canvas = canvas,
                            x = handle.x,
                            y = handle.y,
                            radius = LASSO_ROTATE_HANDLE_RADIUS_PX / vScale,
                            scale = vScale
                        )
                        LassoHandle.SCALE -> drawScaleHandleIcon(
                            canvas = canvas,
                            x = handle.x,
                            y = handle.y,
                            radius = LASSO_SCALE_HANDLE_RADIUS_PX / vScale,
                            scale = vScale
                        )
                        else -> {
                            val handleR = 20f / vScale
                            canvas.drawCircle(handle.x, handle.y, handleR, handlePaint)
                            canvas.drawCircle(handle.x, handle.y, handleR, handleStrokePaint)
                        }
                    }
                }
                handleStrokePaint.strokeWidth = strokeW
            }
        }

        // Fase 16: Lazy Mouse visual guide — thin dashed line from the
        // filtered stroke tip to the raw finger/stylus position so the
        // artist can see the lag introduced by stabilization/smoothing.
        // D-28: live Bézier node path preview (bitmap space, inside viewport)
        if (bezierPenMode && currentTool == DrawingTool.PEN && bezierNodes.isNotEmpty()) {
            canvas.drawPath(bezierPreviewPath, bezierPreviewPaint)
            val nodeR = 5f / getCurrentScale().coerceAtLeast(0.1f)
            for (n in bezierNodes) {
                canvas.drawCircle(n.x, n.y, nodeR, bezierNodePaint)
            }
        }

        if (lazyMouseGuideVisible && isDrawing) {
            drawLazyMouseGuide(canvas)
        }

        // Fase 9: camera framing rectangle in workspace/stage space.
        if (cameraPreviewEnabled) {
            drawCameraFrameOverlay(canvas, stageRect)
        }

        canvas.restore()

        // U-14: loupe is screen-space chrome (after viewport restore).
        if (loupeActive) {
            drawLoupe(canvas)
        }
        // D-36: hover brush cursor (screen space)
        if (hoverCursorVisible && !isEyedropperActive && !isDrawing) {
            val r = (brushSize * getCurrentScale() * 0.5f).coerceIn(3f, 80f)
            canvas.drawCircle(hoverScreenX, hoverScreenY, r, hoverCursorPaint)
            canvas.drawCircle(hoverScreenX, hoverScreenY, r, hoverCursorPaintInner)
        }
    }

    /**
     * U-14: rebuild magnifier content around [screenX]/[screenY] in workspace
     * pixels and cache the sample color for live color picking.
     */
    private fun updateLoupe(screenX: Float, screenY: Float) {
        loupeScreenX = screenX
        loupeScreenY = screenY
        val bp = screenToBitmap(screenX, screenY)
        val bx = bp.x.roundToInt()
        val by = bp.y.roundToInt()
        // D-25: multi-pixel average sample.
        loupeSampleColor = sampleRegionColor(bx, by, eyedropperSampleSize)

        val wsW = workspaceWidth.coerceAtLeast(1)
        val wsH = workspaceHeight.coerceAtLeast(1)
        // D-26: expand loupe capture slightly when sample kernel is large.
        val half = max(LOUPE_SRC_HALF_PX, eyedropperSampleSize)
        val left = (bx - half).coerceIn(0, (wsW - 1).coerceAtLeast(0))
        val top = (by - half).coerceIn(0, (wsH - 1).coerceAtLeast(0))
        val right = (bx + half + 1).coerceIn(left + 1, wsW)
        val bottom = (by + half + 1).coerceIn(top + 1, wsH)
        val bounds = Rect(left, top, right, bottom)
        val previous = loupeContent
        loupeContent = runCatching { buildMergedSampleBitmap(bounds) }.getOrNull()
        if (previous != null && previous !== loupeContent && !previous.isRecycled) {
            previous.recycle()
        }
        loupeActive = loupeContent != null
        invalidate()
    }

    private fun clearLoupe() {
        loupeActive = false
        loupeContent?.takeIf { !it.isRecycled }?.recycle()
        loupeContent = null
        invalidate()
    }

    /**
     * D-37 / U-14: enter eyedropper from a canvas gesture (long-press while drawing).
     * Keeps ViewModel in sync so toolbar state and finish-on-lift work together.
     */
    private fun activateEyedropperFromGesture(screenX: Float, screenY: Float) {
        isEyedropperActive = true
        updateLoupe(screenX, screenY)
        onEyedropperActivated?.invoke()
        invalidate()
    }

    /**
     * Always leave eyedropper on pointer-up / cancel. Clears local flag first so a
     * ViewModel round-trip that was never activated (long-press path) cannot leave
     * [isEyedropperActive] stuck true with the loupe gone.
     */
    private fun finishEyedropper(commitColor: Boolean) {
        drawLongPressArmed = false
        mainHandler.removeCallbacks(drawLongPressRunnable)
        if (commitColor) {
            onColorPicked?.invoke(loupeSampleColor)
        }
        val wasActive = isEyedropperActive
        // Setter also clears loupe; keep explicit clear for callers that already flipped the flag.
        isEyedropperActive = false
        clearLoupe()
        if (wasActive) {
            onEyedropperFinished?.invoke()
        }
        invalidate()
    }

    /** Live-sample while pressed; commit + deactivate on lift / cancel. */
    private fun handleEyedropperTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN,
            MotionEvent.ACTION_MOVE -> {
                updateLoupe(event.x, event.y)
                onColorPicked?.invoke(loupeSampleColor)
            }
            MotionEvent.ACTION_UP -> {
                updateLoupe(event.x, event.y)
                finishEyedropper(commitColor = true)
            }
            MotionEvent.ACTION_CANCEL -> {
                // Lift / system cancel without a clean UP — always deactivate.
                finishEyedropper(commitColor = false)
            }
        }
        return true
    }

    private fun drawLoupe(canvas: Canvas) {
        val content = loupeContent?.takeUnless { it.isRecycled } ?: return
        val r = LOUPE_DISPLAY_RADIUS_PX
        var cx = loupeScreenX
        var cy = loupeScreenY - r - LOUPE_FINGER_GAP_PX
        // Keep the loupe fully on-screen and opposite the finger when possible.
        if (cy - r < 8f) {
            cy = loupeScreenY + r + LOUPE_FINGER_GAP_PX
        }
        if (cx - r < 8f) cx = r + 8f
        if (cx + r > width - 8f) cx = width - r - 8f
        if (cy + r > height - 8f) cy = height - r - 8f
        if (cy - r < 8f) cy = r + 8f

        loupeDstRect.set(cx - r, cy - r, cx + r, cy + r)
        canvas.save()
        loupeClipPath.reset()
        loupeClipPath.addCircle(cx, cy, r, Path.Direction.CW)
        canvas.clipPath(loupeClipPath)
        // Fill with stage bg so transparent holes match the canvas.
        canvas.drawColor(canvasBgPaint.color)
        canvas.drawBitmap(content, null, loupeDstRect, loupeBitmapPaint)
        canvas.restore()

        // Outer ring uses the sampled color for live feedback.
        loupeRingPaint.color = loupeSampleColor or 0xFF000000.toInt()
        loupeRingPaint.strokeWidth = 7f
        canvas.drawCircle(cx, cy, r, loupeRingPaint)
        loupeInnerRingPaint.color = android.graphics.Color.WHITE
        canvas.drawCircle(cx, cy, r - 3.5f, loupeInnerRingPaint)

        // Pixel crosshair at loupe center.
        val ch = 12f
        loupeCrossPaint.color = android.graphics.Color.argb(230, 255, 255, 255)
        canvas.drawLine(cx - ch, cy, cx + ch, cy, loupeCrossPaint)
        canvas.drawLine(cx, cy - ch, cx, cy + ch, loupeCrossPaint)
        loupeCrossPaint.color = android.graphics.Color.argb(180, 0, 0, 0)
        canvas.drawLine(cx - ch + 1f, cy + 1f, cx + ch + 1f, cy + 1f, loupeCrossPaint)

        // D-26: sample kernel rectangle in loupe space (shows 3×3 / 5×5 / … region).
        if (eyedropperSampleSize > 1 && content.width > 0 && content.height > 0) {
            val half = max(LOUPE_SRC_HALF_PX, eyedropperSampleSize).toFloat()
            val srcW = content.width.toFloat().coerceAtLeast(1f)
            val srcH = content.height.toFloat().coerceAtLeast(1f)
            val px = (2f * r) / srcW
            val py = (2f * r) / srcH
            val kernelHalf = eyedropperSampleSize / 2f
            // Content is centered on sample point ≈ half of capture.
            val kLeft = cx - kernelHalf * px
            val kTop = cy - kernelHalf * py
            val kRight = cx + (kernelHalf + 1f) * px
            val kBottom = cy + (kernelHalf + 1f) * py
            loupeCrossPaint.style = Paint.Style.STROKE
            loupeCrossPaint.strokeWidth = 2f
            loupeCrossPaint.color = android.graphics.Color.argb(230, 255, 214, 0)
            canvas.drawRect(kLeft, kTop, kRight, kBottom, loupeCrossPaint)
            loupeCrossPaint.style = Paint.Style.STROKE
            loupeCrossPaint.strokeWidth = 1.5f
        }

        // Color swatch + hex + sample size under the loupe.
        val swatchW = 72f
        val swatchH = 22f
        val swatchLeft = cx - swatchW / 2f
        val swatchTop = cy + r + 8f
        loupeSwatchPaint.color = loupeSampleColor or 0xFF000000.toInt()
        canvas.drawRoundRect(
            swatchLeft, swatchTop, swatchLeft + swatchW, swatchTop + swatchH,
            6f, 6f, loupeSwatchPaint
        )
        loupeInnerRingPaint.color = android.graphics.Color.argb(200, 255, 255, 255)
        canvas.drawRoundRect(
            swatchLeft, swatchTop, swatchLeft + swatchW, swatchTop + swatchH,
            6f, 6f, loupeInnerRingPaint
        )
        val hex = String.format("#%06X", 0xFFFFFF and loupeSampleColor)
        val sizeLabel = "${eyedropperSampleSize}×${eyedropperSampleSize}"
        canvas.drawText("$hex  $sizeLabel", cx, swatchTop + swatchH + 22f, loupeTextPaint)

        // Touch point indicator (where the sample is taken).
        loupeCrossPaint.color = android.graphics.Color.argb(220, 255, 255, 255)
        canvas.drawCircle(loupeScreenX, loupeScreenY, 5f, loupeCrossPaint)
        loupeInnerRingPaint.color = android.graphics.Color.argb(200, 0, 0, 0)
        canvas.drawCircle(loupeScreenX, loupeScreenY, 5f, loupeInnerRingPaint)
        // D-26: on-canvas kernel footprint (screen space approx).
        if (eyedropperSampleSize > 1) {
            val scale = getCurrentScale().coerceAtLeast(0.01f)
            val halfPx = (eyedropperSampleSize * 0.5f) * scale
            loupeCrossPaint.color = android.graphics.Color.argb(160, 255, 214, 0)
            loupeCrossPaint.strokeWidth = 1.5f
            canvas.drawRect(
                loupeScreenX - halfPx,
                loupeScreenY - halfPx,
                loupeScreenX + halfPx,
                loupeScreenY + halfPx,
                loupeCrossPaint
            )
        }
    }

    /**
     * Dreams-like camera silhouette:
     * - Soft dim outside the framing window (the "shot")
     * - Clear interior (full brightness art)
     * - No dashed ruler box; optional thin edge + grips only in Perform
     * Geometry matches [CameraMath.buildCameraMatrix] / export crop.
     */
    private fun drawCameraFrameOverlay(canvas: Canvas, stageRect: RectF) {
        val zoom = cameraPreviewZoom.coerceIn(CameraMath.MIN_ZOOM, CameraMath.MAX_ZOOM)
        val invZoom = 1f / zoom
        val cx = stageRect.centerX() + cameraPreviewPanX
        val cy = stageRect.centerY() + cameraPreviewPanY
        val halfW = stageRect.width() * 0.5f * invZoom
        val halfH = stageRect.height() * 0.5f * invZoom
        val rot = cameraPreviewRotationDeg
        val cos = if (abs(rot) > 0.01f) kotlin.math.cos(Math.toRadians(rot.toDouble())).toFloat() else 1f
        val sin = if (abs(rot) > 0.01f) kotlin.math.sin(Math.toRadians(rot.toDouble())).toFloat() else 0f
        val cornersX = floatArrayOf(-halfW, halfW, halfW, -halfW)
        val cornersY = floatArrayOf(-halfH, -halfH, halfH, halfH)
        cameraFramePath.reset()
        cameraFramePath.moveTo(
            cx + cornersX[0] * cos - cornersY[0] * sin,
            cy + cornersX[0] * sin + cornersY[0] * cos
        )
        for (i in 1..3) {
            cameraFramePath.lineTo(
                cx + cornersX[i] * cos - cornersY[i] * sin,
                cy + cornersX[i] * sin + cornersY[i] * cos
            )
        }
        cameraFramePath.close()

        // Silhouette: darken everything except the framing hole.
        if (cameraDimOutsideEnabled) {
            val wsW = workspaceWidth.takeIf { it > 0 }?.toFloat() ?: stageRect.width()
            val wsH = workspaceHeight.takeIf { it > 0 }?.toFloat() ?: stageRect.height()
            val pad = max(wsW, wsH) * 4f + 4096f
            cameraDimOuterPath.reset()
            cameraDimOuterPath.fillType = Path.FillType.EVEN_ODD
            cameraDimOuterPath.addRect(
                -pad, -pad, wsW + pad, wsH + pad,
                Path.Direction.CW
            )
            cameraDimOuterPath.addPath(cameraFramePath)
            canvas.drawPath(cameraDimOuterPath, cameraDimPaint)
        }

        viewportMatrix.getValues(viewportMatrixValues)
        val vScale = viewportMatrixValues[android.graphics.Matrix.MSCALE_X].coerceAtLeast(0.1f)

        // Subtle solid edge so the shot boundary is readable (not a dashed rule).
        val saved = cameraFramePaint.strokeWidth
        cameraFramePaint.color = android.graphics.Color.argb(
            if (cameraShowPerformChrome) 230 else 160,
            255, 255, 255
        )
        cameraFramePaint.strokeWidth = (1.25f / vScale).coerceIn(0.4f, 3f)
        canvas.drawPath(cameraFramePath, cameraFramePaint)
        cameraFramePaint.strokeWidth = saved

        // Corner grips only while performing (edit mode).
        if (cameraShowPerformChrome) {
            val handleR = CAME_HANDLE_RADIUS_PX / vScale
            handleStrokePaint.strokeWidth = (1.25f / vScale).coerceAtLeast(0.4f)
            for (i in 0..3) {
                val hx = cx + cornersX[i] * cos - cornersY[i] * sin
                val hy = cy + cornersX[i] * sin + cornersY[i] * cos
                handlePaint.color = android.graphics.Color.argb(240, 255, 255, 255)
                canvas.drawCircle(hx, hy, handleR, handlePaint)
                handleStrokePaint.color = android.graphics.Color.argb(200, 40, 40, 40)
                canvas.drawCircle(hx, hy, handleR, handleStrokePaint)
            }
            handleStrokePaint.color = android.graphics.Color.argb(220, 60, 150, 200)
            handleStrokePaint.strokeWidth = saved
        }
    }

    fun setCameraPreview(
        enabled: Boolean,
        panX: Float = 0f,
        panY: Float = 0f,
        zoom: Float = 1f,
        rotationDeg: Float = 0f
    ) {
        if (cameraPreviewEnabled == enabled &&
            cameraPreviewPanX == panX &&
            cameraPreviewPanY == panY &&
            cameraPreviewZoom == zoom &&
            cameraPreviewRotationDeg == rotationDeg
        ) {
            return
        }
        cameraPreviewEnabled = enabled
        cameraPreviewPanX = panX
        cameraPreviewPanY = panY
        cameraPreviewZoom = zoom
        cameraPreviewRotationDeg = rotationDeg
        invalidate()
    }

    /**
     * Applies a live Perform delta immediately on the view (same frame as
     * the touch) so the framing tracks the finger with no Compose lag, then
     * forwards the delta to the ViewModel for keyframe state.
     */
    fun applyCameraPerformDeltaLocal(
        dPanX: Float,
        dPanY: Float,
        zoomFactor: Float,
        dRotationDeg: Float
    ) {
        if (!cameraPreviewEnabled) {
            cameraPreviewEnabled = true
        }
        val zoomChanged = abs(zoomFactor - 1f) > 1e-6f
        val panChanged = abs(dPanX) > 1e-6f || abs(dPanY) > 1e-6f
        val rotChanged = abs(dRotationDeg) > 1e-6f
        if (!panChanged && !zoomChanged && !rotChanged) return
        cameraPreviewPanX += dPanX
        cameraPreviewPanY += dPanY
        cameraPreviewZoom = (cameraPreviewZoom * zoomFactor)
            .coerceIn(CameraMath.MIN_ZOOM, CameraMath.MAX_ZOOM)
        cameraPreviewRotationDeg += dRotationDeg
        cameraPerformDirty = true
        invalidate()
        onCameraPerformDelta?.invoke(dPanX, dPanY, zoomFactor, dRotationDeg)
    }

    private fun finishCameraPerformGesture(commit: Boolean) {
        if (commit && cameraPerformDirty) {
            onCameraPerformCommit?.invoke()
        }
        if (cameraPerformInsideFrame || cameraPerformDirty) {
            onCameraPerformGestureActive?.invoke(false)
        }
        cameraPerformDirty = false
        cameraPerformPointerActive = false
        cameraPerformInsideFrame = false
        cameraOutsideViewportNav = false
        cameraRotateAccumDeg = 0f
        cameraRotateCommitted = false
        viewportRotateActive = false
        viewportRotateCommitted = false
        viewportRotateAccumDeg = 0f
    }

    /**
     * Hit-test screen point against the current camera framing rect
     * (workspace → screen via viewport). Used so pan only works inside
     * the viewfinder; outside is viewport zoom/nav only.
     */
    private fun isScreenPointInsideCameraFrame(sx: Float, sy: Float): Boolean {
        if (!cameraPreviewEnabled && !isCameraPerformMode) return false
        val stageW = projectCanvasWidth.coerceAtLeast(1).toFloat()
        val stageH = projectCanvasHeight.coerceAtLeast(1).toFloat()
        val zoom = cameraPreviewZoom.coerceIn(CameraMath.MIN_ZOOM, CameraMath.MAX_ZOOM)
        val invZoom = 1f / zoom
        val halfW = stageW * 0.5f * invZoom
        val halfH = stageH * 0.5f * invZoom
        val winCx = stageLeft + stageW * 0.5f + cameraPreviewPanX
        val winCy = stageTop + stageH * 0.5f + cameraPreviewPanY
        // Screen → workspace
        val pts = floatArrayOf(sx, sy)
        inverseMatrix.mapPoints(pts)
        val lx = pts[0] - winCx
        val ly = pts[1] - winCy
        val rot = cameraPreviewRotationDeg
        // Un-rotate into frame-local axes
        val cos = if (abs(rot) > 0.01f) cos(Math.toRadians(rot.toDouble())).toFloat() else 1f
        val sin = if (abs(rot) > 0.01f) sin(Math.toRadians(rot.toDouble())).toFloat() else 0f
        val localX = lx * cos + ly * sin
        val localY = -lx * sin + ly * cos
        // Small padding so corner handles stay grabable
        val pad = (CAME_HANDLE_RADIUS_PX / getCurrentScale().coerceAtLeast(0.1f)) * 1.25f
        return abs(localX) <= halfW + pad && abs(localY) <= halfH + pad
    }

    private fun handleCameraPerformTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cameraPerformPointerActive = true
                cameraOutsideViewportNav = false
                cameraPerformDirty = false
                cameraPerformInsideFrame = isScreenPointInsideCameraFrame(event.x, event.y)
                cameraPerformLastX = event.x
                cameraPerformLastY = event.y
                cameraPerformLastSpan = 0f
                cameraPerformLastAngleDeg = 0f
                cameraRotateAccumDeg = 0f
                cameraRotateCommitted = false
                resetViewportRotateSession()
                if (cameraPerformInsideFrame) {
                    onCameraPerformGestureActive?.invoke(true)
                }
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount >= 2) {
                    val cx = (event.getX(0) + event.getX(1)) * 0.5f
                    val cy = (event.getY(0) + event.getY(1)) * 0.5f
                    cameraPerformLastSpan = cameraPointerSpan(event)
                    cameraPerformLastAngleDeg = cameraPointerAngleDeg(event)
                    cameraPerformLastX = cx
                    cameraPerformLastY = cy
                    lastPanFocusX = cx
                    lastPanFocusY = cy
                    lastTwoFingerSpan = cameraPerformLastSpan
                    cameraRotateAccumDeg = 0f
                    cameraRotateCommitted = false
                    resetViewportRotateSession()
                    lastViewportAngleDeg = cameraPerformLastAngleDeg
                    if (isCameraPerformPinchOnFrame(event)) {
                        cameraOutsideViewportNav = false
                        cameraPerformInsideFrame = true
                        cameraPerformPointerActive = true
                        onCameraPerformGestureActive?.invoke(true)
                    } else {
                        cameraOutsideViewportNav = true
                    }
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!cameraPerformPointerActive && !cameraOutsideViewportNav) return true
                if (event.pointerCount >= 2) {
                    val span = cameraPointerSpan(event)
                    val angle = cameraPointerAngleDeg(event)
                    val cx = (event.getX(0) + event.getX(1)) * 0.5f
                    val cy = (event.getY(0) + event.getY(1)) * 0.5f
                    if (cameraOutsideViewportNav) {
                        // Editor view only: pinch + pan. No twist — that was
                        // flipping the canvas while framing a shot.
                        applyViewportPinchScale(span, cx, cy)
                        viewportMatrix.postTranslate(cx - lastPanFocusX, cy - lastPanFocusY)
                        updateInverse()
                        lastPanFocusX = cx
                        lastPanFocusY = cy
                        invalidate()
                    } else {
                        applyCameraPinchDelta(span, angle, cx, cy)
                    }
                } else if (cameraPerformInsideFrame && !cameraOutsideViewportNav) {
                    val prev = screenToBitmap(cameraPerformLastX, cameraPerformLastY)
                    val now = screenToBitmap(event.x, event.y)
                    applyCameraPerformDeltaLocal(now.x - prev.x, now.y - prev.y, 1f, 0f)
                    cameraPerformLastX = event.x
                    cameraPerformLastY = event.y
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                finishCameraPerformGesture(commit = cameraPerformDirty)
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.pointerCount - 1 == 1) {
                    val idx = if (event.actionIndex == 0) 1 else 0
                    cameraPerformLastX = event.getX(idx)
                    cameraPerformLastY = event.getY(idx)
                    cameraPerformLastSpan = 0f
                    lastTwoFingerSpan = 0f
                    lastPanFocusX = cameraPerformLastX
                    lastPanFocusY = cameraPerformLastY
                    cameraRotateAccumDeg = 0f
                    cameraRotateCommitted = false
                }
                return true
            }
        }
        return true
    }

    private fun resetViewportRotateSession() {
        viewportRotateActive = false
        viewportRotateCommitted = false
        viewportRotateAccumDeg = 0f
    }

    /** True when this pinch should edit the camera frame, not the editor view. */
    private fun isCameraPerformPinchOnFrame(event: MotionEvent): Boolean {
        if (cameraPerformInsideFrame) return true
        if (event.pointerCount < 2) {
            return isScreenPointInsideCameraFrame(event.x, event.y)
        }
        val cx = (event.getX(0) + event.getX(1)) * 0.5f
        val cy = (event.getY(0) + event.getY(1)) * 0.5f
        return isScreenPointInsideCameraFrame(cx, cy) ||
            isScreenPointInsideCameraFrame(event.getX(0), event.getY(0)) ||
            isScreenPointInsideCameraFrame(event.getX(1), event.getY(1))
    }

    private fun applyCameraPinchDelta(span: Float, angle: Float, cx: Float, cy: Float) {
        var zoomFactor = 1f
        if (cameraPerformLastSpan > 8f && span > 8f) {
            zoomFactor = span / cameraPerformLastSpan
            if (abs(zoomFactor - 1f) < SCALE_FACTOR_DEADZONE) zoomFactor = 1f
        }
        var dRot = CameraMath.wrapDegrees(angle - cameraPerformLastAngleDeg)
        if (!cameraRotateCommitted) {
            cameraRotateAccumDeg += dRot
            if (abs(cameraRotateAccumDeg) < VIEWPORT_ROTATE_COMMIT_DEG) {
                dRot = 0f
            } else {
                cameraRotateCommitted = true
                dRot = cameraRotateAccumDeg
            }
        }
        val prevFocus = screenToBitmap(cameraPerformLastX, cameraPerformLastY)
        val focus = screenToBitmap(cx, cy)
        val stageCx = stageLeft + projectCanvasWidth.coerceAtLeast(1) * 0.5f
        val stageCy = stageTop + projectCanvasHeight.coerceAtLeast(1) * 0.5f
        val zoomedPan = CameraMath.panAfterZoomAroundFocus(
            panX = cameraPreviewPanX,
            panY = cameraPreviewPanY,
            zoom = cameraPreviewZoom,
            zoomFactor = zoomFactor,
            focusX = prevFocus.x,
            focusY = prevFocus.y,
            stageCenterX = stageCx,
            stageCenterY = stageCy
        )
        val dPanX = (zoomedPan.first - cameraPreviewPanX) + (focus.x - prevFocus.x)
        val dPanY = (zoomedPan.second - cameraPreviewPanY) + (focus.y - prevFocus.y)
        applyCameraPerformDeltaLocal(dPanX, dPanY, zoomFactor, dRot)
        cameraPerformLastSpan = span
        cameraPerformLastAngleDeg = angle
        cameraPerformLastX = cx
        cameraPerformLastY = cy
    }

    private fun cameraPointerSpan(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        val dx = event.getX(0) - event.getX(1)
        val dy = event.getY(0) - event.getY(1)
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    private fun cameraPointerAngleDeg(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        val dx = event.getX(1) - event.getX(0)
        val dy = event.getY(1) - event.getY(0)
        return Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat()
    }

    private fun drawLazyMouseGuide(canvas: Canvas) {
        val dx = lazyMouseRawX - lazyMouseTipX
        val dy = lazyMouseRawY - lazyMouseTipY
        val distanceSq = dx * dx + dy * dy
        // Skip tiny lags (< ~1.5 px) — the guide would just look like noise.
        if (distanceSq < 2.25f) return

        // Keep stroke width roughly constant in screen space across zoom.
        viewportMatrix.getValues(viewportMatrixValues)
        val vScale = viewportMatrixValues[android.graphics.Matrix.MSCALE_X].coerceAtLeast(0.1f)
        val savedStroke = lazyMouseGuidePaint.strokeWidth
        lazyMouseGuidePaint.strokeWidth = (2f / vScale).coerceIn(0.5f, 4f)

        lazyMouseGuidePath.reset()
        lazyMouseGuidePath.moveTo(lazyMouseTipX, lazyMouseTipY)
        lazyMouseGuidePath.lineTo(lazyMouseRawX, lazyMouseRawY)
        canvas.drawPath(lazyMouseGuidePath, lazyMouseGuidePaint)

        val tipRadius = (3.5f / vScale).coerceIn(1.5f, 6f)
        canvas.drawCircle(lazyMouseRawX, lazyMouseRawY, tipRadius, lazyMouseTipPaint)

        lazyMouseGuidePaint.strokeWidth = savedStroke
    }

    private fun updateLazyMouseGuide(rawX: Float, rawY: Float, tipX: Float, tipY: Float) {
        val lagActive = stabilizationAmount > 0.02f || smoothingAmount > 0.02f
        if (!lagActive) {
            clearLazyMouseGuide()
            return
        }
        lazyMouseGuideVisible = true
        lazyMouseRawX = rawX
        lazyMouseRawY = rawY
        lazyMouseTipX = tipX
        lazyMouseTipY = tipY
    }

    private fun clearLazyMouseGuide() {
        lazyMouseGuideVisible = false
    }

    private fun drawBitmapFit(canvas: Canvas, bitmap: Bitmap, paint: Paint?, dstRect: RectF) {
        if (bitmap.width.toFloat() == dstRect.width() && bitmap.height.toFloat() == dstRect.height()) {
            canvas.drawBitmap(bitmap, dstRect.left, dstRect.top, paint)
        } else {
            canvas.drawBitmap(bitmap, null, dstRect, paint)
        }
    }

    private fun drawPasteboardGrid(canvas: Canvas, artW: Float, artH: Float, stageRect: RectF) {
        val minorSpacing = 128
        val majorSpacing = 512

        var x = 0
        while (x <= artW.toInt()) {
            val paint = if (x % majorSpacing == 0) pasteboardGuideMajorPaint else pasteboardGuideMinorPaint
            val lineX = x.toFloat()
            if (lineX < stageRect.left || lineX > stageRect.right) {
                canvas.drawLine(lineX, 0f, lineX, artH, paint)
            } else {
                if (stageRect.top > 0f) {
                    canvas.drawLine(lineX, 0f, lineX, stageRect.top, paint)
                }
                if (stageRect.bottom < artH) {
                    canvas.drawLine(lineX, stageRect.bottom, lineX, artH, paint)
                }
            }
            x += minorSpacing
        }

        var y = 0
        while (y <= artH.toInt()) {
            val paint = if (y % majorSpacing == 0) pasteboardGuideMajorPaint else pasteboardGuideMinorPaint
            val lineY = y.toFloat()
            if (lineY < stageRect.top || lineY > stageRect.bottom) {
                canvas.drawLine(0f, lineY, artW, lineY, paint)
            } else {
                if (stageRect.left > 0f) {
                    canvas.drawLine(0f, lineY, stageRect.left, lineY, paint)
                }
                if (stageRect.right < artW) {
                    canvas.drawLine(stageRect.right, lineY, artW, lineY, paint)
                }
            }
            y += minorSpacing
        }
    }

    private fun drawWorkspaceLimit(canvas: Canvas, artW: Float, artH: Float) {
        val scale = getCurrentScale().coerceAtLeast(0.1f)
        val originalStroke = workspaceLimitPaint.strokeWidth
        workspaceLimitPaint.strokeWidth = 3f / scale
        canvas.drawRect(0f, 0f, artW, artH, workspaceLimitPaint)
        workspaceLimitPaint.strokeWidth = originalStroke
    }

    // ===== Touch Handling =====

    /** Pixels from bottom of view where touches should be ignored (timeline overlay area) */
    var excludeBottomPx: Float = 0f

    private fun isSelectionToolActive(): Boolean {
        return currentTool == DrawingTool.LASSO || currentTool == DrawingTool.TRANSFORM
    }

    private fun canCreateSelectionWithCurrentTool(): Boolean {
        return currentTool == DrawingTool.LASSO
    }

    /** Sprint5 D-15: alpha lock forces SRC_ATOP so paint only lands on opaque pixels. */
    private fun applyStrokeXferMode(paint: Paint) {
        if (layerAlphaLocked &&
            (currentTool == DrawingTool.PEN || currentTool == DrawingTool.BRUSH)
        ) {
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        } else {
            WorkspaceCompositor.applyLayerBlendMode(paint, strokeBlendMode)
        }
    }

    private fun isAdvancedTransformToolActive(): Boolean {
        return currentTool == DrawingTool.TRANSFORM
    }

    /** Sprint1 D-19: reject finger input shortly after stylus activity (palm rejection). */
    private fun shouldRejectPalmTouch(event: MotionEvent): Boolean {
        if (event.pointerCount != 1) return false
        val toolType = event.getToolType(0)
        if (toolType == MotionEvent.TOOL_TYPE_STYLUS || toolType == MotionEvent.TOOL_TYPE_ERASER) {
            return false
        }
        if (toolType != MotionEvent.TOOL_TYPE_FINGER) return false
        val elapsed = SystemClock.uptimeMillis() - lastStylusEventUptimeMs
        return lastStylusEventUptimeMs > 0L && elapsed in 0 until palmRejectionWindowMs
    }

    /**
     * Sprint1 D-19/D-20: track stylus uptime and temporary eraser override when the
     * inverted eraser tip or primary stylus button is active.
     */
    private fun trackStylusAndSideButton(event: MotionEvent) {
        val toolType = event.getToolType(0)
        if (toolType == MotionEvent.TOOL_TYPE_STYLUS || toolType == MotionEvent.TOOL_TYPE_ERASER) {
            lastStylusEventUptimeMs = SystemClock.uptimeMillis()
        }

        val wantsEraserOverride =
            toolType == MotionEvent.TOOL_TYPE_ERASER ||
                (event.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0

        // Apply override on DOWN; restore is deferred to after stroke/fill finish
        // (see ACTION_UP handlers) so the final segment still uses the override tool.
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            if (wantsEraserOverride &&
                currentTool != DrawingTool.ERASER &&
                currentTool != DrawingTool.FILL &&
                currentTool != DrawingTool.LASSO &&
                currentTool != DrawingTool.TRANSFORM
            ) {
                if (sideButtonToolOverride == null) {
                    toolBeforeSideButton = currentTool
                }
                sideButtonToolOverride = DrawingTool.ERASER
                currentTool = DrawingTool.ERASER
                updatePaint()
            }
        }
    }

    private fun restoreSideButtonToolIfNeeded() {
        val previous = toolBeforeSideButton ?: return
        if (sideButtonToolOverride == null) return
        currentTool = previous
        sideButtonToolOverride = null
        toolBeforeSideButton = null
        updatePaint()
    }

    private fun cancelQuickMenuArm() {
        quickMenuArmed = false
        mainHandler.removeCallbacks(quickMenuRunnable)
    }

    /** Sprint1 D-3: rebuild lasso path for geometric shapes from anchor → current. */
    private fun rebuildGeometricLassoPath(current: PointF) {
        val start = lassoAnchorBitmap
        lassoPath = Path()
        lassoPoints.clear()
        when (lassoShape) {
            LassoShape.RECTANGLE -> {
                val left = min(start.x, current.x)
                val top = min(start.y, current.y)
                val right = max(start.x, current.x)
                val bottom = max(start.y, current.y)
                lassoPath.addRect(left, top, right, bottom, Path.Direction.CW)
                lassoPoints.add(PointF(left, top))
                lassoPoints.add(PointF(right, top))
                lassoPoints.add(PointF(right, bottom))
                lassoPoints.add(PointF(left, bottom))
            }
            LassoShape.ELLIPSE -> {
                val left = min(start.x, current.x)
                val top = min(start.y, current.y)
                val right = max(start.x, current.x)
                val bottom = max(start.y, current.y)
                lassoPath.addOval(RectF(left, top, right, bottom), Path.Direction.CW)
                // Approximate bounds samples so captureSelection bbox works.
                lassoPoints.add(PointF(left, (top + bottom) * 0.5f))
                lassoPoints.add(PointF((left + right) * 0.5f, top))
                lassoPoints.add(PointF(right, (top + bottom) * 0.5f))
                lassoPoints.add(PointF((left + right) * 0.5f, bottom))
            }
            else -> Unit
        }
    }

    private fun beginLassoAt(bp: PointF) {
        lassoAnchorBitmap = PointF(bp.x, bp.y)
        polygonClosedThisStroke = false
        when (lassoShape) {
            LassoShape.FREEHAND, LassoShape.POLYGON -> {
                lassoPath = Path().apply { moveTo(bp.x, bp.y) }
                lassoPoints.clear()
                lassoPoints.add(PointF(bp.x, bp.y))
            }
            LassoShape.RECTANGLE, LassoShape.ELLIPSE -> {
                rebuildGeometricLassoPath(bp)
            }
        }
        isDrawingLasso = true
    }

    private fun updateLassoTo(bp: PointF) {
        when (lassoShape) {
            LassoShape.FREEHAND -> {
                lassoPath.lineTo(bp.x, bp.y)
                lassoPoints.add(PointF(bp.x, bp.y))
            }
            LassoShape.RECTANGLE, LassoShape.ELLIPSE -> {
                rebuildGeometricLassoPath(bp)
            }
            LassoShape.POLYGON -> {
                // Rubber-band edge from last committed vertex to cursor.
                if (lassoPoints.isEmpty()) {
                    beginLassoAt(bp)
                    return
                }
                lassoPath = Path()
                lassoPoints.forEachIndexed { index, point ->
                    if (index == 0) lassoPath.moveTo(point.x, point.y)
                    else lassoPath.lineTo(point.x, point.y)
                }
                lassoPath.lineTo(bp.x, bp.y)
            }
        }
    }

    /**
     * @return true if selection was captured (caller should stop further handling).
     */
    private fun finishLassoGesture(bp: PointF, wasTap: Boolean): Boolean {
        when (lassoShape) {
            LassoShape.FREEHAND, LassoShape.RECTANGLE, LassoShape.ELLIPSE -> {
                if (lassoShape != LassoShape.FREEHAND) {
                    rebuildGeometricLassoPath(bp)
                } else if (lassoPoints.size >= 2) {
                    // ensure last point
                    val last = lassoPoints.last()
                    if (hypot(last.x - bp.x, last.y - bp.y) > 0.5f) {
                        lassoPath.lineTo(bp.x, bp.y)
                        lassoPoints.add(PointF(bp.x, bp.y))
                    }
                }
                isDrawingLasso = false
                if (lassoPoints.size >= 3) {
                    onStrokeStarting?.invoke()
                    captureSelection()
                    invalidate()
                    return true
                }
                lassoPath = Path()
                lassoPoints.clear()
                invalidate()
                return true
            }
            LassoShape.POLYGON -> {
                if (lassoPoints.isEmpty()) {
                    isDrawingLasso = false
                    return true
                }
                val first = lassoPoints.first()
                val closeThreshold = 18f / getCurrentScale().coerceAtLeast(0.01f)
                val nearFirst = hypot(bp.x - first.x, bp.y - first.y) <= closeThreshold
                if (nearFirst && lassoPoints.size >= 3) {
                    // Close polygon
                    lassoPath = Path()
                    lassoPoints.forEachIndexed { index, point ->
                        if (index == 0) lassoPath.moveTo(point.x, point.y)
                        else lassoPath.lineTo(point.x, point.y)
                    }
                    lassoPath.close()
                    isDrawingLasso = false
                    polygonClosedThisStroke = true
                    onStrokeStarting?.invoke()
                    captureSelection()
                    invalidate()
                    return true
                }
                // Commit a vertex (tap or drag end). Avoid near-duplicates.
                val last = lassoPoints.last()
                if (hypot(bp.x - last.x, bp.y - last.y) > 2f || wasTap) {
                    if (hypot(bp.x - last.x, bp.y - last.y) > 1f) {
                        lassoPoints.add(PointF(bp.x, bp.y))
                    }
                }
                // Keep drawing open until closed near first point.
                lassoPath = Path()
                lassoPoints.forEachIndexed { index, point ->
                    if (index == 0) lassoPath.moveTo(point.x, point.y)
                    else lassoPath.lineTo(point.x, point.y)
                }
                isDrawingLasso = true
                invalidate()
                return true
            }
        }
    }

    /** D-36: mouse hover brush cursor (dispatched separately from onTouchEvent). */
    override fun onHoverEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_MOVE,
            MotionEvent.ACTION_HOVER_ENTER -> {
                hoverCursorVisible = true
                hoverScreenX = event.x
                hoverScreenY = event.y
                invalidate()
                return true
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                hoverCursorVisible = false
                invalidate()
                return true
            }
        }
        return super.onHoverEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Sprint1 D-19 / D-20: stylus tracking always (even for eyedropper finish paths).
        trackStylusAndSideButton(event)

        // Eyedropper must finish on lift even if the pointer ends in the timeline
        // exclusion zone or a palm-reject window would otherwise swallow the event.
        // Otherwise isEyedropperActive stays true with no finger down (sticky loupe).
        if (isEyedropperActive) {
            return handleEyedropperTouch(event)
        }

        // Canvas-mode reference: drag / pinch to move & scale when selected.
        if (handleReferenceCanvasTouch(event)) {
            return true
        }

        // Ignore touches in the bottom exclusion zone (timeline overlay area)
        if (excludeBottomPx > 0f && event.y > height - excludeBottomPx) {
            // Still disarm a pending long-press → eyedropper if the finger slid off.
            if (event.actionMasked == MotionEvent.ACTION_UP ||
                event.actionMasked == MotionEvent.ACTION_CANCEL
            ) {
                drawLongPressArmed = false
                mainHandler.removeCallbacks(drawLongPressRunnable)
            }
            return false
        }

        // Sprint1 D-19 / D-20: palm rejection, side-button tools
        if (shouldRejectPalmTouch(event)) {
            return true
        }

        // Camera Perform: pinch on the frame edits the camera; pinch
        // well outside only pans/zooms the editor view (no canvas twist).
        if (isCameraPerformMode) {
            return handleCameraPerformTouch(event)
        }

        if (fillInProgress) {
            return true
        }

        // ─── A dedicated flag so we push undo exactly once per stroke ───────────
        // (Path.isEmpty is always false after moveTo, so we track this separately)

        when (event.actionMasked) {

            // ─── FINGER DOWN ──────────────────────────────────────────────────────
            MotionEvent.ACTION_DOWN -> {
                // Prefer unbuffered input so stylus/finger MOVE events arrive
                // with minimal OS batching latency while drawing.
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    requestUnbufferedDispatch(event)
                }
                scaleDetector.onTouchEvent(event)
                activePointerCount = 1
                isPanZooming = false
                multiTouchMaxFingers = 1
                multiTouchMoved = false
                strokeUndoSaved = false
                lastStampRemainder = 0f
                strokeHasInitialStamp = false
                multiTouchStartX[0] = event.x
                multiTouchStartY[0] = event.y

                // Text layer: no paint/erase — only transform or re-open editor.
                if (textLayerPaintLocked && !isSelectionToolActive() && !isEyedropperActive) {
                    isDrawing = false
                    // Ensure transform mode so user can still scale/move.
                    if (!hasSelection) {
                        onTextEditRequested?.invoke()
                    }
                    return true
                }

                // LASSO: handle selection or start lasso path — must come before isDrawing
                if (isSelectionToolActive()) {
                    if (layerLocked && !isTextSelectionMode) return true
                    isDrawing = false
                    endSelectionMultiTransform()
                    pendingOutsideSelectionTouch = false
                    pendingOutsideSelectionMoved = false
                    if (hasSelection) {
                        val touchX = event.x
                        val touchY = event.y
                        val touchBitmap = screenToBitmap(touchX, touchY)
                        val touchInsideSelection = isScreenPointInsideSelection(touchX, touchY)
                        val hitHandle = findSelectionHandleAtScreen(touchX, touchY)
                        if (touchInsideSelection) {
                            // Text never uses free-deform mesh (stretch is axis-aligned + re-bake).
                            if (selectionTransformMode == CanvasSelectionTransformMode.FREE_DEFORM_4_POINT &&
                                !isTextSelectionMode
                            ) {
                                if (hitHandle != LassoHandle.NONE) {
                                    beginSelectionHandleTransform(hitHandle, touchBitmap)
                                    return true
                                }
                                beginSelectionHandleTransform(LassoHandle.MOVE, touchBitmap)
                                return true
                            }
                            when {
                                hitHandle == LassoHandle.PIVOT -> {
                                    beginSelectionHandleTransform(hitHandle, touchBitmap)
                                    return true
                                }
                                hitHandle == LassoHandle.ROTATE &&
                                    isTouchInsideVisualHandleZone(LassoHandle.ROTATE, touchX, touchY) -> {
                                    beginSelectionHandleTransform(hitHandle, touchBitmap)
                                    return true
                                }
                                hitHandle == LassoHandle.SCALE &&
                                    isTouchInsideVisualHandleZone(LassoHandle.SCALE, touchX, touchY) -> {
                                    beginSelectionHandleTransform(hitHandle, touchBitmap)
                                    return true
                                }
                                // Text: corners = free aspect; mids = axis stretch (crisp re-bake on up).
                                isTextSelectionMode && (
                                    hitHandle == LassoHandle.TOP_LEFT ||
                                        hitHandle == LassoHandle.TOP_RIGHT ||
                                        hitHandle == LassoHandle.BOTTOM_LEFT ||
                                        hitHandle == LassoHandle.BOTTOM_RIGHT ||
                                        hitHandle == LassoHandle.TOP ||
                                        hitHandle == LassoHandle.RIGHT ||
                                        hitHandle == LassoHandle.BOTTOM ||
                                        hitHandle == LassoHandle.LEFT
                                    ) -> {
                                    textSelectionBodyTapCandidate = false
                                    beginSelectionHandleTransform(hitHandle, touchBitmap)
                                    return true
                                }
                            }
                            // Body touch: may become MOVE drag or single-tap to edit.
                            textSelectionBodyTapCandidate = isTextSelectionMode
                            textSelectionTapStartX = touchX
                            textSelectionTapStartY = touchY
                            beginSelectionHandleTransform(LassoHandle.MOVE, touchBitmap)
                            return true
                        }
                        if (hitHandle != LassoHandle.NONE) {
                            beginSelectionHandleTransform(hitHandle, touchBitmap)
                            return true
                        }
                        if (canCreateSelectionWithCurrentTool()) {
                            pendingOutsideSelectionTouch = true
                            pendingOutsideSelectionMoved = false
                            pendingOutsideSelectionStartBitmap = PointF(touchBitmap.x, touchBitmap.y)
                            pendingOutsideSelectionStartScreen = PointF(touchX, touchY)
                        }
                        return true
                    }
                    val bp = screenToBitmap(event.x, event.y)
                    if (canCreateSelectionWithCurrentTool()) {
                        // Sprint1 D-3: polygon can continue across multi-tap gestures.
                        if (lassoShape == LassoShape.POLYGON && isDrawingLasso && lassoPoints.isNotEmpty()) {
                            // continue open polygon — rubber band on MOVE, vertex on UP
                        } else {
                            beginLassoAt(bp)
                        }
                    }
                    return true
                }

                pendingOutsideSelectionTouch = false
                pendingOutsideSelectionMoved = false

                // FILL: solid tap-fill or gradient drag (D-18)
                if (currentTool == DrawingTool.FILL) {
                    if (layerLocked) return true
                    isDrawing = false
                    val bp = screenToBitmap(event.x, event.y)
                    if (fillStyle != FillStyle.SOLID) {
                        gradientDragging = true
                        gradientStartX = bp.x
                        gradientStartY = bp.y
                        gradientEndX = bp.x
                        gradientEndY = bp.y
                    }
                    return true
                }

                // Sprint5 D-17: magic wand — select on UP
                if (currentTool == DrawingTool.MAGIC_WAND) {
                    if (layerLocked) return true
                    isDrawing = false
                    return true
                }

                if (layerLocked) {
                    isDrawing = false
                    return true
                }

                // D-28: Bézier pen — tap places nodes; double-tap near first commits.
                if (bezierPenMode && currentTool == DrawingTool.PEN) {
                    if (layerLocked) return true
                    val bp = screenToBitmap(event.x, event.y)
                    handleBezierPenTap(bp.x, bp.y)
                    return true
                }

                // PEN / BRUSH / ERASER / SMUDGE: start stroke
                val bp = screenToBitmap(event.x, event.y)
                val pressure = resolvePressure(event)
                isDrawing = true
                currentPath = Path()
                currentPath.moveTo(bp.x, bp.y)
                lastDrawX = bp.x
                lastDrawY = bp.y
                lastRawDrawX = bp.x
                lastRawDrawY = bp.y
                lastDrawPressure = pressure
                beginVectorSample(bp.x, bp.y, pressure)
                strokeSmoothPoints.clear()
                strokeSmoothPoints.add(
                    com.animation.libelulart.model.StrokePathMath.Pt(bp.x, bp.y)
                )
                // D-37: arm long-press → eyedropper while drawing
                drawLongPressArmed = true
                drawLongPressX = event.x
                drawLongPressY = event.y
                mainHandler.removeCallbacks(drawLongPressRunnable)
                mainHandler.postDelayed(drawLongPressRunnable, 450L)
                hoverCursorVisible = false
                return true
            }

            // ─── SECOND FINGER DOWN ───────────────────────────────────────────────
            MotionEvent.ACTION_POINTER_DOWN -> {
                activePointerCount = event.pointerCount
                multiTouchMaxFingers = maxOf(multiTouchMaxFingers, event.pointerCount)
                val pIdx = event.actionIndex
                if (pIdx < 5) {
                    multiTouchStartX[pIdx] = event.getX(pIdx)
                    multiTouchStartY[pIdx] = event.getY(pIdx)
                }
                // Cancel any in-progress single-finger action. A second finger
                // after the first finger already slid is navigation, not a tap-undo.
                if (isDrawing) { isDrawing = false; currentPath.reset() }
                val firstFingerTravelSq = let {
                    val dx = event.getX(0) - multiTouchStartX.getOrElse(0) { event.getX(0) }
                    val dy = event.getY(0) - multiTouchStartY.getOrElse(0) { event.getY(0) }
                    dx * dx + dy * dy
                }
                if (firstFingerTravelSq > TWO_FINGER_MOVED_PX * TWO_FINGER_MOVED_PX) {
                    multiTouchMoved = true
                }
                // Keep open polygon across multi-touch cancel only for freehand/geo.
                if (isDrawingLasso && lassoShape != LassoShape.POLYGON) {
                    isDrawingLasso = false
                    lassoPath = Path()
                    lassoPoints.clear()
                }
                if (pendingOutsideSelectionTouch) {
                    pendingOutsideSelectionTouch = false
                    pendingOutsideSelectionMoved = false
                    multiTouchMoved = true
                }
                strokeHasInitialStamp = false
                lastStampRemainder = 0f
                if (currentTool == DrawingTool.LASSO && hasSelection && beginSelectionMultiTransform(event)) {
                    multiTouchMoved = true
                    isPanZooming = false
                    return true
                }
                endSelectionMultiTransform()
                activeHandle = LassoHandle.NONE
                // Re-seed every live pointer so a first-finger slide does not
                // leak into pan/rotate/tap classification.
                for (i in 0 until minOf(event.pointerCount, 5)) {
                    multiTouchStartX[i] = event.getX(i)
                    multiTouchStartY[i] = event.getY(i)
                }
                twoFingerGestureMode = TwoFingerGestureMode.UNDECIDED
                if (event.pointerCount >= 2) {
                    twoFingerDownTimeMs = event.eventTime
                }
                isPanZooming = true
                lastPanFocusX = getFocusX(event)
                lastPanFocusY = getFocusY(event)
                // D-29: seed twist rotation from current finger pair.
                viewportRotateActive = false
                viewportRotateCommitted = false
                viewportRotateAccumDeg = 0f
                if (event.pointerCount >= 2) {
                    lastViewportAngleDeg = pointerAngleDeg(event)
                    viewportRotateActive = true
                    lastTwoFingerSpan = twoFingerSpan(event)
                } else {
                    lastTwoFingerSpan = 0f
                }
                // U-12: arm radial menu on two-finger hold without movement.
                if (event.pointerCount == 2) {
                    quickMenuArmed = true
                    quickMenuFired = false
                    mainHandler.removeCallbacks(quickMenuRunnable)
                    mainHandler.postDelayed(quickMenuRunnable, QUICK_MENU_HOLD_MS)
                } else {
                    cancelQuickMenuArm()
                }
                scaleDetector.onTouchEvent(event)
                return true
            }

            // ─── MOVE ─────────────────────────────────────────────────────────────
            MotionEvent.ACTION_MOVE -> {
                if (gradientDragging && currentTool == DrawingTool.FILL && event.pointerCount == 1) {
                    val bp = screenToBitmap(event.x, event.y)
                    gradientEndX = bp.x
                    gradientEndY = bp.y
                    invalidate()
                    return true
                }
                if (isSelectionMultiTransforming && event.pointerCount >= 2) {
                    if (updateSelectionMultiTransform(event)) {
                        return true
                    }
                    endSelectionMultiTransform()
                }
                if (pendingOutsideSelectionTouch && event.pointerCount == 1) {
                    val dx = event.x - pendingOutsideSelectionStartScreen.x
                    val dy = event.y - pendingOutsideSelectionStartScreen.y
                    if (!pendingOutsideSelectionMoved && (dx * dx + dy * dy) > (tapThreshold * tapThreshold)) {
                        pendingOutsideSelectionMoved = true
                        if (hasSelection) {
                            stampSelection()
                        }
                        val start = PointF(
                            pendingOutsideSelectionStartBitmap.x,
                            pendingOutsideSelectionStartBitmap.y
                        )
                        val now = screenToBitmap(event.x, event.y)
                        beginLassoAt(start)
                        updateLassoTo(now)
                        pendingOutsideSelectionTouch = false
                        invalidate()
                        return true
                    }
                    return true
                }
                if (isPanZooming && event.pointerCount >= 2) {
                    // U-12: if radial already opened, swallow rest of this multi-touch.
                    if (quickMenuFired) {
                        return true
                    }
                    for (i in 0 until minOf(event.pointerCount, 5)) {
                        val dx = event.getX(i) - multiTouchStartX.getOrElse(i) { event.getX(i) }
                        val dy = event.getY(i) - multiTouchStartY.getOrElse(i) { event.getY(i) }
                        if (dx*dx + dy*dy > TWO_FINGER_MOVED_PX * TWO_FINGER_MOVED_PX) {
                            multiTouchMoved = true
                            cancelQuickMenuArm()
                        }
                    }
                    val fx = getFocusX(event)
                    val fy = getFocusY(event)
                    val focusDx = fx - lastPanFocusX
                    val focusDy = fy - lastPanFocusY

                    if (event.pointerCount == 2 && twoFingerGestureMode == TwoFingerGestureMode.UNDECIDED) {
                        val startFx =
                            (multiTouchStartX[0] + multiTouchStartX.getOrElse(1) { multiTouchStartX[0] }) * 0.5f
                        val startFy =
                            (multiTouchStartY[0] + multiTouchStartY.getOrElse(1) { multiTouchStartY[0] }) * 0.5f
                        val startSpan = hypot(
                            multiTouchStartX[0] - multiTouchStartX.getOrElse(1) { multiTouchStartX[0] },
                            multiTouchStartY[0] - multiTouchStartY.getOrElse(1) { multiTouchStartY[0] }
                        )
                        val nowSpan = hypot(
                            event.getX(0) - event.getX(1),
                            event.getY(0) - event.getY(1)
                        )
                        val spanDelta = abs(nowSpan - startSpan)
                        val travelFromStart = hypot(fx - startFx, fy - startFy)
                        val startAngle = atan2(
                            multiTouchStartY.getOrElse(1) { multiTouchStartY[0] } - multiTouchStartY[0],
                            multiTouchStartX.getOrElse(1) { multiTouchStartX[0] } - multiTouchStartX[0]
                        )
                        val nowAngle = atan2(
                            event.getY(1) - event.getY(0),
                            event.getX(1) - event.getX(0)
                        )
                        var dAngleDeg = Math.toDegrees((nowAngle - startAngle).toDouble()).toFloat()
                        if (dAngleDeg > 180f) dAngleDeg -= 360f
                        if (dAngleDeg < -180f) dAngleDeg += 360f
                        if (travelFromStart >= TWO_FINGER_MOVED_PX ||
                            abs(dAngleDeg) > 8f ||
                            spanDelta > TWO_FINGER_PINCH_COMMIT_PX
                        ) {
                            multiTouchMoved = true
                            cancelQuickMenuArm()
                            twoFingerGestureMode = TwoFingerGestureMode.PAN_ZOOM
                        }
                    }

                    // D-29: two-finger twist → rotate viewport around focus.
                    applyViewportPinchScale(twoFingerSpan(event), fx, fy)
                    applyViewportRotationDelta(event, fx, fy)
                    viewportMatrix.postTranslate(focusDx, focusDy)
                    updateInverse()
                    lastPanFocusX = fx; lastPanFocusY = fy
                    invalidate(); return true
                }

                // Pen/brush/eraser stroke
                if (isDrawing && event.pointerCount == 1) {
                    // D-37: cancel long-press if finger moves
                    val moveDx = event.x - drawLongPressX
                    val moveDy = event.y - drawLongPressY
                    if (moveDx * moveDx + moveDy * moveDy > tapThreshold * tapThreshold) {
                        drawLongPressArmed = false
                        mainHandler.removeCallbacks(drawLongPressRunnable)
                    }
                    if (!strokeUndoSaved) {
                        onStrokeStarting?.invoke()
                        strokeUndoSaved = true
                    }
                    val rawPoint = screenToBitmap(event.x, event.y)
                    val filteredPoint = filteredStrokePoint(rawPoint.x, rawPoint.y)
                    val pressure = ((lastDrawPressure + resolvePressure(event)) / 2f).coerceIn(0.05f, 1f)

                    // Skip only true micro-jitter; densify handles long jumps.
                    val dist = hypot(filteredPoint.x - lastDrawX, filteredPoint.y - lastDrawY)
                    if (dist < pathSimplifyMinDistancePx) {
                        lastRawDrawX = rawPoint.x
                        lastRawDrawY = rawPoint.y
                        updateLazyMouseGuide(
                            rawX = rawPoint.x,
                            rawY = rawPoint.y,
                            tipX = lastDrawX,
                            tipY = lastDrawY
                        )
                        invalidate(); return true
                    }

                    // Adaptive densify (Catmull/linear) so fast strokes stay smooth.
                    drawStrokeTo(filteredPoint.x, filteredPoint.y, pressure)
                    appendVectorSample(filteredPoint.x, filteredPoint.y, pressure)

                    currentPath = Path().apply { moveTo(filteredPoint.x, filteredPoint.y) }
                    lastRawDrawX = rawPoint.x
                    lastRawDrawY = rawPoint.y
                    lastDrawX = filteredPoint.x
                    lastDrawY = filteredPoint.y
                    lastDrawPressure = pressure
                    updateLazyMouseGuide(
                        rawX = rawPoint.x,
                        rawY = rawPoint.y,
                        tipX = filteredPoint.x,
                        tipY = filteredPoint.y
                    )
                    invalidate(); return true
                }

                // Lasso draw (Sprint1 D-3 geometric variants)
                if (isDrawingLasso && event.pointerCount == 1) {
                    val bp = screenToBitmap(event.x, event.y)
                    updateLassoTo(bp)
                    invalidate(); return true
                }

                // Transform handle — all math in bitmap space
                if (hasSelection && activeHandle != LassoHandle.NONE && event.pointerCount == 1) {
                    val bmpNow = screenToBitmap(event.x, event.y)
                    applyActiveHandleTransform(bmpNow)
                    return true
                }
            }

            // ─── FINGER UP ───────────────────────────────────────────────────────
            MotionEvent.ACTION_POINTER_UP -> {
                activePointerCount = event.pointerCount - 1
                cancelQuickMenuArm()
                scaleDetector.onTouchEvent(event)
                // D-29: re-seed twist when a finger lifts mid-gesture.
                viewportRotateActive = false
                if (isSelectionMultiTransforming) {
                    endSelectionMultiTransform()
                }
                if (quickMenuFired) {
                    // Keep swallowing until full lift.
                    if (activePointerCount <= 0) quickMenuFired = false
                    return true
                }
                if (isPanZooming && activePointerCount >= 2) {
                    lastPanFocusX = getFocusXExcluding(event, event.actionIndex)
                    lastPanFocusY = getFocusYExcluding(event, event.actionIndex)
                    lastTwoFingerSpan = 0f
                    if (activePointerCount >= 2) {
                        lastViewportAngleDeg = pointerAngleDeg(event)
                        viewportRotateActive = true
                    }
                } else {
                    isPanZooming = false
                    lastTwoFingerSpan = 0f
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                cancelQuickMenuArm()
                quickMenuFired = false
                viewportRotateActive = false
                scaleDetector.onTouchEvent(event)
                if (isSelectionMultiTransforming) {
                    endSelectionMultiTransform()
                }
                // Text: re-bake after scale/stretch/rotate (quality). Pure MOVE keeps
                // the floating selection matrix so drag stays precise. Single-tap
                // on body (no drag) opens the editor.
                if (isTextSelectionMode &&
                    hasSelection &&
                    activeHandle != LassoHandle.NONE &&
                    activeHandle != LassoHandle.PIVOT
                ) {
                    val handle = activeHandle
                    activeHandle = LassoHandle.NONE
                    if (handle == LassoHandle.MOVE && textSelectionBodyTapCandidate) {
                        val dx = event.x - textSelectionTapStartX
                        val dy = event.y - textSelectionTapStartY
                        if (hypot(dx, dy) <= textTapSlopPx) {
                            textSelectionBodyTapCandidate = false
                            onTextEditRequested?.invoke()
                            activePointerCount = 0
                            isPanZooming = false
                            multiTouchMaxFingers = 0
                            multiTouchMoved = false
                            return true
                        }
                    }
                    textSelectionBodyTapCandidate = false
                    val needsCrispRebake = handle == LassoHandle.SCALE ||
                        handle == LassoHandle.ROTATE ||
                        handle == LassoHandle.TOP_LEFT ||
                        handle == LassoHandle.TOP_RIGHT ||
                        handle == LassoHandle.BOTTOM_LEFT ||
                        handle == LassoHandle.BOTTOM_RIGHT ||
                        handle == LassoHandle.TOP ||
                        handle == LassoHandle.RIGHT ||
                        handle == LassoHandle.BOTTOM ||
                        handle == LassoHandle.LEFT
                    if (needsCrispRebake) {
                        stampSelection(forceTextCrispRebake = true)
                    }
                    // MOVE: leave selection floating — matrix already has the translate.
                    activePointerCount = 0
                    isPanZooming = false
                    multiTouchMaxFingers = 0
                    multiTouchMoved = false
                    return true
                }
                if (activeHandle != LassoHandle.NONE) {
                    activeHandle = LassoHandle.NONE
                }
                if (pendingOutsideSelectionTouch) {
                    if (hasSelection) {
                        stampSelection()
                    }
                    pendingOutsideSelectionTouch = false
                    pendingOutsideSelectionMoved = false
                    activePointerCount = 0; isPanZooming = false
                    multiTouchMaxFingers = 0; multiTouchMoved = false
                    return true
                }
                // Lasso close (Sprint1 D-3 freehand/rect/ellipse/polygon)
                if (isDrawingLasso) {
                    val bp = screenToBitmap(event.x, event.y)
                    val wasTap = !multiTouchMoved
                    finishLassoGesture(bp, wasTap = wasTap)
                    activePointerCount = 0; isPanZooming = false
                    multiTouchMaxFingers = 0; multiTouchMoved = false
                    twoFingerGestureMode = TwoFingerGestureMode.UNDECIDED
                    return true
                }
                // Handle release
                if (hasSelection && activeHandle != LassoHandle.NONE) {
                    activeHandle = LassoHandle.NONE
                    activePointerCount = 0; isPanZooming = false
                    multiTouchMaxFingers = 0; multiTouchMoved = false
                    return true
                }
                // Fill: solid flood or gradient along drag (D-18)
                if (currentTool == DrawingTool.FILL && multiTouchMaxFingers == 1) {
                    if (layerLocked) {
                        gradientDragging = false
                        return true
                    }
                    val bp = screenToBitmap(event.x, event.y)
                    if (fillStyle != FillStyle.SOLID && gradientDragging) {
                        gradientEndX = bp.x
                        gradientEndY = bp.y
                        gradientDragging = false
                        val dist = hypot(gradientEndX - gradientStartX, gradientEndY - gradientStartY)
                        if (dist >= 4f) {
                            applyGradientFill(gradientStartX, gradientStartY, gradientEndX, gradientEndY)
                        }
                    } else {
                        val stageRect = Rect(
                            stageLeft,
                            stageTop,
                            stageLeft + projectCanvasWidth,
                            stageTop + projectCanvasHeight
                        )
                        val raster = currentLayerRaster
                        if (raster != null) {
                            startAsyncFill(raster, bp.x.toInt(), bp.y.toInt(), stageRect)
                        }
                    }
                    activePointerCount = 0; isPanZooming = false
                    multiTouchMaxFingers = 0; multiTouchMoved = false
                    restoreSideButtonToolIfNeeded()
                    return true
                }

                // Magic wand (D-17)
                if (currentTool == DrawingTool.MAGIC_WAND && multiTouchMaxFingers == 1) {
                    if (layerLocked) return true
                    val bp = screenToBitmap(event.x, event.y)
                    onStrokeStarting?.invoke()
                    captureMagicWandSelection(bp.x.toInt(), bp.y.toInt())
                    notifyDrawingFinished()
                    activePointerCount = 0; isPanZooming = false
                    multiTouchMaxFingers = 0; multiTouchMoved = false
                    restoreSideButtonToolIfNeeded()
                    return true
                }
                // Finish stroke
                if (isDrawing) {
                    if (!strokeUndoSaved) {
                        onStrokeStarting?.invoke()
                        strokeUndoSaved = true
                    }
                    val bp = screenToBitmap(event.x, event.y)
                    val filteredEndPoint = filteredStrokePoint(bp.x, bp.y, finishing = true)
                    // BUG-BR.2: MotionEvent.ACTION_UP often reports pressure=0
                    // or a stale value on stylus lift (per Android docs the
                    // pressure of an UP event is implementation-defined and
                    // frequently 0 for S-Pen / Bluetooth styli). Averaging
                    // that garbage with the last seen pressure produced a
                    // taper-to-thin artifact at every stroke end, visible as
                    // a faint "tail". Use lastDrawPressure as the canonical
                    // end pressure and only blend in the UP reading when it
                    // is meaningfully nonzero — keeps the natural lift-off
                    // without introducing the thin tail.
                    val upPressure = resolvePressure(event).takeIf { it > 0.1f }
                    val endPressure = (
                        if (upPressure != null) (lastDrawPressure + upPressure) * 0.5f
                        else lastDrawPressure
                    ).coerceIn(0.05f, 1f)
                    // Densify the final segment so lift-off stays smooth.
                    val tipBeforeEndX = lastDrawX
                    val tipBeforeEndY = lastDrawY
                    drawStrokeTo(filteredEndPoint.x, filteredEndPoint.y, endPressure)
                    lastDrawX = filteredEndPoint.x
                    lastDrawY = filteredEndPoint.y
                    lastDrawPressure = endPressure
                    if (hasCustomTexture() || effectiveBrushSpacing() > 0f) {
                        val paint = createDynamicPaint(endPressure)
                        val stampAngle = atan2(
                            filteredEndPoint.y - tipBeforeEndY,
                            filteredEndPoint.x - tipBeforeEndX
                        )
                        currentLayerRaster?.let { raster ->
                            drawStamp(
                                raster,
                                filteredEndPoint.x,
                                filteredEndPoint.y,
                                paint,
                                stampAngle
                            )
                        }
                    }
                    isDrawing = false
                    clearLazyMouseGuide()
                    invalidate()
                    notifyDrawingFinished()
                    lastStampRemainder = 0f
                    strokeHasInitialStamp = false
                    restoreSideButtonToolIfNeeded()
                } else if (multiTouchMaxFingers >= 2) {
                    val tapDurationMs = event.eventTime - twoFingerDownTimeMs
                    if (!multiTouchMoved &&
                        twoFingerGestureMode != TwoFingerGestureMode.PAN_ZOOM &&
                        tapDurationMs <= TWO_FINGER_TAP_MAX_MS
                    ) {
                        if (multiTouchMaxFingers == 2) onUndoRequested?.invoke()
                        else if (multiTouchMaxFingers >= 3) onRedoRequested?.invoke()
                    }
                }
                activePointerCount = 0; isPanZooming = false
                multiTouchMaxFingers = 0; multiTouchMoved = false
                twoFingerGestureMode = TwoFingerGestureMode.UNDECIDED
                twoFingerDownTimeMs = 0L
                // Restore side-button tool if no stroke was drawn this gesture.
                if (!isDrawing) restoreSideButtonToolIfNeeded()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                cancelQuickMenuArm()
                quickMenuFired = false
                scaleDetector.onTouchEvent(event)
                isDrawing = false
                // Keep open polygon path so user can continue after an accidental cancel.
                if (lassoShape != LassoShape.POLYGON) {
                    isDrawingLasso = false
                    lassoPath = Path()
                    lassoPoints.clear()
                }
                isPanZooming = false; activePointerCount = 0
                activeHandle = LassoHandle.NONE
                endSelectionMultiTransform()
                pendingOutsideSelectionTouch = false
                pendingOutsideSelectionMoved = false
                lastStampRemainder = 0f
                strokeHasInitialStamp = false
                multiTouchMaxFingers = 0
                multiTouchMoved = false
                twoFingerGestureMode = TwoFingerGestureMode.UNDECIDED
                twoFingerDownTimeMs = 0L
                restoreSideButtonToolIfNeeded()
                clearLazyMouseGuide()
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    /** Average X of all pointers */
    private fun getFocusX(event: MotionEvent): Float {
        var sum = 0f
        for (i in 0 until event.pointerCount) sum += event.getX(i)
        return sum / event.pointerCount
    }

    /** Average Y of all pointers */
    private fun getFocusY(event: MotionEvent): Float {
        var sum = 0f
        for (i in 0 until event.pointerCount) sum += event.getY(i)
        return sum / event.pointerCount
    }

    /** Average X excluding a specific pointer index (for finger-up recalc) */
    private fun getFocusXExcluding(event: MotionEvent, excludeIndex: Int): Float {
        var sum = 0f
        var count = 0
        for (i in 0 until event.pointerCount) {
            if (i != excludeIndex) { sum += event.getX(i); count++ }
        }
        return if (count > 0) sum / count else event.x
    }

    /** Average Y excluding a specific pointer index */
    private fun getFocusYExcluding(event: MotionEvent, excludeIndex: Int): Float {
        var sum = 0f
        var count = 0
        for (i in 0 until event.pointerCount) {
            if (i != excludeIndex) { sum += event.getY(i); count++ }
        }
        return if (count > 0) sum / count else event.y
    }

    /**
     * Extracts the lasso region into a floating selection.
     * Sprint5 D-16: [selectionCombineMode] controls replace/add/subtract/intersect.
     */
    private fun captureSelection() {
        if (lassoPoints.size < 3) return
        val raster = currentLayerRaster ?: return
        val piece = extractLassoPiece(raster) ?: return
        when (selectionCombineMode) {
            SelectionCombineMode.REPLACE -> {
                // Commit any existing float so replace does not discard pixels.
                if (hasSelection) stampSelection()
                installFloatingSelection(piece.bitmap, piece.left, piece.top)
                raster.clearPath(
                    path = lassoPath,
                    bounds = RectF(
                        piece.left.toFloat(),
                        piece.top.toFloat(),
                        (piece.left + piece.bitmap.width).toFloat(),
                        (piece.top + piece.bitmap.height).toFloat()
                    )
                )
            }
            SelectionCombineMode.ADD -> {
                if (!hasSelection) {
                    installFloatingSelection(piece.bitmap, piece.left, piece.top)
                } else {
                    mergeFloatingSelection(piece.bitmap, piece.left, piece.top)
                }
                raster.clearPath(
                    path = lassoPath,
                    bounds = RectF(
                        piece.left.toFloat(),
                        piece.top.toFloat(),
                        (piece.left + piece.bitmap.width).toFloat(),
                        (piece.top + piece.bitmap.height).toFloat()
                    )
                )
            }
            SelectionCombineMode.SUBTRACT -> {
                if (!hasSelection) {
                    if (!piece.bitmap.isRecycled) piece.bitmap.recycle()
                } else {
                    subtractFromFloatingSelection(piece.bitmap, piece.left, piece.top)
                    // Pixels removed from selection stay on the layer (not cut).
                    if (!piece.bitmap.isRecycled) piece.bitmap.recycle()
                }
            }
            SelectionCombineMode.INTERSECT -> {
                if (!hasSelection) {
                    if (!piece.bitmap.isRecycled) piece.bitmap.recycle()
                } else {
                    intersectFloatingSelection(piece.left, piece.top, piece.bitmap.width, piece.bitmap.height)
                    if (!piece.bitmap.isRecycled) piece.bitmap.recycle()
                }
            }
        }
        hasSelection = selectionBitmap != null &&
            !(selectionBitmap?.isRecycled ?: true)
        if (!hasSelection) {
            clearSelection()
        } else {
            selectionTransformMode = CanvasSelectionTransformMode.NORMAL
            notifySelectionStateChanged()
            notifySelectionBoundsChanged()
        }
        lassoPoints.clear()
        lassoPath = Path()
        polygonClosedThisStroke = false
    }

    private data class LassoPiece(val bitmap: Bitmap, val left: Int, val top: Int)

    private fun extractLassoPiece(raster: TiledLayerRaster): LassoPiece? {
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
        var maxX = Float.MIN_VALUE; var maxY = Float.MIN_VALUE
        for (p in lassoPoints) {
            if (p.x < minX) minX = p.x; if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x; if (p.y > maxY) maxY = p.y
        }
        val left = (minX - 1f).coerceIn(0f, workspaceWidth.toFloat()).toInt()
        val top = (minY - 1f).coerceIn(0f, workspaceHeight.toFloat()).toInt()
        val right = (maxX + 1f).coerceIn(0f, workspaceWidth.toFloat()).toInt()
        val bottom = (maxY + 1f).coerceIn(0f, workspaceHeight.toFloat()).toInt()
        val w = (right - left).coerceAtLeast(1)
        val h = (bottom - top).coerceAtLeast(1)
        val selBitmap = raster.snapshot(Rect(left, top, right, bottom))
        val localPath = Path(lassoPath).also { it.offset(-left.toFloat(), -top.toFloat()) }
        val maskedBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val maskedCanvas = Canvas(maskedBitmap)
        maskedCanvas.drawBitmap(selBitmap, 0f, 0f, null)
        val alphaMask = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val alphaCanvas = Canvas(alphaMask)
        val pathFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = android.graphics.Color.WHITE
        }
        alphaCanvas.drawPath(localPath, pathFillPaint)
        val dstInPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        maskedCanvas.drawBitmap(alphaMask, 0f, 0f, dstInPaint)
        if (!alphaMask.isRecycled) alphaMask.recycle()
        if (!selBitmap.isRecycled) selBitmap.recycle()
        return LassoPiece(maskedBitmap, left, top)
    }

    private fun installFloatingSelection(bitmap: Bitmap, left: Int, top: Int) {
        selectionBitmap?.takeIf { !it.isRecycled }?.recycle()
        selectionBitmap = bitmap
        selectionBounds = RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
        selectionMatrix = Matrix().apply { setTranslate(left.toFloat(), top.toFloat()) }
        resetRotationPivotToSelectionCenter()
        hasSelection = true
    }

    /**
     * Lift every opaque pixel of the current layer raster into the floating
     * selection so it can be moved/scaled/stretched with the existing handles
     * (used for text layers after bake, and when re-selecting a text layer).
     *
     * Cuts the content out of the layer; [stampSelection] writes it back.
     * Returns false when the layer is empty / locked.
     */
    fun liftOpaqueContentToSelection(alphaThreshold: Int = 10): Boolean {
        if (layerLocked) return false
        val raster = currentLayerRaster ?: return false
        if (raster.isEmpty()) return false
        // Commit any prior float first so we don't discard another selection.
        if (hasSelection) {
            stampSelection()
        }

        val bounds = computeOpaqueBounds(raster, alphaThreshold) ?: return false
        // Pad 1px so soft AA edges aren't clipped when floating.
        val left = (bounds.left - 1).coerceAtLeast(0)
        val top = (bounds.top - 1).coerceAtLeast(0)
        val right = (bounds.right + 1).coerceAtMost(workspaceWidth)
        val bottom = (bounds.bottom + 1).coerceAtMost(workspaceHeight)
        if (right <= left || bottom <= top) return false

        val rect = Rect(left, top, right, bottom)
        val piece = raster.snapshot(rect)
        // Reject fully transparent snapshots.
        if (!bitmapHasOpaquePixels(piece, alphaThreshold)) {
            if (!piece.isRecycled) piece.recycle()
            return false
        }
        raster.clearRect(rect)
        installFloatingSelection(piece, left, top)
        selectionTransformMode = CanvasSelectionTransformMode.NORMAL
        activeHandle = LassoHandle.NONE
        notifySelectionStateChanged()
        notifySelectionBoundsChanged()
        notifyDrawingFinished()
        invalidate()
        return true
    }

    private fun bitmapHasOpaquePixels(bitmap: Bitmap, alphaThreshold: Int): Boolean {
        if (bitmap.isRecycled) return false
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return false
        val row = IntArray(w)
        for (y in 0 until h) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                if (((row[x] ushr 24) and 0xFF) > alphaThreshold) return true
            }
        }
        return false
    }

    /**
     * Tight axis-aligned bounds of pixels with alpha > [alphaThreshold]
     * in workspace coordinates, or null if the raster is empty.
     */
    private fun computeOpaqueBounds(
        raster: TiledLayerRaster,
        alphaThreshold: Int
    ): Rect? {
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var maxY = Int.MIN_VALUE
        var found = false
        raster.forEachTile { coord, bitmap ->
            if (bitmap.isRecycled) return@forEachTile
            val tileLeft = coord.column * raster.tileSize
            val tileTop = coord.row * raster.tileSize
            val w = bitmap.width
            val h = bitmap.height
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    val a = (pixels[row + x] ushr 24) and 0xFF
                    if (a > alphaThreshold) {
                        found = true
                        val gx = tileLeft + x
                        val gy = tileTop + y
                        if (gx < minX) minX = gx
                        if (gy < minY) minY = gy
                        if (gx > maxX) maxX = gx
                        if (gy > maxY) maxY = gy
                    }
                }
            }
        }
        if (!found) return null
        return Rect(minX, minY, maxX + 1, maxY + 1)
    }

    private fun mergeFloatingSelection(addBitmap: Bitmap, addLeft: Int, addTop: Int) {
        val existing = selectionBitmap ?: run {
            installFloatingSelection(addBitmap, addLeft, addTop)
            return
        }
        if (existing.isRecycled) {
            installFloatingSelection(addBitmap, addLeft, addTop)
            return
        }
        val origin = floatArrayOf(0f, 0f)
        selectionMatrix.mapPoints(origin)
        val ex = origin[0]
        val ey = origin[1]
        val ew = existing.width.toFloat()
        val eh = existing.height.toFloat()
        val aw = addBitmap.width.toFloat()
        val ah = addBitmap.height.toFloat()
        val unionLeft = min(ex, addLeft.toFloat())
        val unionTop = min(ey, addTop.toFloat())
        val unionRight = max(ex + ew, addLeft + aw)
        val unionBottom = max(ey + eh, addTop + ah)
        val uw = (unionRight - unionLeft).toInt().coerceAtLeast(1)
        val uh = (unionBottom - unionTop).toInt().coerceAtLeast(1)
        val merged = Bitmap.createBitmap(uw, uh, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(merged)
        canvas.drawBitmap(existing, ex - unionLeft, ey - unionTop, null)
        canvas.drawBitmap(addBitmap, addLeft - unionLeft, addTop - unionTop, null)
        if (!existing.isRecycled) existing.recycle()
        if (!addBitmap.isRecycled) addBitmap.recycle()
        installFloatingSelection(merged, unionLeft.toInt(), unionTop.toInt())
    }

    private fun subtractFromFloatingSelection(maskBitmap: Bitmap, maskLeft: Int, maskTop: Int) {
        val existing = selectionBitmap ?: return
        if (existing.isRecycled) return
        val origin = floatArrayOf(0f, 0f)
        selectionMatrix.mapPoints(origin)
        val canvas = Canvas(existing)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        }
        canvas.drawBitmap(maskBitmap, maskLeft - origin[0], maskTop - origin[1], paint)
        // If nothing remains, clear.
        if (!bitmapHasVisiblePixels(existing)) {
            clearSelection()
        } else {
            notifySelectionBoundsChanged()
        }
    }

    private fun intersectFloatingSelection(
        pathLeft: Int,
        pathTop: Int,
        pathW: Int,
        pathH: Int
    ) {
        val existing = selectionBitmap ?: return
        if (existing.isRecycled) return
        val origin = floatArrayOf(0f, 0f)
        selectionMatrix.mapPoints(origin)
        // Build white rect for the new path bounds in selection-local space and DST_IN.
        val mask = Bitmap.createBitmap(existing.width, existing.height, Bitmap.Config.ARGB_8888)
        val maskCanvas = Canvas(mask)
        val localPath = Path(lassoPath).also {
            it.offset(-origin[0], -origin[1])
        }
        maskCanvas.drawPath(
            localPath,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = android.graphics.Color.WHITE
            }
        )
        val canvas = Canvas(existing)
        canvas.drawBitmap(
            mask,
            0f,
            0f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
        )
        if (!mask.isRecycled) mask.recycle()
        if (!bitmapHasVisiblePixels(existing)) {
            clearSelection()
        } else {
            notifySelectionBoundsChanged()
        }
    }

    private fun bitmapHasVisiblePixels(bitmap: Bitmap): Boolean {
        if (bitmap.isRecycled) return false
        val w = bitmap.width
        val h = bitmap.height
        val step = max(1, min(w, h) / 32)
        val row = IntArray(w)
        for (y in 0 until h step step) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w step step) {
                if (android.graphics.Color.alpha(row[x]) > 8) return true
            }
        }
        return false
    }

    /**
     * Sprint5 D-17: flood-select by color into floating selection (cut-out).
     */
    private fun captureMagicWandSelection(tapX: Int, tapY: Int) {
        val raster = currentLayerRaster ?: return
        val stageRect = Rect(
            stageLeft,
            stageTop,
            stageLeft + projectCanvasWidth,
            stageTop + projectCanvasHeight
        )
        if (!stageRect.contains(tapX, tapY)) return
        val sampleBitmap = if (fillSampleMerged) buildMergedSampleBitmap(stageRect) else null
        val stageBitmap = raster.snapshot(stageRect)
        val mask = computeFloodMask(
            writeBitmap = stageBitmap,
            startX = tapX - stageRect.left,
            startY = tapY - stageRect.top,
            sampleBitmap = sampleBitmap
        )
        sampleBitmap?.takeIf { !it.isRecycled }?.recycle()
        if (mask == null) {
            if (!stageBitmap.isRecycled) stageBitmap.recycle()
            return
        }
        val (maskLeft, maskTop, maskBmp) = mask
        // Build selection from original pixels * mask
        val w = maskBmp.width
        val h = maskBmp.height
        val worldLeft = stageRect.left + maskLeft
        val worldTop = stageRect.top + maskTop
        val source = raster.snapshot(Rect(worldLeft, worldTop, worldLeft + w, worldTop + h))
        val selected = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val sc = Canvas(selected)
        sc.drawBitmap(source, 0f, 0f, null)
        sc.drawBitmap(
            maskBmp,
            0f,
            0f,
            Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        )
        if (!source.isRecycled) source.recycle()
        if (!maskBmp.isRecycled) maskBmp.recycle()
        if (!stageBitmap.isRecycled) stageBitmap.recycle()

        when (selectionCombineMode) {
            SelectionCombineMode.REPLACE -> {
                if (hasSelection) stampSelection()
                installFloatingSelection(selected, worldLeft, worldTop)
                clearMaskFromRaster(raster, selected, worldLeft, worldTop)
            }
            SelectionCombineMode.ADD -> {
                clearMaskFromRaster(raster, selected, worldLeft, worldTop)
                if (!hasSelection) installFloatingSelection(selected, worldLeft, worldTop)
                else mergeFloatingSelection(selected, worldLeft, worldTop)
            }
            SelectionCombineMode.SUBTRACT -> {
                if (hasSelection) subtractFromFloatingSelection(selected, worldLeft, worldTop)
                if (!selected.isRecycled) selected.recycle()
            }
            SelectionCombineMode.INTERSECT -> {
                if (hasSelection) {
                    // Intersect floating selection with wand region via DST_IN of selected as mask
                    val existing = selectionBitmap
                    if (existing != null && !existing.isRecycled) {
                        val origin = floatArrayOf(0f, 0f)
                        selectionMatrix.mapPoints(origin)
                        val canvas = Canvas(existing)
                        canvas.drawBitmap(
                            selected,
                            worldLeft - origin[0],
                            worldTop - origin[1],
                            Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
                        )
                        if (!bitmapHasVisiblePixels(existing)) clearSelection()
                    }
                }
                if (!selected.isRecycled) selected.recycle()
            }
        }
        hasSelection = selectionBitmap != null && !(selectionBitmap?.isRecycled ?: true)
        if (hasSelection) {
            selectionTransformMode = CanvasSelectionTransformMode.NORMAL
            notifySelectionStateChanged()
            notifySelectionBoundsChanged()
        }
        invalidate()
    }

    private fun clearMaskFromRaster(
        raster: TiledLayerRaster,
        mask: Bitmap,
        left: Int,
        top: Int
    ) {
        if (mask.isRecycled) return
        val bounds = RectF(
            left.toFloat(),
            top.toFloat(),
            (left + mask.width).toFloat(),
            (top + mask.height).toFloat()
        )
        raster.drawOperation(bounds) { canvas ->
            canvas.drawBitmap(
                mask,
                left.toFloat(),
                top.toFloat(),
                Paint().apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                }
            )
        }
    }

    /**
     * Returns tight mask bitmap of flood region (white alpha) + origin in [writeBitmap] space.
     */
    private fun computeFloodMask(
        writeBitmap: Bitmap,
        startX: Int,
        startY: Int,
        sampleBitmap: Bitmap?
    ): Triple<Int, Int, Bitmap>? {
        val bmpW = writeBitmap.width
        val bmpH = writeBitmap.height
        val sx = startX.coerceIn(0, bmpW - 1)
        val sy = startY.coerceIn(0, bmpH - 1)
        val samplePixels = IntArray(bmpW * bmpH)
        val src = sampleBitmap?.takeIf { !it.isRecycled && it.width == bmpW && it.height == bmpH }
            ?: writeBitmap
        src.getPixels(samplePixels, 0, bmpW, 0, 0, bmpW, bmpH)
        val targetColor = samplePixels[sy * bmpW + sx]
        val tolerance = fillToleranceValue
        fun matches(idx: Int): Boolean {
            val c1 = samplePixels[idx]
            val c2 = targetColor
            val dr = android.graphics.Color.red(c1) - android.graphics.Color.red(c2)
            val dg = android.graphics.Color.green(c1) - android.graphics.Color.green(c2)
            val db = android.graphics.Color.blue(c1) - android.graphics.Color.blue(c2)
            val da = android.graphics.Color.alpha(c1) - android.graphics.Color.alpha(c2)
            return maxOf(kotlin.math.abs(dr), kotlin.math.abs(dg), kotlin.math.abs(db), kotlin.math.abs(da)) <= tolerance
        }
        val visited = BooleanArray(bmpW * bmpH)
        val region = ArrayList<Int>(4096)
        val queue = ArrayDeque<Int>()
        queue.addLast(sy * bmpW + sx)
        var minX = sx; var maxX = sx; var minY = sy; var maxY = sy
        while (queue.isNotEmpty()) {
            val idx = queue.removeLast()
            if (idx !in visited.indices || visited[idx] || !matches(idx)) continue
            visited[idx] = true
            region.add(idx)
            val x = idx % bmpW
            val y = idx / bmpW
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
            if (x > 0) queue.addLast(idx - 1)
            if (x < bmpW - 1) queue.addLast(idx + 1)
            if (y > 0) queue.addLast(idx - bmpW)
            if (y < bmpH - 1) queue.addLast(idx + bmpW)
            if (fillEightConnected) {
                if (x > 0 && y > 0) queue.addLast(idx - bmpW - 1)
                if (x < bmpW - 1 && y > 0) queue.addLast(idx - bmpW + 1)
                if (x > 0 && y < bmpH - 1) queue.addLast(idx + bmpW - 1)
                if (x < bmpW - 1 && y < bmpH - 1) queue.addLast(idx + bmpW + 1)
            }
        }
        if (region.isEmpty()) return null
        val w = (maxX - minX + 1).coerceAtLeast(1)
        val h = (maxY - minY + 1).coerceAtLeast(1)
        val mask = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(w * h)
        val white = android.graphics.Color.WHITE
        for (idx in region) {
            val x = idx % bmpW
            val y = idx / bmpW
            pixels[(y - minY) * w + (x - minX)] = white
        }
        mask.setPixels(pixels, 0, w, 0, 0, w, h)
        return Triple(minX, minY, mask)
    }

    /** Sprint5 D-18: paint linear/radial gradient along a drag gesture. */
    private fun applyGradientFill(fromX: Float, fromY: Float, toX: Float, toY: Float) {
        val raster = currentLayerRaster ?: return
        val stageRect = Rect(
            stageLeft,
            stageTop,
            stageLeft + projectCanvasWidth,
            stageTop + projectCanvasHeight
        )
        val bounds = RectF(
            stageRect.left.toFloat(),
            stageRect.top.toFloat(),
            stageRect.right.toFloat(),
            stageRect.bottom.toFloat()
        )
        val startColor = brushColor
        val endColor = gradientColorEnd
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            alpha = (brushOpacity * 255f).toInt().coerceIn(1, 255)
            if (layerAlphaLocked) {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
            shader = when (fillStyle) {
                FillStyle.LINEAR_GRADIENT -> LinearGradient(
                    fromX, fromY, toX, toY,
                    startColor, endColor,
                    Shader.TileMode.CLAMP
                )
                FillStyle.RADIAL_GRADIENT -> {
                    val radius = hypot(toX - fromX, toY - fromY).coerceAtLeast(1f)
                    RadialGradient(
                        fromX, fromY, radius,
                        startColor, endColor,
                        Shader.TileMode.CLAMP
                    )
                }
                FillStyle.SOLID -> null
            }
        }
        if (paint.shader == null) return
        onStrokeStarting?.invoke()
        raster.drawOperation(bounds) { canvas ->
            canvas.drawRect(bounds, paint)
        }
        notifyDrawingFinished()
        invalidate()
    }

    private data class RenderedSelectionSnapshot(
        val bitmap: Bitmap,
        val originLeft: Float,
        val originTop: Float
    )

    private fun renderSelectionSnapshot(): RenderedSelectionSnapshot? {
        val sel = selectionBitmap ?: return null
        if (sel.isRecycled) return null
        val bounds = currentSelectionBitmapBounds()
        val left = floor(bounds.left).toInt()
        val top = floor(bounds.top).toInt()
        val right = ceil(bounds.right).toInt()
        val bottom = ceil(bounds.bottom).toInt()
        val width = (right - left).coerceAtLeast(1)
        val height = (bottom - top).coerceAtLeast(1)
        val rendered = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(rendered)
        if (selectionTransformMode == CanvasSelectionTransformMode.FREE_DEFORM_4_POINT) {
            val verts = buildSelectionMeshVerticesInBitmapSpace()
            for (index in verts.indices step 2) {
                verts[index] -= left.toFloat()
                verts[index + 1] -= top.toFloat()
            }
            canvas.drawBitmapMesh(
                sel,
                FREE_DEFORM_MESH_WIDTH,
                FREE_DEFORM_MESH_HEIGHT,
                verts,
                0,
                null,
                0,
                null
            )
        } else {
            val translatedMatrix = Matrix(selectionMatrix).apply {
                postTranslate(-left.toFloat(), -top.toFloat())
            }
            canvas.drawBitmap(sel, translatedMatrix, null)
        }
        return RenderedSelectionSnapshot(
            bitmap = rendered,
            originLeft = left.toFloat(),
            originTop = top.toFloat()
        )
    }

    private fun normalizeSelectionFromCurrentTransform() {
        val rendered = renderSelectionSnapshot() ?: return
        selectionBitmap?.takeIf { it !== rendered.bitmap && !it.isRecycled }?.recycle()
        selectionBitmap = rendered.bitmap
        selectionBounds = RectF(0f, 0f, rendered.bitmap.width.toFloat(), rendered.bitmap.height.toFloat())
        selectionMatrix = Matrix().apply { setTranslate(rendered.originLeft, rendered.originTop) }
        resetRotationPivotToSelectionCenter()
        selectionTransformMode = CanvasSelectionTransformMode.NORMAL
        notifySelectionBoundsChanged()
    }

    /**
     * Stamps (commits) the transformed selection onto the drawing canvas.
     * @param forceTextCrispRebake when true, text layers re-bake glyphs at the
     *   new size (scale/rotate). When false, pure moves stamp the matrix bitmap
     *   in place for pixel-stable positioning.
     */
    fun stampSelection(forceTextCrispRebake: Boolean = false) {
        val sel = selectionBitmap ?: return
        if (sel.isRecycled) return
        if (isTextSelectionMode &&
            selectionTransformMode != CanvasSelectionTransformMode.FREE_DEFORM_4_POINT &&
            onTextSelectionCommitted != null
        ) {
            val numeric = getSelectionNumericTransform()
            if (numeric != null) {
                val sx = numeric.scaleXPercent / 100f
                val sy = numeric.scaleYPercent / 100f
                val needsRebake = forceTextCrispRebake ||
                    abs(sx - 1f) >= 0.03f ||
                    abs(sy - 1f) >= 0.03f ||
                    abs(numeric.rotationDeg) >= 0.5f
                if (needsRebake) {
                    val centerX = numeric.x + numeric.width * 0.5f
                    val centerY = numeric.y + numeric.height * 0.5f
                    onTextSelectionCommitted?.invoke(
                        centerX,
                        centerY,
                        numeric.scaleXPercent,
                        numeric.scaleYPercent,
                        numeric.rotationDeg
                    )
                    clearSelection()
                    notifyDrawingFinished()
                    invalidate()
                    return
                }
                // Pure translate: stamp the float bitmap with its matrix (precise).
                currentLayerRaster?.drawBitmapTransformed(
                    bitmap = sel,
                    matrix = selectionMatrix,
                    paint = selectionStampPaint
                )
                clearSelection()
                isTextSelectionMode = false
                notifyDrawingFinished()
                invalidate()
                return
            }
        }
        if (selectionTransformMode == CanvasSelectionTransformMode.FREE_DEFORM_4_POINT) {
            currentLayerRaster?.drawBitmapMeshTransformed(
                bitmap = sel,
                meshWidth = FREE_DEFORM_MESH_WIDTH,
                meshHeight = FREE_DEFORM_MESH_HEIGHT,
                verts = buildSelectionMeshVerticesInBitmapSpace(),
                paint = selectionStampPaint
            )
        } else {
            currentLayerRaster?.drawBitmapTransformed(
                bitmap = sel,
                matrix = selectionMatrix,
                paint = selectionStampPaint
            )
        }
        clearSelection()
        notifyDrawingFinished()
        invalidate()
    }

    /** Whether a floating selection is active (for lift-guard). */
    fun hasActiveSelection(): Boolean = hasSelection

    /** Discards the current selection without stamping. */
    fun clearSelection(notify: Boolean = true) {
        selectionBitmap?.recycle()
        selectionBitmap = null
        hasSelection = false
        liftedLayerId = null
        activeHandle = LassoHandle.NONE
        pendingOutsideSelectionTouch = false
        pendingOutsideSelectionMoved = false
        selectionTransformMode = CanvasSelectionTransformMode.NORMAL
        selectionMatrix = Matrix()
        selectionBounds = RectF()
        rotationPivotLocal = PointF()
        if (notify) {
            notifySelectionStateChanged()
            notifySelectionBoundsChanged()
            invalidate()
        }
    }

    private fun notifyDrawingFinished() {
        clearSmudgePickup()
        drawLongPressArmed = false
        mainHandler.removeCallbacks(drawLongPressRunnable)
        strokeSmoothPoints.clear()
        emitVectorStrokeIfAny()
        onDrawingFinished?.invoke()
    }

    private fun beginVectorSample(x: Float, y: Float, pressure: Float) {
        vectorSamplePoints.clear()
        vectorSamplePoints.add(
            com.animation.libelulart.model.VectorStrokePoint(x, y, pressure.coerceIn(0.05f, 1f))
        )
    }

    private fun appendVectorSample(x: Float, y: Float, pressure: Float) {
        if (currentTool != DrawingTool.PEN && currentTool != DrawingTool.BRUSH) return
        val last = vectorSamplePoints.lastOrNull()
        if (last != null) {
            val dx = x - last.x
            val dy = y - last.y
            if (dx * dx + dy * dy < 1.5f * 1.5f) return
        }
        vectorSamplePoints.add(
            com.animation.libelulart.model.VectorStrokePoint(x, y, pressure.coerceIn(0.05f, 1f))
        )
    }

    /** D-28: place / commit Bézier pen nodes. */
    private fun handleBezierPenTap(x: Float, y: Float) {
        if (bezierNodes.size >= 2) {
            val first = bezierNodes.first()
            val closeDist = 22f / getCurrentScale().coerceAtLeast(0.05f)
            if (hypot(x - first.x, y - first.y) <= closeDist) {
                commitBezierPenPath()
                return
            }
        }
        // Avoid near-duplicates
        val last = bezierNodes.lastOrNull()
        if (last != null && hypot(x - last.x, y - last.y) < 2f) return
        if (bezierNodes.isEmpty()) {
            // First node starts a new path (undo-capable on first stamp later)
        }
        bezierNodes.add(PointF(x, y))
        rebuildBezierPreviewPath()
        invalidate()
    }

    private fun rebuildBezierPreviewPath() {
        bezierPreviewPath.reset()
        if (bezierNodes.size < 2) return
        val pts = bezierNodes.map {
            com.animation.libelulart.model.StrokePathMath.Pt(it.x, it.y)
        }
        val smooth = com.animation.libelulart.model.StrokePathMath.catmullRomSample(pts, 6)
        smooth.forEachIndexed { index, p ->
            if (index == 0) bezierPreviewPath.moveTo(p.x, p.y)
            else bezierPreviewPath.lineTo(p.x, p.y)
        }
    }

    private fun commitBezierPenPath() {
        if (bezierNodes.size < 2) {
            bezierNodes.clear()
            rebuildBezierPreviewPath()
            invalidate()
            return
        }
        onStrokeStarting?.invoke()
        val pts = com.animation.libelulart.model.StrokePathMath.catmullRomSample(
            bezierNodes.map { com.animation.libelulart.model.StrokePathMath.Pt(it.x, it.y) },
            samplesPerSegment = 8
        )
        // Optional RDP cleanup of dense samples.
        val simplified = com.animation.libelulart.model.StrokePathMath.rdpSimplify(
            pts,
            epsilon = 0.75f
        )
        val pressure = 0.85f
        beginVectorSample(simplified.first().x, simplified.first().y, pressure)
        for (i in 0 until simplified.lastIndex) {
            val a = simplified[i]
            val b = simplified[i + 1]
            drawSegment(a.x, a.y, b.x, b.y, pressure, pressure)
            appendVectorSample(b.x, b.y, pressure)
        }
        emitVectorStrokeIfAny()
        notifyDrawingFinished()
        bezierNodes.clear()
        rebuildBezierPreviewPath()
        invalidate()
    }

    fun clearBezierPenNodes() {
        bezierNodes.clear()
        rebuildBezierPreviewPath()
        invalidate()
    }

    private fun emitVectorStrokeIfAny() {
        if (currentTool != DrawingTool.PEN && currentTool != DrawingTool.BRUSH) {
            vectorSamplePoints.clear()
            return
        }
        if (vectorSamplePoints.size < 2) {
            vectorSamplePoints.clear()
            return
        }
        // D-32: optional RDP simplify of vector log for re-edit cleanliness.
        var points = vectorSamplePoints.toList()
        if (pathSmoothAmount > 0.05f && points.size > 4) {
            val eps = 0.4f + pathSmoothAmount * 2.5f
            val simplified = com.animation.libelulart.model.StrokePathMath.rdpSimplify(
                points.map {
                    com.animation.libelulart.model.StrokePathMath.Pt(it.x, it.y)
                },
                epsilon = eps
            )
            if (simplified.size >= 2) {
                points = simplified.mapIndexed { i, p ->
                    val src = vectorSamplePoints.getOrElse(
                        (i * (vectorSamplePoints.lastIndex) / simplified.lastIndex.coerceAtLeast(1))
                            .coerceIn(0, vectorSamplePoints.lastIndex)
                    ) { vectorSamplePoints.last() }
                    com.animation.libelulart.model.VectorStrokePoint(p.x, p.y, src.pressure)
                }
            }
        }
        val stroke = com.animation.libelulart.model.VectorStroke(
            points = points,
            color = brushColor,
            size = brushSize,
            opacity = brushOpacity,
            tool = currentTool,
            shape = brushShape,
            spacing = brushSpacing,
            blendMode = strokeBlendMode,
            pressureSizeEnabled = pressureSizeEnabled,
            pressureOpacityEnabled = pressureOpacityEnabled,
            sizeCurveX = sizeCurveX,
            sizeCurveY = sizeCurveY,
            opacityCurveX = opacityCurveX,
            opacityCurveY = opacityCurveY
        )
        vectorSamplePoints.clear()
        onVectorStrokeCompleted?.invoke(stroke)
    }

    /**
     * D-22: re-rasterize a [VectorStroke] onto the current layer with optional
     * overrides (color/size/opacity). Used after undoing the original stamp.
     */
    fun replayVectorStroke(
        stroke: com.animation.libelulart.model.VectorStroke,
        colorOverride: Int? = null,
        sizeOverride: Float? = null,
        opacityOverride: Float? = null
    ) {
        val raster = currentLayerRaster ?: return
        if (!stroke.isReplayable) return
        val savedTool = currentTool
        val savedColor = brushColor
        val savedSize = brushSize
        val savedOpacity = brushOpacity
        val savedShape = brushShape
        val savedSpacing = brushSpacing
        val savedBlend = strokeBlendMode
        val savedPressSize = pressureSizeEnabled
        val savedPressOpacity = pressureOpacityEnabled
        val savedSizeCx = sizeCurveX
        val savedSizeCy = sizeCurveY
        val savedOpCx = opacityCurveX
        val savedOpCy = opacityCurveY

        currentTool = stroke.tool
        brushColor = colorOverride ?: stroke.color
        brushSize = sizeOverride ?: stroke.size
        brushOpacity = opacityOverride ?: stroke.opacity
        brushShape = stroke.shape
        brushSpacing = stroke.spacing
        strokeBlendMode = stroke.blendMode
        pressureSizeEnabled = stroke.pressureSizeEnabled
        pressureOpacityEnabled = stroke.pressureOpacityEnabled
        sizeCurveX = stroke.sizeCurveX
        sizeCurveY = stroke.sizeCurveY
        opacityCurveX = stroke.opacityCurveX
        opacityCurveY = stroke.opacityCurveY
        updatePaint()

        strokeHasInitialStamp = false
        lastStampRemainder = 0f
        val pts = stroke.points
        for (i in 0 until pts.lastIndex) {
            val a = pts[i]
            val b = pts[i + 1]
            drawSegment(a.x, a.y, b.x, b.y, a.pressure, b.pressure)
        }

        currentTool = savedTool
        brushColor = savedColor
        brushSize = savedSize
        brushOpacity = savedOpacity
        brushShape = savedShape
        brushSpacing = savedSpacing
        strokeBlendMode = savedBlend
        pressureSizeEnabled = savedPressSize
        pressureOpacityEnabled = savedPressOpacity
        sizeCurveX = savedSizeCx
        sizeCurveY = savedSizeCy
        opacityCurveX = savedOpCx
        opacityCurveY = savedOpCy
        updatePaint()
        invalidate()
    }

    private fun notifySelectionStateChanged() {
        onSelectionStateChanged?.invoke(hasSelection)
    }

    private fun startAsyncFill(
        raster: TiledLayerRaster,
        tapX: Int,
        tapY: Int,
        stageRect: Rect
    ) {
        val requestVersion = fillRequestVersion + 1
        fillRequestVersion = requestVersion
        fillInProgress = true
        val isolated = runCatching { raster.deepCopy() }.getOrNull()
        if (isolated == null) {
            fillInProgress = false
            return
        }

        fillExecutorOrRecreate().execute {
            val result = runCatching {
                computeFillResult(isolated, tapX, tapY, stageRect)
            }.getOrNull()
            isolated.recycle()
            mainHandler.post {
                if (fillRequestVersion != requestVersion || currentLayerRaster !== raster) {
                    result?.bitmap?.takeIf { !it.isRecycled }?.recycle()
                    fillInProgress = false
                    return@post
                }

                if (result != null) {
                    onStrokeStarting?.invoke()
                    raster.replaceRect(result.rect, result.bitmap)
                    if (!result.bitmap.isRecycled) {
                        result.bitmap.recycle()
                    }
                    invalidate()
                    notifyDrawingFinished()
                }
                fillInProgress = false
            }
        }
    }

    private fun computeFillResult(
        raster: TiledLayerRaster,
        tapX: Int,
        tapY: Int,
        stageRect: Rect
    ): FillResult? {
        val closedRegionFill = createClosedRegionFill(raster, tapX, tapY)
        if (closedRegionFill != null) {
            val (fillBounds, fillBitmap) = closedRegionFill
            return FillResult(fillBounds, fillBitmap)
        }

        if (!stageRect.contains(tapX, tapY)) {
            return null
        }

        val sampleBitmap = if (fillSampleMerged) {
            buildMergedSampleBitmap(stageRect)
        } else {
            null
        }
        val stageBitmap = raster.snapshot(stageRect)
        val didFill = floodFillFast(
            bitmap = stageBitmap,
            startX = tapX - stageRect.left,
            startY = tapY - stageRect.top,
            fillColor = brushColor,
            requireClosedRegion = false,
            sampleBitmap = sampleBitmap
        )
        sampleBitmap?.takeIf { !it.isRecycled }?.recycle()
        if (!didFill) {
            if (!stageBitmap.isRecycled) {
                stageBitmap.recycle()
            }
            return null
        }
        return FillResult(stageRect, stageBitmap)
    }

    private fun createClosedRegionFill(
        raster: TiledLayerRaster,
        tapX: Int,
        tapY: Int
    ): Pair<Rect, Bitmap>? {
        val occupiedBounds = raster.occupiedBounds() ?: return null
        val margin = raster.tileSize
        val fillBounds = Rect(
            (occupiedBounds.left - margin).coerceAtLeast(0),
            (occupiedBounds.top - margin).coerceAtLeast(0),
            (occupiedBounds.right + margin).coerceAtMost(workspaceWidth.coerceAtLeast(1)),
            (occupiedBounds.bottom + margin).coerceAtMost(workspaceHeight.coerceAtLeast(1))
        )
        if (!fillBounds.contains(tapX, tapY)) return null
        if (isObviouslyOpenOutsideFill(raster, fillBounds, tapX, tapY)) return null

        val sampleBitmap = if (fillSampleMerged) {
            buildMergedSampleBitmap(fillBounds)
        } else {
            null
        }
        val fillBitmap = raster.snapshot(fillBounds)
        val didFill = floodFillFast(
            bitmap = fillBitmap,
            startX = tapX - fillBounds.left,
            startY = tapY - fillBounds.top,
            fillColor = brushColor,
            requireClosedRegion = true,
            sampleBitmap = sampleBitmap
        )
        sampleBitmap?.takeIf { !it.isRecycled }?.recycle()
        if (!didFill) {
            if (!fillBitmap.isRecycled) {
                fillBitmap.recycle()
            }
            return null
        }
        return fillBounds to fillBitmap
    }

    /**
     * Sprint1 D-7: composite visible layers below + current + above into a
     * temporary ARGB bitmap used only for flood-fill color matching. Writes
     * still land on the active layer via [floodFillFast]'s target bitmap.
     */
    private fun buildMergedSampleBitmap(bounds: Rect): Bitmap {
        val out = Bitmap.createBitmap(
            bounds.width().coerceAtLeast(1),
            bounds.height().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(out)
        canvas.drawColor(canvasBgPaint.color)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun drawLayer(layer: CompositedLayer) {
            val snap = layer.raster.snapshot(bounds)
            paint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
            WorkspaceCompositor.applyLayerBlendMode(paint, layer.blendMode)
            canvas.drawBitmap(snap, 0f, 0f, paint)
            if (!snap.isRecycled) snap.recycle()
        }
        visibleLayersBelowCurrent.forEach { drawLayer(it) }
        currentLayerRaster?.let { current ->
            val snap = current.snapshot(bounds)
            paint.alpha = (currentLayerOpacity.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
            WorkspaceCompositor.applyLayerBlendMode(paint, currentLayerBlendMode)
            canvas.drawBitmap(snap, 0f, 0f, paint)
            if (!snap.isRecycled) snap.recycle()
        }
        visibleLayersAboveCurrent.forEach { drawLayer(it) }
        WorkspaceCompositor.applyLayerBlendMode(paint, LayerBlendMode.NORMAL)
        return out
    }

    private fun isObviouslyOpenOutsideFill(
        raster: TiledLayerRaster,
        fillBounds: Rect,
        tapX: Int,
        tapY: Int
    ): Boolean {
        val pointBitmap = raster.snapshot(Rect(tapX, tapY, tapX + 1, tapY + 1))
        val targetColor = pointBitmap.getPixel(0, 0)
        pointBitmap.recycle()

        if (android.graphics.Color.alpha(targetColor) > 8) {
            return false
        }

        val tolerance = fillToleranceValue
        fun matches(c1: Int, c2: Int): Boolean {
            val dr = android.graphics.Color.red(c1) - android.graphics.Color.red(c2)
            val dg = android.graphics.Color.green(c1) - android.graphics.Color.green(c2)
            val db = android.graphics.Color.blue(c1) - android.graphics.Color.blue(c2)
            val da = android.graphics.Color.alpha(c1) - android.graphics.Color.alpha(c2)
            return maxOf(kotlin.math.abs(dr), kotlin.math.abs(dg), kotlin.math.abs(db), kotlin.math.abs(da)) <= tolerance
        }

        val horizontal = raster.snapshot(Rect(fillBounds.left, tapY, fillBounds.right, tapY + 1))
        val horizontalPixels = IntArray(horizontal.width)
        horizontal.getPixels(horizontalPixels, 0, horizontal.width, 0, 0, horizontal.width, 1)
        horizontal.recycle()

        val localX = (tapX - fillBounds.left).coerceIn(0, horizontalPixels.lastIndex)
        var clearToLeft = true
        for (x in localX downTo 0) {
            if (!matches(horizontalPixels[x], targetColor)) {
                clearToLeft = false
                break
            }
        }
        if (clearToLeft) return true

        var clearToRight = true
        for (x in localX..horizontalPixels.lastIndex) {
            if (!matches(horizontalPixels[x], targetColor)) {
                clearToRight = false
                break
            }
        }
        if (clearToRight) return true

        val vertical = raster.snapshot(Rect(tapX, fillBounds.top, tapX + 1, fillBounds.bottom))
        val verticalPixels = IntArray(vertical.height)
        vertical.getPixels(verticalPixels, 0, 1, 0, 0, 1, vertical.height)
        vertical.recycle()

        val localY = (tapY - fillBounds.top).coerceIn(0, verticalPixels.lastIndex)
        var clearToTop = true
        for (y in localY downTo 0) {
            if (!matches(verticalPixels[y], targetColor)) {
                clearToTop = false
                break
            }
        }
        if (clearToTop) return true

        var clearToBottom = true
        for (y in localY..verticalPixels.lastIndex) {
            if (!matches(verticalPixels[y], targetColor)) {
                clearToBottom = false
                break
            }
        }
        return clearToBottom
    }

    /**
     * Scanline flood fill using BFS.
     * Fills all pixels adjacent to (startX, startY) that match the target color
     * (within [tolerance]) with [fillColor]. Handles anti-aliased edges.
     */
    private fun floodFill(
        bitmap: Bitmap,
        startX: Int,
        startY: Int,
        fillColor: Int,
        requireClosedRegion: Boolean
    ): Boolean {
        val bmpW = bitmap.width
        val bmpH = bitmap.height

        // Clamp start to bitmap bounds
        val sx = startX.coerceIn(0, bmpW - 1)
        val sy = startY.coerceIn(0, bmpH - 1)

        val pixels = IntArray(bmpW * bmpH)
        bitmap.getPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)

        val targetColor = pixels[sy * bmpW + sx]

        // Already the fill color → nothing to do
        if (targetColor == fillColor) return false

        val tolerance = fillToleranceValue // handles anti-aliased edges

        fun colorDistance(c1: Int, c2: Int): Int {
            val dr = android.graphics.Color.red(c1) - android.graphics.Color.red(c2)
            val dg = android.graphics.Color.green(c1) - android.graphics.Color.green(c2)
            val db = android.graphics.Color.blue(c1) - android.graphics.Color.blue(c2)
            val da = android.graphics.Color.alpha(c1) - android.graphics.Color.alpha(c2)
            return maxOf(kotlin.math.abs(dr), kotlin.math.abs(dg), kotlin.math.abs(db), kotlin.math.abs(da))
        }

        fun matches(idx: Int) = colorDistance(pixels[idx], targetColor) <= tolerance

        val visited = BooleanArray(bmpW * bmpH)
        val queue = ArrayDeque<Int>()
        val region = ArrayList<Int>()
        val startIdx = sy * bmpW + sx
        var touchesBoundary = false
        queue.add(startIdx)
        visited[startIdx] = true

        while (queue.isNotEmpty()) {
            val idx = queue.removeFirst()
            region.add(idx)

            val x = idx % bmpW
            val y = idx / bmpW
            if (x == 0 || y == 0 || x == bmpW - 1 || y == bmpH - 1) {
                touchesBoundary = true
            }

            // Check 4-connected neighbors
            if (x > 0) {
                val left = idx - 1
                if (!visited[left] && matches(left)) { visited[left] = true; queue.add(left) }
            }
            if (x < bmpW - 1) {
                val right = idx + 1
                if (!visited[right] && matches(right)) { visited[right] = true; queue.add(right) }
            }
            if (y > 0) {
                val up = idx - bmpW
                if (!visited[up] && matches(up)) { visited[up] = true; queue.add(up) }
            }
            if (y < bmpH - 1) {
                val down = idx + bmpW
                if (!visited[down] && matches(down)) { visited[down] = true; queue.add(down) }
            }
        }

        if (requireClosedRegion && touchesBoundary) {
            return false
        }

        region.forEach { idx ->
            pixels[idx] = fillColor
        }
        bitmap.setPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)
        return region.isNotEmpty()
    }

    private fun floodFillFast(
        bitmap: Bitmap,
        startX: Int,
        startY: Int,
        fillColor: Int,
        requireClosedRegion: Boolean,
        sampleBitmap: Bitmap? = null
    ): Boolean {
        val bmpW = bitmap.width
        val bmpH = bitmap.height
        val sx = startX.coerceIn(0, bmpW - 1)
        val sy = startY.coerceIn(0, bmpH - 1)

        val pixels = IntArray(bmpW * bmpH)
        bitmap.getPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)

        // Sprint1 D-7: optional sample buffer (merged layers) for color matching.
        val samplePixels: IntArray = if (
            sampleBitmap != null &&
            !sampleBitmap.isRecycled &&
            sampleBitmap.width == bmpW &&
            sampleBitmap.height == bmpH
        ) {
            IntArray(bmpW * bmpH).also {
                sampleBitmap.getPixels(it, 0, bmpW, 0, 0, bmpW, bmpH)
            }
        } else {
            pixels
        }

        val targetColor = samplePixels[sy * bmpW + sx]
        // When writing into the current layer, skip only if the write pixel
        // already equals fillColor AND sample match would paint nothing useful.
        if (pixels[sy * bmpW + sx] == fillColor && samplePixels === pixels) return false

        val tolerance = fillToleranceValue

        fun colorDistance(c1: Int, c2: Int): Int {
            val dr = android.graphics.Color.red(c1) - android.graphics.Color.red(c2)
            val dg = android.graphics.Color.green(c1) - android.graphics.Color.green(c2)
            val db = android.graphics.Color.blue(c1) - android.graphics.Color.blue(c2)
            val da = android.graphics.Color.alpha(c1) - android.graphics.Color.alpha(c2)
            return maxOf(kotlin.math.abs(dr), kotlin.math.abs(dg), kotlin.math.abs(db), kotlin.math.abs(da))
        }

        fun matches(idx: Int) = colorDistance(samplePixels[idx], targetColor) <= tolerance

        var uniformRegion = false
        if (!requireClosedRegion) {
            uniformRegion = true
            for (idx in samplePixels.indices) {
                if (!matches(idx)) {
                    uniformRegion = false
                    break
                }
            }
        }
        if (uniformRegion) {
            if (requireClosedRegion) return false
            pixels.fill(fillColor)
            bitmap.setPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)
            return true
        }

        val visited = BooleanArray(bmpW * bmpH)
        val seedQueue = ArrayDeque<Int>()
        val spans = ArrayList<Int>()
        var touchesBoundary = false
        seedQueue.addLast(sy * bmpW + sx)

        while (seedQueue.isNotEmpty()) {
            val seed = seedQueue.removeLast()
            if (seed !in pixels.indices || visited[seed] || !matches(seed)) continue

            val seedX = seed % bmpW
            val y = seed / bmpW

            var left = seedX
            while (left > 0) {
                val next = y * bmpW + (left - 1)
                if (visited[next] || !matches(next)) break
                left--
            }

            var right = seedX
            while (right < bmpW - 1) {
                val next = y * bmpW + (right + 1)
                if (visited[next] || !matches(next)) break
                right++
            }

            if (left == 0 || right == bmpW - 1 || y == 0 || y == bmpH - 1) {
                touchesBoundary = true
            }

            spans.add(y)
            spans.add(left)
            spans.add(right)

            for (x in left..right) {
                visited[y * bmpW + x] = true
            }

            if (y > 0) {
                enqueueNeighborSpans(
                    row = y - 1,
                    left = left,
                    right = right,
                    width = bmpW,
                    visited = visited,
                    matches = ::matches,
                    queue = seedQueue
                )
            }
            if (y < bmpH - 1) {
                enqueueNeighborSpans(
                    row = y + 1,
                    left = left,
                    right = right,
                    width = bmpW,
                    visited = visited,
                    matches = ::matches,
                    queue = seedQueue
                )
            }

            // Sprint1 D-7: 8-connected diagonal seeds (scanline still fills rows).
            if (fillEightConnected) {
                if (y > 0) {
                    if (left > 0) {
                        val diag = (y - 1) * bmpW + (left - 1)
                        if (!visited[diag] && matches(diag)) seedQueue.addLast(diag)
                    }
                    if (right < bmpW - 1) {
                        val diag = (y - 1) * bmpW + (right + 1)
                        if (!visited[diag] && matches(diag)) seedQueue.addLast(diag)
                    }
                }
                if (y < bmpH - 1) {
                    if (left > 0) {
                        val diag = (y + 1) * bmpW + (left - 1)
                        if (!visited[diag] && matches(diag)) seedQueue.addLast(diag)
                    }
                    if (right < bmpW - 1) {
                        val diag = (y + 1) * bmpW + (right + 1)
                        if (!visited[diag] && matches(diag)) seedQueue.addLast(diag)
                    }
                }
            }
        }

        if (requireClosedRegion && touchesBoundary) {
            return false
        }

        var spanIndex = 0
        while (spanIndex < spans.size) {
            val y = spans[spanIndex]
            val left = spans[spanIndex + 1]
            val right = spans[spanIndex + 2]
            val rowStart = y * bmpW
            for (x in left..right) {
                pixels[rowStart + x] = fillColor
            }
            spanIndex += 3
        }

        bitmap.setPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)
        return spans.isNotEmpty()
    }

    private fun samplePixelColor(tapX: Int, tapY: Int): Int {
        return sampleRegionColor(tapX, tapY, 1)
    }

    /**
     * Sprint5 D-25: sample an odd [size]×[size] kernel around [tapX],[tapY].
     * Composites topmost non-transparent layer per pixel, then averages
     * (center-weighted for size > 1).
     */
    private fun sampleRegionColor(tapX: Int, tapY: Int, size: Int): Int {
        val kernel = com.animation.libelulart.model.ColorSample.clampSampleSize(size)
        if (kernel <= 1) {
            return sampleSinglePixelColor(tapX, tapY)
        }
        val half = kernel / 2
        val pixels = IntArray(kernel * kernel)
        var i = 0
        for (dy in -half..half) {
            for (dx in -half..half) {
                pixels[i++] = sampleSinglePixelColor(tapX + dx, tapY + dy)
            }
        }
        return com.animation.libelulart.model.ColorSample.averageArgbCenterWeighted(
            pixels = pixels,
            size = kernel,
            centerWeight = 3,
            fallback = canvasBgPaint.color
        )
    }

    private fun sampleSinglePixelColor(tapX: Int, tapY: Int): Int {
        // Check topmost visible layers first (visibleLayersAboveCurrent)
        for (i in visibleLayersAboveCurrent.indices.reversed()) {
            val layer = visibleLayersAboveCurrent[i]
            val raster = layer.raster
            if (tapX in 0 until raster.width && tapY in 0 until raster.height) {
                val tile = raster.snapshot(Rect(tapX, tapY, tapX + 1, tapY + 1))
                val pixel = tile.getPixel(0, 0)
                tile.recycle()
                if (android.graphics.Color.alpha(pixel) > 5) {
                    return pixel
                }
            }
        }

        // Check current layer
        if (showCurrentLayerBitmap) {
            currentLayerRaster?.let { raster ->
                if (tapX in 0 until raster.width && tapY in 0 until raster.height) {
                    val tile = raster.snapshot(Rect(tapX, tapY, tapX + 1, tapY + 1))
                    val pixel = tile.getPixel(0, 0)
                    tile.recycle()
                    if (android.graphics.Color.alpha(pixel) > 5) {
                        return pixel
                    }
                }
            }
        }

        // Check bottom layers
        for (i in visibleLayersBelowCurrent.indices.reversed()) {
            val layer = visibleLayersBelowCurrent[i]
            val raster = layer.raster
            if (tapX in 0 until raster.width && tapY in 0 until raster.height) {
                val tile = raster.snapshot(Rect(tapX, tapY, tapX + 1, tapY + 1))
                val pixel = tile.getPixel(0, 0)
                tile.recycle()
                if (android.graphics.Color.alpha(pixel) > 5) {
                    return pixel
                }
            }
        }

        // Fallback to project canvas background color
        return canvasBgPaint.color
    }

    private fun enqueueNeighborSpans(
        row: Int,
        left: Int,
        right: Int,
        width: Int,
        visited: BooleanArray,
        matches: (Int) -> Boolean,
        queue: ArrayDeque<Int>
    ) {
        var x = left
        while (x <= right) {
            val idx = row * width + x
            if (!visited[idx] && matches(idx)) {
                queue.addLast(idx)
                x++
                while (x <= right) {
                    val runIdx = row * width + x
                    if (visited[runIdx] || !matches(runIdx)) break
                    x++
                }
            } else {
                x++
            }
        }
    }
}
