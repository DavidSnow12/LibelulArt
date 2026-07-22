package com.animation.libelulart.ui.canvas

import android.content.Context
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.TiledLayerRaster
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.hypot

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DrawingViewLazyMouseTest {

    private lateinit var context: Context
    private lateinit var view: DrawingView

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        view = DrawingView(context)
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
        view.setCurrentLayerRaster(TiledLayerRaster(12, 12))
        view.positionCanvasAtHome()
    }

    @Test
    fun filteredStrokePoint_withStabilization_lagsBehindRawInput() {
        view.setToolConfig(
            tool = DrawingTool.PEN,
            color = android.graphics.Color.BLACK,
            size = 8f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0.8f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0f
        )
        view.seedStrokeFilterStateForTesting(0f, 0f)

        val filtered = view.filteredStrokePointForTesting(100f, 0f)
        assertTrue(
            "Stabilized tip should lag behind raw input (got x=${filtered.x})",
            filtered.x > 0f && filtered.x < 100f
        )
        assertEquals(0f, filtered.y, 0.01f)
    }

    @Test
    fun filteredStrokePoint_withZeroStabilization_tracksRawExactly() {
        view.setToolConfig(
            tool = DrawingTool.PEN,
            color = android.graphics.Color.BLACK,
            size = 8f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0f
        )
        view.seedStrokeFilterStateForTesting(10f, 20f)

        val filtered = view.filteredStrokePointForTesting(55f, 80f)
        assertEquals(55f, filtered.x, 0.01f)
        assertEquals(80f, filtered.y, 0.01f)
    }

    @Test
    fun filteredStrokePoint_higherStabilization_lagsMore() {
        view.seedStrokeFilterStateForTesting(0f, 0f)
        view.setToolConfig(
            tool = DrawingTool.PEN,
            color = android.graphics.Color.BLACK,
            size = 8f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0.3f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0f
        )
        val lowLag = view.filteredStrokePointForTesting(100f, 0f).x

        view.seedStrokeFilterStateForTesting(0f, 0f)
        view.setToolConfig(
            tool = DrawingTool.PEN,
            color = android.graphics.Color.BLACK,
            size = 8f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0.9f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0f
        )
        val highLag = view.filteredStrokePointForTesting(100f, 0f).x

        assertTrue(
            "Higher stabilization should lag more (low=$lowLag high=$highLag)",
            highLag < lowLag
        )
    }

    @Test
    fun lazyMouseGuide_appearsDuringStroke_whenStabilizationActive() {
        view.setToolConfig(
            tool = DrawingTool.PEN,
            color = android.graphics.Color.BLACK,
            size = 8f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0.7f,
            smoothing = 0.2f,
            brushShape = BrushShape.ROUND,
            spacing = 0f
        )
        assertFalse(view.isLazyMouseGuideVisibleForTesting())

        dispatch(MotionEvent.ACTION_DOWN, 100f, 100f)
        dispatch(MotionEvent.ACTION_MOVE, 220f, 140f)

        assertTrue(view.isLazyMouseGuideVisibleForTesting())
        val endpoints = view.getLazyMouseGuideEndpointsForTesting()
        assertNotNull(endpoints)
        val tip = endpoints!!.first
        val raw = endpoints.second
        val lag = hypot((raw.x - tip.x).toDouble(), (raw.y - tip.y).toDouble())
        assertTrue("Guide endpoints should diverge while lagging (lag=$lag)", lag > 0.5)

        dispatch(MotionEvent.ACTION_UP, 220f, 140f)
        assertFalse(view.isLazyMouseGuideVisibleForTesting())
        assertNull(view.getLazyMouseGuideEndpointsForTesting())
    }

    @Test
    fun lazyMouseGuide_hidden_whenStabilizationAndSmoothingAreOff() {
        view.setToolConfig(
            tool = DrawingTool.PEN,
            color = android.graphics.Color.BLACK,
            size = 8f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0f
        )

        dispatch(MotionEvent.ACTION_DOWN, 100f, 100f)
        dispatch(MotionEvent.ACTION_MOVE, 220f, 140f)

        assertFalse(view.isLazyMouseGuideVisibleForTesting())

        dispatch(MotionEvent.ACTION_UP, 220f, 140f)
        assertFalse(view.isLazyMouseGuideVisibleForTesting())
    }

    @Test
    fun lazyMouseGuide_clearedOnCancel() {
        view.setToolConfig(
            tool = DrawingTool.PEN,
            color = android.graphics.Color.BLACK,
            size = 8f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0.8f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0f
        )

        dispatch(MotionEvent.ACTION_DOWN, 80f, 80f)
        dispatch(MotionEvent.ACTION_MOVE, 200f, 120f)
        assertTrue(view.isLazyMouseGuideVisibleForTesting())

        dispatch(MotionEvent.ACTION_CANCEL, 200f, 120f)
        assertFalse(view.isLazyMouseGuideVisibleForTesting())
    }

    @Test
    fun setToolConfig_exposesStabilizationAndSmoothingForTesting() {
        view.setToolConfig(
            tool = DrawingTool.BRUSH,
            color = android.graphics.Color.RED,
            size = 10f,
            opacity = 0.5f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = true,
            stabilization = 0.55f,
            smoothing = 0.33f,
            brushShape = BrushShape.MARKER,
            spacing = 0.1f
        )
        assertEquals(0.55f, view.getStabilizationAmountForTesting(), 0.001f)
        assertEquals(0.33f, view.getSmoothingAmountForTesting(), 0.001f)
    }

    private fun dispatch(action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(
            /* downTime = */ 0L,
            /* eventTime = */ System.currentTimeMillis(),
            /* action = */ action,
            /* x = */ x,
            /* y = */ y,
            /* metaState = */ 0
        )
        try {
            view.dispatchTouchEvent(event)
        } finally {
            event.recycle()
        }
    }
}
