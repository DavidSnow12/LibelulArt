package com.animation.libelulart.ui.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.data.brush.BrushTextureReferenceLoader
import com.animation.libelulart.model.BrushEngineProfile
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.BrushStrokeIntervalMode
import com.animation.libelulart.model.BrushTipAngleMode
import com.animation.libelulart.model.BrushTextureApplicationMode
import com.animation.libelulart.model.BrushTextureBlendMode
import com.animation.libelulart.model.BrushTiltResponseProfile
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.TiledLayerRaster
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
        view = createConfiguredView()
    }

    private fun createConfiguredView(): DrawingView {
        return DrawingView(context).apply {
            setWorkspaceConfig(
                stageWidth = 32,
                stageHeight = 32,
                workspaceWidth = 32,
                workspaceHeight = 32,
                stageLeft = 0,
                stageTop = 0
            )
            measure(
                android.view.View.MeasureSpec.makeMeasureSpec(320, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(320, android.view.View.MeasureSpec.EXACTLY)
            )
            layout(0, 0, 320, 320)
            setCurrentLayerRaster(TiledLayerRaster(32, 32))
            positionCanvasAtHome()
        }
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

    @Test
    fun texturedBrush_zeroSpacingBehavesAsContinuousStroke() {
        val loader = BrushTextureReferenceLoader(context)
        val texture = requireNotNull(loader.load("asset://brushes/ink_tip.png"))

        view.setToolConfig(
            tool = DrawingTool.BRUSH,
            color = Color.BLACK,
            size = 10f,
            opacity = 0.92f,
            flow = 0.84f,
            hardness = 0.7f,
            textureStrength = 1f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = true,
            stabilization = 0.05f,
            smoothing = 0.05f,
            brushShape = BrushShape.ROUND,
            spacing = 0f,
            textureBitmap = texture
        )

        dispatchStroke(
            start = view.mapBitmapPointToScreenForTesting(3f, 16f),
            middle = view.mapBitmapPointToScreenForTesting(16f, 16f),
            end = view.mapBitmapPointToScreenForTesting(29f, 16f)
        )

        val bitmap = requireNotNull(view.getCurrentBitmap())
        val centerLine = (4..28).map { x -> Color.alpha(bitmap.getPixel(x, 16)) > 0 }
        val transparentPixels = centerLine.count { !it }
        assertTrue(transparentPixels <= 1)
        bitmap.recycle()
        texture.recycle()
    }

    @Test
    fun texturedBrush_zeroSpacing_lowOpacityAvoidsStampedCirclePattern() {
        val loader = BrushTextureReferenceLoader(context)
        val texture = requireNotNull(loader.load("asset://brushes/ink_tip.png"))

        view.setToolConfig(
            tool = DrawingTool.BRUSH,
            color = Color.BLACK,
            size = 10f,
            opacity = 0.24f,
            flow = 0.8f,
            hardness = 0.68f,
            textureStrength = 1f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = true,
            stabilization = 0.04f,
            smoothing = 0.04f,
            brushShape = BrushShape.ROUND,
            spacing = 0f,
            textureBitmap = texture
        )

        dispatchStrokePath(
            listOf(3f, 8f, 13f, 18f, 23f, 29f).map { x ->
                view.mapBitmapPointToScreenForTesting(x, 16f)
            }
        )

        val bitmap = requireNotNull(view.getCurrentBitmap())
        val alphaSamples = (4..28).map { x -> Color.alpha(bitmap.getPixel(x, 16)) }
        val longestTransparentRun = longestTransparentRun(alphaSamples)
        val opaquePeaks = alphaSamples.windowed(size = 3, step = 1, partialWindows = false).count { window ->
            window[1] > 0 && window[1] > window[0] + 18 && window[1] > window[2] + 18
        }
        assertTrue(longestTransparentRun <= 1)
        assertFalse(opaquePeaks >= 4)
        bitmap.recycle()
        texture.recycle()
    }

    @Test
    fun proceduralBrush_zeroSpacing_lowOpacityAvoidsBeadPattern() {
        view.setToolConfig(
            tool = DrawingTool.PEN,
            color = Color.BLACK,
            size = 10f,
            opacity = 0.24f,
            flow = 0.92f,
            hardness = 0.82f,
            textureStrength = 0f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = true,
            stabilization = 0.04f,
            smoothing = 0.04f,
            brushShape = BrushShape.ROUND,
            spacing = 0f,
            textureBitmap = null
        )

        dispatchStrokePath(
            listOf(3f, 8f, 13f, 18f, 23f, 29f).map { x ->
                view.mapBitmapPointToScreenForTesting(x, 16f)
            }
        )

        val bitmap = requireNotNull(view.getCurrentBitmap())
        val alphaSamples = (4..28).map { x -> Color.alpha(bitmap.getPixel(x, 16)) }
        val opaquePeaks = alphaSamples.windowed(size = 3, step = 1, partialWindows = false).count { window ->
            window[1] > 0 && window[1] > window[0] + 18 && window[1] > window[2] + 18
        }

        assertFalse(opaquePeaks >= 4)
        bitmap.recycle()
    }

    @Test
    fun texturedBrush_largeSizeOccupiesMuchWiderCanvasArea() {
        val loader = BrushTextureReferenceLoader(context)
        val texture = requireNotNull(loader.load("asset://brushes/polyhaven_bark_edge_tip.png"))

        view.setToolConfig(
            tool = DrawingTool.BRUSH,
            color = Color.BLACK,
            size = 120f,
            opacity = 0.92f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = true,
            stabilization = 0.08f,
            smoothing = 0.06f,
            brushShape = BrushShape.MARKER,
            spacing = 0.08f,
            textureBitmap = texture
        )

        dispatchStroke(
            start = view.mapBitmapPointToScreenForTesting(6f, 16f),
            middle = view.mapBitmapPointToScreenForTesting(16f, 16f),
            end = view.mapBitmapPointToScreenForTesting(26f, 16f)
        )

        val bitmap = requireNotNull(view.getCurrentBitmap())
        val paintedColumns = (0 until bitmap.width).count { x ->
            (0 until bitmap.height).any { y -> Color.alpha(bitmap.getPixel(x, y)) > 0 }
        }

        assertTrue(paintedColumns >= 20)
        bitmap.recycle()
        texture.recycle()
    }

    @Test
    fun texturedBrush_touchEventsWithoutStylusAxes_useNeutralFallbackAndStillPaint() {
        val loader = BrushTextureReferenceLoader(context)
        val texture = requireNotNull(loader.load("asset://brushes/pencil_tip.png"))

        view.setToolConfig(
            tool = DrawingTool.PEN,
            color = Color.BLACK,
            size = 8f,
            opacity = 0.9f,
            flow = 0.78f,
            hardness = 0.52f,
            textureStrength = 0.88f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = true,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.PENCIL,
            spacing = 0.02f,
            textureBitmap = texture
        )

        dispatchStrokePath(
            listOf(4f, 10f, 16f, 22f, 28f).map { x ->
                view.mapBitmapPointToScreenForTesting(x, 16f)
            }
        )

        val bitmap = requireNotNull(view.getCurrentBitmap())
        assertTrue(visiblePixelCount(bitmap) > 20)
        bitmap.recycle()
        texture.recycle()
    }

    @Test
    fun texturedBrush_stylusOrientationAndTiltStayDeterministicForMatchingStroke() {
        val loader = BrushTextureReferenceLoader(context)
        val textureA = requireNotNull(loader.load("asset://brushes/ink_tip.png"))
        val textureB = requireNotNull(loader.load("asset://brushes/ink_tip.png"))
        val firstView = createConfiguredView()
        val secondView = createConfiguredView()

        listOf(firstView to textureA, secondView to textureB).forEach { (targetView, targetTexture) ->
            targetView.setToolConfig(
                tool = DrawingTool.PEN,
                color = Color.BLACK,
                size = 9f,
                opacity = 0.94f,
                flow = 0.82f,
                hardness = 0.62f,
                textureStrength = 1f,
                pressureSizeEnabled = true,
                pressureOpacityEnabled = true,
                stabilization = 0f,
                smoothing = 0f,
                brushShape = BrushShape.PENCIL,
                spacing = 0.02f,
                textureBitmap = targetTexture
            )
        }

        val strokePoints = listOf(
            firstView.mapBitmapPointToScreenForTesting(4f, 9f),
            firstView.mapBitmapPointToScreenForTesting(12f, 14f),
            firstView.mapBitmapPointToScreenForTesting(20f, 18f),
            firstView.mapBitmapPointToScreenForTesting(28f, 23f)
        )
        dispatchStylusStrokePath(firstView, strokePoints, orientation = 0.44f, tilt = 0.76f)
        dispatchStylusStrokePath(
            secondView,
            listOf(
                secondView.mapBitmapPointToScreenForTesting(4f, 9f),
                secondView.mapBitmapPointToScreenForTesting(12f, 14f),
                secondView.mapBitmapPointToScreenForTesting(20f, 18f),
                secondView.mapBitmapPointToScreenForTesting(28f, 23f)
            ),
            orientation = 0.44f,
            tilt = 0.76f
        )

        val firstBitmap = requireNotNull(firstView.getCurrentBitmap())
        val secondBitmap = requireNotNull(secondView.getCurrentBitmap())

        assertEquals(bitmapSignature(firstBitmap), bitmapSignature(secondBitmap))
        firstBitmap.recycle()
        secondBitmap.recycle()
        textureA.recycle()
        textureB.recycle()
    }

    @Test
    fun sketchBrush_withDifferentTipMasksProducesDifferentCoverage() {
        val loader = BrushTextureReferenceLoader(context)
        val sharpTip = requireNotNull(loader.load("asset://brushes/internal/graphite_sharp_tip.png"))
        val dryTip = requireNotNull(loader.load("asset://brushes/internal/dry_edge_tip.png"))
        val paper = requireNotNull(loader.load("asset://brushes/internal/paper_tooth_fine.png"))
        val sharpView = createConfiguredView()
        val dryView = createConfiguredView()

        configureSketchBrush(sharpView, sharpTip, paper, BrushEngineProfile.HB_SKETCH)
        configureSketchBrush(dryView, dryTip, paper, BrushEngineProfile.HB_SKETCH)

        val strokePoints = listOf(4f, 10f, 16f, 22f, 28f).map { x ->
            sharpView.mapBitmapPointToScreenForTesting(x, 16f)
        }
        dispatchStrokePathOn(sharpView, strokePoints)
        dispatchStrokePathOn(
            dryView,
            listOf(4f, 10f, 16f, 22f, 28f).map { x -> dryView.mapBitmapPointToScreenForTesting(x, 16f) }
        )

        val sharpBitmap = requireNotNull(sharpView.getCurrentBitmap())
        val dryBitmap = requireNotNull(dryView.getCurrentBitmap())
        assertNotEquals(bitmapSignature(sharpBitmap), bitmapSignature(dryBitmap))
        assertNotEquals(alphaSum(sharpBitmap), alphaSum(dryBitmap))
        sharpBitmap.recycle()
        dryBitmap.recycle()
        sharpTip.recycle()
        dryTip.recycle()
        paper.recycle()
    }

    @Test
    fun sketchBrush_withSameTipAndDifferentPaperProducesDifferentToothPattern() {
        val loader = BrushTextureReferenceLoader(context)
        val tipA = requireNotNull(loader.load("asset://brushes/internal/graphite_sharp_tip.png"))
        val tipB = requireNotNull(loader.load("asset://brushes/internal/graphite_sharp_tip.png"))
        val finePaper = requireNotNull(loader.load("asset://brushes/internal/paper_tooth_fine.png"))
        val roughPaper = requireNotNull(loader.load("asset://brushes/internal/paper_tooth_rough.png"))
        val fineView = createConfiguredView()
        val roughView = createConfiguredView()

        configureSketchBrush(fineView, tipA, finePaper, BrushEngineProfile.REAL_PENCIL)
        configureSketchBrush(roughView, tipB, roughPaper, BrushEngineProfile.REAL_PENCIL)

        dispatchStrokePathOn(
            fineView,
            listOf(5f, 11f, 17f, 23f, 28f).map { x -> fineView.mapBitmapPointToScreenForTesting(x, 15f) }
        )
        dispatchStrokePathOn(
            roughView,
            listOf(5f, 11f, 17f, 23f, 28f).map { x -> roughView.mapBitmapPointToScreenForTesting(x, 15f) }
        )

        val fineBitmap = requireNotNull(fineView.getCurrentBitmap())
        val roughBitmap = requireNotNull(roughView.getCurrentBitmap())
        assertNotEquals(bitmapSignature(fineBitmap), bitmapSignature(roughBitmap))
        assertNotEquals(alphaSum(fineBitmap), alphaSum(roughBitmap))
        fineBitmap.recycle()
        roughBitmap.recycle()
        tipA.recycle()
        tipB.recycle()
        finePaper.recycle()
        roughPaper.recycle()
    }

    @Test
    fun sketchBrush_perStampAccumulatesMoreLocallyThanPerStroke() {
        val loader = BrushTextureReferenceLoader(context)
        val stampTip = requireNotNull(loader.load("asset://brushes/internal/graphite_blunt_tip.png"))
        val strokeTip = requireNotNull(loader.load("asset://brushes/internal/graphite_blunt_tip.png"))
        val stampPaper = requireNotNull(loader.load("asset://brushes/internal/paper_tooth_rough.png"))
        val strokePaper = requireNotNull(loader.load("asset://brushes/internal/paper_tooth_rough.png"))
        val perStampView = createConfiguredView()
        val perStrokeView = createConfiguredView()

        configureSketchBrush(
            targetView = perStampView,
            tip = stampTip,
            paper = stampPaper,
            engineProfile = BrushEngineProfile.DRAFT_2B,
            textureApplicationMode = BrushTextureApplicationMode.PER_STAMP,
            textureBlendMode = BrushTextureBlendMode.MULTIPLY,
            tipDensity = 0.72f
        )
        configureSketchBrush(
            targetView = perStrokeView,
            tip = strokeTip,
            paper = strokePaper,
            engineProfile = BrushEngineProfile.DRAFT_2B,
            textureApplicationMode = BrushTextureApplicationMode.PER_STROKE,
            textureBlendMode = BrushTextureBlendMode.MULTIPLY,
            tipDensity = 0.72f
        )

        val overlapPoints = listOf(
            PointF(6f, 16f),
            PointF(16f, 16f),
            PointF(26f, 16f),
            PointF(16f, 16f),
            PointF(6f, 16f)
        )
        dispatchStrokePathOn(perStampView, overlapPoints.map { perStampView.mapBitmapPointToScreenForTesting(it.x, it.y) })
        dispatchStrokePathOn(perStrokeView, overlapPoints.map { perStrokeView.mapBitmapPointToScreenForTesting(it.x, it.y) })

        val perStampBitmap = requireNotNull(perStampView.getCurrentBitmap())
        val perStrokeBitmap = requireNotNull(perStrokeView.getCurrentBitmap())
        assertNotEquals(bitmapSignature(perStampBitmap), bitmapSignature(perStrokeBitmap))
        assertNotEquals(regionAlphaSum(perStampBitmap, 12, 12, 21, 21), regionAlphaSum(perStrokeBitmap, 12, 12, 21, 21))
        perStampBitmap.recycle()
        perStrokeBitmap.recycle()
        stampTip.recycle()
        strokeTip.recycle()
        stampPaper.recycle()
        strokePaper.recycle()
    }

    @Test
    fun sketchBrush_standardLineKeepsCenterCoverageWithoutArtificialHole() {
        val loader = BrushTextureReferenceLoader(context)
        val tip = requireNotNull(loader.load("asset://brushes/internal/graphite_sharp_tip.png"))
        val paper = requireNotNull(loader.load("asset://brushes/internal/paper_tooth_fine.png"))

        configureSketchBrush(
            targetView = view,
            tip = tip,
            paper = paper,
            engineProfile = BrushEngineProfile.HB_SKETCH,
            tipDensity = 0.58f
        )

        dispatchStrokePath(
            listOf(4f, 9f, 14f, 19f, 24f, 29f).map { x ->
                view.mapBitmapPointToScreenForTesting(x, 16f)
            }
        )

        val bitmap = requireNotNull(view.getCurrentBitmap())
        val alphaSamples = (4..28).map { x -> Color.alpha(bitmap.getPixel(x, 16)) }
        val longestTransparentRun = longestTransparentRun(alphaSamples)
        val centerBandAlpha = alphaSamples.slice(8..14).average()
        val edgeBandAlpha = (alphaSamples.take(4) + alphaSamples.takeLast(4)).average()

        assertTrue(longestTransparentRun <= 2)
        assertTrue(centerBandAlpha > 0.0)
        assertTrue(centerBandAlpha >= edgeBandAlpha * 0.7)

        bitmap.recycle()
        tip.recycle()
        paper.recycle()
    }

    @Test
    fun sketchBrush_stylusTiltWidensAndBuildsSideShade() {
        val loader = BrushTextureReferenceLoader(context)
        val neutralTip = requireNotNull(loader.load("asset://brushes/internal/graphite_blunt_tip.png"))
        val tiltedTip = requireNotNull(loader.load("asset://brushes/internal/graphite_blunt_tip.png"))
        val neutralPaper = requireNotNull(loader.load("asset://brushes/internal/paper_tooth_rough.png"))
        val tiltedPaper = requireNotNull(loader.load("asset://brushes/internal/paper_tooth_rough.png"))
        val neutralView = createConfiguredView()
        val tiltedView = createConfiguredView()

        configureSketchBrush(
            targetView = neutralView,
            tip = neutralTip,
            paper = neutralPaper,
            engineProfile = BrushEngineProfile.DRAFT_2B,
            tipDensity = 0.74f
        )
        configureSketchBrush(
            targetView = tiltedView,
            tip = tiltedTip,
            paper = tiltedPaper,
            engineProfile = BrushEngineProfile.DRAFT_2B,
            tipDensity = 0.74f
        )

        val neutralPoints = listOf(5f, 11f, 17f, 23f, 28f).map { x -> neutralView.mapBitmapPointToScreenForTesting(x, 14f) }
        val tiltedPoints = listOf(5f, 11f, 17f, 23f, 28f).map { x -> tiltedView.mapBitmapPointToScreenForTesting(x, 14f) }
        dispatchStylusStrokePath(neutralView, neutralPoints, orientation = 0.18f, tilt = 0.08f)
        dispatchStylusStrokePath(tiltedView, tiltedPoints, orientation = 0.18f, tilt = 0.86f)

        val neutralBitmap = requireNotNull(neutralView.getCurrentBitmap())
        val tiltedBitmap = requireNotNull(tiltedView.getCurrentBitmap())
        assertTrue(visiblePixelCount(tiltedBitmap) > visiblePixelCount(neutralBitmap))
        assertTrue(alphaSum(tiltedBitmap) > alphaSum(neutralBitmap))
        neutralBitmap.recycle()
        tiltedBitmap.recycle()
        neutralTip.recycle()
        tiltedTip.recycle()
        neutralPaper.recycle()
        tiltedPaper.recycle()
    }

    private fun configureSketchBrush(
        targetView: DrawingView,
        tip: Bitmap,
        paper: Bitmap,
        engineProfile: BrushEngineProfile,
        textureApplicationMode: BrushTextureApplicationMode = BrushTextureApplicationMode.PER_STAMP,
        textureBlendMode: BrushTextureBlendMode = BrushTextureBlendMode.MULTIPLY,
        tipDensity: Float = 0.58f
    ) {
        targetView.setToolConfig(
            tool = DrawingTool.PEN,
            color = Color.BLACK,
            size = 9f,
            opacity = 0.88f,
            flow = 0.72f,
            hardness = 0.54f,
            textureStrength = 0.92f,
            pressureSizeEnabled = true,
            pressureOpacityEnabled = true,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.PENCIL,
            spacing = 0.06f,
            engineProfile = engineProfile,
            textureBitmap = tip,
            paperTextureBitmap = paper,
            textureApplicationMode = textureApplicationMode,
            textureBlendMode = textureBlendMode,
            tipDensity = tipDensity,
            tiltResponseProfile = BrushTiltResponseProfile.GRAPHITE_SHADE,
            adjustDensityByGap = true,
            textureDensity = 0.82f,
            textureEmphasizeDensity = true,
            strokeIntervalMode = BrushStrokeIntervalMode.FIXED,
            fixedStrokeInterval = 0.054f,
            tipAngleMode = BrushTipAngleMode.TILT
        )
    }

    private fun dispatchStroke(start: PointF, middle: PointF, end: PointF) {
        val downTime = System.currentTimeMillis()
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, start.x, start.y, 0))
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime + 16, MotionEvent.ACTION_MOVE, middle.x, middle.y, 0))
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime + 32, MotionEvent.ACTION_UP, end.x, end.y, 0))
    }

    private fun dispatchStrokePath(points: List<PointF>) {
        require(points.size >= 2)
        val downTime = System.currentTimeMillis()
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, points.first().x, points.first().y, 0))
        points.drop(1).dropLast(1).forEachIndexed { index, point ->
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
        val endTime = downTime + (points.size * 16L)
        val end = points.last()
        view.onTouchEvent(MotionEvent.obtain(endTime, endTime, MotionEvent.ACTION_UP, end.x, end.y, 0))
    }

    private fun dispatchStrokePathOn(targetView: DrawingView, points: List<PointF>) {
        require(points.size >= 2)
        val downTime = System.currentTimeMillis()
        targetView.onTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, points.first().x, points.first().y, 0))
        points.drop(1).dropLast(1).forEachIndexed { index, point ->
            targetView.onTouchEvent(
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
        val endTime = downTime + (points.size * 16L)
        targetView.onTouchEvent(MotionEvent.obtain(endTime, endTime, MotionEvent.ACTION_UP, points.last().x, points.last().y, 0))
    }

    private fun dispatchStylusStrokePath(
        targetView: DrawingView,
        points: List<PointF>,
        orientation: Float,
        tilt: Float
    ) {
        require(points.size >= 2)
        val downTime = System.currentTimeMillis()
        targetView.onTouchEvent(stylusEvent(downTime, downTime, MotionEvent.ACTION_DOWN, points.first(), orientation, tilt))
        points.drop(1).dropLast(1).forEachIndexed { index, point ->
            targetView.onTouchEvent(
                stylusEvent(
                    downTime,
                    downTime + ((index + 1) * 16L),
                    MotionEvent.ACTION_MOVE,
                    point,
                    orientation,
                    tilt
                )
            )
        }
        val endTime = downTime + (points.size * 16L)
        targetView.onTouchEvent(stylusEvent(downTime, endTime, MotionEvent.ACTION_UP, points.last(), orientation, tilt))
    }

    private fun stylusEvent(
        downTime: Long,
        eventTime: Long,
        action: Int,
        point: PointF,
        orientation: Float,
        tilt: Float
    ): MotionEvent {
        val properties = MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_STYLUS
        }
        val coords = MotionEvent.PointerCoords().apply {
            x = point.x
            y = point.y
            pressure = 1f
            size = 1f
            setAxisValue(MotionEvent.AXIS_ORIENTATION, orientation)
            setAxisValue(MotionEvent.AXIS_TILT, tilt)
        }
        return MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            1,
            arrayOf(properties),
            arrayOf(coords),
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_STYLUS,
            0
        )
    }

    private fun longestTransparentRun(alphaSamples: List<Int>): Int {
        var current = 0
        var longest = 0
        alphaSamples.forEach { alpha ->
            if (alpha <= 0) {
                current++
                longest = maxOf(longest, current)
            } else {
                current = 0
            }
        }
        return longest
    }

    private fun visiblePixelCount(bitmap: Bitmap): Int {
        return buildList {
            for (y in 0 until bitmap.height) {
                for (x in 0 until bitmap.width) {
                    add(Color.alpha(bitmap.getPixel(x, y)))
                }
            }
        }.count { it > 0 }
    }

    private fun bitmapSignature(bitmap: Bitmap): Int {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels.contentHashCode()
    }

    private fun alphaSum(bitmap: Bitmap): Int {
        var total = 0
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                total += Color.alpha(bitmap.getPixel(x, y))
            }
        }
        return total
    }

    private fun regionAlphaSum(bitmap: Bitmap, left: Int, top: Int, right: Int, bottom: Int): Int {
        var total = 0
        for (y in top until bottom.coerceAtMost(bitmap.height)) {
            for (x in left until right.coerceAtMost(bitmap.width)) {
                total += Color.alpha(bitmap.getPixel(x, y))
            }
        }
        return total
    }
}
