package com.animation.libelulart.ui.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import android.graphics.Rect
import android.os.Looper
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.TiledLayerRaster
import com.animation.libelulart.test.assertBitmapHasVisiblePixels
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DrawingViewAdvancedInteractionTest {

    private lateinit var context: Context
    private lateinit var view: DrawingView
    private lateinit var raster: TiledLayerRaster

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        view = DrawingView(context)
        raster = TiledLayerRaster(24, 24)
        view.setWorkspaceConfig(
            stageWidth = 24,
            stageHeight = 24,
            workspaceWidth = 24,
            workspaceHeight = 24,
            stageLeft = 0,
            stageTop = 0
        )
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(600, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(600, android.view.View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 600, 600)
        view.setCurrentLayerRaster(raster)
        view.positionCanvasAtHome()
    }

    @Test
    fun fillTool_runsAsyncAndCommitsClosedRegion() {
        view.setToolConfig(
            tool = DrawingTool.FILL,
            color = Color.RED,
            size = 1f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0f
        )

        val fillPoint = view.mapBitmapPointToScreenForTesting(12f, 12f)
        dispatchTap(fillPoint)

        assertTrue(waitForFillResult())
        assertFalse(view.isFillInProgressForTesting())

        val bitmap = requireNotNull(view.getCurrentBitmap())
        try {
            assertTrue(Color.red(bitmap.getPixel(12, 12)) > 200)
            assertTrue(Color.alpha(bitmap.getPixel(12, 12)) > 200)
            assertTrue(Color.red(bitmap.getPixel(2, 2)) > 200)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun lassoSelection_canScaleRotateAndStampBackIntoRaster() {
        val source = Bitmap.createBitmap(8, 3, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
        }
        raster.drawBitmapAt(source, 6f, 10f)
        source.recycle()

        view.setToolConfig(
            tool = DrawingTool.LASSO,
            color = Color.WHITE,
            size = 6f,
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
                view.mapBitmapPointToScreenForTesting(5f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 14f),
                view.mapBitmapPointToScreenForTesting(5f, 14f)
            )
        )

        val selectionBefore = requireNotNull(view.getSelectionBoundsForTesting())
        val handlesBefore = requireNotNull(view.getSelectionHandleScreenPointsForTesting())

        dispatchDrag(
            start = handlesBefore.second,
            points = listOf(
                PointF(handlesBefore.second.x + 90f, handlesBefore.second.y + 70f),
                PointF(handlesBefore.second.x + 170f, handlesBefore.second.y + 150f)
            )
        )

        val handlesAfterScale = requireNotNull(view.getSelectionHandleScreenPointsForTesting())
        assertTrue(distance(handlesBefore.second, handlesAfterScale.second) > 18f)

        val center = handlesAfterScale.first
        val rotateHandle = handlesAfterScale.third
        val dx = rotateHandle.x - center.x
        val dy = rotateHandle.y - center.y
        val rotatedTarget = PointF(center.x - dy, center.y + dx)

        dispatchDrag(
            start = rotateHandle,
            points = listOf(
                PointF((rotateHandle.x + rotatedTarget.x) / 2f, (rotateHandle.y + rotatedTarget.y) / 2f),
                rotatedTarget
            )
        )
        val handlesAfterRotate = requireNotNull(view.getSelectionHandleScreenPointsForTesting())
        assertTrue(distance(handlesAfterScale.third, handlesAfterRotate.third) > 18f)
        view.stampSelection()

        assertFalse(view.hasSelectionForTesting())
        val occupied = raster.occupiedBounds()
        assertNotNull(occupied)
        assertTrue(occupied!!.width() > 0)
        assertTrue(occupied.height() > 0)
    }

    @Test
    fun switchingCurrentRaster_autoCommitsPendingLassoTransformIntoOriginalRaster() {
        val source = Bitmap.createBitmap(8, 3, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
        }
        raster.drawBitmapAt(source, 6f, 10f)
        source.recycle()
        val snapshotBefore = raster.snapshot(Rect(0, 0, 24, 24))
        val hashBefore = bitmapHash(snapshotBefore)
        snapshotBefore.recycle()

        view.setToolConfig(
            tool = DrawingTool.LASSO,
            color = Color.WHITE,
            size = 6f,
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
                view.mapBitmapPointToScreenForTesting(5f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 14f),
                view.mapBitmapPointToScreenForTesting(5f, 14f)
            )
        )

        val originalBounds = requireNotNull(view.getSelectionBoundsForTesting()).toInsetRect()
        val handlesBefore = requireNotNull(view.getSelectionHandleScreenPointsForTesting())

        dispatchDrag(
            start = handlesBefore.first,
            points = listOf(
                PointF(handlesBefore.first.x + 60f, handlesBefore.first.y + 12f),
                PointF(handlesBefore.first.x + 100f, handlesBefore.first.y + 20f)
            )
        )

        val movedBounds = requireNotNull(view.getSelectionBoundsForTesting()).toInsetRect()
        assertTrue(movedBounds.left > originalBounds.left)

        val otherRaster = TiledLayerRaster(24, 24)
        view.setCurrentLayerRaster(otherRaster)

        assertFalse(view.hasSelectionForTesting())

        val originalBitmap = raster.snapshot(Rect(0, 0, 24, 24))
        try {
            assertFalse(bitmapHash(originalBitmap) == hashBefore)
            assertFalse(regionHasOpaquePixels(originalBitmap, originalBounds))
            assertBitmapHasVisiblePixels(originalBitmap)
        } finally {
            originalBitmap.recycle()
        }

        assertTrue(otherRaster.isEmpty())
    }

    private fun waitForFillResult(): Boolean {
        repeat(60) {
            shadowOf(Looper.getMainLooper()).idle()
            val bitmap = view.getCurrentBitmap()
            if (bitmap != null) {
                try {
                    val center = bitmap.getPixel(12, 12)
                    if (Color.alpha(center) > 200 && Color.red(center) > 200) {
                        shadowOf(Looper.getMainLooper()).idle()
                        return true
                    }
                } finally {
                    bitmap.recycle()
                }
            }
            Thread.sleep(25)
        }
        shadowOf(Looper.getMainLooper()).idle()
        return false
    }

    private fun distance(first: PointF, second: PointF): Float {
        val dx = second.x - first.x
        val dy = second.y - first.y
        return kotlin.math.sqrt((dx * dx) + (dy * dy))
    }

    private fun android.graphics.RectF.toInsetRect(inset: Int = 1): Rect {
        val left = left.toInt() + inset
        val top = top.toInt() + inset
        val right = right.toInt() - inset
        val bottom = bottom.toInt() - inset
        return Rect(left, top, right.coerceAtLeast(left + 1), bottom.coerceAtLeast(top + 1))
    }

    private fun regionHasOpaquePixels(bitmap: Bitmap, rect: Rect, alphaThreshold: Int = 24): Boolean {
        val left = rect.left.coerceIn(0, bitmap.width - 1)
        val top = rect.top.coerceIn(0, bitmap.height - 1)
        val right = rect.right.coerceIn(left + 1, bitmap.width)
        val bottom = rect.bottom.coerceIn(top + 1, bitmap.height)
        val width = right - left
        val height = bottom - top
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, left, top, width, height)
        return pixels.any { Color.alpha(it) >= alphaThreshold }
    }

    private fun bitmapHash(bitmap: Bitmap): Int {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels.contentHashCode()
    }

    private fun dispatchTap(point: PointF) {
        val downTime = System.currentTimeMillis()
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, point.x, point.y, 0))
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime + 24, MotionEvent.ACTION_UP, point.x, point.y, 0))
    }

    private fun dispatchDrag(start: PointF, points: List<PointF>) {
        val downTime = System.currentTimeMillis()
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, start.x, start.y, 0))
        points.forEachIndexed { index, point ->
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
        val end = points.lastOrNull() ?: start
        view.onTouchEvent(
            MotionEvent.obtain(
                downTime,
                downTime + ((points.size + 1) * 16L),
                MotionEvent.ACTION_UP,
                end.x,
                end.y,
                0
            )
        )
        shadowOf(Looper.getMainLooper()).idle()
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
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime + 96, MotionEvent.ACTION_UP, last.x, last.y, 0))
        shadowOf(Looper.getMainLooper()).idle()
    }
}
