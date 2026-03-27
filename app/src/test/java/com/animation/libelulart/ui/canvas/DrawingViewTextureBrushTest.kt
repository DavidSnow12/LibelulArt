package com.animation.libelulart.ui.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.data.brush.BrushTextureReferenceLoader
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.TiledLayerRaster
import org.junit.Assert.assertEquals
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
class DrawingViewTextureBrushTest {

    private lateinit var context: Context
    private lateinit var view: DrawingView

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        view = DrawingView(context)
        view.setWorkspaceConfig(
            stageWidth = 32,
            stageHeight = 32,
            workspaceWidth = 32,
            workspaceHeight = 32,
            stageLeft = 0,
            stageTop = 0
        )
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(320, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(320, android.view.View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 320, 320)
        view.setCurrentLayerRaster(TiledLayerRaster(32, 32))
        view.positionCanvasAtHome()
    }

    @Test
    fun texturedBrush_usesTextureStampingAndLeavesGapWithWideSpacing() {
        val texture = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        view.setToolConfig(
            tool = DrawingTool.BRUSH,
            color = Color.RED,
            size = 5f,
            opacity = 1f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = true,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 1f,
            textureBitmap = texture
        )

        assertTrue(view.hasBrushTextureForTesting())

        dispatchStroke(
            start = view.mapBitmapPointToScreenForTesting(3f, 16f),
            middle = view.mapBitmapPointToScreenForTesting(16f, 16f),
            end = view.mapBitmapPointToScreenForTesting(29f, 16f)
        )

        val bitmap = requireNotNull(view.getCurrentBitmap())
        val hasGapBetweenDabs = (9..23).any { x -> Color.alpha(bitmap.getPixel(x, 16)) == 0 }
        val hasLeftCluster = (2..8).any { x -> Color.alpha(bitmap.getPixel(x, 16)) > 0 }
        val hasRightCluster = (24..30).any { x -> Color.alpha(bitmap.getPixel(x, 16)) > 0 }
        assertTrue(hasGapBetweenDabs)
        assertTrue(hasLeftCluster)
        assertTrue(hasRightCluster)
        bitmap.recycle()
        texture.recycle()
    }

    @Test
    fun assetTextureReference_loadsAndDrawsLikeAnyOtherTexture() {
        val loader = BrushTextureReferenceLoader(context)
        val texture = requireNotNull(loader.load("asset://brushes/ink_tip.png"))

        view.setToolConfig(
            tool = DrawingTool.PEN,
            color = Color.BLACK,
            size = 8f,
            opacity = 1f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = false,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0.08f,
            textureBitmap = texture
        )

        dispatchStroke(
            start = view.mapBitmapPointToScreenForTesting(4f, 10f),
            middle = view.mapBitmapPointToScreenForTesting(16f, 16f),
            end = view.mapBitmapPointToScreenForTesting(28f, 22f)
        )

        val bitmap = requireNotNull(view.getCurrentBitmap())
        val visiblePixelCount = buildList {
            for (y in 8..24) {
                for (x in 3..29) {
                    add(Color.alpha(bitmap.getPixel(x, y)))
                }
            }
        }.count { it > 0 }
        assertTrue(visiblePixelCount > 30)
        bitmap.recycle()
    }

    @Test
    fun texturedBrush_lowSpacingKeepsInkStrokeContinuous() {
        val loader = BrushTextureReferenceLoader(context)
        val texture = requireNotNull(loader.load("asset://brushes/ink_tip.png"))

        view.setToolConfig(
            tool = DrawingTool.PEN,
            color = Color.BLACK,
            size = 7f,
            opacity = 1f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = false,
            stabilization = 0.2f,
            smoothing = 0.14f,
            brushShape = BrushShape.ROUND,
            spacing = 0.06f,
            textureBitmap = texture
        )

        dispatchStroke(
            start = view.mapBitmapPointToScreenForTesting(3f, 16f),
            middle = view.mapBitmapPointToScreenForTesting(16f, 16f),
            end = view.mapBitmapPointToScreenForTesting(29f, 16f)
        )

        val bitmap = requireNotNull(view.getCurrentBitmap())
        val centerLine = (4..28).map { x -> Color.alpha(bitmap.getPixel(x, 16)) > 0 }
        var currentTransparentRun = 0
        var longestTransparentRun = 0
        centerLine.forEach { isVisible ->
            if (isVisible) {
                longestTransparentRun = maxOf(longestTransparentRun, currentTransparentRun)
                currentTransparentRun = 0
            } else {
                currentTransparentRun++
            }
        }
        longestTransparentRun = maxOf(longestTransparentRun, currentTransparentRun)

        assertTrue(longestTransparentRun <= 2)
        bitmap.recycle()
    }

    private fun dispatchStroke(start: PointF, middle: PointF, end: PointF) {
        val downTime = System.currentTimeMillis()
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, start.x, start.y, 0))
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime + 16, MotionEvent.ACTION_MOVE, middle.x, middle.y, 0))
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime + 32, MotionEvent.ACTION_UP, end.x, end.y, 0))
    }
}
