package com.animation.libelulart.ui.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.TiledLayerRaster
import com.animation.libelulart.test.assertBitmapHasVisiblePixels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DrawingViewInteractionTest {

    private lateinit var context: Context
    private lateinit var view: DrawingView
    private lateinit var raster: TiledLayerRaster

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        view = DrawingView(context)
        raster = TiledLayerRaster(12, 12)
        view.setWorkspaceConfig(
            stageWidth = 4,
            stageHeight = 4,
            workspaceWidth = 12,
            workspaceHeight = 12,
            stageLeft = 4,
            stageTop = 4
        )
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(400, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(400, android.view.View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 400, 400)
        view.setCurrentLayerRaster(raster)
        view.positionCanvasAtHome()
        view.setToolConfig(
            tool = DrawingTool.PEN,
            color = Color.RED,
            size = 10f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0f
        )
    }

    @Test
    fun drawingGesture_updatesRasterAndInvokesCallbacksOnce() {
        var strokeStarted = 0
        var drawingFinished = 0
        view.onStrokeStarting = { strokeStarted++ }
        view.onDrawingFinished = { drawingFinished++ }

        val start = view.mapBitmapPointToScreenForTesting(4.5f, 4.5f)
        val end = view.mapBitmapPointToScreenForTesting(7f, 7f)
        dispatchStroke(start, end)

        val bitmap = view.getCurrentBitmap()
        assertNotNull(bitmap)
        assertBitmapHasVisiblePixels(bitmap!!)
        assertEquals(1, strokeStarted)
        assertEquals(1, drawingFinished)
        bitmap.recycle()
    }

    @Test
    fun multiFingerTap_triggersUndoAndRedoCallbacks() {
        var undoCount = 0
        var redoCount = 0
        view.onUndoRequested = { undoCount++ }
        view.onRedoRequested = { redoCount++ }

        val p1 = PointF(120f, 120f)
        val p2 = PointF(220f, 120f)
        val p3 = PointF(320f, 120f)

        dispatchMultiTap(listOf(p1, p2))
        dispatchMultiTap(listOf(p1, p2, p3))

        assertEquals(1, undoCount)
        assertEquals(1, redoCount)
    }

    @Test
    fun lassoSelection_canCaptureAndMoveSelection() {
        raster.drawBitmapAt(
            Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.BLUE) },
            5f,
            5f
        )
        view.setToolConfig(
            tool = DrawingTool.LASSO,
            color = Color.WHITE,
            size = 8f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0f
        )

        dispatchLasso(
            listOf(
                view.mapBitmapPointToScreenForTesting(4.8f, 4.8f),
                view.mapBitmapPointToScreenForTesting(7.4f, 4.8f),
                view.mapBitmapPointToScreenForTesting(7.4f, 7.4f),
                view.mapBitmapPointToScreenForTesting(4.8f, 7.4f)
            )
        )

        assertTrue(view.hasSelectionForTesting())
        val before = requireNotNull(view.getSelectionBoundsForTesting())
        val screenBounds = requireNotNull(view.getSelectionPanelAnchorForTesting())
        val dragStart = PointF(
            screenBounds.left + 2f,
            screenBounds.bottom - 2f
        )
        val movedScreen = PointF(dragStart.x + 120f, dragStart.y + 60f)

        dispatchStroke(dragStart, movedScreen)

        val after = requireNotNull(view.getSelectionBoundsForTesting())
        assertTrue(after.left > before.left)
        assertTrue(after.top >= before.top)

        view.stampSelection()

        assertFalse(view.hasSelectionForTesting())
        assertNotNull(view.getCurrentBitmap())
    }

    @Test
    fun twoFingerGesture_updatesViewportScaleAndTranslation() {
        val beforeScale = view.getCurrentScaleForTesting()
        val beforeTranslation = view.getViewportTranslationForTesting()
        val downTime = System.currentTimeMillis()
        val startA = PointF(140f, 140f)
        val startB = PointF(240f, 140f)
        val movedA = PointF(120f, 155f)
        val movedB = PointF(280f, 165f)

        view.onTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, startA.x, startA.y, 0))
        view.onTouchEvent(obtainMultiPointerEvent(downTime, downTime + 8, MotionEvent.ACTION_POINTER_DOWN, 1, listOf(startA, startB)))
        view.onTouchEvent(obtainMultiPointerEvent(downTime, downTime + 24, MotionEvent.ACTION_MOVE, 0, listOf(movedA, movedB)))

        val afterScale = view.getCurrentScaleForTesting()
        val afterTranslation = view.getViewportTranslationForTesting()

        assertTrue(
            afterScale != beforeScale ||
                afterTranslation.x != beforeTranslation.x ||
                afterTranslation.y != beforeTranslation.y
        )
    }

    @Test
    fun twoFingerHorizontalPan_movesViewportWithoutUndo() {
        var undoCount = 0
        view.onUndoRequested = { undoCount++ }
        val before = view.getViewportTranslationForTesting()
        val startA = PointF(200f, 240f)
        val startB = PointF(280f, 240f)
        val movedA = PointF(140f, 246f)
        val movedB = PointF(220f, 244f)

        dispatchTwoFingerDrag(startA, startB, movedA, movedB, holdBeforeUpMs = 80L)

        val after = view.getViewportTranslationForTesting()
        assertTrue(
            "two-finger pan should move the canvas, before=$before after=$after",
            after.x != before.x || after.y != before.y
        )
        assertEquals("horizontal two-finger pan must not undo", 0, undoCount)
    }

    @Test
    fun twoFingerPinch_zoomsWithoutUndo() {
        var undoCount = 0
        view.onUndoRequested = { undoCount++ }
        val beforeScale = view.getCurrentScaleForTesting()
        val startA = PointF(120f, 200f)
        val startB = PointF(300f, 200f)
        val movedA = PointF(170f, 200f)
        val movedB = PointF(250f, 200f)

        dispatchTwoFingerDrag(startA, startB, movedA, movedB, holdBeforeUpMs = 80L)

        assertTrue(
            "pinch should change scale, before=$beforeScale after=${view.getCurrentScaleForTesting()}",
            view.getCurrentScaleForTesting() != beforeScale
        )
        assertEquals("pinch must not undo", 0, undoCount)
    }

    @Test
    fun twoFingerHoldThenLift_doesNotUndo() {
        var undoCount = 0
        view.onUndoRequested = { undoCount++ }
        val a = PointF(180f, 180f)
        val b = PointF(260f, 180f)
        val downTime = 1_000L
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, a.x, a.y, 0))
        view.onTouchEvent(obtainMultiPointerEvent(downTime, downTime + 8, MotionEvent.ACTION_POINTER_DOWN, 1, listOf(a, b)))
        view.onTouchEvent(obtainMultiPointerEvent(downTime, downTime + 300, MotionEvent.ACTION_UP, 0, listOf(a, b)))
        assertEquals("hesitating with two fingers must not undo", 0, undoCount)
    }

    @Test
    fun twoFingerSmallTwistWhilePanning_doesNotRotateViewport() {
        val beforeRot = view.getViewportRotationDegForTesting()
        val startA = PointF(180f, 200f)
        val startB = PointF(280f, 200f)
        val pivot = PointF(230f, 200f)
        val movedA = rotateAround(startA, pivot, 6f).apply { x += 36f; y += 10f }
        val movedB = rotateAround(startB, pivot, 6f).apply { x += 36f; y += 10f }

        dispatchTwoFingerDrag(startA, startB, movedA, movedB, holdBeforeUpMs = 80L)

        val afterRot = view.getViewportRotationDegForTesting()
        assertTrue(
            "small twist during pan should stay locked, before=$beforeRot after=$afterRot",
            kotlin.math.abs(afterRot - beforeRot) < 2f
        )
    }

    @Test
    fun twoFingerDeliberateTwist_rotatesViewport() {
        val beforeRot = view.getViewportRotationDegForTesting()
        val startA = PointF(180f, 200f)
        val startB = PointF(280f, 200f)
        val pivot = PointF(230f, 200f)
        val movedA = rotateAround(startA, pivot, 32f)
        val movedB = rotateAround(startB, pivot, 32f)

        dispatchTwoFingerDrag(startA, startB, movedA, movedB, holdBeforeUpMs = 80L)

        val afterRot = view.getViewportRotationDegForTesting()
        assertTrue(
            "clear twist should rotate the canvas, before=$beforeRot after=$afterRot",
            kotlin.math.abs(afterRot - beforeRot) > 12f
        )
    }

    @Test
    fun firstFingerSlideThenSecondFinger_doesNotUndo() {
        var undoCount = 0
        view.onUndoRequested = { undoCount++ }
        val downTime = 2_000L
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 160f, 220f, 0))
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime + 16, MotionEvent.ACTION_MOVE, 280f, 220f, 0))
        val a = PointF(280f, 220f)
        val b = PointF(360f, 220f)
        view.onTouchEvent(obtainMultiPointerEvent(downTime, downTime + 24, MotionEvent.ACTION_POINTER_DOWN, 1, listOf(a, b)))
        view.onTouchEvent(obtainMultiPointerEvent(downTime, downTime + 40, MotionEvent.ACTION_MOVE, 0, listOf(PointF(268f, 224f), PointF(348f, 218f))))
        view.onTouchEvent(obtainMultiPointerEvent(downTime, downTime + 56, MotionEvent.ACTION_UP, 0, listOf(PointF(268f, 224f), PointF(348f, 218f))))
        assertEquals("stale first-finger travel must not classify as undo", 0, undoCount)
    }

    private fun dispatchTwoFingerDrag(
        startA: PointF,
        startB: PointF,
        endA: PointF,
        endB: PointF,
        holdBeforeUpMs: Long
    ) {
        val downTime = System.currentTimeMillis()
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, startA.x, startA.y, 0))
        view.onTouchEvent(obtainMultiPointerEvent(downTime, downTime + 8, MotionEvent.ACTION_POINTER_DOWN, 1, listOf(startA, startB)))
        view.onTouchEvent(obtainMultiPointerEvent(downTime, downTime + 24, MotionEvent.ACTION_MOVE, 0, listOf(endA, endB)))
        view.onTouchEvent(
            obtainMultiPointerEvent(
                downTime,
                downTime + 24 + holdBeforeUpMs,
                MotionEvent.ACTION_UP,
                0,
                listOf(endA, endB)
            )
        )
    }

    private fun rotateAround(point: PointF, pivot: PointF, degrees: Float): PointF {
        val rad = Math.toRadians(degrees.toDouble())
        val dx = point.x - pivot.x
        val dy = point.y - pivot.y
        return PointF(
            (pivot.x + dx * kotlin.math.cos(rad) - dy * kotlin.math.sin(rad)).toFloat(),
            (pivot.y + dx * kotlin.math.sin(rad) + dy * kotlin.math.cos(rad)).toFloat()
        )
    }

    private fun dispatchStroke(start: PointF, end: PointF) {
        val downTime = System.currentTimeMillis()
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, start.x, start.y, 0))
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime + 16, MotionEvent.ACTION_MOVE, end.x, end.y, 0))
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime + 32, MotionEvent.ACTION_UP, end.x, end.y, 0))
    }

    private fun dispatchLasso(points: List<PointF>) {
        val downTime = System.currentTimeMillis()
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, points.first().x, points.first().y, 0))
        points.drop(1).forEachIndexed { index, point ->
            view.onTouchEvent(
                MotionEvent.obtain(
                    downTime,
                    downTime + ((index + 1) * 16L),
                    MotionEvent.ACTION_MOVE,
                    point.x,
                    point.y,
                    0
                )
            )
        }
        val last = points.last()
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime + 80, MotionEvent.ACTION_UP, last.x, last.y, 0))
    }

    private fun dispatchMultiTap(points: List<PointF>) {
        val downTime = System.currentTimeMillis()
        val first = points.first()
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, first.x, first.y, 0))

        for (index in 1 until points.size) {
            view.onTouchEvent(obtainMultiPointerEvent(downTime, downTime + (index * 8L), MotionEvent.ACTION_POINTER_DOWN, index, points.take(index + 1)))
        }

        val lastPoint = points.last()
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime + 40, MotionEvent.ACTION_UP, lastPoint.x, lastPoint.y, 0))
    }

    private fun obtainMultiPointerEvent(
        downTime: Long,
        eventTime: Long,
        maskedAction: Int,
        actionIndex: Int,
        points: List<PointF>
    ): MotionEvent {
        val properties = Array(points.size) { pointerIndex ->
            MotionEvent.PointerProperties().apply {
                id = pointerIndex
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        }
        val coords = Array(points.size) { pointerIndex ->
            MotionEvent.PointerCoords().apply {
                x = points[pointerIndex].x
                y = points[pointerIndex].y
                pressure = 1f
                size = 1f
            }
        }
        return MotionEvent.obtain(
            downTime,
            eventTime,
            maskedAction or (actionIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
            points.size,
            properties,
            coords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            0,
            0
        )
    }
}
