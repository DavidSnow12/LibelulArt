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
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.TiledLayerRaster
import java.util.concurrent.Executors
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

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
    private var lastDrawPressure = 1f
    private var lastStampRemainder = 0f
    private var strokeHasInitialStamp = false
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
    private var selectionBitmap: Bitmap? = null    // captured region
    private var selectionMatrix = Matrix()         // current transform
    private var selectionBounds = RectF()          // original bounds in bitmap space
    private var hasSelection = false

    // Transform handle dragging
    enum class LassoHandle { NONE, MOVE, SCALE, ROTATE }
    private var activeHandle = LassoHandle.NONE
    private var handleTouchStartX = 0f
    private var handleTouchStartY = 0f
    private var handleStartMatrix = Matrix()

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

    fun setCurrentLayerRaster(raster: TiledLayerRaster?) {
        // A lasso transform is only temporary until stamped. If the editor switches to a
        // different frame/layer/block raster, commit the pending transform into the current
        // raster first so the result survives navigation and does not leak into the next target.
        if (currentLayerRaster !== raster && hasSelection) {
            stampSelection()
        }
        currentLayerRaster = raster
        invalidate()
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
        textureBitmap: Bitmap? = null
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
        return RectF(selectionBounds).also { bounds ->
            selectionMatrix.mapRect(bounds)
        }
    }

    fun getSelectionHandleScreenPointsForTesting(): Triple<PointF, PointF, PointF>? {
        if (!hasSelection) return null
        val cx = (selectionBounds.left + selectionBounds.right) / 2f
        val cy = (selectionBounds.top + selectionBounds.bottom) / 2f
        val handlePts = floatArrayOf(
            cx, cy,
            selectionBounds.right, selectionBounds.bottom,
            selectionBounds.right, selectionBounds.top
        )
        selectionMatrix.mapPoints(handlePts)
        viewportMatrix.mapPoints(handlePts)
        return Triple(
            PointF(handlePts[0], handlePts[1]),
            PointF(handlePts[2], handlePts[3]),
            PointF(handlePts[4], handlePts[5])
        )
    }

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
            strokeCap = when (brushShape) {
                BrushShape.ROUND -> Paint.Cap.ROUND
                BrushShape.SQUARE -> Paint.Cap.SQUARE
                BrushShape.CALLIGRAPHY -> Paint.Cap.SQUARE
                BrushShape.MARKER -> Paint.Cap.ROUND
                BrushShape.PENCIL -> Paint.Cap.ROUND
                BrushShape.AIRBRUSH -> Paint.Cap.ROUND
            }
            strokeJoin = when (brushShape) {
                BrushShape.ROUND -> Paint.Join.ROUND
                BrushShape.SQUARE -> Paint.Join.BEVEL
                BrushShape.CALLIGRAPHY -> Paint.Join.ROUND
                BrushShape.MARKER -> Paint.Join.ROUND
                BrushShape.PENCIL -> Paint.Join.ROUND
                BrushShape.AIRBRUSH -> Paint.Join.ROUND
            }
            strokeWidth = brushSize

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
            }
        }
    }

    private fun isStylusEvent(event: MotionEvent): Boolean {
        return event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS ||
            event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER
    }

    private fun resolvePressure(event: MotionEvent): Float {
        if (!isStylusEvent(event)) return 1f
        return event.pressure.coerceIn(0.05f, 1f)
    }

    private fun smoothCoordinate(previous: Float, current: Float, amount: Float): Float {
        if (amount <= 0f) return current
        val follow = 1f - (amount * 0.82f).coerceIn(0f, 0.82f)
        return previous + (current - previous) * follow
    }

    private fun createDynamicPaint(pressure: Float): Paint {
        val normalizedPressure = pressure.coerceIn(0.05f, 1f)
        val continuousStroke = effectiveBrushSpacing() <= 0f && !hasCustomTexture()
        val sizePressureCurve = when (brushShape) {
            BrushShape.MARKER -> normalizedPressure.pow(0.65f)
            BrushShape.AIRBRUSH -> normalizedPressure.pow(1.35f)
            BrushShape.PENCIL -> normalizedPressure.pow(1.1f)
            else -> normalizedPressure
        }
        val opacityPressureCurve = when (brushShape) {
            BrushShape.MARKER -> normalizedPressure.pow(0.5f)
            BrushShape.AIRBRUSH -> normalizedPressure.pow(1.6f)
            BrushShape.PENCIL -> normalizedPressure.pow(1.25f)
            else -> normalizedPressure
        }
        return Paint(currentPaint).apply {
            val sizePressureFactor = if (pressureSizeEnabled && currentTool != DrawingTool.ERASER) {
                0.35f + sizePressureCurve * 0.65f
            } else {
                1f
            }
            strokeWidth = (brushSize * sizePressureFactor).coerceAtLeast(1f)
            if (currentTool == DrawingTool.BRUSH) {
                strokeWidth *= 1.5f
            }
            if (currentTool == DrawingTool.ERASER) {
                strokeWidth = brushSize * 2f
            }

            when (brushShape) {
                BrushShape.MARKER -> {
                    strokeWidth *= 1.2f
                }
                BrushShape.PENCIL -> {
                    strokeWidth *= 0.85f
                }
                BrushShape.AIRBRUSH -> {
                    strokeWidth *= 1.6f
                }
                else -> Unit
            }

            val opacityPressureFactor = when {
                currentTool == DrawingTool.ERASER -> 1f
                !pressureOpacityEnabled -> 1f
                continuousStroke -> 0.65f + opacityPressureCurve * 0.35f
                else -> 0.25f + opacityPressureCurve * 0.75f
            }
            alpha = when (currentTool) {
                DrawingTool.BRUSH -> ((brushOpacity * 180f) * opacityPressureFactor).toInt()
                DrawingTool.ERASER -> 255
                else -> ((brushOpacity * 255f) * opacityPressureFactor).toInt()
            }.coerceIn(1, 255)

            when (brushShape) {
                BrushShape.MARKER -> alpha = (alpha * 0.85f).toInt().coerceIn(1, 255)
                BrushShape.PENCIL -> alpha = (alpha * 0.7f).toInt().coerceIn(1, 255)
                BrushShape.AIRBRUSH -> alpha = (alpha * 0.45f).toInt().coerceIn(1, 255)
                else -> Unit
            }
        }
    }

    private fun spacingDistance(paint: Paint): Float {
        val spacing = effectiveBrushSpacing()
        if (spacing <= 0f) return 0f

        val footprint = effectiveStampFootprint(paint)
        val curve = spacing.pow(0.82f)
        val spacingFactor = if (hasCustomTexture()) {
            0.22f + curve * 1.28f
        } else {
            0.16f + curve * 0.72f
        }
        val maxFactor = if (hasCustomTexture()) 1.6f else 0.9f
        return (footprint * spacingFactor)
            .coerceAtLeast(footprint * 0.12f)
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

        val paint = createDynamicPaint(((fromPressure + toPressure) * 0.5f).coerceIn(0.05f, 1f))
        val margin = paint.strokeWidth * 2f
        val bounds = RectF(
            minOf(fromX, toX) - margin,
            minOf(fromY, toY) - margin,
            maxOf(fromX, toX) + margin,
            maxOf(fromY, toY) + margin
        )

        val spacing = effectiveBrushSpacing()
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
            (effectiveStampFootprint(maxPaint) * 0.18f).coerceAtLeast(1f)
        }.coerceAtLeast(effectiveStampFootprint(maxPaint) * 0.12f)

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
        return when (brushShape) {
            BrushShape.CALLIGRAPHY -> base * 0.9f
            BrushShape.SQUARE -> base
            BrushShape.ROUND, BrushShape.MARKER, BrushShape.PENCIL, BrushShape.AIRBRUSH -> base
        }.coerceAtLeast(1f)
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
            currentTool != DrawingTool.LASSO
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
        canvas.drawRect(x - half, y - half, x + half, y + half, stampPaint)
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

        visibleLayersBelowCurrent.forEach { (raster, opacity) ->
            val paint = Paint().apply { alpha = (opacity.coerceIn(0f, 1f) * 255).toInt() }
            raster.renderOnto(canvas, paint = paint)
        }

        if (showCurrentLayerBitmap) {
            val paint = Paint().apply { alpha = (currentLayerOpacity.coerceIn(0f, 1f) * 255).toInt() }
            currentLayerRaster?.renderOnto(canvas, paint = paint)
        }

        visibleLayersAboveCurrent.forEach { (raster, opacity) ->
            val paint = Paint().apply { alpha = (opacity.coerceIn(0f, 1f) * 255).toInt() }
            raster.renderOnto(canvas, paint = paint)
        }

        // Lasso overlay (in viewport/bitmap space, drawn inside viewportMatrix)
        if (currentTool == DrawingTool.LASSO || hasSelection) {
            if (isDrawingLasso) {
                canvas.drawPath(lassoPath, lassoFillPaint)
                canvas.drawPath(lassoPath, lassoPaint)
            } else if (hasSelection) {
                // Draw transformed selection bitmap
                selectionBitmap?.let { sel ->
                    if (!sel.isRecycled) {
                        canvas.save()
                        canvas.concat(selectionMatrix)
                        canvas.drawBitmap(sel, 0f, 0f, null)
                        canvas.restore()
                    }
                }
                // Selection outline in bitmap space (transformed by selectionMatrix, then viewportMatrix)
                val corners = floatArrayOf(
                    selectionBounds.left, selectionBounds.top,
                    selectionBounds.right, selectionBounds.top,
                    selectionBounds.right, selectionBounds.bottom,
                    selectionBounds.left, selectionBounds.bottom,
                    selectionBounds.left, selectionBounds.top
                )
                selectionMatrix.mapPoints(corners)
                val outlinePath = Path().apply {
                    moveTo(corners[0], corners[1])
                    for (i in 1..4) lineTo(corners[i * 2], corners[i * 2 + 1])
                    close()
                }
                canvas.drawPath(outlinePath, lassoFillPaint)
                canvas.drawPath(outlinePath, lassoPaint)

                // Handles are drawn in bitmap-space (inside viewportMatrix transform)
                // so we draw circles at selectionMatrix-mapped coords
                val cx = (selectionBounds.left + selectionBounds.right) / 2f
                val cy = (selectionBounds.top + selectionBounds.bottom) / 2f
                val handlePts = floatArrayOf(
                    cx, cy,
                    selectionBounds.right, selectionBounds.bottom,
                    selectionBounds.right, selectionBounds.top
                )
                selectionMatrix.mapPoints(handlePts)
                // Scale handle radius inversely with viewport zoom so handles stay ~20dp on screen
                val vals = FloatArray(9); viewportMatrix.getValues(vals)
                val vScale = vals[android.graphics.Matrix.MSCALE_X].coerceAtLeast(0.1f)
                val handleR = 20f / vScale
                val strokeW = handleStrokePaint.strokeWidth
                handleStrokePaint.strokeWidth = strokeW / vScale
                for (i in 0..2) {
                    canvas.drawCircle(handlePts[i*2], handlePts[i*2+1], handleR, handlePaint)
                    canvas.drawCircle(handlePts[i*2], handlePts[i*2+1], handleR, handleStrokePaint)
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

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Ignore touches in the bottom exclusion zone (timeline overlay area)
        if (excludeBottomPx > 0f && event.y > height - excludeBottomPx) {
            return false
        }

        if (fillInProgress) {
            return true
        }

        // Always feed the scale detector
        scaleDetector.onTouchEvent(event)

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
                multiTouchStartX[0] = event.x
                multiTouchStartY[0] = event.y

                // LASSO: handle selection or start lasso path — must come before isDrawing
                if (currentTool == DrawingTool.LASSO) {
                    if (layerLocked) return true
                    isDrawing = false
                    if (hasSelection) {
                        val cx = (selectionBounds.left + selectionBounds.right) / 2f
                        val cy = (selectionBounds.top + selectionBounds.bottom) / 2f
                        // Compute screen positions: viewport * selection * bitmapPoint
                        val handlePts = floatArrayOf(cx, cy,
                            selectionBounds.right, selectionBounds.bottom,
                            selectionBounds.right, selectionBounds.top)
                        selectionMatrix.mapPoints(handlePts)   // → bitmap-transformed space
                        viewportMatrix.mapPoints(handlePts)    // → screen space
                        val tx = event.x; val ty = event.y
                        fun hit(hx: Float, hy: Float): Boolean {
                            val d = kotlin.math.sqrt(((tx-hx)*(tx-hx) + (ty-hy)*(ty-hy)).toDouble())
                            return d < 60.0 // generous hit radius for touch
                        }
                        activeHandle = when {
                            hit(handlePts[0], handlePts[1]) -> LassoHandle.MOVE
                            hit(handlePts[2], handlePts[3]) -> LassoHandle.SCALE
                            hit(handlePts[4], handlePts[5]) -> LassoHandle.ROTATE
                            else -> LassoHandle.NONE
                        }
                        if (activeHandle != LassoHandle.NONE) {
                            // Save touch position in BITMAP space for transform math
                            val bmpPt = screenToBitmap(tx, ty)
                            handleTouchStartX = bmpPt.x; handleTouchStartY = bmpPt.y
                            handleStartMatrix = Matrix(selectionMatrix)
                            return true
                        }
                        // Tapped outside selection → stamp and start new lasso
                        stampSelection()
                    }
                    val bp = screenToBitmap(event.x, event.y)
                    lassoPath = Path().apply { moveTo(bp.x, bp.y) }
                    lassoPoints.clear(); lassoPoints.add(PointF(bp.x, bp.y))
                    isDrawingLasso = true
                    return true
                }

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
                val pressure = resolvePressure(event)
                isDrawing = true
                currentPath = Path()
                currentPath.moveTo(bp.x, bp.y)
                lastDrawX = bp.x
                lastDrawY = bp.y
                lastRawDrawX = bp.x
                lastRawDrawY = bp.y
                lastDrawPressure = pressure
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
                if (isDrawing) { isDrawing = false; currentPath.reset() }
                if (isDrawingLasso) { isDrawingLasso = false; lassoPath = Path(); lassoPoints.clear() }
                strokeHasInitialStamp = false
                lastStampRemainder = 0f
                isPanZooming = true
                lastPanFocusX = getFocusX(event)
                lastPanFocusY = getFocusY(event)
                return true
            }

            // ─── MOVE ─────────────────────────────────────────────────────────────
            MotionEvent.ACTION_MOVE -> {
                if (isPanZooming && event.pointerCount >= 2) {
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
                    val stabilizedX = smoothCoordinate(lastRawDrawX, rawPoint.x, stabilizationAmount)
                    val stabilizedY = smoothCoordinate(lastRawDrawY, rawPoint.y, stabilizationAmount)
                    val smoothedX = smoothCoordinate(lastDrawX, stabilizedX, smoothingAmount)
                    val smoothedY = smoothCoordinate(lastDrawY, stabilizedY, smoothingAmount)
                    val pressure = ((lastDrawPressure + resolvePressure(event)) / 2f).coerceIn(0.05f, 1f)

                    drawSegment(lastDrawX, lastDrawY, smoothedX, smoothedY, lastDrawPressure, pressure)

                    currentPath = Path().apply { moveTo(smoothedX, smoothedY) }
                    lastRawDrawX = rawPoint.x
                    lastRawDrawY = rawPoint.y
                    lastDrawX = smoothedX
                    lastDrawY = smoothedY
                    lastDrawPressure = pressure
                    invalidate(); return true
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
                    val newMatrix = Matrix(handleStartMatrix)
                    // Map local center → bitmap space to get the true pivot for scale/rotate
                    val pivotPts = floatArrayOf(
                        selectionBounds.width() / 2f,
                        selectionBounds.height() / 2f
                    )
                    handleStartMatrix.mapPoints(pivotPts)
                    val cx = pivotPts[0]  // bitmap-space center X — fixed point for scale/rotate
                    val cy = pivotPts[1]  // bitmap-space center Y
                    when (activeHandle) {
                        LassoHandle.MOVE -> {
                            val dx = bmpNow.x - handleTouchStartX
                            val dy = bmpNow.y - handleTouchStartY
                            newMatrix.postTranslate(dx, dy)
                        }
                        LassoHandle.SCALE -> {
                            val startDist = kotlin.math.sqrt(
                                ((handleTouchStartX-cx)*(handleTouchStartX-cx) +
                                 (handleTouchStartY-cy)*(handleTouchStartY-cy)).toDouble()
                            ).toFloat().coerceAtLeast(1f)
                            val nowDist = kotlin.math.sqrt(
                                ((bmpNow.x-cx)*(bmpNow.x-cx) +
                                 (bmpNow.y-cy)*(bmpNow.y-cy)).toDouble()
                            ).toFloat().coerceAtLeast(1f)
                            val scale = (nowDist / startDist).coerceIn(0.05f, 20f)
                            // cx,cy IS the bitmap-space pivot — postScale keeps that point fixed
                            newMatrix.postScale(scale, scale, cx, cy)
                        }
                        LassoHandle.ROTATE -> {
                            val startAngle = kotlin.math.atan2(
                                (handleTouchStartY - cy).toDouble(), (handleTouchStartX - cx).toDouble()
                            )
                            val nowAngle = kotlin.math.atan2(
                                (bmpNow.y - cy).toDouble(), (bmpNow.x - cx).toDouble()
                            )
                            val degrees = Math.toDegrees(nowAngle - startAngle).toFloat()
                            // cx,cy IS the bitmap-space pivot — postRotate keeps that point fixed
                            newMatrix.postRotate(degrees, cx, cy)
                        }
                        LassoHandle.NONE -> {}
                    }
                    selectionMatrix = newMatrix; invalidate(); return true
                }
            }

            // ─── FINGER UP ───────────────────────────────────────────────────────
            MotionEvent.ACTION_POINTER_UP -> {
                activePointerCount = event.pointerCount - 1
                if (activePointerCount >= 2) {
                    lastPanFocusX = getFocusXExcluding(event, event.actionIndex)
                    lastPanFocusY = getFocusYExcluding(event, event.actionIndex)
                } else isPanZooming = false
                return true
            }

            MotionEvent.ACTION_UP -> {
                // Lasso close
                if (isDrawingLasso) {
                    lassoPath.close(); isDrawingLasso = false
                    onStrokeStarting?.invoke()
                    captureSelection(); invalidate(); return true
                }
                // Handle release
                if (hasSelection && activeHandle != LassoHandle.NONE) {
                    activeHandle = LassoHandle.NONE; return true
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
                    return true
                }
                // Finish stroke
                if (isDrawing) {
                    if (!strokeUndoSaved) {
                        onStrokeStarting?.invoke()
                        strokeUndoSaved = true
                    }
                    val bp = screenToBitmap(event.x, event.y)
                    val endPressure = ((lastDrawPressure + resolvePressure(event)) / 2f).coerceIn(0.05f, 1f)
                    drawSegment(lastDrawX, lastDrawY, bp.x, bp.y, lastDrawPressure, endPressure)
                    if (hasCustomTexture() || effectiveBrushSpacing() > 0f) {
                        val paint = createDynamicPaint(endPressure)
                        val stampAngle = atan2(bp.y - lastDrawY, bp.x - lastDrawX)
                        currentLayerRaster?.let { raster ->
                            drawStamp(raster, bp.x, bp.y, paint, stampAngle)
                        }
                    }
                    isDrawing = false; invalidate(); notifyDrawingFinished()
                    lastStampRemainder = 0f
                    strokeHasInitialStamp = false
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
                lastStampRemainder = 0f
                strokeHasInitialStamp = false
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

        selectionBitmap = maskedBitmap
        // Store bounds in LOCAL coordinates (0..w, 0..h).
        // selectionMatrix holds the translate to bitmap space.
        // This prevents double-offset when computing handle positions via selectionMatrix.mapPoints().
        selectionBounds = RectF(0f, 0f, w.toFloat(), h.toFloat())
        selectionMatrix = Matrix().apply { setTranslate(left.toFloat(), top.toFloat()) }

        // Erase lasso-shaped area from the drawing
        raster.clearPath(
            path = lassoPath,
            bounds = RectF(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
        )

        hasSelection = true
        lassoPoints.clear()
        lassoPath = Path()
    }

    /** Stamps (commits) the transformed selection onto the drawing canvas. */
    fun stampSelection() {
        val sel = selectionBitmap ?: return
        if (sel.isRecycled) return
        currentLayerRaster?.drawBitmapTransformed(sel, selectionMatrix)
        clearSelection()
        notifyDrawingFinished()
        invalidate()
    }

    /** Discards the current selection without stamping. */
    fun clearSelection() {
        selectionBitmap?.recycle()
        selectionBitmap = null
        hasSelection = false
        activeHandle = LassoHandle.NONE
        selectionMatrix = Matrix()
        selectionBounds = RectF()
        invalidate()
    }

    private fun notifyDrawingFinished() {
        onDrawingFinished?.invoke()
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
