package com.animation.libelulart.ui.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.TiledLayerRaster
import com.animation.libelulart.model.CompositedLayer
import com.animation.libelulart.model.LayerBlendMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class DrawingViewStateTest {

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
    fun stateSetters_syncCanvasOverlayAndToolState() {
        view.setCanvasBackgroundColor(Color.CYAN)
        view.setLayerLocked(true)
        view.setToolConfig(
            tool = DrawingTool.BRUSH,
            color = Color.MAGENTA,
            size = 12f,
            opacity = 0.35f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = true,
            stabilization = 0.2f,
            smoothing = 0.15f,
            brushShape = BrushShape.MARKER,
            spacing = 0.3f
        )
        view.setOnionSkinMasks(
            previous = listOf(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)),
            next = listOf(
                Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888),
                Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            )
        )
        view.setOnionSkinStyle(
            enabled = true,
            previousOpacities = listOf(0.4f),
            nextOpacities = listOf(0.2f, 0.1f),
            previousColor = Color.RED,
            nextColor = Color.GREEN
        )
        view.setVisibleLayerRasters(
            layersBelowCurrent = listOf(CompositedLayer(TiledLayerRaster(12, 12), 0.5f, LayerBlendMode.NORMAL)),
            layersAboveCurrent = listOf(CompositedLayer(TiledLayerRaster(12, 12), 1f, LayerBlendMode.NORMAL)),
            showCurrentLayer = false
        )
        view.setCurrentLayerOpacity(0.42f)

        assertEquals(Color.CYAN, view.getCanvasBackgroundColorForTesting())
        assertTrue(view.isLayerLockedForTesting())
        assertEquals(DrawingTool.BRUSH, view.getCurrentToolForTesting())
        assertEquals(1 to 2, view.getOnionSkinMaskCountsForTesting())
        assertTrue(view.isOnionSkinEnabledForTesting())
        assertEquals(1 to 1, view.getVisibleLayerOverlayCountsForTesting())
        assertFalse(view.isCurrentLayerShownForTesting())
        assertEquals(0.42f, view.getCurrentLayerOpacityForTesting())
    }

    @Test
    fun positionCanvasAtHome_initializesViewportMapping() {
        val scale = view.getCurrentScaleForTesting()
        val topLeft = view.mapBitmapPointToScreenForTesting(4f, 4f)
        val roundTrip = view.mapScreenPointToBitmapForTesting(topLeft.x, topLeft.y)

        assertTrue(scale > 0f)
        assertEquals(4f, roundTrip.x, 0.5f)
        assertEquals(4f, roundTrip.y, 0.5f)
    }
}
