package com.animation.libelulart.ui.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.LassoShape
import com.animation.libelulart.model.TiledLayerRaster
import org.junit.Assert.assertEquals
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
class DrawingViewSprint1ToolsTest {

    private lateinit var context: Context
    private lateinit var view: DrawingView
    private lateinit var raster: TiledLayerRaster

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        view = DrawingView(context)
        raster = TiledLayerRaster(32, 32)
        view.setWorkspaceConfig(
            stageWidth = 32,
            stageHeight = 32,
            workspaceWidth = 32,
            workspaceHeight = 32,
            stageLeft = 0,
            stageTop = 0
        )
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(640, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(640, android.view.View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 640, 640)
        view.setCurrentLayerRaster(raster)
        view.positionCanvasAtHome()
    }

    @Test
    fun setToolConfig_propagatesSprint1FillAndEraserAndLassoKnobs() {
        view.setToolConfig(
            tool = DrawingTool.FILL,
            color = Color.RED,
            size = 4f,
            opacity = 0.7f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0f,
            fillTolerance = 64,
            fillSampleMerged = true,
            fillEightConnected = true,
            eraserHardness = 0.25f,
            lassoShape = LassoShape.RECTANGLE
        )
        assertEquals(64, view.getFillToleranceForTesting())
        assertTrue(view.getFillSampleMergedForTesting())
        assertTrue(view.getFillEightConnectedForTesting())
        assertEquals(0.25f, view.getEraserHardnessForTesting(), 0.001f)
        assertEquals(LassoShape.RECTANGLE, view.getLassoShapeForTesting())
    }

    @Test
    fun rectangularLasso_capturesPaintedRegion() {
        val source = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
        }
        raster.drawBitmapAt(source, 8f, 8f)
        source.recycle()

        view.setToolConfig(
            tool = DrawingTool.LASSO,
            color = Color.WHITE,
            size = 4f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0f,
            lassoShape = LassoShape.RECTANGLE
        )

        val a = view.mapBitmapPointToScreenForTesting(6f, 6f)
        val b = view.mapBitmapPointToScreenForTesting(20f, 20f)
        dispatchDrag(a, listOf(b))

        assertTrue(view.hasSelectionForTesting())
        val bounds = requireNotNull(view.getSelectionBoundsForTesting())
        assertTrue(bounds.width() > 4f)
        assertTrue(bounds.height() > 4f)
    }

    @Test
    fun ellipticalLasso_capturesPaintedRegion() {
        val source = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.MAGENTA)
        }
        raster.drawBitmapAt(source, 6f, 6f)
        source.recycle()

        view.setToolConfig(
            tool = DrawingTool.LASSO,
            color = Color.WHITE,
            size = 4f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0f,
            lassoShape = LassoShape.ELLIPSE
        )

        val a = view.mapBitmapPointToScreenForTesting(4f, 4f)
        val b = view.mapBitmapPointToScreenForTesting(22f, 22f)
        dispatchDrag(a, listOf(b))

        assertTrue(view.hasSelectionForTesting())
        assertNotNull(view.getSelectionBoundsForTesting())
    }

    @Test
    fun softEraser_removesOpaquePixels() {
        val source = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.GREEN)
        }
        raster.drawBitmapAt(source, 8f, 8f)
        source.recycle()

        view.setToolConfig(
            tool = DrawingTool.ERASER,
            color = Color.BLACK,
            size = 14f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0.2f,
            eraserHardness = 0.2f
        )

        val start = view.mapBitmapPointToScreenForTesting(10f, 10f)
        val end = view.mapBitmapPointToScreenForTesting(20f, 20f)
        dispatchDrag(start, listOf(end))

        val snap = raster.snapshot(android.graphics.Rect(8, 8, 24, 24))
        try {
            var transparentHits = 0
            for (y in 0 until snap.height) {
                for (x in 0 until snap.width) {
                    if (Color.alpha(snap.getPixel(x, y)) < 200) transparentHits++
                }
            }
            assertTrue("soft eraser should clear some pixels, hits=$transparentHits", transparentHits > 10)
        } finally {
            snap.recycle()
        }
    }

    @Test
    fun twoFingerHorizontalDrag_pansWithoutUndo() {
        var undoCount = 0
        view.onUndoRequested = { undoCount++ }
        val before = view.getViewportTranslationForTesting()

        view.setToolConfig(
            tool = DrawingTool.PEN,
            color = Color.BLACK,
            size = 4f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0f
        )

        val down1 = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 200f, 300f, 0)
        view.onTouchEvent(down1)
        down1.recycle()

        val p2Down = obtainTwoFinger(
            action = MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
            x0 = 200f, y0 = 300f, x1 = 260f, y1 = 300f
        )
        view.onTouchEvent(p2Down)
        p2Down.recycle()

        for (i in 1..6) {
            val move = obtainTwoFinger(
                action = MotionEvent.ACTION_MOVE,
                x0 = 200f - i * 40f,
                y0 = 300f,
                x1 = 260f - i * 40f,
                y1 = 300f
            )
            view.onTouchEvent(move)
            move.recycle()
        }

        val up = obtainTwoFinger(
            action = MotionEvent.ACTION_UP,
            x0 = 0f, y0 = 300f, x1 = 60f, y1 = 300f
        )
        view.onTouchEvent(up)
        up.recycle()

        val after = view.getViewportTranslationForTesting()
        assertTrue(
            "two-finger drag should pan the canvas, before=$before after=$after",
            after.x != before.x || after.y != before.y
        )
        assertEquals("two-finger drag must not undo", 0, undoCount)
    }

    private fun dispatchDrag(start: PointF, points: List<PointF>) {
        val down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, start.x, start.y, 0)
        view.onTouchEvent(down)
        down.recycle()
        points.forEachIndexed { index, point ->
            val move = MotionEvent.obtain(0, (index + 1) * 16L, MotionEvent.ACTION_MOVE, point.x, point.y, 0)
            view.onTouchEvent(move)
            move.recycle()
        }
        val last = points.lastOrNull() ?: start
        val up = MotionEvent.obtain(0, (points.size + 1) * 16L, MotionEvent.ACTION_UP, last.x, last.y, 0)
        view.onTouchEvent(up)
        up.recycle()
    }

    private fun obtainTwoFinger(
        action: Int,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float
    ): MotionEvent {
        val properties = arrayOf(
            MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER },
            MotionEvent.PointerProperties().apply { id = 1; toolType = MotionEvent.TOOL_TYPE_FINGER }
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply { x = x0; y = y0; pressure = 1f; size = 1f },
            MotionEvent.PointerCoords().apply { x = x1; y = y1; pressure = 1f; size = 1f }
        )
        return MotionEvent.obtain(
            /* downTime = */ 0L,
            /* eventTime = */ System.currentTimeMillis(),
            /* action = */ action,
            /* pointerCount = */ 2,
            /* pointerProperties = */ properties,
            /* pointerCoords = */ coords,
            /* metaState = */ 0,
            /* buttonState = */ 0,
            /* xPrecision = */ 1f,
            /* yPrecision = */ 1f,
            /* deviceId = */ 0,
            /* edgeFlags = */ 0,
            /* source = */ 0,
            /* flags = */ 0
        )
    }
}
