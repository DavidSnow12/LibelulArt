package com.animation.libelulart.ui.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.animation.libelulart.data.brush.BrushInputToolType
import com.animation.libelulart.data.brush.BrushRenderProfile
import com.animation.libelulart.data.brush.BrushStrokeConfig
import com.animation.libelulart.data.brush.BrushStylusSample
import com.animation.libelulart.data.brush.brushEdgeSoftness
import com.animation.libelulart.data.brush.continuousTexturedSupportAlphaFactor
import com.animation.libelulart.data.brush.continuousTexturedStepDistance
import com.animation.libelulart.data.brush.createDynamicStrokeState
import com.animation.libelulart.data.brush.effectiveBrushSpacing as resolvedEffectiveBrushSpacing
import com.animation.libelulart.data.brush.effectiveStampFootprint as resolvedEffectiveStampFootprint
import com.animation.libelulart.data.brush.graphiteShadeProgress
import com.animation.libelulart.data.brush.interpolatePressure as resolvedInterpolatePressure
import com.animation.libelulart.data.brush.resolvedGapRatio
import com.animation.libelulart.data.brush.resolvedStrokeIntervalDistance
import com.animation.libelulart.data.brush.resolvedTextureDensity
import com.animation.libelulart.data.brush.resolvedTextureToneAlpha
import com.animation.libelulart.data.brush.resolvedTipAngleRadians
import com.animation.libelulart.data.brush.resolvedTipDensity
import com.animation.libelulart.data.brush.resolveBrushRenderProfile
import com.animation.libelulart.data.brush.sketchBodyAlphaFactor
import com.animation.libelulart.data.brush.sketchContinuityAlphaFactor
import com.animation.libelulart.data.brush.sketchCoreAlphaFactor
import com.animation.libelulart.data.brush.sketchCoreHeightScale
import com.animation.libelulart.data.brush.sketchCoreWidthScale
import com.animation.libelulart.data.brush.sketchEdgeAlphaFactor
import com.animation.libelulart.data.brush.spacingDistance as resolvedSpacingDistance
import com.animation.libelulart.data.brush.strokeCapForShape
import com.animation.libelulart.data.brush.strokeJoinForShape
import com.animation.libelulart.data.brush.textureInkAlphaFactor
import com.animation.libelulart.data.brush.textureRotationOffset
import com.animation.libelulart.data.brush.textureStampOffset
import com.animation.libelulart.data.brush.textureStampScaleMultiplier
import com.animation.libelulart.data.brush.texturedContinuityStepFactor as resolvedTexturedContinuityStepFactor
import com.animation.libelulart.data.brush.texturedBaseFillAlphaFactor
import com.animation.libelulart.model.BrushEngineProfile
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.BrushStrokeIntervalMode
import com.animation.libelulart.model.BrushTipAngleMode
import com.animation.libelulart.model.BrushTipRepeatMethod
import com.animation.libelulart.model.BrushTextureApplicationMode
import com.animation.libelulart.model.BrushTextureBlendMode
import com.animation.libelulart.model.BrushTiltResponseProfile
import com.animation.libelulart.model.CanvasSelectionClipboard
import com.animation.libelulart.model.CanvasSelectionHandleLayout
import com.animation.libelulart.model.CanvasSelectionTransformMode
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.TiledLayerRaster
import com.animation.libelulart.model.isSketchProfile
import com.animation.libelulart.model.legacyBrushEngineProfile
import java.util.concurrent.Executors
import kotlin.math.atan2
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private const val MAX_SELECTION_SCALE_FACTOR = 8f
private const val MIN_SIGNED_SCALE_MAGNITUDE = 0.02f
private const val FREE_DEFORM_MESH_WIDTH = 8
private const val FREE_DEFORM_MESH_HEIGHT = 8
private const val ROTATE_HANDLE_SCREEN_OFFSET_PX = 34f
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
private const val ACTIVE_STROKE_INVALIDATE_PADDING_PX = 3f

internal fun adaptiveStrokeFilterAmount(
    baseAmount: Float,
    speedPx: Float,
    referenceSize: Float,
    maxCompression: Float
): Float {
    if (baseAmount <= 0f) return 0f
    val normalizedSpeed = (speedPx / referenceSize.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val easedSpeed = normalizedSpeed * normalizedSpeed
    val compression = 1f - easedSpeed * maxCompression.coerceIn(0f, 0.92f)
    return (baseAmount * compression).coerceIn(0f, 1f)
}

internal fun strokeDirtyMargin(strokeWidth: Float, textured: Boolean): Float {
    val width = strokeWidth.coerceAtLeast(1f)
    val multiplier = if (textured) 2.9f else 2.25f
    return width * multiplier + 4f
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
    private var visibleLayersBelowCurrent: List<Pair<TiledLayerRaster, Float>> = emptyList()
    private var visibleLayersAboveCurrent: List<Pair<TiledLayerRaster, Float>> = emptyList()
    private var showCurrentLayerBitmap: Boolean = true
    private var currentLayerOpacity: Float = 1f
    private var playbackCompositeBitmap: Bitmap? = null
    private var currentPath = Path()
    private var currentPaint = Paint()
    private var projectCanvasWidth: Int = 0
    private var projectCanvasHeight: Int = 0
    private var workspaceWidth: Int = 0
    private var workspaceHeight: Int = 0
    private var stageLeft: Int = 0
    private var stageTop: Int = 0
    private var layerLocked: Boolean = false

    // Tool configuration
    private var brushColor: Int = android.graphics.Color.BLACK
    private var brushSize: Float = 8f
    private var brushOpacity: Float = 1f
    private var brushFlow: Float = 1f
    private var brushHardness: Float = 1f
    private var brushTextureStrength: Float = 1f
    private var pressureSizeEnabled: Boolean = true
    private var pressureOpacityEnabled: Boolean = true
    private var stabilizationAmount: Float = 0f
    private var smoothingAmount: Float = 0f
    private var brushShape: BrushShape = BrushShape.ROUND
    private var brushEngineProfile: BrushEngineProfile = BrushEngineProfile.CLEAN_LINER
    private var brushSpacing: Float = 0f
    private var brushTextureBitmap: Bitmap? = null
    private var brushTextureShader: BitmapShader? = null
    private var brushPaperTextureBitmap: Bitmap? = null
    private var brushTextureApplicationMode: BrushTextureApplicationMode = BrushTextureApplicationMode.PER_STROKE
    private var brushTextureBlendMode: BrushTextureBlendMode = BrushTextureBlendMode.NORMAL
    private var brushTipDensity: Float = 1f
    private var brushTiltResponseProfile: BrushTiltResponseProfile = BrushTiltResponseProfile.NONE
    private var brushAdjustDensityByGap: Boolean = false
    private var brushTextureDensity: Float = 1f
    private var brushTextureEmphasizeDensity: Boolean = false
    private var brushTextureBrightness: Float = 0f
    private var brushTextureContrast: Float = 0f
    private var brushTextureScaleRatio: Float = 1f
    private var brushTextureRotationAngle: Float = 0f
    private var brushStrokeIntervalMode: BrushStrokeIntervalMode = BrushStrokeIntervalMode.NORMAL
    private var brushFixedStrokeInterval: Float = 0.08f
    private var brushContinuousSpraying: Boolean = false
    private var brushTipAngleMode: BrushTipAngleMode = BrushTipAngleMode.STROKE_DIRECTION
    private var brushTipRepeatMethod: BrushTipRepeatMethod = BrushTipRepeatMethod.REPEAT
    private val brushTextureMatrix = Matrix()
    private val brushPaperTextureMatrix = Matrix()
    private var currentTool: DrawingTool = DrawingTool.PEN

    // === Viewport Matrix (the single source of truth for zoom/pan) ===
    private val viewportMatrix = Matrix()
    private val inverseMatrix = Matrix()
    private val matrixValues = FloatArray(9)
    private val minScale = 0.3f
    private val maxScale = 10f
    private var pendingHomeViewport = true

    // Scale gesture detector
    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean = true

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                var sf = detector.scaleFactor

                // Clamp to min/max scale
                val currentScale = getCurrentScale()
                val newScale = currentScale * sf
                if (newScale < minScale) sf = minScale / currentScale
                if (newScale > maxScale) sf = maxScale / currentScale

                // Scale around the pinch focal point (screen space)
                viewportMatrix.postScale(sf, sf, detector.focusX, detector.focusY)
                updateInverse()
                invalidate()
                return true
            }
        }
    )

    // Touch state
    private var isDrawing = false
    private var isPanZooming = false
    private var lastDrawX = 0f
    private var lastDrawY = 0f
    private var lastRawDrawX = 0f
    private var lastRawDrawY = 0f
    private var lastStrokeAnchorX = 0f
    private var lastStrokeAnchorY = 0f
    private var lastDrawPressure = 1f
    private var lastStampRemainder = 0f
    private var strokeHasInitialStamp = false
    private var activeStylusSample = BrushStylusSample.Neutral
    private var lastStylusEventTime = 0L
    private val activeStrokeOps = mutableListOf<LiveStrokeDrawOp>()
    private var activeStrokeBounds: RectF? = null
    private val fillExecutor = Executors.newSingleThreadExecutor()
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
    private val onionSkinPreviousPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
        colorFilter = PorterDuffColorFilter(onionSkinPreviousColor, PorterDuff.Mode.SRC_IN)
    }
    private val onionSkinNextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
        colorFilter = PorterDuffColorFilter(onionSkinNextColor, PorterDuff.Mode.SRC_IN)
    }
    private val compositeLayerPaint = Paint(Paint.ANTI_ALIAS_FLAG)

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
    var onExternalSelectionCommitted: ((FloatArray) -> Unit)? = null
    /** Called when LASSO taps outside any selection (workspace coords). */
    var onCanvasTapOutsideSelection: ((Float, Float) -> Unit)? = null

    // Multi-finger tap detection for undo/redo
    private var multiTouchStartX = FloatArray(5)
    private var multiTouchStartY = FloatArray(5)
    private var multiTouchMaxFingers = 0
    private var multiTouchMoved = false
    private val tapThreshold = 30f // pixels

    // ===== Lasso Selection State =====
    private var lassoPath = Path()
    private var lassoPoints = mutableListOf<PointF>() // bitmap-space points
    private var isDrawingLasso = false

    // Selection state (after lasso path is closed)
    private var selectionBitmap: Bitmap? = null    // owned transient selection region
    private var selectionMatrix = Matrix()         // current transform
    private var selectionBounds = RectF()          // original bounds in bitmap space
    private var hasSelection = false
    private var selectionCommitMode = SelectionCommitMode.RASTER
    private var externalSelectionInitialCorners: FloatArray? = null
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

    private data class FillResult(val rect: Rect, val bitmap: Bitmap)

    private enum class SelectionCommitMode {
        RASTER,
        EXTERNAL_INSTANCE
    }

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
            } else if (selectionCommitMode != SelectionCommitMode.EXTERNAL_INSTANCE) {
                // External clip selections are rendered independently from the bound raster.
                // Keeping them alive avoids a race where the clip host is hidden before the
                // external selection snapshot is reloaded.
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
        replaceSelectionBitmap(pastedBitmap)
        selectionBounds = RectF(0f, 0f, pastedBitmap.width.toFloat(), pastedBitmap.height.toFloat())
        selectionMatrix = Matrix().apply {
            setTranslate(
                (clipboard.originLeft + offsetPx).coerceIn(0f, max(0, workspaceWidth - pastedBitmap.width).toFloat()),
                (clipboard.originTop + offsetPx).coerceIn(0f, max(0, workspaceHeight - pastedBitmap.height).toFloat())
            )
        }
        resetRotationPivotToSelectionCenter()
        hasSelection = true
        selectionCommitMode = SelectionCommitMode.RASTER
        selectionTransformMode = CanvasSelectionTransformMode.NORMAL
        activeHandle = LassoHandle.NONE
        notifySelectionStateChanged()
        notifySelectionBoundsChanged()
        invalidate()
        return true
    }

    fun loadExternalSelectionSnapshot(
        clipboard: CanvasSelectionClipboard,
        initialCorners: FloatArray? = null
    ): Boolean {
        if (clipboard.bitmap.isRecycled) return false
        if (hasSelection) {
            clearSelection()
        }
        val externalBitmap = clipboard.bitmap.copy(Bitmap.Config.ARGB_8888, false)
        replaceSelectionBitmap(externalBitmap)
        selectionBounds = RectF(0f, 0f, externalBitmap.width.toFloat(), externalBitmap.height.toFloat())
        selectionMatrix = Matrix()
        val destinationCorners = initialCorners
            ?.takeIf { it.size >= 8 }
            ?.copyOf()
        if (destinationCorners != null) {
            selectionMatrix.setPolyToPoly(selectionSourceCorners(), 0, destinationCorners, 0, 4)
        } else {
            selectionMatrix.setTranslate(clipboard.originLeft, clipboard.originTop)
        }
        resetRotationPivotToSelectionCenter()
        hasSelection = true
        selectionCommitMode = SelectionCommitMode.EXTERNAL_INSTANCE
        externalSelectionInitialCorners = buildSelectionCornerPointsInBitmapSpace().copyOf()
        selectionTransformMode = CanvasSelectionTransformMode.NORMAL
        activeHandle = LassoHandle.NONE
        notifySelectionStateChanged()
        notifySelectionBoundsChanged()
        invalidate()
        return true
    }

    private fun areSelectionCornersEquivalent(a: FloatArray?, b: FloatArray?, epsilon: Float = 0.75f): Boolean {
        if (a == null || b == null || a.size < 8 || b.size < 8) return false
        for (index in 0 until 8) {
            if (kotlin.math.abs(a[index] - b[index]) > epsilon) {
                return false
            }
        }
        return true
    }

    fun hasExternalSelection(): Boolean {
        return hasSelection && selectionCommitMode == SelectionCommitMode.EXTERNAL_INSTANCE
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
        flow: Float = 1f,
        hardness: Float = 1f,
        textureStrength: Float = 1f,
        pressureSizeEnabled: Boolean,
        pressureOpacityEnabled: Boolean,
        stabilization: Float,
        smoothing: Float,
        brushShape: BrushShape,
        spacing: Float,
        engineProfile: BrushEngineProfile = legacyBrushEngineProfile(tool, brushShape),
        textureBitmap: Bitmap? = null,
        paperTextureBitmap: Bitmap? = null,
        textureApplicationMode: BrushTextureApplicationMode = BrushTextureApplicationMode.PER_STROKE,
        textureBlendMode: BrushTextureBlendMode = BrushTextureBlendMode.NORMAL,
        tipDensity: Float = 1f,
        tiltResponseProfile: BrushTiltResponseProfile = BrushTiltResponseProfile.NONE,
        adjustDensityByGap: Boolean = false,
        textureDensity: Float = 1f,
        textureEmphasizeDensity: Boolean = false,
        textureBrightness: Float = 0f,
        textureContrast: Float = 0f,
        textureScaleRatio: Float = 1f,
        textureRotationAngle: Float = 0f,
        strokeIntervalMode: BrushStrokeIntervalMode = BrushStrokeIntervalMode.NORMAL,
        fixedStrokeInterval: Float = 0.08f,
        continuousSpraying: Boolean = false,
        tipAngleMode: BrushTipAngleMode = BrushTipAngleMode.STROKE_DIRECTION,
        tipRepeatMethod: BrushTipRepeatMethod = BrushTipRepeatMethod.REPEAT
    ) {
        currentTool = tool
        brushColor = color
        brushSize = size
        brushOpacity = opacity
        brushFlow = flow.coerceIn(0f, 1f)
        brushHardness = hardness.coerceIn(0f, 1f)
        brushTextureStrength = textureStrength.coerceIn(0f, 1f)
        this.pressureSizeEnabled = pressureSizeEnabled
        this.pressureOpacityEnabled = pressureOpacityEnabled
        stabilizationAmount = stabilization
        smoothingAmount = smoothing
        this.brushShape = brushShape
        brushEngineProfile = engineProfile
        brushSpacing = spacing.coerceIn(0f, 1f)
        brushTextureBitmap = textureBitmap?.takeUnless { it.isRecycled }
        brushTextureShader = brushTextureBitmap?.let {
            BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        brushPaperTextureBitmap = paperTextureBitmap?.takeUnless { it.isRecycled }
        brushTextureApplicationMode = textureApplicationMode
        brushTextureBlendMode = textureBlendMode
        brushTipDensity = tipDensity.coerceIn(0.08f, 1f)
        brushTiltResponseProfile = tiltResponseProfile
        brushAdjustDensityByGap = adjustDensityByGap
        brushTextureDensity = textureDensity.coerceIn(0.1f, 1f)
        brushTextureEmphasizeDensity = textureEmphasizeDensity
        brushTextureBrightness = textureBrightness.coerceIn(-1f, 1f)
        brushTextureContrast = textureContrast.coerceIn(-1f, 1f)
        brushTextureScaleRatio = textureScaleRatio.coerceIn(0.25f, 3f)
        brushTextureRotationAngle = textureRotationAngle.coerceIn(-180f, 180f)
        brushStrokeIntervalMode = strokeIntervalMode
        brushFixedStrokeInterval = fixedStrokeInterval.coerceIn(0.01f, 0.42f)
        brushContinuousSpraying = continuousSpraying
        brushTipAngleMode = tipAngleMode
        brushTipRepeatMethod = tipRepeatMethod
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

    fun setOnionSkinStyle(
        enabled: Boolean,
        previousOpacities: List<Float>,
        nextOpacities: List<Float>,
        previousColor: Int,
        nextColor: Int
    ) {
        onionSkinEnabled = enabled
        onionSkinPreviousOpacities = previousOpacities
        onionSkinNextOpacities = nextOpacities
        onionSkinPreviousColor = previousColor
        onionSkinNextColor = nextColor
        onionSkinPreviousPaint.colorFilter = PorterDuffColorFilter(onionSkinPreviousColor, PorterDuff.Mode.SRC_IN)
        onionSkinNextPaint.colorFilter = PorterDuffColorFilter(onionSkinNextColor, PorterDuff.Mode.SRC_IN)
        invalidate()
    }

    fun setVisibleLayerRasters(
        layersBelowCurrent: List<Pair<TiledLayerRaster, Float>>,
        layersAboveCurrent: List<Pair<TiledLayerRaster, Float>>,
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

    fun setPlaybackCompositeBitmap(bitmap: Bitmap?) {
        if (playbackCompositeBitmap === bitmap) return
        playbackCompositeBitmap = bitmap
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

    fun resetZoom() {
        viewportMatrix.reset()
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
        updateInverse()
        pendingHomeViewport = false
        invalidate()
    }

    // ===== Private Helpers =====

    private fun getCurrentScale(): Float {
        viewportMatrix.getValues(matrixValues)
        return matrixValues[Matrix.MSCALE_X]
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

    private fun clampPointToSelectionBounds(local: PointF): PointF {
        if (selectionBounds.isEmpty) return local
        return PointF(
            local.x.coerceIn(selectionBounds.left, selectionBounds.right),
            local.y.coerceIn(selectionBounds.top, selectionBounds.bottom)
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

    private data class LiveStrokeDrawOp(
        val path: Path,
        val paint: Paint,
        val mode: PorterDuff.Mode
    )

    private fun updateInverse() {
        viewportMatrix.invert(inverseMatrix)
    }

    /** Maps screen (touch) coordinates → bitmap coordinates */
    private fun screenToBitmap(sx: Float, sy: Float): PointF {
        val pts = floatArrayOf(sx, sy)
        inverseMatrix.mapPoints(pts)
        return PointF(pts[0], pts[1])
    }

    private fun updatePaint() {
        currentPaint = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            strokeCap = strokeCapForShape(brushShape)
            strokeJoin = strokeJoinForShape(brushShape)
            strokeWidth = brushSize
            maskFilter = null

            when (currentTool) {
                DrawingTool.PEN -> {
                    color = brushColor
                    alpha = (brushOpacity * 255).toInt()
                }
                DrawingTool.BRUSH -> {
                    color = brushColor
                    alpha = (brushOpacity * 180).toInt()
                    strokeWidth = brushSize * 1.5f
                }
                DrawingTool.ERASER -> {
                    color = android.graphics.Color.TRANSPARENT
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                    strokeWidth = brushSize * 2f
                    alpha = 255
                }
                DrawingTool.FILL -> {
                    color = brushColor
                    alpha = (brushOpacity * 255).toInt()
                    style = Paint.Style.FILL
                }
                DrawingTool.LASSO -> {
                    // Lasso uses its own dedicated paint, this Paint is only for drawing strokes
                    color = brushColor
                    alpha = (brushOpacity * 255).toInt()
                }
                DrawingTool.TRANSFORM -> {
                    color = brushColor
                    alpha = (brushOpacity * 255).toInt()
                }
            }
            val softnessRadius = brushEdgeSoftness(
                currentBrushStrokeConfig(hasTexture = false),
                strokeWidth,
                BrushStylusSample.Neutral
            )
            if (softnessRadius > 0.01f) {
                maskFilter = BlurMaskFilter(softnessRadius, BlurMaskFilter.Blur.NORMAL)
            }
        }
    }

    private fun currentBrushStrokeConfig(hasTexture: Boolean = hasCustomTexture()): BrushStrokeConfig {
        return BrushStrokeConfig(
            tool = currentTool,
            shape = brushShape,
            size = brushSize,
            opacity = brushOpacity,
            flow = brushFlow,
            hardness = brushHardness,
            textureStrength = brushTextureStrength,
            spacing = brushSpacing,
            pressureSizeEnabled = pressureSizeEnabled,
            pressureOpacityEnabled = pressureOpacityEnabled,
            hasTexture = hasTexture,
            textureApplicationMode = brushTextureApplicationMode,
            textureBlendMode = brushTextureBlendMode,
            tipDensity = brushTipDensity,
            tiltResponseProfile = brushTiltResponseProfile,
            adjustDensityByGap = brushAdjustDensityByGap,
            textureDensity = brushTextureDensity,
            textureEmphasizeDensity = brushTextureEmphasizeDensity,
            textureBrightness = brushTextureBrightness,
            textureContrast = brushTextureContrast,
            textureScaleRatio = brushTextureScaleRatio,
            textureRotationAngle = brushTextureRotationAngle,
            strokeIntervalMode = brushStrokeIntervalMode,
            fixedStrokeInterval = brushFixedStrokeInterval,
            continuousSpraying = brushContinuousSpraying,
            tipAngleMode = brushTipAngleMode,
            tipRepeatMethod = brushTipRepeatMethod,
            engineProfile = brushEngineProfile
        )
    }

    private fun isStylusEvent(event: MotionEvent): Boolean {
        return event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS ||
            event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER
    }

    private fun resolveInputToolType(event: MotionEvent): BrushInputToolType {
        return when (event.getToolType(0)) {
            MotionEvent.TOOL_TYPE_STYLUS -> BrushInputToolType.STYLUS
            MotionEvent.TOOL_TYPE_ERASER -> BrushInputToolType.ERASER
            else -> BrushInputToolType.FINGER
        }
    }

    private fun resolvePressure(event: MotionEvent): Float {
        if (!isStylusEvent(event)) return 1f
        return event.pressure.coerceIn(0.05f, 1f)
    }

    private fun resolveStylusSample(
        event: MotionEvent,
        rawX: Float,
        rawY: Float
    ): BrushStylusSample {
        val toolType = resolveInputToolType(event)
        val isStylus = toolType != BrushInputToolType.FINGER
        val pressure = if (isStylus) resolvePressure(event) else 1f
        val speed = if (isStylus && lastStylusEventTime > 0L) {
            val deltaMs = (event.eventTime - lastStylusEventTime).coerceAtLeast(1L).toFloat()
            hypot(rawX - lastRawDrawX, rawY - lastRawDrawY) / deltaMs * 16f
        } else {
            0f
        }
        return BrushStylusSample(
            pressure = pressure,
            speed = speed,
            orientationRadians = if (isStylus) event.getAxisValue(MotionEvent.AXIS_ORIENTATION) else 0f,
            tiltRadians = if (isStylus) abs(event.getAxisValue(MotionEvent.AXIS_TILT)).coerceIn(0f, 1.18f) else 0f,
            toolType = toolType
        )
    }

    private fun smoothCoordinate(previous: Float, current: Float, amount: Float): Float {
        if (amount <= 0f) return current
        val follow = 1f - (amount * 0.82f).coerceIn(0f, 0.82f)
        return previous + (current - previous) * follow
    }

    private fun activeBrushProfile(): BrushRenderProfile {
        return resolveBrushRenderProfile(currentBrushStrokeConfig())
    }

    private fun filteredStrokePoint(rawX: Float, rawY: Float, finishing: Boolean = false): PointF {
        val movementSpeed = hypot(rawX - lastRawDrawX, rawY - lastRawDrawY)
        val speedReference = brushSize.coerceAtLeast(6f) * 2.35f
        val liveStabilization = if (finishing) {
            stabilizationAmount
        } else {
            adaptiveStrokeFilterAmount(
                baseAmount = stabilizationAmount,
                speedPx = movementSpeed,
                referenceSize = speedReference,
                maxCompression = 0.36f
            )
        }
        val liveSmoothing = if (finishing) {
            smoothingAmount
        } else {
            adaptiveStrokeFilterAmount(
                baseAmount = smoothingAmount,
                speedPx = movementSpeed,
                referenceSize = speedReference,
                maxCompression = 0.18f
            )
        }

        val stabilizedX = smoothCoordinate(lastRawDrawX, rawX, liveStabilization)
        val stabilizedY = smoothCoordinate(lastRawDrawY, rawY, liveStabilization)
        val smoothedX = smoothCoordinate(lastDrawX, stabilizedX, liveSmoothing)
        val smoothedY = smoothCoordinate(lastDrawY, stabilizedY, liveSmoothing)
        if (!finishing) {
            return PointF(smoothedX, smoothedY)
        }

        val releaseAssist = (
            0.28f +
                (1f - stabilizationAmount.coerceIn(0f, 1f)) * 0.18f +
                (1f - smoothingAmount.coerceIn(0f, 1f)) * 0.12f
            ).coerceIn(0.2f, 0.68f)
        return PointF(
            smoothedX + (rawX - smoothedX) * releaseAssist,
            smoothedY + (rawY - smoothedY) * releaseAssist
        )
    }

    private fun createDynamicPaint(pressure: Float): Paint {
        val config = currentBrushStrokeConfig()
        val sample = activeStylusSample.copy(pressure = pressure.coerceIn(0.05f, 1f))
        val state = createDynamicStrokeState(config, sample)
        return Paint(currentPaint).apply {
            strokeWidth = state.strokeWidth
            alpha = state.alpha
            val softnessRadius = brushEdgeSoftness(config, strokeWidth, sample)
            maskFilter = if (softnessRadius > 0.01f) {
                BlurMaskFilter(softnessRadius, BlurMaskFilter.Blur.NORMAL)
            } else {
                null
            }
        }
    }

    private fun spacingDistance(paint: Paint): Float {
        return resolvedSpacingDistance(currentBrushStrokeConfig(), paint.strokeWidth)
    }

    private fun isStrictContinuousTexturedMode(config: BrushStrokeConfig = currentBrushStrokeConfig()): Boolean {
        return config.hasTexture && effectiveBrushSpacing() <= 0f
    }

    private fun shouldUseActiveStrokePreview(
        config: BrushStrokeConfig = currentBrushStrokeConfig()
    ): Boolean {
        if (effectiveBrushSpacing() > 0f) return false
        if (currentTool == DrawingTool.ERASER) return false
        if (brushShape == BrushShape.CALLIGRAPHY) return false
        return config.hasTexture || config.opacity < 0.999f || config.pressureOpacityEnabled
    }

    private fun buildSegmentBounds(
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        fromPressure: Float,
        toPressure: Float,
        textured: Boolean
    ): RectF {
        val maxPressure = max(fromPressure, toPressure).coerceIn(0.05f, 1f)
        val paint = createDynamicPaint(maxPressure)
        val margin = strokeDirtyMargin(paint.strokeWidth, textured)
        return RectF(
            minOf(fromX, toX) - margin,
            minOf(fromY, toY) - margin,
            maxOf(fromX, toX) + margin,
            maxOf(fromY, toY) + margin
        )
    }

    private fun buildCurvedSegmentBounds(
        startX: Float,
        startY: Float,
        controlX: Float,
        controlY: Float,
        endX: Float,
        endY: Float,
        fromPressure: Float,
        toPressure: Float,
        textured: Boolean
    ): RectF {
        val maxPressure = max(fromPressure, toPressure).coerceIn(0.05f, 1f)
        val paint = createDynamicPaint(maxPressure)
        val margin = strokeDirtyMargin(paint.strokeWidth, textured)
        return RectF(
            minOf(startX, controlX, endX) - margin,
            minOf(startY, controlY, endY) - margin,
            maxOf(startX, controlX, endX) + margin,
            maxOf(startY, controlY, endY) + margin
        )
    }

    private fun requestStrokeInvalidate(bounds: RectF?) {
        val dirtyBounds = bounds ?: return
        val screenRect = RectF(dirtyBounds)
        viewportMatrix.mapRect(screenRect)
        val left = floor(screenRect.left - ACTIVE_STROKE_INVALIDATE_PADDING_PX).toInt()
        val top = floor(screenRect.top - ACTIVE_STROKE_INVALIDATE_PADDING_PX).toInt()
        val right = ceil(screenRect.right + ACTIVE_STROKE_INVALIDATE_PADDING_PX).toInt()
        val bottom = ceil(screenRect.bottom + ACTIVE_STROKE_INVALIDATE_PADDING_PX).toInt()
        postInvalidateOnAnimation(left, top, right, bottom)
    }

    private fun clearActiveStrokePreview() {
        activeStrokeOps.clear()
        activeStrokeBounds = null
    }

    private fun appendActiveStrokeOp(
        path: Path,
        paint: Paint,
        bounds: RectF,
        mode: PorterDuff.Mode = PorterDuff.Mode.SRC
    ): RectF {
        activeStrokeOps.add(LiveStrokeDrawOp(Path(path), Paint(paint), mode))
        activeStrokeBounds = activeStrokeBounds?.apply {
            union(bounds)
        } ?: RectF(bounds)
        return RectF(activeStrokeBounds)
    }

    private fun compositeStrokeOps(canvas: Canvas, ops: List<LiveStrokeDrawOp>, bounds: RectF) {
        val checkpoint = canvas.saveLayer(bounds, null)
        ops.forEach { op ->
            val compositePaint = Paint(op.paint).apply {
                xfermode = PorterDuffXfermode(op.mode)
            }
            canvas.drawPath(op.path, compositePaint)
        }
        canvas.restoreToCount(checkpoint)
    }

    private fun drawActiveStrokePreview(canvas: Canvas) {
        val bounds = activeStrokeBounds ?: return
        if (activeStrokeOps.isEmpty()) return
        compositeStrokeOps(canvas, activeStrokeOps, bounds)
    }

    private fun commitActiveStrokePreview(raster: TiledLayerRaster): RectF? {
        val bounds = activeStrokeBounds ?: return null
        if (activeStrokeOps.isEmpty()) return null
        val commitBounds = RectF(bounds)
        raster.drawOperation(commitBounds) { tileCanvas ->
            compositeStrokeOps(tileCanvas, activeStrokeOps, commitBounds)
        }
        clearActiveStrokePreview()
        return commitBounds
    }

    private fun createContinuousTextureStrokePaint(
        source: Paint,
        config: BrushStrokeConfig
    ): Paint? {
        if (usesSketchBrushStamp(config)) {
            return null
        }
        val texture = brushTextureBitmap ?: return null
        val shader = BitmapShader(texture, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        val strokeWidth = source.strokeWidth.coerceAtLeast(1f)
        val scale = (strokeWidth / max(texture.width, texture.height).toFloat().coerceAtLeast(1f))
            .coerceAtLeast(0.01f)
        val matrix = Matrix().apply {
            setScale(scale, scale)
        }
        shader.setLocalMatrix(matrix)
        return Paint(source).apply {
            style = Paint.Style.STROKE
            strokeCap = strokeCapForShape(brushShape)
            strokeJoin = strokeJoinForShape(brushShape)
            this.shader = shader
            colorFilter = PorterDuffColorFilter(brushColor, PorterDuff.Mode.SRC_IN)
            isFilterBitmap = true
            isDither = true
            alpha = (source.alpha * textureInkAlphaFactor(config)).roundToInt().coerceIn(1, 255)
        }
    }

    private fun usesSketchBrushStamp(config: BrushStrokeConfig = currentBrushStrokeConfig()): Boolean {
        val profile = resolveBrushRenderProfile(config)
        return config.hasTexture &&
            config.textureApplicationMode == BrushTextureApplicationMode.PER_STAMP &&
            (profile.isSketchProfile() || profile == BrushRenderProfile.CHARCOAL) &&
            currentTool != DrawingTool.ERASER &&
            currentTool != DrawingTool.FILL &&
            currentTool != DrawingTool.LASSO &&
            currentTool != DrawingTool.TRANSFORM
    }

    private fun createContinuousProceduralPaint(source: Paint): Paint {
        return Paint(source).apply {
            style = Paint.Style.STROKE
            strokeCap = strokeCapForShape(brushShape)
            strokeJoin = strokeJoinForShape(brushShape)
        }
    }

    private fun drawContinuousTexturedPath(
        raster: TiledLayerRaster,
        path: Path,
        bounds: RectF,
        pressure: Float
    ): RectF {
        val config = currentBrushStrokeConfig(hasTexture = true)
        val sourcePaint = createDynamicPaint(pressure)
        val supportPaint = Paint(sourcePaint).apply {
            style = Paint.Style.STROKE
            strokeCap = strokeCapForShape(brushShape)
            strokeJoin = strokeJoinForShape(brushShape)
            shader = null
            colorFilter = null
            alpha = (sourcePaint.alpha * continuousTexturedSupportAlphaFactor(config)).roundToInt().coerceIn(1, 255)
        }
        val texturePaint = createContinuousTextureStrokePaint(sourcePaint, config)

        raster.drawOperation(bounds) { tileCanvas ->
            tileCanvas.drawPath(path, supportPaint)
            if (texturePaint != null) {
                tileCanvas.drawPath(path, texturePaint)
            }
        }
        strokeHasInitialStamp = false
        lastStampRemainder = 0f
        return bounds
    }

    private fun drawCurvedSegment(
        startX: Float,
        startY: Float,
        controlX: Float,
        controlY: Float,
        endX: Float,
        endY: Float,
        fromPressure: Float,
        toPressure: Float
    ): RectF {
        val raster = currentLayerRaster ?: return RectF()
        val config = currentBrushStrokeConfig()
        val textured = config.hasTexture
        val path = Path().apply {
            moveTo(startX, startY)
            quadTo(controlX, controlY, endX, endY)
        }
        val averagePressure = ((fromPressure + toPressure) * 0.5f).coerceIn(0.05f, 1f)
        if (shouldUseActiveStrokePreview(config)) {
            val bounds = buildCurvedSegmentBounds(
                startX = startX,
                startY = startY,
                controlX = controlX,
                controlY = controlY,
                endX = endX,
                endY = endY,
                fromPressure = fromPressure,
                toPressure = toPressure,
                textured = textured
            )
            if (isStrictContinuousTexturedMode(config)) {
                val sourcePaint = createDynamicPaint(averagePressure)
                val supportPaint = Paint(sourcePaint).apply {
                    style = Paint.Style.STROKE
                    strokeCap = strokeCapForShape(brushShape)
                    strokeJoin = strokeJoinForShape(brushShape)
                    shader = null
                    colorFilter = null
                    alpha = (sourcePaint.alpha * continuousTexturedSupportAlphaFactor(config)).roundToInt().coerceIn(1, 255)
                }
                appendActiveStrokeOp(path, supportPaint, bounds)
                createContinuousTextureStrokePaint(sourcePaint, config)?.let { texturePaint ->
                    appendActiveStrokeOp(path, texturePaint, bounds, mode = PorterDuff.Mode.SRC_OVER)
                }
                strokeHasInitialStamp = false
                lastStampRemainder = 0f
                return RectF(activeStrokeBounds ?: bounds)
            }
            val paint = createContinuousProceduralPaint(createDynamicPaint(averagePressure))
            return appendActiveStrokeOp(path, paint, bounds)
        }
        if (isStrictContinuousTexturedMode(config)) {
            val bounds = buildCurvedSegmentBounds(
                startX = startX,
                startY = startY,
                controlX = controlX,
                controlY = controlY,
                endX = endX,
                endY = endY,
                fromPressure = fromPressure,
                toPressure = toPressure,
                textured = true
            )
            return drawContinuousTexturedPath(
                raster = raster,
                path = path,
                bounds = bounds,
                pressure = averagePressure
            )
        }
        if (textured || effectiveBrushSpacing() > 0f) {
            return drawSegment(
                fromX = startX,
                fromY = startY,
                toX = endX,
                toY = endY,
                fromPressure = fromPressure,
                toPressure = toPressure
            )
        }

        val paint = createContinuousProceduralPaint(
            createDynamicPaint(((fromPressure + toPressure) * 0.5f).coerceIn(0.05f, 1f))
        )
        val bounds = buildCurvedSegmentBounds(
            startX = startX,
            startY = startY,
            controlX = controlX,
            controlY = controlY,
            endX = endX,
            endY = endY,
            fromPressure = fromPressure,
            toPressure = toPressure,
            textured = false
        )
        raster.drawOperation(bounds) { tileCanvas ->
            when (brushShape) {
                BrushShape.ROUND, BrushShape.SQUARE, BrushShape.MARKER, BrushShape.PENCIL, BrushShape.AIRBRUSH -> {
                    tileCanvas.drawPath(path, paint)
                }
                BrushShape.CALLIGRAPHY -> {
                    drawCalligraphySegment(tileCanvas, startX, startY, endX, endY, paint)
                }
            }
        }
        return bounds
    }

    private fun drawSegment(
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        fromPressure: Float,
        toPressure: Float
    ): RectF {
        val raster = currentLayerRaster ?: return RectF()
        val config = currentBrushStrokeConfig()
        val textured = config.hasTexture
        val segmentBounds = buildSegmentBounds(
            fromX = fromX,
            fromY = fromY,
            toX = toX,
            toY = toY,
            fromPressure = fromPressure,
            toPressure = toPressure,
            textured = textured
        )
        val segmentPath = Path().apply {
            moveTo(fromX, fromY)
            lineTo(toX, toY)
        }
        val averagePressure = ((fromPressure + toPressure) * 0.5f).coerceIn(0.05f, 1f)
        if (shouldUseActiveStrokePreview(config)) {
            if (isStrictContinuousTexturedMode(config)) {
                val sourcePaint = createDynamicPaint(averagePressure)
                val supportPaint = Paint(sourcePaint).apply {
                    style = Paint.Style.STROKE
                    strokeCap = strokeCapForShape(brushShape)
                    strokeJoin = strokeJoinForShape(brushShape)
                    shader = null
                    colorFilter = null
                    alpha = (sourcePaint.alpha * continuousTexturedSupportAlphaFactor(config)).roundToInt().coerceIn(1, 255)
                }
                appendActiveStrokeOp(segmentPath, supportPaint, segmentBounds)
                createContinuousTextureStrokePaint(sourcePaint, config)?.let { texturePaint ->
                    appendActiveStrokeOp(segmentPath, texturePaint, segmentBounds, mode = PorterDuff.Mode.SRC_OVER)
                }
                strokeHasInitialStamp = false
                lastStampRemainder = 0f
                return RectF(activeStrokeBounds ?: segmentBounds)
            }
            val paint = createContinuousProceduralPaint(createDynamicPaint(averagePressure))
            return appendActiveStrokeOp(segmentPath, paint, segmentBounds)
        }
        if (isStrictContinuousTexturedMode(config)) {
            return drawContinuousTexturedPath(
                raster = raster,
                path = segmentPath,
                bounds = segmentBounds,
                pressure = averagePressure
            )
        }
        if (textured) {
            drawTexturedSegment(raster, fromX, fromY, toX, toY, fromPressure, toPressure)
            return segmentBounds
        }

        val paint = createContinuousProceduralPaint(
            createDynamicPaint(((fromPressure + toPressure) * 0.5f).coerceIn(0.05f, 1f))
        )

        val spacing = effectiveBrushSpacing()
        if (spacing <= 0.0f) {
            raster.drawOperation(segmentBounds) { tileCanvas ->
                when (brushShape) {
                    BrushShape.ROUND, BrushShape.SQUARE, BrushShape.MARKER, BrushShape.PENCIL, BrushShape.AIRBRUSH -> {
                        tileCanvas.drawLine(fromX, fromY, toX, toY, paint)
                    }
                    BrushShape.CALLIGRAPHY -> {
                        drawCalligraphySegment(tileCanvas, fromX, fromY, toX, toY, paint)
                    }
                }
            }
            return segmentBounds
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
                return segmentBounds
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
        return segmentBounds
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
        val config = currentBrushStrokeConfig()
        val sketchStampMode = usesSketchBrushStamp(config)
        val step = if (sketchStampMode) {
            resolvedStrokeIntervalDistance(config, maxPaint.strokeWidth)
        } else if (effectiveBrushSpacing() > 0f) {
            spacingDistance(maxPaint)
        } else {
            continuousTexturedStepDistance(config, maxPaint.strokeWidth)
        }.coerceAtLeast(1f)

        if (effectiveBrushSpacing() <= 0f && !sketchStampMode) {
            drawContinuousTexturedBase(
                raster = raster,
                fromX = fromX,
                fromY = fromY,
                toX = toX,
                toY = toY,
                pressure = maxPressure
            )
        }
        if (sketchStampMode && distance > 0.001f) {
            drawSketchContinuityBridge(
                raster = raster,
                fromX = fromX,
                fromY = fromY,
                toX = toX,
                toY = toY,
                pressure = ((fromPressure + toPressure) * 0.5f).coerceIn(0.05f, 1f),
                config = config
            )
        }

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

    private fun drawSketchContinuityBridge(
        raster: TiledLayerRaster,
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        pressure: Float,
        config: BrushStrokeConfig
    ) {
        val sourcePaint = createDynamicPaint(pressure)
        val gapRatio = resolvedGapRatio(config, sourcePaint.strokeWidth)
        val bridgeAlphaFactor = sketchContinuityAlphaFactor(config, gapRatio)
        if (bridgeAlphaFactor <= 0f) return
        val bridgeWidthFactor = (
            0.22f +
                (1f - gapRatio.coerceIn(0.08f, 1.2f)) * 0.18f +
                (1f - config.hardness.coerceIn(0f, 1f)) * 0.08f
            ).coerceIn(0.2f, 0.48f)
        val bridgePaint = Paint(sourcePaint).apply {
            alpha = (sourcePaint.alpha * bridgeAlphaFactor).roundToInt().coerceIn(1, 255)
            shader = null
            colorFilter = null
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = (sourcePaint.strokeWidth * bridgeWidthFactor).coerceAtLeast(0.8f)
            val softness = (strokeWidth * (0.12f + (1f - config.hardness.coerceIn(0f, 1f)) * 0.08f))
                .coerceAtMost(sourcePaint.strokeWidth * 0.18f)
            maskFilter = if (softness > 0.01f) {
                BlurMaskFilter(softness, BlurMaskFilter.Blur.NORMAL)
            } else {
                null
            }
        }
        val margin = sourcePaint.strokeWidth * 1.5f
        val bounds = RectF(
            minOf(fromX, toX) - margin,
            minOf(fromY, toY) - margin,
            maxOf(fromX, toX) + margin,
            maxOf(fromY, toY) + margin
        )
        raster.drawOperation(bounds) { tileCanvas ->
            tileCanvas.drawLine(fromX, fromY, toX, toY, bridgePaint)
        }
    }

    private fun interpolatePressure(start: Float, end: Float, fraction: Float): Float {
        return resolvedInterpolatePressure(start, end, fraction)
    }

    private fun effectiveBrushSpacing(): Float {
        return resolvedEffectiveBrushSpacing(currentBrushStrokeConfig())
    }

    private fun effectiveStampFootprint(paint: Paint): Float {
        return resolvedEffectiveStampFootprint(currentBrushStrokeConfig(), paint.strokeWidth)
    }

    private fun texturedContinuityStepFactor(): Float {
        return resolvedTexturedContinuityStepFactor(currentBrushStrokeConfig())
    }

    private fun drawStamp(raster: TiledLayerRaster, x: Float, y: Float, paint: Paint, angle: Float) {
        val half = paint.strokeWidth
        val bounds = RectF(x - half, y - half, x + half, y + half)
        raster.drawOperation(bounds) { canvas ->
            if (hasCustomTexture()) {
                drawTextureStamp(canvas, x, y, paint, angle)
                return@drawOperation
            }
            when (brushShape) {
                BrushShape.ROUND, BrushShape.MARKER, BrushShape.PENCIL, BrushShape.AIRBRUSH -> {
                    val fill = Paint(paint).apply {
                        style = Paint.Style.FILL
                    }
                    canvas.drawCircle(x, y, paint.strokeWidth * 0.5f, fill)
                }
                BrushShape.SQUARE -> {
                    val squareHalf = paint.strokeWidth * 0.5f
                    val fill = Paint(paint).apply { style = Paint.Style.FILL }
                    canvas.drawRect(x - squareHalf, y - squareHalf, x + squareHalf, y + squareHalf, fill)
                }
                BrushShape.CALLIGRAPHY -> {
                    drawCalligraphyStamp(canvas, x, y, paint, angle)
                }
            }
        }
    }

    private fun hasCustomTexture(): Boolean {
        return brushTextureBitmap != null &&
            brushTextureShader != null &&
            currentTool != DrawingTool.ERASER &&
            currentTool != DrawingTool.FILL &&
            currentTool != DrawingTool.LASSO &&
            currentTool != DrawingTool.TRANSFORM
    }

    private fun drawTextureStamp(canvas: Canvas, x: Float, y: Float, paint: Paint, angle: Float) {
        val texture = brushTextureBitmap ?: return
        val shader = brushTextureShader ?: return
        val textureConfig = currentBrushStrokeConfig()
        if (usesSketchBrushStamp(textureConfig)) {
            drawSketchTextureStamp(
                canvas = canvas,
                tipTexture = texture,
                config = textureConfig,
                x = x,
                y = y,
                paint = paint,
                angle = angle
            )
            return
        }
        val stampSize = paint.strokeWidth.coerceAtLeast(1f) *
            textureStampScaleMultiplier(textureConfig, activeStylusSample)
        val (offsetX, offsetY) = textureStampOffset(
            config = textureConfig,
            sample = activeStylusSample,
            stampSize = stampSize,
            x = x,
            y = y
        )
        val stampCenterX = x + offsetX
        val stampCenterY = y + offsetY
        val half = stampSize * 0.5f
        val scale = stampSize / max(texture.width, texture.height).toFloat().coerceAtLeast(1f)
        val scaledWidth = texture.width * scale
        val scaledHeight = texture.height * scale
        val rotation = angle + textureRotationOffset(textureConfig, activeStylusSample, x, y)

        brushTextureMatrix.reset()
        brushTextureMatrix.setScale(scale, scale)
        brushTextureMatrix.postTranslate(
            stampCenterX - scaledWidth * 0.5f,
            stampCenterY - scaledHeight * 0.5f
        )
        if (rotation != 0f) {
            brushTextureMatrix.postRotate(
                Math.toDegrees(rotation.toDouble()).toFloat(),
                stampCenterX,
                stampCenterY
            )
        }
        shader.setLocalMatrix(brushTextureMatrix)

        val textureAlpha = (paint.alpha * textureInkAlphaFactor(textureConfig)).roundToInt().coerceIn(1, 255)
        val stampPaint = Paint(paint).apply {
            style = Paint.Style.FILL
            strokeWidth = 0f
            this.shader = shader
            colorFilter = PorterDuffColorFilter(brushColor, PorterDuff.Mode.SRC_IN)
            isFilterBitmap = true
            isDither = true
            alpha = textureAlpha
        }
        canvas.drawOval(
            stampCenterX - half,
            stampCenterY - half,
            stampCenterX + half,
            stampCenterY + half,
            stampPaint
        )
    }

    private fun drawSketchTextureStamp(
        canvas: Canvas,
        tipTexture: Bitmap,
        config: BrushStrokeConfig,
        x: Float,
        y: Float,
        paint: Paint,
        angle: Float
    ) {
        val gapRatio = resolvedGapRatio(config, paint.strokeWidth)
        val density = resolvedTipDensity(config, activeStylusSample, gapRatio)
        val textureDensity = resolvedTextureDensity(config, activeStylusSample)
        val graphiteShade = graphiteShadeProgress(config, activeStylusSample)
        val stampSize = paint.strokeWidth.coerceAtLeast(1f) *
            textureStampScaleMultiplier(config, activeStylusSample)
        val widthScale = 1f + graphiteShade * 0.38f
        val heightScale = (1f - graphiteShade * 0.1f).coerceAtLeast(0.78f)
        val (offsetX, offsetY) = textureStampOffset(
            config = config,
            sample = activeStylusSample,
            stampSize = stampSize,
            x = x,
            y = y
        )
        val stampCenterX = x + offsetX
        val stampCenterY = y + offsetY
        val baseScale = stampSize / max(tipTexture.width, tipTexture.height).toFloat().coerceAtLeast(1f)
        val scaledWidth = tipTexture.width * baseScale * widthScale
        val scaledHeight = tipTexture.height * baseScale * heightScale
        val halfWidth = scaledWidth * 0.5f
        val halfHeight = scaledHeight * 0.5f
        val rotation = resolvedTipAngleRadians(config, activeStylusSample, angle, x, y)
        val stampBounds = RectF(
            stampCenterX - halfWidth,
            stampCenterY - halfHeight,
            stampCenterX + halfWidth,
            stampCenterY + halfHeight
        )
        val bodyAlpha = (paint.alpha * density * sketchBodyAlphaFactor(config)).roundToInt().coerceIn(1, 255)
        val edgeAlpha = (bodyAlpha * sketchEdgeAlphaFactor(config))
            .roundToInt()
            .coerceIn(1, 255)
        brushTextureMatrix.reset()
        brushTextureMatrix.postTranslate(-tipTexture.width / 2f, -tipTexture.height / 2f)
        brushTextureMatrix.postScale(baseScale * widthScale, baseScale * heightScale)
        if (rotation != 0f) {
            brushTextureMatrix.postRotate(
                Math.toDegrees(rotation.toDouble()).toFloat(),
                0f,
                0f
            )
        }
        brushTextureMatrix.postTranslate(stampCenterX, stampCenterY)

        val graphiteLayer = canvas.saveLayer(stampBounds, null)
        canvas.drawRect(
            stampBounds,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = brushColor
                alpha = bodyAlpha
                style = Paint.Style.FILL
                isDither = true
            }
        )
        canvas.drawBitmap(
            tipTexture,
            brushTextureMatrix,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                isDither = true
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
        )
        canvas.restoreToCount(graphiteLayer)

        val coreAlpha = (bodyAlpha * sketchCoreAlphaFactor(config)).roundToInt().coerceIn(0, 255)
        if (coreAlpha > 0) {
            canvas.drawBitmap(
                tipTexture,
                Matrix().apply {
                    postTranslate(-tipTexture.width / 2f, -tipTexture.height / 2f)
                    postScale(
                        baseScale * widthScale * sketchCoreWidthScale(config),
                        baseScale * heightScale * sketchCoreHeightScale(config)
                    )
                    if (rotation != 0f) {
                        postRotate(Math.toDegrees(rotation.toDouble()).toFloat(), 0f, 0f)
                    }
                    postTranslate(stampCenterX, stampCenterY)
                },
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = PorterDuffColorFilter(brushColor, PorterDuff.Mode.SRC_IN)
                    alpha = coreAlpha
                    isDither = true
                }
            )
        }

        canvas.drawBitmap(
            tipTexture,
            brushTextureMatrix,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = PorterDuffColorFilter(brushColor, PorterDuff.Mode.SRC_IN)
                alpha = edgeAlpha
                isDither = true
            }
        )

        val paperAlpha = (paint.alpha * textureDensity * resolvedTextureToneAlpha(config)).roundToInt().coerceIn(0, 255)
        if (paperAlpha <= 0 || config.textureApplicationMode != BrushTextureApplicationMode.PER_STAMP) {
            return
        }

        val layerCheckpoint = canvas.saveLayer(stampBounds, null)
        val fillPaint = createSketchStampFillPaint(
            config = config,
            stampBounds = stampBounds,
            alpha = paperAlpha,
            rotation = textureRotationOffset(config, activeStylusSample, x, y)
        )
        canvas.drawRect(stampBounds, fillPaint)
        canvas.drawBitmap(
            tipTexture,
            brushTextureMatrix,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                isDither = true
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
        )
        canvas.restoreToCount(layerCheckpoint)
    }

    private fun createSketchStampFillPaint(
        config: BrushStrokeConfig,
        stampBounds: RectF,
        alpha: Int,
        rotation: Float
    ): Paint {
        val paperTexture = brushPaperTextureBitmap
        if (paperTexture == null || config.textureApplicationMode != BrushTextureApplicationMode.PER_STAMP) {
            return Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = brushColor
                this.alpha = alpha
                style = Paint.Style.FILL
            }
        }
        val shader = BitmapShader(paperTexture, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        val maxDimension = max(paperTexture.width, paperTexture.height).toFloat().coerceAtLeast(1f)
        val paperScale = (
            stampBounds.width().coerceAtLeast(stampBounds.height()) /
                maxDimension *
                config.textureScaleRatio.coerceIn(0.25f, 3f)
            ).coerceIn(0.14f, 2.2f)
        brushPaperTextureMatrix.reset()
        brushPaperTextureMatrix.setScale(paperScale, paperScale)
        if (rotation != 0f) {
            brushPaperTextureMatrix.postRotate(
                Math.toDegrees(rotation.toDouble()).toFloat(),
                0f,
                0f
            )
        }
        brushPaperTextureMatrix.postTranslate(
            stampBounds.left * 0.37f,
            stampBounds.top * 0.37f
        )
        shader.setLocalMatrix(brushPaperTextureMatrix)
        return Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            this.shader = shader
            colorFilter = PorterDuffColorFilter(brushColor, PorterDuff.Mode.SRC_IN)
            this.alpha = alpha
            isDither = true
            style = Paint.Style.FILL
        }
    }

    private fun drawContinuousTexturedBase(
        raster: TiledLayerRaster,
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        pressure: Float
    ) {
        val config = currentBrushStrokeConfig(hasTexture = true)
        val baseAlphaFactor = continuousTexturedSupportAlphaFactor(config)
        if (baseAlphaFactor <= 0f) return
        val paint = createDynamicPaint(pressure).let { source ->
            Paint(source).apply {
                alpha = (source.alpha * baseAlphaFactor).roundToInt().coerceIn(1, 255)
                shader = null
                colorFilter = null
                style = Paint.Style.STROKE
            }
        }
        val margin = paint.strokeWidth * 2.2f
        val bounds = RectF(
            minOf(fromX, toX) - margin,
            minOf(fromY, toY) - margin,
            maxOf(fromX, toX) + margin,
            maxOf(fromY, toY) + margin
        )
        raster.drawOperation(bounds) { tileCanvas ->
            when (brushShape) {
                BrushShape.CALLIGRAPHY -> drawCalligraphySegment(tileCanvas, fromX, fromY, toX, toY, paint)
                else -> tileCanvas.drawLine(fromX, fromY, toX, toY, paint)
            }
        }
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

    override fun onDetachedFromWindow() {
        fillRequestVersion++
        fillInProgress = false
        onionSkinPrevious = emptyList()
        onionSkinNext = emptyList()
        clearTransientBitmapStateForDetach()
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

        if (onionSkinEnabled) {
            // Onion skin previous frames
            onionSkinPrevious.forEachIndexed { index, bitmap ->
                val opacity = onionSkinPreviousOpacities.getOrNull(index)?.coerceIn(0f, 1f) ?: return@forEachIndexed
                if (!bitmap.isRecycled && opacity > 0f) {
                    onionSkinPreviousPaint.alpha = (opacity * 255).roundToInt()
                    drawBitmapFit(canvas, bitmap, onionSkinPreviousPaint, stageRect)
                }
            }

            // Onion skin next frames
            onionSkinNext.forEachIndexed { index, bitmap ->
                val opacity = onionSkinNextOpacities.getOrNull(index)?.coerceIn(0f, 1f) ?: return@forEachIndexed
                if (!bitmap.isRecycled && opacity > 0f) {
                    onionSkinNextPaint.alpha = (opacity * 255).roundToInt()
                    drawBitmapFit(canvas, bitmap, onionSkinNextPaint, stageRect)
                }
            }
            onionSkinPreviousPaint.alpha = 255
            onionSkinNextPaint.alpha = 255
        }

        val cachedPlaybackComposite = playbackCompositeBitmap
        if (cachedPlaybackComposite != null && !cachedPlaybackComposite.isRecycled) {
            compositeLayerPaint.alpha = 255
            canvas.drawBitmap(
                cachedPlaybackComposite,
                stageLeft.toFloat(),
                stageTop.toFloat(),
                compositeLayerPaint
            )
        } else {
            visibleLayersBelowCurrent.forEach { (raster, opacity) ->
                compositeLayerPaint.alpha = (opacity.coerceIn(0f, 1f) * 255).toInt()
                raster.renderOnto(canvas, paint = compositeLayerPaint)
            }

            if (showCurrentLayerBitmap) {
                compositeLayerPaint.alpha = (currentLayerOpacity.coerceIn(0f, 1f) * 255).toInt()
                currentLayerRaster?.renderOnto(canvas, paint = compositeLayerPaint)
            }

            visibleLayersAboveCurrent.forEach { (raster, opacity) ->
                compositeLayerPaint.alpha = (opacity.coerceIn(0f, 1f) * 255).toInt()
                raster.renderOnto(canvas, paint = compositeLayerPaint)
            }
        }
        compositeLayerPaint.alpha = 255

        if (isDrawing && activeStrokeOps.isNotEmpty()) {
            drawActiveStrokePreview(canvas)
        }

        // Lasso overlay (in viewport/bitmap space, drawn inside viewportMatrix)
        // Hide selection during playback/scrub to avoid "clone" artifact
        if ((isSelectionToolActive() || hasSelection) && playbackCompositeBitmap == null) {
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
                val corners = floatArrayOf(
                    mappedCorners[0], mappedCorners[1],
                    mappedCorners[2], mappedCorners[3],
                    mappedCorners[4], mappedCorners[5],
                    mappedCorners[6], mappedCorners[7],
                    mappedCorners[0], mappedCorners[1]
                )
                val outlinePath = Path().apply {
                    moveTo(corners[0], corners[1])
                    for (i in 1..4) lineTo(corners[i * 2], corners[i * 2 + 1])
                    close()
                }
                canvas.drawPath(outlinePath, lassoFillPaint)
                canvas.drawPath(outlinePath, lassoPaint)

                // Draw selection handles for the active selection tool.
                val handles = buildSelectionHandlePointsInBitmapSpace()
                // Keep handles visually stable across zoom levels
                val vals = FloatArray(9); viewportMatrix.getValues(vals)
                val vScale = vals[android.graphics.Matrix.MSCALE_X].coerceAtLeast(0.1f)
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

        canvas.restore()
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

    private fun isAdvancedTransformToolActive(): Boolean {
        return currentTool == DrawingTool.TRANSFORM
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Ignore touches in the bottom exclusion zone (timeline overlay area)
        if (excludeBottomPx > 0f && event.y > height - excludeBottomPx) {
            return false
        }

        if (fillInProgress) {
            return true
        }

        // ─── A dedicated flag so we push undo exactly once per stroke ───────────
        // (Path.isEmpty is always false after moveTo, so we track this separately)

        when (event.actionMasked) {

            // ─── FINGER DOWN ──────────────────────────────────────────────────────
            MotionEvent.ACTION_DOWN -> {
                activePointerCount = 1
                isPanZooming = false
                multiTouchMaxFingers = 1
                multiTouchMoved = false
                strokeUndoSaved = false
                lastStampRemainder = 0f
                strokeHasInitialStamp = false
                activeStylusSample = BrushStylusSample.Neutral
                lastStylusEventTime = 0L
                clearActiveStrokePreview()
                multiTouchStartX[0] = event.x
                multiTouchStartY[0] = event.y

                // LASSO: handle selection or start lasso path — must come before isDrawing
                if (isSelectionToolActive()) {
                    if (layerLocked) return true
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
                            if (selectionTransformMode == CanvasSelectionTransformMode.FREE_DEFORM_4_POINT) {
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
                            }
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
                        lassoPath = Path().apply { moveTo(bp.x, bp.y) }
                        lassoPoints.clear(); lassoPoints.add(PointF(bp.x, bp.y))
                        isDrawingLasso = true
                    }
                    return true
                }

                pendingOutsideSelectionTouch = false
                pendingOutsideSelectionMoved = false

                // FILL: record where the tap was; actual fill on ACTION_UP (avoids firing on pinch)
                if (currentTool == DrawingTool.FILL) {
                    if (layerLocked) return true
                    isDrawing = false
                    return true
                }

                if (layerLocked) {
                    isDrawing = false
                    return true
                }

                // PEN / BRUSH / ERASER: start stroke
                val bp = screenToBitmap(event.x, event.y)
                val sample = resolveStylusSample(event, bp.x, bp.y)
                isDrawing = true
                currentPath = Path()
                currentPath.moveTo(bp.x, bp.y)
                lastDrawX = bp.x
                lastDrawY = bp.y
                lastRawDrawX = bp.x
                lastRawDrawY = bp.y
                lastStrokeAnchorX = bp.x
                lastStrokeAnchorY = bp.y
                activeStylusSample = sample
                lastDrawPressure = sample.pressure
                lastStylusEventTime = event.eventTime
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
                // Cancel any in-progress single-finger action
                if (isDrawing) { isDrawing = false; currentPath.reset(); clearActiveStrokePreview(); invalidate() }
                if (isDrawingLasso) { isDrawingLasso = false; lassoPath = Path(); lassoPoints.clear() }
                if (pendingOutsideSelectionTouch) {
                    pendingOutsideSelectionTouch = false
                    pendingOutsideSelectionMoved = false
                    multiTouchMoved = true
                }
                strokeHasInitialStamp = false
                lastStampRemainder = 0f
                activeStylusSample = BrushStylusSample.Neutral
                lastStylusEventTime = 0L
                if (currentTool == DrawingTool.LASSO && hasSelection && beginSelectionMultiTransform(event)) {
                    multiTouchMoved = true
                    isPanZooming = false
                    return true
                }
                endSelectionMultiTransform()
                activeHandle = LassoHandle.NONE
                isPanZooming = true
                lastPanFocusX = getFocusX(event)
                lastPanFocusY = getFocusY(event)
                scaleDetector.onTouchEvent(event)
                return true
            }

            // ─── MOVE ─────────────────────────────────────────────────────────────
            MotionEvent.ACTION_MOVE -> {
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
                        lassoPath = Path().apply {
                            moveTo(start.x, start.y)
                            lineTo(now.x, now.y)
                        }
                        lassoPoints.clear()
                        lassoPoints.add(start)
                        lassoPoints.add(PointF(now.x, now.y))
                        isDrawingLasso = true
                        pendingOutsideSelectionTouch = false
                        invalidate()
                        return true
                    }
                    return true
                }
                if (isPanZooming && event.pointerCount >= 2) {
                    scaleDetector.onTouchEvent(event)
                    for (i in 0 until minOf(event.pointerCount, 5)) {
                        val dx = event.getX(i) - multiTouchStartX.getOrElse(i) { event.getX(i) }
                        val dy = event.getY(i) - multiTouchStartY.getOrElse(i) { event.getY(i) }
                        if (dx*dx + dy*dy > tapThreshold * tapThreshold) multiTouchMoved = true
                    }
                    val fx = getFocusX(event); val fy = getFocusY(event)
                    viewportMatrix.postTranslate(fx - lastPanFocusX, fy - lastPanFocusY)
                    updateInverse()
                    lastPanFocusX = fx; lastPanFocusY = fy
                    invalidate(); return true
                }

                // Pen/brush/eraser stroke
                if (isDrawing && event.pointerCount == 1) {
                    if (!strokeUndoSaved) {
                        onStrokeStarting?.invoke()
                        strokeUndoSaved = true
                    }
                    val rawPoint = screenToBitmap(event.x, event.y)
                    val sample = resolveStylusSample(event, rawPoint.x, rawPoint.y)
                    activeStylusSample = sample
                    val filteredPoint = filteredStrokePoint(rawPoint.x, rawPoint.y)
                    val pressure = ((lastDrawPressure + sample.pressure) / 2f).coerceIn(0.05f, 1f)
                    val midX = (lastDrawX + filteredPoint.x) * 0.5f
                    val midY = (lastDrawY + filteredPoint.y) * 0.5f

                    val dirtyBounds = drawCurvedSegment(
                        startX = lastStrokeAnchorX,
                        startY = lastStrokeAnchorY,
                        controlX = lastDrawX,
                        controlY = lastDrawY,
                        endX = midX,
                        endY = midY,
                        fromPressure = lastDrawPressure,
                        toPressure = pressure
                    )

                    currentPath = Path().apply { moveTo(filteredPoint.x, filteredPoint.y) }
                    lastRawDrawX = rawPoint.x
                    lastRawDrawY = rawPoint.y
                    lastStrokeAnchorX = midX
                    lastStrokeAnchorY = midY
                    lastDrawX = filteredPoint.x
                    lastDrawY = filteredPoint.y
                    lastDrawPressure = pressure
                    lastStylusEventTime = event.eventTime
                    requestStrokeInvalidate(dirtyBounds); return true
                }

                // Lasso draw
                if (isDrawingLasso && event.pointerCount == 1) {
                    val bp = screenToBitmap(event.x, event.y)
                    lassoPath.lineTo(bp.x, bp.y)
                    lassoPoints.add(PointF(bp.x, bp.y))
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
                if (isSelectionMultiTransforming) {
                    endSelectionMultiTransform()
                }
                if (isPanZooming && activePointerCount >= 2) {
                    lastPanFocusX = getFocusXExcluding(event, event.actionIndex)
                    lastPanFocusY = getFocusYExcluding(event, event.actionIndex)
                } else {
                    isPanZooming = false
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (isSelectionMultiTransforming) {
                    endSelectionMultiTransform()
                }
                if (pendingOutsideSelectionTouch) {
                    if (hasSelection) {
                        stampSelection()
                    }
                    // Notify tap outside selection for clip hit-testing
                    if (!pendingOutsideSelectionMoved) {
                        val bp = screenToBitmap(event.x, event.y)
                        onCanvasTapOutsideSelection?.invoke(bp.x, bp.y)
                    }
                    pendingOutsideSelectionTouch = false
                    pendingOutsideSelectionMoved = false
                    activePointerCount = 0; isPanZooming = false
                    multiTouchMaxFingers = 0; multiTouchMoved = false
                    return true
                }
                // Lasso close
                if (isDrawingLasso) {
                    isDrawingLasso = false
                    if (lassoPoints.size <= 1) {
                        // Single-point tap — try hit-testing clips instead of creating empty selection
                        val bp = screenToBitmap(event.x, event.y)
                        onCanvasTapOutsideSelection?.invoke(bp.x, bp.y)
                        lassoPath.reset()
                        lassoPoints.clear()
                    } else {
                        lassoPath.close()
                        onStrokeStarting?.invoke()
                        captureSelection()
                    }
                    invalidate()
                    activePointerCount = 0; isPanZooming = false
                    multiTouchMaxFingers = 0; multiTouchMoved = false
                    return true
                }
                // Handle release
                if (hasSelection && activeHandle != LassoHandle.NONE) {
                    activeHandle = LassoHandle.NONE
                    activePointerCount = 0; isPanZooming = false
                    multiTouchMaxFingers = 0; multiTouchMoved = false
                    return true
                }
                // Fill: execute now (only if single-finger, not a pinch)
                if (currentTool == DrawingTool.FILL && multiTouchMaxFingers == 1) {
                    if (layerLocked) return true
                    val bp = screenToBitmap(event.x, event.y)
                    val stageRect = Rect(stageLeft, stageTop, stageLeft + projectCanvasWidth, stageTop + projectCanvasHeight)
                    val raster = currentLayerRaster
                    if (raster != null) {
                        val tapX = bp.x.toInt()
                        val tapY = bp.y.toInt()
                        startAsyncFill(raster, tapX, tapY, stageRect)
                    }
                    activePointerCount = 0; isPanZooming = false
                    multiTouchMaxFingers = 0; multiTouchMoved = false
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
                    val sample = resolveStylusSample(event, bp.x, bp.y)
                    activeStylusSample = sample
                    val endPressure = ((lastDrawPressure + sample.pressure) / 2f).coerceIn(0.05f, 1f)
                    drawCurvedSegment(
                        startX = lastStrokeAnchorX,
                        startY = lastStrokeAnchorY,
                        controlX = lastDrawX,
                        controlY = lastDrawY,
                        endX = filteredEndPoint.x,
                        endY = filteredEndPoint.y,
                        fromPressure = lastDrawPressure,
                        toPressure = endPressure
                    )
                    currentLayerRaster?.let { raster ->
                        commitActiveStrokePreview(raster)
                    }
                    if (!isStrictContinuousTexturedMode() && (hasCustomTexture() || effectiveBrushSpacing() > 0f)) {
                        val paint = createDynamicPaint(endPressure)
                        val stampAngle = atan2(bp.y - filteredEndPoint.y, bp.x - filteredEndPoint.x)
                        currentLayerRaster?.let { raster ->
                            drawStamp(raster, bp.x, bp.y, paint, stampAngle)
                        }
                    }
                    isDrawing = false
                    currentPath.reset()
                    postInvalidateOnAnimation()
                    notifyDrawingFinished()
                    lastStampRemainder = 0f
                    strokeHasInitialStamp = false
                    lastStylusEventTime = 0L
                    activeStylusSample = BrushStylusSample.Neutral
                } else if (!multiTouchMoved && multiTouchMaxFingers >= 2) {
                    if (multiTouchMaxFingers == 2) onUndoRequested?.invoke()
                    else if (multiTouchMaxFingers >= 3) onRedoRequested?.invoke()
                }
                activePointerCount = 0; isPanZooming = false
                multiTouchMaxFingers = 0; multiTouchMoved = false
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                isDrawing = false; isDrawingLasso = false
                isPanZooming = false; activePointerCount = 0
                activeHandle = LassoHandle.NONE
                endSelectionMultiTransform()
                pendingOutsideSelectionTouch = false
                pendingOutsideSelectionMoved = false
                clearActiveStrokePreview()
                lastStampRemainder = 0f
                strokeHasInitialStamp = false
                lastStylusEventTime = 0L
                activeStylusSample = BrushStylusSample.Neutral
                multiTouchMaxFingers = 0
                multiTouchMoved = false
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

    /** Extracts selected region from the drawing bitmap, clears it from canvas. */
    private fun captureSelection() {
        if (lassoPoints.size < 3) return
        val raster = currentLayerRaster ?: return

        // Bounding box of lasso points in bitmap space
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
        var maxX = Float.MIN_VALUE; var maxY = Float.MIN_VALUE
        for (p in lassoPoints) {
            if (p.x < minX) minX = p.x; if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x; if (p.y > maxY) maxY = p.y
        }
        val left = minX.coerceIn(0f, workspaceWidth.toFloat()).toInt()
        val top  = minY.coerceIn(0f, workspaceHeight.toFloat()).toInt()
        val right  = maxX.coerceIn(0f, workspaceWidth.toFloat()).toInt()
        val bottom = maxY.coerceIn(0f, workspaceHeight.toFloat()).toInt()
        val w = (right - left).coerceAtLeast(1)
        val h = (bottom - top).coerceAtLeast(1)

        // Build lasso-shaped selection bitmap (transparent outside lasso)
        val selBitmap = raster.snapshot(Rect(left, top, right, bottom))
        val selCanvas = Canvas(selBitmap)
        val localPath = Path(lassoPath).also { it.offset(-left.toFloat(), -top.toFloat()) }
        selCanvas.clipPath(localPath)
        // Keep only pixels inside the lasso.
        val maskedBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val maskedCanvas = Canvas(maskedBitmap)
        maskedCanvas.clipPath(localPath)
        maskedCanvas.drawBitmap(selBitmap, 0f, 0f, null)
        if (!selBitmap.isRecycled) {
            selBitmap.recycle()
        }

        replaceSelectionBitmap(maskedBitmap)
        // Store bounds in LOCAL coordinates (0..w, 0..h).
        // selectionMatrix holds the translate to bitmap space.
        // This prevents double-offset when computing handle positions via selectionMatrix.mapPoints().
        selectionBounds = RectF(0f, 0f, w.toFloat(), h.toFloat())
        selectionMatrix = Matrix().apply { setTranslate(left.toFloat(), top.toFloat()) }
        resetRotationPivotToSelectionCenter()
        // Erase lasso-shaped area from the drawing
        raster.clearPath(
            path = lassoPath,
            bounds = RectF(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
        )

        hasSelection = true
        selectionTransformMode = CanvasSelectionTransformMode.NORMAL
        notifySelectionStateChanged()
        notifySelectionBoundsChanged()
        lassoPoints.clear()
        lassoPath = Path()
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
        replaceSelectionBitmap(rendered.bitmap)
        selectionBounds = RectF(0f, 0f, rendered.bitmap.width.toFloat(), rendered.bitmap.height.toFloat())
        selectionMatrix = Matrix().apply { setTranslate(rendered.originLeft, rendered.originTop) }
        resetRotationPivotToSelectionCenter()
        selectionTransformMode = CanvasSelectionTransformMode.NORMAL
        notifySelectionBoundsChanged()
    }

    /** Stamps (commits) the transformed selection onto the drawing canvas. */
    fun stampSelection() {
        val sel = selectionBitmap ?: return
        if (sel.isRecycled) return
        if (selectionCommitMode == SelectionCommitMode.EXTERNAL_INSTANCE) {
            val corners = buildSelectionCornerPointsInBitmapSpace()
            if (!areSelectionCornersEquivalent(externalSelectionInitialCorners, corners)) {
                onExternalSelectionCommitted?.invoke(corners.copyOf())
            }
            clearSelection()
            invalidate()
            return
        }
        if (selectionTransformMode == CanvasSelectionTransformMode.FREE_DEFORM_4_POINT) {
            currentLayerRaster?.drawBitmapMeshTransformed(
                bitmap = sel,
                meshWidth = FREE_DEFORM_MESH_WIDTH,
                meshHeight = FREE_DEFORM_MESH_HEIGHT,
                verts = buildSelectionMeshVerticesInBitmapSpace()
            )
        } else {
            currentLayerRaster?.drawBitmapTransformed(sel, selectionMatrix)
        }
        clearSelection()
        notifyDrawingFinished()
        invalidate()
    }

    /** Discards the current selection without stamping. */
    fun clearSelection() {
        replaceSelectionBitmap(null)
        hasSelection = false
        selectionCommitMode = SelectionCommitMode.RASTER
        externalSelectionInitialCorners = null
        activeHandle = LassoHandle.NONE
        pendingOutsideSelectionTouch = false
        pendingOutsideSelectionMoved = false
        selectionTransformMode = CanvasSelectionTransformMode.NORMAL
        selectionMatrix = Matrix()
        selectionBounds = RectF()
        rotationPivotLocal = PointF()
        notifySelectionStateChanged()
        notifySelectionBoundsChanged()
        invalidate()
    }

    private fun notifyDrawingFinished() {
        onDrawingFinished?.invoke()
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

        fillExecutor.execute {
            val result = runCatching {
                computeFillResult(raster, tapX, tapY, stageRect)
            }.getOrNull()
            mainHandler.post {
                if (fillRequestVersion != requestVersion || currentLayerRaster !== raster) {
                    recycleTransientBitmap(result?.bitmap)
                    fillInProgress = false
                    return@post
                }

                if (result != null) {
                    onStrokeStarting?.invoke()
                    raster.replaceRect(result.rect, result.bitmap)
                    recycleTransientBitmap(result.bitmap)
                    invalidate()
                    notifyDrawingFinished()
                }
                fillInProgress = false
            }
        }
    }

    internal fun clearTransientBitmapStateForDetach() {
        replaceSelectionBitmap(null)
        hasSelection = false
        selectionCommitMode = SelectionCommitMode.RASTER
        externalSelectionInitialCorners = null
        activeHandle = LassoHandle.NONE
        pendingOutsideSelectionTouch = false
        pendingOutsideSelectionMoved = false
        selectionTransformMode = CanvasSelectionTransformMode.NORMAL
        selectionMatrix = Matrix()
        selectionBounds = RectF()
        rotationPivotLocal = PointF()
    }

    private fun replaceSelectionBitmap(nextBitmap: Bitmap?) {
        if (selectionBitmap === nextBitmap) return
        recycleTransientBitmap(selectionBitmap)
        selectionBitmap = nextBitmap
    }

    private fun recycleTransientBitmap(bitmap: Bitmap?) {
        if (bitmap != null && !bitmap.isRecycled) {
            bitmap.recycle()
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

        val stageBitmap = raster.snapshot(stageRect)
        val didFill = floodFillFast(
            bitmap = stageBitmap,
            startX = tapX - stageRect.left,
            startY = tapY - stageRect.top,
            fillColor = brushColor,
            requireClosedRegion = false
        )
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

        val fillBitmap = raster.snapshot(fillBounds)
        val didFill = floodFillFast(
            bitmap = fillBitmap,
            startX = tapX - fillBounds.left,
            startY = tapY - fillBounds.top,
            fillColor = brushColor,
            requireClosedRegion = true
        )
        if (!didFill) {
            if (!fillBitmap.isRecycled) {
                fillBitmap.recycle()
            }
            return null
        }
        return fillBounds to fillBitmap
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

        val tolerance = 30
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

        val tolerance = 30 // handles anti-aliased edges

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
        requireClosedRegion: Boolean
    ): Boolean {
        val bmpW = bitmap.width
        val bmpH = bitmap.height
        val sx = startX.coerceIn(0, bmpW - 1)
        val sy = startY.coerceIn(0, bmpH - 1)

        val pixels = IntArray(bmpW * bmpH)
        bitmap.getPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)

        val targetColor = pixels[sy * bmpW + sx]
        if (targetColor == fillColor) return false

        val tolerance = 30

        fun colorDistance(c1: Int, c2: Int): Int {
            val dr = android.graphics.Color.red(c1) - android.graphics.Color.red(c2)
            val dg = android.graphics.Color.green(c1) - android.graphics.Color.green(c2)
            val db = android.graphics.Color.blue(c1) - android.graphics.Color.blue(c2)
            val da = android.graphics.Color.alpha(c1) - android.graphics.Color.alpha(c2)
            return maxOf(kotlin.math.abs(dr), kotlin.math.abs(dg), kotlin.math.abs(db), kotlin.math.abs(da))
        }

        fun matches(idx: Int) = colorDistance(pixels[idx], targetColor) <= tolerance

        var uniformRegion = false
        if (!requireClosedRegion) {
            uniformRegion = true
            for (idx in pixels.indices) {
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
