package com.animation.libelulart.ui.canvas

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.TiledLayerRaster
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
class DrawingViewTextLiftTest {

    private lateinit var view: DrawingView

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        view = DrawingView(context)
        view.setWorkspaceConfig(
            stageWidth = 64,
            stageHeight = 64,
            workspaceWidth = 192,
            workspaceHeight = 192,
            stageLeft = 64,
            stageTop = 64
        )
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(400, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(400, android.view.View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 400, 400)
    }

    @Test
    fun liftOpaqueContentToSelection_movesPixelsIntoFloatingSelection() {
        val raster = TiledLayerRaster(192, 192)
        // Paint a solid block inside the stage (workspace coords).
        raster.drawOperation(android.graphics.RectF(70f, 70f, 110f, 95f)) { canvas ->
            canvas.drawRect(
                70f, 70f, 110f, 95f,
                Paint().apply { color = Color.BLACK; style = Paint.Style.FILL }
            )
        }
        view.setCurrentLayerRaster(raster, commitPendingSelection = false)

        assertTrue(view.liftOpaqueContentToSelection())
        // Layer should be cut (no opaque pixels left).
        val after = raster.snapshot(Rect(64, 64, 128, 128))
        var opaque = 0
        val row = IntArray(after.width)
        for (y in 0 until after.height step 4) {
            after.getPixels(row, 0, after.width, 0, y, after.width, 1)
            for (x in 0 until after.width step 4) {
                if (((row[x] ushr 24) and 0xFF) > 10) opaque++
            }
        }
        assertTrue("layer should be cleared after lift, opaque=$opaque", opaque == 0)

        val numeric = view.getSelectionNumericTransform()
        assertNotNull(numeric)
        assertTrue(numeric!!.width > 1f)
        assertTrue(numeric.height > 1f)

        // Move then stamp back.
        view.translateSelectionBy(20f, 10f)
        view.stampSelection()
        val stamped = raster.snapshot(Rect(64, 64, 160, 140))
        opaque = 0
        val row2 = IntArray(stamped.width)
        for (y in 0 until stamped.height step 4) {
            stamped.getPixels(row2, 0, stamped.width, 0, y, stamped.width, 1)
            for (x in 0 until stamped.width step 4) {
                if (((row2[x] ushr 24) and 0xFF) > 10) opaque++
            }
        }
        assertTrue("stamped pixels should reappear, opaque=$opaque", opaque > 0)
    }

    @Test
    fun setCurrentLayerRaster_commitPendingSelection_stampsInsteadOfDiscarding() {
        val rasterA = TiledLayerRaster(192, 192)
        rasterA.drawOperation(android.graphics.RectF(70f, 70f, 110f, 95f)) { canvas ->
            canvas.drawRect(
                70f, 70f, 110f, 95f,
                Paint().apply { color = Color.BLACK; style = Paint.Style.FILL }
            )
        }
        view.setCurrentLayerRaster(rasterA, commitPendingSelection = false)
        assertTrue(view.liftOpaqueContentToSelection())
        view.liftedLayerId = 11L

        val rasterB = TiledLayerRaster(192, 192)
        view.setCurrentLayerRaster(rasterB, commitPendingSelection = true)

        val after = rasterA.snapshot(Rect(64, 64, 128, 128))
        var opaque = 0
        val row = IntArray(after.width)
        for (y in 0 until after.height step 4) {
            after.getPixels(row, 0, after.width, 0, y, after.width, 1)
            for (x in 0 until after.width step 4) {
                if (((row[x] ushr 24) and 0xFF) > 10) opaque++
            }
        }
        assertTrue("leaving a layer must stamp the float back, opaque=$opaque", opaque > 0)
        assertFalse(view.hasActiveSelection())
    }
}
